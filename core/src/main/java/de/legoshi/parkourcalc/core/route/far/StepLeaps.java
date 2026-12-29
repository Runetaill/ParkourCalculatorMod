package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

final class StepLeaps {

    private static final long LOOKS = 64L;
    private static final long SHORTER_TICKS = 3000L;
    private static final long PAIR_TICKS = 50_000L;
    private static final double PAIR_NEAR = 0.4;

    private static final double RIM = 0.05;
    private static final double BESIDE = 0.6;
    private static final double SLIDES = 0.05;
    private static final double PRESS = 0.5;
    private static final double NEAR = 0.25;
    private static final double EDGE = 1.0e-9;
    private static final double LIFTED = 0.2;
    private static final double EASED = 0.9;
    private static final double WADED = 0.7;
    private static final double CORNER = 0.3;
    static final double MOMENTUM = 1.0;
    private static final int HOPS = 2;
    private static final double HOPS_AT = 0.25;
    private static final double STRAIGHT = 0.05;
    private static final double STRAIGHT_AT = 0.26;
    private static final double HOPS_EASED = 0.4;
    private static final long MEND_NANOS = 60_000_000L;
    private static final double LEAST_BOUNCE = 0.1;
    private static final long REACH_NANOS = 1_000_000_000L;
    private static final int REACHED = 4;
    private static final int OTHERS = 32;
    private static final StepReach.Grid[] REACHES = {StepReach.COARSE, StepReach.FINE};

    private final StepBoard board;
    private final AtomicInteger seeds = new AtomicInteger();
    private final ThreadLocal<StepLeap> leaps = ThreadLocal.withInitial(() -> new StepLeap(seeds.incrementAndGet()));

    StepLeaps(StepBoard board) {
        this.board = board;
    }

    static boolean asks(StepMap.Step step) {
        return (step.to.stands() || step.to.hangs() || step.to.boosts() || step.to.dips()) && (!step.swims || step.from.boosts() || step.to.boosts()) && !step.beside && step.doors.isEmpty();
    }

    void leaves() {
        leaps.remove();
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
        return node.boosts() ? rims(node, PRESS, NEAR) : node.slime ? new double[][]{node.region} : node.rects;
    }

    private static double[][] free(double[] pad, StepLand.Node to) {
        double[][] out = Arrays.stream(to.rects).map(rect -> new double[]{Math.max(pad[0], rect[0]), Math.min(pad[1], rect[1]), Math.max(pad[2], rect[2]), Math.min(pad[3], rect[3])}).filter(rect -> rect[0] <= rect[1] && rect[2] <= rect[3]).toArray(double[][]::new);
        return out.length == 0 ? new double[][]{pad} : out;
    }

    private static double[][] rims(StepLand.Node pool, double beyond, double deep) {
        List<double[]> out = new ArrayList<double[]>();
        for (int side : pool.sides) {
            for (int wall = side ^ 2, i = 0; i < 2; wall ^= 1, i++) {
                int shut = wall;
                if (Arrays.stream(pool.sides).noneMatch(open -> open == shut)) {
                    double[] rim = pool.floor.clone();
                    inside(rim, side, 0.0, RIM);
                    inside(rim, wall, beyond, deep);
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

    List<StepArrival> hops(StepArrival from, StepMap.Step step, double springs, long nanos) {
        return mended(from, step, HOPS, springs, nanos);
    }

    List<StepArrival> solves(StepArrival from, StepMap.Step step, StepMap.Step onward, long nanos) {
        return flies(from, step) ? goesOn(from, step, onward) : together(from, new StepMap.Step[]{step, onward}, 1, 0, onward.weakest(), nanos);
    }

    List<StepArrival> solves(StepArrival from, StepMap.Step step, double springs, long nanos) {
        if (flies(from, step)) {
            return reaches(from, step, null, springs, REACHED);
        }
        List<StepArrival> out = mended(from, step, 0, springs, nanos);
        if (!out.isEmpty() || !step.from.stands() || StepBounces.springs(step.from)) {
            return out;
        }
        double closest = closest();
        out = mended(from, step, 1, springs, nanos * 2L / 3L);
        leaps.get().closest = Math.min(closest, closest());
        return out;
    }

    private List<StepArrival> goesOn(StepArrival from, StepMap.Step step, StepMap.Step onward) {
        for (StepReach.Grid grid : REACHES) {
            List<StepArrival> all = reaches(from, step, onward, onward.weakest(), OTHERS, grid);
            all.sort(Comparator.comparingDouble(at -> lacks(onward, at.player)));
            StepClock until = StepClock.after(REACH_NANOS);
            for (StepArrival at : all) {
                if (until.over() || board.task.over()) {
                    return new ArrayList<StepArrival>();
                }
                double springs = StepBounces.springs(onward.to) ? StepScout.bounces(onward, at.player.motionY) - StepBoard.ALIKE : Double.NEGATIVE_INFINITY;
                if ((!flies(at, onward) || !reaches(at, onward, null, springs, 1).isEmpty()) && from.gives(at)) {
                    return new ArrayList<StepArrival>(Collections.singletonList(at));
                }
            }
        }
        from.ends(step, onward);
        return new ArrayList<StepArrival>();
    }

    private double lacks(StepMap.Step onward, FastPlayer p) {
        return StepGoals.lacks(onward, p, board.map.pace);
    }

    private boolean flies(StepArrival from, StepMap.Step step) {
        return StepBounces.springs(step.from) && from.springs() && step.to.stands() && !board.worlds(from).wet(from);
    }

    private List<StepArrival> reaches(StepArrival from, StepMap.Step step, StepMap.Step onward, double springs, int most, StepReach.Grid... grids) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepLeap leap = leaps.get();
        if (onward == null && from.vain.contains(step.to.id)) {
            leap.misses(Double.MAX_VALUE);
            return out;
        }
        try (RouteTimes.Span span = RouteTimes.span("reach of a bounce")) {
            boolean ends = board.ends(step);
            StepWorlds worlds = board.worlds(from);
            StepReach reach = new StepReach(worlds, from.tick, step.to.height, ends ? free(StepTrial.pad(board.task.goal, step.to), step.to) : pads(step.to));
            StepClock until = StepClock.after(REACH_NANOS);
            long[] looks = {0L};
            BooleanSupplier stop = () -> looks[0]++ % LOOKS == 0L && (until.over() || board.task.over());
            for (StepReach.Grid grid : grids.length == 0 ? REACHES : grids) {
                for (StepReach.Path path : reach.lands(from.player, grid, most, stop, (p, ticks) -> lands(worlds, from, step, p, ticks, springs, ends) && (onward == null || lacks(onward, p) <= 0.0))) {
                    out.add(new StepArrival(from, step.to, path.end, path.keys, path.yaws));
                }
                if (!out.isEmpty() || reach.stopped) {
                    break;
                }
            }
            leap.misses(reach.closest);
            if (onward != null && out.isEmpty() && !reach.stopped) {
                from.ends(step, onward);
            } else if (out.isEmpty() && !reach.stopped && (springs == Double.NEGATIVE_INFINITY || reach.closest > 0.0)) {
                from.vain.add(step.to.id);
            }
            if (board.why != null) {
                RouteWhy.notes("reach " + (out.isEmpty() ? reach.stopped ? "stopped" : "shows no way" : "lands " + out.size()) + " after " + reach.played + " ticks");
            }
        }
        return out;
    }

    private List<StepArrival> mended(StepArrival from, StepMap.Step step, int hops, double springs, long nanos) {
        List<StepArrival> out = together(from, new StepMap.Step[]{step}, 0, hops, springs, nanos);
        if (!out.isEmpty() || step.to.boosts() || step.to.dips()) {
            return out;
        }
        List<StepLeap.Near> nears = new ArrayList<StepLeap.Near>(leaps.get().nears);
        nears.sort(Comparator.comparingDouble(near -> near.miss));
        boolean ends = board.ends(step);
        HopGoal goal = step.to.hangs() ? StepTrial.holding(step.to) : StepTrial.on(ends ? board.task.goal : board.ground.goal(step.to), step.to).rising(springs);
        StepWorlds worlds = board.worlds(from);
        StepMend mend = new StepMend(worlds.at(from.tick));
        for (int i = 0; i < nears.size() && out.isEmpty(); i++) {
            StepClock until = StepClock.after(MEND_NANOS / nears.size());
            mend.lands(from.player, nears.get(i).keys, nears.get(i).yaws, new int[0], step.to, goal, () -> until.over() || board.task.over(), (keys, yaws, cuts) -> {
                FastPlayer end = ModelReplay.states(worlds.from(from.tick), 0, from.player, keys, yaws)[keys.length];
                return lands(worlds, from, step, end, keys.length, springs, ends) && out.add(new StepArrival(from, step.to, end, keys, yaws));
            });
        }
        return out;
    }

    List<StepArrival> together(StepArrival from, List<StepMap.Step> steps, StepMap.Step onward, double springs, long nanos) {
        List<StepMap.Step> all = new ArrayList<StepMap.Step>(steps);
        if (onward != null) {
            all.add(onward);
        }
        return together(from, all.toArray(new StepMap.Step[0]), all.size() - steps.size(), 0, springs, nanos);
    }

    List<StepArrival> together(StepArrival from, StepMap.Step[] steps, double springs, long nanos) {
        return together(from, steps, 0, 0, springs, nanos);
    }

    private List<StepArrival> together(StepArrival from, StepMap.Step[] all, int onward, int hops, double springs, long nanos) {
        try (RouteTimes.Span span = RouteTimes.span(all.length - onward > 1 ? "quick tries, several jumps" : "quick tries, one jump")) {
            List<StepArrival> out = joined(from, all, onward, hops, springs, nanos);
            if (board.why != null && all.length == 1 && out.isEmpty()) {
                board.why.nears(all[0], closest());
                RouteWhy.notes(leaps.get().stops());
            }
            return out;
        }
    }

    private List<StepArrival> joined(StepArrival from, StepMap.Step[] all, int onward, int hops, double springs, long nanos) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepMap.Step[] steps = Arrays.copyOf(all, all.length - onward);
        StepMap.Step last = steps[steps.length - 1];
        boolean ends = board.ends(last);
        StepWorlds worlds = board.worlds(from);
        StepLeap.Leg[] legs = new StepLeap.Leg[hops + steps.length];
        for (int i = 0; i < hops; i++) {
            legs[i] = i < hops - 1 ? new StepLeap.Leg(steps[0].edge, pads(steps[0].edge), Double.NEGATIVE_INFINITY) : hop(steps[0].edge, steps[0].to, CORNER);
        }
        for (int i = 0; i < steps.length; i++) {
            StepLand.Node to = steps[i].to;
            legs[hops + i] = steps[i] == last ? new StepLeap.Leg(to, ends && to.stands() ? free(StepTrial.pad(board.task.goal, to), to) : pads(to), springs) : new StepLeap.Leg(to, pads(to), StepBounces.springs(to) ? lifts(steps[i + 1].to.height - to.height) : Double.NEGATIVE_INFINITY);
        }
        for (int i = 0; i < all.length - 1; i++) {
            StepMap.Step next = all[i + 1];
            legs[hops + i].lacks = StepBounces.springs(next.from) ? p -> lacks(next, p) : null;
        }
        for (int i = 0; i < steps.length; i++) {
            if (i + 2 < steps.length && steps[i].to.stands() && !StepBounces.springs(steps[i].to) && steps[i + 1].to.boosts()) {
                legs[hops + i] = hop(steps[i].to, steps[i + 1].to, STRAIGHT);
                legs[hops + i].pace = STRAIGHT_AT;
                legs[hops + i].eased = EASED;
            }
            if (steps[i].to.boosts() && i + 1 < steps.length) {
                goesOn(legs[hops + i], steps[i + 1].to);
            } else if (steps[i].to.boosts()) {
                leaves(legs[hops + i], steps[i].to.x - steps[i].from.x, steps[i].to.z - steps[i].from.z);
            }
        }
        StepLeap leap = leaps.get();
        if (vain(from, legs)) {
            leap.misses(Double.MAX_VALUE);
            return out;
        }
        StepClock until = StepClock.after(nanos);
        long since = leap.played;
        long[] looks = {0L};
        boolean[] over = {false};
        boolean cuts = legs.length > 1 && Arrays.stream(steps).noneMatch(step -> step.from.boosts() || StepBounces.springs(step.from) || step.to.boosts() || step.to.dips());
        BooleanSupplier stop = () -> {
            if (looks[0]++ % LOOKS == 0L) {
                over[0] = until.over() || board.task.over() || cuts && hopeless(leap.played - since, leap.closest);
            }
            return over[0];
        };
        StepLeap.Landing landing = (p, ticks) -> {
            if (!lands(worlds, from, last, p, ticks, springs, ends)) {
                return false;
            }
            out.add(0, arrives(leap, from, steps, hops, p, ticks));
            return true;
        };
        int longest = StepLeap.MOST;
        long ticks = Long.MAX_VALUE / 2;
        StepLand.Node under = steps[0].edge.kind == StepLand.Kind.START && from.player.onGround ? board.ground.under(from.player, worlds.at(from.tick)) : null;
        StepLand.Node edge = under == null ? steps[0].edge : under;
        while (leap.lands(worlds, from, edge, legs, longest, ticks, stop, landing)) {
            longest = leap.landedAt - 1;
            ticks = SHORTER_TICKS;
        }
        return out;
    }

    private static StepLeap.Leg hop(StepLand.Node on, StepLand.Node next, double corner) {
        double[][] pads = pads(on);
        double least = Arrays.stream(pads).mapToDouble(pad -> HopRects.gap(pad, next.floor)).min().getAsDouble();
        double[][] near = Arrays.stream(pads).filter(pad -> HopRects.gap(pad, next.floor) < least + corner).map(double[]::clone).toArray(double[][]::new);
        for (double[] pad : near) {
            for (int axis = 0; axis < 4; axis += 2) {
                double low = Math.min(pad[axis + 1], Math.max(pad[axis], next.floor[axis] - corner));
                double high = Math.max(pad[axis], Math.min(pad[axis + 1], next.floor[axis + 1] + corner));
                pad[axis] = low == pad[axis + 1] ? Math.max(pad[axis], low - corner) : low;
                pad[axis + 1] = high == pad[axis] ? Math.min(pad[axis + 1], high + corner) : Math.max(high, Math.min(pad[axis + 1], pad[axis] + corner));
            }
        }
        StepLeap.Leg out = new StepLeap.Leg(on, near, Double.NEGATIVE_INFINITY);
        double x = next.x - (near[0][0] + near[0][1]) / 2.0;
        double z = next.z - (near[0][2] + near[0][3]) / 2.0;
        double far = Math.max(EDGE, Math.hypot(x, z));
        out.onward = new double[]{x / far, z / far};
        out.pace = HOPS_AT;
        out.eased = HOPS_EASED;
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
        kick.presses = kick.pads;
        kick.pads = rims(kick.to, -BESIDE, BESIDE + SLIDES);
        leaves(kick, x, z);
        kick.eased = EASED;
        kick.next = next;
        kick.pace = StepLeap.pace(HopRects.gap(kick.to.floor, next.floor), next, kick.to.height + LIFTED);
    }

    private static boolean vain(StepArrival from, StepLeap.Leg[] legs) {
        StepLeap.Leg first = legs[0];
        boolean wades = from.node.dips() && first.to.boosts() && first.pace > StepLeap.SWIFT;
        return wades && from.player.motionX * first.onward[0] + from.player.motionZ * first.onward[1] < WADED * first.pace || Arrays.stream(legs).anyMatch(leg -> leg.to.boosts() && leg.pace >= StepLeap.FASTEST);
    }

    private static boolean hopeless(long ticks, double closest) {
        return ticks > PAIR_TICKS && closest * closest * ticks > PAIR_NEAR * PAIR_NEAR * PAIR_TICKS;
    }

    private static StepArrival arrives(StepLeap leap, StepArrival from, StepMap.Step[] steps, int hops, FastPlayer p, int ticks) {
        StepArrival at = from;
        int since = 0;
        for (int i = 0; i < steps.length; i++) {
            boolean last = i == steps.length - 1;
            int until = last ? ticks : leap.landed[hops + i];
            at = new StepArrival(at, steps[i].to, last ? p.copy() : leap.bounced[hops + i], Arrays.copyOfRange(leap.keys, since, until), Arrays.copyOfRange(leap.yaws, since, until));
            since = until;
        }
        leap.landedAt = ticks;
        return at;
    }

    boolean lands(StepWorlds worlds, StepArrival from, StepMap.Step step, FastPlayer p, int ticks, double springs, boolean ends) {
        if (ends && StepWorlds.on(p, board.task.goal)) {
            return true;
        }
        StepLand.Node on = ends || p.motionY < springs ? null : board.ground.under(p, worlds.at(from.tick + ticks - 1));
        if (on == null || on != step.to && (!step.to.dips() || on.dip != step.to)) {
            return false;
        }
        return step.to.hangs() ? worlds.holds(p, from.tick + ticks) : !StepBounces.springs(step.to) || board.leadsOn(step.to, p.motionY);
    }
}
