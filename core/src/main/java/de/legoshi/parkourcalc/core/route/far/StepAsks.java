package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;

final class StepAsks {

    private static final long GLANCE = 200_000_000L;
    private static final long LONGEST = 800_000_000L;
    private static final long MOST_ASKED = 1_500_000_000L;
    private static final long BESIDE_NANOS = 100_000_000L;
    private static final double[] SPEEDS = {0.26, 0.1, 0.34, 0.2, 0.3};
    private static final int[] TURNS = {0, 35, -35, 70, -70};
    private static final int SPOTS = 7;
    private static final long SHORT_NANOS = 120_000_000L;
    private static final long LONGER_NANOS = 500_000_000L;
    private static final int FIRST_SPOTS = 1;
    private static final int FROM_REST = 20_000;
    private static final int OWN_HOPS = 2;
    private static final int SOON = 8;
    private static final int SEARCHED_SPOTS = 4;
    private static final double SLOW = 0.2;
    private static final double FAST = 0.32;
    private static final long GLIDE_NANOS = 1_000_000_000L;
    private static final long SEARCH_NANOS = 350_000_000L;
    private static final int MOST_TICKS = 60;
    private static final double OFF_THE_EDGE = 0.04;
    private static final double ON_THE_RECT = 1.0e-4;
    private static final int MOST_SPOTS = 6;
    private static final double APART = 0.25;
    private static final double SAME = 0.15;
    private static final double ON_LADDER = 0.1;
    private static final double RUN_UP = 1.0;
    private static final double FULL_RUN = 2.0;
    private static final double ALONG = 0.26;
    private static final double STEPS_UP = 0.6;
    private static final double ARRIVES = 0.2;
    private static final double SPREAD = 0.08;
    private static final long ARRIVE_NANOS = 2_000_000_000L;
    private static final long PER_ARRIVAL = 50_000_000L;
    private static final long CORNER_NANOS = 1_000_000_000L;
    private static final double PAST_THE_EDGE = 0.25;
    private static final double WAYS_IN = Math.PI / 4.0;
    private static final int MOST_WAYS_IN = 4;
    private static final double RESTING = -0.0784000015258789;

    interface Corners {
        boolean lands(StepArrival from, List<StepMap.Step> run, long nanos, BooleanSupplier over);
    }

    enum Answer { YES, MAYBE, NO, NEVER, UNKNOWN }

    private final FastWorld world;
    private final FastPlayer like;
    private final BooleanSupplier over;
    private final ThreadLocal<StepClock> asking = new ThreadLocal<StepClock>();
    private final HopScenes scenes = HopScenes.narrow();
    private final Set<List<Long>> asked = new HashSet<List<Long>>();
    private final Set<List<Long>> open = ConcurrentHashMap.newKeySet();
    private final Set<List<Long>> near = ConcurrentHashMap.newKeySet();
    private final Set<List<Long>> closed = new HashSet<List<Long>>();
    private final Set<Long> sped = ConcurrentHashMap.newKeySet();
    private final Set<Long> landed = new HashSet<Long>();
    private Predicate<StepMap.Step> never = step -> false;
    private Corners corners = (from, run, nanos, ends) -> false;
    private Function<StepLand.Node, List<StepMap.Step>> into;

    StepAsks(FastWorld world, FastPlayer like, BooleanSupplier over) {
        this.world = world;
        this.like = like;
        this.over = () -> over.getAsBoolean() || asking.get() != null && asking.get().over();
    }

    void lands(long key) {
        landed.add(key);
    }

    List<StepMap.Step> next(List<StepMap.Step> plan) {
        List<StepMap.Step> soon = soon(plan);
        return soon != null ? soon : first(plan);
    }

    List<StepMap.Step> soon(List<StepMap.Step> plan) {
        for (int to = 1; to <= Math.min(SOON, plan.size()); to++) {
            List<StepMap.Step> first = first(plan.subList(0, to));
            if (first != null) {
                near.add(keys(first));
                return first;
            }
        }
        return null;
    }

    private List<StepMap.Step> first(List<StepMap.Step> plan) {
        List<StepMap.Step> out = next(plan, false);
        return out == null ? next(plan, true) : out;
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
            if (known(run) && !landed.containsAll(keys(run)) && (longer ? open.contains(keys(run)) && !near.contains(keys(run)) && closed.add(keys(run)) : asked.add(keys(run)))) {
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
        boolean dry = run.stream().allMatch(step -> step.doors.isEmpty() && !step.swims && !step.from.swims() && !step.from.dips());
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

    StepAsks turning(Corners lines) {
        corners = lines;
        return this;
    }

    StepAsks into(Function<StepLand.Node, List<StepMap.Step>> steps) {
        into = steps;
        return this;
    }

    private static boolean isOn(StepLand.Node floor, double[] at) {
        return Arrays.stream(floor.rects).anyMatch(rect -> off(StepProbe.within(rect, at[0], at[1]), at[0], at[1]) < ON_THE_RECT);
    }

    private boolean carries(StepMap.Step step, double[] spot, double heading) {
        double[] back = {spot[0] - FULL_RUN * Math.cos(heading), spot[1] - FULL_RUN * Math.sin(heading)};
        if (into == null || step.edge.hangs() || isOn(step.from, back)) {
            return true;
        }
        for (StepMap.Step before : into.apply(step.from)) {
            double[] region = before.from.region;
            if (Math.abs(before.from.height - step.from.height) <= STEPS_UP && isOn(before.from, back)) {
                return true;
            }
            boolean leaps = before.from != step.to && HopRects.gap(before.from.rects, step.edge.rects) >= RUN_UP;
            for (int i = 0; i <= 4 && leaps; i++) {
                double x = spot[0] - (i == 4 ? before.from.x : region[i % 2]);
                double z = spot[1] - (i == 4 ? before.from.z : region[2 + i / 2]);
                double far = Math.hypot(x, z);
                if (far >= RUN_UP && x * Math.cos(heading) + z * Math.sin(heading) >= ALONG * far) {
                    return true;
                }
            }
        }
        return false;
    }

    Answer lands(List<StepMap.Step> run) {
        asking.set(StepClock.after(MOST_ASKED));
        try {
            return answer(run);
        } finally {
            asking.remove();
        }
    }

    private Answer answer(List<StepMap.Step> run) {
        boolean glances = !open.contains(keys(run));
        Answer out = lands(run, glances);
        if (glances && out == Answer.MAYBE && run.size() == 1 && never.test(run.get(0))) {
            return Answer.NO;
        }
        boolean leaps = run.size() == 1 && !run.get(0).from.slime && !run.get(0).to.slime && !run.get(0).to.aim && StepRoadLeaps.isPlain(run.get(0));
        if (glances && out == Answer.MAYBE && !leaps) {
            open.add(keys(run));
        }
        out = glances && out == Answer.MAYBE && !leaps && near.contains(keys(run)) ? lands(run, false) : out;
        return out != Answer.YES && run.stream().anyMatch(step -> climbs(step.to)) ? Answer.MAYBE : out;
    }

    boolean landsBeside(StepMap.Step step) {
        if (!StepToss.asks(step.edge, step.to) || !known(Collections.singletonList(step))) {
            return false;
        }
        StepClock ends = StepClock.after(BESIDE_NANOS);
        return new StepToss(world, like, step.edge, step.to).lands(StepToss.THROWS[1], () -> over.getAsBoolean() || ends.over());
    }

    private Answer lands(List<StepMap.Step> run, boolean glances) {
        StepMap.Step only = run.get(0);
        if (run.size() == 1 && StepToss.asks(only.edge, only.to)) {
            boolean lands = new StepToss(world, like, only.edge, only.to).lands(StepToss.THROWS[glances ? 0 : 2], over) || !glances && isSpecial(run, spots(world, only.edge, only.to).get(0));
            return lands ? Answer.YES : over.getAsBoolean() || !glances ? Answer.UNKNOWN : Answer.MAYBE;
        }
        StepClock until = StepClock.after(glances ? GLANCE + (run.size() - 1) * GLANCE / 2 : LONGEST);
        StepLand.Node edge = run.get(0).edge;
        List<HopGoal> places = new ArrayList<HopGoal>();
        places.add(goal(edge));
        run.forEach(step -> places.add(goal(step.to)));
        List<double[]> spots = spots(edge, run.get(0).to);
        boolean whole = true;
        boolean[] carried = new boolean[spots.size()];
        for (int i = 0; i < carried.length; i++) {
            carried[i] = carries(run.get(0), spots.get(i), heading(run, spots.get(i)));
        }
        for (double[] one : tries(edge, spots.size())) {
            if (until.over()) {
                return over.getAsBoolean() ? Answer.UNKNOWN : glances ? Answer.MAYBE : searches(run, spots, carried, false);
            }
            double[] spot = spots.get((int) one[2]);
            if (one[0] > 0.0 && !carried[(int) one[2]]) {
                continue;
            }
            boolean longer = one[3] > 0.0;
            StepClock ends = StepClock.after(longer ? LONGER_NANOS : SHORT_NANOS);
            FastPlayer from = begins(edge, spot, heading(run, spot) + Math.toRadians(one[1]), one[0]);
            if (HopChain.lands(scenes, world, from, places, () -> over.getAsBoolean() || ends.over() || until.over(), (keys, yaws, line) -> true, longer ? HopChain.ROUNDS : 1)) {
                sped(run, one[0]);
                return Answer.YES;
            }
            whole &= !longer || !ends.over() && !until.over();
        }
        return glances ? Answer.MAYBE : searches(run, spots, carried, whole);
    }

    private void sped(List<StepMap.Step> run, double speed) {
        if (run.size() == 1 && speed > 0.0) {
            sped.add(StepRoad.key(run.get(0)));
        }
    }

    boolean neededSpeed(StepMap.Step step) {
        return sped.contains(StepRoad.key(step));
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

    static List<FastPlayer> rests(FastWorld world, FastPlayer like, StepMap.Step step) {
        return spots(world, step.edge, step.to).stream().map(spot -> StepPark.rests(world, step.edge, like, spot)).filter(Objects::nonNull).collect(Collectors.toList());
    }

    static List<FastPlayer> everyRest(FastWorld world, FastPlayer like, StepLand.Node edge) {
        List<FastPlayer> out = new ArrayList<FastPlayer>();
        for (double[] rect : edge.rects) {
            for (double x = rect[0]; x < rect[1] + APART; x += APART) {
                for (double z = rect[2]; z < rect[3] + APART; z += APART) {
                    FastPlayer rest = StepPark.rests(world, edge, like, new double[]{Math.min(x, rect[1]), Math.min(z, rect[3])});
                    if (rest != null && out.stream().noneMatch(one -> Math.hypot(one.posX - rest.posX, one.posZ - rest.posZ) < SAME)) {
                        out.add(rest);
                    }
                }
            }
        }
        return out;
    }

    boolean needsRunUp(StepMap.Step step) {
        if (!StepBeam.asks(step.edge, step.to) || step.from.slime || step.edge.hangs()) {
            return false;
        }
        List<FastPlayer> rests = rests(world, like, step);
        return !rests.isEmpty() && !new StepToss(world, like, step.edge, step.to).from(rests, StepRoad.key(step)).lands(FROM_REST, over) && !over.getAsBoolean();
    }

    boolean isNever(StepMap.Step step) {
        return never.test(step);
    }

    boolean isOpen(List<StepMap.Step> run) {
        return open.contains(keys(run)) || near.contains(keys(run));
    }

    private static double heading(List<StepMap.Step> run, double[] spot) {
        return Math.atan2(run.get(0).to.z - spot[1], run.get(0).to.x - spot[0]);
    }

    private Answer searches(List<StepMap.Step> run, List<double[]> spots, boolean[] carried, boolean whole) {
        double[] spot = spots.get(0);
        StepLand.Node edge = run.get(0).edge;
        if (isSpecial(run, spot)) {
            return Answer.YES;
        }
        if (arrives(run)) {
            return Answer.YES;
        }
        for (int i = 0; run.size() == 1 && edge.stands() && i <= Math.min(SEARCHED_SPOTS, spots.size()); i++) {
            int own = i == Math.min(SEARCHED_SPOTS, spots.size()) ? 0 : i;
            double[] at = spots.get(own);
            double speed = !carried[own] ? 0.0 : own < i ? FAST : SLOW;
            StepClock until = StepClock.after(SEARCH_NANOS);
            boolean[] lands = {false};
            BooleanSupplier ends = () -> lands[0] || over.getAsBoolean() || until.over();
            HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, begins(edge, at, heading(run, at), speed), goal(run.get(0).to), ends, (keys, yaws, line) -> lands[0] = true);
            search.within(MOST_TICKS);
            search.run(ends);
            if (lands[0]) {
                sped(run, speed);
                return Answer.YES;
            }
            whole &= !until.over();
        }
        return whole && !over.getAsBoolean() ? Answer.NO : Answer.UNKNOWN;
    }

    private boolean arrives(List<StepMap.Step> run) {
        StepLand.Node edge = run.get(0).edge;
        List<Double> ways = edge.stands() ? waysIn(run.get(0)) : Collections.<Double>emptyList();
        SplittableRandom luck = new SplittableRandom(StepRoad.key(run.get(0)));
        StepClock until = StepClock.after(ARRIVE_NANOS);
        while (!ways.isEmpty() && !until.over() && !over.getAsBoolean()) {
            double heading = ways.get(luck.nextInt(ways.size())) + WAYS_IN * (luck.nextDouble() - 0.5);
            double[] rect = edge.rects[luck.nextInt(edge.rects.length)];
            double x = rect[0] + (rect[1] - rect[0]) * luck.nextDouble();
            double z = rect[2] + (rect[3] - rect[2]) * luck.nextDouble();
            double[] far = StepProbe.within(rect, x + FULL_RUN * Math.cos(heading), z + FULL_RUN * Math.sin(heading));
            double past = PAST_THE_EDGE * (2.0 * luck.nextDouble() - 1.0);
            double[] at = {far[0] + past * Math.cos(heading), far[1] + past * Math.sin(heading)};
            if (StepPark.free(world, at[0], edge.height, at[1]) && corners.lands(new StepArrival(edge, begins(edge, at, heading, ARRIVES + SPREAD * luck.nextDouble())), run, PER_ARRIVAL, over)) {
                return true;
            }
        }
        return false;
    }

    private List<Double> waysIn(StepMap.Step step) {
        StepLand.Node edge = step.edge;
        Map<Long, Double> out = new HashMap<Long, Double>();
        for (StepMap.Step before : into == null ? Collections.<StepMap.Step>emptyList() : into.apply(step.from)) {
            StepLand.Node from = before.from;
            if (from != step.to && from.part != step.from.part && from.stands() && Math.hypot(edge.x - from.x, edge.z - from.z) >= RUN_UP) {
                double heading = Math.atan2(edge.z - from.z, edge.x - from.x);
                out.putIfAbsent(Math.floorMod(Math.round(heading / WAYS_IN), Math.round(2.0 * Math.PI / WAYS_IN)), heading);
            }
        }
        double towards = Math.atan2(step.to.z - edge.z, step.to.x - edge.x);
        return out.values().stream().sorted(Comparator.comparingDouble(in -> -Math.cos(in - towards))).limit(MOST_WAYS_IN).collect(Collectors.toList());
    }

    private boolean isSpecial(List<StepMap.Step> run, double[] spot) {
        StepLand.Node edge = run.get(0).edge;
        boolean glides = run.size() == 1 && glides(world, new StepArrival(edge, begins(edge, spot, heading(run, spot), 0.0)), run.get(0).to) != null;
        return glides || run.size() == 1 && edge.stands() && !StepBounces.springs(edge) && hops(run, spot) || corners.lands(new StepArrival(edge, begins(edge, spot, heading(run, spot), 0.0)), run, CORNER_NANOS, over);
    }

    private boolean hops(List<StepMap.Step> run, double[] spot) {
        StepMap.Step step = run.get(0);
        return hops(world, scenes, begins(step.edge, spot, heading(run, spot), 0.0), step, over, (keys, yaws, line) -> true);
    }

    static boolean hops(FastWorld world, HopScenes scenes, FastPlayer from, StepMap.Step step, BooleanSupplier over, HopLine.Landed landed) {
        List<HopGoal> places = new ArrayList<HopGoal>(Arrays.asList(goal(step.edge), goal(step.to)));
        for (int i = 0; i < OWN_HOPS && !over.getAsBoolean(); i++) {
            places.add(0, goal(step.edge));
            StepClock ends = StepClock.after(LONGER_NANOS);
            if (HopChain.lands(scenes, world, from.copy(), places, () -> over.getAsBoolean() || ends.over(), landed, HopChain.ROUNDS)) {
                return true;
            }
        }
        return false;
    }

    static StepArrival glides(FastWorld world, StepArrival from, StepLand.Node to) {
        StepWorlds worlds = new StepWorlds(world, null, 0);
        return StepGlide.asks(from, to, worlds) ? new StepGlide(worlds, from, to, 0L).lands(GLIDE_NANOS, () -> false) : null;
    }

    private FastPlayer begins(StepLand.Node edge, double[] spot, double heading, double speed) {
        return begins(world, like, edge, spot, heading, speed);
    }

    static FastPlayer begins(FastWorld world, FastPlayer like, StepLand.Node edge, double[] spot, double heading, double speed) {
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
        return spots(world, edge, to);
    }

    static double[] inside(StepLand.Node edge, double x, double z) {
        for (double[] rect : edge.rects) {
            if (off(StepProbe.within(rect, x, z), x, z) < ON_THE_RECT) {
                double nx = Math.min(OFF_THE_EDGE, (rect[1] - rect[0]) / 4.0);
                double nz = Math.min(OFF_THE_EDGE, (rect[3] - rect[2]) / 4.0);
                double[] out = StepProbe.within(new double[]{rect[0] + nx, rect[1] - nx, rect[2] + nz, rect[3] - nz}, x, z);
                return off(out, x, z) < ON_THE_RECT ? null : out;
            }
        }
        return null;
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
