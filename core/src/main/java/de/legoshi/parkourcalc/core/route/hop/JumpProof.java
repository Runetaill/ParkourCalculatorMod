package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

public final class JumpProof {

    public static final int NEVER = JumpReach.NEVER;
    public static final double NO_BOUNCE = Double.POSITIVE_INFINITY;

    private static final int DEPTH = 3;

    private final ReachPace pace;

    public JumpProof(FastPlayer start, FastWorld... worlds) {
        double[] begin = {start.posX, start.posY, start.posZ, Math.hypot(start.motionX, start.motionZ)};
        pace = worlds[0].rules() != MovementRules.V1_8_9 ? null
                : new ReachPace(worlds, start.speed, start.slowness, start.jumpBoost, begin, DEPTH);
    }

    public int leastTicks(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most) {
        return pace == null ? 1 : reach(floor, height, bounce, goal, goalHeight, hangs, most).soonest();
    }

    public double leastBounce(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most) {
        return pace == null ? 0.0 : reach(floor, height, bounce, goal, goalHeight, hangs, most).weakest();
    }

    private JumpReach reach(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most) {
        JumpReach.Place from = JumpReach.Place.slime(floor, height, 0.0, bounce);
        return new JumpReach(pace, from, new JumpReach.Place(goal, goalHeight, hangs), 0.0, most);
    }
}
