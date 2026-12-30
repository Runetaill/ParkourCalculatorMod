package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

final class StepFall {

    private static final double DRAG = 0.91;
    private static final double PUSH = 0.026;
    private static final double RUN = 0.28;
    private static final double LEAP = 0.1;
    private static final double OFF = 0.18;
    private static final double OFF_SPEED = 0.05;
    private static final double MOST = 1.0;
    private static final double REST = -0.0784;
    private static final int ROUNDS = 200;
    private static final int LONGEST = 60;

    private final double[] floor;
    private final double run;
    private final int least;
    private final int most;

    private StepFall(StepLand.Node from, StepLand.Node slime, double pace) {
        this.floor = from.region;
        this.run = RUN * pace + LEAP;
        this.least = ticks(REST, slime.height - from.height);
        this.most = ticks(StepLand.JUMP, slime.height - from.height);
    }

    static StepFall onto(StepLand.Node from, StepLand.Node slime, double pace) {
        if (from == null || !from.stands() || from.slime || from.boosts() || !slime.slime) {
            return null;
        }
        StepFall fall = new StepFall(from, slime, pace);
        return fall.most > LONGEST ? null : fall;
    }

    private static int ticks(double vy, double rise) {
        int out = 0;
        double y = 0.0;
        for (double speed = vy; speed > 0.0 || y + speed >= rise; speed = StepFlight.falling(speed)) {
            y += speed;
            out++;
        }
        return out;
    }

    boolean gives(FastPlayer lands) {
        double[] want = {lands.posX, lands.posZ, lands.motionX, lands.motionZ};
        for (int ticks = most; ticks >= least; ticks--) {
            if (gives(ticks, want)) {
                return true;
            }
        }
        return false;
    }

    private boolean gives(int ticks, double[] want) {
        double[] at = {(floor[0] + floor[1]) / 2.0, (floor[2] + floor[3]) / 2.0, 0.0, 0.0};
        double[] scale = {OFF * OFF, OFF * OFF, OFF_SPEED * OFF_SPEED, OFF_SPEED * OFF_SPEED};
        double[] slope = new double[4];
        for (int round = 0; round < ROUNDS; round++) {
            double off = 0.0;
            for (int i = 0; i < 4; i++) {
                slope[i] = (at[i] - want[i]) / scale[i];
                off += slope[i] * (at[i] - want[i]);
            }
            if (off <= MOST) {
                return true;
            }
            double[] to = furthest(ticks, slope);
            double gap = 0.0;
            double bend = 0.0;
            for (int i = 0; i < 4; i++) {
                to[i] -= at[i];
                gap -= slope[i] * to[i];
                bend += to[i] * to[i] / scale[i];
            }
            if (off - 2.0 * gap > MOST) {
                return false;
            }
            double part = bend <= 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, gap / bend));
            for (int i = 0; i < 4; i++) {
                at[i] += part * to[i];
            }
        }
        return true;
    }

    private double[] furthest(int ticks, double[] slope) {
        double[] out = {slope[0] > 0.0 ? floor[0] : floor[1], slope[1] > 0.0 ? floor[2] : floor[3], 0.0, 0.0};
        double kept = DRAG;
        double way = 1.0;
        for (int left = 1; left <= ticks; left++) {
            double push = left == ticks ? run : PUSH;
            double east = slope[0] * way + slope[2] * kept;
            double south = slope[1] * way + slope[3] * kept;
            double length = Math.max(1.0e-12, Math.hypot(east, south));
            out[0] -= push * way * east / length;
            out[1] -= push * way * south / length;
            out[2] -= push * kept * east / length;
            out[3] -= push * kept * south / length;
            way += kept;
            kept *= DRAG;
        }
        return out;
    }
}
