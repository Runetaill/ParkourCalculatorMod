package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.hop.JumpProof;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.lang.ref.SoftReference;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepProof {

    private static final int MOST_LEVELS = 12;
    private static final int MOST_WORLDS = 6;
    private static final double SAME = 1.0e-6;
    private static final double LANDS_BESIDE = 0.6;
    private static final int QUICK_PARTS = 4000;
    private static final int MOST_PARTS = 20000;
    private static final int BOUNCE_PARTS = 5000;
    private static final int ARRIVAL_PARTS = 2000;
    private static final int FINE_PARTS = 200000;
    private static final int FINE = 3;
    private static final long FINE_NANOS = 1_500_000_000L;
    private static final long DEEP_NANOS = 1_500_000_000L;
    private static final int SHARE = 3;
    private static final int LEAVING_SHARE = 20;
    private static final long LEAVING_NANOS = 60_000_000L;
    private static final long OPEN_NANOS = 1_000_000_000L;
    private static final long LONGEST_NANOS = 1_000_000_000L;
    private static final long QUICK_NANOS = 200_000_000L;
    private static final long HARD_NANOS = 1_000_000_000L;
    static final int MOST_LEAVING = 64;
    private static final long TELLS_NANOS = 200_000_000L;
    private static final long MISSED_NANOS = 100_000_000L;
    private static final double PACES = 0.05;
    private static final long FREE_NANOS = 1_000_000_000L;
    private static final int FREE_CREW = 4;
    private static final long TURN_NANOS = 300_000_000L;
    private static final int DETOUR_TICKS = 12;
    private static final long DETOUR_NANOS = 1_000_000_000L;
    private static final int MOST_CELLS = 96;
    private static final double AT_REST = 1.0e-4;
    private static final double ORDINARY_RUN = 0.25;
    private static final double NEEDS_RUN = 30.0;
    private static final double NEEDS_FAST_RUN = 600.0;
    private static final double FAST_RUN = 0.3;
    private static final double NEEDS_FASTEST_RUN = 1500.0;
    private static final double FASTEST_RUN = 0.397;
    private static final long RUN_NANOS = 250_000_000L;
    private static final long FINE_RUN_NANOS = 800_000_000L;

    private static final Map<FastWorld, SoftReference<Map<List<Object>, Shared>>> ALL = new WeakHashMap<FastWorld, SoftReference<Map<List<Object>, Shared>>>();

    private static final class Shared {
        final JumpProof proof;
        final JumpProof fine;
        final Map<List<Object>, Integer> known = new ConcurrentHashMap<List<Object>, Integer>();
        final Map<List<Object>, Double> runs = new ConcurrentHashMap<List<Object>, Double>();

        Shared(JumpProof proof, JumpProof fine) {
            this.proof = proof;
            this.fine = fine;
        }
    }

    private final StepBoard board;
    private final Map<List<Object>, Integer> floors = new ConcurrentHashMap<List<Object>, Integer>();
    private final Map<StepMap.Step, Integer> asked = new ConcurrentHashMap<StepMap.Step, Integer>();
    private final Set<StepMap.Step> tried = ConcurrentHashMap.newKeySet();
    private final Map<StepMap.Step, Integer> handed = new ConcurrentHashMap<StepMap.Step, Integer>();
    private final Map<StepLand.Node, List<List<int[]>>> pools = new ConcurrentHashMap<StepLand.Node, List<List<int[]>>>();
    private final Set<Integer> stood = ConcurrentHashMap.newKeySet();
    private final Queue<StepMap.Step> leaving = new ConcurrentLinkedQueue<StepMap.Step>();
    private final AtomicLong spent = new AtomicLong();
    private final AtomicLong left = new AtomicLong();
    private final AtomicLong beside = new AtomicLong();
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
        if (!plan.isEmpty()) {
            stands(plan.get(0).from);
        }
        boolean out = false;
        if (waits()) {
            return false;
        }
        for (int i = 0; i < plan.size(); i++) {
            int parts = parts(plan.get(i));
            if (isNew(plan.get(i), parts) && handed.getOrDefault(plan.get(i), 0) < parts) {
                handed.put(plan.get(i), parts);
                out = true;
            }
        }
        return out;
    }

    private void stands(StepLand.Node node) {
        int key = node.stands() ? node.part : -1 - node.id;
        if (node.stands() && node.slime || stood.contains(key) || board.steps.known(node).stream().filter(step -> !step.landed()).mapToLong(StepMap.Step::spent).sum() < MISSED_NANOS) {
            return;
        }
        stood.add(key);
        Stream<StepLand.Node> floor = node.stands() ? part(node).stream().filter(StepLand.Node::stands) : Stream.of(node);
        Set<Integer> places = new HashSet<Integer>();
        floor.flatMap(from -> board.steps.known(from).stream()).filter(step -> isNew(step, MOST_PARTS) && !tried.contains(step) && board.steps.left(step.to) < StepMap.NEVER)
                .sorted(Comparator.comparingDouble(step -> step.cost() + board.steps.left(step.to)))
                .filter(step -> places.contains(step.to.id) || places.size() < MOST_LEAVING && places.add(step.to.id)).forEach(leaving::add);
    }

    boolean isLeaving() {
        return !leaving.isEmpty() && !rests();
    }

    private static int parts(StepMap.Step step) {
        return step.spent() > DEEP_NANOS ? FINE_PARTS : step.spent() > MISSED_NANOS ? MOST_PARTS : QUICK_PARTS;
    }

    private boolean isNew(StepMap.Step step, int parts) {
        return !step.landed() && !step.never() && asked.getOrDefault(step, 0) < parts;
    }

    void leaves() {
        List<StepMap.Step> never = new ArrayList<StepMap.Step>();
        long began = StepClock.nanos();
        long told = began;
        while (!board.task.over() && !rests() && StepClock.nanos() - began < TURN_NANOS) {
            StepMap.Step step = leaving.poll();
            if (step == null) {
                break;
            }
            if (isNew(step, MOST_PARTS) && tried.add(step)) {
                if (leaves(step)) {
                    never.add(step);
                }
            }
            if (StepClock.nanos() - told > TELLS_NANOS) {
                rulesOut(never);
                never.clear();
                told = StepClock.nanos();
            }
        }
        rulesOut(never);
    }

    boolean leaves(StepMap.Step step) {
        long began = StepClock.nanos();
        boolean out = neverLands(step, MOST_PARTS, false, LEAVING_NANOS);
        left.addAndGet(StepClock.nanos() - began);
        return out;
    }

    private boolean isClosed(StepMap.Step step) {
        return neverLands(step, MOST_PARTS, false, OPEN_NANOS);
    }

    StepMap.Step open(StepMap.Step step) {
        return isClosed(step) ? besides(step).filter(other -> !isClosed(other)).findFirst().orElse(null) : step;
    }

    List<StepMap.Step> others(StepMap.Step step, int most) {
        return besides(step).filter(other -> other.edge != step.edge || other.to != step.to).filter(other -> !isClosed(other)).limit(most).collect(Collectors.toList());
    }

    boolean leavesAll(StepMap.Step step) {
        return leaves(step) && besides(step).allMatch(this::leaves);
    }

    Stream<StepMap.Step> besides(StepMap.Step step) {
        return part(step.from).stream().flatMap(from -> board.steps.known(from).stream())
                .filter(other -> other != step && other.to.part == step.to.part && !other.beside)
                .sorted(Comparator.comparingDouble(StepMap.Step::untriedCost));
    }

    boolean rests() {
        return left.get() >= free() + (board.worked() + beside.get()) / LEAVING_SHARE;
    }

    void works(long nanos) {
        beside.addAndGet(nanos);
    }

    void asks() {
        long began = StepClock.nanos();
        for (boolean fewer = true; fewer && !board.task.over() && !waits() && StepClock.nanos() - began < TURN_NANOS; ) {
            List<StepMap.Step> plan = board.way();
            fewer = false;
            for (int i = 0; i < plan.size(); i++) {
                StepMap.Step step = plan.get(i);
                int parts = parts(step);
                if (isNew(step, parts) && !board.task.over() && !waits() && StepClock.nanos() - began < TURN_NANOS) {
                    asked.put(step, parts);
                    fewer |= rules(step, parts);
                }
            }
        }
        handed.keySet().retainAll(asked.keySet());
    }

    void rules(StepMap.Step step) {
        rules(step, parts(step));
    }

    private boolean rules(StepMap.Step step, int parts) {
        if (step.never() || step.landed()) {
            return step.never();
        }
        if (neverLands(step, parts)) {
            rulesOut(Collections.singletonList(step));
            return true;
        }
        if (!step.runs(run(step, true))) {
            return false;
        }
        renews(() -> { });
        return true;
    }

    double run(StepMap.Step step) {
        return run(step, false);
    }

    private double run(StepMap.Step step, boolean plans) {
        StepLand.Node from = board.direct.from(board.start, step);
        Shared shared = from == null || !from.stands() || !asks(from, step) || runsUp(from) ? null : shared();
        if (shared == null) {
            return 0.0;
        }
        boolean fine = parts(step) >= FINE_PARTS;
        boolean alone = fine && besides(step).anyMatch(other -> other.from != step.from);
        List<Object> key = Arrays.<Object>asList(key(from, step.to), fine, alone ? Arrays.deepHashCode(from.rects) : 0);
        Double known = shared.runs.get(key);
        if (known == null) {
            if (plans && waits()) {
                return 0.0;
            }
            long began = StepClock.nanos();
            known = price(fine ? shared.fine : shared.proof, from, alone ? Collections.singletonMap(from.height, Arrays.asList(from.rects)) : levels(from, true), step.to, fine ? FINE_PARTS : MOST_PARTS);
            if (board.task.over()) {
                return 0.0;
            }
            shared.runs.put(key, known);
            tells(step, "needs a run " + known, began, plans);
        }
        return known;
    }

    private double price(JumpProof proof, StepLand.Node from, Map<Double, List<double[]>> levels, StepLand.Node to, int parts) {
        double[][] goal = goal(from, to);
        if (levels == null || goal.length == 0 || !needs(proof, levels, goal, to, AT_REST, parts)) {
            return 0.0;
        }
        if (!needs(proof, levels, goal, to, ORDINARY_RUN, parts)) {
            return NEEDS_RUN;
        }
        boolean low = isLow(from);
        return needs(proof, levels, goal, to, low ? FASTEST_RUN : FAST_RUN, parts) ? NEEDS_FASTEST_RUN : low ? NEEDS_RUN : NEEDS_FAST_RUN;
    }

    private boolean needs(JumpProof proof, Map<Double, List<double[]>> levels, double[][] goal, StepLand.Node to, double speed, int parts) {
        JumpProof quick = until(proof, parts < FINE_PARTS ? RUN_NANOS : FINE_RUN_NANOS);
        return levels.entrySet().stream().allMatch(level -> quick.leastTicks(level.getValue().toArray(new double[0][]), level.getKey(), goal, to.height, to.hangs(), speed, parts) == JumpProof.NEVER);
    }

    private boolean isLow(StepLand.Node from) {
        Movement189 movement = Movement189.on(board.task.world);
        return ground(from, 0.0).stream().filter(StepLand.Node::stands).anyMatch(node -> Arrays.stream(node.rects).flatMap(StepProof::spots)
                .anyMatch(spot -> StepToss.bumps(movement, StepAsks.begins(board.task.world, board.task.origin(), node, spot, 0.0, 0.0))));
    }

    private static Stream<double[]> spots(double[] rect) {
        return Stream.of(new double[]{rect[0], rect[2]}, new double[]{rect[0], rect[3]}, new double[]{rect[1], rect[2]}, new double[]{rect[1], rect[3]}, new double[]{(rect[0] + rect[1]) / 2.0, (rect[2] + rect[3]) / 2.0});
    }

    private Map<Double, List<double[]>> levels(StepLand.Node from, boolean slimes) {
        Map<Double, List<double[]>> out = new TreeMap<Double, List<double[]>>();
        for (StepLand.Node node : ground(from, 0.0)) {
            if (node.slime && !slimes) {
                return null;
            }
            out.computeIfAbsent(node.height, height -> new ArrayList<double[]>()).addAll(Arrays.asList(node.rects));
        }
        return out.isEmpty() || out.size() > MOST_LEVELS ? null : out;
    }

    private void rulesOut(List<StepMap.Step> steps) {
        if (steps.isEmpty()) {
            return;
        }
        renews(() -> steps.forEach(StepMap.Step::rulesOut));
    }

    private void renews(Runnable change) {
        synchronized (board) {
            change.run();
            if (board.scout != null) {
                board.scout.learns();
            }
        }
        board.steps.respread();
    }

    private static boolean asks(StepLand.Node from, StepMap.Step step) {
        return (from.stands() && !from.slime || from.hangs()) && step.springs.isEmpty() && !step.swims && !step.beside && (step.to.stands() || step.to.hangs());
    }

    boolean isKnown(StepMap.Step step) {
        Optional<Shared> now = like != null ? like.shared : shared;
        StepLand.Node from = now == null || !now.isPresent() || now.get().known.isEmpty() ? null : board.direct.from(board.start, step);
        return from != null && asks(from, step) && !runsUp(from) && now.get().known.getOrDefault(key(from, step.to), 0) == JumpProof.NEVER;
    }

    private List<Object> key(StepLand.Node from, StepLand.Node to) {
        return Arrays.<Object>asList(from.hangs() ? Arrays.hashCode(from.region) : all(from, 0.0), from.height, all(to, LANDS_BESIDE), to.height, to.kind);
    }

    private int all(StepLand.Node node, double wider) {
        return node.hangs() ? Arrays.hashCode(node.region) : floors.computeIfAbsent(Arrays.<Object>asList(node.id, wider), k -> ground(node, wider).stream().mapToInt(one -> 31 * Arrays.deepHashCode(one.rects) + Double.hashCode(one.height)).sum());
    }

    private List<StepLand.Node> ground(StepLand.Node node, double wider) {
        List<StepLand.Node> out = part(node).stream().filter(StepLand.Node::stands).collect(Collectors.toCollection(ArrayList::new));
        for (StepLand.Node beside : board.map.standing(node.height - SAME, node.height + SAME)) {
            if (beside.part != node.part && Arrays.stream(beside.rects).anyMatch(rect -> wider == 0.0 ? HopRects.touch(rect, node.region) : Arrays.stream(node.rects).anyMatch(own -> HopRects.gap(rect, own) <= wider))) {
                out.add(beside);
            }
        }
        return out;
    }

    private double[][] goal(StepLand.Node from, StepLand.Node to) {
        List<StepLand.Node> left = from.hangs() || from.part == to.part ? Collections.<StepLand.Node>emptyList() : ground(from, 0.0);
        return to.hangs() ? to.rects : ground(to, LANDS_BESIDE).stream().filter(node -> Math.abs(node.height - to.height) <= SAME && (node.part == to.part || !left.contains(node))).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new);
    }

    private boolean runsUp(StepLand.Node from) {
        return board.presses != null && from.stands() && !board.map.doors.runUps(from, board.task.world).isEmpty();
    }

    boolean neverLands(StepMap.Step step) {
        return neverLands(step, parts(step));
    }

    private boolean neverLands(StepMap.Step step, int parts) {
        return neverLands(step, parts, true, parts >= FINE_PARTS ? FINE_NANOS : parts >= MOST_PARTS ? HARD_NANOS : QUICK_NANOS);
    }

    private boolean neverLands(StepMap.Step step, int parts, boolean plans, long most) {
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
            if (plans && waits()) {
                return false;
            }
            long began = StepClock.nanos();
            out = neverLands(until(parts < FINE_PARTS ? shared.proof : shared.fine, most), from, step.to, parts) ? JumpProof.NEVER : parts;
            if (board.task.over()) {
                return false;
            }
            if (plans || out == JumpProof.NEVER || most > LEAVING_NANOS || StepClock.nanos() - began < most) {
                known.put(key, out);
            }
            tells(step, out == JumpProof.NEVER ? "never" : "open " + parts, began, plans);
        }
        return out == JumpProof.NEVER;
    }

    private JumpProof until(JumpProof proof, long most) {
        StepClock clock = StepClock.after(most);
        return proof.until(() -> clock.over() || board.task.over());
    }

    private boolean neverLands(JumpProof proof, StepLand.Node from, StepLand.Node to, int parts) {
        double[][] goal = goal(from, to);
        if (from.hangs()) {
            double[] cell = from.rects[0];
            int[] ladder = {(int) Math.floor((cell[0] + cell[1]) / 2.0), (int) Math.floor(from.height), (int) Math.floor((cell[2] + cell[3]) / 2.0)};
            return proof.leastTicks(ladder[0], ladder[1], ladder[2], goal, to.height, to.hangs(), parts) == JumpProof.NEVER && !touches(proof, null, from.height, ladder, to, goal, parts);
        }
        Map<Double, List<double[]>> levels = levels(from, false);
        if (levels == null) {
            return false;
        }
        if (levels.keySet().stream().anyMatch(height -> board.map.soaks.blips(height, to.height)) || stepsUp(from, to)) {
            return false;
        }
        long began = StepClock.nanos();
        for (Map.Entry<Double, List<double[]>> level : levels.entrySet()) {
            double[][] floor = level.getValue().toArray(new double[0][]);
            if (board.task.over() || StepClock.nanos() - began > (parts < FINE_PARTS ? DEEP_NANOS : FINE_NANOS) || proof.leastTicks(floor, level.getKey(), 0.0, goal, to.height, to.hangs(), parts) != JumpProof.NEVER) {
                return false;
            }
        }
        for (Map.Entry<Double, List<double[]>> level : levels.entrySet()) {
            if (touches(proof, level.getValue().toArray(new double[0][]), level.getKey(), null, to, goal, parts)) {
                return false;
            }
        }
        return true;
    }

    private boolean stepsUp(StepLand.Node from, StepLand.Node to) {
        List<StepLand.Node> goals = to.hangs() ? Collections.singletonList(to) : ground(to, LANDS_BESIDE);
        return ground(from, 0.0).stream().anyMatch(node -> goals.stream().map(node.hops::get).anyMatch(hop -> hop != null && hop.by.stepsUp));
    }

    private boolean touches(JumpProof proof, double[][] floor, double height, int[] ladder, StepLand.Node to, double[][] goal, int parts) {
        StepClock clock = StepClock.after(parts < FINE_PARTS ? DETOUR_NANOS : FINE_NANOS);
        return proof.mayTouch(floor, height, ladder, goal, to.height, to.hangs(), new StepPlaces(board.map), DETOUR_TICKS, parts, () -> clock.over() || board.task.over());
    }

    double weakest(StepMap.Step step) {
        Shared shared = step.from.slime && (step.to.stands() || step.to.hangs()) && !runsUp(step.from) ? shared() : null;
        if (shared == null) {
            return 0.0;
        }
        long began = StepClock.nanos();
        double[][] slime = part(step.from).stream().filter(node -> node.slime && node.height == step.from.height).flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new);
        double out = Math.min(step.from.bounce, until(shared.proof, LONGEST_NANOS).leastBounce(slime, step.from.height, step.from.bounce, step.to.rects, step.to.height, step.to.hangs(), BOUNCE_PARTS));
        tells(step, "not below " + out, began);
        return out;
    }

    boolean misses(StepArrival via, StepMap.Step step) {
        FastPlayer p = via.player;
        boolean wet = step.to.swims() || step.to.dips();
        if (!StepBounces.springs(via.node) || p.motionY <= StepLand.JUMP || !step.doors.isEmpty() || waits()) {
            return false;
        }
        if (wet ? step.swims || runsUp(via.node) : !step.to.stands() && !step.to.hangs() || StepBounces.strength(p.motionY, 0.0) >= step.weighed.least()) {
            return false;
        }
        Shared shared = shared();
        long began = StepClock.nanos();
        boolean out = shared != null && (wet ? soaks(until(shared.proof, LONGEST_NANOS), p, step.to) : until(shared.proof, LONGEST_NANOS).leastTicksFrom(p, step.to.rects, step.to.height, step.to.hangs(), ARRIVAL_PARTS) == JumpProof.NEVER);
        tells(step, out ? "not from this arrival" : "open from this arrival", began);
        return out;
    }

    private boolean soaks(JumpProof proof, FastPlayer at, StepLand.Node to) {
        List<List<int[]>> pool = pools.computeIfAbsent(to, this::pool);
        for (List<int[]> level : pool) {
            double[][] cells = level.stream().map(cell -> new double[]{cell[0], cell[0] + 1.0, cell[2], cell[2] + 1.0}).toArray(double[][]::new);
            if (!proof.missesWater(at, cells, level.get(0)[1], level.get(0)[1], ARRIVAL_PARTS)) {
                return false;
            }
        }
        return !pool.isEmpty();
    }

    private List<List<int[]>> pool(StepLand.Node to) {
        int x = (int) Math.floor((to.rects[0][0] + to.rects[0][1]) / 2.0);
        int z = (int) Math.floor((to.rects[0][2] + to.rects[0][3]) / 2.0);
        ArrayDeque<int[]> open = new ArrayDeque<int[]>();
        Set<List<Integer>> seen = new HashSet<List<Integer>>();
        TreeMap<Integer, List<int[]>> out = new TreeMap<Integer, List<int[]>>();
        open.add(new int[]{x, (int) Math.floor(to.height), z});
        while (!open.isEmpty()) {
            int[] cell = open.poll();
            if (!board.task.world.at(cell[0], cell[1], cell[2]).has(BlockKind.WATER) || !seen.add(Arrays.asList(cell[0], cell[1], cell[2]))) {
                continue;
            }
            if (seen.size() > MOST_CELLS) {
                return Collections.emptyList();
            }
            out.computeIfAbsent(cell[1], y -> new ArrayList<int[]>()).add(cell);
            for (int side = 0; side < 6; side++) {
                int[] next = cell.clone();
                next[side / 2] += side % 2 * 2 - 1;
                open.add(next);
            }
        }
        return new ArrayList<List<int[]>>(out.values());
    }

    private long free() {
        return board.workers() > 1 && board.alone() ? 0L : FREE_NANOS * Math.min(FREE_CREW, board.workers());
    }

    boolean waits() {
        return spent.get() >= free() + (board.worked() + beside.get()) / SHARE;
    }

    private void tells(StepMap.Step step, String answer, long began) {
        tells(step, answer, began, true);
    }

    private void tells(StepMap.Step step, String answer, long began, boolean plans) {
        long took = StepClock.nanos() - began;
        spent.addAndGet(plans ? took : 0L);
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
                double[] begin = {x, from.posY, z, fast};
                out = new Shared(new JumpProof(JumpProof.QUICK, from.speed, from.slowness, from.jumpBoost, begin, worlds), new JumpProof(FINE, from.speed, from.slowness, from.jumpBoost, begin, worlds));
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
