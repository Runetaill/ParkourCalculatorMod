package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

final class StepAhead implements StepDarts.Taker {

    private static final long SLICE_NANOS = 50_000_000L;
    private static final long FIRST_NANOS = 400_000_000L;
    private static final long SHORTEN_NANOS = Long.getLong("ahead.after", 1000L) * 1_000_000L;
    private static final double SHARE = 0.25;

    private final StepBoard board;
    private final BooleanSupplier over;
    private StepDarts darts;
    private boolean opening;
    private volatile boolean spent;
    private long thrown;
    private long searched;
    private long slices;

    StepAhead(StepBoard board, BooleanSupplier over) {
        this.board = board;
        this.over = over;
    }

    void run(BooleanSupplier alone) {
        while (!isOver() && begins(alone.getAsBoolean())) {
            long began = StepClock.nanos();
            if (darts == null) {
                opens();
            } else {
                StepClock clock = StepClock.after(SLICE_NANOS);
                darts.run(slices, () -> isOver() || clock.over());
                spent = !isOver() && !clock.over();
            }
            ends(StepClock.nanos() - began);
        }
    }

    void shortens() {
        if (darts == null) {
            return;
        }
        StepClock clock = StepClock.after(SHORTEN_NANOS);
        while (!over.getAsBoolean() && !clock.over()) {
            StepClock slice = StepClock.after(SLICE_NANOS);
            darts.best(board.task.bestTicks());
            darts.run(++slices, () -> over.getAsBoolean() || slice.over());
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

    private synchronized boolean begins(boolean alone) {
        if (opening || !alone && thrown + SLICE_NANOS > FIRST_NANOS + SHARE * searched) {
            return false;
        }
        opening = darts == null;
        thrown += SLICE_NANOS;
        slices++;
        return true;
    }

    private synchronized void ends(long nanos) {
        thrown += nanos - SLICE_NANOS;
        opening = false;
    }

    private void opens() {
        FastWorld[] worlds = board.task.worlds == null ? new FastWorld[]{board.task.world} : board.task.worlds;
        synchronized (board) {
            darts = new StepDarts(worlds, board.task.origin(), board.task.goal, board.map, board.steps, this);
        }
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
