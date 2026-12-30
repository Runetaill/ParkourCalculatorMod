package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.JumpProof;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepProof {

    private static final int MOST_LEVELS = 12;
    private static final int MOST_WORLDS = 6;
    private static final int MOST_PARTS = 1000;
    private static final int SHARE = 16;
    private static final long FREE_NANOS = 1_000_000_000L;

    private final StepBoard board;
    private final Map<List<Object>, Boolean> known = new ConcurrentHashMap<List<Object>, Boolean>();
    private final Map<Integer, Integer> floors = new ConcurrentHashMap<Integer, Integer>();
    private final AtomicLong spent = new AtomicLong();
    private volatile StepProof like;
    private volatile Optional<JumpProof> proof;
    private volatile Map<Integer, List<StepLand.Node>> parts;

    StepProof(StepBoard board) {
        this.board = board;
    }

    void shares(StepProof other) {
        like = other;
    }

    void takesOver(StepProof old) {
        if (old.board.task.world == board.task.world) {
            proof = old.proof;
            known.putAll(old.known);
        }
    }

    void rules(StepMap.Step step) {
        if (!step.never() && !step.landed() && neverLands(step)) {
            synchronized (board) {
                step.rulesOut();
                if (board.scout != null) {
                    board.scout.learns();
                }
            }
            board.steps.respread();
        }
    }

    boolean isKnown(StepMap.Step step) {
        StepLand.Node from = known.isEmpty() ? null : board.direct.from(board.start, step);
        return from != null && StepDirect.asks(from, step) && known.getOrDefault(key(from, step.to), false);
    }

    private List<Object> key(StepLand.Node from, StepLand.Node to) {
        int all = floors.computeIfAbsent(from.part, part -> part(from).stream().filter(StepLand.Node::stands).mapToInt(node -> 31 * Arrays.deepHashCode(node.rects) + Double.hashCode(node.height)).sum());
        return Arrays.<Object>asList(all, Arrays.hashCode(from.region), from.height, Arrays.hashCode(to.region), to.height, to.kind);
    }

    boolean neverLands(StepMap.Step step) {
        StepLand.Node from = board.direct.from(board.start, step);
        if (from == null || !StepDirect.asks(from, step)) {
            return false;
        }
        List<Object> key = key(from, step.to);
        Boolean out = known.get(key);
        if (out == null) {
            if (waits()) {
                return false;
            }
            long began = StepClock.nanos();
            out = neverLands(from, step.to);
            if (board.task.over()) {
                return false;
            }
            known.put(key, out);
            tells(step, out ? "never" : "open", began);
        }
        return out;
    }

    private boolean neverLands(StepLand.Node from, StepLand.Node to) {
        JumpProof proof = proof();
        Map<Double, List<double[]>> levels = new TreeMap<Double, List<double[]>>();
        for (StepLand.Node node : part(from)) {
            if (node.slime) {
                return false;
            }
            if (node.stands()) {
                levels.computeIfAbsent(node.height, height -> new ArrayList<double[]>()).addAll(Arrays.asList(node.rects));
            }
        }
        if (proof == null || levels.isEmpty() || levels.size() > MOST_LEVELS) {
            return false;
        }
        for (Map.Entry<Double, List<double[]>> level : levels.entrySet()) {
            double[][] floor = level.getValue().toArray(new double[0][]);
            if (board.task.over() || proof.leastTicks(floor, level.getKey(), 0.0, to.rects, to.height, to.hangs(), MOST_PARTS) != JumpProof.NEVER) {
                return false;
            }
        }
        return true;
    }

    double weakest(StepMap.Step step) {
        JumpProof proof = step.from.slime && (step.to.stands() || step.to.hangs()) ? proof() : null;
        if (proof == null) {
            return 0.0;
        }
        long began = StepClock.nanos();
        double[][] slime = part(step.from).stream().filter(node -> node.slime && node.height == step.from.height).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new);
        double out = Math.min(step.from.bounce, proof.leastBounce(slime, step.from.height, step.from.bounce, step.to.rects, step.to.height, step.to.hangs(), MOST_PARTS));
        tells(step, "not below " + out, began);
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

    private JumpProof proof() {
        if (like != null) {
            return like.proof();
        }
        if (proof == null) {
            synchronized (this) {
                proof = proof == null ? made() : proof;
            }
        }
        return proof.orElse(null);
    }

    private Optional<JumpProof> made() {
        Stream<FastWorld> later = board.task.worlds == null ? Stream.<FastWorld>empty() : Arrays.stream(board.task.worlds);
        Stream<FastWorld> moved = board.map.doors.all.isEmpty() ? Stream.<FastWorld>empty() : Stream.of(board.map.doors.moved);
        FastWorld[] worlds = Stream.concat(Stream.concat(Stream.of(board.task.world), later), moved).distinct().toArray(FastWorld[]::new);
        return worlds.length > MOST_WORLDS ? Optional.<JumpProof>empty() : Optional.of(new JumpProof(board.task.origin(), worlds));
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
