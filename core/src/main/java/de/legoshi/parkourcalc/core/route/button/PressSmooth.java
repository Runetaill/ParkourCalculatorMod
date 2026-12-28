package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

final class PressSmooth {

    private static final long QUICK_NANOS = 40_000_000L;
    private static final long CALM_NANOS = 300_000_000L;
    private static final double CALM_ROW = 0.05;

    final PressWay best;
    private final RouteEngine.Task task;
    private final FastWorld[] plain;
    private final Predicate<PressWay> takes;
    private final Map<PressWay, Thread> lanes = new IdentityHashMap<PressWay, Thread>();
    private double least;

    PressSmooth(PressWay best, RouteEngine.Task task, FastWorld[] plain, Predicate<PressWay> takes) {
        this.best = best;
        this.task = task;
        this.plain = plain;
        this.takes = takes;
        least = PressCalm.worth(task, plain, best);
    }

    void begins(List<PressWay> ways) {
        for (PressWay way : ways) {
            if (!lanes.containsKey(way)) {
                lanes.put(way, task.beside(() -> smooths(way)));
            }
        }
    }

    boolean isDone() {
        return isCalm() && lanes.values().stream().noneMatch(Thread::isAlive);
    }

    void ends() {
        PressSearch.join(lanes.values());
    }

    private void smooths(PressWay way) {
        double[] worth = {PressCalm.worth(task, plain, way)};
        for (long nanos : new long[]{QUICK_NANOS, CALM_NANOS}) {
            if (!isCalm()) {
                PressCalm.calm(task, plain, way, nanos, now -> calmer(now, worth));
            }
        }
    }

    private synchronized boolean isCalm() {
        return least <= CALM_ROW * best.keys.length;
    }

    private synchronized boolean calmer(PressWay way, double[] worth) {
        double now = PressCalm.worth(task, plain, way);
        if (now >= worth[0] || now < least && !takes.test(way)) {
            return false;
        }
        worth[0] = now;
        least = Math.min(least, now);
        return true;
    }
}
