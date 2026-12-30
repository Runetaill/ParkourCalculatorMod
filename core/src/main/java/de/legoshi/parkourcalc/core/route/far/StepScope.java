package de.legoshi.parkourcalc.core.route.far;

final class StepScope {

    private static final int[] ROOMS = {0, 16, 66, 66, 1024};
    private static final double[] SPARES = {60.0, 200.0, 200.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};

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

    boolean everywhere() {
        return level == ROOMS.length - 1;
    }

    StepScope wider(boolean leads) {
        StepScope next = wider();
        return next != null && !leads && next.room == room ? next.wider() : next;
    }

    StepScope wider() {
        return level + 1 < ROOMS.length ? new StepScope(level + 1) : null;
    }
}
