package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.JumpProof;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepProof {

    private static final int MOST_LEVELS = 12;
    private static final int MOST_WORLDS = 6;
    private static final int MOST_PARTS = 5000;
    private static final int ARRIVAL_PARTS = 2000;
    private static final int FRONT = 3;
    private static final int DEEP_PARTS = 20000;
    private static final long DEEP_NANOS = 1_500_000_000L;
    private static final int SHARE = 3;
    private static final double PACES = 0.05;
    private static final long FREE_NANOS = 8_000_000_000L;

    private static final Map<FastWorld, SoftReference<Map<List<Object>, Shared>>> ALL = new WeakHashMap<FastWorld, SoftReference<Map<List<Object>, Shared>>>();

    private static final class Shared {
        final JumpProof proof;
        final Map<List<Object>, Integer> known = new ConcurrentHashMap<List<Object>, Integer>();

        Shared(JumpProof proof) {
            this.proof = proof;
        }
    }

    private final StepBoard board;
    private final Map<Integer, Integer> floors = new ConcurrentHashMap<Integer, Integer>();
    private final Set<StepMap.Step> asked = ConcurrentHashMap.newKeySet();
    private final Set<StepMap.Step> handed = ConcurrentHashMap.newKeySet();
    private final AtomicLong spent = new AtomicLong();
    private volatile StepProof like;
    private volatile Optional<Shared> shared;
    private volatile Map<Integer, List<StepLand.Node>> parts;

    StepProof(StepBoard board) {
        this.board = board;
    }

    void shares(StepProof other) {
        like = other;
    }

    void takesOver(StepProof old) {
        if (old.board.task.world == board.task.world) {
            shared = old.shared;
        }
    }

    boolean isBehind(List<StepMap.Step> plan) {
        return !waits() && plan.stream().filter(step -> isNew(step) && handed.add(step)).count() > 0;
    }

    private boolean isNew(StepMap.Step step) {
        return !step.landed() && !step.never() && !asked.contains(step);
    }

    void asks() {
        for (boolean fewer = true; fewer && !board.task.over() && !waits(); ) {
            List<StepMap.Step> plan = board.way();
            fewer = false;
            for (StepMap.Step step : plan) {
                if (isNew(step) && !board.task.over() && !waits()) {
                    asked.add(step);
                    rules(step, plan.indexOf(step) < FRONT ? DEEP_PARTS : MOST_PARTS);
                    fewer |= step.never();
                }
            }
        }
        handed.retainAll(asked);
    }

    void rules(StepMap.Step step) {
        rules(step, step.spent() > DEEP_NANOS ? DEEP_PARTS : MOST_PARTS);
    }

    private void rules(StepMap.Step step, int parts) {
        if (!step.never() && !step.landed() && neverLands(step, parts)) {
            synchronized (board) {
                step.rulesOut();
                if (board.scout != null) {
                    board.scout.learns();
                }
            }
            board.steps.respread();
        }
    }

    private static boolean asks(StepLand.Node from, StepMap.Step step) {
        return StepDirect.asks(from, step) || from.hangs() && step.springs.isEmpty() && step.doors.isEmpty() && !step.swims && !step.beside && (step.to.stands() || step.to.hangs());
    }

    boolean isKnown(StepMap.Step step) {
        Optional<Shared> now = like != null ? like.shared : shared;
        StepLand.Node from = now == null || !now.isPresent() || now.get().known.isEmpty() ? null : board.direct.from(board.start, step);
        return from != null && asks(from, step) && !runsUp(from) && now.get().known.getOrDefault(key(from, step.to), 0) == JumpProof.NEVER;
    }

    private List<Object> key(StepLand.Node from, StepLand.Node to) {
        int all = floors.computeIfAbsent(from.part, part -> part(from).stream().filter(StepLand.Node::stands).mapToInt(node -> 31 * Arrays.deepHashCode(node.rects) + Double.hashCode(node.height)).sum());
        return from.hangs() ? Arrays.<Object>asList(Arrays.hashCode(from.region), from.height, Arrays.hashCode(to.region), to.height, to.kind) : Arrays.<Object>asList(all, Arrays.hashCode(to.region), to.height, to.kind);
    }

    private boolean runsUp(StepLand.Node from) {
        return board.presses != null && from.stands() && !board.map.doors.runUps(from, board.task.world).isEmpty();
    }

    boolean neverLands(StepMap.Step step) {
        return neverLands(step, step.spent() > DEEP_NANOS ? DEEP_PARTS : MOST_PARTS);
    }

    private boolean neverLands(StepMap.Step step, int parts) {
        StepLand.Node from = board.direct.from(board.start, step);
        if (from == null || !asks(from, step) || runsUp(from)) {
            return false;
        }
        Shared shared = shared();
        if (shared == null) {
            return false;
        }
        Map<List<Object>, Integer> known = shared.known;
        List<Object> key = key(from, step.to);
        int out = known.getOrDefault(key, 0);
        if (out < parts) {
            if (waits()) {
                return false;
            }
            long began = StepClock.nanos();
            out = neverLands(shared.proof, from, step.to, parts) ? JumpProof.NEVER : parts;
            if (board.task.over()) {
                return false;
            }
            known.put(key, out);
            tells(step, out == JumpProof.NEVER ? "never" : "open " + parts, began);
        }
        return out == JumpProof.NEVER;
    }

    private boolean neverLands(JumpProof proof, StepLand.Node from, StepLand.Node to, int parts) {
        if (from.hangs()) {
            double[] cell = from.rects[0];
            return proof.leastTicks((int) Math.floor((cell[0] + cell[1]) / 2.0), (int) Math.floor(from.height), (int) Math.floor((cell[2] + cell[3]) / 2.0), to.rects, to.height, to.hangs(), parts) == JumpProof.NEVER;
        }
        Map<Double, List<double[]>> levels = new TreeMap<Double, List<double[]>>();
        for (StepLand.Node node : part(from)) {
            if (node.slime) {
                return false;
            }
            if (node.stands()) {
                levels.computeIfAbsent(node.height, height -> new ArrayList<double[]>()).addAll(Arrays.asList(node.rects));
            }
        }
        if (levels.isEmpty() || levels.size() > MOST_LEVELS) {
            return false;
        }
        long began = StepClock.nanos();
        for (Map.Entry<Double, List<double[]>> level : levels.entrySet()) {
            double[][] floor = level.getValue().toArray(new double[0][]);
            if (board.task.over() || StepClock.nanos() - began > DEEP_NANOS || proof.leastTicks(floor, level.getKey(), 0.0, to.rects, to.height, to.hangs(), parts) != JumpProof.NEVER) {
                return false;
            }
        }
        return true;
    }

    double weakest(StepMap.Step step) {
        Shared shared = step.from.slime && (step.to.stands() || step.to.hangs()) && !runsUp(step.from) ? shared() : null;
        if (shared == null) {
            return 0.0;
        }
        long began = StepClock.nanos();
        double[][] slime = part(step.from).stream().filter(node -> node.slime && node.height == step.from.height).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new);
        double out = Math.min(step.from.bounce, shared.proof.leastBounce(slime, step.from.height, step.from.bounce, step.to.rects, step.to.height, step.to.hangs(), MOST_PARTS));
        tells(step, "not below " + out, began);
        return out;
    }

    boolean misses(StepArrival via, StepMap.Step step) {
        FastPlayer p = via.player;
        if (!StepBounces.springs(via.node) || p.motionY <= StepLand.JUMP || !step.doors.isEmpty() || !step.to.stands() && !step.to.hangs() || StepBounces.strength(p.motionY, 0.0) >= step.weighed.least() || waits()) {
            return false;
        }
        Shared shared = shared();
        long began = StepClock.nanos();
        boolean out = shared != null && shared.proof.leastTicksFrom(p, step.to.rects, step.to.height, step.to.hangs(), ARRIVAL_PARTS) == JumpProof.NEVER;
        tells(step, out ? "not from this arrival" : "open from this arrival", began);
        return out;
    }

    boolean waits() {
        return spent.get() > FREE_NANOS + board.worked() / SHARE;
    }

    private void tells(StepMap.Step step, String answer, long began) {
        long took = StepClock.nanos() - began;
        spent.addAndGet(took);
        if (board.why != null) {
            board.why.proved(step, answer, took);
        }
    }

    private Shared shared() {
        if (like != null) {
            return like.shared();
        }
        if (shared == null) {
            synchronized (this) {
                shared = shared == null ? made() : shared;
            }
        }
        return shared.orElse(null);
    }

    private Optional<Shared> made() {
        Stream<FastWorld> later = board.task.worlds == null ? Stream.<FastWorld>empty() : Arrays.stream(board.task.worlds);
        Stream<FastWorld> moved = board.map.doors.all.isEmpty() ? Stream.<FastWorld>empty() : Stream.of(board.map.doors.moved);
        FastWorld[] worlds = Stream.concat(Stream.concat(Stream.of(board.task.world), later), moved).distinct().toArray(FastWorld[]::new);
        if (worlds.length > MOST_WORLDS) {
            return Optional.empty();
        }
        FastPlayer from = board.task.origin();
        double fast = Math.ceil(Math.hypot(from.motionX, from.motionZ) / PACES) * PACES;
        double x = Math.floor(from.posX) + 0.5;
        double z = Math.floor(from.posZ) + 0.5;
        List<Object> key = Arrays.<Object>asList(Arrays.asList(worlds).subList(1, worlds.length), x, z, fast, from.speed, from.slowness, from.jumpBoost);
        synchronized (ALL) {
            SoftReference<Map<List<Object>, Shared>> kept = ALL.get(worlds[0]);
            Map<List<Object>, Shared> all = kept == null ? null : kept.get();
            if (all == null) {
                all = new LinkedHashMap<List<Object>, Shared>();
                ALL.put(worlds[0], new SoftReference<Map<List<Object>, Shared>>(all));
            }
            Shared out = all.get(key);
            if (out == null) {
                out = new Shared(new JumpProof(JumpProof.QUICK, from.speed, from.slowness, from.jumpBoost, new double[]{x, from.posY, z, fast}, worlds));
                all.put(key, out);
            }
            return Optional.of(out);
        }
    }

    private List<StepLand.Node> part(StepLand.Node node) {
        Map<Integer, List<StepLand.Node>> all = parts;
        if (all == null) {
            all = new ArrayList<StepLand.Node>(board.map.nodes).stream().collect(Collectors.groupingBy(one -> one.part));
            parts = all;
        }
        return all.getOrDefault(node.part, new ArrayList<StepLand.Node>());
    }
}
