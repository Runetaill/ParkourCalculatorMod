package de.legoshi.parkourcalc.core.route.far;

final class StepScope {

    private static final int[] ROOMS = {0, 16, 1024, 1024};
    private static final double[] SPARES = {60.0, 200.0, 200.0, Double.POSITIVE_INFINITY};
    private static final double LONG_WAY = 800.0;

    static final StepScope FIRST = new StepScope(0);

    final int room;
    private final double spare;
    private final int level;

    private StepScope(int level) {
        this.level = level;
        this.room = ROOMS[level];
        this.spare = SPARES[level];
    }

    double spare(double way) {
        return way < LONG_WAY ? spare : Double.POSITIVE_INFINITY;
    }

    boolean tight() {
        return level < 2;
    }

    StepScope wider() {
        return level + 1 < ROOMS.length ? new StepScope(level + 1) : null;
    }
}
