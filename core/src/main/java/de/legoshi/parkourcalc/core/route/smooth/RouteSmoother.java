package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.concurrent.RunGroup;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.HeldViews;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

public interface RouteSmoother {

    void smooth(Task task, Better better);

    interface Better {
        boolean take(int[] keys, float[] yaws);
    }

    interface Check {
        boolean holds(int[] keys, FastPlayer[] states, float[] yaws);
    }

    final class Task {
        private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
        private static final boolean METERED = THREADS.isCurrentThreadCpuTimeSupported();
        private static final double FAR = 1000.0;
        private static final long LOOK_NANOS = 1_000_000L;

        public final FastWorld world;
        public final FastWorld[] worlds;
        public final GoalReach goal;
        public final double[] rect;
        public final int[] viaTicks;
        public final double[][] vias;
        public final int threads;
        public final long coreNanos;
        public final double[][] looks;
        public final RouteCalmer.Behind behind;
        public final double[][] came;
        private final int loose;
        private final Check check;
        private final FastPlayer origin;
        private final int[] keys;
        private final float[] yaws;
        private final BooleanSupplier stopped;
        private final AtomicLong spent = new AtomicLong();
        private final ThreadLocal<long[]> meter = ThreadLocal.withInitial(() -> new long[]{System.nanoTime(), cpu()});

        public Task(FastWorld world, FastWorld[] worlds, FastPlayer origin, GoalReach goal, double[] rect, int viaTick, double[] via,
                    int[] keys, float[] yaws, int threads, long coreNanos, BooleanSupplier stopped) {
            this(world, worlds, origin, goal, rect, via == null ? new int[0] : new int[]{viaTick}, via == null ? new double[0][] : new double[][]{via}, -1, null, null, keys, yaws, threads, coreNanos, stopped, null, (pressed, states, turned) -> true);
        }

        public Task(FastWorld world, FastWorld[] worlds, FastPlayer origin, RouteGoal goal, int viaTick, double[] via, int[] keys, float[] yaws, long coreNanos, BooleanSupplier stopped) {
            this(world, worlds, origin, GoalReach.of(goal), rect(goal.region(), origin), viaTick, via, keys, yaws, 1, coreNanos, stopped);
        }

        private Task(FastWorld world, FastWorld[] worlds, FastPlayer origin, GoalReach goal, double[] rect, int[] viaTicks, double[][] vias, int loose, RouteCalmer.Behind behind, double[][] came,
                     int[] keys, float[] yaws, int threads, long coreNanos, BooleanSupplier stopped, double[][] looks, Check check) {
            this.looks = looks;
            this.check = check;
            this.world = world;
            this.worlds = worlds;
            this.origin = origin.copy();
            this.goal = goal;
            this.rect = rect;
            this.viaTicks = viaTicks;
            this.vias = vias;
            this.loose = loose;
            this.behind = behind;
            this.came = came;
            this.keys = keys.clone();
            this.yaws = yaws.clone();
            this.threads = Math.max(1, threads);
            this.coreNanos = coreNanos;
            this.stopped = stopped;
            meter.get();
        }

        Task from(double[][] came) {
            return new Task(world, worlds, origin, goal, rect, viaTicks, vias, loose, behind, came, keys, yaws, threads, coreNanos, stopped, looks, check);
        }

        Task ending(RouteCalmer.Behind behind, double[] spot) {
            if (spot == null) return new Task(world, worlds, origin, goal, rect, viaTicks, vias, loose, behind, came, keys, yaws, threads, coreNanos, stopped, looks, check);
            int tick = keys.length - 1;
            int[] ticks = Arrays.copyOf(viaTicks, viaTicks.length + 1);
            ticks[viaTicks.length] = tick;
            double[][] spots = Arrays.copyOf(vias, ticks.length);
            spots[vias.length] = spot;
            return new Task(world, worlds, origin, goal, rect, ticks, spots, vias.length, behind, came, keys, yaws, threads, coreNanos, stopped, looks, check);
        }

        public Task keeping(HeldViews views) {
            FastPlayer[] played = play(keys, yaws);
            double[][] looks = new double[keys.length][];
            views.aims(looks, played, yaws);
            int[] ticks = Arrays.copyOf(viaTicks, viaTicks.length + views.ticks().length);
            System.arraycopy(views.ticks(), 0, ticks, viaTicks.length, ticks.length - viaTicks.length);
            double[][] spots = Arrays.copyOf(vias, ticks.length);
            System.arraycopy(views.spots(played), 0, spots, vias.length, ticks.length - vias.length);
            return new Task(world, worlds, origin, goal, rect, ticks, spots, loose, behind, came, keys, yaws, threads, coreNanos, stopped, looks, (pressed, states, turned) -> {
                boolean holds = views.holds(pressed, states, turned);
                if (!holds) views.aims(looks, states, turned);
                return holds;
            });
        }

        boolean passes(FastPlayer[] states) {
            for (int i = 0; i < vias.length; i++) {
                if (!within(states[viaTicks[i]], vias[i], i == loose ? RouteCalmer.Path.LOOSE : 0.0)) return false;
            }
            return true;
        }

        double astray(int tick, double yaw) {
            if (looks == null || looks[tick] == null) return 0.0;
            double off = Math.IEEEremainder(yaw - (looks[tick][0] + looks[tick][1]) / 2.0, 360.0);
            double room = (looks[tick][1] - looks[tick][0]) / 2.0;
            return off > room ? off - room : off < -room ? off + room : 0.0;
        }

        boolean holds(int[] keys, FastPlayer[] states, float[] yaws) {
            return check.holds(keys, states, yaws);
        }

        static double[] rect(AABB r, FastPlayer from) {
            return new double[]{Math.max(r.min.x, from.posX - FAR), Math.min(r.max.x, from.posX + FAR), Math.max(r.min.z, from.posZ - FAR), Math.min(r.max.z, from.posZ + FAR)};
        }

        public int ticks() {
            return keys.length;
        }

        public int[] keys() {
            return keys.clone();
        }

        public float[] yaws() {
            return yaws.clone();
        }

        public FastPlayer origin() {
            return origin.copy();
        }

        public FastWorld worldAt(int tick) {
            return ModelReplay.at(world, worlds, tick);
        }

        public boolean over() {
            RunGroup.check();
            return stopped.getAsBoolean() || spentNanos() >= coreNanos;
        }

        public long spentNanos() {
            long[] own = meter.get();
            long now = System.nanoTime();
            if (now - own[0] < LOOK_NANOS) return spent.get();
            long used = cpu();
            long fresh = used - own[1];
            own[0] = now;
            own[1] = used;
            return spent.addAndGet(Math.max(0L, fresh));
        }

        public boolean lands(int[] keys, float[] yaws) {
            FastPlayer[] states = play(keys, yaws);
            return goal.reached(states[keys.length]) && passes(states) && holds(keys, states, yaws);
        }

        public double worth(int[] keys, float[] yaws) {
            return RouteStyle.whole(origin, yaws, keys, play(keys, yaws), behind, came);
        }

        FastPlayer[] play(int[] keys, float[] yaws) {
            FastPlayer p = origin.copy();
            Movement189 movement = Movement189.on(worldAt(0));
            FastPlayer[] out = new FastPlayer[keys.length + 1];
            out[0] = p.copy();
            for (int t = 0; t < keys.length; t++) {
                p.yaw = yaws[t];
                movement.world(worldAt(t));
                movement.tick(p, keys[t]);
                out[t + 1] = p.copy();
            }
            return out;
        }

        private static boolean within(FastPlayer p, double[] rect, double spare) {
            return p.posX >= rect[0] - spare && p.posX <= rect[1] + spare && p.posZ >= rect[2] - spare && p.posZ <= rect[3] + spare;
        }

        private static long cpu() {
            return METERED ? THREADS.getCurrentThreadCpuTime() : System.nanoTime();
        }
    }
}
