package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class StepProbe {

    static final double FAILS = 3000.0;
    private static final int REPLANS = 40;
    private static final double UNKNOWN = 100.0;
    private static final long QUICK_NANOS = 60_000_000L;
    private static final long LONG_NANOS = 150_000_000L;
    private static final long FIRST_NANOS = 250_000_000L;
    private static final long MOST_NANOS = 450_000_000L;
    private static final double[] SPEEDS = {0.26, 0.1, 0.34, 0.2, 0.3};
    private static final double[] SPEEDS_ON_LADDERS = {0.0, 0.1};
    private static final double[] TURNS = {0.0, 35.0, -35.0, 70.0, -70.0};
    private static final double[] BACK = {0.35, 1.0};
    private static final double INSIDE = 0.001;
    private static final double AROUND = 3.0;
    private static final double SAME = 0.05;
    private static final double SLOW = 0.1;
    private static final double GRIP = 0.3;
    private static final double SURELY = 0.03;
    private static final double RESTING = -0.0784000015258789;

    private final StepBoard board;
    private final Map<Object, StepAsks.Answer> known;
    private final Set<StepMap.Step> closed = new HashSet<StepMap.Step>();
    private final Set<StepMap.Step> refused = new HashSet<StepMap.Step>();
    private final Set<StepMap.Step> checking = new HashSet<StepMap.Step>();

    StepProbe(StepBoard board) {
        this.board = board;
        this.known = board.probed;
    }

    boolean checks() {
        StepMap.Step step;
        synchronized (board) {
            closes();
            step = board.scout == null ? null : board.scout.plan().stream().filter(next -> !next.landed() && next.legs.isEmpty() && asks(next) && !checking.contains(next)).findFirst().orElse(null);
            if (step == null) {
                return false;
            }
            checking.add(step);
        }
        long began = System.nanoTime();
        StepAsks.Answer answer = StepAsks.Answer.UNKNOWN;
        try {
            answer = answer(step);
            if (answer == StepAsks.Answer.UNKNOWN && !board.direct.isProven(step)) {
                board.direct.proves(step);
            }
        } finally {
            synchronized (board) {
                checking.remove(step);
                if (answer != StepAsks.Answer.YES && !step.landed()) {
                    closed.add(step);
                    step.doubts(price(answer), step.from.bounce);
                    board.scout.learns();
                }
                if (board.why != null) {
                    board.why.helped("check " + answer.name().toLowerCase(Locale.ROOT), 0, step, System.nanoTime() - began, 0, false);
                }
            }
        }
        return true;
    }

    private void closes() {
        for (int round = 0; board.scout != null && round < REPLANS; round++) {
            boolean shuts = false;
            for (StepMap.Step step : board.scout.plan()) {
                StepAsks.Answer had = known.get(key(step));
                if (!step.landed() && had != null && had != StepAsks.Answer.YES && closed.add(step)) {
                    step.doubts(price(had), step.from.bounce);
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

    private static double price(StepAsks.Answer answer) {
        return answer == StepAsks.Answer.NO ? FAILS : UNKNOWN;
    }

    HopGoal goal(StepLand.Node to) {
        RouteGoal goal = to.aim ? board.task.goal : board.ground.goal(to);
        return to.hangs() ? StepTrial.holding(to) : StepTrial.on(goal, to);
    }

    static Object key(StepMap.Step step) {
        return Arrays.<Object>asList(step.edge.kind, step.edge.height, Arrays.hashCode(step.edge.region), step.to.kind, step.to.height, Arrays.hashCode(step.to.region), step.weakest() > StepLand.JUMP);
    }

    boolean asks(StepMap.Step step) {
        return step.doors.isEmpty() && !step.swims && !step.edge.slime && (step.edge.stands() || step.edge.hangs()) && (step.to.stands() || step.to.hangs() || step.to.aim) && step.edge.part != step.to.part && !known.containsKey(key(step));
    }

    boolean fails(StepMap.Step step) {
        return known.get(key(step)) == StepAsks.Answer.NO;
    }

    boolean lands(StepMap.Step step) {
        return answer(step) == StepAsks.Answer.YES;
    }

    private StepAsks.Answer answer(StepMap.Step step) {
        StepAsks.Answer had = known.get(key(step));
        if (had == null) {
            had = tries(step);
            known.put(key(step), had);
        }
        return had;
    }

    private StepAsks.Answer tries(StepMap.Step step) {
        StepLand.Node from = step.edge;
        StepLand.Node to = step.to;
        List<HopGoal> places = Arrays.asList(goal(from), goal(to));
        List<double[]> spots = spots(from, to);
        double strong = Math.max(StepLand.JUMP, step.weakest());
        double[] rises = from.bounce > 0.0 ? new double[]{from.bounce, strong + SURELY, (from.bounce + strong) / 2.0} : new double[]{RESTING};
        FastWorld world = board.worlds.at(0);
        long began = System.nanoTime();
        boolean whole = true;
        for (int round = 0; round < 2; round++) {
            long until = began + (round == 0 ? FIRST_NANOS : MOST_NANOS);
            boolean late = false;
            whole = true;
            for (double speed : from.hangs() ? SPEEDS_ON_LADDERS : SPEEDS) {
                for (double turn : TURNS) {
                    if (late || speed <= SLOW && turn != 0.0) {
                        continue;
                    }
                    for (double rise : rises) {
                        for (double[] spot : spots) {
                            late |= System.nanoTime() > until || board.task.over();
                            if (late) {
                                break;
                            }
                            double heading = Math.atan2(to.z - spot[1], to.x - spot[0]) + Math.toRadians(turn);
                            FastPlayer p = starts(world, from, spot, speed * Math.cos(heading), rise, speed * Math.sin(heading));
                            long ends = System.nanoTime() + (round == 0 ? QUICK_NANOS : LONG_NANOS);
                            if (HopChain.lands(board.scenes, world, p, places, () -> System.nanoTime() > ends || board.task.over(), (keys, yaws, end) -> true, round == 0 ? 1 : HopChain.ROUNDS)) {
                                return StepAsks.Answer.YES;
                            }
                            whole &= System.nanoTime() <= ends;
                        }
                    }
                }
            }
            whole &= !late;
        }
        return whole ? StepAsks.Answer.NO : StepAsks.Answer.UNKNOWN;
    }

    private FastPlayer starts(FastWorld world, StepLand.Node from, double[] spot, double vx, double vy, double vz) {
        FastPlayer p = board.task.origin();
        Movement189.on(world).setPosition(p, spot[0], from.height + (from.hangs() ? GRIP : 0.0), spot[1]);
        p.motionX = vx;
        p.motionY = vy;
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
