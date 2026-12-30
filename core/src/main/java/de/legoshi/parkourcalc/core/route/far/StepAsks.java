package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class StepAsks {

    private static final long LONGEST = 2_000_000_000L;
    private static final double[] SPEEDS = {0.26, 0.1, 0.34, 0.2, 0.3};
    private static final int[] TURNS = {0, 35, -35, 70, -70};
    private static final double EDGE = 0.25;
    private static final int SPOTS = 7;
    private static final int MOST_SPOTS = 6;
    private static final double ON_LADDER = 0.1;
    private static final double RESTING = -0.0784000015258789;

    private final FastWorld world;
    private final FastPlayer like;
    private final BooleanSupplier over;
    private final HopScenes scenes = HopScenes.narrow();
    private final Set<List<Long>> asked = new HashSet<List<Long>>();
    private final Set<Long> landed = new HashSet<Long>();

    StepAsks(FastWorld world, FastPlayer like, BooleanSupplier over) {
        this.world = world;
        this.like = like;
        this.over = over;
    }

    void lands(long key) {
        landed.add(key);
    }

    List<StepMap.Step> next(List<StepMap.Step> plan) {
        List<StepMap.Step> run = new ArrayList<StepMap.Step>();
        for (StepMap.Step step : plan) {
            if (step.from.part == step.to.part && !step.from.slime) {
                continue;
            }
            if (!step.from.slime) {
                run.clear();
            }
            run.add(step);
            if (!step.to.slime && known(run) && !landed.containsAll(keys(run)) && asked.add(keys(run))) {
                return new ArrayList<StepMap.Step>(run);
            }
        }
        return null;
    }

    private static boolean known(List<StepMap.Step> run) {
        StepLand.Node edge = run.get(0).edge;
        return !run.get(0).from.slime && (edge.stands() || edge.hangs()) && !edge.slime
                && run.stream().allMatch(step -> step.doors.isEmpty() && !step.swims && !step.from.swims() && !step.from.dips());
    }

    private static List<Long> keys(List<StepMap.Step> run) {
        List<Long> out = new ArrayList<Long>();
        run.forEach(step -> out.add(StepRoad.key(step)));
        return out;
    }

    boolean lands(List<StepMap.Step> run) {
        long until = System.nanoTime() + LONGEST * (run.size() == 1 ? 1 : run.size() + 1);
        BooleanSupplier ends = () -> over.getAsBoolean() || System.nanoTime() > until;
        StepLand.Node edge = run.get(0).edge;
        List<HopGoal> places = new ArrayList<HopGoal>();
        places.add(goal(edge));
        run.forEach(step -> places.add(goal(step.to)));
        List<double[]> spots = spots(edge, run.get(0).to);
        for (int turn : edge.hangs() ? new int[]{0} : TURNS) {
            for (double speed : edge.hangs() ? new double[]{0.0} : SPEEDS) {
                for (double[] spot : spots) {
                    double heading = Math.atan2(run.get(0).to.z - spot[1], run.get(0).to.x - spot[0]);
                    FastPlayer from = begins(edge, spot, heading + Math.toRadians(turn), speed);
                    if (HopChain.lands(scenes, world, from, places, ends, (keys, yaws, line) -> true, 1)) {
                        return true;
                    }
                    if (ends.getAsBoolean()) {
                        return over.getAsBoolean();
                    }
                }
            }
        }
        return false;
    }

    private FastPlayer begins(StepLand.Node edge, double[] spot, double heading, double speed) {
        FastPlayer out = like.copy();
        Movement189.on(world).setPosition(out, spot[0], edge.hangs() ? edge.height + ON_LADDER : edge.height, spot[1]);
        out.motionX = speed * Math.cos(heading);
        out.motionZ = speed * Math.sin(heading);
        out.motionY = edge.hangs() ? 0.0 : RESTING;
        out.onGround = edge.stands();
        out.inWeb = false;
        out.inWater = false;
        out.sprinting = false;
        out.jumpTicks = 0;
        out.yaw = (float) (Math.toDegrees(heading) - 90.0);
        return out;
    }

    private List<double[]> spots(StepLand.Node edge, StepLand.Node to) {
        List<double[]> free = new ArrayList<double[]>();
        for (double[] rect : edge.hangs() ? new double[0][] : edge.rects) {
            for (int i = 0; i <= SPOTS * SPOTS; i++) {
                double x = i == 0 ? to.x : rect[0] - EDGE + (rect[1] - rect[0] + 2.0 * EDGE) * ((i - 1) % SPOTS) / (SPOTS - 1);
                double z = i == 0 ? to.z : rect[2] - EDGE + (rect[3] - rect[2] + 2.0 * EDGE) * ((i - 1) / SPOTS) / (SPOTS - 1);
                x = Math.max(rect[0] - EDGE, Math.min(rect[1] + EDGE, x));
                z = Math.max(rect[2] - EDGE, Math.min(rect[3] + EDGE, z));
                if (StepPark.free(world, x, edge.height, z)) {
                    free.add(new double[]{x, z});
                }
            }
        }
        List<double[]> out = new ArrayList<double[]>();
        while (!free.isEmpty() && out.size() < MOST_SPOTS) {
            double[] best = out.isEmpty() ? Collections.min(free, Comparator.comparingDouble(at -> off(at, to.x, to.z)))
                    : Collections.max(free, Comparator.comparingDouble(at -> out.stream().mapToDouble(one -> off(at, one[0], one[1])).min().orElse(0.0)));
            free.remove(best);
            out.add(best);
        }
        if (out.isEmpty()) {
            out.add(new double[]{edge.x, edge.z});
        }
        return out;
    }

    private static double off(double[] at, double x, double z) {
        return Math.hypot(at[0] - x, at[1] - z);
    }

    static HopGoal goal(StepLand.Node to) {
        return to.hangs() ? StepTrial.holding(to) : to.swims() ? StepTrial.boost(to) : to.dips() ? StepTrial.dip(StepGoals.on(to), to) : StepTrial.on(StepGoals.on(to), to);
    }
}
