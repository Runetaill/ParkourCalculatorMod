package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.far.StepWorlds;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRest;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsJoined;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class RowsCorner {

    private static final int LEAST = 6;
    private static final int LONGEST = 100;
    private static final double STILL = 0.01;
    private static final double NEAR = 0.3;
    private static final long TICK_NANOS = 1_500_000_000L;
    private static final long TURN_NANOS = 2_000_000_000L;
    private static final long PAIR_NANOS = 10_000_000_000L;
    private static final int AGAIN = 3;
    private static final long MOST_NANOS = 40_000_000_000L;
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

    static final class Span {
        final int from;
        final int to;
        final boolean still;
        private final double waste;
        private final long nanos;

        private Span(int from, int to, boolean still, double waste, long nanos) {
            this.from = from;
            this.to = to;
            this.still = still;
            this.waste = waste;
            this.nanos = nanos;
        }

        Span longer() {
            return new Span(from, to, still, waste, Math.min(MOST_NANOS, AGAIN * nanos));
        }

        Span at(int from, int to) {
            return new Span(from, to, still, waste, nanos);
        }
    }

    private final FastWorld world;
    private final Supplier<Played> now;
    private final BooleanSupplier over;
    private final RouteEngine.Found found;
    private Played way;
    private int to;

    RowsCorner(FastWorld world, Supplier<Played> now, BooleanSupplier over, RouteEngine.Found found) {
        this.world = world;
        this.now = now;
        this.over = over;
        this.found = found;
    }

    static List<Span> spans(Played way, FastWorld[] worlds) {
        List<Span> out = new ArrayList<Span>();
        int before = -1;
        int from = 0;
        int still = 0;
        boolean slow = false;
        for (int i = 1; i < way.states.length; i++) {
            FastPlayer p = way.states[i];
            FastPlayer last = way.states[i - 1];
            if (p.onGround && !last.onGround) {
                if (still >= LEAST) adds(out, way, from, i, true, Math.min(MOST_NANOS, still * TICK_NANOS));
                if (slow && before >= 0) adds(out, way, before, i, false, PAIR_NANOS);
                before = from;
                from = i;
                still = 0;
                slow = false;
            }
            boolean hangs = !p.onGround && !p.inWater && StepWorlds.climbs(p, ModelReplay.at(worlds, i));
            still += hangs && Math.abs(p.posY - last.posY) < STILL ? 1 : 0;
            slow |= hangs || p.inWater;
        }
        out.sort(Comparator.comparingDouble(span -> -span.waste));
        return out;
    }

    private static void adds(List<Span> out, Played way, int from, int to, boolean still, long nanos) {
        double waste = to - from - RowsSpans.guess(way.states[from], way.states[to]);
        if (to - from < LONGEST && waste >= LEAST) out.add(new Span(from, to, still, waste, nanos));
    }

    void turns(Span span) {
        way = now.get();
        to = span.to - span.from;
        FastPlayer from = way.states[0];
        FastPlayer land = way.states[to];
        HopScenes scenes = new HopScenes();
        RouteHops hops = new RouteHops(scenes);
        long end = THREADS.getCurrentThreadCpuTime() + span.nanos;
        while (!hops.isSpent() && !over.getAsBoolean() && THREADS.getCurrentThreadCpuTime() < end && follows(land)) {
            long until = Math.min(end, THREADS.getCurrentThreadCpuTime() + TURN_NANOS);
            RouteEngine.Task task = new RouteEngine.Task(world, null, from, new NearGoal(land.posX, land.posY, land.posZ, NEAR), 1, () -> to,
                    () -> over.getAsBoolean() || THREADS.getCurrentThreadCpuTime() > until, Thread::new);
            hops.follows(new HopRest(scenes, world, way.states, to, null), (keys, yaws, rejoined) -> joins(keys, yaws, to + rejoined));
            hops.search(task, (keys, yaws) -> joins(keys, yaws, to));
        }
    }

    private boolean follows(FastPlayer land) {
        Played next = now.get();
        if (next == way) return true;
        way = next;
        to = land(way.states, 0, land);
        return to > 0;
    }

    static int land(FastPlayer[] states, int from, FastPlayer land) {
        for (int i = from + 1; i < Math.min(states.length, from + LONGEST); i++) {
            FastPlayer p = states[i];
            if (p.isLevelWith(land) && !states[i - 1].onGround && Math.abs(p.posX - land.posX) <= NEAR && Math.abs(p.posZ - land.posZ) <= NEAR) return i;
        }
        return -1;
    }

    private boolean joins(int[] keys, float[] yaws, int joint) {
        int n = way.keys.length;
        if (keys.length >= joint) return false;
        FastPlayer end = ModelReplay.states(new FastWorld[]{world}, 0, way.states[0], keys, yaws)[keys.length];
        if (!end.isLevelWith(way.states[joint])) return false;
        FastWorld[] behind = new FastWorld[n - joint + 1];
        Arrays.fill(behind, world);
        RowsReturn.Result back = joint == n ? null : RowsReturn.after(behind, end, way.keys, way.yaws, way.states, joint, over);
        if (back != null && back.keys == null) return false;
        RowsJoined all = RowsJoined.within(way.keys, way.yaws, 0, joint, keys, yaws, back);
        return found.take(all.keys, all.yaws);
    }
}
