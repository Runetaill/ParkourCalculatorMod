package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.ConstraintText;
import de.legoshi.parkourcalc.core.route.RouteSpan.After;
import de.legoshi.parkourcalc.core.route.RouteSpan.End;
import de.legoshi.parkourcalc.core.route.RouteSpan.Run;
import de.legoshi.parkourcalc.core.route.SweepPlan.Part;
import de.legoshi.parkourcalc.core.sim.TickState;
import de.legoshi.parkourcalc.core.ui.Settings;
import de.legoshi.parkourcalc.core.ui.anglesolver.RouteWindow.Panel;
import de.legoshi.parkourcalc.core.ui.anglesolver.RouteWindow.Tone;
import de.legoshi.parkourcalc.core.ui.anglesolver.RunLook;
import de.legoshi.parkourcalc.core.ui.theme.HudMessageStyle;

import java.util.Locale;
import java.util.function.LongSupplier;

/** Improves or smooths the whole TAS, one window after the other. */
public final class RouteSweep {

    public static final int LEAST_TICKS = 20;
    public static final int MOST_TICKS = 400;
    public static final int MOST_OVERLAP = 90;
    public static final int LEAST_SECONDS = 5;
    public static final int MOST_SECONDS = 86_400;
    private static final int MOST_BROKEN = 2;
    private static final long LEAST_NANOS = 200_000_000L;

    private enum Stop { NONE, USER, EDITED, BROKEN }

    private final RouteSpan span;
    private final RouteSearchController search;
    private final Settings settings;
    private final RouteGame game;
    private final LongSupplier rowsNow;
    private final SweepPlan.Rows rows = new SweepPlan.Rows() {
        @Override
        public int last() {
            return span.lastToSweep();
        }

        @Override
        public TickState stateAt(int row) {
            return game.stateAt(row);
        }

        @Override
        public boolean endsAt(int row) {
            return span.endsAt(row);
        }

        @Override
        public boolean isOtherStretch(int row) {
            return search.isOtherStretch(row);
        }
    };

    private Run kind;
    private boolean running;
    private boolean stopping;
    private Part part;
    private int from;
    private int count;
    private int done;
    private int changed;
    private int undone;
    private int saved;
    private int ticksBefore;
    private int broken;
    private int[] marks;
    private long left;
    private double seconds;
    private double turnsBefore;
    private long rowsKnown;
    private int touches;
    private Panel result;

    RouteSweep(RouteSpan span, RouteSearchController search, Settings settings, RouteGame game, LongSupplier rowsNow) {
        this.span = span;
        this.search = search;
        this.settings = settings;
        this.game = game;
        this.rowsNow = rowsNow;
    }

    public boolean isRunning() {
        return running;
    }

    boolean isStopping() {
        return stopping;
    }

    void start(Run wanted) {
        if (search.isBusy()) return;
        kind = wanted;
        from = done = changed = undone = saved = broken = 0;
        seconds = 0.0;
        stopping = false;
        part = null;
        result = null;
        count = plan().count(0);
        if (count == 0) {
            game.say(null, "Route · no ticks to " + verb() + " between your clicks", HudMessageStyle.COLOR_WARN);
            return;
        }
        ticksBefore = span.rowCount();
        turnsBefore = turns();
        left = 1_000_000_000L * Math.max(LEAST_SECONDS, Math.min(MOST_SECONDS, settings.routeSweepSeconds));
        marks = span.marks();
        game.storeUndo();
        span.beginSweep();
        rowsKnown = rowsNow.getAsLong();
        running = true;
        poll();
    }

    private SweepPlan plan() {
        boolean[] unbent = search.fixedRows(false);
        return new SweepPlan(rows, kind == Run.IMPROVE ? search.fixedRows(true) : unbent, unbent,
                Math.max(LEAST_TICKS, Math.min(MOST_TICKS, settings.routeSweepTicks)),
                Math.max(0, Math.min(MOST_OVERLAP, settings.routeSweepOverlap)) / 100.0);
    }

    void stop() {
        if (!running) return;
        stopping = true;
        search.cancel();
    }

    void forget() {
        if (running) span.endSweep(null);
        running = stopping = false;
        result = null;
    }

    void poll() {
        if (!running || search.isRunning()) return;
        if (part != null) {
            span.follow();
            if (!ends()) return;
        } else if (rowsKnown != rowsNow.getAsLong()) {
            finish(Stop.EDITED);
        }
        if (!running) return;
        if (stopping) finish(Stop.USER);
        else if (game.blocker() == null) next();
    }

    private void next() {
        game.simulateTo(RouteGame.ALL_ROWS);
        part = plan().next(from);
        if (part == null || left < LEAST_NANOS) {
            finish(Stop.NONE);
            return;
        }
        long share = Math.max(LEAST_NANOS, left / Math.max(1, count - done));
        span.sweeps(kind, part.first, part.end, share);
    }

    private boolean ends() {
        End end = span.searchEnd();
        if (end == End.EDITED || end == End.NONE) {
            finish(Stop.EDITED);
            return false;
        }
        After after = end == End.FOUND ? span.afterEnd() : After.NONE;
        if (after == After.CHECKING) return false;
        seconds += search.elapsedSeconds();
        left -= (long) (search.elapsedSeconds() * 1.0e9);
        int fewer = 0;
        if (after == After.MISSED) {
            search.takeBack();
            undone++;
        } else if (end == End.FOUND) {
            fewer = part.end - part.first - search.foundTicks();
            saved += fewer;
            changed++;
            for (int i = 0; i < marks.length; i++) marks[i] = moved(marks[i], fewer);
        }
        broken = end == End.BROKEN ? broken + 1 : 0;
        done++;
        from = Math.max(part.first + 1, part.next - fewer);
        part = null;
        rowsKnown = rowsNow.getAsLong();
        if (broken < MOST_BROKEN) return true;
        finish(Stop.BROKEN);
        return false;
    }

    private int moved(int mark, int fewer) {
        if (mark <= part.first) return mark;
        return mark >= part.end ? mark - fewer : Math.min(mark, part.end - fewer);
    }

    private void finish(Stop why) {
        String failure = search.failure();
        running = stopping = false;
        part = null;
        span.endSweep(why == Stop.EDITED ? null : marks);
        result = result(why, failure);
        rowsKnown = rowsNow.getAsLong();
        touches = span.touches();
        game.say(null, "Route " + (why == Stop.NONE ? "" : "stopped · ") + summary(), why == Stop.NONE ? HudMessageStyle.COLOR_OK : HudMessageStyle.COLOR_WARN);
    }

    private String verb() {
        return kind == Run.IMPROVE ? "improve" : "smooth";
    }

    private String summary() {
        if (changed == 0) return kind == Run.IMPROVE ? "nothing shorter found" : "nothing smoother found";
        return kind == Run.IMPROVE ? RoutePanel.count(saved) + " fewer" : "smoothed " + changed + (changed == 1 ? " window" : " windows");
    }

    private Panel result(Stop why, String failure) {
        String text = summary();
        Tone tone = why == Stop.BROKEN ? Tone.FAILED : why != Stop.NONE || changed == 0 ? Tone.PLAIN : Tone.OK;
        Panel panel = new Panel(tone, Character.toUpperCase(text.charAt(0)) + text.substring(1));
        if (why == Stop.USER) panel.text("Stopped. The windows that were done stay.");
        if (why == Stop.EDITED) panel.text("Stopped: the TAS changed.");
        if (why == Stop.BROKEN && failure != null) panel.text(failure);
        if (saved > 0) panel.row("Ticks", ticksBefore + " to " + (ticksBefore - saved));
        panel.row("Windows", String.format(Locale.ROOT, "%d of %d changed", changed, done));
        if (undone > 0) panel.row("Undone", undone + ", a later landing was missed");
        double turns = why == Stop.EDITED ? Double.NaN : turns();
        if (!Double.isNaN(turns) && !Double.isNaN(turnsBefore)) panel.row("Turns", String.format(Locale.ROOT, "%.0f° to %.0f° in all", turnsBefore, turns));
        return panel.row("Runtime", ConstraintText.duration((long) (seconds * 1.0e9)));
    }

    private double turns() {
        double all = 0.0;
        for (int i = 0; i < span.rowCount(); i++) {
            TickState a = game.stateAt(i);
            TickState b = game.stateAt(i + 1);
            if (a == null || b == null) return Double.NaN;
            all += Math.abs((double) b.yaw - a.yaw);
        }
        return all;
    }

    boolean isShown() {
        if (running) return true;
        if (result != null && (rowsKnown != rowsNow.getAsLong() || touches != span.touches() || search.phase() != RouteSearchController.Phase.IDLE)) result = null;
        return result != null;
    }

    void hide() {
        result = null;
    }

    Panel panel() {
        if (!running) return result;
        double now = seconds + (part == null ? 0.0 : search.elapsedSeconds());
        double limit = Math.max(1.0, seconds + left / 1.0e9);
        String name = stopping ? "Stopping" : kind == Run.IMPROVE ? "Improve globally" : "Smooth globally";
        Panel panel = Panel.running(name, (float) Math.min(1.0, now / limit), RunLook.clock(now, limit), null);
        panel.row("Window", String.format(Locale.ROOT, "%d of %d", Math.min(count, done + 1), Math.max(count, done + 1)));
        if (part != null) panel.row("Ticks", String.format(Locale.ROOT, "%d to %d", part.first + 1, part.end + 1));
        return panel.row("So far", summary());
    }

    String status() {
        if (!running) return null;
        return String.format(Locale.ROOT, "%s route %d/%d · %s", kind == Run.IMPROVE ? "Improving" : "Smoothing", Math.min(count, done + 1), Math.max(count, done + 1), summary());
    }

    /** Close to what the plan will choose, cheap enough for every frame. */
    public String estimate() {
        int ticks = Math.max(LEAST_TICKS, Math.min(MOST_TICKS, settings.routeSweepTicks));
        double stride = ticks * (1.0 - Math.max(0, Math.min(MOST_OVERLAP, settings.routeSweepOverlap)) / 100.0);
        int windows = 1 + (int) Math.ceil(Math.max(0, span.rowCount() - 1 - ticks) / stride);
        return String.format(Locale.ROOT, "About %d %s, %.1f s each", windows, windows == 1 ? "window" : "windows", (double) settings.routeSweepSeconds / windows);
    }
}
