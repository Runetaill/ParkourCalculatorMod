package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.function.ToDoubleFunction;

public final class JumpProof {

    public static final int NEVER = JumpReach.NEVER;
    public static final double NO_BOUNCE = Double.POSITIVE_INFINITY;

    public static final int QUICK = 1;
    public static final int EXACT = 3;

    private static final double[] STILL = new double[5];
    private static final double PUSHED = 0.5;
    private static final double RISES = 3.0;
    private static final int WORTH = 64;
    private static final double ASIDE = 3.0;
    private static final double CLOSE = 2.0;
    private static final double SINKS = 2.5;
    private static final double SWIMS = 17.0;
    private static final double SLOWER = 1.25;

    private final ReachPace pace;
    private final int depth;
    private final BooleanSupplier over;

    public JumpProof(FastPlayer start, FastWorld... worlds) {
        this(QUICK, start, worlds);
    }

    public JumpProof(int depth, FastPlayer start, FastWorld... worlds) {
        this(depth, start.speed, start.slowness, start.jumpBoost, new double[]{start.posX, start.posY, start.posZ, Math.hypot(start.motionX, start.motionZ)}, worlds);
    }

    public JumpProof(int depth, int speed, int slowness, int boost, double[] begin, FastWorld... worlds) {
        this.depth = depth;
        pace = worlds[0].rules() != MovementRules.V1_8_9 ? null : new ReachPace(worlds, speed, slowness, boost, begin, depth);
        over = () -> false;
    }

    private JumpProof(JumpProof like, BooleanSupplier over) {
        this.depth = like.depth;
        this.pace = like.pace;
        this.over = over;
    }

    public JumpProof until(BooleanSupplier over) {
        return new JumpProof(this, over);
    }

    private <T> T asks(Supplier<T> question, T open) {
        try {
            return pace == null ? open : question.get();
        } catch (ReachStop stopped) {
            return open;
        }
    }

    public int leastTicks(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most) {
        return asks(() -> {
            double[][] close = near(floor, goal, CLOSE);
            int out = (int) least(close, height, bounce, goal, goalHeight, hangs, most, JumpReach::soonest);
            return close.length == floor.length || out != NEVER ? out : (int) least(floor, height, bounce, goal, goalHeight, hangs, most, JumpReach::soonest);
        }, 1);
    }

    public int leastTicks(int x, int y, int z, double[][] goal, double goalHeight, boolean hangs, int most) {
        return asks(() -> new JumpReach(pace, JumpReach.Place.ladder(x, y, z), new JumpReach.Place(goal, goalHeight, hangs), 0.0, most).until(over).soonest(), 1);
    }

    public int leastTicks(double[][] floor, double height, double[][] goal, double goalHeight, boolean hangs, double carry, int most) {
        return asks(() -> new JumpReach(pace, new JumpReach.Place(floor, height, false), new JumpReach.Place(goal, goalHeight, hangs), carry, most).until(over).soonest(), 1);
    }

    public int leastTicksFrom(FastPlayer at, double[][] goal, double goalHeight, boolean hangs, int most) {
        return asks(() -> JumpReach.arrival(pace, new double[]{at.posX, at.posY, at.posZ}, new double[]{at.motionX, at.motionY, at.motionZ}, new JumpReach.Place(goal, goalHeight, hangs), most).until(over).soonest(), 1);
    }

    public boolean missesWater(FastPlayer at, double[][] cells, double low, double high, int most) {
        return asks(() -> JumpReach.arrival(pace, new double[]{at.posX, at.posY, at.posZ}, new double[]{at.motionX, at.motionY, at.motionZ}, JumpReach.Place.water(cells, low, high), most).until(over).soonest(), 1) == NEVER;
    }

    public boolean missesWater(double[][] floor, double height, double carry, double[][] cells, double low, double high, int most) {
        JumpReach.Place to = JumpReach.Place.water(cells, low, high);
        return asks(() -> carry > 0.0 ? new JumpReach(pace, new JumpReach.Place(floor, height, false), to, carry, most).until(over).soonest() : (int) least(floor, height, 0.0, to, most, JumpReach::soonest), 1) == NEVER;
    }

    public boolean mayTouch(double[][] floor, double height, int[] ladder, double[][] goal, double goalHeight, boolean hangs, JumpTouch.Places places, int extra, int most, BooleanSupplier over) {
        return asks(() -> until(over).touches(floor, height, ladder, goal, goalHeight, hangs, places, extra, most), true);
    }

    private boolean touches(double[][] floor, double height, int[] ladder, double[][] goal, double goalHeight, boolean hangs, JumpTouch.Places places, int extra, int most) {
        double[][] near = ladder == null ? near(floor, goal, (pace.fastest + PUSHED) * (JumpTouch.falls(height, goalHeight) + extra)) : null;
        double[][] from = ladder == null ? near : new double[][]{{ladder[0], ladder[0] + 1.0, ladder[2], ladder[2] + 1.0}};
        return new JumpTouch(this, places, pace.worlds, pace.motion(from, height, 0, over)[0] + PUSHED, pace.jump * RISES + MovementRules.STEP_HEIGHT, most).lands(near, height, ladder, goal, goalHeight, hangs, extra, over);
    }

    double[][] near(double[][] floor, double height, double bounce, double[][] goal, double goalHeight) {
        if (floor.length < WORTH) {
            return floor;
        }
        double drop = SINKS - goalHeight + height;
        for (double vy = Math.max(pace.jump, bounce); vy > 0.0; vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
            drop += vy;
        }
        double reach = pace.farthest((int) (SWIMS + SLOWER * Math.sqrt(2.0 * Math.max(0.0, drop) / MovementRules.GRAVITY))) + ASIDE;
        double[] to = HopRects.hull(goal);
        if (drags(new double[]{to[0] - reach, to[1] + reach, to[2] - reach, to[3] + reach}, Math.min(height, goalHeight) - ASIDE, height + drop + ASIDE)) {
            return floor;
        }
        return near(floor, goal, reach);
    }

    private static double[][] near(double[][] floor, double[][] goal, double reach) {
        double[] to = HopRects.hull(goal);
        double nearest = Arrays.stream(floor).mapToDouble(rect -> gap(rect, to)).min().orElse(0.0);
        double by = Math.max(0.0, nearest) + reach;
        return floor.length < WORTH ? floor : Arrays.stream(floor).filter(rect -> gap(rect, to) <= by).toArray(double[][]::new);
    }

    private static double gap(double[] a, double[] b) {
        return Math.max(Math.max(a[0] - b[1], b[0] - a[1]), Math.max(a[2] - b[3], b[2] - a[3]));
    }

    private boolean drags(double[] at, double low, double high) {
        for (FastWorld world : pace.worlds) {
            for (int x = (int) Math.floor(at[0]); x <= (int) Math.floor(at[1]); x++) {
                for (int z = (int) Math.floor(at[2]); z <= (int) Math.floor(at[3]); z++) {
                    for (int y = (int) Math.floor(low); y <= (int) Math.floor(high); y++) {
                        if (world.at(x, y, z).has(BlockKind.WEB | BlockKind.LAVA)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    public double leastBounce(double[][] floor, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most) {
        return asks(() -> least(floor, height, bounce, goal, goalHeight, hangs, most, JumpReach::weakest), 0.0);
    }

    private double least(double[][] whole, double height, double bounce, double[][] goal, double goalHeight, boolean hangs, int most, ToDoubleFunction<JumpReach> asks) {
        return least(whole, height, bounce, new JumpReach.Place(goal, goalHeight, hangs), most, asks);
    }

    private double least(double[][] whole, double height, double bounce, JumpReach.Place to, int most, ToDoubleFunction<JumpReach> asks) {
        double[][] floor = near(whole, height, bounce, to.rects, to.height);
        JumpReach.Place from = JumpReach.Place.slime(floor, height, 0.0, bounce);
        double out = asks.applyAsDouble(new JumpReach(pace, from, to, pace.motion(floor, height, 0, over), most).until(over));
        try {
            double still = out == NEVER || out == NO_BOUNCE ? out : asks.applyAsDouble(new JumpReach(pace, from, to, STILL, most).until(over));
            for (int deep = QUICK; deep <= depth && out < still; deep += 2) {
                out = Math.max(out, asks.applyAsDouble(new JumpReach(pace, from, to, pace.motion(floor, height, deep, over), most).until(over)));
            }
        } catch (ReachStop stopped) {
            return out;
        }
        return out;
    }
}
