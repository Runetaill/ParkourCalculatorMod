package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

final class PressAgain {

    private static final double SPAN_TICKS = 12.0;
    private static final double SPAN_NANOS = 1.0e8;
    private static final long WAIT_MILLIS = 20L;

    private static final class Source {
        private final PressWay way;
        private final boolean bySince;
        private PressTimes times;
        private int turns;
        private int least;
        private boolean busy;
        private boolean spent;

        private Source(PressWay way, boolean bySince) {
            this.way = way;
            this.bySince = bySince;
        }
    }

    private final RouteEngine.Task task;
    private final PressWay start;
    private final Supplier<PressWay> best;
    private final IntSupplier limit;
    private final BiFunction<PressWay, Boolean, PressTimes> plans;
    private final List<Source> reached = new ArrayList<Source>();
    private final Map<List<Object>, Source> known = new HashMap<List<Object>, Source>();
    private List<Source> joints = new ArrayList<Source>();
    private PressWay last;

    PressAgain(RouteEngine.Task task, PressWay start, Supplier<PressWay> best, IntSupplier limit, BiFunction<PressWay, Boolean, PressTimes> plans) {
        this.task = task;
        this.start = start;
        this.best = best;
        this.limit = limit;
        this.plans = plans;
        reached.add(new Source(start, true));
    }

    synchronized void adds(PressWay way) {
        reached.add(new Source(way, false));
        notifyAll();
    }

    void work(int hands, BooleanSupplier over) throws InterruptedException {
        while (!over.getAsBoolean()) {
            Source source = next();
            if (source == null) {
                continue;
            }
            long until = System.nanoTime() + nanos(source) / hands;
            try {
                source.times = source.times == null ? plans.apply(source.way, source.bySince) : source.times;
                source.spent = source.times.run(() -> over.getAsBoolean() || System.nanoTime() > until, () -> hands, hands, task::beside);
            } finally {
                synchronized (this) {
                    source.turns++;
                    source.least = source.times == null ? 0 : source.times.least();
                    source.busy = false;
                }
            }
        }
    }

    private long nanos(Source source) {
        int left = limit.getAsInt() - source.way.keys.length;
        double size = left / SPAN_TICKS;
        return (long) (SPAN_NANOS * size * size) << source.turns;
    }

    private double rank(Source source) {
        int left = limit.getAsInt() - source.way.keys.length;
        return nanos(source) / (double) Math.max(1, left - source.least);
    }

    private synchronized Source next() throws InterruptedException {
        joints();
        Source out = null;
        for (Source one : last == null ? reached : joints) {
            if (!one.busy && !one.spent && one.way.keys.length + 1 < limit.getAsInt() && (out == null || rank(one) < rank(out))) {
                out = one;
            }
        }
        if (out == null) {
            wait(WAIT_MILLIS);
        } else {
            out.busy = true;
        }
        return out;
    }

    private void joints() {
        PressWay way = best.get();
        if (way == last || way == null) {
            return;
        }
        last = way;
        joints = new ArrayList<Source>();
        FastPlayer[] states = PressLook.play(way.over(start.worlds, 0), start.player, way.keys, way.yaws);
        for (int row : way.joints(states)) {
            if (row > 0 && row < way.keys.length) {
                PressWay before = way.cut(start, row);
                joints.add(known.computeIfAbsent(Arrays.<Object>asList(row, before.player.posX, before.player.posZ, before.clicks()), key -> new Source(before, false)));
            }
        }
    }
}
