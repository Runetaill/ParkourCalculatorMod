package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepProbe {

    static final double FAILS = 3000.0;
    static final double UNKNOWN = 100.0;
    private static final double[] TOSSED = {UNKNOWN, 600.0, FAILS};
    private static final int SURE = 2;
    static final int LANDED = 100;
    private static final int REPLANS = 3;
    private static final long QUICK_NANOS = 60_000_000L;
    private static final long[] LONG_NANOS = {150_000_000L, 400_000_000L};
    private static final long[] FIRST_NANOS = {250_000_000L, 1_000_000_000L};
    private static final long[] MOST_NANOS = {450_000_000L, 3_000_000_000L};
    private static final double[] SPEEDS = {0.26, 0.1, 0.34, 0.2, 0.3};
    private static final double[] SPEEDS_ON_LADDERS = {0.0, 0.1};
    private static final double[] TURNS = {0.0, 35.0, -35.0, 70.0, -70.0};
    private static final double[] BACK = {0.35, 1.0};
    private static final double INSIDE = 0.001;
    private static final double AROUND = 3.0;
    private static final double SAME = 0.05;
    private static final double SLOW = 0.1;
    private static final double GRIP = 0.3;
    private static final double RESTING = -0.0784000015258789;

    private static final double SLACK = 60.0;
    private static final int BATCH = 256;
    private static final int BATCH_AGAIN = 32;
    private static final int MOST_PLACES = 20_000;

    private static final class Way implements Comparable<Way> {
        private final StepLand.Node node;
        private final StepMap.Step step;
        private final double ticks;
        private final double ends;

        private Way(StepLand.Node node, StepMap.Step step, double ticks, double ends) {
            this.node = node;
            this.step = step;
            this.ticks = ticks;
            this.ends = ends;
        }

        @Override
        public int compareTo(Way other) {
            return Double.compare(ends, other.ends);
        }
    }

    private final StepBoard board;
    private final Map<Object, Integer> misses;
    private final Set<Object> unanswered;
    private final Set<StepMap.Step> closed = ConcurrentHashMap.newKeySet();
    private final Set<StepMap.Step> refused = new HashSet<StepMap.Step>();
    private final Set<StepMap.Step> checking = new HashSet<StepMap.Step>();
    private final Deque<StepMap.Step> batch = new ArrayDeque<StepMap.Step>();
    private List<StepMap.Step> settled;
    private boolean filling;
    private volatile boolean shuts;

    StepProbe(StepBoard board) {
        this.board = board;
        this.misses = board.probed;
        this.unanswered = board.unanswered;
    }

    boolean checks() {
        StepMap.Step step = takes();
        if (step == null) {
            return false;
        }
        long began = System.nanoTime();
        long worked = StepClock.nanos();
        int missed = misses.getOrDefault(key(step), 0);
        boolean lands = false;
        try {
            lands = lands(step);
        } finally {
            synchronized (board) {
                board.checked(StepClock.nanos() - worked);
                checking.remove(step);
                if (lands && board.scout.trusts(step)) {
                    board.scout.learns();
                }
                if (lands ? missed > 0 : !step.landed()) {
                    closed.add(step);
                    step.refuses(lands ? 0.0 : price(step));
                    shuts = true;
                }
                if (board.why != null) {
                    board.why.helped(lands ? "check yes" : "check no", missed, step, System.nanoTime() - began, 0, false);
                }
            }
        }
        return true;
    }

    private StepMap.Step takes() {
        List<StepMap.Step> plan;
        synchronized (board) {
            while (!batch.isEmpty()) {
                StepMap.Step step = batch.poll();
                if (!step.landed() && asks(step) && !checking.contains(step)) {
                    checking.add(step);
                    return step;
                }
            }
            if (!checking.isEmpty() || filling || board.scout == null) {
                return null;
            }
            filling = true;
        }
        boolean renews = false;
        try {
            if (shuts) {
                shuts = false;
                board.steps.respread();
                renews = true;
            }
            synchronized (board) {
                if (renews) {
                    board.scout.learns();
                }
                closes();
                plan = new ArrayList<StepMap.Step>(board.scout.plan());
            }
            long now = StepClock.nanos();
            List<StepMap.Step> next = plan.isEmpty() || plan.equals(settled) ? Collections.<StepMap.Step>emptyList() : near(plan.get(0).from);
            synchronized (board) {
                board.checked(StepClock.nanos() - now);
                settled = next.isEmpty() ? plan : null;
                batch.addAll(next);
                StepMap.Step step = batch.poll();
                if (step != null) {
                    checking.add(step);
                }
                return step;
            }
        } finally {
            synchronized (board) {
                filling = false;
            }
        }
    }

    private List<StepMap.Step> near(StepLand.Node start) {
        double most = board.steps.left(start) + SLACK;
        Map<StepLand.Node, Double> ticks = new HashMap<StepLand.Node, Double>();
        PriorityQueue<Way> due = new PriorityQueue<Way>();
        List<Way> open = new ArrayList<Way>();
        List<Way> again = new ArrayList<Way>();
        Set<Object> seen = new HashSet<Object>();
        ticks.put(start, 0.0);
        due.add(new Way(start, null, 0.0, board.steps.left(start)));
        while (!due.isEmpty() && open.size() < BATCH && ticks.size() < MOST_PLACES) {
            Way way = due.poll();
            if (way.ticks > ticks.get(way.node)) {
                continue;
            }
            if (way.node.aim) {
                most = Math.min(most, way.ends + SLACK);
                continue;
            }
            for (StepMap.Step step : board.steps.from(way.node)) {
                double at = way.ticks + step.cost();
                Way next = new Way(step.to, step, at, at + board.steps.left(step.to));
                boolean twice = !step.landed() && step.legs.isEmpty() && fails(step) && asks(step);
                if (twice && next.ends - price(step) <= most && seen.add(key(step))) {
                    again.add(next);
                }
                if (next.ends > most) {
                    continue;
                }
                if (!step.landed() && step.legs.isEmpty() && asks(step)) {
                    boolean fresh = !misses.containsKey(key(step));
                    if (!fresh && closed.add(step)) {
                        step.refuses(price(step));
                        shuts = true;
                        continue;
                    }
                    if (fresh && seen.add(key(step))) {
                        open.add(next);
                    }
                } else if (!step.landed() && fails(step) && closed.add(step)) {
                    step.refuses(price(step));
                    shuts = true;
                    continue;
                }
                if (at < ticks.getOrDefault(step.to, Double.POSITIVE_INFINITY)) {
                    ticks.put(step.to, at);
                    due.add(next);
                }
            }
        }
        Collections.sort(open);
        Collections.sort(again);
        return Stream.concat(again.stream().limit(BATCH_AGAIN), open.stream()).map(way -> way.step).collect(Collectors.toList());
    }

    double price(StepMap.Step step) {
        return StepToss.asks(step.edge, step.to) ? TOSSED[Math.max(0, Math.min(TOSSED.length, misses.getOrDefault(key(step), 1)) - 1)] : unanswered.contains(key(step)) ? UNKNOWN : FAILS;
    }

    private void closes() {
        for (int round = 0; board.scout != null && round < REPLANS; round++) {
            boolean shuts = false;
            for (StepMap.Step step : board.scout.plan()) {
                if (!step.landed() && fails(step) && closed.add(step)) {
                    step.refuses(price(step));
                    shuts = true;
                }
                if (board.direct.isShut(step) && refused.add(step)) {
                    board.direct.closes(step);
                    shuts = true;
                }
            }
            if (shuts) {
                board.scout.learns();
            }
            board.scout.replans();
            if (!shuts) {
                return;
            }
        }
    }

    HopGoal goal(StepLand.Node to) {
        RouteGoal goal = to.aim ? board.task.goal : board.ground.goal(to);
        return to.hangs() ? StepTrial.holding(to) : StepTrial.on(goal, to);
    }

    static Object key(StepMap.Step step) {
        return Arrays.<Object>asList(step.edge.kind, step.edge.height, Arrays.hashCode(step.edge.region), step.to.kind, step.to.height, Arrays.hashCode(step.to.region), step.weakest() > StepLand.JUMP);
    }

    boolean asks(StepMap.Step step) {
        return step.doors.isEmpty() && !step.swims && (step.edge.stands() || step.edge.hangs()) && !StepBounces.springs(step.edge) && (step.to.stands() || step.to.hangs() || step.to.aim) && step.edge.part != step.to.part && misses.getOrDefault(key(step), 0) < most(step);
    }

    private static int most(StepMap.Step step) {
        return StepToss.asks(step.edge, step.to) ? StepToss.THROWS.length : SURE;
    }

    boolean fails(StepMap.Step step) {
        int missed = misses.getOrDefault(key(step), 0);
        return missed > 0 && missed < LANDED;
    }

    boolean lands(StepMap.Step step) {
        int missed = misses.getOrDefault(key(step), 0);
        if (missed >= most(step)) {
            return missed == LANDED;
        }
        boolean lands = tries(step, missed);
        misses.put(key(step), lands ? LANDED : missed + 1);
        return lands;
    }

    private boolean tries(StepMap.Step step, int missed) {
        if (!StepToss.asks(step.edge, step.to)) {
            return solves(step, missed);
        }
        StepToss toss = new StepToss(board.worlds.at(0), board.task.origin(), step.edge, step.to);
        if (toss.lands(StepToss.THROWS[missed], board.task::over)) {
            return !toss.isExact() || sure(step, toss.start(), toss.keys(), toss.yaws(), toss.end());
        }
        return board.task.over() || missed + 1 == most(step) && glides(step);
    }

    private boolean glides(StepMap.Step step) {
        double[] spot = onto(step.edge, step.to.x, step.to.z);
        FastWorld world = board.worlds.at(0);
        return StepAsks.glides(world, new StepArrival(step.edge, starts(world, step.edge, spot, 0.0, 0.0)), step.to) != null;
    }

    private boolean solves(StepMap.Step step, int missed) {
        StepLand.Node from = step.edge;
        StepLand.Node to = step.to;
        List<HopGoal> places = Arrays.asList(goal(from), goal(to));
        List<double[]> spots = spots(from, to);
        FastWorld world = board.worlds.at(0);
        long began = StepClock.nanos();
        boolean open = false;
        for (int round = 0; round < 2; round++) {
            long until = began + (round == 0 ? FIRST_NANOS : MOST_NANOS)[missed];
            boolean late = false;
            open = false;
            for (double speed : from.hangs() ? SPEEDS_ON_LADDERS : SPEEDS) {
                for (double turn : TURNS) {
                    if (late || speed <= SLOW && turn != 0.0) {
                        continue;
                    }
                    for (double[] spot : spots) {
                        late |= StepClock.nanos() > until || board.task.over();
                        if (late) {
                            break;
                        }
                        double heading = Math.atan2(to.z - spot[1], to.x - spot[0]) + Math.toRadians(turn);
                        FastPlayer p = starts(world, from, spot, speed * Math.cos(heading), speed * Math.sin(heading));
                        StepClock ends = StepClock.after(round == 0 ? QUICK_NANOS : LONG_NANOS[missed]);
                        if (HopChain.lands(board.scenes, world, p, places, () -> ends.over() || board.task.over(), (keys, yaws, end) -> sure(step, p, keys, yaws, end), round == 0 ? 1 : HopChain.ROUNDS)) {
                            return true;
                        }
                        open |= ends.over();
                    }
                }
            }
            open |= late;
        }
        if (open) {
            unanswered.add(key(step));
        } else {
            unanswered.remove(key(step));
        }
        return board.task.over();
    }

    private static boolean sure(StepMap.Step step, FastPlayer from, int[] keys, float[] yaws, FastPlayer end) {
        step.sure(new StepArrival(StepArrival.guess(step.from, from.copy(), 0), step.to, end.copy(), keys, yaws));
        return true;
    }

    private FastPlayer starts(FastWorld world, StepLand.Node from, double[] spot, double vx, double vz) {
        FastPlayer p = board.task.origin();
        Movement189.on(world).setPosition(p, spot[0], from.height + (from.hangs() ? GRIP : 0.0), spot[1]);
        p.motionX = vx;
        p.motionY = RESTING;
        p.motionZ = vz;
        p.onGround = from.stands();
        p.inWeb = false;
        p.inWater = false;
        p.sprinting = Math.hypot(vx, vz) > SLOW;
        p.yaw = (float) Math.toDegrees(Math.atan2(-vx, vz));
        return p;
    }

    static double[] onto(StepLand.Node node, double x, double z) {
        double[] out = {node.x, node.z};
        double least = Double.POSITIVE_INFINITY;
        for (double[] rect : node.rects) {
            double[] at = within(rect, x, z);
            double off = Math.hypot(at[0] - x, at[1] - z);
            if (off < least) {
                least = off;
                out = at;
            }
        }
        return out;
    }

    static double[] within(double[] rect, double x, double z) {
        return new double[]{held(x, rect[0] + INSIDE, rect[1] - INSIDE), held(z, rect[2] + INSIDE, rect[3] - INSIDE)};
    }

    static List<double[]> spots(StepLand.Node from, StepLand.Node to) {
        double[] near = onto(from, to.x, to.z);
        double[] in = from.region;
        double far = Math.max(1.0e-9, Math.hypot(to.x - near[0], to.z - near[1]));
        List<double[]> out = new ArrayList<double[]>();
        adds(out, near);
        for (int side = 0; side < 4; side++) {
            adds(out, onto(from, to.region[side % 2], to.region[2 + side / 2]));
        }
        for (double x : new double[]{in[0], (in[0] + in[1]) / 2.0, in[1]}) {
            for (double z : new double[]{in[2], (in[2] + in[3]) / 2.0, in[3]}) {
                double[] at = onto(from, x, z);
                if (Math.hypot(at[0] - near[0], at[1] - near[1]) < AROUND) {
                    adds(out, at);
                }
            }
        }
        for (double back : BACK) {
            adds(out, onto(from, near[0] - (to.x - near[0]) / far * back, near[1] - (to.z - near[1]) / far * back));
        }
        return out;
    }

    private static void adds(List<double[]> spots, double[] at) {
        if (spots.stream().noneMatch(spot -> Math.hypot(spot[0] - at[0], spot[1] - at[1]) < SAME)) {
            spots.add(at);
        }
    }

    private static double held(double value, double low, double high) {
        return low > high ? (low + high) / 2.0 : Math.max(low, Math.min(high, value));
    }
}
