package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;

public final class HopNear {

    private static final double[] SLACKS = {0.002, 0.02, 0.15};
    private static final double AROUND = 1.5;
    private static final double SEED_NANOS = 2.0e8;
    private static final double SEED_TICKS = 16.0;
    private static final double STEP_NANOS = 3.0e8;
    private static final double STEP_TICKS = 28.0;
    private static final double OTHERS = 2.3;
    private static final double LOOSER = 0.7;
    private static final double LONGER = 4.0;
    private static final double MOST_NANOS = 1.0e10;
    private static final double MOST_COST = 6.0e10;
    private static final double BARE = 0.1;
    private static final double FELT = 0.01;
    private static final double CLOSER = 0.95;
    private static final double CLOSE = 0.9;
    private static final double SAFER = 1.0e-3;
    private static final double DUE = 1.0e-3;
    private static final double WAITS = 4.0;
    private static final int LONGEST = 32;
    private static final int TRIES = 3;
    private static final long EXACT_NANOS = 4_000_000_000L;
    private static final int GONE = 99;

    private static final class Way {
        private final HopTail tail;
        private final HopNode[] line;
        private final double miss;
        private final double[][][] spots;
        private final double[] weight;

        private Way(HopTail tail, double miss, double[][][] spots, double[] weight) {
            this.tail = tail;
            this.line = tail.end().line();
            this.miss = miss;
            this.spots = spots;
            this.weight = weight;
        }
    }

    private static final class Climb {
        private Way way;
        private Map<List<Object>, Integer> tried = new HashMap<List<Object>, Integer>();
        private double cost;
        private double failed = Double.POSITIVE_INFINITY;

        private Climb(Way way) {
            this.way = way;
        }

        private double rank() {
            return Math.max(way.miss, SAFER) * (1.0 + WAITS * cost);
        }
    }

    private static final class Window {
        private final int from;
        private final int to;
        private final boolean same;
        private final double slack;
        private final double nanos;
        private final double cost;

        private Window(int from, int to, boolean same, double slack, double nanos, double cost) {
            this.from = from;
            this.to = to;
            this.same = same;
            this.slack = slack;
            this.nanos = nanos;
            this.cost = cost;
        }

        private List<Object> name() {
            return Arrays.<Object>asList(from, to, same, slack);
        }
    }

    private final FastWorld world;
    private final HopScenes scenes = new HopScenes();
    private final Way old;
    private final List<Window> windows = new ArrayList<Window>();
    private final Set<Object> done = new HashSet<Object>();
    private final PriorityQueue<Climb> climbs = new PriorityQueue<Climb>(Comparator.comparingDouble(Climb::rank));
    private int next;
    private boolean turn;
    private volatile boolean won;

    public HopNear(FastWorld world, HopTail tail, FastPlayer[] states) {
        this.world = world;
        double[][][] spots = new double[2][2][states.length];
        for (int i = 0; i < states.length; i++) {
            spots[0][0][i] = states[i].posX;
            spots[0][1][i] = states[i].posZ;
            spots[1][0][i] = states[i].motionX;
            spots[1][1][i] = states[i].motionZ;
        }
        old = new Way(tail, 0.0, spots, null);
        List<Integer> joints = joints(old.line);
        for (int from : joints) {
            for (int to : joints) {
                int size = to - from;
                for (int kind = 0; kind < 2 && size > 1 && size <= LONGEST; kind++) {
                    double scale = Math.pow(size * (kind == 0 ? 1.0 : OTHERS) / SEED_TICKS, 2.0);
                    for (int tries = 0; tries < TRIES; tries++) {
                        double nanos = SEED_NANOS * scale * Math.pow(LONGER, tries);
                        for (int i = 0; i < SLACKS.length; i++) {
                            windows.add(new Window(from, to, kind == 0, SLACKS[i], Math.min(nanos, MOST_NANOS), nanos * (1.0 + LOOSER * i)));
                        }
                    }
                }
            }
        }
        windows.sort(Comparator.comparingDouble(window -> window.cost));
    }

    public boolean isWon() {
        return won;
    }

    public boolean next(BooleanSupplier over, HopSearch.Keys taken) {
        Window window = null;
        Climb climb = null;
        synchronized (this) {
            turn = !turn;
            climb = turn ? climbs.poll() : null;
            while (climb == null && window == null && next < windows.size()) {
                window = windows.get(next++);
                window = done.contains(window.name()) ? null : window;
            }
            climb = climb == null && window == null ? climbs.poll() : climb;
        }
        if (window == null && climb == null) {
            return false;
        }
        BooleanSupplier ends = () -> won || over.getAsBoolean();
        if (window != null) {
            starts(window, ends);
        } else if (climbs(climb, ends, taken)) {
            won = true;
        }
        return true;
    }

    private void starts(Window window, BooleanSupplier over) {
        boolean[] spent = {false};
        Way way = search(old, window, 1, spent, over);
        synchronized (this) {
            if (way != null || spent[0]) {
                done.add(window.name());
            }
            if (way != null && done.add(HopTail.mark(way.tail.end()))) {
                climbs.add(new Climb(way));
            }
        }
    }

    private boolean climbs(Climb climb, BooleanSupplier over, HopSearch.Keys taken) {
        Way way = climb.way;
        if (way.miss < DUE && way.miss <= climb.failed - SAFER) {
            climb.failed = way.miss;
            if (lands(way, over, taken)) {
                return true;
            }
        }
        Window window = best(climb);
        climb.cost = Double.POSITIVE_INFINITY;
        if (window == null) {
            return false;
        }
        climb.tried.merge(window.name(), 1, Integer::sum);
        climb.cost = window.cost / 1.0e9;
        boolean[] spent = {false};
        Way next = search(way, window, 0, spent, over);
        if (next != null) {
            climb.way = next;
            climb.tried = new HashMap<List<Object>, Integer>();
            climb.cost = 0.0;
        } else if (spent[0]) {
            climb.tried.put(window.name(), GONE);
        }
        synchronized (this) {
            climbs.add(climb);
        }
        return false;
    }

    private Window best(Climb climb) {
        Way way = climb.way;
        int n = way.line.length;
        double[] sum = new double[n + 1];
        int last = 0;
        for (int i = 0; i < n; i++) {
            sum[i + 1] = sum[i] + way.weight[i];
            last = way.weight[i] > FELT ? i : last;
        }
        double slack = way.miss > 0.0 ? way.miss * CLOSER : way.miss - SAFER;
        Window out = null;
        List<Integer> joints = joints(way.line);
        for (int from : joints) {
            for (int to : joints) {
                for (int kind = 0; kind < 2 && to - from > 1 && from < last; kind++) {
                    int tries = climb.tried.getOrDefault(new Window(from, to, kind == 0, slack, 0.0, 0.0).name(), 0);
                    if (tries >= GONE) {
                        continue;
                    }
                    double nanos = STEP_NANOS * Math.pow((to - from) * (kind == 0 ? 1.0 : OTHERS) / STEP_TICKS, 2.0) * Math.pow(LONGER, tries);
                    double cost = nanos / (BARE + (sum[to + 1] - sum[from]) / sum[n]);
                    if (cost < (out == null ? MOST_COST : out.cost)) {
                        out = new Window(from, to, kind == 0, slack, Math.min(nanos, MOST_NANOS), cost);
                    }
                }
            }
        }
        return out;
    }

    private boolean lands(Way way, BooleanSupplier over, HopSearch.Keys taken) {
        long until = System.nanoTime() + EXACT_NANOS;
        boolean[] out = {false};
        new HopPath(way.tail.start, way.tail.goal, () -> over.getAsBoolean() || System.nanoTime() > until).opens(way.tail.end(), (keys, yaws, end) -> out[0] = out[0] || taken.take(keys, yaws));
        return out[0];
    }

    private Way search(Way way, Window window, int sooner, boolean[] spent, BooleanSupplier over) {
        HopTail tail = way.tail.eased(window.slack);
        if (tail == null) {
            return null;
        }
        HopNode end = way.line[window.to];
        double x = way.spots[0][0][window.to];
        double z = way.spots[0][1][window.to];
        HopGoal goal = window.to == way.line.length - 1 ? way.tail.goal : HopGoal.stand(x - AROUND, x + AROUND, z - AROUND, z + AROUND, end.y);
        long until = System.nanoTime() + (long) window.nanos;
        HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, player(way, window.from), goal, null, null);
        Way[] out = {null};
        search.before(tail, window.from, window.to, window.same, sooner, window.slack, (full, miss, spots, weight) -> {
            out[0] = new Way(way.tail.like(full), miss, spots, weight);
            return miss > 0.0 ? miss * CLOSE : miss - SAFER;
        });
        spent[0] = search.run(() -> System.nanoTime() > until || over.getAsBoolean());
        return out[0];
    }

    private static FastPlayer player(Way way, int at) {
        FastPlayer out = way.tail.start.copy();
        HopNode node = way.line[at];
        out.follows = false;
        double[] spot = {way.spots[0][0][at], way.spots[0][1][at]};
        for (double[] rect : node.scene.body(node.y)) {
            int side = -1;
            double least = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 4; i++) {
                double deep = i % 2 == 0 ? spot[i / 2] - rect[i] : rect[i] - spot[i / 2];
                side = deep < least ? i : side;
                least = Math.min(least, deep);
            }
            if (least > 0.0) {
                spot[side / 2] = rect[side];
            }
        }
        out.posX = spot[0];
        out.posY = node.y;
        out.posZ = spot[1];
        out.motionX = way.spots[1][0][at];
        out.motionY = node.vy;
        out.motionZ = way.spots[1][1][at];
        out.onGround = node.ground;
        return out;
    }

    private static List<Integer> joints(HopNode[] line) {
        List<Integer> out = new ArrayList<Integer>();
        out.add(0);
        for (int i = 1; i < line.length; i++) {
            if (i == line.length - 1 || line[i].ground && !line[i - 1].ground && line[i].rung == null && line[i].flow == null) {
                out.add(i);
            }
        }
        return out;
    }
}
