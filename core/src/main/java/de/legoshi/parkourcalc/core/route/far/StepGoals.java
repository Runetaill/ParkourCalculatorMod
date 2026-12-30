package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopCarry;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import java.util.stream.IntStream;

final class StepGoals {

    private static final int[][] PARTS = {{0, 2}, {1, 2}, {0, 4}, {1, 4}, {2, 2}, {3, 2}, {0, Integer.MAX_VALUE}};
    private static final double[] REACHES = {1.0, 0.95, 0.9, 0.8, 0.7, 0.6};
    static final int MOST_PARTS = PARTS.length - 1;
    static final int NO_NEARER = MOST_PARTS;
    private static final double RUN_UP = 0.6;
    private static final double LEAST_RUN_UP = 0.1;
    private static final double FASTEST_FALL = 0.29;
    static final int LANDING = 2;
    private static final double SHORT = 0.3;
    private static final double SURE = 0.1;
    private static final double MOST_HELD = 4.0;
    private static final double HELD = 0.25;

    private StepGoals() {
    }

    static RouteGoal on(StepLand.Node node) {
        return box(node.region[0], node.region[1], node.region[2], node.region[3], node.height);
    }

    static RouteGoal further(StepLand.Node node, StepLand.Node next, List<FastPlayer> landed, int part) {
        int most = PARTS[part][1];
        return beyond(node, next, landed, PARTS[part][0], gap -> gap / most);
    }

    static HopCarry carry(StepMap.Step next, double[] pad, List<FastPlayer> landed, double pace, int part) {
        HopCarry out = null;
        double least = Double.POSITIVE_INFINITY;
        for (FastPlayer p : landed) {
            int ticks = flies(next, p.motionY);
            double[] off = StepFlight.offSlime(ticks, pace);
            double x = p.posX + off[0] * p.motionX;
            double z = p.posZ + off[0] * p.motionZ;
            double gap = gap(new double[]{x, x, z, z}, pad);
            double wants = off[1] * REACHES[part];
            if (ticks > 0 && gap - wants < least) {
                least = gap - wants;
                out = new HopCarry(off[0], wants, pad, x < pad[0] + pad[1] - x, z < pad[2] + pad[3] - z);
            }
        }
        return least > 0.0 ? out : null;
    }

    static boolean tooSlow(StepMap.Step next, FastPlayer p, double pace) {
        return lacks(next, p, pace) > 0.0;
    }

    static boolean outOfReach(StepMap.Step next, FastPlayer p, double pace) {
        return next.from.slime && (next.to.stands() || next.to.hangs()) && lacks(next, p, pace) > SURE - SHORT;
    }

    static double lacks(StepMap.Step next, FastPlayer p, double pace) {
        int ticks = flies(next, p.motionY);
        if (ticks <= 0) {
            return 0.0;
        }
        double[] off = StepFlight.offSlime(ticks, pace);
        double x = p.posX + off[0] * p.motionX;
        double z = p.posZ + off[0] * p.motionZ;
        return gap(new double[]{x, x, z, z}, next.to.region) - off[1] - SHORT;
    }

    static boolean hopeless(StepArrival landed, StepMap.Step into, StepMap.Step next, double pace) {
        StepArrival before = landed.before;
        if (tooFar(next, landed.player.motionY, pace)) {
            return true;
        }
        if (into == null || !StepBounces.springs(before.node) || !tooSlow(next, landed.player, pace)) {
            return false;
        }
        int first = flies(into, before.player.motionY);
        int then = flies(next, landed.player.motionY);
        if (first <= 0 || then <= 0) {
            return false;
        }
        double x = next.to.x - landed.player.posX;
        double z = next.to.z - landed.player.posZ;
        double far = Math.max(1.0e-9, Math.hypot(x, z));
        double[] toward = {x / far, z / far};
        double[] off = StepFlight.offSlime(then, pace);
        double missing = 0.0;
        for (double held = 0.0; held <= MOST_HELD; held += HELD) {
            double most = StepFlight.most(first, pace, 1.0 - held, off[0], along(toward, before.player.posX, before.player.posZ), along(toward, before.player.motionX, before.player.motionZ));
            missing = Math.max(missing, -along(new double[]{-toward[0], -toward[1]}, next.to.region) - most - held * along(toward, into.to.region) - off[1]);
        }
        return missing > SHORT;
    }

    private static double along(double[] way, double x, double z) {
        return way[0] * x + way[1] * z;
    }

    private static double along(double[] way, double[] region) {
        return Math.max(way[0] * region[0], way[0] * region[1]) + Math.max(way[1] * region[2], way[1] * region[3]);
    }

    static boolean reaches(StepMap.Step next, double vy, double pace) {
        return next.springs.size() == 1 && (next.to.stands() || next.to.hangs()) && !tooFar(next, vy, pace);
    }

    static StepMap.Step easiest(StepMap steps, StepMap.Step next, double vy, double pace) {
        return !next.from.slime || !next.to.hangs() ? next : steps.from(next.from).stream()
                .filter(rung -> rung.to.hangs() && rung.to.group == next.to.group && reaches(rung, vy, pace))
                .max(Comparator.comparingInt(rung -> flies(rung, vy))).orElse(next);
    }

    static boolean tooFar(StepMap.Step next, double vy, double pace) {
        return next.springs.size() == 1 && gap(next) >= reach(flies(next, vy), vy, pace);
    }

    static double reach(int ticks, double vy, double pace) {
        return reach(StepFlight.offSlime(ticks, pace), fastest(vy, pace));
    }

    static double reach(double[] off, double fastest) {
        return off[0] * fastest + off[1];
    }

    static double fastest(double vy, double pace) {
        return Math.min(FASTEST_FALL * pace, StepFlight.fastest(vy, pace));
    }

    static double gap(StepMap.Step next) {
        return gap(next.from.region, next.to.region);
    }

    static boolean bouncesTwice(StepMap.Step step, double vy, int took) {
        int once = flies(step, vy);
        return once > 0 && took > once + LANDING;
    }

    static int flies(StepMap.Step next, double vy) {
        return next.springs.size() == 1 ? StepLand.flies(vy, next.springs.get(0)) - 1 : 0;
    }

    private static double gap(double[] from, double[] to) {
        return Math.hypot(Math.max(0.0, Math.max(to[0] - from[1], from[0] - to[1])), Math.max(0.0, Math.max(to[2] - from[3], from[2] - to[3])));
    }

    static RouteGoal runUp(StepLand.Node node, StepLand.Node next, List<FastPlayer> landed) {
        return beyond(node, next, landed, 3, gap -> Math.abs(gap) < LEAST_RUN_UP ? Double.NaN : Math.max(-RUN_UP, Math.min(RUN_UP, gap / 2.0)));
    }

    private static RouteGoal beyond(StepLand.Node node, StepLand.Node next, List<FastPlayer> landed, int rank, DoubleUnaryOperator share) {
        double[] pad = node.region;
        double x = next == null ? 0.0 : next.x - node.x;
        double z = next == null ? 0.0 : next.z - node.z;
        double[] onward = {-x, x, -z, z};
        int side = IntStream.range(0, 4).boxed().sorted(Comparator.comparingDouble((Integer i) -> -onward[i])).skip(rank).findFirst().get();
        boolean high = side % 2 == 1;
        double[] top = HopRects.hull(node.rects);
        double edge = high ? Math.min(pad[side], top[side]) : Math.max(pad[side], top[side]);
        double there = landed.stream().mapToDouble(p -> side < 2 ? p.posX : p.posZ).reduce((a, b) -> high ? Math.max(a, b) : Math.min(a, b)).orElse(pad[side ^ 1]);
        double more = share.applyAsDouble(edge - there);
        double[] box = pad.clone();
        box[side ^ 1] = there + more;
        return Double.isNaN(more) ? null : box(box[0], box[1], box[2], box[3], node.height);
    }

    private static RouteGoal box(double west, double east, double north, double south, double height) {
        List<Constraint> out = new ArrayList<Constraint>();
        out.add(Constraint.range(Constraint.Field.X, west, east, true, true));
        out.add(Constraint.range(Constraint.Field.Z, north, south, true, true));
        out.add(Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, height));
        return new ConstraintGoal(out, height);
    }
}
