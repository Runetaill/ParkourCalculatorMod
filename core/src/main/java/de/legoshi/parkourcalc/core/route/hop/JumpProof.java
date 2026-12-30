package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import java.util.function.ToDoubleFunction;

public final class JumpProof {

    public static final int NEVER = JumpReach.NEVER;
    public static final double NO_BOUNCE = Double.POSITIVE_INFINITY;

    public static final int QUICK = 1;
    public static final int EXACT = 3;

    private static final double[] STILL = new double[5];

    private final ReachPace pace;
    private final int depth;

    public JumpProof(FastPlayer start, FastWorld... worlds) {
        this(QUICK, start, worlds);
    }

    public JumpProof(int depth, FastPlayer start, FastWorld... worlds) {
        this(depth, start.speed, start.slowness, start.jumpBoost, new double[]{start.posX, start.posY, start.posZ, Math.hypot(start.motionX, start.motionZ)}, worlds);
    }

    public JumpProof(int depth, int speed, int slowness, int boost, double[] begin, FastWorld... worlds) {
        this.depth = depth;
        pace = worlds[0].rules() != MovementRules.V1_8_9 ? null : new ReachPace(worlds, speed, slowness, boost, begin, depth);
    }

    public int leastTicks(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most) {
        return pace == null ? 1 : (int) least(floor, height, bounce, goal, goalHeight, hangs, most, JumpReach::soonest);
    }

    public int leastTicks(int x, int y, int z, double[][] goal, double goalHeight, boolean hangs, int most) {
        return pace == null ? 1 : new JumpReach(pace, JumpReach.Place.ladder(x, y, z), new JumpReach.Place(goal, goalHeight, hangs), 0.0, most).soonest();
    }

    public int leastTicks(double[][] floor, double height, double[][] goal, double goalHeight, boolean hangs, double carry, int most) {
        return pace == null ? 1 : new JumpReach(pace, new JumpReach.Place(floor, height, false), new JumpReach.Place(goal, goalHeight, hangs), carry, most).soonest();
    }

    public int leastTicksFrom(FastPlayer at, double[][] goal, double goalHeight, boolean hangs, int most) {
        return pace == null ? 1 : JumpReach.arrival(pace, new double[]{at.posX, at.posY, at.posZ}, new double[]{at.motionX, at.motionY, at.motionZ}, new JumpReach.Place(goal, goalHeight, hangs), most).soonest();
    }

    public double leastBounce(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most) {
        return pace == null ? 0.0 : least(floor, height, bounce, goal, goalHeight, hangs, most, JumpReach::weakest);
    }

    private double least(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most, ToDoubleFunction<JumpReach> asks) {
        JumpReach.Place from = JumpReach.Place.slime(floor, height, 0.0, bounce);
        JumpReach.Place to = new JumpReach.Place(goal, goalHeight, hangs);
        double out = asks.applyAsDouble(new JumpReach(pace, from, to, pace.motion(floor, height, 0), most));
        double still = out == NEVER || out == NO_BOUNCE ? out : asks.applyAsDouble(new JumpReach(pace, from, to, STILL, most));
        for (int deep = QUICK; deep <= depth && out < still; deep += 2) {
            out = Math.max(out, asks.applyAsDouble(new JumpReach(pace, from, to, pace.motion(floor, height, deep), most)));
        }
        return out;
    }
}
