package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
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

    private static final double FAST = 0.15;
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
    private static final double STAIR_AT = 0.24;
    private static final double STAIR_EASED = 0.8;
    private static final long MEND_NANOS = 60_000_000L;
    private static final double LEAST_BOUNCE = 0.1;
    private static final long REACH_NANOS = 1_000_000_000L;
    private static final int REACHED = 4;
    private static final int OTHERS = 32;
    private static final int BRANCHES = 2;
    private static final double EASES = 0.25;
    private static final double ALIKE = 0.004;
    private static final StepReach.Grid[] REACHES = {StepReach.COARSE, StepReach.FINE, StepReach.AHEAD_ONLY};
    private static final double NEARLY = 0.15;

    private final StepBoard board;
    private final StepSprings springs;
    private final AtomicInteger seeds = new AtomicInteger();
    private final ThreadLocal<StepClock> allowed = new ThreadLocal<StepClock>();
    private final ThreadLocal<StepLeap> leaps = ThreadLocal.withInitial(() -> new StepLeap(seeds.incrementAndGet()));

    StepLeaps(StepBoard board) {
        this.board = board;
        this.springs = new StepSprings(board);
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

    void allows(int level) {
        allowed.set(StepClock.after(REACH_NANOS << level));
    }

    void allows(int level, long parts) {
        allowed.set(StepClock.after((REACH_NANOS << level) / parts));
    }

    void allowsAny() {
        allowed.remove();
    }

    List<StepArrival> hops(StepArrival from, StepMap.Step step, double springs, long nanos) {
        return mended(from, step, HOPS, springs, nanos);
    }

    List<StepArrival> solves(StepArrival from, StepMap.Step step, StepMap.Step onward, long nanos) {
        if (flies(from, step)) {
            return reaches(from, step, onward, onward.weakest());
        }
        StepClock until = StepClock.after(nanos);
        List<StepArrival> out = new ArrayList<StepArrival>();
        while (out.isEmpty() && !until.over() && !board.task.over()) {
            List<StepArrival> rough = together(from, new StepMap.Step[]{step, onward}, 1, 0, onward.weakest(), nanos);
            if (rough.isEmpty()) {
                break;
            }
            out = sharper(rough.get(0), step, onward);
        }
        return out;
    }

    private List<StepArrival> sharper(StepArrival landing, StepMap.Step step, StepMap.Step onward) {
        StepArrival from = landing.before;
        FastPlayer[] states = ModelReplay.states(board.worlds(from).from(from.tick), 0, from.player, landing.keys, landing.yaws);
        int leaves = landing.keys.length;
        while (leaves > 0 && !states[leaves - 1].onGround) {
            leaves--;
        }
        List<StepArrival> out = new ArrayList<StepArrival>();
        if (leaves > 0 && leaves < landing.keys.length && step.to.stands() && !states[leaves].onGround) {
            soars(from, states[leaves], Arrays.copyOf(landing.keys, leaves), Arrays.copyOf(landing.yaws, leaves), step, onward, onward.weakest(), out);
        }
        if (out.isEmpty() && lacks(onward, new double[0][], landing.player) <= 0.0 && goesOn(board.worlds(from), landing.tick, landing.player, onward, board.task::over)) {
            out.add(landing);
        }
        return out;
    }

    private List<StepArrival> chains(StepArrival from, List<StepMap.Step> steps, StepMap.Step onward, double springs, long nanos) {
        StepClock until = StepClock.after(nanos);
        List<StepArrival> out = new ArrayList<StepArrival>();
        do {
            List<StepArrival> firsts = solves(from, steps.get(0), steps.get(1), nanos);
            for (int i = 0; i < Math.min(BRANCHES, firsts.size()) && out.isEmpty() && !until.over(); i++) {
                out.addAll(chained(firsts.get(i), steps, 1, onward, springs, until));
            }
            if (firsts.isEmpty()) {
                break;
            }
        } while (out.isEmpty() && !flies(from, steps.get(0)) && !until.over() && !board.task.over());
        return out;
    }

    private List<StepArrival> chained(StepArrival from, List<StepMap.Step> steps, int i, StepMap.Step onward, double springs, StepClock until) {
        boolean last = i == steps.size() - 1;
        StepMap.Step next = last ? onward : steps.get(i + 1);
        List<StepArrival> out = reaches(from, steps.get(i), next, next == null ? springs : next.weakest());
        if (last) {
            return out;
        }
        for (int k = 0; k < Math.min(BRANCHES, out.size()) && !until.over(); k++) {
            List<StepArrival> ends = chained(out.get(k), steps, i + 1, onward, springs, until);
            if (!ends.isEmpty()) {
                return ends;
            }
        }
        return new ArrayList<StepArrival>();
    }

    private boolean soars(StepArrival from, List<StepMap.Step> steps) {
        boolean soars = steps.size() > 1 && steps.get(0).to.stands();
        for (int i = 1; i < steps.size(); i++) {
            soars &= StepBounces.springs(steps.get(i).from) && steps.get(i).to.stands();
        }
        return soars && !board.worlds(from).wet(from);
    }

    List<StepArrival> solves(StepArrival from, StepMap.Step step, double springs, long nanos) {
        if (flies(from, step)) {
            return reaches(from, step, null, springs);
        }
        List<StepArrival> out = step.to.hangs() && bounces(from, step) ? grabs(from, step, springs) : new ArrayList<StepArrival>();
        if (!out.isEmpty()) {
            return out;
        }
        out = mended(from, step, 0, springs, nanos);
        if (!out.isEmpty() || !step.from.stands() || StepBounces.springs(step.from)) {
            return out;
        }
        double closest = closest();
        out = mended(from, step, 1, springs, nanos * 2L / 3L);
        leaps.get().closest = Math.min(closest, closest());
        return out;
    }

    private double lacks(StepMap.Step onward, double[][] works, FastPlayer p) {
        double lacks = StepGoals.lacks(onward, p, board.map.pace);
        double off = lacks > 0.0 ? 0.0 : StepSprings.off(works, p.posX, p.posZ);
        return off > 0.0 ? off : lacks;
    }

    boolean barren(StepArrival from, StepMap.Step into, StepMap.Step next) {
        return works(board.worlds(from), from.tick, into, next, StepScout.bounces(into, from.player.motionY)) == StepSprings.NOWHERE;
    }

    HopGoal works(StepArrival from, StepMap.Step into, StepMap.Step next) {
        double[][] works = works(board.worlds(from), from.tick, into, next, StepScout.bounces(into, from.player.motionY));
        if (works.length == 0) {
            return null;
        }
        double[] all = works[0].clone();
        for (double[] one : works) {
            all[0] = Math.min(all[0], one[0]);
            all[1] = Math.max(all[1], one[1]);
            all[2] = Math.min(all[2], one[2]);
            all[3] = Math.max(all[3], one[3]);
        }
        return HopGoal.stand(all[0], all[1], all[2], all[3], into.to.height).rising(next.weakest());
    }

    private double[][] works(StepWorlds worlds, int tick, StepMap.Step into, StepMap.Step next, double bounce) {
        return (next.to.stands() || next.to.hangs()) && StepBounces.springs(next.from) ? springs.pads(worlds, tick, into, next, lands(next), bounce) : new double[0][];
    }

    private double[][] lands(StepMap.Step step) {
        return board.ends(step) && step.to.stands() ? free(StepTrial.pad(board.task.goal, step.to), step.to) : pads(step.to);
    }

    private boolean flies(StepArrival from, StepMap.Step step) {
        return step.to.stands() && bounces(from, step);
    }

    private boolean bounces(StepArrival from, StepMap.Step step) {
        return StepBounces.springs(step.from) && from.springs() && !board.worlds(from).wet(from);
    }

    private List<StepArrival> reaches(StepArrival from, StepMap.Step step, StepMap.Step onward, double springs) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        if (from.fails(step, onward)) {
            leaps.get().misses(Double.MAX_VALUE);
            return out;
        }
        StepReach reach = soars(from, from.player, new int[0], new float[0], step, onward, springs, out);
        if (onward != null && out.isEmpty() && !reach.stopped) {
            from.ends(step, onward);
        } else if (out.isEmpty() && !reach.stopped && (springs == Double.NEGATIVE_INFINITY || reach.closest > 0.0)) {
            from.notes().vain.add(step.to.id);
            if (onward == null && step.doors.isEmpty() && !step.swims && !StepBounces.springs(step.from)) {
                step.fallsShort(reach.closest, towards(from.player, step.to) >= FAST);
            }
        }
        if (board.why != null) {
            RouteWhy.notes("reach " + (out.isEmpty() ? reach.stopped ? "stopped" : "shows no way" : "lands " + out.size()) + " after " + reach.played + " ticks");
        }
        return out;
    }

    private List<StepArrival> grabs(StepArrival from, StepMap.Step step, double springs) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        List<Integer> alone = Collections.singletonList(step.to.id);
        if (!from.notes().vainBefore.contains(alone) && !soars(from, from.player, new int[0], new float[0], step, null, springs, out).stopped && out.isEmpty()) {
            from.notes().vainBefore.add(alone);
        }
        return out;
    }

    private StepReach soars(StepArrival from, FastPlayer start, int[] keys, float[] yaws, StepMap.Step step, StepMap.Step onward, double springs, List<StepArrival> out) {
        try (RouteTimes.Span span = RouteTimes.span("reach of a bounce")) {
            boolean ends = board.ends(step);
            StepWorlds worlds = board.worlds(from);
            int since = keys.length;
            StepClock most = allowed.get();
            if (most != null && most.over()) {
                StepReach spent = new StepReach(worlds, from.tick + since, step.to, lands(step));
                spent.stopped = true;
                leaps.get().misses(Double.MAX_VALUE);
                return spent;
            }
            double[][] works = onward == null ? null : works(worlds, from.tick, step, onward, StepScout.bounces(step, from.player.motionY));
            StepReach reach = new StepReach(worlds, from.tick + since, step.to, works == null || works.length == 0 ? lands(step) : works).onward(onward == null ? new double[2] : StepSprings.way(onward));
            StepClock until = StepClock.after(REACH_NANOS);
            long[] looks = {0L};
            BooleanSupplier over = () -> until.over() || most != null && most.over() || board.task.over();
            BooleanSupplier stop = () -> looks[0]++ % LOOKS == 0L && over.getAsBoolean();
            for (StepReach.Grid grid : REACHES) {
                if (grid == StepReach.AHEAD_ONLY && reach.closest > NEARLY) {
                    break;
                }
                for (StepReach.Path path : reach.lands(start, grid, onward == null ? REACHED : OTHERS, stop, (p, ticks) -> {
                    double lacks = onward == null ? -Math.round(p.motionY / ALIKE) : lacks(onward, works, p);
                    return onward != null && lacks > 0.0 || !lands(worlds, from, step, p, since + ticks, springs, ends) ? StepReach.REFUSED : lacks;
                })) {
                    if (onward != null && out.size() >= BRANCHES) {
                        break;
                    }
                    if (onward != null && over.getAsBoolean()) {
                        reach.stopped = true;
                        break;
                    }
                    StepArrival landing = new StepArrival(from, step.to, path.end, joins(keys, path.keys), joins(yaws, path.yaws));
                    if (onward == null || goesOn(worlds, landing.tick, path.end, onward, stop) && from.gives(landing)) {
                        out.add(landing);
                    }
                }
                reach.stopped |= onward != null && out.isEmpty() && over.getAsBoolean();
                if (!out.isEmpty() || reach.stopped) {
                    break;
                }
            }
            leaps.get().misses(reach.closest);
            return reach;
        }
    }

    private static double towards(FastPlayer player, StepLand.Node to) {
        double x = to.x - player.posX;
        double z = to.z - player.posZ;
        double far = Math.hypot(x, z);
        return far == 0.0 ? 0.0 : (player.motionX * x + player.motionZ * z) / far;
    }

    private static int[] joins(int[] first, int[] then) {
        int[] out = Arrays.copyOf(first, first.length + then.length);
        System.arraycopy(then, 0, out, first.length, then.length);
        return out;
    }

    private static float[] joins(float[] first, float[] then) {
        float[] out = Arrays.copyOf(first, first.length + then.length);
        System.arraycopy(then, 0, out, first.length, then.length);
        return out;
    }

    private List<StepArrival> mended(StepArrival from, StepMap.Step step, int hops, double springs, long nanos) {
        List<StepArrival> out = together(from, new StepMap.Step[]{step}, 0, hops, springs, nanos);
        if (!out.isEmpty() || step.to.boosts() || step.to.dips()) {
            return out;
        }
        return mends(from, step, springs);
    }

    List<StepArrival> climbs(StepArrival from, StepMap.Step stair, StepMap.Step step, long nanos) {
        List<StepArrival> out = together(from, new StepMap.Step[]{stair, step}, 0, HOPS, Double.NEGATIVE_INFINITY, nanos);
        return out.isEmpty() ? mends(from, step, Double.NEGATIVE_INFINITY) : out;
    }

    static boolean stair(StepMap.Step stair, StepMap.Step step) {
        double up = stair.to.height - stair.from.height;
        return stair.from.stands() && stair.to.stands() && !stair.from.slime && !stair.to.slime && stair.doors.isEmpty() && up > 0.0 && up <= MovementRules.STEP_HEIGHT
                && (step.to.stands() || step.to.hangs()) && HopRects.gap(stair.from.rects, stair.to.rects) <= STRAIGHT && HopRects.gap(step.from.rects, step.to.rects) > CORNER;
    }

    private List<StepArrival> mends(StepArrival from, StepMap.Step step, double springs) {
        List<StepArrival> out = new ArrayList<StepArrival>();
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
        if (soars(from, steps)) {
            return chains(from, steps, onward, springs, nanos);
        }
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
        boolean climbs = hops > 0 && steps.length > 1 && stair(steps[0], steps[1]);
        for (int i = 0; i < hops; i++) {
            legs[i] = i < hops - 1 ? new StepLeap.Leg(steps[0].edge, pads(steps[0].edge), Double.NEGATIVE_INFINITY) : hop(steps[0].edge, climbs ? steps[1].to : steps[0].to, CORNER);
        }
        for (int i = 0; i < steps.length; i++) {
            StepLand.Node to = steps[i].to;
            legs[hops + i] = steps[i] == last ? new StepLeap.Leg(to, lands(last), springs) : new StepLeap.Leg(to, pads(to), StepBounces.springs(to) ? lifts(steps[i + 1].to.height - to.height) : Double.NEGATIVE_INFINITY);
        }
        double bounce = from.player.motionY;
        for (int i = 0; i < all.length - 1; i++) {
            StepMap.Step next = all[i + 1];
            bounce = StepScout.bounces(all[i], bounce);
            if (StepBounces.springs(next.from)) {
                double[][] works = works(worlds, from.tick, all[i], next, bounce);
                legs[hops + i].pads = works.length == 0 ? legs[hops + i].pads : works;
                double eases = i == all.length - 2 && onward > 0 && next.to.stands() ? EASES : 0.0;
                legs[hops + i].lacks = p -> lacks(next, works, p) - eases;
            }
        }
        for (int i = 0; i < steps.length; i++) {
            if (i + 2 < steps.length && steps[i].to.stands() && !StepBounces.springs(steps[i].to) && steps[i + 1].to.boosts()) {
                legs[hops + i] = hop(steps[i].to, steps[i + 1].to, STRAIGHT);
                legs[hops + i].pace = STRAIGHT_AT;
                legs[hops + i].eased = EASED;
            }
            if (climbs && i == 0) {
                legs[hops] = hop(steps[0].to, steps[1].to, STRAIGHT);
                legs[hops].pads = pads(steps[1].to);
                legs[hops].pace = STAIR_AT;
                legs[hops].eased = STAIR_EASED;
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
        boolean cuts = legs.length > 1 && !climbs && Arrays.stream(steps).noneMatch(step -> step.from.boosts() || StepBounces.springs(step.from) || step.to.boosts() || step.to.dips());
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

    private boolean goesOn(StepWorlds worlds, int tick, FastPlayer p, StepMap.Step next, BooleanSupplier stop) {
        return !next.to.stands() && !next.to.hangs() || !StepBounces.springs(next.from) || StepSprings.goesOn(worlds, tick, p, next, lands(next), stop);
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
