package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRest;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class RowsLoops {

    private static final int LEAST = 20;
    private static final double BESIDE = 1.0;
    private static final double AWAY = 1.5;
    private static final double STEP = 0.1;
    private static final double CARRY = 2.0;
    private static final int STEERED = 400;
    private static final int LINED = 24;
    private static final long LINE_NANOS = 100_000_000L;
    private static final int HOPPED = 6;
    private static final int HOP_TICKS = 60;
    private static final double NEAR = 0.1;
    private static final long HOP_NANOS = 400_000_000L;
    private static final long HOPS_NANOS = 800_000_000L;

    private final FastWorld[] worlds;
    private final BooleanSupplier over;
    private final RouteEngine.Found found;
    private final HopScenes scenes = new HopScenes();
    private final Map<Integer, HopRest> rests = new HashMap<Integer, HopRest>();

    private static final class Pair {
        private final int first;
        private final int second;
        private final double off;

        private Pair(int first, int second, double off) {
            this.first = first;
            this.second = second;
            this.off = off;
        }

        private double worth() {
            return second - first - off / STEP;
        }
    }

    RowsLoops(FastWorld world, BooleanSupplier over, RouteEngine.Found found) {
        worlds = new FastWorld[]{world};
        this.over = over;
        this.found = found;
    }

    boolean cuts(Played way) {
        List<Pair> pairs = pairs(way);
        for (int i = 0; i < Math.min(STEERED, pairs.size()) && !over.getAsBoolean(); i++) {
            if (steers(way, pairs.get(i))) return true;
        }
        Set<Integer> asked = new HashSet<Integer>();
        for (int i = 0, lined = 0; i < pairs.size() && lined < LINED && !over.getAsBoolean(); i++) {
            Pair pair = pairs.get(i);
            int from = landing(way.states, pair.first);
            int to = landing(way.states, pair.second);
            if (to - pair.first < LEAST || !asked.add(from * way.states.length + to)) continue;
            lined++;
            if (lines(way, from, pair.first, to)) return true;
        }
        return false;
    }

    boolean hops(Played way) {
        List<Pair> pairs = pairs(way);
        Set<Integer> asked = new HashSet<Integer>();
        long until = System.nanoTime() + HOPS_NANOS;
        for (int i = 0; i < pairs.size() && asked.size() < HOPPED && System.nanoTime() < until && !over.getAsBoolean(); i++) {
            Pair pair = pairs.get(i);
            int to = slowest(way.states, pair);
            if (asked.add(landing(way.states, pair.first) * way.states.length + to) && hops(way, pair.first, to)) return true;
        }
        return false;
    }

    private static List<Pair> pairs(Played way) {
        List<Pair> out = new ArrayList<Pair>();
        FastPlayer[] states = way.states;
        for (int i = 0; i < states.length; i++) {
            for (int j = i + LEAST; j < states.length && states[i].onGround; j++) {
                if (meets(states[i], states[j])) out.add(new Pair(i, j, off(states[i], states[j])));
            }
        }
        out.sort(Comparator.comparingDouble((Pair pair) -> -pair.worth()));
        return out;
    }

    private static boolean meets(FastPlayer p, FastPlayer q) {
        return q.onGround && Math.abs(p.posX - q.posX) < BESIDE && p.isLevelWith(q) && Far.of(p.posX - q.posX, p.posZ - q.posZ) < BESIDE;
    }

    private static double off(FastPlayer p, FastPlayer q) {
        return Far.of(p.posX - q.posX, p.posZ - q.posZ) + CARRY * Far.of(p.motionX - q.motionX, p.motionZ - q.motionZ);
    }

    static List<int[]> longest(FastPlayer[] states, NavigableSet<Integer> events) {
        List<int[]> out = new ArrayList<int[]>();
        for (int i = 0; i < states.length; i++) {
            Integer event = events.higher(i);
            int most = event == null ? states.length - 1 : event;
            for (int j = most; j >= i + LEAST && states[i].onGround; j--) {
                if (!meets(states[i], states[j])) continue;
                if (leaves(states, i, j)) out.add(new int[]{i, j});
                break;
            }
        }
        out.sort(Comparator.comparingInt((int[] loop) -> loop[0] - loop[1]));
        return out;
    }

    private static boolean leaves(FastPlayer[] states, int from, int to) {
        for (int i = from; i < to; i++) {
            if (Far.of(states[i].posX - states[from].posX, states[i].posZ - states[from].posZ) + Math.abs(states[i].posY - states[from].posY) > AWAY) return true;
        }
        return false;
    }

    private static int landing(FastPlayer[] states, int at) {
        int t = at;
        while (t > 0 && !(states[t].onGround && !states[t - 1].onGround)) t--;
        return t;
    }

    private static int slowest(FastPlayer[] states, Pair pair) {
        int out = pair.second;
        for (int t = pair.second - 1; t - pair.first >= LEAST && states[t].onGround; t--) {
            if (speed(states[t]) < speed(states[out])) out = t;
        }
        for (int t = pair.second + 1; t < states.length && states[t].onGround; t++) {
            if (speed(states[t]) <= speed(states[out])) out = t;
        }
        return out;
    }

    private static double speed(FastPlayer p) {
        return Far.of(p.motionX, p.motionZ);
    }

    private boolean hops(Played way, int from, int to) {
        FastPlayer start = way.states[from].copy();
        FastPlayer end = way.states[to];
        start.follows = false;
        long until = System.nanoTime() + HOP_NANOS;
        BooleanSupplier stopped = () -> System.nanoTime() > until || over.getAsBoolean();
        NearGoal goal = new NearGoal(end.posX, end.posY, end.posZ, NEAR);
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], worlds, start, goal, 1, () -> Math.min(HOP_TICKS, to - from), stopped, Thread::new);
        return new RouteHops(scenes).search(task, (keys, yaws) -> joins(way, from, keys, yaws, to));
    }

    private boolean joins(Played way, int from, int[] keys, float[] yaws, int to) {
        int[] allKeys = Arrays.copyOf(way.keys, from + keys.length);
        float[] allYaws = Arrays.copyOf(way.yaws, from + keys.length);
        System.arraycopy(keys, 0, allKeys, from, keys.length);
        System.arraycopy(yaws, 0, allYaws, from, keys.length);
        return allKeys.length < to && joined(way, allKeys, allYaws, new Played(keys, yaws, way.states[from], worlds).end(), to);
    }

    private boolean steers(Played way, Pair pair) {
        FastPlayer p = way.states[pair.first].copy();
        p.follows = false;
        return joined(way, Arrays.copyOf(way.keys, pair.first), Arrays.copyOf(way.yaws, pair.first), p, pair.second);
    }

    private boolean joined(Played way, int[] keys, float[] yaws, FastPlayer p, int at) {
        int n = way.keys.length;
        FastWorld[] seen = new FastWorld[Math.max(1, n - at) + 1];
        Arrays.fill(seen, worlds[0]);
        RowsReturn.Result back = at == n ? null : RowsReturn.after(seen, p.copy(), way.keys, way.yaws, way.states, at, over);
        if (back != null && back.keys == null) return false;
        int size = keys.length + n - at;
        int[] allKeys = Arrays.copyOf(keys, size);
        float[] allYaws = Arrays.copyOf(yaws, size);
        System.arraycopy(way.keys, at, allKeys, keys.length, n - at);
        System.arraycopy(FacingTurn.turned(p.yaw, Arrays.copyOfRange(way.yaws, at, n)), 0, allYaws, keys.length, n - at);
        if (back != null) {
            System.arraycopy(back.keys, 0, allKeys, keys.length, back.keys.length);
            System.arraycopy(back.yaws, 0, allYaws, keys.length, back.yaws.length);
        }
        return found.take(allKeys, allYaws);
    }

    private boolean lines(Played way, int from, int first, int to) {
        if (from == first) from = landing(way.states, Math.max(0, first - 1));
        int start = from;
        long until = System.nanoTime() + LINE_NANOS;
        BooleanSupplier stopped = () -> System.nanoTime() > until || over.getAsBoolean();
        HopRest rest = rests.computeIfAbsent(to, at -> new HopRest(scenes, worlds[0], way.states, at, null));
        boolean[] taken = {false};
        rest.joins(Arrays.copyOfRange(way.states, start, first + 1), stopped, (keys, yaws, rejoined) -> {
            int then = to + rejoined;
            taken[0] = then <= way.keys.length && joins(way, start, keys, yaws, then);
            return taken[0];
        });
        return taken[0];
    }
}
