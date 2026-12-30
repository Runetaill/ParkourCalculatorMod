package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.hop.JumpProof;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

final class StepSoaks {

    static final double OUT_OF_REACH = 5000.0;
    static final double NEEDS_SPEED = 1500.0;
    private static final double NEAR = 2.5;
    private static final double SLOW = 0.2;
    private static final double SMALL = 3.1;
    private static final double FAST = 0.28;
    private static final int MOST_NODES = 1000;
    private static final long MOST_NANOS = 1_000_000_000L;

    private static final class Proof {
        private final FastPlayer origin;
        private final List<FastWorld> worlds;
        private JumpProof made;

        private Proof(FastPlayer origin, List<FastWorld> worlds) {
            this.origin = origin.copy();
            this.worlds = worlds;
        }

        private synchronized JumpProof get() {
            made = made == null ? new JumpProof(origin, worlds.toArray(new FastWorld[0])) : made;
            return made;
        }

        private synchronized void rests() {
            made = null;
        }
    }

    private final Proof proof;
    private final double apex;
    private final double pace;
    private final Map<Object, Double> known = new ConcurrentHashMap<Object, Double>();
    private final Map<Object, Boolean> carried;

    StepSoaks(FastPlayer origin, List<FastWorld> worlds, double apex, double pace) {
        this(new Proof(origin, worlds), apex, pace, new ConcurrentHashMap<Object, Boolean>());
    }

    private StepSoaks(Proof proof, double apex, double pace, Map<Object, Boolean> carried) {
        this.proof = proof;
        this.apex = apex;
        this.pace = pace;
        this.carried = carried;
    }

    StepSoaks anew() {
        return new StepSoaks(proof, apex, pace, carried);
    }

    boolean needsSpeed(StepMap.Step step, List<StepLand.Node> nodes) {
        StepLand.Node from = step.edge;
        StepLand.Node to = step.to;
        if (!from.stands() || from.slime || !to.stands() || to.aim || step.swims || !step.doors.isEmpty() || !step.springs.isEmpty()) {
            return false;
        }
        return carried.computeIfAbsent(StepProbe.key(step), k -> isSmall(from, nodes) && asks().leastTicks(from.rects, from.height, to.rects, to.height, false, FAST * pace, MOST_NODES) == JumpProof.NEVER);
    }

    private JumpProof asks() {
        return asks(() -> false);
    }

    private JumpProof asks(BooleanSupplier over) {
        long began = StepClock.nanos();
        return proof.get().until(() -> over.getAsBoolean() || StepClock.nanos() - began > MOST_NANOS);
    }

    void rests() {
        proof.rests();
    }

    double price(StepLand.Node from, StepLand.Node to, List<StepLand.Node> nodes) {
        if (!from.stands() || from.slime) {
            return 0.0;
        }
        if (isWet(to)) {
            double direct = enters(from, to, nodes);
            return direct < OUT_OF_REACH ? direct : enters(from, nodes);
        }
        return to.height > from.height + apex ? enters(from, nodes) : 0.0;
    }

    boolean blips(double height, double goal) {
        return goal - height > apex && goal - height <= apex + 2.0 * MovementRules.STEP_HEIGHT;
    }

    boolean never(StepLand.Node from, StepLand.Node to, List<StepLand.Node> nodes, BooleanSupplier over) {
        if (!from.stands() || StepBounces.springs(from)) {
            return false;
        }
        boolean wet = isWet(to);
        double high = nodes.stream().filter(node -> node.part == from.part).mapToDouble(node -> node.height).max().orElse(from.height);
        if (wet) {
            double deep = nodes.stream().filter(node -> node.part == to.part).mapToDouble(node -> node.height - node.deep).min().orElse(to.height - to.deep);
            double top = nodes.stream().filter(node -> node.part == to.part).mapToDouble(node -> node.height).max().orElse(to.height);
            return !blips(high, deep) && asks(over).missesWater(rects(from.part, nodes), high, 0.0, rects(to.part, nodes), deep, top, MOST_NODES);
        }
        double low = nodes.stream().filter(node -> node.part == to.part).mapToDouble(node -> node.height).min().orElse(to.height);
        return !blips(high, low) && asks(over).leastTicks(rects(from.part, nodes), high, 0.0, rects(to.part, nodes), low, to.hangs(), MOST_NODES) == JumpProof.NEVER;
    }

    private static double[][] rects(int part, List<StepLand.Node> nodes) {
        return nodes.stream().filter(node -> node.part == part).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new);
    }

    private double enters(StepLand.Node from, List<StepLand.Node> nodes) {
        return from.hops.keySet().stream().filter(StepSoaks::isWet).mapToDouble(pool -> enters(from, pool, nodes)).min().orElse(0.0);
    }

    private double enters(StepLand.Node from, StepLand.Node pool, List<StepLand.Node> nodes) {
        double low = pool.height - StepBlocks.SOAKED;
        if (from.height + apex >= low + 1.0 || HopRects.gap(from.rects, pool.rects) < NEAR) {
            return 0.0;
        }
        return known.computeIfAbsent(Arrays.<Object>asList(from.id, pool.id), k -> judges(from, pool, nodes));
    }

    private static boolean isWet(StepLand.Node node) {
        return node.swims() || node.dips();
    }

    private double judges(StepLand.Node from, StepLand.Node pool, List<StepLand.Node> nodes) {
        if (asks().missesWater(from.rects, from.height, 0.0, pool.rects, pool.height - pool.deep, pool.height, MOST_NODES)) {
            return OUT_OF_REACH;
        }
        return isSmall(from, nodes) && asks().missesWater(from.rects, from.height, SLOW * pace, pool.rects, pool.height - pool.deep, pool.height, MOST_NODES) ? NEEDS_SPEED : 0.0;
    }

    private static boolean isSmall(StepLand.Node from, List<StepLand.Node> nodes) {
        double[] hull = HopRects.hull(nodes.stream().filter(node -> node.part == from.part && node.stands()).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new));
        return Math.hypot(hull[1] - hull[0], hull[3] - hull[2]) < SMALL;
    }
}
