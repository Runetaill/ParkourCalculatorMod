package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopCarry;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

final class StepBack implements HeapFloor.Eased {

    static final int DEEPEST = 6;
    private static final int ENDS = 2;
    private static final long END_NANOS = 50_000_000L;
    private static final long SIDE_NANOS = 150_000_000L;
    private static final long AIM_NANOS = 300_000_000L;
    private static final long JOIN_NANOS = 60_000_000L;
    private static final int LONGEST = 90;
    private static final int[] LATER = {0, 1, 2, 3, 4, 5, 6, 8};
    private static final int TRIES = 12;
    private static final double TOP_SPEED = 0.33;
    private static final double[] SLOWER = {0.29, 0.26, 0.23, 0.2, 0.17};
    private static final double SLOWEST = 0.05;
    private static final double[] BACK = {0.05, 0.25, 0.5, 0.9};
    private static final double[] TURNS = {0.0, 0.0, 15.0, -15.0, 30.0, -30.0};
    private static final double[] ASIDE = {0.5, 0.1, 0.9, 0.3, 0.7};
    private static final int OWN = 2;
    private static final int TAKEOFFS = 42;
    private static final double INSIDE = 0.02;
    private static final double BOX = 0.2;
    private static final double CARRIED = 1000.0;
    private static final double FLOWN = 0.24;
    private static final double SPARE = 0.03;
    private static final int AIMS = 2;
    private static final long LONG_NANOS = 3_000_000_000L;
    private static final long CHAIN_NANOS = 1_000_000_000L;
    private static final long NEAR_CHAIN_NANOS = 2_000_000_000L;
    private static final int CHAINS = 4;
    private static final int CHAINED = 3;
    private static final double BEHIND = 0.5;
    private static final double NEAR_UP = 2.0;
    private static final double NEAR_ALONG = 6.0;
    private volatile KeptChains soaked = new KeptChains();
    private static final int WAYS = 4;
    private static final int STARTS = 2;
    private static final int MOST_WAYS = 48;
    private static final long WAY_NANOS = 4_000_000_000L;
    private static final long QUICK_NANOS = 150_000_000L;
    private static final long AROUND_NANOS = 2_000_000_000L;
    private static final long LATE_NANOS = 800_000_000L;
    private static final long WAY_TURN_NANOS = 1_000_000_000L;
    private static final int WAY_ROUNDS = 1;
    private static final long QUICK_WAY_NANOS = 250_000_000L;
    private static final long OWN_FLOOR_NANOS = 600_000_000L;
    private static final double STEP_UP = 0.6;
    private static final double STEP_ALONG = 2.0;
    private static final int STEPPED = 2;
    private static final int MOST_STEPPED = 4;
    private static final int STEPPED_ROUNDS = 2;
    private static final long STEPPED_NANOS = 3_000_000_000L;
    private static final int LONGER = 2;
    private static final double SPRUNG = 0.3;
    private static final double SPRUNG_STEP = 0.025;
    private static final double SOFTER = 0.0125;
    private static final double CELL = 0.25;
    private static final int MOST_CELLS = 6;
    private static final double SPOT_EDGE = 0.02;
    private static final double[] SPRUNG_TURNS = {0.0, 15.0, -15.0, 30.0, -30.0};
    private static final double[] SPRUNG_WIDE = {45.0, -45.0, 60.0, -60.0, 75.0, -75.0};
    private static final double[] WEIGHED_TURNS = {0.0, 15.0, -15.0, 30.0, -30.0, 45.0, -45.0};
    private static final int WIDE_SPOTS = 8;
    private static final double OFF_LINE = 37.5;
    private static final double OFF_MORE = 15.0;
    private static final int SPRUNG_FEW = 3;
    private static final double[] SPRUNG_SPEEDS = {0.26, 0.3};
    private static final double[] SPRUNG_SLOWER = {0.23, 0.2};
    private static final double TOWARD = 0.7;
    private static final double STEERED = 10.0;
    private static final double SPRUNG_SPARE = 1.0e-3;
    private static final double[] SPRUNG_FARS = {0.0, 2.0, 4.0, 6.0, 9.0, 14.0, 30.0, 1000.0};
    private static final int SPRUNG_GOOD = 12;
    private static final int SPRUNG_BLIND = 2;
    private static final int BEFORES = 6;
    private static final int ROOMY = 4;
    private static final long LOOK_NANOS = 25_000_000L;
    private static final long SPRUNG_ASK_NANOS = 1_300_000_000L;
    private static final long SPRUNG_ASKS_NANOS = 3_000_000_000L;
    private static final long SPRUNG_END_NANOS = 100_000_000L;
    private static final long SPRUNG_TURN_NANOS = 2_000_000_000L;
    private static final long SPRUNG_SOON_NANOS = 600_000_000L;
    private static final long SPRUNG_EARLY_NANOS = 1_500_000_000L;
    private static final long SPRUNG_EARLY_ASK_NANOS = 400_000_000L;
    private static final int SLIMES_BACK = 2;
    private static final int FURTHER_STEPS = 4;
    private static final double[] TOWARDS = {0.5, 1.0, 0.0};
    private static final double SIDEWAYS = 0.1;
    private static final long SPRUNG_NANOS = 5_000_000_000L;
    private static final long SPRUNG_JUMP_NANOS = 3_500_000_000L;
    private static final long SPRUNG_CALL_NANOS = 4_000_000_000L;
    private static final long SPRUNG_SHORT_NANOS = 2_500_000_000L;
    private static final long SPRUNG_ALL_NANOS = 10_000_000_000L;
    private static final long SPRUNG_TURNS_NANOS = 500_000_000L;
    private static final int TURNS_PER_BACK = 1000;

    static final class Answer {
        final StepArrival from;
        final List<StepArrival> landings;
        final List<StepArrival> reached;
        final int back;
        final double miss;

        private Answer(List<StepArrival> landings, int back, double miss) {
            this(landings, Collections.<StepArrival>emptyList(), back, miss);
        }

        private Answer(List<StepArrival> landings, List<StepArrival> reached, int back, double miss) {
            this.from = landings.isEmpty() ? null : landings.get(0).before;
            this.landings = landings;
            this.reached = reached;
            this.back = back;
            this.miss = miss;
        }

        boolean lands() {
            return !landings.isEmpty();
        }
    }

    private static final class End {
        final HopLine line;
        final List<double[]> takeoffs;

        private End(HopLine line, List<double[]> takeoffs) {
            this.line = line;
            this.takeoffs = takeoffs;
        }
    }

    static final class Way {
        final StepArrival from;
        final List<StepLand.Node> over;
        final boolean landsFirst;
        final boolean onOwnFloor;

        Way(StepArrival from, List<StepLand.Node> over) {
            this(from, over, false);
        }

        Way(StepArrival from, List<StepLand.Node> over, boolean landsFirst) {
            this(from, over, landsFirst, false);
        }

        private Way(StepArrival from, List<StepLand.Node> over, boolean landsFirst, boolean onOwnFloor) {
            this.from = from;
            this.over = over;
            this.landsFirst = landsFirst;
            this.onOwnFloor = onOwnFloor;
        }

        private List<Object> key() {
            List<Object> out = new ArrayList<Object>(over);
            out.add(from);
            return out;
        }
    }

    private final class Ask {
        final StepWorlds world;
        final int tick;
        final FastPlayer from;
        private final HopSearch search;
        private final Object[] got = {null, null};
        private BooleanSupplier stops = () -> true;
        private long left;
        private boolean done;
        private boolean longer;

        private Ask(StepWorlds world, int tick, FastPlayer from, HopGoal goal, long nanos) {
            this.world = world;
            this.tick = tick;
            this.from = from;
            this.left = nanos;
            search = new HopSearch(scenes, true, world.from(tick), from.copy(), goal, () -> stops.getAsBoolean(), (keys, yaws, end) -> {
                if (got[0] == null) {
                    got[0] = keys.clone();
                    got[1] = yaws.clone();
                }
                return true;
            });
            search.within(LONGEST);
        }

        boolean run(BooleanSupplier ends) {
            long began = StepClock.nanos();
            StepClock clock = StepClock.after(left);
            boolean[] cut = {false};
            stops = () -> got[0] != null || clock.over() || (cut[0] |= ends.getAsBoolean());
            search.run(stops);
            left -= StepClock.nanos() - began;
            done = got[0] != null || left <= 0L || !cut[0];
            return done;
        }

        HopLine line(HopGoal goal, BooleanSupplier ends) {
            return got[0] == null || ((int[]) got[0]).length == 0 ? null : HopLine.of(world.at(tick), ModelReplay.states(world.from(tick), 0, from.copy(), (int[]) got[0], (float[]) got[1]), goal, null, ends);
        }
    }

    private static final class Jump {
        final Object flight = new Object();
        Ask flying;
        final List<End> ends = new ArrayList<End>();
        final List<FastPlayer> shown = new ArrayList<FastPlayer>();
        final Map<StepArrival, Round> rounds = new WeakHashMap<StepArrival, Round>();
        final Map<StepArrival, Boolean> alone = new WeakHashMap<StepArrival, Boolean>();
        int asked;
        int landed;
        StepArrival kept;
        boolean busy;
        int longer;
        int chained;
        int calls;
        int vain;
        int stepped;
        long flown;
        final List<Way> ways = new ArrayList<Way>();
        final List<Way> quick = new ArrayList<Way>();
        final List<Way> fresh = new ArrayList<Way>();
        final List<Way> late = new ArrayList<Way>();
        final Set<List<Object>> waysKnown = new HashSet<List<Object>>();
        final Map<Long, Sprung> sprung = new HashMap<Long, Sprung>();
    }

    private static final class Sprung {
        final List<FastPlayer> tries = new ArrayList<FastPlayer>();
        final List<double[]> good = new ArrayList<double[]>();
        final Set<StepArrival> asked = new HashSet<StepArrival>();
        final Set<StepArrival> early = new HashSet<StepArrival>();
        boolean soon;
        boolean quick;
        boolean wider;
        int narrow;
        int again;
        int speeds;
        int slower;
        int batch;
        boolean wide;
        int next;
        long spent;
        boolean busy;
        volatile boolean barren;
    }

    private static final class Round {
        int back;
        int turn;
        int first;
        int used;
        int cut = -1;
        boolean spent;
        boolean looked;
        int chained;
        volatile boolean longer;
        double miss = Double.POSITIVE_INFINITY;
        final Aims runs = new Aims();
        final Aims jumps = new Aims();
    }

    private static final class Aims {
        int aimed;
        Ask aiming;
        final List<HopLine> lines = new ArrayList<HopLine>();
        final List<Ask> open = new ArrayList<Ask>();

        synchronized void forgets() {
            aiming = null;
            open.clear();
        }
    }

    private final HopScenes scenes;
    private final Function<StepArrival, StepWorlds> worlds;
    private final Function<StepLand.Node, HopGoal> goals;
    private final Function<StepArrival, StepLand.Node> places;
    private final BiFunction<StepArrival, StepLand.Node, List<Way>> ways;
    private final BiFunction<StepArrival, double[], List<StepArrival>> befores;
    private final Function<StepArrival, List<StepArrival>> alike;
    private final BooleanSupplier over;
    private final KeptLines kept = new KeptLines();
    private final Map<List<Object>, Jump> jumps = new ConcurrentHashMap<List<Object>, Jump>();

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, BooleanSupplier over) {
        this(scenes, worlds, goals, at -> at.node, over);
    }

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, Function<StepArrival, StepLand.Node> places, BooleanSupplier over) {
        this(scenes, worlds, goals, places, (at, to) -> Collections.<Way>emptyList(), over);
    }

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, Function<StepArrival, StepLand.Node> places, BiFunction<StepArrival, StepLand.Node, List<Way>> ways,
            BooleanSupplier over) {
        this(scenes, worlds, goals, places, ways, (via, heading) -> Collections.singletonList(via.before), over);
    }

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, Function<StepArrival, StepLand.Node> places, BiFunction<StepArrival, StepLand.Node, List<Way>> ways,
            BiFunction<StepArrival, double[], List<StepArrival>> befores, BooleanSupplier over) {
        this(scenes, worlds, goals, places, ways, befores, via -> Collections.singletonList(via), over);
    }

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, Function<StepArrival, StepLand.Node> places, BiFunction<StepArrival, StepLand.Node, List<Way>> ways,
            BiFunction<StepArrival, double[], List<StepArrival>> befores, Function<StepArrival, List<StepArrival>> alike, BooleanSupplier over) {
        this.scenes = scenes;
        this.worlds = worlds;
        this.goals = goals;
        this.places = places;
        this.ways = ways;
        this.befores = befores;
        this.alike = alike;
        this.over = over;
        HeapFloor.eases(this);
    }

    @Override
    public void eases() {
        jumps.clear();
    }

    static StepBack on(StepBoard board) {
        Function<StepArrival, StepLand.Node> places = at -> at.node.stands() ? at.node : board.ground.under(at.player, board.worlds(at).at(at.tick));
        return new StepBack(board.scenes, at -> board.worlds(at), node -> node.stands() ? StepTrial.on(board.ground.goal(node), node) : StepAsks.goal(node), places,
                (via, to) -> ways(board, places.apply(board.start), places.apply(via), to, via), (via, heading) -> befores(board, places.apply(via), via, heading), via -> alike(board, places.apply(via), via), () -> board.task.over());
    }

    static List<StepArrival> alike(StepBoard board, StepLand.Node node, StepArrival via) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        synchronized (board) {
            for (StepArrival at : board.there(node)) {
                if (!at.guessed && at.before != null && at.worlds == via.worlds) {
                    out.add(at);
                }
            }
            for (StepMap.Step step : board.steps.into(node)) {
                double up = StepBounces.strength(StepLand.JUMP, node.height - step.from.height);
                if (step.from != node && step.doors.isEmpty() && up > SPRUNG && via.before != null && !board.there(step.from).isEmpty()) {
                    out.add(risen(via, up));
                }
                for (StepArrival at : step.from != node && step.from.slime && step.doors.isEmpty() && via.before != null ? board.there(step.from) : Collections.<StepArrival>emptyList()) {
                    double bounced = at.guessed || at.player.motionY <= SPRUNG ? 0.0 : StepBounces.strength(at.player.motionY, node.height - step.from.height);
                    if (bounced > SPRUNG) {
                        out.add(risen(via, bounced));
                    }
                }
            }
        }
        return out;
    }

    private static StepArrival risen(StepArrival via, double up) {
        FastPlayer player = via.player.copy();
        player.motionY = up;
        StepArrival out = new StepArrival(via.before, via.node, player, via.keys, via.yaws);
        out.worlds = via.worlds;
        return out;
    }

    static List<StepArrival> befores(StepBoard board, StepLand.Node node, StepArrival via, double[] heading) {
        List<StepArrival> found = new ArrayList<StepArrival>();
        synchronized (board) {
            for (StepMap.Step step : board.steps.into(node)) {
                if (step.from == node || !step.doors.isEmpty() || weak(step.from, node, via)) {
                    continue;
                }
                List<StepArrival> there = new ArrayList<StepArrival>();
                for (StepArrival at : board.there(step.from)) {
                    if (!at.guessed && at != via.before && toward(at, node, heading) >= (step.from.height - node.height >= STEERED ? 0.0 : TOWARD) && !spent(at, node, via)) {
                        there.add(at);
                    }
                }
                there.sort((a, b) -> step.from.slime ? Double.compare(along(b, heading), along(a, heading)) : Double.compare(room(b, node, heading), room(a, node, heading)));
                found.addAll(there.subList(0, Math.min(ROOMY, there.size())));
            }
        }
        Map<StepLand.Node, Double> best = new HashMap<StepLand.Node, Double>();
        for (StepArrival at : found) {
            best.merge(at.node, toward(at, node, heading), Math::max);
        }
        found.sort((a, b) -> Double.compare(best.get(b.node), best.get(a.node)));
        List<StepArrival> out = new ArrayList<StepArrival>();
        if (via.before != null && toward(via.before, node, heading) >= 0.0 && (via.before.node == null || !weak(via.before.node, node, via) && !spent(via.before, node, via))) {
            out.add(via.before);
        }
        for (StepArrival at : found) {
            if (out.size() < BEFORES) {
                out.add(at);
            }
        }
        return out;
    }

    private static boolean weak(StepLand.Node from, StepLand.Node node, StepArrival via) {
        return !from.slime && !gives(StepLand.JUMP, node.height - from.height, via) && !gives(StepFlight.falling(0.0), node.height - from.height, via);
    }

    private static boolean spent(StepArrival at, StepLand.Node node, StepArrival via) {
        double rise = node.height - at.node.height;
        return at.node.slime && !(at.player.motionY > 0.0 && gives(at.player.motionY, rise, via)) && !gives(StepLand.JUMP, rise, via);
    }

    private static boolean gives(double up, double rise, StepArrival via) {
        return Math.abs(StepBounces.strength(up, rise) - via.player.motionY) <= SOFTER;
    }

    private static double along(StepArrival at, double[] heading) {
        return at.player.motionX * heading[0] + at.player.motionZ * heading[1];
    }

    private static double room(StepArrival at, StepLand.Node node, double[] heading) {
        return (node.x - at.player.posX) * heading[0] + (node.z - at.player.posZ) * heading[1];
    }

    private static double toward(StepArrival at, StepLand.Node node, double[] heading) {
        double dx = node.x - at.player.posX;
        double dz = node.z - at.player.posZ;
        double far = Math.max(INSIDE, Math.hypot(dx, dz));
        return (dx * heading[0] + dz * heading[1]) / far;
    }

    static List<Way> ways(StepBoard board, StepLand.Node first, StepLand.Node at, StepLand.Node to) {
        return ways(board, first, at, to, null);
    }

    static List<Way> ways(StepBoard board, StepLand.Node first, StepLand.Node at, StepLand.Node to, StepArrival via) {
        List<Way> near = new ArrayList<Way>();
        List<Way> far = new ArrayList<Way>();
        List<Way> loops = new ArrayList<Way>();
        double[] heading = toward(at, to);
        List<Way> sides = new ArrayList<Way>();
        for (StepLand.Node before : behind(board, at, heading)) {
            List<StepArrival> there = starts(board, first, before, via);
            for (StepArrival from : there) {
                near.add(new Way(from, Collections.singletonList(at)));
            }
            for (StepLand.Node side : there.isEmpty() ? beside(board, before, at) : Collections.<StepLand.Node>emptyList()) {
                for (StepArrival from : starts(board, first, side, via)) {
                    sides.add(new Way(from, Arrays.asList(before, at), true));
                }
            }
            for (StepLand.Node run : behind(board, before, heading)) {
                for (StepArrival from : starts(board, first, run, via)) {
                    far.add(new Way(from, Arrays.asList(before, at)));
                }
                if (board.step(before, run) != null) {
                    for (StepArrival from : starts(board, first, before, via)) {
                        loops.add(new Way(from, Arrays.asList(run, before, at)));
                    }
                }
            }
        }
        if (via != null && via.player.onGround && at != null && at.stands()) {
            near.add(new Way(via, Collections.singletonList(at), false, true));
            for (StepLand.Node side : steppedTo(board, at)) {
                near.add(new Way(via, Arrays.asList(side, at), false, true));
            }
        }
        List<Way> out = new ArrayList<Way>();
        for (int i = 0; i < Math.max(Math.max(near.size(), sides.size()), Math.max(far.size(), loops.size())); i++) {
            for (List<Way> kind : Arrays.asList(near, sides, far, loops)) {
                if (i < kind.size()) {
                    out.add(kind.get(i));
                }
            }
        }
        return out;
    }

    private static List<StepLand.Node> steppedTo(StepBoard board, StepLand.Node at) {
        return stepsAside(board, at, at);
    }

    static List<StepLand.Node> stepsAside(StepBoard board, StepLand.Node at, StepLand.Node to) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        synchronized (board) {
            for (StepMap.Step step : board.steps.into(to)) {
                StepLand.Node side = step.from;
                boolean close = side != at && side.stands() && !side.slime && step.doors.isEmpty() && Math.abs(side.height - at.height) <= STEP_UP && Math.hypot(side.x - at.x, side.z - at.z) <= STEP_ALONG;
                if (close && !out.contains(side) && board.step(at, side) != null) {
                    out.add(side);
                }
            }
        }
        out.sort(Comparator.comparingDouble(side -> Math.hypot(side.x - to.x, side.z - to.z)));
        return out.subList(0, Math.min(STEPPED, out.size()));
    }

    private static double[] toward(StepLand.Node from, StepLand.Node to) {
        double dx = (to.region[0] + to.region[1] - from.region[0] - from.region[1]) / 2.0;
        double dz = (to.region[2] + to.region[3] - from.region[2] - from.region[3]) / 2.0;
        double far = Math.max(INSIDE, Math.hypot(dx, dz));
        return new double[]{dx / far, dz / far};
    }

    private static List<StepLand.Node> behind(StepBoard board, StepLand.Node at, double[] heading) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        List<StepMap.Step> into;
        synchronized (board) {
            into = new ArrayList<StepMap.Step>(board.steps.into(at));
        }
        into.removeIf(step -> step.from == at || !step.from.stands() || !step.doors.isEmpty() || along(step.from, at, heading) < BEHIND);
        Set<StepLand.Node> reached = new HashSet<StepLand.Node>();
        synchronized (board) {
            into.stream().filter(step -> !board.there(step.from).isEmpty()).forEach(step -> reached.add(step.from));
        }
        into.sort((a, b) -> at.slime && reached.contains(a.from) != reached.contains(b.from) ? (reached.contains(a.from) ? -1 : 1) : near(a.from, at) != near(b.from, at) ? (near(a.from, at) ? -1 : 1) : Double.compare(along(b.from, at, heading), along(a.from, at, heading)));
        for (StepMap.Step step : into) {
            if (out.size() < WAYS && !out.contains(step.from)) {
                out.add(step.from);
            }
        }
        return out;
    }

    private static List<StepLand.Node> beside(StepBoard board, StepLand.Node at, StepLand.Node ahead) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        List<StepMap.Step> into;
        synchronized (board) {
            into = new ArrayList<StepMap.Step>(board.steps.into(at));
        }
        for (StepMap.Step step : into) {
            if (step.from != at && step.from != ahead && step.from.stands() && step.doors.isEmpty() && out.size() < WAYS && !out.contains(step.from)) {
                out.add(step.from);
            }
        }
        return out;
    }

    private static boolean near(StepLand.Node from, StepLand.Node to) {
        return Math.abs(from.height - to.height) <= NEAR_UP && Math.hypot(from.x - to.x, from.z - to.z) <= NEAR_ALONG;
    }

    private static double along(StepLand.Node from, StepLand.Node to, double[] heading) {
        double[] way = toward(from, to);
        return way[0] * heading[0] + way[1] * heading[1];
    }

    static List<StepArrival> starts(StepBoard board, StepLand.Node first, StepLand.Node node, StepArrival via) {
        synchronized (board) {
            List<StepArrival> there = board.there(node);
            List<StepArrival> out = new ArrayList<StepArrival>();
            if (first == node && board.start.player.onGround) {
                out.add(board.start);
            }
            for (StepArrival own = via == null ? null : via.before; own != null && out.isEmpty(); own = own.before) {
                if (own.node == node && own.player.onGround && (!own.guessed || via.guessed) && own != board.start) {
                    out.add(own);
                }
            }
            for (StepArrival at : there) {
                if (out.size() < STARTS && at.player.onGround && !at.guessed && !out.contains(at)) {
                    out.add(at);
                }
            }
            return out;
        }
    }

    static boolean asks(StepArrival via, StepLand.Node to) {
        return (via.node.stands() || via.before == null) && via.player.onGround && (to.stands() || to.hangs());
    }

    private StepLand.Node place(StepArrival via) {
        StepLand.Node out = places.apply(via);
        return out != null && out.stands() ? out : null;
    }

    Answer lands(StepBoard board, StepArrival via, StepMap.Step step, long nanos) {
        try (RouteTimes.Span span = RouteTimes.span("solves a jump with the jumps before it")) {
            return lands(via, step.to, board.ends(step) ? StepTrial.on(board.task.goal, step.to) : goals.apply(step.to), nanos);
        }
    }

    HopGoal goal(StepBoard board, StepMap.Step step) {
        return board.ends(step) ? StepTrial.on(board.task.goal, step.to) : goals.apply(step.to);
    }

    Answer along(StepBoard board, Way way, StepMap.Step step) {
        HopGoal goal = goal(board, step);
        return new Answer(way.landsFirst ? landedFirst(way, step.to, goal) : flown(way.from, way.over, step.to, goal, false), way.over.size(), 0.0);
    }

    void shows(StepArrival via, StepLand.Node to, FastPlayer takeoff) {
        Jump jump = jump(via, to);
        synchronized (jump) {
            jump.shown.add(takeoff.copy());
        }
    }

    Answer lands(StepArrival via, StepLand.Node to, HopGoal goal, long nanos) {
        if (!asks(via, to) || place(via) == null) {
            return new Answer(Collections.<StepArrival>emptyList(), 0, Double.POSITIVE_INFINITY);
        }
        StepClock clock = StepClock.after(nanos);
        BooleanSupplier ends = () -> clock.over() || over.getAsBoolean();
        Jump jump = jump(via, to);
        Answer sprung = sprung(via, to, goal);
        if (sprung.lands()) {
            return sprung;
        }
        Round round;
        synchronized (jump) {
            round = jump.rounds.computeIfAbsent(via, k -> new Round());
        }
        boolean first;
        synchronized (jump) {
            first = jump.calls++ % 2 == 0;
        }
        looks(jump, round, via, to);
        StepClock flies = StepClock.after(WAY_TURN_NANOS);
        while (first && !flies.over() && !over.getAsBoolean()) {
            Way way;
            boolean quick;
            synchronized (jump) {
                quick = !jump.quick.isEmpty();
                way = quick ? jump.quick.remove(0) : jump.ways.isEmpty() || jump.flown > WAY_NANOS ? null : jump.ways.remove(0);
            }
            if (way == null) {
                break;
            }
            long began = StepClock.nanos();
            List<StepArrival> out = way.landsFirst ? landedFirst(way, to, goal) : way.onOwnFloor ? runsUp(way, to, goal) : flown(way.from, way.over, to, goal, quick);
            synchronized (jump) {
                jump.flown += quick ? 0L : StepClock.nanos() - began;
            }
            if (!out.isEmpty()) {
                return new Answer(out, way.over.size(), 0.0);
            }
        }
        while (!ends.getAsBoolean()) {
            List<End> known;
            int back;
            int turn;
            int landed;
            int asked;
            synchronized (jump) {
                if (round.back > DEEPEST && round.first + round.used < jump.ends.size()) {
                    round.first += round.used;
                    round.back = 0;
                    round.turn = 0;
                }
                if (round.back == 0 && round.turn == 0) {
                    round.used = jump.ends.size() - round.first;
                }
                known = new ArrayList<End>(jump.ends.subList(round.first, round.first + round.used));
                back = round.back;
                turn = round.turn;
                landed = jump.landed;
                asked = jump.asked;
            }
            if (known.isEmpty() || back > DEEPEST) {
                int chain = 0;
                synchronized (jump) {
                    if ((back > DEEPEST || asked >= TAKEOFFS) && round.chained < CHAINS && (round.chained > 0 || jump.chained < CHAINED)) {
                        jump.chained += round.chained == 0 ? 1 : 0;
                        chain = ++round.chained;
                    }
                }
                if (chain > 0) {
                    List<StepArrival> hops = hops(via, chain);
                    List<StepLand.Node> over = new ArrayList<StepLand.Node>();
                    if (hops != null) {
                        hops.forEach(hop -> over.add(hop.node));
                    }
                    List<StepArrival> out = hops == null ? Collections.<StepArrival>emptyList() : chained(hops.get(0).before, over, to, goal, HopChain.ROUNDS);
                    if (!out.isEmpty()) {
                        return new Answer(out, chain, 0.0);
                    }
                    continue;
                }
                if (!known.isEmpty() && longer(jump, round)) {
                    continue;
                }
                if (!known.isEmpty() && landed >= ENDS || !flies(jump, via, to, goal, ends)) {
                    break;
                }
                continue;
            }
            List<StepArrival> hops = hops(via, back);
            List<List<HopLine>> tails = hops == null ? Collections.<List<HopLine>>emptyList() : tails(round, via, back, known, ends);
            if (tails == null || ends.getAsBoolean()) {
                break;
            }
            synchronized (jump) {
                if (round.back != back || round.turn != turn) {
                    continue;
                }
                if (turn >= tails.size() * known.size() * LATER.length) {
                    round.back = hops == null ? DEEPEST + 1 : back + 1;
                    round.turn = 0;
                    continue;
                }
                round.turn++;
            }
            List<HopLine> tail = tails.get(turn / LATER.length / known.size());
            HopLine whole = joined(hops, tail, known.get(turn / LATER.length % known.size()).line, ends);
            if (whole == null) {
                synchronized (jump) {
                    if (round.back == back && round.turn == turn + 1 && !ends.getAsBoolean()) {
                        round.turn = (turn / LATER.length + 1) * LATER.length;
                    }
                }
                continue;
            }
            List<StepArrival> out = solves(via, hops, tail, to, goal, whole, whole.ticks() + LATER[turn % LATER.length], ends);
            synchronized (jump) {
                round.miss = Math.min(round.miss, whole.miss());
                if (out.isEmpty() && ends.getAsBoolean() && round.back == back && round.cut < back * TURNS_PER_BACK + turn) {
                    round.cut = back * TURNS_PER_BACK + turn;
                    round.turn = Math.min(round.turn, turn);
                }
            }
            if (!out.isEmpty()) {
                return new Answer(out, back, 0.0);
            }
        }
        boolean spent;
        synchronized (jump) {
            round.spent |= !ends.getAsBoolean();
            spent = round.spent;
        }
        if (spent) {
            round.runs.forgets();
            round.jumps.forgets();
        }
        return new Answer(Collections.<StepArrival>emptyList(), Math.min(round.back, DEEPEST), round.miss);
    }

    private List<StepArrival> runsUp(Way way, StepLand.Node to, HopGoal goal) {
        boolean steps = way.over.size() > 1;
        return chained(way.from, way.over, to, goal, steps ? STEPPED_ROUNDS : WAY_ROUNDS, steps ? STEPPED_NANOS : OWN_FLOOR_NANOS);
    }

    HopGoal goal(StepLand.Node node) {
        return goals.apply(node);
    }

    private void looks(Jump jump, Round round, StepArrival via, StepLand.Node to) {
        synchronized (jump) {
            if (round.looked) {
                return;
            }
            round.looked = true;
        }
        List<Way> found = ways.apply(via, to);
        synchronized (jump) {
            for (Way way : found) {
                if (way.onOwnFloor) {
                    boolean asks = way.over.size() == 1 || jump.stepped < MOST_STEPPED;
                    if (asks && jump.waysKnown.add(way.key())) {
                        jump.stepped += way.over.size() - 1;
                        jump.quick.add(way);
                    }
                } else if (jump.waysKnown.size() < MOST_WAYS && jump.waysKnown.add(way.key())) {
                    jump.ways.add(way);
                    jump.fresh.add(way);
                    if (way.over.size() == 1) {
                        jump.quick.add(way);
                    }
                }
            }
        }
    }

    List<StepArrival> around(StepArrival via, StepLand.Node to, HopGoal goal) {
        if (!asks(via, to) || place(via) == null) {
            return Collections.<StepArrival>emptyList();
        }
        Jump jump = jump(via, to);
        Round round;
        synchronized (jump) {
            round = jump.rounds.computeIfAbsent(via, k -> new Round());
        }
        looks(jump, round, via, to);
        StepClock all = StepClock.after(AROUND_NANOS);
        while (!over.getAsBoolean() && !all.over()) {
            Way way;
            boolean again;
            synchronized (jump) {
                again = jump.fresh.isEmpty();
                List<Way> from = again ? jump.late : jump.fresh;
                way = from.isEmpty() ? null : from.remove(0);
            }
            if (way == null) {
                break;
            }
            StepClock clock = StepClock.after(again ? LATE_NANOS : QUICK_NANOS);
            List<StepArrival> out = way.landsFirst ? landedFirst(way, to, goal) : chained(way.from, way.over, to, goal, WAY_ROUNDS, clock::over);
            if (!out.isEmpty()) {
                return out;
            }
            if (!again && !way.landsFirst && clock.over()) {
                synchronized (jump) {
                    jump.late.add(way);
                }
            }
        }
        return Collections.<StepArrival>emptyList();
    }

    Answer follows(StepBoard board, StepArrival via, StepMap.Step step, long nanos) {
        if (!asks(via, step.to) || place(via) == null) {
            return new Answer(Collections.<StepArrival>emptyList(), 0, Double.POSITIVE_INFINITY);
        }
        Jump jump = jump(via, step.to);
        StepArrival kept;
        synchronized (jump) {
            if (jump.busy) {
                return new Answer(Collections.<StepArrival>emptyList(), 0, Double.POSITIVE_INFINITY);
            }
            Round round = jump.kept == null ? null : jump.rounds.get(jump.kept);
            if (jump.kept == null || round != null && round.spent || jump.kept.before == null && via.before != null || jump.kept.guessed && !via.guessed) {
                jump.kept = via;
            }
            kept = jump.kept;
            jump.busy = true;
        }
        try {
            return lands(board, kept, step, nanos);
        } finally {
            synchronized (jump) {
                jump.busy = false;
            }
        }
    }

    private List<StepArrival> landedFirst(Way way, StepLand.Node to, HopGoal goal) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepLand.Node run = way.over.get(0);
        StepWorlds world = worlds.apply(way.from);
        Ask ask = new Ask(world, way.from.tick, way.from.player.copy(), goals.apply(run), SIDE_NANOS);
        ask.run(over);
        if (ask.got[0] == null || ((int[]) ask.got[0]).length == 0) {
            return out;
        }
        int[] keys = (int[]) ask.got[0];
        float[] yaws = (float[]) ask.got[1];
        FastPlayer[] states = ModelReplay.states(world.from(way.from.tick), 0, way.from.player.copy(), keys, yaws);
        StepArrival landing = new StepArrival(way.from, run, states[keys.length], keys, yaws);
        List<StepArrival> rest = flown(landing, way.over.subList(1, way.over.size()), to, goal, false);
        if (rest.isEmpty()) {
            return out;
        }
        out.add(landing);
        out.addAll(rest);
        return out;
    }

    Answer sprung(StepArrival via, StepLand.Node to, HopGoal goal) {
        return sprung(via, to, goal, 0.0);
    }

    boolean offers(StepArrival via, StepLand.Node to, double least) {
        boolean bounces = asks(via, to) && via.before != null && place(via) != null && place(via).slime && via.player.motionY > SPRUNG;
        return bounces && strongest(jump(via, to), via, new HashSet<Long>(), least) != null;
    }

    int vain(StepArrival via, StepLand.Node to) {
        Jump jump = jump(via, to);
        synchronized (jump) {
            return jump.vain;
        }
    }

    Answer sprungSoon(StepArrival via, StepLand.Node to, HopGoal goal) {
        return sprung(via, to, goal, 0.0, true);
    }

    int sampled(StepArrival via, StepLand.Node to) {
        Jump jump = jump(via, to);
        synchronized (jump) {
            Sprung had = jump.sprung.get(strength(via));
            return had == null ? 0 : had.next;
        }
    }

    Answer sprung(StepArrival via, StepLand.Node to, HopGoal goal, double least) {
        return sprung(via, to, goal, least, false);
    }

    private Answer sprung(StepArrival via, StepLand.Node to, HopGoal goal, double least, boolean soon) {
        boolean bounces = asks(via, to) && via.before != null && place(via) != null && place(via).slime && via.player.motionY > SPRUNG;
        List<StepArrival> out = Collections.<StepArrival>emptyList();
        List<StepArrival> reached = new ArrayList<StepArrival>();
        Jump jump = bounces ? jump(via, to) : null;
        bounces = bounces && !alone(jump, via, goal);
        Set<Long> seen = new HashSet<Long>();
        StepClock until = StepClock.after(SPRUNG_CALL_NANOS);
        for (StepArrival from = bounces ? strongest(jump, via, seen, least) : null; from != null && out.isEmpty(); from = strongest(jump, via, seen, least)) {
            Sprung sprung;
            synchronized (jump) {
                sprung = jump.sprung.computeIfAbsent(strength(from), k -> new Sprung());
            }
            int had = sprung.next + sprung.asked.size();
            out = sprung(jump, sprung, from, to, goal, reached, least > 0.0 ? SPRUNG_SHORT_NANOS : SPRUNG_ASKS_NANOS, soon);
            if (sprung.next + sprung.asked.size() > had && (least <= 0.0 || until.over())) {
                break;
            }
        }
        if (jump != null && out.isEmpty() && !soon) {
            synchronized (jump) {
                jump.vain++;
            }
        }
        return new Answer(out, reached, out.isEmpty() ? 0 : 1, out.isEmpty() ? Double.POSITIVE_INFINITY : 0.0);
    }

    private boolean alone(Jump jump, StepArrival via, HopGoal goal) {
        synchronized (jump) {
            Boolean had = jump.alone.get(via);
            if (had != null) {
                return had;
            }
        }
        Ask ask = new Ask(worlds.apply(via), via.tick, via.player.copy(), goal, LOOK_NANOS);
        ask.run(over);
        boolean lands = ask.got[0] != null && ((int[]) ask.got[0]).length > 0;
        synchronized (jump) {
            jump.alone.put(via, lands);
        }
        return lands;
    }

    int weighs(StepArrival via, StepLand.Node to, HopGoal goal, StepFall fall, double speed, int most, int enough, long nanos) {
        StepWorlds world = worlds.apply(via);
        List<FastPlayer> all = lands(via, to, speed, Movement189.on(world.at(via.tick)));
        int good = all.isEmpty() ? enough : 0;
        if (fall != null) {
            all.removeIf(at -> !fall.gives(at));
        }
        Collections.shuffle(all, new Random(all.size()));
        for (int i = 0; i < Math.min(most, all.size()) && good < enough && !over.getAsBoolean(); i++) {
            Ask ask = new Ask(world, via.tick, all.get(i), goal, nanos);
            ask.run(over);
            good += ask.got[0] != null && ((int[]) ask.got[0]).length > 0 ? 1 : 0;
        }
        return over.getAsBoolean() ? enough : good;
    }

    private static List<FastPlayer> lands(StepArrival via, StepLand.Node to, double speed, Movement189 model) {
        double[] r = via.node.region;
        List<FastPlayer> out = new ArrayList<FastPlayer>();
        for (double[] rect : via.node.rects) {
            double west = Math.max(r[0], rect[0]);
            double north = Math.max(r[2], rect[2]);
            double wide = Math.min(r[1], rect[1]) - west;
            double deep = Math.min(r[3], rect[3]) - north;
            int across = wide <= 0.0 || deep <= 0.0 ? 0 : Math.min(MOST_CELLS, (int) Math.ceil(wide / CELL));
            int along = Math.min(MOST_CELLS, (int) Math.ceil(deep / CELL));
            for (int i = 0; i < across * along; i++) {
                double x = west + wide * (i % across + 0.5) / across;
                double z = north + deep * (i / across + 0.5) / along;
                double toward = Math.atan2(Math.max(to.region[2], Math.min(to.region[3], z)) - z, Math.max(to.region[0], Math.min(to.region[1], x)) - x);
                for (double turn : WEIGHED_TURNS) {
                    FastPlayer p = via.player.copy();
                    model.setPosition(p, x, p.posY, z);
                    fresh(p, speed * Math.cos(toward + Math.toRadians(turn)), speed * Math.sin(toward + Math.toRadians(turn)));
                    if (model.free(p)) {
                        out.add(p);
                    }
                }
            }
        }
        return out;
    }

    boolean barren(StepArrival via, StepLand.Node to) {
        Jump jump = jump(via, to);
        synchronized (jump) {
            return barren(jump, via);
        }
    }

    private static boolean barren(Jump jump, StepArrival at) {
        return jump.sprung.entrySet().stream().anyMatch(known -> known.getValue().barren && known.getKey() >= strength(at));
    }

    int strengths(StepArrival via, StepLand.Node to) {
        Jump jump = jump(via, to);
        synchronized (jump) {
            return jump.sprung.size();
        }
    }

    boolean unmet(StepArrival via, StepLand.Node to) {
        Jump jump = jump(via, to);
        synchronized (jump) {
            Sprung had = jump.sprung.get(strength(via));
            return had != null && !had.good.isEmpty() && had.spent > SPRUNG_JUMP_NANOS;
        }
    }

    private static long strength(StepArrival at) {
        return Math.round(at.player.motionY / SPRUNG_STEP);
    }

    private StepArrival strongest(Jump jump, StepArrival via, Set<Long> seen, double least) {
        StepArrival best = null;
        long turns = Long.MAX_VALUE;
        List<StepArrival> all = new ArrayList<StepArrival>(alike.apply(via));
        all.add(via);
        for (StepArrival at : all) {
            if (at.player.motionY <= SPRUNG || at.player.motionY < least || seen.contains(strength(at))) {
                continue;
            }
            synchronized (jump) {
                if (barren(jump, at)) {
                    continue;
                }
                Sprung had = jump.sprung.get(strength(at));
                long spent = 0L;
                for (Sprung other : jump.sprung.values()) {
                    spent += other.spent;
                }
                long turn = had == null ? 0L : had.spent / SPRUNG_TURNS_NANOS;
                boolean sooner = turn < turns || turn == turns && (best == null || (least > 0.0 ? at.player.motionY < best.player.motionY : at.player.motionY > best.player.motionY));
                if (sooner && spent <= SPRUNG_ALL_NANOS && (had == null || (!had.busy && had.spent <= SPRUNG_JUMP_NANOS))) {
                    best = at;
                    turns = turn;
                }
            }
        }
        if (best != null) {
            seen.add(strength(best));
        }
        return best;
    }

    private List<StepArrival> sprung(Jump jump, Sprung sprung, StepArrival via, StepLand.Node to, HopGoal goal, List<StepArrival> reached, long asks, boolean soon) {
        synchronized (jump) {
            if (sprung.busy || sprung.spent > SPRUNG_NANOS || soon && sprung.quick) {
                return Collections.<StepArrival>emptyList();
            }
            sprung.busy = true;
            sprung.quick |= soon;
        }
        long began = StepClock.nanos();
        try (RouteTimes.Span span = RouteTimes.span("finds the landings on a slime that reach the next block")) {
            return sprung(sprung, via, to, goal, StepClock.after(soon ? SPRUNG_SOON_NANOS : SPRUNG_TURN_NANOS), reached, asks, soon);
        } finally {
            synchronized (jump) {
                sprung.busy = false;
                sprung.spent += StepClock.nanos() - began;
            }
        }
    }

    private List<StepArrival> sprung(Sprung sprung, StepArrival via, StepLand.Node to, HopGoal goal, StepClock until, List<StepArrival> reached, long asks, boolean soon) {
        StepLand.Node slime = place(via);
        List<StepArrival> out = Collections.<StepArrival>emptyList();
        boolean early = true;
        while (early && out.isEmpty()) {
            early = samples(sprung, via, slime, to, goal, until);
            if (!early && (sprung.next < sprung.tries.size() || sprung.good.size() < SPRUNG_FEW)) {
                return out;
            }
            out = bouncedFrom(sprung, via, slime, to, goal, reached, early ? Math.min(asks, SPRUNG_EARLY_NANOS) : asks, early);
            early &= !soon;
        }
        return out;
    }

    private boolean samples(Sprung sprung, StepArrival via, StepLand.Node slime, StepLand.Node to, HopGoal goal, StepClock until) {
        StepWorlds world = worlds.apply(via);
        while (!until.over() && !over.getAsBoolean()) {
            if (sprung.next == sprung.tries.size()) {
                double[] aside = sprung.speeds == 1 && !sprung.wide && !sprung.wider ? aside(via, slime, to) : new double[0];
                if (aside.length > 0) {
                    sprung.wide = true;
                    sprung.tries.addAll(bounces(via, slime, to, SPRUNG_SPEEDS[0], aside, Integer.MAX_VALUE));
                    continue;
                }
                if (sprung.speeds < SPRUNG_SPEEDS.length && sprung.good.size() < SPRUNG_GOOD) {
                    sprung.batch = sprung.tries.size();
                    sprung.tries.addAll(bounces(via, slime, to, SPRUNG_SPEEDS[sprung.speeds++], SPRUNG_TURNS, Integer.MAX_VALUE));
                    continue;
                }
                if (sprung.wider && sprung.slower == SPRUNG_SLOWER.length && !sprung.soon) {
                    sprung.soon = true;
                    return true;
                }
                if (sprung.wider && sprung.slower == SPRUNG_SLOWER.length && !sprung.wide) {
                    sprung.wide = true;
                    sprung.narrow = sprung.good.size();
                    sprung.tries.addAll(bounces(via, slime, to, SPRUNG_SPEEDS[0], SPRUNG_WIDE, WIDE_SPOTS));
                    continue;
                }
                if (sprung.wider && sprung.wide && sprung.again < SPRUNG_SLOWER.length) {
                    sprung.tries.addAll(slower(via, sprung.good.subList(sprung.narrow, sprung.good.size()), SPRUNG_SLOWER[sprung.again++]));
                    continue;
                }
                if (sprung.slower == SPRUNG_SLOWER.length || sprung.good.isEmpty()) {
                    sprung.barren = sprung.good.isEmpty();
                    break;
                }
                sprung.tries.addAll(slower(via, sprung.good, SPRUNG_SLOWER[sprung.slower++]));
                continue;
            }
            boolean blind = sprung.good.isEmpty() && (sprung.next - sprung.batch) * SPRUNG_TURNS.length >= SPRUNG_BLIND * (sprung.tries.size() - sprung.batch);
            if (sprung.slower == 0 && !sprung.wide && !sprung.wider && (blind || sprung.good.size() >= SPRUNG_GOOD)) {
                while (sprung.tries.size() > sprung.next) {
                    sprung.tries.remove(sprung.tries.size() - 1);
                }
                sprung.wider = sprung.speeds == 1 && sprung.good.size() * 4 >= sprung.next * 3;
                continue;
            }
            FastPlayer from = sprung.tries.get(sprung.next++);
            Ask ask = new Ask(world, via.tick, from, goal, LOOK_NANOS);
            ask.run(over);
            if (ask.got[0] != null && ((int[]) ask.got[0]).length > 0) {
                sprung.good.add(new double[]{from.posX, from.posZ, from.motionX, from.motionZ});
            }
        }
        return false;
    }

    private List<StepArrival> bouncedFrom(Sprung sprung, StepArrival via, StepLand.Node slime, StepLand.Node to, HopGoal goal, List<StepArrival> reached, long asks, boolean early) {
        Set<StepArrival> had = early ? sprung.early : sprung.asked;
        HopGoal onto = onto(slime, sprung.good, via.player.motionY - SOFTER);
        double east = 0.0;
        double south = 0.0;
        for (double[] at : sprung.good) {
            east += at[2];
            south += at[3];
        }
        double speed = Math.max(INSIDE, Math.hypot(east, south));
        StepClock asked = StepClock.after(asks);
        for (StepArrival start : befores.apply(via, new double[]{east / speed, south / speed})) {
            if (asked.over() || over.getAsBoolean()) {
                return Collections.<StepArrival>emptyList();
            }
            if (start == null || !had.add(start)) {
                continue;
            }
            List<StepArrival> out = bounced(start, slime, onto, to, goal, reached, early, SPRUNG_END_NANOS, 0);
            if (!out.isEmpty()) {
                sprung.asked.add(start);
                return out;
            }
        }
        return Collections.<StepArrival>emptyList();
    }

    private static double[] aside(StepArrival via, StepLand.Node slime, StepLand.Node to) {
        if (Math.hypot(via.player.motionX, via.player.motionZ) < INSIDE) {
            return new double[0];
        }
        double off = Math.toDegrees(Math.atan2(via.player.motionZ, via.player.motionX) - Math.atan2(to.z - slime.z, to.x - slime.x));
        off = off > 180.0 ? off - 360.0 : off <= -180.0 ? off + 360.0 : off;
        List<Double> out = new ArrayList<Double>();
        for (double turn : SPRUNG_WIDE) {
            if (turn * off > 0.0 && Math.abs(off) > OFF_LINE && Math.abs(turn) <= Math.abs(off) + OFF_MORE) {
                out.add(turn);
            }
        }
        return out.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private List<FastPlayer> bounces(StepArrival via, StepLand.Node slime, StepLand.Node to, double speed, double[] turns, int most) {
        List<double[]> spots = spots(slime, to);
        spots.sort((a, b) -> Double.compare(Math.hypot(a[0] - to.x, a[1] - to.z), Math.hypot(b[0] - to.x, b[1] - to.z)));
        while (spots.size() > most) {
            spots.remove(spots.size() - 1);
        }
        double toward = Math.atan2(to.z - slime.z, to.x - slime.x);
        Movement189 model = Movement189.on(worlds.apply(via).at(via.tick));
        List<FastPlayer> out = new ArrayList<FastPlayer>();
        for (double turn : turns) {
            double angle = toward + Math.toRadians(turn);
            for (double[] spot : spots) {
                FastPlayer p = via.player.copy();
                model.setPosition(p, spot[0], p.posY, spot[1]);
                fresh(p, speed * Math.cos(angle), speed * Math.sin(angle));
                if (model.free(p)) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    static List<double[]> spots(StepLand.Node slime, StepLand.Node to) {
        double[] r = slime.region;
        List<double[]> out = new ArrayList<double[]>();
        for (double[] rect : slime.rects) {
            double west = Math.max(r[0], rect[0]);
            double north = Math.max(r[2], rect[2]);
            double wide = Math.min(r[1], rect[1]) - west;
            double deep = Math.min(r[3], rect[3]) - north;
            int across = wide <= 0.0 || deep <= 0.0 ? 0 : Math.max(1, Math.min(MOST_CELLS, (int) Math.round(wide / CELL)));
            int along = Math.max(1, Math.min(MOST_CELLS, (int) Math.round(deep / CELL)));
            for (int i = 0; i < across * along; i++) {
                out.add(new double[]{west + wide * (i / along + 0.5) / across, north + deep * (i % along + 0.5) / along});
            }
            if (across > 0) {
                double edge = Math.min(SPOT_EDGE, Math.min(wide, deep) / 2.0);
                out.add(new double[]{Math.max(west + edge, Math.min(west + wide - edge, to.x)), Math.max(north + edge, Math.min(north + deep - edge, to.z))});
            }
        }
        return out;
    }

    private List<FastPlayer> slower(StepArrival via, List<double[]> good, double speed) {
        Movement189 model = Movement189.on(worlds.apply(via).at(via.tick));
        List<FastPlayer> out = new ArrayList<FastPlayer>();
        List<double[]> first = new ArrayList<double[]>();
        for (double[] at : new ArrayList<double[]>(good)) {
            double had = Math.hypot(at[2], at[3]);
            if (had <= SPRUNG_SPEEDS[0] + INSIDE && had >= SPRUNG_SPEEDS[0] - INSIDE) {
                first.add(at);
            }
        }
        int step = Math.max(1, (first.size() + SPRUNG_GOOD - 1) / SPRUNG_GOOD);
        for (int i = 0; i < first.size(); i += step) {
            double[] at = first.get(i);
            double had = Math.hypot(at[2], at[3]);
            FastPlayer p = via.player.copy();
            model.setPosition(p, at[0], p.posY, at[1]);
            out.add(fresh(p, at[2] * speed / had, at[3] * speed / had));
        }
        return out;
    }

    private static HopGoal onto(StepLand.Node slime, List<double[]> good, double rising) {
        double[] r = slime.region;
        double[] box = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        double east = 0.0;
        double south = 0.0;
        for (double[] at : good) {
            box[0] = Math.min(box[0], at[0]);
            box[1] = Math.max(box[1], at[0]);
            box[2] = Math.min(box[2], at[1]);
            box[3] = Math.max(box[3], at[1]);
            east += at[2];
            south += at[3];
        }
        HopGoal out = HopGoal.stand(Math.max(r[0], box[0] - CELL / 2.0), Math.min(r[1], box[1] + CELL / 2.0), Math.max(r[2], box[2] - CELL / 2.0), Math.min(r[3], box[3] + CELL / 2.0), slime.height);
        return out.rising(rising).carrying(HopCarry.around(SPRUNG_FARS, good.toArray(new double[0][]), east > 0.0, south > 0.0, SPRUNG_SPARE));
    }

    private List<StepArrival> bounced(StepArrival start, StepLand.Node slime, HopGoal onto, StepLand.Node to, HopGoal goal, List<StepArrival> reached, boolean early, long last, int slimesBack) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepWorlds world = worlds.apply(start);
        Ask first = new Ask(world, start.tick, start.player.copy(), onto, early ? SPRUNG_EARLY_ASK_NANOS : SPRUNG_ASK_NANOS);
        first.run(over);
        List<StepArrival> legs = new ArrayList<StepArrival>();
        if (first.got[0] == null || ((int[]) first.got[0]).length == 0) {
            legs.addAll(early ? Collections.<StepArrival>emptyList() : hopped(start, slime, onto));
            if (legs.isEmpty() && slimesBack < SLIMES_BACK) {
                legs.addAll(faster(start, slime, onto, slimesBack + 1, early));
            }
        } else {
            int[] keys = (int[]) first.got[0];
            float[] yaws = (float[]) first.got[1];
            legs.add(new StepArrival(start, slime, ModelReplay.states(world.from(start.tick), 0, start.player.copy(), keys, yaws)[keys.length], keys, yaws));
        }
        if (legs.isEmpty()) {
            return out;
        }
        StepArrival landing = legs.get(legs.size() - 1);
        Ask second = new Ask(world, landing.tick, landing.player.copy(), goal, last);
        second.run(over);
        if (second.got[0] == null || ((int[]) second.got[0]).length == 0) {
            reached.addAll(legs);
            return out;
        }
        int[] more = (int[]) second.got[0];
        float[] turns = (float[]) second.got[1];
        out.addAll(legs);
        out.add(new StepArrival(landing, to, ModelReplay.states(world.from(landing.tick), 0, landing.player.copy(), more, turns)[more.length], more, turns));
        return out;
    }

    private List<StepArrival> faster(StepArrival start, StepLand.Node slime, HopGoal onto, int slimesBack, boolean early) {
        StepLand.Node at = place(start);
        double pace = Math.hypot(start.player.motionX, start.player.motionZ);
        if (at == null || !at.slime || at == slime || start.before == null || start.player.motionY <= SPRUNG || pace < INSIDE) {
            return Collections.<StepArrival>emptyList();
        }
        double own = Math.atan2(start.player.motionZ, start.player.motionX);
        double off = Math.atan2(slime.z - start.player.posZ, slime.x - start.player.posX) - own;
        off = off > Math.PI ? off - 2.0 * Math.PI : off <= -Math.PI ? off + 2.0 * Math.PI : off;
        double speed = Math.max(pace, SPRUNG_SPEEDS[0]);
        double[] r = at.region;
        for (double share : TOWARDS) {
            double east = speed * Math.cos(own + share * off);
            double south = speed * Math.sin(own + share * off);
            double least = furthestBack(start, onto, r, east, south);
            if (Double.isNaN(least)) {
                continue;
            }
            boolean along = Math.abs(east) > Math.abs(south);
            double turned = along ? south : east;
            double more = turned + (turned < 0.0 ? -SIDEWAYS : SIDEWAYS);
            double[] ends = along ? new double[]{start.player.posX + least * east, east > 0.0 ? r[1] : r[0]} : new double[]{start.player.posZ + least * south, south > 0.0 ? r[3] : r[2]};
            List<double[]> takeoffs = new ArrayList<double[]>();
            for (double end : ends) {
                for (double across : along ? new double[]{r[2], r[3]} : new double[]{r[0], r[1]}) {
                    takeoffs.add(along ? new double[]{end, across, east, turned} : new double[]{across, end, turned, south});
                    takeoffs.add(along ? new double[]{end, across, east, more} : new double[]{across, end, more, south});
                }
            }
            HopGoal quicker = onto(at, takeoffs, start.player.motionY - SOFTER);
            for (StepArrival before : befores.apply(start, new double[]{start.player.motionX / pace, start.player.motionZ / pace})) {
                if (before == null || over.getAsBoolean()) {
                    continue;
                }
                List<StepArrival> out = bounced(before, at, quicker, slime, onto, new ArrayList<StepArrival>(), early, SPRUNG_EARLY_ASK_NANOS, slimesBack);
                if (!out.isEmpty()) {
                    return out;
                }
            }
            return Collections.<StepArrival>emptyList();
        }
        return Collections.<StepArrival>emptyList();
    }

    private double furthestBack(StepArrival start, HopGoal onto, double[] r, double east, double south) {
        StepWorlds world = worlds.apply(start);
        Movement189 model = Movement189.on(world.at(start.tick));
        double room = Double.POSITIVE_INFINITY;
        room = east > INSIDE ? Math.min(room, (r[1] - start.player.posX) / east) : east < -INSIDE ? Math.min(room, (r[0] - start.player.posX) / east) : room;
        room = south > INSIDE ? Math.min(room, (r[3] - start.player.posZ) / south) : south < -INSIDE ? Math.min(room, (r[2] - start.player.posZ) / south) : room;
        double least = Double.NaN;
        double low = 0.0;
        double high = room;
        for (int step = 0; step < FURTHER_STEPS && room > 0.0 && room < Double.POSITIVE_INFINITY && !over.getAsBoolean(); step++) {
            double far = step == 0 ? high : (low + high) / 2.0;
            FastPlayer p = start.player.copy();
            model.setPosition(p, start.player.posX + far * east, p.posY, start.player.posZ + far * south);
            Ask ask = new Ask(world, start.tick, fresh(p, east, south), onto, SPRUNG_EARLY_ASK_NANOS);
            ask.run(over);
            if (model.free(p) && ask.got[0] != null && ((int[]) ask.got[0]).length > 0) {
                least = far;
                high = far;
            } else if (step == 0) {
                break;
            } else {
                low = far;
            }
        }
        return least;
    }

    private List<StepArrival> hopped(StepArrival start, StepLand.Node slime, HopGoal onto) {
        StepLand.Node at = place(start);
        StepLand.Node before = start.before == null ? null : place(start.before);
        if (at == null || before == null || before == at || !at.stands() || at.slime) {
            return Collections.<StepArrival>emptyList();
        }
        return chained(start.before, Collections.singletonList(at), slime, onto, WAY_ROUNDS, CHAIN_NANOS);
    }

    private List<StepArrival> flown(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to, HopGoal goal, boolean quick) {
        return chained(from, nodes, to, goal, WAY_ROUNDS, quick ? QUICK_WAY_NANOS : nodes.size() == 1 ? NEAR_CHAIN_NANOS : CHAIN_NANOS);
    }

    private List<StepArrival> chained(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to, HopGoal goal, int rounds) {
        return chained(from, nodes, to, goal, rounds, CHAIN_NANOS);
    }

    List<StepArrival> chained(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to, HopGoal goal, int rounds, long nanos) {
        StepClock clock = StepClock.after(nanos);
        return chained(from, nodes, to, goal, rounds, clock::over);
    }

    private List<StepArrival> chained(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to, HopGoal goal, int rounds, BooleanSupplier late) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepLand.Node first = from.node.hangs() || from.node.swims() || from.node.dips() ? from.node : place(from);
        if (first == null || nodes.stream().anyMatch(node -> !node.stands() && !node.hangs() && !node.swims() && !node.dips())) {
            return out;
        }
        List<HopGoal> stops = new ArrayList<HopGoal>();
        stops.add(goals.apply(first));
        for (StepLand.Node node : nodes) {
            stops.add(goals.apply(node));
        }
        stops.add(goal);
        StepWorlds world = worlds.apply(from);
        Object[] won = {null, null};
        HopLine.Landed landed = (keys, yaws, end) -> {
            won[0] = keys.clone();
            won[1] = yaws.clone();
            return true;
        };
        List<Object> key = nodes.stream().allMatch(node -> !node.swims() && !node.dips()) ? null : key(from, nodes, to);
        try (RouteTimes.Span span = RouteTimes.span("plans a chain of jumps onto a takeoff")) {
            BooleanSupplier ends = () -> late.getAsBoolean() || over.getAsBoolean();
            if (key == null) {
                HopChain.lands(scenes, world.at(from.tick), from.player.copy(), stops, ends, landed, rounds);
            } else {
                soaks(key, () -> new HopChain.Search(scenes, world.at(from.tick), from.player.copy(), stops), ends, landed);
            }
        }
        if (won[0] == null) {
            return out;
        }
        int[] keys = (int[]) won[0];
        float[] yaws = (float[]) won[1];
        FastPlayer[] states = ModelReplay.states(world.from(from.tick), 0, from.player.copy(), keys, yaws);
        if (!goal.reached(states[keys.length], world.at(from.tick + keys.length))) {
            return out;
        }
        StepArrival at = from;
        int since = 0;
        for (int i = 0; i < nodes.size(); i++) {
            HopGoal place = stops.get(i + 1);
            int tick = since + 1;
            while (tick < keys.length && !place.reached(states[tick], world.at(from.tick + tick))) {
                tick++;
            }
            if (tick >= keys.length && (nodes.get(i).swims() || nodes.get(i).dips())) {
                continue;
            }
            if (tick >= keys.length) {
                return new ArrayList<StepArrival>();
            }
            at = new StepArrival(at, nodes.get(i), states[tick], Arrays.copyOfRange(keys, since, tick), Arrays.copyOfRange(yaws, since, tick));
            out.add(at);
            since = tick;
        }
        out.add(new StepArrival(at, to, states[keys.length], Arrays.copyOfRange(keys, since, keys.length), Arrays.copyOfRange(yaws, since, keys.length)));
        return out;
    }

    private void soaks(List<Object> key, Supplier<HopChain.Search> begins, BooleanSupplier ends, HopLine.Landed landed) {
        KeptChains kept = soaked;
        if (kept.isDone(key)) {
            return;
        }
        HopChain.Search known = kept.takes(key);
        HopChain.Search search = known == null ? begins.get() : known;
        if (!search.lands(ends, landed)) {
            kept.rests(key, search);
        }
    }

    private List<Object> key(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to) {
        FastPlayer p = from.player;
        List<Object> out = new ArrayList<Object>(Arrays.<Object>asList(p.posX, p.posY, p.posZ, p.motionX, p.motionY, p.motionZ, from.worlds == null ? 0 : System.identityHashCode(from.worlds)));
        nodes.forEach(node -> out.addAll(Arrays.<Object>asList(node.x, node.height, node.z)));
        out.addAll(Arrays.<Object>asList(to.x, to.height, to.z, to.kind));
        return out;
    }

    void shares(StepBack other) {
        soaked = other.soaked;
    }

    private static boolean longer(Jump jump, Round round) {
        boolean open;
        synchronized (round.runs) {
            open = !round.runs.open.isEmpty();
        }
        synchronized (round.jumps) {
            open |= !round.jumps.open.isEmpty();
        }
        synchronized (jump) {
            if (!open || round.longer || jump.longer >= LONGER) {
                return false;
            }
            jump.longer++;
            round.longer = true;
            round.back = 0;
            round.turn = 0;
            round.first = 0;
            return true;
        }
    }

    private Jump jump(StepArrival via, StepLand.Node to) {
        return jumps.computeIfAbsent(Arrays.<Object>asList(place(via), to, via.worlds), k -> new Jump());
    }

    private static List<StepArrival> hops(StepArrival via, int back) {
        List<StepArrival> hops = new ArrayList<StepArrival>();
        for (StepArrival one = via; hops.size() < back; one = one.before) {
            if (one.before == null || via.tick - one.before.tick > LONGEST) {
                return null;
            }
            hops.add(0, one);
        }
        return hops;
    }

    private boolean flies(Jump jump, StepArrival via, StepLand.Node to, HopGoal goal, BooleanSupplier ends) {
        synchronized (jump.flight) {
            if (jump.flying == null) {
                FastPlayer next;
                synchronized (jump) {
                    next = jump.shown.isEmpty() ? null : jump.shown.remove(jump.shown.size() - 1);
                    while (next == null && jump.asked < TAKEOFFS) {
                        next = takeoff(via, to, jump.asked++);
                    }
                }
                if (next == null) {
                    return false;
                }
                jump.flying = new Ask(worlds.apply(via), via.tick, next, goal, END_NANOS);
            }
            Ask ask = jump.flying;
            if (!ask.run(ends)) {
                return true;
            }
            jump.flying = null;
            HopLine first = ask.line(goal, ends);
            if (first != null) {
                keeps(jump, ask.world, ask.tick, ask.from, first, goal, ends);
            }
            return true;
        }
    }

    private void keeps(Jump jump, StepWorlds world, int tick, FastPlayer takeoff, HopLine first, HopGoal goal, BooleanSupplier ends) {
        HopLine found = first;
        FastPlayer slowest = takeoff;
        double speed = Math.hypot(takeoff.motionX, takeoff.motionZ);
        for (int i = 0; i < SLOWER.length && speed > SLOWER[i] && !ends.getAsBoolean(); i++) {
            FastPlayer slower = takeoff.copy();
            slower.motionX *= SLOWER[i] / speed;
            slower.motionZ *= SLOWER[i] / speed;
            HopLine next = flown(world, tick, slower, goal, ends);
            if (next == null) {
                break;
            }
            found = next;
            slowest = slower;
        }
        HopLine line = found;
        double[] landing = {slowest.posX, slowest.posZ, slowest.motionX, slowest.motionZ};
        synchronized (jump) {
            jump.landed++;
            End same = jump.ends.stream().filter(end -> end.line.text().equals(line.text())).findFirst().orElse(null);
            if (same == null) {
                jump.ends.add(new End(line, new CopyOnWriteArrayList<double[]>(Collections.singletonList(landing))));
            } else {
                same.takeoffs.add(landing);
            }
        }
    }

    private HopLine flown(StepWorlds world, int tick, FastPlayer takeoff, HopGoal goal, BooleanSupplier ends) {
        Ask ask = new Ask(world, tick, takeoff, goal, END_NANOS);
        ask.run(ends);
        return ask.line(goal, ends);
    }

    private FastPlayer takeoff(StepArrival via, StepLand.Node to, int index) {
        FastPlayer out = placed(via, to, index);
        return out != null && Movement189.on(worlds.apply(via).at(via.tick)).free(out) ? out : null;
    }

    private FastPlayer placed(StepArrival via, StepLand.Node to, int index) {
        StepLand.Node from = place(via);
        double dx = to.x - from.x;
        double dz = to.z - from.z;
        double far = Math.max(INSIDE, Math.hypot(dx, dz));
        double[] way = {dx / far, dz / far};
        FastPlayer p = via.player.copy();
        if (index < OWN) {
            double had = Math.hypot(p.motionX, p.motionZ);
            double[] turn = index == 0 && had > SLOWEST ? new double[]{p.motionX / had, p.motionZ / had} : way;
            return fresh(p, TOP_SPEED * turn[0], TOP_SPEED * turn[1]);
        }
        int grid = index - OWN;
        if (index >= TAKEOFFS) {
            return null;
        }
        double back = BACK[grid / ASIDE.length % BACK.length];
        double had = Math.hypot(p.motionX, p.motionZ);
        int turned = grid / (ASIDE.length * BACK.length);
        double angle = turned == 0 && had > SLOWEST ? Math.atan2(p.motionZ, p.motionX) : Math.atan2(way[1], way[0]) + Math.toRadians(TURNS[turned]);
        double aside = ASIDE[grid % ASIDE.length];
        double[] r = from.region;
        boolean alongX = Math.abs(dx) > Math.abs(dz);
        double x = alongX ? rim(r[0], r[1], dx, back) : across(r[0], r[1], aside);
        double z = alongX ? across(r[2], r[3], aside) : rim(r[2], r[3], dz, back);
        Movement189.on(worlds.apply(via).at(via.tick)).setPosition(p, x, from.height, z);
        return fresh(p, TOP_SPEED * Math.cos(angle), TOP_SPEED * Math.sin(angle));
    }

    private static double rim(double low, double high, double toward, double back) {
        return toward > 0.0 ? Math.max(low + INSIDE, high - back) : Math.min(high - INSIDE, low + back);
    }

    private static double across(double low, double high, double share) {
        return low + INSIDE + (high - low - 2.0 * INSIDE) * share;
    }

    static FastPlayer fresh(FastPlayer p, double vx, double vz) {
        p.motionX = vx;
        p.motionZ = vz;
        p.collidedHorizontally = false;
        p.inWater = false;
        p.inWeb = false;
        p.onGround = true;
        p.sprinting = true;
        p.jumpTicks = 0;
        p.yaw = (float) Math.toDegrees(Math.atan2(-vx, vz));
        return p;
    }

    private List<List<HopLine>> tails(Round round, StepArrival via, int back, List<End> known, BooleanSupplier ends) {
        List<HopLine> runs = aims(round.runs, via, via, known, round.longer, ends);
        List<HopLine> jumps = runs == null || back == 0 ? runs : aims(round.jumps, via.before, via, known, round.longer, ends);
        if (jumps == null) {
            return null;
        }
        List<List<HopLine>> out = new ArrayList<List<HopLine>>();
        HopLine own = back == 0 ? null : line(via);
        if (back == 0) {
            out.add(Collections.<HopLine>emptyList());
        } else {
            for (HopLine jump : jumps) {
                out.add(Collections.singletonList(jump));
            }
            if (own != null && jumps.stream().noneMatch(one -> one.text().equals(own.text()))) {
                out.add(Collections.singletonList(own));
            }
        }
        for (HopLine run : runs) {
            if (back == 0) {
                out.add(Collections.singletonList(run));
            } else if (own != null) {
                out.add(Arrays.asList(own, run));
            }
        }
        return out;
    }

    private List<HopLine> aims(Aims aims, StepArrival from, StepArrival via, List<End> known, boolean longer, BooleanSupplier ends) {
        synchronized (aims) {
            while (aims.aimed < AIMS && !ends.getAsBoolean()) {
                if (aims.aiming == null) {
                    aims.aiming = new Ask(worlds.apply(from), from.tick, from.player, aimed(place(via), known, aims.aimed == 0), AIM_NANOS);
                }
                if (!aims.aiming.run(ends)) {
                    break;
                }
                HopLine line = aims.aiming.line(goals.apply(place(via)), ends);
                if (aims.aiming.got[0] == null) {
                    aims.open.add(0, aims.aiming);
                }
                aims.aiming = null;
                aims.aimed++;
                if (line != null && aims.lines.stream().noneMatch(one -> one.text().equals(line.text()))) {
                    aims.lines.add(line);
                }
            }
            while (aims.aimed >= AIMS && longer && !aims.open.isEmpty() && !ends.getAsBoolean()) {
                Ask ask = aims.open.get(0);
                if (!ask.longer) {
                    ask.longer = true;
                    ask.left = LONG_NANOS;
                }
                if (!ask.run(ends)) {
                    break;
                }
                aims.open.remove(0);
                HopLine line = ask.line(goals.apply(place(via)), ends);
                if (line != null && aims.lines.stream().noneMatch(one -> one.text().equals(line.text()))) {
                    aims.lines.add(line);
                }
            }
            return aims.aimed < AIMS || longer && !aims.open.isEmpty() ? null : new ArrayList<HopLine>(aims.lines);
        }
    }

    private static HopGoal aimed(StepLand.Node node, List<End> known, boolean flown) {
        double[] r = node.region;
        double[] box = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        List<double[]> takeoffs = new ArrayList<double[]>();
        double east = 0.0;
        double south = 0.0;
        for (End end : known) {
            for (double[] t : end.takeoffs) {
                double speed = Math.max(SLOWEST, Math.hypot(t[2], t[3]));
                double least = Math.min(FLOWN, speed);
                takeoffs.add(new double[]{t[0], t[1], least * t[2] / speed, least * t[3] / speed});
                box[0] = Math.min(box[0], t[0]);
                box[1] = Math.max(box[1], t[0]);
                box[2] = Math.min(box[2], t[1]);
                box[3] = Math.max(box[3], t[1]);
                east += t[2];
                south += t[3];
            }
        }
        HopGoal out = HopGoal.stand(Math.max(r[0], box[0] - BOX), Math.min(r[1], box[1] + BOX), Math.max(r[2], box[2] - BOX), Math.min(r[3], box[3] + BOX), node.height);
        return flown ? out.carrying(HopCarry.around(new double[]{CARRIED}, takeoffs.toArray(new double[0][]), east > 0.0, south > 0.0, SPARE)) : out;
    }

    private HopLine line(StepArrival hop) {
        HopLine line = hop.line;
        if (line == null) {
            StepWorlds world = worlds.apply(hop.before);
            line = HopLine.of(world.at(hop.before.tick), ModelReplay.states(world.from(hop.before.tick), 0, hop.before.player.copy(), hop.keys, hop.yaws), goals.apply(hop.node), null, over);
            hop.line = line;
        }
        return kept.uses(hop, line);
    }

    private HopLine joined(List<StepArrival> hops, List<HopLine> tail, HopLine end, BooleanSupplier ends) {
        HopLine out = null;
        for (int i = 0; i < hops.size() - 1 && !ends.getAsBoolean(); i++) {
            HopLine line = line(hops.get(i));
            out = line == null ? null : i == 0 ? line : out.then(line);
            if (out == null) {
                return null;
            }
        }
        for (HopLine part : tail) {
            out = out == null ? part : out.then(part);
            if (out == null) {
                return null;
            }
        }
        return ends.getAsBoolean() ? null : out == null ? end : out.then(end);
    }

    private List<StepArrival> solves(StepArrival via, List<StepArrival> hops, List<HopLine> tail, StepLand.Node to, HopGoal goal, HopLine whole, int ticks, BooleanSupplier ends) {
        StepArrival from = hops.isEmpty() ? via : hops.get(0).before;
        StepWorlds world = worlds.apply(from);
        List<StepArrival> out = new ArrayList<StepArrival>();
        Object[] won = {null, null};
        StepClock until = StepClock.after(JOIN_NANOS);
        int[] runs = whole.lands(from.player.copy(), goal, ticks, TRIES, () -> until.over() || ends.getAsBoolean(), (keys, yaws, end) -> {
            won[0] = keys.clone();
            won[1] = yaws.clone();
            return true;
        });
        if (runs == null || won[0] == null) {
            return out;
        }
        int[] keys = (int[]) won[0];
        float[] yaws = (float[]) won[1];
        FastPlayer[] states = ModelReplay.states(world.from(from.tick), 0, from.player.copy(), keys, yaws);
        if (!goal.reached(states[keys.length], world.at(from.tick + keys.length))) {
            return out;
        }
        StepArrival at = from;
        int since = 0;
        int cut = 0;
        for (int i = 0; i < hops.size(); i++) {
            cut += i == hops.size() - 1 ? tail.stream().mapToInt(HopLine::ticks).sum() : line(hops.get(i)).ticks();
            int tick = Math.min(keys.length - 1, whole.shifted(cut, runs));
            if (tick > since) {
                at = new StepArrival(at, hops.get(i).node, states[tick], Arrays.copyOfRange(keys, since, tick), Arrays.copyOfRange(yaws, since, tick));
                out.add(at);
                since = tick;
            }
        }
        out.add(new StepArrival(at, to, states[keys.length], Arrays.copyOfRange(keys, since, keys.length), Arrays.copyOfRange(yaws, since, keys.length)));
        return out;
    }
}
