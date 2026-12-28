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
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

final class WayLines {

    static final int LONGEST = 90;
    private static final int MOST_LINES = 4;
    private static final int MORE_RUNS = 6;
    private static final int TRIES_PER_RUN = 6;
    private static final int JOINED = 3;
    private static final int JOINED_LINES = 2;
    private static final int JOINED_TRIES = 3;
    private static final int[] LATER = {0, 1, 3};
    private static final double MOST_MISS = 0.4;
    private static final long JOINED_NANOS = 25_000_000L;
    private static final int TIGHTENED = 4;
    private static final int TIGHTENED_TRIES = 14;
    private static final long TIGHTENED_NANOS = 60_000_000L;
    private static final double GUESS_SECONDS = 0.04;
    private static final double SLOWEST = 0.05;
    private static final double EDGE = 0.01;
    private static final double SLIME_EDGE = 0.31;
    private static final double BACK = 2.0;
    private static final double[] SPEEDS = {0.25, 0.25, 0.25, 0.15};

    private final FastWorld world;
    private final HopScenes scenes;
    private final Function<StepLand.Node, HopGoal> goals;
    private final BooleanSupplier over;

    WayLines(FastWorld world, HopScenes scenes, Function<StepLand.Node, HopGoal> goals, BooleanSupplier over) {
        this.world = world;
        this.scenes = scenes;
        this.goals = goals;
        this.over = over;
    }

    StepArrival like(StepArrival from, WayEdge edge, int most) {
        StepArrival[] best = {null};
        HopGoal goal = goals.apply(edge.to);
        for (HopLine line : lines(edge)) {
            boolean lands = false;
            for (int ticks = line.least(); !lands && ticks <= Math.min(most, line.ticks() + MORE_RUNS) && (best[0] == null || ticks < best[0].keys.length); ticks++) {
                lands = line.lands(from.player.copy(), goal, ticks, 1 + TRIES_PER_RUN * (line.parts() - 1), over, (keys, yaws, end) -> {
                    best[0] = new StepArrival(from, edge.to, end.copy(), keys, yaws);
                    return true;
                }) != null;
            }
        }
        return best[0];
    }

    List<StepArrival> joins(StepArrival via, WayEdge edge, int most) {
        List<StepArrival> hops = hops(via, JOINED);
        List<HopLine> all = lines(edge);
        HopLine line = all.isEmpty() || hops.isEmpty() ? null : joined(hops);
        for (HopLine next : all.subList(0, line == null ? 0 : Math.min(JOINED_LINES, all.size()))) {
            HopLine whole = line.then(next);
            int start = hops.get(0).before.tick;
            for (int i = 0; whole != null && i < LATER.length && start + whole.ticks() + LATER[i] <= via.tick + most && (i == 0 || whole.miss() <= MOST_MISS); i++) {
                List<StepArrival> out = solves(hops, whole, edge.to, whole.ticks() + LATER[i], JOINED_TRIES, JOINED_NANOS);
                if (!out.isEmpty()) {
                    return out;
                }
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
            HopLine line = line(hop, null);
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

    private HopLine line(StepArrival hop, HopLine like) {
        if (hop.line == null) {
            hop.line = HopLine.of(world, states(hop.before, hop.keys, hop.yaws), goals.apply(hop.node), like, over);
        }
        return hop.line;
    }

    private FastPlayer[] states(StepArrival from, int[] keys, float[] yaws) {
        return ModelReplay.states(new FastWorld[]{world}, 0, from.player, keys, yaws);
    }

    private List<HopLine> lines(WayEdge edge) {
        while (true) {
            StepArrival next;
            HopLine like;
            synchronized (edge) {
                if (edge.shown.isEmpty() || edge.lines.size() >= MOST_LINES) {
                    return new ArrayList<HopLine>(edge.lines);
                }
                next = edge.shown.remove(edge.shown.size() - 1);
                like = edge.lines.isEmpty() ? null : edge.lines.get(0);
            }
            HopLine line = line(next, like);
            synchronized (edge) {
                if (line != null && edge.lines.stream().noneMatch(one -> one.text().equals(line.text()))) {
                    edge.lines.add(line);
                }
            }
        }
    }

    private List<StepArrival> solves(List<StepArrival> hops, HopLine line, StepLand.Node next, int ticks, int tries, long nanos) {
        StepArrival from = hops.get(0).before;
        HopGoal goal = goals.apply(next == null ? hops.get(hops.size() - 1).node : next);
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepArrival[] whole = {null};
        long began = System.nanoTime();
        int[] runs = line.lands(from.player.copy(), goal, ticks, tries, () -> System.nanoTime() - began > nanos || over.getAsBoolean(), (keys, yaws, end) -> {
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

    void guesses(WayEdge edge, FastPlayer like) {
        synchronized (edge) {
            if (edge.isGuessed || !edge.lines.isEmpty() || !edge.shown.isEmpty() || !edge.from.stands()) {
                return;
            }
            edge.isGuessed = true;
        }
        for (int i = 0; i < SPEEDS.length && !over.getAsBoolean(); i++) {
            WayAsk ask = new WayAsk(world, scenes, new StepArrival(edge.from, invented(edge, like, i)), edge.to, goals.apply(edge.to), LONGEST, 1, over);
            ask.run(GUESS_SECONDS);
            if (!ask.all.isEmpty()) {
                synchronized (edge) {
                    edge.guess = ask.all.get(0).keys.length;
                    edge.shown.add(ask.all.get(0));
                }
                return;
            }
        }
        edge.guess = -1;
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
        double[] near = kind < 2 ? new double[]{like.posX, like.posZ} : kind == 2 ? new double[]{edge.to.x, edge.to.z} : new double[]{edge.from.x - BACK * turn[0], edge.from.z - BACK * turn[1]};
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
        FastPlayer out = like.copy();
        Movement189.on(world).setPosition(out, spot[0], edge.from.height, spot[1]);
        out.motionX = SPEEDS[kind] * turn[0];
        out.motionZ = SPEEDS[kind] * turn[1];
        out.collidedHorizontally = false;
        out.inWater = false;
        out.inWeb = false;
        out.sprinting = true;
        out.jumpMovementFactor = 0.026F;
        out.jumpTicks = 0;
        out.yaw = (float) Math.toDegrees(Math.atan2(-turn[0], turn[1]));
        return out;
    }
}
