package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

final class StepAsks {

    private static final long GLANCE = 200_000_000L;
    private static final long LONGEST = 800_000_000L;
    private static final double[] SPEEDS = {0.26, 0.1, 0.34, 0.2, 0.3};
    private static final int[] TURNS = {0, 35, -35, 70, -70};
    private static final int SPOTS = 7;
    private static final long SHORT_NANOS = 120_000_000L;
    private static final long LONGER_NANOS = 500_000_000L;
    private static final int FIRST_SPOTS = 1;
    private static final int OWN_HOPS = 2;
    private static final double[] SEARCHED = {0.2, 0.32};
    private static final long GLIDE_NANOS = 1_000_000_000L;
    private static final long SEARCH_NANOS = 350_000_000L;
    private static final int MOST_TICKS = 60;
    private static final int MOST_SPOTS = 6;
    private static final double ON_LADDER = 0.1;
    private static final double RESTING = -0.0784000015258789;

    enum Answer { YES, MAYBE, NO, UNKNOWN }

    private final FastWorld world;
    private final FastPlayer like;
    private final BooleanSupplier over;
    private final HopScenes scenes = HopScenes.narrow();
    private final Set<List<Long>> asked = new HashSet<List<Long>>();
    private final Set<List<Long>> open = ConcurrentHashMap.newKeySet();
    private final Set<List<Long>> closed = new HashSet<List<Long>>();
    private final Set<Long> landed = new HashSet<Long>();
    private Predicate<StepMap.Step> never = step -> false;

    StepAsks(FastWorld world, FastPlayer like, BooleanSupplier over) {
        this.world = world;
        this.like = like;
        this.over = over;
    }

    void lands(long key) {
        landed.add(key);
    }

    List<StepMap.Step> next(List<StepMap.Step> plan) {
        List<StepMap.Step> first = next(plan, false);
        return first == null ? next(plan, true) : first;
    }

    private List<StepMap.Step> next(List<StepMap.Step> plan, boolean longer) {
        List<StepMap.Step> run = new ArrayList<StepMap.Step>();
        for (StepMap.Step step : plan) {
            if (step.from.part == step.to.part && !step.from.slime) {
                continue;
            }
            if (!step.from.slime) {
                run.clear();
            }
            run.add(step);
            if (known(run) && !landed.containsAll(keys(run)) && (longer ? open.contains(keys(run)) && closed.add(keys(run)) : asked.add(keys(run)))) {
                return new ArrayList<StepMap.Step>(run);
            }
        }
        return null;
    }

    List<StepMap.Step> one(StepMap.Step step) {
        List<StepMap.Step> run = Collections.singletonList(step);
        return !step.from.slime && !step.to.slime && step.from.part != step.to.part && known(run) && !landed.containsAll(keys(run)) && asked.add(keys(run)) ? run : null;
    }

    private boolean known(List<StepMap.Step> run) {
        StepLand.Node edge = run.get(0).edge;
        boolean dry = run.stream().allMatch(step -> step.doors.isEmpty() && !step.swims && !step.from.swims() && !step.from.dips() && !climbs(step.to));
        return !run.get(0).from.slime && (edge.stands() || edge.hangs()) && !edge.slime && (dry || enters(run));
    }

    private static boolean enters(List<StepMap.Step> run) {
        StepMap.Step step = run.get(0);
        return run.size() == 1 && step.doors.isEmpty() && (step.to.swims() || step.to.dips());
    }

    private boolean climbs(StepLand.Node to) {
        int top = (int) Math.ceil(to.height) - 1;
        for (int x = (int) Math.floor(to.region[0]); x <= (int) Math.floor(to.region[1]); x++) {
            for (int z = (int) Math.floor(to.region[2]); z <= (int) Math.floor(to.region[3]); z++) {
                BlockKind at = to.stands() ? world.at(x, top, z) : null;
                if (at != null && at.has(BlockKind.LADDER)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static List<Long> keys(List<StepMap.Step> run) {
        List<Long> out = new ArrayList<Long>();
        run.forEach(step -> out.add(StepRoad.key(step)));
        return out;
    }

    StepAsks with(Predicate<StepMap.Step> proof) {
        never = proof;
        return this;
    }

    Answer lands(List<StepMap.Step> run) {
        boolean glances = !open.contains(keys(run));
        Answer out = lands(run, glances);
        if (glances && out == Answer.MAYBE && run.size() == 1 && never.test(run.get(0))) {
            return Answer.NO;
        }
        if (glances && out == Answer.MAYBE) {
            open.add(keys(run));
        }
        return out;
    }

    private Answer lands(List<StepMap.Step> run, boolean glances) {
        StepMap.Step only = run.get(0);
        if (run.size() == 1 && StepToss.asks(only.edge, only.to)) {
            boolean lands = new StepToss(world, like, only.edge, only.to).lands(StepToss.THROWS[glances ? 0 : 2], over) || !glances && isSpecial(run, spots(world, only.edge, only.to).get(0));
            return lands ? Answer.YES : over.getAsBoolean() ? Answer.UNKNOWN : glances ? Answer.MAYBE : Answer.NO;
        }
        StepClock until = StepClock.after((glances ? GLANCE : LONGEST) * (run.size() == 1 ? 1 : run.size() + 1));
        StepLand.Node edge = run.get(0).edge;
        List<HopGoal> places = new ArrayList<HopGoal>();
        places.add(goal(edge));
        run.forEach(step -> places.add(goal(step.to)));
        List<double[]> spots = spots(world, edge, run.get(0).to);
        boolean whole = true;
        for (double[] one : tries(edge, spots.size())) {
            if (until.over()) {
                return over.getAsBoolean() ? Answer.UNKNOWN : glances ? Answer.MAYBE : searches(run, spots.get(0), false);
            }
            double[] spot = spots.get((int) one[2]);
            boolean longer = one[3] > 0.0;
            StepClock ends = StepClock.after(longer ? LONGER_NANOS : SHORT_NANOS);
            FastPlayer from = begins(edge, spot, heading(run, spot) + Math.toRadians(one[1]), one[0]);
            if (HopChain.lands(scenes, world, from, places, () -> over.getAsBoolean() || ends.over() || until.over(), (keys, yaws, line) -> true, longer ? HopChain.ROUNDS : 1)) {
                return Answer.YES;
            }
            whole &= !longer || !ends.over() && !until.over();
        }
        return glances ? Answer.MAYBE : searches(run, spots.get(0), whole);
    }

    private static List<double[]> tries(StepLand.Node edge, int spots) {
        List<double[]> out = new ArrayList<double[]>();
        double[] speeds = edge.hangs() ? new double[]{0.0} : SPEEDS;
        int[] turns = edge.hangs() ? new int[]{0} : TURNS;
        for (int turn : turns) {
            for (int spot = 0; spot < spots; spot++) {
                for (double speed : speeds) {
                    out.add(new double[]{speed, turn, spot, 0.0});
                }
            }
        }
        List<double[]> longer = new ArrayList<double[]>();
        for (int spot = 0; spot < spots; spot++) {
            longer.add(new double[]{0.0, 0.0, spot, 1.0});
        }
        out.addAll(Math.min(speeds.length * Math.min(FIRST_SPOTS, spots), out.size()), longer);
        for (double[] one : new ArrayList<double[]>(out)) {
            if (one[0] > 0.0) {
                out.add(new double[]{one[0], one[1], one[2], 1.0});
            }
        }
        return out;
    }

    private static double heading(List<StepMap.Step> run, double[] spot) {
        return Math.atan2(run.get(0).to.z - spot[1], run.get(0).to.x - spot[0]);
    }

    private Answer searches(List<StepMap.Step> run, double[] spot, boolean whole) {
        StepLand.Node edge = run.get(0).edge;
        if (isSpecial(run, spot)) {
            return Answer.YES;
        }
        for (double speed : run.size() > 1 || edge.hangs() ? new double[0] : SEARCHED) {
            StepClock until = StepClock.after(SEARCH_NANOS);
            boolean[] lands = {false};
            BooleanSupplier ends = () -> lands[0] || over.getAsBoolean() || until.over();
            HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, begins(edge, spot, heading(run, spot), speed), goal(run.get(0).to), ends, (keys, yaws, line) -> lands[0] = true);
            search.shorterThan(MOST_TICKS);
            search.run(ends);
            if (lands[0]) {
                return Answer.YES;
            }
            whole &= !until.over();
        }
        return whole && !over.getAsBoolean() ? Answer.NO : Answer.UNKNOWN;
    }

    private boolean isSpecial(List<StepMap.Step> run, double[] spot) {
        StepLand.Node edge = run.get(0).edge;
        boolean glides = run.size() == 1 && glides(world, new StepArrival(edge, begins(edge, spot, heading(run, spot), 0.0)), run.get(0).to) != null;
        return glides || run.size() == 1 && edge.stands() && !StepBounces.springs(edge) && hops(run, spot);
    }

    private boolean hops(List<StepMap.Step> run, double[] spot) {
        StepLand.Node edge = run.get(0).edge;
        List<HopGoal> places = new ArrayList<HopGoal>(Arrays.asList(goal(edge), goal(run.get(0).to)));
        for (int i = 0; i < OWN_HOPS && !over.getAsBoolean(); i++) {
            places.add(0, goal(edge));
            StepClock ends = StepClock.after(LONGER_NANOS);
            if (HopChain.lands(scenes, world, begins(edge, spot, heading(run, spot), 0.0), places, () -> over.getAsBoolean() || ends.over(), (keys, yaws, line) -> true, HopChain.ROUNDS)) {
                return true;
            }
        }
        return false;
    }

    static StepArrival glides(FastWorld world, StepArrival from, StepLand.Node to) {
        StepWorlds worlds = new StepWorlds(world, null, 0);
        return StepGlide.asks(from, to, worlds) ? new StepGlide(worlds, from, to, 0L).lands(GLIDE_NANOS) : null;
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

    static List<double[]> spots(FastWorld world, StepLand.Node edge, StepLand.Node to) {
        List<double[]> free = new ArrayList<double[]>();
        for (double[] rect : edge.hangs() ? new double[0][] : edge.rects) {
            for (int i = 0; i <= SPOTS * SPOTS; i++) {
                double x = i == 0 ? to.x : rect[0] + (rect[1] - rect[0]) * ((i - 1) % SPOTS) / (SPOTS - 1);
                double z = i == 0 ? to.z : rect[2] + (rect[3] - rect[2]) * ((i - 1) / SPOTS) / (SPOTS - 1);
                double[] at = StepProbe.within(rect, x, z);
                if (StepPark.free(world, at[0], edge.height, at[1])) {
                    free.add(at);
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
