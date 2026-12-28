package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

final class StepLeaps {

    private static final long LOOKS = 64L;
    private static final long SHORTER_TICKS = 3000L;
    private static final long PAIR_TICKS = 50_000L;
    private static final double PAIR_NEAR = 0.4;

    private static final double RIM = 0.05;
    private static final double PRESS = 0.5;
    private static final double NEAR = 0.25;
    private static final double EDGE = 1.0e-9;
    private static final double LIFTED = 0.2;
    private static final double EASED = 0.9;
    private static final double LEAST_BOUNCE = 0.1;

    private final StepBoard board;
    private final AtomicInteger seeds = new AtomicInteger();
    private final ThreadLocal<StepLeap> leaps = ThreadLocal.withInitial(() -> new StepLeap(seeds.incrementAndGet()));

    StepLeaps(StepBoard board) {
        this.board = board;
    }

    static boolean asks(StepMap.Step step) {
        return (step.to.stands() || step.to.hangs() || step.to.boosts()) && (!step.swims || step.from.boosts() || step.to.boosts()) && !step.beside && step.doors.isEmpty();
    }

    double closest() {
        return leaps.get().closest;
    }

    private static double lifts(double rise) {
        double vy = LEAST_BOUNCE;
        while (top(vy) < rise) {
            vy += LEAST_BOUNCE / 10.0;
        }
        return vy;
    }

    private static double top(double vy) {
        double y = 0.0;
        for (double speed = vy; speed > 0.0; speed = StepFlight.falling(speed)) {
            y += speed;
        }
        return y;
    }

    static double[][] pads(StepLand.Node node) {
        return node.boosts() ? rims(node) : node.slime ? new double[][]{node.region} : node.rects;
    }

    private static double[][] rims(StepLand.Node pool) {
        List<double[]> out = new ArrayList<double[]>();
        for (int side : pool.sides) {
            for (int wall = side ^ 2, i = 0; i < 2; wall ^= 1, i++) {
                int shut = wall;
                if (Arrays.stream(pool.sides).noneMatch(open -> open == shut)) {
                    double[] rim = pool.floor.clone();
                    inside(rim, side, 0.0, RIM);
                    inside(rim, wall, PRESS, NEAR);
                    out.add(rim);
                }
            }
        }
        return out.isEmpty() ? new double[][]{pool.floor} : out.toArray(new double[0][]);
    }

    private static void inside(double[] rect, int side, double beyond, double deep) {
        double edge = rect[side];
        double way = side % 2 == 0 ? 1.0 : -1.0;
        rect[side] = edge - way * beyond;
        rect[side ^ 1] = edge + way * deep;
    }

    List<StepArrival> lands(StepArrival from, StepMap.Step step, double springs, long nanos) {
        return together(from, new StepMap.Step[]{step}, springs, nanos);
    }

    List<StepArrival> together(StepArrival from, StepMap.Step[] steps, double springs, long nanos) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepMap.Step last = steps[steps.length - 1];
        boolean ends = board.ends(last);
        StepWorlds worlds = board.worlds(from);
        StepLeap.Leg[] legs = new StepLeap.Leg[steps.length];
        for (int i = 0; i < legs.length; i++) {
            StepLand.Node to = steps[i].to;
            legs[i] = steps[i] == last ? new StepLeap.Leg(to, ends && to.stands() ? new double[][]{StepTrial.pad(board.task.goal, to)} : pads(to), springs) : new StepLeap.Leg(to, pads(to), StepBounces.springs(to) ? lifts(steps[i + 1].to.height - to.height) : Double.NEGATIVE_INFINITY);
        }
        for (int i = 0; i < legs.length; i++) {
            if (steps[i].to.boosts() && i + 1 < legs.length) {
                goesOn(legs[i], steps[i + 1].to);
            } else if (steps[i].to.boosts()) {
                leaves(legs[i], steps[i].to.x - steps[i].from.x, steps[i].to.z - steps[i].from.z);
            }
        }
        StepLeap leap = leaps.get();
        StepClock until = StepClock.after(nanos);
        long since = leap.played;
        long[] looks = {0L};
        boolean[] over = {false};
        BooleanSupplier stop = () -> {
            if (looks[0]++ % LOOKS == 0L) {
                over[0] = until.over() || board.task.over() || legs.length > 1 && !legs[0].to.boosts() && hopeless(leap.played - since, leap.closest);
            }
            return over[0];
        };
        StepLeap.Landing landing = (p, ticks) -> {
            if (!lands(worlds, from, last, p, ticks, springs, ends)) {
                return false;
            }
            out.add(0, arrives(leap, from, steps, p, ticks));
            return true;
        };
        int longest = StepLeap.MOST;
        long ticks = Long.MAX_VALUE / 2;
        while (leap.lands(worlds, from, steps[0].edge, legs, longest, ticks, stop, landing)) {
            longest = leap.landedAt - 1;
            ticks = SHORTER_TICKS;
        }
        return out;
    }

    private static void leaves(StepLeap.Leg kick, double x, double z) {
        double[][] onward = Arrays.stream(kick.pads).filter(pad -> (pad[0] + pad[1] - 2.0 * kick.to.x) * x + (pad[2] + pad[3] - 2.0 * kick.to.z) * z > 0.0).toArray(double[][]::new);
        kick.pads = onward.length > 0 ? onward : kick.pads;
    }

    private static void goesOn(StepLeap.Leg kick, StepLand.Node next) {
        double x = next.x - kick.to.x;
        double z = next.z - kick.to.z;
        double far = Math.max(EDGE, Math.hypot(x, z));
        kick.onward = new double[]{x / far, z / far};
        leaves(kick, x, z);
        kick.pace = EASED * StepLeap.pace(HopRects.gap(kick.to.floor, next.floor), next.height - kick.to.height - (next.boosts() ? StepBlocks.WET : 0.0) - LIFTED);
    }

    private static boolean hopeless(long ticks, double closest) {
        return ticks > PAIR_TICKS && closest * closest * ticks > PAIR_NEAR * PAIR_NEAR * PAIR_TICKS;
    }

    private static StepArrival arrives(StepLeap leap, StepArrival from, StepMap.Step[] steps, FastPlayer p, int ticks) {
        StepArrival at = from;
        int since = 0;
        for (int i = 0; i < steps.length; i++) {
            boolean last = i == steps.length - 1;
            int until = last ? ticks : leap.landed[i];
            at = new StepArrival(at, steps[i].to, last ? p.copy() : leap.bounced[i], Arrays.copyOfRange(leap.keys, since, until), Arrays.copyOfRange(leap.yaws, since, until));
            since = until;
        }
        leap.landedAt = ticks;
        return at;
    }

    boolean lands(StepWorlds worlds, StepArrival from, StepMap.Step step, FastPlayer p, int ticks, double springs, boolean ends) {
        if (ends && StepWorlds.on(p, board.task.goal)) {
            return true;
        }
        if (ends || p.motionY < springs || board.ground.under(p, worlds.at(from.tick + ticks - 1)) != step.to) {
            return false;
        }
        return step.to.hangs() ? worlds.holds(p, from.tick + ticks) : !StepBounces.springs(step.to) || board.leadsOn(step.to, p.motionY);
    }
}
