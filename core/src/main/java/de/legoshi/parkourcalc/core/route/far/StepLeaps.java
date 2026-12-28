package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

final class StepLeaps {

    private static final long LOOKS = 64L;
    private static final long SHORTER_TICKS = 3000L;

    private final StepBoard board;
    private final AtomicInteger seeds = new AtomicInteger();
    private final ThreadLocal<StepLeap> leaps = ThreadLocal.withInitial(() -> new StepLeap(seeds.incrementAndGet()));

    StepLeaps(StepBoard board) {
        this.board = board;
    }

    static boolean asks(StepMap.Step step) {
        return (step.to.stands() || step.to.hangs()) && !step.swims && !step.beside && step.doors.isEmpty();
    }

    List<StepArrival> lands(StepArrival from, StepMap.Step step, double springs, long nanos) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        boolean ends = board.ends(step);
        double[] pad = ends && step.to.stands() ? StepTrial.pad(board.task.goal, step.to) : step.to.region;
        StepWorlds worlds = board.worlds(from);
        StepLeap leap = leaps.get();
        long until = System.nanoTime() + nanos;
        long[] looks = {0L};
        boolean[] over = {false};
        BooleanSupplier stop = () -> {
            if (looks[0]++ % LOOKS == 0L) {
                over[0] = System.nanoTime() > until || board.task.over();
            }
            return over[0];
        };
        StepLeap.Landing landing = (p, ticks) -> {
            if (!lands(worlds, from, step, p, ticks, springs, ends)) {
                return false;
            }
            out.add(0, new StepArrival(from, step.to, p.copy(), Arrays.copyOf(leap.keys, ticks), Arrays.copyOf(leap.yaws, ticks)));
            return true;
        };
        int longest = StepLeap.MOST;
        long ticks = Long.MAX_VALUE / 2;
        while (leap.lands(worlds, from, step.edge, step.to, pad, longest, ticks, stop, landing)) {
            longest = out.get(0).keys.length - 1;
            ticks = SHORTER_TICKS;
        }
        return out;
    }

    private boolean lands(StepWorlds worlds, StepArrival from, StepMap.Step step, FastPlayer p, int ticks, double springs, boolean ends) {
        if (ends && StepWorlds.on(p, board.task.goal)) {
            return true;
        }
        if (ends || p.motionY < springs || board.ground.under(p, worlds.at(from.tick + ticks - 1)) != step.to) {
            return false;
        }
        return step.to.hangs() ? worlds.holds(p, from.tick + ticks) : !StepBounces.springs(step.to) || board.leadsOn(step.to, p.motionY);
    }
}
