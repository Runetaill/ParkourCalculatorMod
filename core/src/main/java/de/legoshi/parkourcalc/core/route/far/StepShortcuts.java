package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class StepShortcuts {

    private static final int LEAST = 15;
    private static final int MOST = 90;
    private static final double BESIDE = 0.7;
    private static final int MOST_KEPT = 60;
    private static final double FIRST_NANOS = 4.0e7;
    private static final double LONGER = 2.0;

    private final class Window implements StepDarts.Taker {
        private int from;
        private int to;
        private List<Integer> between;
        private StepWays.Way way;
        private StepDarts darts;
        private double nanos = FIRST_NANOS;
        private boolean busy;
        private long seed;

        private void runs() {
            if (darts == null) {
                FastPlayer start = way.states[from].copy();
                start.follows = false;
                FastPlayer end = way.states[to];
                RouteGoal goal = new NearGoal(end.posX, end.posY, end.posZ, BESIDE);
                StepLand near = new StepLand(world, null, start, goal.region(), task::over);
                StepMap steps = new StepMap(near, goal.region());
                near.soaks.rests();
                darts = new StepDarts(new FastWorld[]{world}, start, goal, near, steps, this);
                darts.best(to - from);
                List<int[]> hops = new ArrayList<int[]>();
                List<float[]> facings = new ArrayList<float[]>();
                for (int i = 1; i < between.size(); i++) {
                    hops.add(Arrays.copyOfRange(way.keys, between.get(i - 1), between.get(i)));
                    facings.add(Arrays.copyOfRange(way.yaws, between.get(i - 1), between.get(i)));
                }
                darts.knows(hops, facings);
            }
            StepClock clock = StepClock.after((long) nanos);
            StepWays.Way asked = way;
            BooleanSupplier over = () -> task.over() || clock.over() || way != asked;
            darts.run(++seed, over);
        }

        private void forgets() {
            darts = null;
        }

        @Override
        public void takes(StepArrival arrival) {
        }

        @Override
        public void ends(StepArrival last, int[] keys, float[] yaws) {
            LinkedList<int[]> hops = new LinkedList<int[]>(Collections.singletonList(keys));
            LinkedList<float[]> facings = new LinkedList<float[]>(Collections.singletonList(yaws));
            for (StepArrival at = last; at.before != null; at = at.before) {
                hops.addFirst(at.keys);
                facings.addFirst(at.yaws);
            }
            ways.offers(from, way.states[from], hops, facings);
        }
    }

    private final RouteEngine.Task task;
    private final int mostKept;
    private final StepWays ways;
    private final Supplier<StepWays.Way> now;
    private final FastWorld world;
    private final StepGround ground;
    private final Map<List<Object>, Window> known = new HashMap<List<Object>, Window>();
    private List<Window> windows = new ArrayList<Window>();
    private StepWays.Way way;

    public StepShortcuts(RouteEngine.Task task, StepWays ways, Supplier<StepWays.Way> now, int sharers) {
        this.task = task;
        mostKept = Math.max(1, MOST_KEPT / sharers);
        this.ways = ways;
        this.now = now;
        world = task.world;
        ground = new StepGround(new StepLand(world, null, task.origin(), task.goal.region(), task::over), true);
    }

    public void work(BooleanSupplier over) {
        for (Window window = begins(over); window != null; window = begins(over)) {
            try {
                window.runs();
            } finally {
                ends(window);
            }
        }
    }

    private synchronized Window begins(BooleanSupplier over) {
        if (over.getAsBoolean()) {
            return null;
        }
        looks(now.get());
        Window next = windows.stream().filter(window -> !window.busy).min(Comparator.comparingDouble(window -> window.nanos)).orElse(null);
        if (next != null) {
            next.busy = true;
        }
        return next;
    }

    private synchronized void ends(Window window) {
        window.busy = false;
        window.nanos *= LONGER;
        List<Window> kept = new ArrayList<Window>();
        for (Window one : known.values()) {
            if (one.darts != null && !one.busy) {
                kept.add(one);
            }
        }
        kept.sort(Comparator.comparingDouble(one -> one.nanos));
        for (int i = kept.size() - 1; i >= HeapFloor.room(mostKept); i--) {
            kept.get(i).forgets();
        }
    }

    private void looks(StepWays.Way next) {
        if (next == way || way != null && Arrays.equals(way.keys, next.keys) && Arrays.equals(way.yaws, next.yaws)) {
            return;
        }
        way = next;
        List<Integer> joints = joints();
        windows = new ArrayList<Window>();
        for (int a = 0, b = 1; b < joints.size(); b++) {
            while (joints.get(b) - joints.get(a) > MOST) {
                a++;
            }
            int from = joints.get(a);
            int to = joints.get(b);
            Window window = to - from < LEAST ? null : known.computeIfAbsent(name(from, to), key -> new Window());
            if (window != null && !window.busy) {
                window.from = from;
                window.to = to;
                window.between = joints.subList(a, b);
                window.way = way;
                windows.add(window);
            }
        }
        known.values().retainAll(windows);
    }

    private List<Integer> joints() {
        List<Integer> out = new ArrayList<Integer>();
        out.add(0);
        for (int t = 1; t < way.states.length; t++) {
            if (way.states[t].onGround && !way.states[t - 1].onGround && ground.under(way.states[t], world) != null) {
                out.add(t);
            }
        }
        return out;
    }

    private List<Object> name(int from, int to) {
        FastPlayer a = way.states[from];
        FastPlayer b = way.states[to];
        return Arrays.<Object>asList(to - from, a.posX, a.posY, a.posZ, a.motionX, a.motionZ, b.posX, b.posY, b.posZ, b.motionX, b.motionZ);
    }

    static int[] joined(int[] a, int[] b) {
        int[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }

    static float[] joined(float[] a, float[] b) {
        float[] out = Arrays.copyOf(a, a.length + b.length);
        System.arraycopy(b, 0, out, a.length, b.length);
        return out;
    }
}
