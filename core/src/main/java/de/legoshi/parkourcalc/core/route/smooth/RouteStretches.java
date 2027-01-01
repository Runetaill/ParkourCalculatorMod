package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeldViews;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Behind;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Path;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.IntStream;

final class RouteStretches {

    static final int LONG = 300;
    private static final int SHORTEST = 40;
    private static final int SIZE = 80;
    private static final int LONGEST = 160;
    private static final int TAIL = 20;
    private static final int SEEN_BEHIND = 12;
    private static final int KEPT = 4;
    private static final long[] NANOS = {1_000_000_000L, 3_000_000_000L, 8_000_000_000L};
    private static final int[] NUDGED = {20, 40, 10, 80};
    private static final int[] WINDOWS = {10, 20, 35};
    private static final int[] LEADS = {8, 16, 28, 5};
    private static final double STAYS = 2.0e-3;
    private static final double HEIGHT = 1.0e-6;
    private static final double LEAST = 0.05;

    private static final class Way {
        final int[] keys;
        final float[] yaws;
        final FastPlayer[] states;

        Way(int[] keys, float[] yaws, FastPlayer[] states) {
            this.keys = keys;
            this.yaws = yaws;
            this.states = states;
        }
    }

    private static final class Stretch {
        final int from;
        final int to;
        final double rough;

        Stretch(int from, int to, double rough) {
            this.from = from;
            this.to = to;
            this.rough = rough;
        }

        double share(double tried) {
            return rough * (to - from) / (2.0 + tried);
        }
    }

    private final RouteEngine.Task task;
    private final Path path;
    private final RouteEngine.Found calmer;
    private final int round;
    private final int n;
    private final FastWorld[] worlds;
    private final int[] spins;
    private final RouteSwings swings;
    private volatile Way now;

    RouteStretches(RouteEngine.Task task, Path path, RouteEngine.Found calmer, int round) {
        this.task = task;
        this.path = path;
        this.calmer = calmer;
        this.round = round;
        n = path.keys.length;
        worlds = task.worlds == null ? new FastWorld[]{task.world} : task.worlds;
        spins = task.origin().follows ? new int[0] : FacingTurn.spins(task.origin().yaw, path.yaws);
        now = played(path.keys, path.yaws, true);
        swings = new RouteSwings(task.origin().yaw, path);
    }

    void calm() {
        for (int pass = Math.min(round, NANOS.length - 1); pass < NANOS.length && !task.over(); pass++) {
            List<Stretch> tries = tries(stretches((round + pass) * (SIZE + TAIL) / 2 % (SIZE + TAIL)), task.threads);
            long nanos = NANOS[pass];
            int seed = (round * NANOS.length + pass) * n;
            AtomicInteger next = new AtomicInteger();
            Runnable lane = () -> {
                for (int at = next.getAndIncrement(); at < tries.size() && !task.over(); at = next.getAndIncrement()) {
                    calm(tries.get(at), nanos, seed + at);
                }
            };
            List<Thread> beside = new ArrayList<Thread>();
            while (beside.size() + 1 < task.threads) beside.add(task.beside(lane));
            lane.run();
            try {
                for (Thread thread : beside) thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static List<Stretch> tries(List<Stretch> stretches, int threads) {
        List<Stretch> out = new ArrayList<Stretch>(stretches);
        double[] tried = new double[stretches.size()];
        while (!stretches.isEmpty() && out.size() < threads) {
            int most = 0;
            for (int k = 0; k < tried.length; k++) {
                most = stretches.get(k).share(tried[k]) > stretches.get(most).share(tried[most]) ? k : most;
            }
            tried[most]++;
            out.add(stretches.get(most));
        }
        return out;
    }

    private List<Stretch> stretches(int first) {
        Way way = now;
        List<Stretch> out = new ArrayList<Stretch>();
        for (int from = stands(way, first, first, n); from >= 0 && from < n; ) {
            int to = n - from <= SIZE + SHORTEST ? n : stands(way, from + SIZE, from + SHORTEST, Math.min(n, from + LONGEST));
            if (to > 0) out.add(new Stretch(from, to, worth(way, from, to) / (to - from)));
            int next = (to > 0 ? to : from + SIZE) + TAIL;
            from = stands(way, next, next, n);
        }
        out.sort((c, d) -> Double.compare(d.rough, c.rough));
        return out;
    }

    private static int stands(Way way, int at, int least, int most) {
        for (int off = 0; off <= Math.max(at - least, most - at); off++) {
            if (at + off < most && way.states[at + off].onGround) return at + off;
            if (at - off >= least && at - off < most && way.states[at - off].onGround) return at - off;
        }
        return -1;
    }

    private void calm(Stretch s, long nanos, int seed) {
        Way way = now;
        boolean last = s.to == n;
        RouteGoal goal = last ? task.goal : new RouteSpot(way.states[s.to]);
        FastWorld[] seen = Arrays.copyOfRange(worlds, Math.min(s.from, worlds.length - 1), worlds.length);
        RouteEngine.Task on = task.to(goal, seen, way.states[s.from], () -> 0, () -> false);
        boolean middle = path.middle != null && path.middleTick > s.from && path.middleTick <= s.to;
        Path part = new Path(Arrays.copyOfRange(way.keys, s.from, s.to), Arrays.copyOfRange(way.yaws, s.from, s.to), turnBefore(way, s.from),
                middle ? path.middleTick - s.from : 0, middle ? path.middle : null, Views.of(path.views, way, s), last ? path.behind : behind(way, s.to), came(way, s.from));
        List<Path> found = new ArrayList<Path>();
        double[] best = {RouteCalmed.worth(on, part)};
        RouteSwings tame = new RouteSwings(way.states[s.from].yaw, part);
        RouteSmoother.Task calms = RouteCalmed.on(on, part, nanos);
        RouteSmoother.Better better = (keys, yaws) -> {
            Path next = part.with(keys, FacingTurn.unwound(way.states[s.from].yaw, yaws));
            double worth = RouteCalmed.worth(on, next);
            if (worth >= best[0] || !tame.allows(next) || !calms.lands(keys, next.yaws)) return false;
            best[0] = worth;
            tame.shows(next);
            found.add(next);
            return true;
        };
        new RouteCalm(seed).smooth(calms, better);
        if (!found.isEmpty()) RouteCalmed.shakes(on, found.get(found.size() - 1), seed, better);
        for (int i = found.size() - 1; i >= Math.max(0, found.size() - KEPT) && !joins(s, way.states[s.from], found.get(i)); i--) {
            if (task.over()) return;
        }
    }

    private synchronized boolean joins(Stretch s, FastPlayer start, Path part) {
        Way old = now;
        int[] keys = old.keys.clone();
        float[] yaws = old.yaws.clone();
        System.arraycopy(part.keys, 0, keys, s.from, part.keys.length);
        System.arraycopy(part.yaws, 0, yaws, s.from, part.yaws.length);
        FastPlayer[] all = old.states.clone();
        System.arraycopy(ModelReplay.states(worlds, s.from, start, part.keys, part.yaws), 0, all, s.from, part.keys.length);
        Way in = mended(new Way(keys, yaws, all), played(keys, yaws, false), s.from + 1, s.to);
        if (in == null) return false;
        keys = in.keys;
        yaws = in.yaws;
        if (takes(old, s.from, s.to, keys, yaws)) return true;
        if (s.to == n) return false;
        FastPlayer came = in.states[s.to];
        System.arraycopy(in.states, s.from, all, s.from, part.keys.length);
        for (int k = 0; k < NUDGED.length + WINDOWS.length && !task.over(); k++) {
            boolean nudges = k < NUDGED.length;
            int since = Math.max(s.from, s.to - (nudges ? NUDGED[k] : WINDOWS[k - NUDGED.length]));
            int until = Math.min(n, s.to + TAIL);
            FastWorld[] seen = worlds(since, until);
            int[] keysOn = Arrays.copyOfRange(keys, since, until);
            float[] yawsOn = Arrays.copyOfRange(yaws, since, until);
            FastPlayer[] statesOn = Arrays.copyOfRange(all, since, until + 1);
            RowsReturn.Result back = nudges ? RowsReturn.nudged(seen, all[since].copy(), keysOn, yawsOn, statesOn, s.to - since, came, until - since, RowsReturn.CLOSE, task::over)
                    : RowsReturn.back(seen, all[since].copy(), keysOn, yawsOn, statesOn, s.to - since, came, s.to - since, until - since, RowsReturn.CLOSE, task::over);
            if (back.keys == null) continue;
            int[] nextKeys = keys.clone();
            float[] nextYaws = yaws.clone();
            System.arraycopy(back.keys, 0, nextKeys, since, back.ticks);
            System.arraycopy(back.yaws, 0, nextYaws, since, back.ticks);
            if (takes(old, s.from, since + back.ticks, nextKeys, nextYaws)) return true;
        }
        return false;
    }

    private boolean takes(Way old, int from, int to, int[] keys, float[] yaws) {
        Way next = mended(old, played(keys, yaws, false), to, n);
        if (next == null && spins.length > 0) next = mended(old, played(keys, yaws, true), to, n);
        if (next == null) return false;
        int seen = Math.min(n, to + SEEN_BEHIND);
        if (worth(next, from, seen) > worth(old, from, seen) - LEAST || path.views != null && !path.views.holds(next.keys, next.states, next.yaws)) return false;
        Path calm = path.with(next.keys, next.yaws);
        if (!swings.allows(calm) || !RouteCalmed.on(task, calm, 0L).lands(next.keys, next.yaws) || !calmer.take(next.keys, next.yaws)) return false;
        swings.shows(calm);
        now = next;
        return true;
    }

    private Way mended(Way old, Way next, int from, int to) {
        for (int apart = apart(old, next, from, to); apart < to; ) {
            next = further(old, next, from, to, apart);
            if (next == null) return null;
            apart = apart(old, next, from, to);
        }
        return next;
    }

    private static int apart(Way old, Way next, int from, int to) {
        for (int t = from; t < to; t++) {
            FastPlayer p = next.states[t];
            FastPlayer q = old.states[t];
            if (p.onGround != q.onGround || Math.abs(p.posY - q.posY) > HEIGHT || Math.abs(p.posX - q.posX) > STAYS || Math.abs(p.posZ - q.posZ) > STAYS) return t;
        }
        return to;
    }

    private Way further(Way old, Way next, int from, int to, int apart) {
        Way best = null;
        int far = apart;
        for (int lead : LEADS) {
            int since = Math.max(from, apart - lead);
            int until = Math.min(to, apart + TAIL);
            RowsReturn.Result back = RowsReturn.back(worlds(since, until), next.states[since].copy(), Arrays.copyOfRange(old.keys, since, until),
                    Arrays.copyOfRange(next.yaws, since, until), Arrays.copyOfRange(old.states, since, until + 1), 0, null, 1, until - since, RowsReturn.SAME, task::over);
            if (back.keys == null) continue;
            int[] keys = next.keys.clone();
            float[] yaws = next.yaws.clone();
            System.arraycopy(back.keys, 0, keys, since, back.ticks);
            System.arraycopy(back.yaws, 0, yaws, since, back.ticks);
            Way tried = played(keys, yaws, spins.length > 0);
            int then = apart(old, tried, from, to);
            if (then > far) {
                far = then;
                best = tried;
            }
            if (far == to) break;
        }
        return best;
    }

    private FastWorld[] worlds(int from, int to) {
        return IntStream.range(from, to).mapToObj(t -> ModelReplay.at(worlds, t)).toArray(FastWorld[]::new);
    }

    private Way played(int[] keys, float[] yaws, boolean spun) {
        FastPlayer origin = task.origin();
        float[] turned = spun && spins.length > 0 ? FacingTurn.followed(origin.yaw, yaws, spins, n) : FacingTurn.unwound(origin.yaw, yaws);
        return new Way(keys, turned, ModelReplay.states(worlds, 0, origin, keys, turned));
    }

    private double worth(Way way, int from, int to) {
        FastPlayer origin = way.states[from].copy();
        origin.turnRate = turnBefore(way, from);
        return RouteStyle.whole(origin, Arrays.copyOfRange(way.yaws, from, to), Arrays.copyOfRange(way.keys, from, to), Arrays.copyOfRange(way.states, from, to + 1), null, came(way, from));
    }

    private float turnBefore(Way way, int at) {
        if (at == 0) return path.turnBefore;
        return way.yaws[at - 1] - (at == 1 ? way.states[0].yaw : way.yaws[at - 2]);
    }

    private double[][] came(Way way, int to) {
        if (to == 0) return path.came;
        int from = Math.max(0, to - RouteStyle.STRAIGHT_TICKS);
        double[][] out = new double[2][to - from];
        for (int t = from; t < to; t++) {
            out[0][t - from] = way.states[t].posX;
            out[1][t - from] = way.states[t].posZ;
        }
        return out;
    }

    private Behind behind(Way way, int from) {
        int to = Math.min(n, from + SEEN_BEHIND);
        double[][] place = new double[2][to - from];
        for (int t = from; t < to; t++) {
            place[0][t - from] = way.states[t + 1].posX;
            place[1][t - from] = way.states[t + 1].posZ;
        }
        return new Behind(new RouteSpot(way.states[from - 1]).region(), Arrays.copyOfRange(way.keys, from, to), Arrays.copyOfRange(way.yaws, from, to), place);
    }

    private static final class Views implements HeldViews {
        private final HeldViews whole;
        private final Way way;
        private final Stretch s;
        private final int[] own;

        private Views(HeldViews whole, Way way, Stretch s, int[] own) {
            this.whole = whole;
            this.way = way;
            this.s = s;
            this.own = own;
        }

        static Views of(HeldViews whole, Way way, Stretch s) {
            int[] all = whole == null ? new int[0] : whole.ticks();
            int[] own = IntStream.range(0, all.length).filter(i -> all[i] >= s.from && all[i] <= s.to).toArray();
            return own.length == 0 ? null : new Views(whole, way, s, own);
        }

        @Override
        public int[] ticks() {
            int[] all = whole.ticks();
            return Arrays.stream(own).map(i -> all[i] - s.from).toArray();
        }

        @Override
        public double[][] spots(FastPlayer[] states) {
            double[][] all = whole.spots(joined(states));
            return Arrays.stream(own).mapToObj(i -> all[i]).toArray(double[][]::new);
        }

        @Override
        public void aims(double[][] looks, FastPlayer[] states, float[] yaws) {
            double[][] all = new double[way.keys.length][];
            whole.aims(all, joined(states), joined(yaws));
            for (int t = 0; t < looks.length; t++) {
                looks[t] = all[s.from + t] == null ? looks[t] : all[s.from + t];
            }
        }

        @Override
        public boolean holds(int[] keys, FastPlayer[] states, float[] yaws) {
            int[] all = way.keys.clone();
            System.arraycopy(keys, 0, all, s.from, keys.length);
            return whole.holds(all, joined(states), joined(yaws));
        }

        private FastPlayer[] joined(FastPlayer[] states) {
            FastPlayer[] all = way.states.clone();
            System.arraycopy(states, 0, all, s.from, states.length);
            return all;
        }

        private float[] joined(float[] yaws) {
            float[] all = way.yaws.clone();
            System.arraycopy(yaws, 0, all, s.from, yaws.length);
            return all;
        }
    }
}
