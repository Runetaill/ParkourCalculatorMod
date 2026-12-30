package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.sim.AABB;

final class StepScope {

    private static final int[] ROOMS = {0, 16, 1024, 1024, 1024};
    private static final double[] SPARES = {60.0, 200.0, 200.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};

    private static final int[] BEFORE = {80, 72, 80};
    private static final int[] BEHIND = {80, 64, 80};

    static final StepScope FIRST = new StepScope(0);
    static final StepScope EVERYTHING = new StepScope(ROOMS.length - 1);

    final int room;
    final double spare;
    private final int level;

    private StepScope(int level) {
        this.level = level;
        this.room = ROOMS[level];
        this.spare = SPARES[level];
    }

    boolean everything() {
        return level == ROOMS.length - 1;
    }

    int[][] area(FastWorld world, FastPlayer origin, AABB open) {
        int[][] out = {{world.minX(), world.minY(), world.minZ()}, {world.maxX(), world.maxY(), world.maxZ()}};
        if (everything()) {
            return out;
        }
        AABB goal = GoalArea.closed(open, origin);
        double[] at = {origin.posX, origin.posY, origin.posZ};
        double[] least = {goal.min.x, goal.min.y, goal.min.z};
        double[] most = {goal.max.x, goal.max.y, goal.max.z};
        for (int i = 0; i < 3; i++) {
            out[0][i] = Math.max(out[0][i], (int) Math.floor(Math.min(at[i], least[i])) - BEFORE[i]);
            out[1][i] = Math.min(out[1][i], (int) Math.floor(Math.max(at[i], most[i])) + BEHIND[i]);
        }
        return out;
    }

    boolean tight() {
        return level < 2;
    }

    StepScope wider() {
        return level + 1 < ROOMS.length ? new StepScope(level + 1) : null;
    }
}
