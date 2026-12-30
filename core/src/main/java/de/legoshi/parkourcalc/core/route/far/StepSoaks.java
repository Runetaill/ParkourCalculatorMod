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
import java.util.stream.Stream;

final class StepSoaks {

    static final double OUT_OF_REACH = 5000.0;
    static final double NEEDS_SPEED = 1500.0;
    private static final double NEAR = 2.5;
    private static final double LIFTS = 2.0;
    private static final double SAME = 1.0e-3;
    private static final double SLOW = 0.2;
    private static final double SMALL = 3.1;
    private static final double FAST = 0.28;
    private static final int MOST_NODES = 1000;
    private static final long MOST_NANOS = 1_000_000_000L;
    private static final long LOOK_NANOS = 200_000_000L;
    private static final long WATER_NANOS = 50_000_000L;
    private static final long POOLS_NANOS = 100_000_000L;
    private static final int MOST_LATE = 4;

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
    private final Map<Object, Double> known;
    private final Map<Object, Integer> late;
    private final Map<Object, Boolean> carried;

    StepSoaks(FastPlayer origin, List<FastWorld> worlds, double apex, double pace) {
        this(new Proof(origin, worlds), apex, pace, new ConcurrentHashMap<Object, Boolean>(), new ConcurrentHashMap<Object, Double>(), new ConcurrentHashMap<Object, Integer>());
    }

    private StepSoaks(Proof proof, double apex, double pace, Map<Object, Boolean> carried, Map<Object, Double> known, Map<Object, Integer> late) {
        this.late = late;
        this.known = known;
        this.proof = proof;
        this.apex = apex;
        this.pace = pace;
        this.carried = carried;
    }

    StepSoaks anew() {
        return new StepSoaks(proof, apex, pace, carried, known, late);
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
        return asks(over, MOST_NANOS);
    }

    private JumpProof asks(BooleanSupplier over, long most) {
        JumpProof made = proof.get();
        StepClock ends = StepClock.after(most);
        return made.until(() -> ends.over() || over.getAsBoolean());
    }

    void rests() {
        proof.rests();
    }

    double price(StepLand.Node from, StepLand.Node to, List<StepLand.Node> nodes) {
        return price(from, to, nodes, WATER_NANOS);
    }

    double price(StepLand.Node from, StepLand.Node to, List<StepLand.Node> nodes, long most) {
        if (!from.stands() || from.slime) {
            return 0.0;
        }
        if (isWet(to)) {
            double direct = enters(from, to, nodes, most);
            return direct == OUT_OF_REACH ? enters(from, to.height - LIFTS, nodes, most) : direct;
        }
        return to.height > from.height + apex ? enters(from, to.height - LIFTS, nodes, most) : 0.0;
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
            return !blips(high, deep) && asks(over, LOOK_NANOS).missesWater(rects(from.part, nodes), high, 0.0, cells(nodes.stream().filter(node -> node.part == to.part)), deep, top, MOST_NODES);
        }
        double low = nodes.stream().filter(node -> node.part == to.part).mapToDouble(node -> node.height).min().orElse(to.height);
        return !blips(high, low) && asks(over, LOOK_NANOS).leastTicks(rects(from.part, nodes), high, 0.0, rects(to.part, nodes), low, to.hangs(), MOST_NODES) == JumpProof.NEVER;
    }

    private static double[][] rects(int part, List<StepLand.Node> nodes) {
        return nodes.stream().filter(node -> node.part == part).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new);
    }

    private static double[][] cells(Stream<StepLand.Node> pools) {
        return pools.flatMap(pool -> Arrays.stream(pool.rects).map(rect -> pool.dips() ? new double[]{Math.rint(rect[0] + MovementRules.HALF_WIDTH), Math.rint(rect[1] - MovementRules.HALF_WIDTH), Math.rint(rect[2] + MovementRules.HALF_WIDTH), Math.rint(rect[3] - MovementRules.HALF_WIDTH)} : rect)).toArray(double[][]::new);
    }

    private double enters(StepLand.Node from, double lowest, List<StepLand.Node> nodes, long most) {
        long began = StepClock.nanos();
        double out = Double.POSITIVE_INFINITY;
        boolean open = false;
        for (StepLand.Node pool : from.hops.keySet()) {
            if (isWet(pool) && pool.height >= lowest) {
                double price = enters(from, pool, nodes, most);
                open |= Double.isNaN(price);
                out = Double.isNaN(price) ? out : Math.min(out, price);
                if (out <= 0.0) {
                    return 0.0;
                }
                if (StepClock.nanos() - began > POOLS_NANOS) {
                    return Double.NaN;
                }
            }
        }
        return open ? Double.NaN : out < Double.POSITIVE_INFINITY ? out : 0.0;
    }

    private double enters(StepLand.Node from, StepLand.Node pool, List<StepLand.Node> nodes, long most) {
        if (from.height + apex >= pool.height + 2.0 || HopRects.gap(from.rects, pool.rects) < NEAR) {
            return 0.0;
        }
        Object key = Arrays.<Object>asList(Arrays.deepHashCode(from.rects), from.height, Arrays.deepHashCode(pool.rects), pool.height);
        Double told = known.get(key);
        if (told != null) {
            return told;
        }
        int asked = late.merge(key, 1, Integer::sum);
        double price = judges(from, pool, nodes, most << Math.min(asked, MOST_LATE) - 1);
        price = Double.isNaN(price) && asked >= MOST_LATE ? 0.0 : price;
        if (!Double.isNaN(price)) {
            known.put(key, price);
        }
        return price;
    }

    private static double floats(double height, StepLand.Node pool, List<StepLand.Node> nodes) {
        double low = pool.height - StepBlocks.SOAKED;
        double bottom = low - (pool.dip == null ? pool.deep : pool.dip.deep);
        if (nodes.stream().anyMatch(node -> node.stands() && node.height > bottom && node.height < pool.height && Arrays.stream(node.rects).anyMatch(rect -> HopRects.touch(rect, pool.region)))) {
            return low;
        }
        double y = height;
        boolean floated = false;
        for (double vy = StepLand.JUMP; vy > 0.0 || y > low; vy = StepFlight.falling(vy)) {
            y += vy;
            if (vy <= 0.0 && y <= pool.height + 1.0 - StepBlocks.WET) {
                if (!StepFlight.floats(y, StepFlight.falling(vy), bottom)) {
                    return floated ? Math.max(low, y + SAME) : low;
                }
                floated = true;
            }
        }
        return low;
    }

    private static boolean isWet(StepLand.Node node) {
        return node.swims() || node.dips();
    }

    private double judges(StepLand.Node from, StepLand.Node pool, List<StepLand.Node> nodes, long most) {
        double floats = floats(from.height, pool, nodes);
        if (from.height + apex >= floats + 1.0) {
            return 0.0;
        }
        double[][] cells = cells(Stream.of(pool));
        double low = pool.height - pool.deep;
        JumpProof made = proof.get();
        StepClock ends = StepClock.after(most);
        JumpProof proof = made.until(ends::over);
        if (proof.missesWater(from.rects, from.height, 0.0, cells, low, pool.height, MOST_NODES)) {
            return OUT_OF_REACH;
        }
        boolean sinks = floats > pool.height - StepBlocks.SOAKED;
        double shallow = sinks ? floats + StepBlocks.SOAKED : low;
        boolean dear = sinks && proof.missesWater(from.rects, from.height, 0.0, cells, shallow, pool.height, MOST_NODES)
                || isSmall(from, nodes) && proof.missesWater(from.rects, from.height, SLOW * pace, cells, shallow, pool.height, MOST_NODES);
        return dear ? NEEDS_SPEED : ends.over() ? Double.NaN : 0.0;
    }

    private static boolean isSmall(StepLand.Node from, List<StepLand.Node> nodes) {
        double[] hull = HopRects.hull(nodes.stream().filter(node -> node.part == from.part && node.stands()).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new));
        return Math.hypot(hull[1] - hull[0], hull[3] - hull[2]) < SMALL;
    }
}
