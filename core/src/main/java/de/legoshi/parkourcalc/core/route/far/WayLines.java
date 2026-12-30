package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

final class WayLines {

    static final int LONGEST = 90;
    private static final int MORE_RUNS = 6;
    private static final int TRIES_PER_RUN = 6;
    private static final int[] JOINED = {1, 3};
    private static final int JOINED_LINES = 3;
    private static final int JOINED_TRIES = 12;
    private static final double MOST_MISS = 0.4;
    private static final int MOST_LATER = 3;
    private static final double CLOSE = 0.02;
    private static final int CLOSE_LATER = 9;
    private static final long JOINED_NANOS = 25_000_000L;
    private static final int TIGHTENED = 4;
    private static final int TIGHTENED_TRIES = 14;
    private static final long TIGHTENED_NANOS = 60_000_000L;
    private static final double[] GUESS_SECONDS = {0.04, 0.12, 0.36};
    private static final int[] GUESSES = {9, 0, 8, 4, 7, 3, 1, 2, 5, 6};
    private static final int MOST_GUESSES = 3;
    private static final double[] FASTER = {0.02, 0.04, 0.06, 0.09, 0.13};
    private static final double FASTER_SHARE = 2.0;
    private static final double SLOWEST = 0.05;
    private static final double EDGE = 0.01;
    private static final double SLIME_EDGE = 0.31;
    private static final double BACK = 2.0;
    private static final double[] SPEEDS = {0.25, 0.25, 0.25, 0.15, 0.31};
    private static final int OVER = FASTER.length + 4;
    private static final int BEHIND = FASTER.length + 3;
    private static final double BEHIND_SHARE = 2.0;
    private static final double PAST = 0.31;

    private final FastWorld world;
    private final HopScenes scenes;
    private final Function<StepLand.Node, HopGoal> goals;
    private final BooleanSupplier over;
    private final KeptLines kept;

    WayLines(FastWorld world, HopScenes scenes, Function<StepLand.Node, HopGoal> goals, BooleanSupplier over, KeptLines kept) {
        this.world = world;
        this.scenes = scenes;
        this.goals = goals;
        this.over = over;
        this.kept = kept;
    }

    StepArrival like(StepArrival from, WayEdge edge, int most) {
        StepArrival[] best = {null};
        HopGoal goal = goals.apply(edge.to);
        for (HopLine line : lines(edge)) {
            boolean lands = false;
            for (int ticks = line.least(); !lands && ticks <= Math.min(most, line.ticks() + MORE_RUNS) && (best[0] == null || ticks < best[0].keys.length); ticks++) {
                lands = line.lands(from.player.copy(), goal, ticks, 1 + TRIES_PER_RUN * Math.max(0, line.parts() - 1), over, (keys, yaws, end) -> {
                    best[0] = new StepArrival(from, edge.to, end.copy(), keys, yaws);
                    return true;
                }) != null;
            }
        }
        return best[0];
    }

    List<StepArrival> joins(StepArrival via, WayEdge edge, int most) {
        List<HopLine> all = lines(edge);
        List<StepArrival> out = new ArrayList<StepArrival>();
        for (int i = 0; i < JOINED.length && out.isEmpty() && !all.isEmpty(); i++) {
            List<StepArrival> hops = hops(via, JOINED[i]);
            if (hops.isEmpty() || i > 0 && hops.size() <= JOINED[i - 1]) {
                break;
            }
            out = joins(hops, all, edge, via.tick + most);
        }
        return out;
    }

    private List<StepArrival> joins(List<StepArrival> hops, List<HopLine> all, WayEdge edge, int latest) {
        HopLine line = joined(hops);
        int start = hops.get(0).before.tick;
        for (HopLine next : all.subList(0, line == null ? 0 : Math.min(JOINED_LINES, all.size()))) {
            HopLine whole = line.then(next);
            double miss = Double.POSITIVE_INFINITY;
            for (int later = 0; whole != null && later <= (miss <= CLOSE ? CLOSE_LATER : MOST_LATER) && start + whole.ticks() + later <= latest && (later < 2 || miss <= MOST_MISS); later++) {
                List<StepArrival> out = solves(hops, whole, edge.to, whole.ticks() + later, JOINED_TRIES, JOINED_NANOS);
                if (!out.isEmpty()) {
                    return out;
                }
                miss = Math.min(miss, whole.miss());
            }
        }
        return new ArrayList<StepArrival>();
    }

    static List<StepArrival> tightened(StepArrival landing) {
        return hops(landing, TIGHTENED);
    }

    List<StepArrival> tightens(List<StepArrival> hops) {
        HopLine line = joined(hops);
        int ticks = hops.get(hops.size() - 1).tick - hops.get(0).before.tick - 1;
        return line == null ? new ArrayList<StepArrival>() : solves(hops, line, null, ticks, TIGHTENED_TRIES, TIGHTENED_NANOS);
    }

    private static List<StepArrival> hops(StepArrival landing, int most) {
        List<StepArrival> hops = new ArrayList<StepArrival>();
        for (StepArrival one = landing; one.before != null && hops.size() < most && landing.tick - one.before.tick <= LONGEST; one = one.before) {
            hops.add(0, one);
        }
        return hops;
    }

    private HopLine joined(List<StepArrival> hops) {
        HopLine out = null;
        for (StepArrival hop : hops) {
            HopLine line = line(hop);
            if (line == null) {
                return null;
            }
            out = hop == hops.get(0) ? line : out.then(line);
            if (out == null) {
                return null;
            }
        }
        return out;
    }

    private HopLine line(StepArrival hop) {
        HopLine line = hop.line;
        if (line == null) {
            line = HopLine.of(world, states(hop.before, hop.keys, hop.yaws), goals.apply(hop.node), null, over);
            hop.line = line;
        }
        return kept.uses(hop, line);
    }

    private HopLine line(WayLanding landing, StepLand.Node to, HopLine like) {
        HopLine line = landing.line;
        if (line == null) {
            line = HopLine.of(world, ModelReplay.states(new FastWorld[]{world}, 0, landing.from, landing.keys, landing.yaws), goals.apply(to), like, over);
            landing.line = line;
        }
        return kept.uses(landing, line);
    }

    private FastPlayer[] states(StepArrival from, int[] keys, float[] yaws) {
        return ModelReplay.states(new FastWorld[]{world}, 0, from.player, keys, yaws);
    }

    private List<HopLine> lines(WayEdge edge) {
        WayShape shape = edge.shape();
        for (WayLanding next = shown(shape); next != null; next = shown(shape)) {
            HopLine line = line(next, edge.to, first(shape, edge.to));
            synchronized (shape) {
                if (line != null && shape.texts.add(line.text())) {
                    shape.lines.add(next);
                }
            }
        }
        List<HopLine> out = new ArrayList<HopLine>();
        for (WayLanding landing : lined(shape)) {
            HopLine line = line(landing, edge.to, out.isEmpty() ? null : out.get(0));
            if (line != null) {
                out.add(line);
            }
        }
        return out;
    }

    private HopLine first(WayShape shape, StepLand.Node to) {
        List<WayLanding> lined = lined(shape);
        return lined.isEmpty() ? null : line(lined.get(0), to, null);
    }

    private static List<WayLanding> lined(WayShape shape) {
        synchronized (shape) {
            return new ArrayList<WayLanding>(shape.lines);
        }
    }

    private static WayLanding shown(WayShape shape) {
        synchronized (shape) {
            return shape.shown.isEmpty() || shape.lines.size() >= WayEdge.MOST_LINES ? null : shape.shown.remove(shape.shown.size() - 1);
        }
    }

    private List<StepArrival> solves(List<StepArrival> hops, HopLine line, StepLand.Node next, int ticks, int tries, long nanos) {
        StepArrival from = hops.get(0).before;
        HopGoal goal = goals.apply(next == null ? hops.get(hops.size() - 1).node : next);
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepArrival[] whole = {null};
        StepClock clock = StepClock.after(nanos);
        int[] runs = line.lands(from.player.copy(), goal, ticks, tries, () -> clock.over() || over.getAsBoolean(), (keys, yaws, end) -> {
            whole[0] = new StepArrival(from, null, end, keys, yaws);
            return keys.length == ticks;
        });
        if (runs == null) {
            return out;
        }
        FastPlayer[] states = states(from, whole[0].keys, whole[0].yaws);
        StepArrival at = from;
        int since = 0;
        for (StepArrival hop : hops) {
            int to = line.shifted(hop.tick - from.tick, runs);
            if (to > since) {
                at = part(at, hop.node, states, whole[0], since, to);
                out.add(at);
                since = to;
            }
        }
        if (next != null) {
            out.add(part(at, next, states, whole[0], since, ticks));
        }
        return out;
    }

    private static StepArrival part(StepArrival from, StepLand.Node node, FastPlayer[] states, StepArrival whole, int since, int to) {
        return new StepArrival(from, node, states[to], Arrays.copyOfRange(whole.keys, since, to), Arrays.copyOfRange(whole.yaws, since, to));
    }

    void falls(WayEdge edge, FastPlayer like) {
        if (edge.falls()) {
            guesses(edge, like, OVER, GUESS_SECONDS[0]);
        }
    }

    void guesses(WayEdge edge, FastPlayer like) {
        int turn = edge.guesses();
        if (turn >= GUESSES.length * GUESS_SECONDS.length) {
            return;
        }
        long began = StepClock.nanos();
        int kind = GUESSES[turn % GUESSES.length];
        if (guesses(edge, like, kind, GUESS_SECONDS[turn / GUESSES.length] * (kind == BEHIND ? BEHIND_SHARE : 1.0))) {
            return;
        }
        edge.guess(turn + 1 < GUESSES.length ? 0 : -1);
        edge.wastes((StepClock.nanos() - began) / 1.0e9);
    }

    private boolean guesses(WayEdge edge, FastPlayer like, int kind, double seconds) {
        if (kind == OVER && !edge.drops()) {
            return false;
        }
        List<StepArrival> found = new ArrayList<StepArrival>();
        guess(edge, kind < FASTER.length ? faster(edge, like, FASTER[kind]) : invented(edge, like, kind - FASTER.length), seconds, found);
        for (int i = kind + 1; i < FASTER.length && !found.isEmpty(); i++) {
            guess(edge, faster(edge, like, FASTER[i]), FASTER_SHARE * seconds, found);
        }
        if (found.isEmpty()) {
            return false;
        }
        edge.guess(found.get(found.size() - 1).keys.length);
        edge.shows(found.subList(Math.max(0, found.size() - MOST_GUESSES), found.size()));
        return true;
    }

    private void guess(WayEdge edge, FastPlayer from, double seconds, List<StepArrival> found) {
        if (over.getAsBoolean()) {
            return;
        }
        WayAsk ask = new WayAsk(world, scenes, new StepArrival(edge.from, from), edge.to, goals.apply(edge.to), found.isEmpty() ? LONGEST : found.get(found.size() - 1).keys.length - 1, over);
        ask.works(seconds);
        ask.all.stream().min(Comparator.comparingInt((StepArrival one) -> one.keys.length)).ifPresent(found::add);
    }

    private static FastPlayer faster(WayEdge edge, FastPlayer like, double by) {
        double[] off = edge.off(like);
        double far = Math.max(EDGE, Math.hypot(off[0], off[1]));
        FastPlayer out = like.copy();
        out.motionX += by * off[0] / far;
        out.motionZ += by * off[1] / far;
        return fresh(out);
    }

    private FastPlayer invented(WayEdge edge, FastPlayer like, int kind) {
        double dx = edge.to.x - edge.from.x;
        double dz = edge.to.z - edge.from.z;
        double far = Math.max(EDGE, Math.hypot(dx, dz));
        double had = Math.hypot(like.motionX, like.motionZ);
        double[] turn = {dx / far, dz / far};
        if (kind == 0 && had > SLOWEST) {
            turn = new double[]{like.motionX / had, like.motionZ / had};
        } else if (kind == 1) {
            turn = Math.abs(dx) > Math.abs(dz) ? new double[]{Math.signum(dx), 0.0} : new double[]{0.0, Math.signum(dz)};
        }
        double[] near = kind < 2 ? new double[]{like.posX, like.posZ} : kind == 2 || kind == 4 ? new double[]{edge.to.x, edge.to.z} : new double[]{edge.from.x - BACK * turn[0], edge.from.z - BACK * turn[1]};
        double[] spot = near;
        double least = Double.POSITIVE_INFINITY;
        double in = edge.from.slime ? SLIME_EDGE : EDGE;
        for (double[] rect : edge.from.rects) {
            double x = Math.max(rect[0] + in, Math.min(rect[1] - in, near[0]));
            double z = Math.max(rect[2] + in, Math.min(rect[3] - in, near[1]));
            if (Math.hypot(x - near[0], z - near[1]) < least) {
                least = Math.hypot(x - near[0], z - near[1]);
                spot = new double[]{x, z};
            }
        }
        double past = kind == 4 ? PAST : 0.0;
        FastPlayer out = like.copy();
        Movement189.on(world).setPosition(out, spot[0] + past * turn[0], edge.from.height, spot[1] + past * turn[1]);
        out.motionX = SPEEDS[kind] * turn[0];
        out.motionZ = SPEEDS[kind] * turn[1];
        return fresh(out);
    }

    private static FastPlayer fresh(FastPlayer p) {
        p.collidedHorizontally = false;
        p.inWater = false;
        p.inWeb = false;
        p.sprinting = true;
        p.jumpMovementFactor = 0.026F;
        p.jumpTicks = 0;
        p.yaw = (float) Math.toDegrees(Math.atan2(-p.motionX, p.motionZ));
        return p;
    }
}
