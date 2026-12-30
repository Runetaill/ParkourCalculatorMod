package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

final class StepVoyageAsks {

    private static final double[] SPEEDS = {0.26, 0.1, 0.34, 0.2, 0.3};
    private static final double[] HANGING = {0.0, 0.1};
    private static final double[] SEARCHED = {0.2, 0.32};
    private static final double[] SOAKING = {0.2, 0.0, 0.28};
    private static final double[] SOAKED = {0.0, 0.1};
    private static final long[] MOST = {560_000_000L, 800_000_000L};
    private static final long[] PER_ASK = {120_000_000L, 500_000_000L};
    private static final long PER_SEARCH = 350_000_000L;
    static final int LAST = 2;
    private static final int[] THROWS = {2_000, 20_000, 40_000};
    private static final long[] BY_HAND = {0L, 100_000_000L, 400_000_000L};
    private static final long[] WET = {150_000_000L, 500_000_000L, 2_000_000_000L};
    private static final int LONGEST = 60;
    private static final double OVER = 0.299;
    private static final double AROUND = 3.0;
    private static final double SAME = 0.05;
    private static final double EDGE = 1.0e-6;
    private static final double[] BACK = {0.35, 1.0};
    private static final int FEW_SPOTS = 4;
    private static final int MORE_SPOTS = 8;
    private static final int GRID = 10;
    private static final int WET_SPOTS = 2;
    private static final double GRIP = 0.3;
    private static final double SUNK = 0.2;
    private static final double SPRINTS = 0.1;
    private static final double RESTING = -0.0784000015258789;
    private static final double SPARE = 0.03;

    private final StepBoard board;
    private final StepSearch steps;
    private final BooleanSupplier over;
    private final FastWorld world;
    private int asked;

    StepVoyageAsks(StepBoard board, StepSearch steps, BooleanSupplier over) {
        this.board = board;
        this.steps = steps;
        this.over = over;
        this.world = board.worlds.at(0);
    }

    boolean lands(StepMap.Step step) {
        return lands(step, LAST);
    }

    boolean lands(StepMap.Step step, int looks) {
        asked = 0;
        if (!step.doors.isEmpty()) {
            return true;
        }
        int look = Math.min(looks, LAST);
        if (step.swims || soaks(step.from) || soaks(step.edge) || soaks(step.to)) {
            return wades(step, WET[look]) || asked == 0;
        }
        if (throwsOn(step, THROWS[look]) || look > 0 && wades(step, BY_HAND[look])) {
            return true;
        }
        asked = 0;
        return look == LAST && jumps(step);
    }

    private boolean throwsOn(StepMap.Step step, int most) {
        StepLand.Node from = step.edge;
        boolean asks = !step.to.aim && (from.stands() || from.hangs()) && (step.to.stands() || step.to.hangs());
        StepToss toss = asks ? new StepToss(world, board.start.player, from, step.to) : null;
        return asks && (from.bounce > 0.0 ? toss.rising(from.bounce) : toss).lands(most, over);
    }

    private static boolean soaks(StepLand.Node node) {
        return !node.stands() && !node.hangs();
    }

    private boolean jumps(StepMap.Step step) {
        StepLand.Node from = step.edge;
        List<HopGoal> places = Arrays.asList(StepVoyage.goal(board, from), StepVoyage.goal(board, step.to));
        List<double[]> spots = spots(from, step.to);
        double[] rises = from.bounce > 0.0 ? rises(from, step) : new double[]{RESTING};
        StepClock[] ends = new StepClock[]{StepClock.after(MOST[0]), StepClock.after(MOST[1])};
        for (int round = 0; round < ends.length; round++) {
            for (double speed : from.hangs() ? HANGING : SPEEDS) {
                for (double rise : rises) {
                    for (double[] spot : spots) {
                        if (!ends[round].over() && !over.getAsBoolean() && jumps(from, start(from, spot, step.to, speed, rise), places, round)) {
                            return true;
                        }
                    }
                }
            }
        }
        return asked == 0 || over.getAsBoolean() || from.stands() && from.bounce <= 0.0 && searches(step, places.get(1), spots.get(0));
    }

    private static double[] rises(StepLand.Node from, StepMap.Step step) {
        double least = Math.max(StepLand.JUMP, step.weakest() + SPARE);
        return new double[]{from.bounce, least, (from.bounce + least) / 2.0};
    }

    private boolean jumps(StepLand.Node from, FastPlayer start, List<HopGoal> places, int round) {
        if (!fits(start) || !grounded(from, start)) {
            return false;
        }
        asked++;
        StepClock clock = StepClock.after(PER_ASK[round]);
        return HopChain.lands(board.scenes, world, start, places, () -> clock.over() || over.getAsBoolean(), (keys, yaws, end) -> true, round == 0 ? 1 : HopChain.ROUNDS);
    }

    private boolean searches(StepMap.Step step, HopGoal goal, double[] spot) {
        for (double speed : SEARCHED) {
            FastPlayer start = start(step.edge, spot, step.to, speed, RESTING);
            if (!fits(start) || !grounded(step.edge, start)) {
                continue;
            }
            StepClock clock = StepClock.after(PER_SEARCH);
            boolean[] lands = {false};
            BooleanSupplier stops = () -> lands[0] || clock.over() || over.getAsBoolean();
            HopSearch search = new HopSearch(board.scenes, true, new FastWorld[]{world}, start, goal, stops, (keys, yaws, end) -> {
                lands[0] = true;
                return true;
            });
            search.shorterThan(LONGEST);
            search.run(stops);
            if (lands[0]) {
                return true;
            }
        }
        return false;
    }

    private boolean wades(StepMap.Step step, long nanos) {
        StepLand.Node from = step.from;
        List<double[]> spots = soaks(from) ? Arrays.<double[]>asList(new double[]{from.x, from.z}) : spots(from, step.to).stream().limit(WET_SPOTS).collect(Collectors.toList());
        double[] speeds = from.stands() ? SOAKING : SOAKED;
        long each = nanos / speeds.length / spots.size();
        for (double speed : speeds) {
            for (double[] spot : spots) {
                FastPlayer start = start(from, spot, step.to, speed, from.bounce > 0.0 ? from.bounce : from.stands() ? RESTING : 0.0);
                if (!fits(start)) {
                    continue;
                }
                asked++;
                if (!steps.lands(StepArrival.guess(from, start, 0), step, 1, each, over).isEmpty()) {
                    return true;
                }
            }
        }
        return over.getAsBoolean();
    }

    private List<double[]> spots(StepLand.Node from, StepLand.Node to) {
        List<double[]> all = edges(from, to);
        List<double[]> out = free(from, all);
        if (out.size() < FEW_SPOTS) {
            List<double[]> more = free(from, everywhere(from));
            more.sort(Comparator.comparingDouble(spot -> Math.hypot(spot[0] - to.x, spot[1] - to.z)));
            for (int i = 0; i < MORE_SPOTS && !more.isEmpty(); i++) {
                out.add(more.get(i * (more.size() - 1) / (MORE_SPOTS - 1)));
            }
        }
        return out.isEmpty() ? all : out;
    }

    private static List<double[]> edges(StepLand.Node from, StepLand.Node to) {
        double[] near = onto(from, to.x, to.z);
        double far = Math.max(1.0e-9, Math.hypot(to.x - near[0], to.z - near[1]));
        List<double[]> out = new ArrayList<double[]>();
        adds(out, near);
        for (int side = 0; side < 4; side++) {
            adds(out, onto(from, to.region[side % 2], to.region[2 + side / 2]));
        }
        double[] in = from.region;
        for (double x : new double[]{in[0], (in[0] + in[1]) / 2.0, in[1]}) {
            for (double z : new double[]{in[2], (in[2] + in[3]) / 2.0, in[3]}) {
                double[] at = onto(from, x, z);
                if (Math.hypot(at[0] - near[0], at[1] - near[1]) < AROUND) {
                    adds(out, at);
                }
            }
        }
        adds(out, StepProbe.onto(from, to.x, to.z));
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

    private static double[] onto(StepLand.Node node, double x, double z) {
        double beyond = node.stands() ? OVER : 0.0;
        double[] out = {node.x, node.z};
        double least = Double.POSITIVE_INFINITY;
        for (double[] rect : node.rects) {
            double atX = Math.max(rect[0] - beyond, Math.min(rect[1] + beyond, x));
            double atZ = Math.max(rect[2] - beyond, Math.min(rect[3] + beyond, z));
            double off = Math.hypot(atX - x, atZ - z);
            if (off < least) {
                least = off;
                out = new double[]{atX, atZ};
            }
        }
        return out;
    }

    private List<double[]> free(StepLand.Node from, List<double[]> spots) {
        return spots.stream().filter(spot -> StepPark.free(world, spot[0], height(from), spot[1])).collect(Collectors.toList());
    }

    private static List<double[]> everywhere(StepLand.Node node) {
        List<double[]> out = new ArrayList<double[]>();
        double[] in = node.region;
        for (int i = 0; i <= GRID; i++) {
            for (int k = 0; k <= GRID; k++) {
                out.add(onto(node, in[0] + (in[1] - in[0]) * i / GRID, in[2] + (in[3] - in[2]) * k / GRID));
            }
        }
        return out;
    }

    private static double height(StepLand.Node from) {
        return from.height + (from.hangs() ? GRIP : from.stands() ? 0.0 : SUNK);
    }

    private static boolean grounded(StepLand.Node from, FastPlayer start) {
        double x = start.posX - start.motionX;
        double z = start.posZ - start.motionZ;
        return !from.stands() || Arrays.stream(from.rects).anyMatch(rect -> x > rect[0] - EDGE && x < rect[1] + EDGE && z > rect[2] - EDGE && z < rect[3] + EDGE);
    }

    private boolean fits(FastPlayer player) {
        return StepPark.free(world, player.posX, player.posY, player.posZ);
    }

    private FastPlayer start(StepLand.Node from, double[] spot, StepLand.Node to, double speed, double rise) {
        double way = Math.atan2(to.z - spot[1], to.x - spot[0]);
        FastPlayer out = board.start.player.copy();
        Movement189.on(world).setPosition(out, spot[0], height(from), spot[1]);
        out.motionX = speed * Math.cos(way);
        out.motionY = from.hangs() ? 0.0 : rise;
        out.motionZ = speed * Math.sin(way);
        out.onGround = from.stands();
        out.inWeb = false;
        out.inWater = soaks(from);
        out.sprinting = speed > SPRINTS;
        out.yaw = StepDart.wrapped(StepDart.heading(to.x - spot[0], to.z - spot[1]));
        return out;
    }
}
