package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.Arrays;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

final class SwapCut {

    private static final double HOPS_SHARE = 0.5;
    private static final long FIRST_NANOS = 500_000_000L;

    private static final class Sweep {
        private final Played way;
        private final double[] weights;
        private final AtomicInteger bridge;
        private final AtomicInteger hop;

        private Sweep(Played way, double[] weights) {
            this.way = way;
            this.weights = weights;
            bridge = new AtomicInteger(way.keys.length);
            hop = new AtomicInteger(way.keys.length);
        }

        private boolean isOn(Played now) {
            return way == now || Arrays.equals(way.keys, now.keys) && Arrays.equals(way.yaws, now.yaws);
        }

        private int next(AtomicInteger ends) {
            int end = ends.getAndDecrement();
            while (end > 0 && !way.states[end].onGround) end = ends.getAndDecrement();
            return end;
        }
    }

    private final FastWorld[] worlds;
    private final RouteGoal goal;
    private final BooleanSupplier over;
    private final RowsSwap.Swapped swapped;
    private final Set<Long> tried = ConcurrentHashMap.newKeySet();
    private final Queue<RowsSwap> idle = new ConcurrentLinkedQueue<RowsSwap>();
    private final AtomicLong hopped = new AtomicLong();
    private volatile Sweep sweep;

    SwapCut(FastWorld[] worlds, RouteGoal goal, BooleanSupplier over, RowsSwap.Swapped swapped) {
        this.worlds = worlds;
        this.goal = goal;
        this.over = over;
        this.swapped = swapped;
    }

    boolean next(Played way, long worked) {
        Sweep now = on(way);
        int end = now.next(now.bridge);
        boolean hops = end <= 0;
        if (hops && (hopped.get() > HOPS_SHARE * worked + FIRST_NANOS || (end = now.next(now.hop)) <= 0)) return false;
        RowsSwap swap = idle.poll();
        swap = swap == null ? maker() : swap;
        long began = System.nanoTime();
        swap.swap(way, end, now.weights[end], hops, swapped);
        hopped.addAndGet(hops ? System.nanoTime() - began : 0L);
        idle.add(swap);
        return true;
    }

    private synchronized Sweep on(Played way) {
        if (sweep == null || !sweep.isOn(way)) sweep = new Sweep(way, maker().weights(way));
        return sweep;
    }

    private RowsSwap maker() {
        return new RowsSwap(worlds, goal, tried, over, (keys, yaws) -> false);
    }
}
