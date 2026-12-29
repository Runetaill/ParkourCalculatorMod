package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopCarry;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

final class StepBack {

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
    private static final int WAYS = 4;
    private static final int STARTS = 2;
    private static final int MOST_WAYS = 48;
    private static final long WAY_NANOS = 4_000_000_000L;
    private static final long WAY_TURN_NANOS = 1_000_000_000L;
    private static final int WAY_ROUNDS = 1;
    private static final int LONGER = 2;
    private static final int TURNS_PER_BACK = 1000;

    static final class Answer {
        final StepArrival from;
        final List<StepArrival> landings;
        final int back;
        final double miss;

        private Answer(List<StepArrival> landings, int back, double miss) {
            this.from = landings.isEmpty() ? null : landings.get(0).before;
            this.landings = landings;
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

        Way(StepArrival from, List<StepLand.Node> over) {
            this(from, over, false);
        }

        Way(StepArrival from, List<StepLand.Node> over, boolean landsFirst) {
            this.from = from;
            this.over = over;
            this.landsFirst = landsFirst;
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
            search.shorterThan(LONGEST);
        }

        boolean run(BooleanSupplier ends) {
            long began = System.nanoTime();
            boolean[] cut = {false};
            stops = () -> got[0] != null || System.nanoTime() - began > left || (cut[0] |= ends.getAsBoolean());
            search.run(stops);
            left -= System.nanoTime() - began;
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
        int asked;
        int landed;
        StepArrival kept;
        boolean busy;
        int longer;
        int chained;
        int calls;
        long flown;
        final List<Way> ways = new ArrayList<Way>();
        final Set<List<Object>> waysKnown = new HashSet<List<Object>>();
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
    private final BooleanSupplier over;
    private final Map<List<Object>, Jump> jumps = new ConcurrentHashMap<List<Object>, Jump>();

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, BooleanSupplier over) {
        this(scenes, worlds, goals, at -> at.node, over);
    }

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, Function<StepArrival, StepLand.Node> places, BooleanSupplier over) {
        this(scenes, worlds, goals, places, (at, to) -> Collections.<Way>emptyList(), over);
    }

    StepBack(HopScenes scenes, Function<StepArrival, StepWorlds> worlds, Function<StepLand.Node, HopGoal> goals, Function<StepArrival, StepLand.Node> places, BiFunction<StepArrival, StepLand.Node, List<Way>> ways,
            BooleanSupplier over) {
        this.scenes = scenes;
        this.worlds = worlds;
        this.goals = goals;
        this.places = places;
        this.ways = ways;
        this.over = over;
    }

    static StepBack on(StepBoard board) {
        Function<StepArrival, StepLand.Node> places = at -> at.node.stands() ? at.node : board.ground.under(at.player, board.worlds(at).at(at.tick));
        return new StepBack(board.scenes, at -> board.worlds(at), node -> node.hangs() ? StepTrial.holding(node) : StepTrial.on(board.ground.goal(node), node), places,
                (via, to) -> ways(board, places.apply(board.start), places.apply(via), to, via), () -> board.task.over());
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
        into.sort((a, b) -> near(a.from, at) != near(b.from, at) ? (near(a.from, at) ? -1 : 1) : Double.compare(along(b.from, at, heading), along(a.from, at, heading)));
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

    private static List<StepArrival> starts(StepBoard board, StepLand.Node first, StepLand.Node node, StepArrival via) {
        synchronized (board) {
            List<StepArrival> there = board.there(node);
            List<StepArrival> out = new ArrayList<StepArrival>();
            if (first == node && board.start.player.onGround) {
                out.add(board.start);
            }
            for (StepArrival own = via == null ? null : via.before; own != null && out.isEmpty(); own = own.before) {
                if (own.node == node && own.player.onGround && !own.guessed && own != board.start) {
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

    Answer along(StepBoard board, Way way, StepMap.Step step) {
        HopGoal goal = board.ends(step) ? StepTrial.on(board.task.goal, step.to) : goals.apply(step.to);
        return new Answer(way.landsFirst ? landedFirst(way, step.to, goal) : flown(way.from, way.over, step.to, goal), way.over.size(), 0.0);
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
        long until = System.nanoTime() + nanos;
        BooleanSupplier ends = () -> System.nanoTime() > until || over.getAsBoolean();
        Jump jump = jump(via, to);
        Round round;
        synchronized (jump) {
            round = jump.rounds.computeIfAbsent(via, k -> new Round());
        }
        boolean looks;
        boolean first;
        synchronized (jump) {
            looks = !round.looked;
            round.looked = true;
            first = jump.calls++ % 2 == 0;
        }
        if (looks) {
            List<Way> found = ways.apply(via, to);
            synchronized (jump) {
                for (Way way : found) {
                    if (jump.waysKnown.size() < MOST_WAYS && jump.waysKnown.add(way.key())) {
                        jump.ways.add(way);
                    }
                }
            }
        }
        long flies = System.nanoTime() + WAY_TURN_NANOS;
        while (first && System.nanoTime() < flies && !over.getAsBoolean()) {
            Way way;
            synchronized (jump) {
                way = jump.ways.isEmpty() || jump.flown > WAY_NANOS ? null : jump.ways.remove(0);
            }
            if (way == null) {
                break;
            }
            long began = System.nanoTime();
            List<StepArrival> out = way.landsFirst ? landedFirst(way, to, goal) : flown(way.from, way.over, to, goal);
            synchronized (jump) {
                jump.flown += System.nanoTime() - began;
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

    HopGoal goal(StepLand.Node node) {
        return goals.apply(node);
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
        List<StepArrival> rest = flown(landing, way.over.subList(1, way.over.size()), to, goal);
        if (rest.isEmpty()) {
            return out;
        }
        out.add(landing);
        out.addAll(rest);
        return out;
    }

    private List<StepArrival> flown(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to, HopGoal goal) {
        return chained(from, nodes, to, goal, WAY_ROUNDS, nodes.size() == 1 ? NEAR_CHAIN_NANOS : CHAIN_NANOS);
    }

    private List<StepArrival> chained(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to, HopGoal goal, int rounds) {
        return chained(from, nodes, to, goal, rounds, CHAIN_NANOS);
    }

    List<StepArrival> chained(StepArrival from, List<StepLand.Node> nodes, StepLand.Node to, HopGoal goal, int rounds, long nanos) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepLand.Node first = from.node.hangs() ? from.node : place(from);
        if (first == null || nodes.stream().anyMatch(node -> !node.stands() && !node.hangs())) {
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
        long until = System.nanoTime() + nanos;
        try (RouteTimes.Span span = RouteTimes.span("plans a chain of jumps onto a takeoff")) {
            HopChain.lands(scenes, world.at(from.tick), from.player.copy(), stops, () -> System.nanoTime() > until || over.getAsBoolean(), (keys, yaws, end) -> {
                won[0] = keys.clone();
                won[1] = yaws.clone();
                return true;
            }, rounds);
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

    private static FastPlayer fresh(FastPlayer p, double vx, double vz) {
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
        if (hop.line == null) {
            StepWorlds world = worlds.apply(hop.before);
            hop.line = HopLine.of(world.at(hop.before.tick), ModelReplay.states(world.from(hop.before.tick), 0, hop.before.player.copy(), hop.keys, hop.yaws), goals.apply(hop.node), null, over);
        }
        return hop.line;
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
        long until = System.nanoTime() + JOIN_NANOS;
        int[] runs = whole.lands(from.player.copy(), goal, ticks, TRIES, () -> System.nanoTime() > until || ends.getAsBoolean(), (keys, yaws, end) -> {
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
