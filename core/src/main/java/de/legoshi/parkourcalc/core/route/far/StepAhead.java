package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;

final class StepAhead implements StepDarts.Taker {

    private static final long SLICE_NANOS = 50_000_000L;
    private static final long FIRST_NANOS = 400_000_000L;
    private static final long SHORTEN_NANOS = 1_000_000_000L;
    private static final double SHARE = 1.0;
    private static final double OPEN_SHARE = 0.33;
    private static final double STANDS_SHARE = 0.25;
    private static final double STANDS_NANOS = 5_000_000_000.0;
    private static final int CREW_SHARE = 4;
    private static final int RENEWS = 20;

    private final StepBoard board;
    private final BooleanSupplier over;
    private final FastWorld[] worlds;
    private volatile StepDarts darts;
    private volatile StepMap known;
    private volatile long again;
    private final int crew;
    private volatile boolean spent;
    private volatile boolean broken;
    private long thrown;
    private double allowed = FIRST_NANOS;
    private double nearest = Double.POSITIVE_INFINITY;
    private long standing;
    private long slices;

    StepAhead(StepBoard board, BooleanSupplier over) {
        this.board = board;
        this.over = over;
        this.crew = Math.max(1, board.workers / CREW_SHARE);
        this.worlds = board.task.worlds == null ? new FastWorld[]{board.task.world} : board.task.worlds;
        if (!onRoad()) {
            renews();
        }
    }

    private boolean onRoad() {
        return board.road != null && board.road.isWhole();
    }

    private void renews() {
        long began = System.nanoTime();
        if (board.steps == known || known != null && began - again < 0L) {
            return;
        }
        synchronized (board) {
            if (board.steps != known) {
                board.arrivals().forEach(arrival -> arrival.held = null);
                darts = new StepDarts(worlds, board.task.origin(), board.task.goal, board.map, board.steps, this);
                board.tells(darts);
                known = board.steps;
                long ends = System.nanoTime();
                again = ends + RENEWS * (ends - began);
            }
        }
    }

    void starts(BooleanSupplier alone) {
        beside(crew - 1, () -> run(alone));
        run(alone);
    }

    void run(BooleanSupplier alone) {
        for (long slice = begins(alone.getAsBoolean()); slice > 0L; slice = begins(alone.getAsBoolean())) {
            renews();
            long began = StepClock.nanos();
            StepClock clock = StepClock.after(SLICE_NANOS);
            try (RouteTimes.Span span = RouteTimes.span("aimed jumps over the whole map")) {
                darts.run(slice, clock::over, this::isOver);
            } catch (RuntimeException e) {
                fails(e);
            }
            spent = broken || !isOver() && !clock.over();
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
        while (darts != null && !over.getAsBoolean() && !clock.over()) {
            StepClock slice = StepClock.after(SLICE_NANOS);
            darts.best(board.task.bestTicks());
            try {
                darts.run(next(), slice::over, over);
            } catch (RuntimeException e) {
                fails(e);
            }
            if (broken || !slice.over()) {
                return;
            }
        }
    }

    private void fails(RuntimeException e) {
        if (e instanceof CancellationException) {
            throw e;
        }
        broken = true;
        System.out.println("[PKC-ROUTE] aimed jumps failed, the search goes on without them");
        e.printStackTrace();
    }

    void searched(long nanos) {
        double near = board.nearest();
        synchronized (this) {
            standing = near < nearest ? 0L : standing + nanos;
            nearest = Math.min(nearest, near);
            allowed += (board.map.isOpen() ? OPEN_SHARE : share(standing)) * nanos;
        }
    }

    static double share(long standing) {
        return SHARE * Math.max(STANDS_SHARE, Math.min(1.0, STANDS_NANOS / Math.max(1L, standing)));
    }

    private boolean isOver() {
        return spent || onRoad() || board.task.over() || board.best() < Integer.MAX_VALUE;
    }

    private synchronized long begins(boolean alone) {
        if (isOver() || !alone && thrown + SLICE_NANOS > allowed) {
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
