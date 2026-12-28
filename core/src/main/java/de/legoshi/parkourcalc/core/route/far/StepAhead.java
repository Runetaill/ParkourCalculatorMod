package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.wild.WildMap;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

final class StepAhead implements StepDarts.Taker {

    private static final long SLICE_NANOS = 50_000_000L;
    private static final long FIRST_NANOS = 400_000_000L;
    private static final long SHORTEN_NANOS = 1_000_000_000L;
    private static final double SHARE = 0.25;
    private static final int CREW_SHARE = 4;

    private final StepBoard board;
    private final BooleanSupplier over;
    private final StepDarts darts;
    private final int crew;
    private volatile boolean spent;
    private long thrown;
    private long searched;
    private long slices;

    StepAhead(StepBoard board, BooleanSupplier over) {
        this.board = board;
        this.over = over;
        this.crew = Math.max(1, board.workers / CREW_SHARE);
        FastWorld[] worlds = board.task.worlds == null ? new FastWorld[]{board.task.world} : board.task.worlds;
        WildMap map;
        synchronized (board) {
            map = StepCard.map(worlds, board.task.origin(), board.task.goal, board.map, board.steps, board.task::bestTicks, over, (keys, yaws) -> board.ends(board.start, keys, yaws));
            this.darts = new StepDarts(worlds, board.task.origin(), board.task.goal, board.map, board.steps, this);
        }
        StepCard.searches(map);
    }

    void starts(BooleanSupplier alone) {
        beside(crew - 1, () -> run(alone));
        run(alone);
    }

    void run(BooleanSupplier alone) {
        for (long slice = begins(alone.getAsBoolean()); slice > 0L; slice = begins(alone.getAsBoolean())) {
            long began = StepClock.nanos();
            StepClock clock = StepClock.after(SLICE_NANOS);
            darts.run(slice, () -> isOver() || clock.over());
            spent = !isOver() && !clock.over();
            ends(StepClock.nanos() - began);
        }
    }

    void shortens() {
        beside(crew, this::shorten);
    }

    private void beside(int hands, Runnable work) {
        for (int i = 0; i < hands; i++) {
            board.task.beside(work);
        }
    }

    private void shorten() {
        StepClock clock = StepClock.after(SHORTEN_NANOS);
        while (!over.getAsBoolean() && !clock.over()) {
            StepClock slice = StepClock.after(SLICE_NANOS);
            darts.best(board.task.bestTicks());
            darts.run(next(), () -> over.getAsBoolean() || slice.over());
            if (!slice.over()) {
                return;
            }
        }
    }

    synchronized void searched(long nanos) {
        searched += nanos;
    }

    private boolean isOver() {
        return spent || board.task.over() || board.best() < Integer.MAX_VALUE;
    }

    private synchronized long begins(boolean alone) {
        if (isOver() || !alone && thrown + SLICE_NANOS > FIRST_NANOS + SHARE * searched) {
            return 0L;
        }
        thrown += SLICE_NANOS;
        return next();
    }

    private synchronized long next() {
        return ++slices;
    }

    private synchronized void ends(long nanos) {
        thrown += nanos - SLICE_NANOS;
    }

    @Override
    public void takes(StepArrival arrival) {
        if (board.best() == Integer.MAX_VALUE) {
            board.offers(arrival);
        }
    }

    @Override
    public void ends(StepArrival from, int[] keys, float[] yaws) {
        Deque<StepArrival> way = new ArrayDeque<StepArrival>();
        for (StepArrival at = from; at.before != null; at = at.before) {
            way.push(at);
        }
        if (board.best() == Integer.MAX_VALUE) {
            way.forEach(board::takes);
        }
        board.ends(from, keys, yaws);
    }
}
