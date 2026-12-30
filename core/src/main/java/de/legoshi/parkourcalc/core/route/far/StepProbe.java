package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class StepProbe {

    static final double FAILS = 3000.0;
    static final double UNKNOWN = 100.0;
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

    private final StepBoard board;
    private final Map<Object, Integer> misses;
    private final Set<Object> unanswered;
    private final Set<StepMap.Step> closed = new HashSet<StepMap.Step>();
    private final Set<StepMap.Step> refused = new HashSet<StepMap.Step>();
    private final Set<StepMap.Step> checking = new HashSet<StepMap.Step>();

    StepProbe(StepBoard board) {
        this.board = board;
        this.misses = board.probed;
        this.unanswered = board.unanswered;
    }

    boolean checks() {
        StepMap.Step step;
        synchronized (board) {
            closes();
            step = next();
            if (step == null) {
                return false;
            }
            checking.add(step);
        }
        long began = System.nanoTime();
        long worked = StepClock.nanos();
        int missed = misses.getOrDefault(key(step), 0);
        boolean lands = false;
        try {
            lands = lands(step);
            if (!lands && unanswered.contains(key(step)) && !board.direct.isProven(step)) {
                board.direct.proves(step);
            }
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
                    board.scout.learns();
                }
                if (board.why != null) {
                    board.why.helped(lands ? "check yes" : "check no", missed, step, System.nanoTime() - began, 0, false);
                }
            }
            board.steps.respread();
        }
        return true;
    }

    double price(StepMap.Step step) {
        return unanswered.contains(key(step)) ? UNKNOWN : FAILS;
    }

    private StepMap.Step next() {
        StepMap.Step again = null;
        for (StepMap.Step step : board.scout == null ? Collections.<StepMap.Step>emptyList() : board.scout.plan()) {
            if (step.landed() || !step.legs.isEmpty() || checking.contains(step) || !asks(step) || board.direct.isShut(step)) {
                continue;
            }
            if (!misses.containsKey(key(step))) {
                return step;
            }
            again = again == null ? step : again;
        }
        return again;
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
        return step.doors.isEmpty() && !step.swims && (step.edge.stands() || step.edge.hangs()) && !StepBounces.springs(step.edge) && (step.to.stands() || step.to.hangs() || step.to.aim) && step.edge.part != step.to.part && misses.getOrDefault(key(step), 0) < SURE;
    }

    boolean fails(StepMap.Step step) {
        int missed = misses.getOrDefault(key(step), 0);
        return missed > 0 && missed < LANDED;
    }

    boolean lands(StepMap.Step step) {
        int missed = misses.getOrDefault(key(step), 0);
        if (missed >= SURE) {
            return missed == LANDED;
        }
        boolean lands = tries(step, missed);
        misses.put(key(step), lands ? LANDED : missed + 1);
        return lands;
    }

    private boolean tries(StepMap.Step step, int missed) {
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
        step.sure = new StepArrival(StepArrival.guess(step.from, from.copy(), 0), step.to, end.copy(), keys, yaws);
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
