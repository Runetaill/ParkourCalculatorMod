package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.render.GlowPen;
import de.legoshi.parkourcalc.core.render.WorldMarks;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.TickState;
import de.legoshi.parkourcalc.core.ui.BoxStyle;
import de.legoshi.parkourcalc.core.ui.Settings;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

public final class RouteGlow implements WorldMarks.Glow {

    private static final double GROUND = 0.3;
    private static final double WIDE_PAD = 2.5;
    private static final int GROUND_PADS = 4;
    private static final double[] OLDER = {0.5, 0.3, 0.16};
    private static final double[] SHORT_OF = {0.62, 0.74, 0.84};
    private static final double WIDE = 0.19;
    private static final double CORE = 0.03;
    private static final double FAINT_WIDE = 0.1;
    private static final double FAINT_CORE = 0.016;
    private static final double BESIDE = 0.4;
    private static final double KNOWN = 0.4;
    private static final double NEW_SECONDS = 2.0;
    private static final double TRY_POINTS_PER_SECOND = 20.0;
    private static final double TRY_LONGEST = 3.0;
    private static final double TRY_STAYS = 1.0;
    private static final double TRY_FADES = 0.5;
    private static final int TRIES_APART = 4;
    private static final int CLICK = 6;
    private static final double LIT_TICKS = 7.0;
    private static final double TICKS_PER_SECOND = 21.0;
    private static final double SLOWEST_RUN = 0.25;
    private static final double FASTEST_RUN = 0.7;
    private static final double REST = 1.25;
    private static final double BEAT = 1.1;
    private static final double DRAW_SECONDS = 0.6;
    private static final double GAIN_SECONDS = 1.0;
    private static final double RING_SECONDS = 0.9;
    private static final double BACK_SECONDS = 0.6;
    private static final double LAST_SECONDS = 3.0;
    private static final double PAD_SECONDS = 0.35;
    private static final double REACH_SECONDS = 1.0;
    private static final double FULL_TURN_TONE = 45.0;
    private static final double EYES = 1.62;
    private static final double ASK_SECONDS = 0.1;
    private static final double LOOK = 0.75;
    private static final double LOOK_HALF = 0.06;
    private static final int PALE = 0xCDD6F4;
    private static final int ARC_POINTS = 31;
    private static final int[] NOTHING = {-1, -1};

    private static final class Shown {
        private final double[] way;
        private final float[] yaws;
        private final boolean[] lands;

        private Shown(double[] way, float[] yaws, boolean[] lands) {
            this.way = way;
            this.yaws = yaws;
            this.lands = lands;
        }

        private int size() {
            return yaws.length;
        }
    }

    private final RouteSpan span;
    private final RouteSearchController search;
    private final RouteGame game;
    private final Settings settings;
    private LongSupplier clock = System::nanoTime;
    private int run;
    private int written;
    private long gainedAt;
    private long foundAt;
    private long askedAt;
    private RouteSearchController.Phase phase = RouteSearchController.Phase.IDLE;
    private boolean running;
    private boolean wasFound;
    private Shown now;
    private Shown old;
    private RouteSight sight;
    private final Deque<double[]> tries = new ArrayDeque<double[]>();
    private long triedAt;
    private final Map<Long, Integer> grounds = new HashMap<Long, Integer>();
    private final Map<Integer, Long> padSince = new HashMap<Integer, Long>();
    private double[] button;
    private long buttonAt;
    private long clickedAt;
    private RouteSight.Press attempt;
    private long attemptAt;
    private int attemptShares;
    private final Deque<double[]> attemptEnds = new ArrayDeque<double[]>();

    public RouteGlow(RouteSpan span, RouteSearchController search, RouteGame game, Settings settings) {
        this.span = span;
        this.search = search;
        this.game = game;
        this.settings = settings;
        run = search.runs();
        written = search.written();
    }

    void setClock(LongSupplier clock) {
        this.clock = clock;
    }

    private double since(long at) {
        return (clock.getAsLong() - at) / 1.0e9;
    }

    private void follow() {
        if (run != search.runs()) begins();
        if (running && !search.isRunning()) {
            running = false;
            foundAt = clock.getAsLong();
            askedAt = 0L;
        }
        if (written != search.written()) gains();
        if (search.sight() != sight) sees(search.sight());
        if (!running && since(askedAt) > ASK_SECONDS) {
            askedAt = clock.getAsLong();
            phase = search.phase();
        }
    }

    private void begins() {
        run = search.runs();
        written = search.foundTicks() == 0 ? search.written() : -1;
        running = search.isRunning();
        wasFound = false;
        sight = null;
        button = null;
        clickedAt = 0L;
        attempt = null;
        attemptEnds.clear();
        tries.clear();
        padSince.clear();
        old = null;
        now = span.improves() || span.smooths() ? states(span.startedFrom(), span.before()) : null;
        gainedAt = foundAt = clock.getAsLong();
    }

    private void gains() {
        Shown next = states(span.startedFrom(), search.foundTicks());
        if (next == null) return;
        written = search.written();
        boolean calmer = now != null && next.size() == now.size();
        old = calmer ? old : now;
        now = next;
        if (!wasFound && span.stage() != RouteSpan.SMOOTH && !span.improves()) {
            old = null;
            foundAt = clock.getAsLong();
        }
        wasFound = true;
        if (!calmer) gainedAt = clock.getAsLong();
    }

    private Shown states(int from, int ticks) {
        if (ticks <= 0) return null;
        double[] way = new double[3 * (ticks + 1)];
        float[] yaws = new float[ticks + 1];
        boolean[] lands = new boolean[ticks + 1];
        boolean before = true;
        for (int i = 0; i <= ticks; i++) {
            TickState at = game.stateAt(from + i);
            if (at == null) return null;
            way[3 * i] = at.position.x;
            way[3 * i + 1] = at.position.y;
            way[3 * i + 2] = at.position.z;
            yaws[i] = at.yaw;
            lands[i] = at.onGround && !before;
            before = at.onGround;
        }
        return new Shown(GlowPen.lifted(way), yaws, lands);
    }

    private void sees(RouteSight next) {
        sight = next;
        if (next == null) return;
        long at = clock.getAsLong();
        grounds.clear();
        if (clickedAt == 0L && next.tries > 0L) clickedAt = at;
        for (double[] pad : next.clickedPads) padSince.putIfAbsent(Arrays.hashCode(pad), at);
        for (double[] pad : next.pads) {
            padSince.putIfAbsent(Arrays.hashCode(pad), at);
            if (isWide(pad)) grounds.merge(Math.round(pad[4] * 1000.0), 1, Integer::sum);
        }
        if (next.button != null && !Arrays.equals(next.button, button)) {
            button = next.button;
            buttonAt = at;
        }
        if (next.way.length > 3 && !Arrays.equals(tries.peekFirst(), next.way)) {
            tries.addFirst(next.way);
            triedAt = at;
            if (tries.size() > OLDER.length + 1) tries.removeLast();
        }
    }

    private boolean isSearching() {
        return sight != null && search.foundTicks() == 0 && (search.isRunning() || phase == RouteSearchController.Phase.FAILED && lastLook() > 0.0);
    }

    private double lastLook() {
        double stays = search.wasStopped() || search.wasEdited() ? 0.0 : LAST_SECONDS;
        return search.isRunning() ? 1.0 : 1.0 - GlowPen.ease((since(foundAt) - stays) / BACK_SECONDS);
    }

    private double foundSeconds() {
        return 1.0 / pace(now) + BACK_SECONDS;
    }

    private boolean isFinding() {
        return now != null && wasFound && since(foundAt) < foundSeconds();
    }

    private boolean isWorking() {
        return search.isRunning() && now != null;
    }

    @Override
    public boolean shown() {
        follow();
        return isSearching() || isWorking() || isFinding() && !isEdited();
    }

    private boolean isEdited() {
        return !search.isRunning() && phase != RouteSearchController.Phase.FOUND;
    }

    public int accentArgb() {
        boolean presses = sight != null && sight.stage == RouteSight.Stage.BUTTONS;
        float[] color = span.stage() == RouteSpan.SMOOTH ? settings.routeSmooth : span.stage() == RouteSpan.SHORTEN ? settings.routeImprove
                : presses ? settings.routeButton : settings.routeSearch;
        return 0xFF000000 | BoxStyle.rgb(color);
    }

    public int[] hidden() {
        if (!shown() || now == null || isSearching()) return NOTHING;
        if (!search.isRunning() && since(foundAt) > foundSeconds() - BACK_SECONDS) return NOTHING;
        return new int[]{span.startedFrom() + 1, span.startedFrom() + now.size() - 1};
    }

    @Override
    public void render(GlowPen pen) {
        if (isSearching()) {
            pen.fades(lastLook());
            searching(pen);
            pen.fades(1.0);
        }
        if (now == null || !isWorking() && !isFinding()) return;
        if (isFinding()) found(pen);
        else if (span.stage() == RouteSpan.SMOOTH) smooth(pen);
        else improve(pen);
    }

    private double beat() {
        return search.isRunning() ? since(gainedAt) * BEAT % 1.0 : 0.0;
    }

    private static double pace(Shown way) {
        return pace(way.size());
    }

    private static double pace(int points) {
        return Math.max(SLOWEST_RUN, Math.min(FASTEST_RUN, TICKS_PER_SECOND / points));
    }

    private double light(int points, double seconds) {
        return search.isRunning() ? seconds * pace(points) % REST : -1.0;
    }

    private static double lit(int i, double light, int points) {
        return light < 0.0 ? 0.0 : Math.max(0.0, 1.0 - Math.abs(i - light * points) / LIT_TICKS);
    }

    private static void faint(GlowPen pen, double[] way, int rgb, GlowPen.Share seen) {
        pen.strip(way, FAINT_WIDE, i -> rgb, i -> seen.at(i) * 0.55, true, true);
        pen.strip(way, FAINT_CORE, i -> GlowPen.whiter(rgb, 0.2), seen, false, false);
    }

    private static void bright(GlowPen pen, double[] way, GlowPen.Tone tone, double white, GlowPen.Share seen, double light) {
        int n = way.length / 3;
        pen.strip(way, WIDE, tone, i -> seen.at(i) * (0.55 + lit(i, light, n) * 0.4), true, true);
        pen.strip(way, CORE, i -> GlowPen.whiter(tone.rgbAt(i), white + lit(i, light, n) * 0.28), seen, false, false);
        if (light <= 0.0 || light >= 1.0) return;
        int at = 3 * (int) Math.min(n - 1, Math.round(light * n));
        double there = seen.at(at / 3);
        pen.disc(way[at], way[at + 1], way[at + 2], 0.42, tone.rgbAt(at / 3), 0.75 * there, true);
        pen.disc(way[at], way[at + 1], way[at + 2], 0.09, 0xFFFFFF, there, false);
    }

    private static void bright(GlowPen pen, double[] way, int rgb, GlowPen.Share seen, double light) {
        bright(pen, way, i -> rgb, 0.72, seen, light);
    }

    private void searching(GlowPen pen) {
        int blue = BoxStyle.rgb(settings.routeSearch);
        int gold = BoxStyle.rgb(settings.routeQuirk);
        for (double[] pad : sight.quirkPads) pen.pad(pad, gold, 0.95 * onGround(pad[4]));
        double lines = clickedAt == 0L ? 1.0 : 1.0 - GlowPen.ease(since(clickedAt) / REACH_SECONDS);
        double beside = BESIDE + (1.0 - BESIDE) * lines;
        for (double[] pad : sight.pads) pen.pad(pad, blue, beside * onGround(pad[4]) * fresh(pad));
        for (double[] hop : sight.hops) {
            double alpha = 0.6 * lines * onGround(hop[hop.length - 2]);
            faint(pen, GlowPen.lifted(hop), blue, i -> alpha);
        }
        for (double[] hop : sight.tried) if (!Arrays.equals(hop, sight.stuck)) shorts(pen, hop, blue, 0.7 * lines, false);
        if (sight.stuck != null) stuck(pen, lines, beside);
        if (sight.button != null && clickedAt == 0L) button(pen);
        clicks(pen);
        if (sight.stage == RouteSight.Stage.JUMPS) jumps(pen, blue);
        else if (sight.way.length > 3) bright(pen, GlowPen.lifted(sight.way), blue, i -> 1.0, clickedAt == 0L ? light(sight.way.length / 3, since(gainedAt)) : -1.0);
        for (double[] hop : sight.quirks) {
            double alpha = 0.95 * onGround(hop[hop.length - 2]);
            faint(pen, GlowPen.lifted(hop), gold, i -> alpha);
        }
    }

    private double fresh(double[] pad) {
        return 0.95 * GlowPen.ease(since(padSince.getOrDefault(Arrays.hashCode(pad), 0L)) / PAD_SECONDS);
    }

    private void clicks(GlowPen pen) {
        int yellow = BoxStyle.rgb(settings.routeButton);
        for (double[] pad : sight.clickedPads) {
            double age = since(padSince.getOrDefault(Arrays.hashCode(pad), 0L));
            pen.pad(pad, yellow, fresh(pad) * (1.0 - (1.0 - KNOWN) * GlowPen.ease((age - NEW_SECONDS) / REACH_SECONDS)));
        }
        for (int i = 0; i < sight.clicks.length; i += CLICK) beam(pen, sight.clicks, i, yellow, 0.35);
        if (!search.isRunning()) return;
        if (attempt == null || since(attemptAt) > drawSeconds() + TRY_STAYS + TRY_FADES) attempts();
        if (attempt != null) attempt(pen, yellow);
    }

    private double drawSeconds() {
        return Math.min(TRY_LONGEST, (attempt.way.length / 3 - 1 - attemptShares) / TRY_POINTS_PER_SECOND);
    }

    private void attempts() {
        double[] before = attempt == null ? new double[0] : attempt.way;
        attempt = null;
        double most = -1.0;
        for (RouteSight.Press one : sight.presses) {
            double apart = one.way.length <= 3 ? -1.0 : Double.MAX_VALUE;
            for (double[] end : attemptEnds) apart = Math.min(apart, apart(one.way, one.way.length - 3, end));
            if (apart <= most) continue;
            most = apart;
            attempt = one;
        }
        if (attempt == null) return;
        attemptAt = clock.getAsLong();
        double[] way = attempt.way;
        int shares = 0;
        while (shares < Math.min(before.length, way.length) && before[shares] == way[shares]) shares++;
        attemptShares = Math.max(0, Math.min(shares / 3, way.length / 3 - 1) - 1);
        attemptEnds.addFirst(Arrays.copyOfRange(way, way.length - 3, way.length));
        if (attemptEnds.size() > TRIES_APART) attemptEnds.removeLast();
    }

    private static double apart(double[] way, int at, double[] place) {
        double x = way[at] - place[0];
        double y = way[at + 1] - place[1];
        double z = way[at + 2] - place[2];
        return x * x + y * y + z * z;
    }

    private void attempt(GlowPen pen, int yellow) {
        double[] way = GlowPen.lifted(attempt.way);
        double seconds = since(attemptAt);
        double drawn = drawSeconds();
        double left = 1.0 - GlowPen.ease((seconds - drawn - TRY_STAYS) / TRY_FADES);
        double shared = 0.45 * left * GlowPen.ease(seconds / TRY_FADES);
        double upto = attemptShares + (drawn == 0.0 ? 1.0 : GlowPen.clamp(seconds / drawn)) * (way.length / 3 - 1 - attemptShares);
        faint(pen, way, yellow, i -> i < attemptShares ? shared : left * GlowPen.clamp(upto + 1.0 - i));
        int at = 3 * (int) upto;
        pen.disc(way[at], way[at + 1], way[at + 2], 0.28, yellow, 0.6 * left, true);
        pen.disc(way[at], way[at + 1], way[at + 2], 0.07, 0xFFFFFF, left, false);
        for (int i = 0; i < attempt.clicks.length; i += CLICK) {
            int tick = tickOf(attempt.clicks, i);
            if (tick >= attemptShares && tick <= upto) beam(pen, attempt.clicks, i, yellow, 0.8 * left);
        }
    }

    private int tickOf(double[] clicks, int click) {
        double[] feet = {clicks[click], clicks[click + 1] - EYES, clicks[click + 2]};
        int best = 0;
        for (int i = 3; i < attempt.way.length; i += 3) {
            best = apart(attempt.way, i, feet) < apart(attempt.way, best, feet) ? i : best;
        }
        return best / 3;
    }

    private static void beam(GlowPen pen, double[] clicks, int at, int yellow, double alpha) {
        double[] face = Arrays.copyOfRange(clicks, at + 3, at + CLICK);
        pen.dashes(Arrays.copyOfRange(clicks, at, at + 3), face, yellow, 0.9 * alpha, 0.015, 0.0);
        pen.disc(face[0], face[1], face[2], 0.3, yellow, 0.7 * alpha, true);
    }

    private static boolean isWide(double[] pad) {
        return Math.min(pad[1] - pad[0], pad[3] - pad[2]) > WIDE_PAD;
    }

    private double onGround(double height) {
        return grounds.getOrDefault(Math.round(height * 1000.0), 0) >= GROUND_PADS ? GROUND : 1.0;
    }

    private void shorts(GlowPen pen, double[] hop, int rgb, double alpha, boolean full) {
        for (int i = 0; i < SHORT_OF.length; i++) {
            double q = (beat() + (double) i / SHORT_OF.length) % 1.0;
            double[] arc = GlowPen.lifted(GlowPen.arc(hop, SHORT_OF[i]));
            double upto = full || !search.isRunning() ? arc.length : GlowPen.ease(q * 2.0) * arc.length / 3.0;
            faint(pen, arc, rgb, at -> alpha * (1.0 - q * 0.55) * GlowPen.clamp(upto - at));
        }
    }

    private void stuck(GlowPen pen, double lines, double beside) {
        int red = BoxStyle.rgb(settings.routeStuck);
        shorts(pen, sight.stuck, red, 0.95 * lines, true);
        if (sight.stuckPad != null) pen.pad(sight.stuckPad, red, beside * (0.75 + 0.25 * lines * Math.sin(since(gainedAt) * 6.6)));
    }

    private void jumps(GlowPen pen, int blue) {
        if (tries.isEmpty()) return;
        List<double[]> all = new ArrayList<double[]>(tries);
        for (int i = all.size() - 1; i > 0; i--) {
            double alpha = OLDER[i - 1];
            faint(pen, GlowPen.lifted(all.get(i)), blue, at -> alpha);
        }
        double[] way = GlowPen.lifted(all.get(0));
        int n = way.length / 3;
        double into = since(triedAt) / DRAW_SECONDS;
        double upto = GlowPen.ease(into) * 1.05 * n;
        bright(pen, way, blue, i -> (0.3 + 0.7 * i / n) * GlowPen.clamp(upto - i), -1.0);
        if (into < 0.8) return;
        int red = BoxStyle.rgb(settings.routeStuck);
        double[] end = {way[3 * n - 3], way[3 * n - 2], way[3 * n - 1]};
        pen.disc(end[0], end[1], end[2], 0.35, red, 0.7, true);
        pen.disc(end[0], end[1], end[2], 0.07, 0xFFFFFF, 1.0, false);
        if (search.ask() == null) return;
        AABB goal = search.ask().goal().region();
        pen.dashes(end, new double[]{near(end[0], goal.min.x, goal.max.x), near(end[1], goal.min.y, goal.max.y), near(end[2], goal.min.z, goal.max.z)}, red, 0.95, 0.018, beat());
    }

    private static double near(double at, double low, double high) {
        return Math.max(low, Math.min(high, at));
    }

    private void button(GlowPen pen) {
        int yellow = BoxStyle.rgb(settings.routeButton);
        double[] b = sight.button;
        double reach = GlowPen.ease(since(buttonAt) / REACH_SECONDS);
        pen.disc(b[0], b[1], b[2], 0.32 + 0.1 * Math.sin(beat() * 2.0 * Math.PI), yellow, 0.85, true);
        pen.frame(b, 0.2, 0.13, 0.018, yellow);
        if (sight.way.length >= 3) {
            pen.dashes(new double[]{sight.way[0], sight.way[1] + EYES, sight.way[2]}, b, yellow, 0.9, 0.015, beat());
        }
        for (double[] pad : sight.opened) {
            double[] arc = new double[3 * ARC_POINTS];
            double[] to = {(pad[0] + pad[1]) / 2.0, pad[4], (pad[2] + pad[3]) / 2.0};
            double high = Math.min(1.6, 0.4 + 0.16 * Math.hypot(to[0] - b[0], to[2] - b[2]));
            for (int i = 0; i < ARC_POINTS; i++) {
                double k = i / (ARC_POINTS - 1.0);
                for (int axis = 0; axis < 3; axis++) arc[3 * i + axis] = b[axis] + (to[axis] - b[axis]) * k;
                arc[3 * i + 1] += Math.sin(k * Math.PI) * high;
            }
            pen.strip(arc, 0.07, i -> yellow, i -> 0.65 * GlowPen.clamp(reach * ARC_POINTS - i), true, false);
            pen.pad(pad, yellow, 0.4 + 0.6 * reach);
        }
    }

    private void found(GlowPen pen) {
        int green = BoxStyle.rgb(settings.routeFound);
        int blue = BoxStyle.rgb(settings.routeSearch);
        double run = since(foundAt) * pace(now);
        int n = now.size();
        double left = search.isRunning() ? 1.0 : 1.0 - GlowPen.ease((since(foundAt) - 1.0 / pace(now)) / BACK_SECONDS);
        bright(pen, now.way, i -> i < run * n ? green : blue, 0.72, i -> left, run);
        for (int i = 0; i < n; i++) {
            double q = (run - (double) i / n) / pace(now) / RING_SECONDS;
            if (now.lands[i] && q > 0.0 && q < 1.0) {
                pen.ring(now.way[3 * i], now.way[3 * i + 1] - 0.06, now.way[3 * i + 2], 0.2 + q * 0.7, 0.16, green, 1.0 - q);
            }
        }
    }

    private void improve(GlowPen pen) {
        int purple = BoxStyle.rgb(settings.routeImprove);
        double seconds = since(gainedAt);
        double k = old == null ? 1.0 : GlowPen.ease(seconds / GAIN_SECONDS);
        if (old != null) {
            int fading = GlowPen.mix(purple, PALE, k);
            double alpha = 1.0 - 0.72 * k;
            if (k > 0.5) faint(pen, old.way, fading, i -> alpha);
            else bright(pen, old.way, fading, i -> alpha, -1.0);
        }
        double upto = k * 1.05 * now.size();
        bright(pen, now.way, purple, i -> GlowPen.clamp(upto - i), light(now.size(), seconds));
    }

    private void smooth(GlowPen pen) {
        int teal = BoxStyle.rgb(settings.routeSmooth);
        int orange = BoxStyle.rgb(settings.routeTurn);
        GlowPen.Tone tone = i -> GlowPen.mix(teal, orange, turn(i) / FULL_TURN_TONE);
        bright(pen, now.way, tone, 0.3, i -> 1.0, -1.0);
        for (int i = 0; i < now.size(); i++) {
            double yaw = Math.toRadians(now.yaws[i]);
            double x = -Math.sin(yaw);
            double z = Math.cos(yaw);
            double[] p = {now.way[3 * i], now.way[3 * i + 1], now.way[3 * i + 2]};
            pen.tri(new double[]{p[0] + z * LOOK_HALF, p[1], p[2] - x * LOOK_HALF}, new double[]{p[0] - z * LOOK_HALF, p[1], p[2] + x * LOOK_HALF},
                    new double[]{p[0] + x * LOOK, p[1], p[2] + z * LOOK}, GlowPen.whiter(tone.rgbAt(i), 0.35), 1.0, 1.0, 0.0);
        }
    }

    private double turn(int i) {
        return i == 0 ? 0.0 : Math.abs(Math.IEEEremainder(now.yaws[i] - now.yaws[i - 1], 360.0));
    }
}
