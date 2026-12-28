package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.BooleanSupplier;

final class StepAhead implements StepDarts.Taker {

    private static final long SLICE = 50_000_000L;
    private static final long HEAD_START = Long.getLong("ahead.first", 400L) * 1_000_000L;
    private static final double SHARE = Double.parseDouble(System.getProperty("ahead.share", "0.25"));
    private static final boolean GIVES = !"false".equals(System.getProperty("ahead.gives"));

    private final StepBoard board;
    private StepDarts darts;
    private boolean opening;
    private volatile boolean spent;
    private long thrown;
    private long searched;
    private long slices;

    StepAhead(StepBoard board) {
        this.board = board;
    }

    void run(BooleanSupplier alone) {
        while (!isOver() && begins(alone.getAsBoolean())) {
            long began = StepClock.nanos();
            if (darts == null) {
                opens();
            } else {
                StepClock clock = StepClock.after(SLICE);
                darts.run(slices, () -> isOver() || clock.over());
                spent = !isOver() && !clock.over();
            }
            ends(StepClock.nanos() - began);
        }
    }

    synchronized void searched(long nanos) {
        searched += nanos;
    }

    private boolean isOver() {
        return spent || board.task.over() || board.best() < Integer.MAX_VALUE;
    }

    private synchronized boolean begins(boolean alone) {
        if (opening || !alone && thrown + SLICE > HEAD_START + SHARE * searched) {
            return false;
        }
        opening = darts == null;
        thrown += SLICE;
        slices++;
        return true;
    }

    private synchronized void ends(long nanos) {
        thrown += nanos - SLICE;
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
        if (GIVES) {
            board.offers(arrival);
        }
    }

    @Override
    public void ends(StepArrival from, int[] keys, float[] yaws) {
        Deque<StepArrival> way = new ArrayDeque<StepArrival>();
        for (StepArrival at = from; at.before != null; at = at.before) {
            way.push(at);
        }
        way.forEach(board::takes);
        board.ends(from, keys, yaws);
    }
}
