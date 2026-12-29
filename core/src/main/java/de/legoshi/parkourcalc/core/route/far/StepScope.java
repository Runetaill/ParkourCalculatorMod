package de.legoshi.parkourcalc.core.route.far;

final class StepScope {

    private static final int[] ROOMS = {0, 16, 1024, 1024};
    private static final double[] SPARES = {60.0, 200.0, 200.0, Double.POSITIVE_INFINITY};

    static final StepScope FIRST = new StepScope(0);

    final int room;
    final double spare;
    private final int level;

    private StepScope(int level) {
        this.level = level;
        this.room = ROOMS[level];
        this.spare = SPARES[level];
    }

    boolean tight() {
        return level < 2;
    }

    StepScope widest() {
        return level + 1 < ROOMS.length ? new StepScope(ROOMS.length - 1) : null;
    }

    StepScope wider() {
        return level + 1 < ROOMS.length ? new StepScope(level + 1) : null;
    }
}
