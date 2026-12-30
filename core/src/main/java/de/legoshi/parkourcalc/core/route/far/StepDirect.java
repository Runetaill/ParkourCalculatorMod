package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopFlights;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;

import java.lang.ref.SoftReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

final class StepDirect implements HeapFloor.Eased {

    static final double CLOSED = 5000.0;
    private static final double CLIMBED = 1500.0;
    private static final double TOO_SLOW = 1500.0;
    private static final int MISSED = 2;
    private static final int FANNED = 2;
    private static final int SHUT_LEVELS = 6;
    private static final int MISSED_LEVELS = 3;
    private static final double ACROSS = 0.5;
    private static final double AWAY = 6.0;
    private static final long LEAST_NANOS = 100_000_000L;
    static final long PROOF_NANOS = 1_000_000_000L;
    private static final long LIST_NANOS = 400_000_000L;
    private static final long FAN_NANOS = 100_000_000L;
    private static final long MOST_NANOS = 4_000_000_000L;
    private static final long ASK_NANOS = 150_000_000L;
    private static final int MOST_FLOORS = 4;
    private static final int BESIDE = 3;

    private static final class Proof {
        private final double[] from;
        private final double[] to;
        private final int[] box;
        private final long blocks;

        private Proof(StepLand.Node from, StepMap.Step step, List<StepLand.Node> floors, FastWorld world) {
            this.from = StepKnown.at(from);
            this.to = StepKnown.at(step.to);
            double[] all = {step.to.floor[0], step.to.floor[1], step.to.height, step.to.height, step.to.floor[2], step.to.floor[3]};
            for (StepLand.Node node : floors) {
                all = new double[]{Math.min(all[0], node.floor[0]), Math.max(all[1], node.floor[1]), Math.min(all[2], node.height), Math.max(all[3], node.height), Math.min(all[4], node.floor[2]), Math.max(all[5], node.floor[3])};
            }
            this.box = new int[6];
            for (int side = 0; side < 3; side++) {
                box[side] = (int) Math.floor(all[2 * side]) - BESIDE;
                box[side + 3] = (int) Math.floor(all[2 * side + 1]) + BESIDE;
            }
            this.blocks = KnownWays.blocks(world, box);
        }
    }

    private static final class Jump {
        private final ReentrantLock busy = new ReentrantLock();
        private SoftReference<List<HopFlights>> kept = new SoftReference<List<HopFlights>>(null);
        private long listed;
        private volatile double shut;
        private volatile boolean spent;
        private volatile boolean proven;
        private volatile Proof proof;
        private boolean handed;
        private int missed;
        private int fanned;
    }

    private final StepBoard board;
    private volatile Map<Object, Jump> jumps = new ConcurrentHashMap<Object, Jump>();
    private volatile Map<Integer, List<StepLand.Node>> parts;

    StepDirect(StepBoard board) {
        this.board = board;
        HeapFloor.eases(this);
    }

    @Override
    public void eases() {
        jumps.values().forEach(jump -> jump.kept.clear());
    }

    void shares(StepDirect other) {
        jumps = other.jumps;
    }

    void takesOver(StepDirect old) {
        board.proof.takesOver(old.board.proof);
        old.jumps.forEach((key, jump) -> {
            jump.handed = jump.proven;
            jump.fanned = 0;
            jumps.put(key, jump);
        });
    }

    void knows(StepMap.Step step) {
        if (asks(step.from, step)) {
            Jump jump = jumps.computeIfAbsent(key(step.from, step), key -> new Jump());
            jump.shut = CLOSED;
            jump.proven = true;
        }
    }

    void keeps(KnownWays ways, FastWorld world) {
        for (Jump jump : jumps.values()) {
            Proof proof = jump.proof;
            if (proof != null && KnownWays.blocks(world, proof.box) == proof.blocks) {
                ways.says(world, proof.from, proof.to, 0, proof.box, true, 0.0);
            }
        }
    }

    StepMap.Step doubt(List<StepMap.Step> plan) {
        for (StepMap.Step step : plan) {
            StepLand.Node from = from(board.start, step);
            if (from == null || !asks(from, step) || step.landed() || !board.there(step.to).isEmpty()) {
                continue;
            }
            Jump jump = jumps.computeIfAbsent(key(from, step), key -> new Jump());
            if (jump.shut > 0.0) {
                closes(jump, step);
            } else if (!jump.proven && !jump.handed && !jump.spent && !jump.busy.isLocked()) {
                jump.handed = true;
                return step;
            }
        }
        return null;
    }

    boolean isProven(StepMap.Step step) {
        StepLand.Node from = from(board.start, step);
        Jump jump = from == null ? null : jumps.get(key(from, step));
        return step.never() || from == null || !asks(from, step) || jump != null && (jump.proven || jump.spent);
    }

    boolean isShut(StepMap.Step step) {
        return step.never() || !step.landed() && board.there(step.to).isEmpty() && (shut(step) > 0.0 || board.proof.isKnown(step));
    }

    void closes(StepMap.Step step) {
        if (board.proof.isKnown(step)) {
            step.rulesOut();
        } else {
            step.doubts(shut(step), step.unfailed());
        }
    }

    boolean slow(StepArrival via, StepMap.Step step) {
        return via.notes().direct.getOrDefault(board.slot(step), false) && shut(step) < CLOSED;
    }

    private double shut(StepMap.Step step) {
        StepLand.Node from = jumps.isEmpty() ? null : from(board.start, step);
        Jump jump = from == null || !asks(from, step) ? null : jumps.get(key(from, step));
        return jump == null ? 0.0 : jump.shut;
    }

    StepLand.Node from(StepArrival via, StepMap.Step step) {
        return step.from.kind != StepLand.Kind.START ? step.from : via.player.onGround ? board.ground.under(via.player, board.worlds(via).at(via.tick)) : null;
    }

    void proves(StepMap.Step step) {
        board.proof.rules(step);
        StepLand.Node from = from(board.start, step);
        Jump jump = from == null ? null : jumps.computeIfAbsent(key(from, step), key -> new Jump());
        if (jump == null) {
            return;
        }
        if (step.never()) {
            jump.proof = jump.proof == null && asks(from, step) ? new Proof(from, step, floors(from, step), board.worlds(board.start).at(board.start.tick)) : jump.proof;
            jump.shut = CLOSED;
            jump.proven = true;
            return;
        }
        if (!jump.busy.tryLock()) {
            return;
        }
        try {
            long began = StepClock.nanos();
            lists(jump, board.start, from, step, PROOF_NANOS);
            jump.listed = 0L;
            jump.proven = true;
            if (board.why != null) {
                board.why.helped(jump.shut > 0.0 ? "flights no" : jump.spent ? "flights spent" : "flights open", 0, step, StepClock.nanos() - began, 0, false);
            }
        } finally {
            jump.busy.unlock();
        }
        if (jump.shut > 0.0 && board.scout != null) {
            synchronized (board) {
                board.scout.learns();
            }
        }
    }

    StepArrival lands(StepArrival via, StepMap.Step step, long more) {
        return lands(via, step, more, LIST_NANOS, false);
    }

    private StepArrival lands(StepArrival via, StepMap.Step step, long more, long least, boolean first) {
        StepLand.Node from = via.node.kind == StepLand.Kind.START ? from(via, step) : via.node;
        if (from == null || !asks(from, step)) {
            return null;
        }
        Jump jump = jumps.computeIfAbsent(key(from, step), key -> new Jump());
        if (jump.shut > 0.0) {
            closes(jump, step);
            return null;
        }
        if (step.guessed() || step.failures() > 0) {
            board.proof.rules(step);
        }
        if (step.never()) {
            return null;
        }
        long spent = step.spent() + more;
        if (jump.spent || spent < LEAST_NANOS && jump.kept.get() == null || !jump.busy.tryLock()) {
            return null;
        }
        try {
            StepArrival quick = first ? quick(floors(jump, via, from, step), via, step) : null;
            if (quick != null) {
                return quick;
            }
            List<HopFlights> floors = lists(jump, via, from, step, Math.max(0L, Math.min(PROOF_NANOS, Math.max(least, spent) - jump.listed)));
            if (floors.isEmpty() || !isNew(via, step)) {
                return null;
            }
            return asks(jump, floors, via, step);
        } finally {
            jump.busy.unlock();
        }
    }

    boolean isOpen(StepArrival via, StepMap.Step step) {
        StepLand.Node from = via.node.kind == StepLand.Kind.START ? from(via, step) : via.node;
        if (from == null || !asks(from, step) || !board.there(step.to).isEmpty() || via.notes().direct.containsKey(board.slot(step))) {
            return false;
        }
        Jump jump = jumps.get(key(from, step));
        return jump == null || jump.shut == 0.0 && !jump.spent && jump.fanned < FANNED;
    }

    int fanned(StepArrival via, StepMap.Step step) {
        StepLand.Node from = via.node.kind == StepLand.Kind.START ? from(via, step) : via.node;
        return jumps.computeIfAbsent(key(from, step), key -> new Jump()).fanned++;
    }

    StepArrival fans(StepArrival via, StepMap.Step step, int round) {
        return lands(via, step, FAN_NANOS << 2 * round, FAN_NANOS << 2 * round, round == 0);
    }

    boolean refuses(StepArrival via, StepMap.Step step, int level) {
        if (level >= SHUT_LEVELS || step.landed()) {
            return false;
        }
        if (level < MISSED_LEVELS && via.notes().direct.getOrDefault(board.slot(step), false)) {
            return true;
        }
        StepLand.Node from = via.node.kind == StepLand.Kind.START ? from(via, step) : via.node;
        Jump jump = from == null || !asks(from, step) ? null : jumps.get(key(from, step));
        return jump != null && jump.shut >= CLOSED;
    }

    static boolean asks(StepLand.Node from, StepMap.Step step) {
        return from.stands() && !from.slime && step.springs.isEmpty() && step.doors.isEmpty() && !step.swims && !step.beside && (step.to.stands() || step.to.hangs());
    }

    private Object key(StepLand.Node from, StepMap.Step step) {
        return Arrays.<Object>asList(Arrays.hashCode(from.region), from.height, Arrays.hashCode(step.to.region), step.to.height, step.to.kind);
    }

    private void closes(Jump jump, StepMap.Step step) {
        synchronized (board) {
            step.doubts(jump.shut, step.unfailed());
        }
    }

    private boolean isNew(StepArrival via, StepMap.Step step) {
        synchronized (board) {
            return via.notes().direct.putIfAbsent(board.slot(step), false) == null;
        }
    }

    private List<HopFlights> lists(Jump jump, StepArrival via, StepLand.Node from, StepMap.Step step, long nanos) {
        List<HopFlights> floors = floors(jump, via, from, step);
        long began = StepClock.nanos();
        StepClock clock = StepClock.after(nanos);
        BooleanSupplier over = () -> clock.over() || board.task.over();
        boolean isShut = true;
        boolean climbs = false;
        boolean listed = true;
        for (HopFlights floor : floors) {
            listed &= floor.isListed(over);
            climbs |= listed && floor.climbs(over);
            isShut &= listed && floor.isShut(over) && !floor.soaks(over);
        }
        jump.listed += StepClock.nanos() - began;
        if (listed && isShut && !jump.spent) {
            jump.shut = climbs ? CLIMBED : CLOSED;
            jump.proven = true;
            jump.proof = climbs ? null : new Proof(from, step, floors(from, step), board.worlds(via).at(via.tick));
            jump.kept.clear();
            closes(jump, step);
            board.steps.respread();
            return Collections.emptyList();
        }
        if (!listed && jump.listed > MOST_NANOS) {
            jump.spent = true;
            jump.kept.clear();
        }
        return listed ? floors : Collections.<HopFlights>emptyList();
    }

    private List<HopFlights> floors(Jump jump, StepArrival via, StepLand.Node from, StepMap.Step step) {
        List<HopFlights> floors = jump.kept.get();
        if (floors == null) {
            floors = floors(via, from, step);
            jump.kept = new SoftReference<List<HopFlights>>(floors);
            jump.spent = floors.isEmpty();
        }
        return floors;
    }

    private StepArrival quick(List<HopFlights> floors, StepArrival via, StepMap.Step step) {
        StepArrival[] out = {null};
        for (HopFlights floor : floors) {
            if (out[0] == null && floor.starts(via.player)) {
                floor.lands(via.player.copy(), board.task::over, landed(via, step, out));
            }
        }
        return out[0];
    }

    private HopLine.Landed landed(StepArrival via, StepMap.Step step, StepArrival[] out) {
        return (keys, yaws, end) -> {
            FastWorld[] worlds = board.worlds(via).from(via.tick);
            out[0] = new StepArrival(via, step.to, ModelReplay.states(worlds, 0, via.player.copy(), keys, yaws)[keys.length], keys, yaws);
            return true;
        };
    }

    private List<HopFlights> floors(StepArrival via, StepLand.Node from, StepMap.Step step) {
        Map<Double, List<double[]>> levels = new TreeMap<Double, List<double[]>>();
        for (StepLand.Node node : floors(from, step)) {
            if (node.slime) {
                return Collections.emptyList();
            }
            levels.computeIfAbsent(node.height, height -> new ArrayList<double[]>()).addAll(Arrays.asList(node.rects));
        }
        if (levels.size() > MOST_FLOORS) {
            return Collections.emptyList();
        }
        FastWorld world = board.worlds(via).at(via.tick);
        List<HopFlights> out = new ArrayList<HopFlights>();
        levels.forEach((height, rects) -> out.add(new HopFlights(board.scenes, world, via.player, rects.toArray(new double[0][]), height, board.back.goal(step.to))));
        return out;
    }

    private List<StepLand.Node> floors(StepLand.Node from, StepMap.Step step) {
        return part(from.part).stream().filter(node -> node.stands() && node.height + board.map.apex >= step.to.height && gap(node, step.to) <= AWAY + ACROSS * Math.max(0.0, node.height - step.to.height)).collect(Collectors.toList());
    }

    private static double gap(StepLand.Node a, StepLand.Node b) {
        double x = Math.max(0.0, Math.max(b.floor[0] - a.floor[1], a.floor[0] - b.floor[1]));
        double z = Math.max(0.0, Math.max(b.floor[2] - a.floor[3], a.floor[2] - b.floor[3]));
        return Math.hypot(x, z);
    }

    private List<StepLand.Node> part(int part) {
        Map<Integer, List<StepLand.Node>> all = parts;
        if (all == null) {
            all = new ConcurrentHashMap<Integer, List<StepLand.Node>>();
            for (StepLand.Node node : board.map.nodes) {
                all.computeIfAbsent(node.part, key -> new ArrayList<StepLand.Node>()).add(node);
            }
            parts = all;
        }
        return all.getOrDefault(part, Collections.<StepLand.Node>emptyList());
    }

    private StepArrival asks(Jump jump, List<HopFlights> floors, StepArrival via, StepMap.Step step) {
        StepClock clock = StepClock.after(ASK_NANOS);
        StepArrival[] out = {null};
        boolean asked = false;
        boolean misses = true;
        for (HopFlights floor : floors) {
            if (out[0] != null || !floor.starts(via.player)) {
                continue;
            }
            asked = true;
            HopFlights.Answer answer = floor.asks(via.player.copy(), () -> clock.over() || board.task.over(), landed(via, step, out));
            misses &= (answer == HopFlights.Answer.MISSES || answer == HopFlights.Answer.SHUT) && !floor.soaks(clock::over);
        }
        if (asked && misses && out[0] == null) {
            via.notes().direct.put(board.slot(step), true);
            if (++jump.missed >= MISSED) {
                synchronized (board) {
                    step.doubts(TOO_SLOW, step.unfailed());
                }
                board.steps.respread();
            }
        }
        return out[0];
    }
}
