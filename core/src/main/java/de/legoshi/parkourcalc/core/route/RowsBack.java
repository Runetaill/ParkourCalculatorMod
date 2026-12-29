package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.render.ConstraintShapes;
import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Behind;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Path;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;
import de.legoshi.parkourcalc.core.route.smooth.RouteCalmed;
import de.legoshi.parkourcalc.core.route.smooth.RouteSpot;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

final class RowsBack {

    static final int MOST = 60;
    private static final int[] LEADS = {0, 12, 24, 40};
    private static final int[] MORE_LEADS = {0, 12, 24, 40, 6, 18, 32, 52};
    private static final int AGAIN = 6;
    private static final double CALM = 60.0;
    private static final long LOOK_NANOS = 250_000_000L;
    private static final long PATIENT_NANOS = 1_800_000_000L;
    private static final double SAME = 1.0e-6;
    private static final double NEAR = 1.0e-3;
    private static final double STAYS = 2.0 * NEAR;
    private static final double SWEEP_STAYS = 1.0e-5;
    private static final int[] WINDOWS = {10, 20, 35};
    private static final int[] NUDGED = {20, 40, 10, 80};
    private static final int[] ROOMS = {0, 15, 30};
    private static final double CLEARLY = 0.1;
    private static final int SEEN_BEHIND = 12;

    final RouteAsk ask;
    private final RouteGoal goal;
    private final FastPlayer from;
    private final Played old;
    private final int most;
    private final RowsClicks clicks;
    private final double mostTurn;

    RowsBack(RouteAsk ask, RouteGoal goal, FastPlayer from, FastWorld[] now) {
        this(ask, goal, from, now, null);
    }

    RowsBack(RouteAsk ask, RouteGoal goal, FastPlayer from, FastWorld[] now, RowsClicks clicks) {
        this.clicks = clicks;
        this.ask = ask;
        this.goal = goal;
        this.from = from;
        old = RouteRows.play(ask.later, ask.end.player(now[0], null), now);
        int room = 0;
        while (room < Math.min(MOST, ask.later.size()) && ask.later.get(room).sameEffects(ask.later.get(0)) && !RouteRows.clicks(ask.later.get(room))) room++;
        boolean clickBehind = room > 0 && room < ask.later.size() && RouteRows.clicks(ask.later.get(room));
        most = ask.sweeps && clickBehind ? room - 1 : room;
        List<InputRow> all = new ArrayList<InputRow>(ask.old);
        all.addAll(behind());
        mostTurn = ask.shortens || ask.smooths ? Math.max(RouteWinding.MOST, RouteWinding.largest(all, from.yaw, 0, all.size())) : Double.POSITIVE_INFINITY;
    }

    boolean levels(List<InputRow> route, List<InputRow> after) {
        List<InputRow> all = new ArrayList<InputRow>(route);
        all.addAll(after);
        return RouteWinding.level(all, from.yaw, route.size(), old.yaws[0], (double) old.yaws[0] - ask.end.yaw, mostTurn) != RouteWinding.Result.IMPOSSIBLE;
    }

    List<InputRow> behind() {
        return ask.later.subList(0, most);
    }

    List<InputRow> turned(Played route) {
        InputRow next = ask.later.get(0).copy();
        double shift = (double) ask.end.yaw - route.end().yaw;
        if (shift != 0.0 && !next.isYawLocked()) next.setYaw((float) ((next.getYaw() == null ? 0.0 : next.getYaw()) + shift));
        List<InputRow> after = new ArrayList<InputRow>();
        after.add(next);
        return after;
    }

    boolean lands(Played route, FastWorld[] later) {
        List<InputRow> rows = RouteRows.copies(ask.later);
        rows.set(0, turned(route).get(0));
        FastPlayer from = route.end().copy();
        RouteRows.affect(from, rows.get(0));
        Played now = RouteRows.play(rows, from, later);
        for (int i = 1; i < now.states.length; i++) {
            if (now.states[i].onGround != old.states[i].onGround) return false;
        }
        return true;
    }

    Fit fit(List<InputRow> rows, Played route, FastWorld[] before, FastWorld[] later, boolean patient, BooleanSupplier stopped) {
        long began = System.nanoTime();
        BooleanSupplier late = () -> stopped.getAsBoolean() || System.nanoTime() - began > (patient ? PATIENT_NANOS : 2L * LOOK_NANOS);
        Fit best = null;
        int tried = -1;
        for (int wanted : patient ? MORE_LEADS : LEADS) {
            int lead = Math.min(wanted, clicks == null ? rows.size() : clicks.behind);
            if (late.getAsBoolean() || best != null && (best.calm() || System.nanoTime() - began > LOOK_NANOS)) break;
            if (lead == tried) continue;
            tried = lead;
            Fit fit = new Joined(rows, route, before, later, lead).fit(late);
            if (fit != null && fit.beats(best)) best = fit;
        }
        return best == null && ends(route.end(), old.states[0]) ? new Fit(rows, turned(route), 0.0, 0) : best;
    }

    private static boolean ends(FastPlayer p, FastPlayer q) {
        return near(p, q, SAME) && Math.abs(p.motionX - q.motionX) <= SAME && Math.abs(p.motionZ - q.motionZ) <= SAME
                && Math.abs(p.posY - q.posY) <= SAME && p.sprinting == q.sprinting;
    }

    private int broken(FastPlayer[] states, int lead) {
        int broken = 0;
        for (int i = 0; i < Math.min(ask.held.size(), states.length - lead - 1); i++) {
            for (Constraint c : ask.held.get(i)) {
                if (meets(c, old.states[i + 1]) && !meets(c, states[lead + i + 1])) broken++;
            }
        }
        return broken;
    }

    private static boolean meets(Constraint c, FastPlayer p) {
        return ConstraintShapes.satisfied(c, new Vec3dCore(p.posX, p.posY, p.posZ));
    }

    private static boolean near(FastPlayer p, FastPlayer q, double within) {
        return p.onGround == q.onGround && Math.abs(p.posX - q.posX) <= within && Math.abs(p.posZ - q.posZ) <= within;
    }

    interface Calmer {
        void calm(RouteEngine.Task task, Path way, RouteEngine.Found found);
    }

    void calm(Fit fit, RouteEngine.Task task, float turnBefore, FastWorld[] later, Calmer calmer, Predicate<Fit> found) {
        int n = fit.route.size();
        FastWorld[] before = task.worlds == null ? new FastWorld[]{task.world} : task.worlds;
        Joined whole = new Joined(fit.route, RouteRows.play(fit.route, from, before), before, later, n);
        Played now = whole(fit, whole.worlds);
        Path all = new Path(now.keys, now.yaws, turnBefore, n, goal.region());
        double[] best = {RouteCalmed.worth(task, all)};
        if (ask.smooths) {
            Played were = whole(new Fit(ask.old, ask.later.subList(0, 1), 0.0, 0), whole.worlds);
            best[0] = Math.min(best[0], RouteJob.NOTICED * RouteCalmed.worth(task, all.with(were.keys, were.yaws)));
        }
        for (int room : ROOMS) {
            int rest = Math.min(most, Math.max(1, fit.ticks()) + room);
            RouteEngine.Task on = task.to(new RouteSpot(old.states[rest]), whole.worlds, from, () -> 0, () -> false).on(task.threads);
            Path way = new Path(Arrays.copyOf(now.keys, n + rest), FacingTurn.unwound(from.yaw, Arrays.copyOf(now.yaws, n + rest)), turnBefore, n, goal.region(), clicks == null ? null : clicks.views, behind(now, n, rest));
            double bar = best[0] - (room == 0 ? 0.0 : CLEARLY * RouteCalmed.worth(on, way));
            calmer.calm(on, way, (keys, yaws) -> {
                Fit next = whole.closed(keys, yaws, task::over, false);
                if (next == null || next.broken > fit.broken) return false;
                Played then = whole(next, whole.worlds);
                double worth = RouteCalmed.worth(task, all.with(then.keys, then.yaws));
                if (worth >= Math.min(best[0], bar) || !found.test(next)) return false;
                best[0] = worth;
                return true;
            });
        }
    }

    private Behind behind(Played now, int n, int rest) {
        int from = n + rest;
        int to = Math.min(now.keys.length, from + SEEN_BEHIND);
        double[][] place = new double[2][to - from];
        for (int t = from; t < to; t++) {
            place[0][t - from] = now.states[t + 1].posX;
            place[1][t - from] = now.states[t + 1].posZ;
        }
        return new Behind(new RouteSpot(old.states[rest - 1]).region(), Arrays.copyOfRange(now.keys, from, to), Arrays.copyOfRange(now.yaws, from, to), place);
    }

    private Played whole(Fit fit, FastWorld[] worlds) {
        List<InputRow> rows = new ArrayList<InputRow>(fit.route);
        rows.addAll(fit.after);
        rows.addAll(ask.later.subList(fit.after.size(), Math.max(fit.after.size(), most)));
        return RouteRows.play(rows, from, worlds);
    }

    private static double apart(FastPlayer p, FastPlayer q) {
        return Math.max(Math.max(Math.abs(p.posX - q.posX), Math.abs(p.posZ - q.posZ)), Math.max(Math.abs(p.motionX - q.motionX), Math.abs(p.motionZ - q.motionZ)));
    }

    static final class Fit {
        final List<InputRow> route;
        final List<InputRow> after;
        final double turn;
        private final int broken;

        private Fit(List<InputRow> route, List<InputRow> after, double turn, int broken) {
            this.route = route;
            this.after = after;
            this.turn = turn;
            this.broken = broken;
        }

        boolean calm() {
            return turn <= CALM && broken == 0;
        }

        private boolean beats(Fit other) {
            return other == null || broken < other.broken || broken == other.broken && turn < other.turn;
        }

        int ticks() {
            return after.size() - 1;
        }
    }

    private final class Joined {
        private final int lead;
        private final int skipped;
        private final List<InputRow> rows;
        private final int[] keys;
        private final float[] yaws;
        private final FastPlayer[] states;
        private final FastWorld[] worlds;
        private final FastWorld[] before;
        private final FastWorld[] later;
        private final FastPlayer start;
        private final FastPlayer came;

        Joined(List<InputRow> found, Played route, FastWorld[] before, FastWorld[] later, int lead) {
            this.lead = lead;
            this.before = before;
            this.later = later;
            skipped = found.size() - lead;
            rows = new ArrayList<InputRow>(found);
            rows.addAll(ask.later);
            keys = Arrays.copyOf(Arrays.copyOfRange(route.keys, skipped, found.size()), lead + old.keys.length);
            System.arraycopy(old.keys, 0, keys, lead, old.keys.length);
            yaws = Arrays.copyOf(Arrays.copyOfRange(route.yaws, skipped, found.size()), lead + old.yaws.length);
            System.arraycopy(old.yaws, 0, yaws, lead, old.yaws.length);
            states = Arrays.copyOf(Arrays.copyOfRange(route.states, skipped, found.size()), lead + old.states.length);
            System.arraycopy(old.states, 0, states, lead, old.states.length);
            worlds = new FastWorld[states.length];
            for (int i = 0; i < worlds.length; i++) {
                worlds[i] = i < lead ? before[Math.min(before.length - 1, skipped + i)] : later[Math.min(later.length - 1, i - lead)];
            }
            came = route.end().copy();
            RouteRows.affect(came, ask.later.get(0));
            start = lead == 0 ? came : route.states[skipped];
        }

        Fit fit(BooleanSupplier late) {
            Fit best = null;
            int least = 1;
            for (int again = 0; again < AGAIN && least <= most && !late.getAsBoolean(); again++) {
                RowsReturn.Result back = RowsReturn.back(worlds, start.copy(), keys, yaws, states, lead, came, lead + least, lead + most, late);
                if (back.keys == null) break;
                least = back.ticks - lead + 1 + 2 * again;
                Fit fit = written(back.keys, back.yaws, back.ticks, late, false);
                if (fit == null || ask.smooths && fit.broken > 0) continue;
                if (fit.beats(best)) best = fit;
                if (best.calm()) break;
            }
            return best;
        }

        private Fit closed(int[] newKeys, float[] newYaws, BooleanSupplier late, boolean again) {
            int n = newKeys.length;
            int[] allKeys = keys.clone();
            float[] allYaws = yaws.clone();
            FastPlayer[] all = states.clone();
            System.arraycopy(newKeys, 0, allKeys, 0, n);
            System.arraycopy(newYaws, 0, allYaws, 0, n);
            FastPlayer[] played = ModelReplay.states(worlds, 0, start, newKeys, newYaws);
            FastPlayer p = played[n];
            System.arraycopy(played, 0, all, 0, n);
            Fit plain = written(newKeys, newYaws, n, late, true);
            if (plain != null && plain.broken == 0) return plain;
            for (int k = 0; k < NUDGED.length + WINDOWS.length; k++) {
                boolean nudges = k < NUDGED.length;
                int window = nudges ? NUDGED[k] : WINDOWS[k - NUDGED.length];
                int s = Math.max(0, n - window);
                FastWorld[] seen = Arrays.copyOfRange(worlds, s, worlds.length);
                FastPlayer begins = s == n ? p.copy() : all[s].copy();
                int[] keysOn = Arrays.copyOfRange(allKeys, s, allKeys.length);
                float[] yawsOn = Arrays.copyOfRange(allYaws, s, allYaws.length);
                FastPlayer[] statesOn = Arrays.copyOfRange(all, s, all.length);
                RowsReturn.Result back = nudges ? RowsReturn.nudged(seen, begins, keysOn, yawsOn, statesOn, n - s, p, lead + most - s, RowsReturn.CLOSE, late)
                        : RowsReturn.back(seen, begins, keysOn, yawsOn, statesOn, n - s, p, n - s, lead + most - s, RowsReturn.CLOSE, late);
                if (back.keys == null) continue;
                System.arraycopy(back.keys, 0, allKeys, s, back.ticks);
                System.arraycopy(back.yaws, 0, allYaws, s, back.ticks);
                Fit fit = written(allKeys, allYaws, s + back.ticks, late, again);
                if (fit != null && fit.broken == 0) return fit;
                System.arraycopy(newKeys, 0, allKeys, 0, n);
                System.arraycopy(newYaws, 0, allYaws, 0, n);
            }
            return plain;
        }

        private float before(int i) {
            return i == lead ? ask.end.yaw : i == 0 ? start.yaw : yaws[i - 1];
        }

        private Fit written(int[] newKeys, float[] newYaws, int ticks, BooleanSupplier late, boolean again) {
            List<InputRow> all = RouteRows.copies(rows.subList(skipped, rows.size()));
            float facing = start.yaw;
            double largest = 0.0;
            for (int i = 0; i <= Math.min(ticks, keys.length - 1); i++) {
                InputRow row = all.get(i);
                if (i < ticks) RouteRows.press(row, newKeys[i]);
                float want = i < ticks ? newYaws[i] : yaws[i];
                boolean wasSpin = FacingTurn.isSpin(before(i), yaws[i]);
                if (i < ticks && !wasSpin && FacingTurn.isSpin(facing, want)) want = FacingTurn.follow(facing, want);
                float turn = FacingTurn.by(facing, want);
                if (i > 0) largest = Math.max(largest, Math.abs(Math.IEEEremainder(turn, 360.0)));
                row.setYaw(row.isYawLocked() ? Float.valueOf(want) : turn == 0.0F ? null : Float.valueOf(turn));
                facing = row.isYawLocked() ? want : facing + turn;
            }
            List<InputRow> route = RouteRows.copies(rows.subList(0, skipped));
            FastPlayer begins = start;
            if (ticks < keys.length) {
                List<InputRow> whole = new ArrayList<InputRow>(route);
                whole.addAll(all);
                double turnWas = (double) yaws[ticks] - before(ticks);
                RouteWinding.Result level = RouteWinding.level(whole, from.yaw, skipped + ticks, yaws[ticks], turnWas, mostTurn);
                if (level == RouteWinding.Result.IMPOSSIBLE) return null;
                if (level == RouteWinding.Result.TURNED) {
                    begins = RouteRows.play(route, from, before).end();
                    if (lead == 0) RouteRows.affect(begins, ask.later.get(0));
                    largest = RouteWinding.largest(whole, from.yaw, 1, skipped + ticks + 1);
                }
            }
            Played played = RouteRows.play(all, begins, worlds);
            if (begins != start && !again && ticks > 0 && apart(played.states[ticks], states[ticks]) > RowsReturn.SAME) {
                List<InputRow> found = new ArrayList<InputRow>(route);
                found.addAll(all.subList(0, lead));
                Joined turned = new Joined(found, RouteRows.play(found, from, before), before, later, lead);
                return turned.closed(Arrays.copyOf(played.keys, ticks), Arrays.copyOf(played.yaws, ticks), late, true);
            }
            if (lead > 0 && !goal.reached(played.probe(lead, worlds[0]))) return null;
            if (skipped == 0 && clicks != null && !clicks.aims(all, played)) return null;
            for (int i = lead + 1; i < played.states.length; i++) {
                if (!near(played.states[i], states[i], i < ticks ? Double.POSITIVE_INFINITY : ask.sweeps ? SWEEP_STAYS : STAYS) || Math.abs(played.states[i].posY - states[i].posY) > SAME) return null;
            }
            route.addAll(all.subList(0, lead));
            return new Fit(route, all.subList(lead, Math.min(all.size(), ticks + 1)), largest, broken(played.states, lead));
        }
    }
}
