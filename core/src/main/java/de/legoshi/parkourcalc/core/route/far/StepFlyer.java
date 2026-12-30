package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.AbstractMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepFlyer {

    private static final int[][] TURNS = {{0, 2}, {0, 1}, {1, 2}, {1, 1}, {0, 3}, {2, 2}, {2, 1}};
    private static final double PER_TURN = 12.0;
    private static final double PER_MISS = 10.0;
    private static final int MOST_MISSES = 4;
    private static final double DEAREST = 3000.0;
    private static final double BETTER = 1.0;
    private static final long QUIET = 1_800_000_000L;
    private static final long SOON = 400_000_000L;
    private static final long PER_LINE = 700_000_000L;
    private static final long PER_CHAIN = 150_000_000L;
    private static final long PER_ROUND = 200_000_000L;
    private static final int MOST_ROUNDS = 3;
    private static final int MOST_LINED = 3;
    private static final int MOST_BACK = 2;
    private static final int MOST_SLIMES = 2;
    private static final long PER_JUMP = 300_000_000L;
    private static final long BOUNCING = 1_200_000_000L;
    private static final int BOUNCES = 4;
    private static final long CLICKS = 500_000_000L;
    private static final int MOST_CLICKED = 2;
    private static final long WADES = 300_000_000L;
    private static final int MOST_WADED = 2;
    private static final int WADED_MISS = 2;
    private static final int MOST_WATERS = 6;
    private static final int DETOUR = 2;
    private static final int MOST_RUN = 40;
    private static final int RUNS_BACK = 2;
    private static final int PER_WATER = 6;
    private static final int ENOUGH = 20_000;
    private static final AtomicLong WADED = new AtomicLong();
    private static final double APART = 0.03;
    private static final double SAME_SPEED = 0.01;

    private static final class Landing {
        private final StepArrival at;
        private int turn;
        private boolean thrown;

        private Landing(StepArrival at) {
            this.at = at;
        }
    }

    private static final double BESIDE = 3.0;
    static final int MOST_BESIDE = 3;
    private static final long RUN_UP_NANOS = 1_500_000_000L;
    private static final int DRY = 4;
    private static final int MOST_ELSE = 4;
    private static final int MOST_THROWN = 14;
    private static final long FORDS = 2_000_000_000L;
    private static final int KEPT = 4;
    private static final int HARD_LEVEL = 2;
    private static final int RUN_TICKS = 24;
    private static final int MOST_CLIMBED = 110;
    private static final int FLIGHTS = 40_000;
    private static final long CLIMBING = 600_000_000L;

    private final StepBoard board;
    private final BooleanSupplier over;
    private final StepGround ground;
    private final HopScenes scenes = HopScenes.narrow();
    private final List<Landing> landings = new ArrayList<Landing>();
    private final Map<Long, Integer> misses = new HashMap<Long, Integer>();
    private final Map<StepMap.Step, Double> weak = new HashMap<StepMap.Step, Double>();
    private final Set<Long> landed = new HashSet<Long>();
    private final Set<List<Long>> lined = new HashSet<List<Long>>();
    private final Set<StepArrival> taken = new HashSet<StepArrival>();
    private final Set<Integer> reached = new HashSet<Integer>();
    private StepSpread.Reach reach;
    private boolean throwsOn;
    private boolean throwsHome;
    private final Map<List<Double>, Double> sank = new HashMap<List<Double>, Double>();
    final Map<Long, Integer> drowned = new HashMap<Long, Integer>();
    private int stops;
    private final Set<Map.Entry<StepArrival, StepMap.Step>> clicked = new HashSet<Map.Entry<StepArrival, StepMap.Step>>();
    int thrown;
    int landedThrown;
    long throwing;

    StepFlyer(StepBoard board, BooleanSupplier over) {
        this.board = board;
        this.over = over;
        this.ground = new StepGround(board.map, true);
    }

    StepFlyer throwing(boolean home) {
        throwsOn = true;
        throwsHome = home;
        return this;
    }

    boolean chains(List<StepLand.Node> line, long nanos) {
        int size = line.size();
        StepLand.Node from = line.get(size - 2);
        StepLand.Node to = line.get(size - 1);
        List<StepLand.Node> before = new ArrayList<StepLand.Node>();
        for (StepLand.Node node : line.subList(0, size - 2)) {
            board.map.nodes.stream().filter(one -> apart(one, node) == 0.0 && one.kind == node.kind).findFirst().ifPresent(before::add);
        }
        List<StepMap.Step> beside = board.map.nodes.stream().filter(node -> like(node, from)).flatMap(node -> board.steps.from(node).stream())
                .filter(step -> !step.beside && step.doors.isEmpty() && (step.to.aim ? to.kind == step.to.kind && apart(step.to, to) == 0.0 : like(step.to, to)))
                .sorted(Comparator.comparingDouble((StepMap.Step step) -> apart(step.from, step.to)).thenComparingDouble(step -> apart(step.from, from) + apart(step.to, to)))
                .limit(MOST_BESIDE).collect(Collectors.toList());
        boolean wet = from.swims() || from.dips();
        if (!wet && !beside.isEmpty()) {
            reach = board.steps.reach(this::price, null, 0.0);
            StepMap.Step asked = beside.get(0);
            options(asked.from, StepLand.JUMP).stream().filter(step -> step.to.part != asked.to.part && line.stream().noneMatch(node -> node.part == step.to.part) && step.to.part != board.start.node.part && !step.landed() && step.doors.isEmpty() && !step.to.aim && !step.swims && reach.left(step.to) < reach.left(asked.from)).limit(MOST_ELSE).forEach(beside::add);
        }
        for (StepMap.Step step : before.size() < size - 2 ? new ArrayList<StepMap.Step>() : beside) {
            List<StepLand.Node> places = new ArrayList<StepLand.Node>(before);
            places.add(step.from);
            long began = System.nanoTime();
            List<StepArrival> found = new ArrayList<StepArrival>();
            if (StepFords.knows(board.start, places, step.to)) {
                StepFords fords = new StepFords(board, board.start, places, step.to, began);
                found = fords.lands(over, FORDS);
                StepRoad.says("ROAD fords %s > %s > %s, %d land, %s, %.2f s", StepRoad.at(board.start.node), StepRoad.at(step.from), StepRoad.at(step.to), found.size(), fords.tells(), (System.nanoTime() - began) / 1.0e9);
            }
            if (found.isEmpty()) {
                found = board.back.chained(board.start, places, step.to, StepAsks.goal(step.to), HopChain.ROUNDS, wet || step == beside.get(0) ? nanos : nanos / DRY);
            }
            StepRoad.says("ROAD chain of %d, %s > %s, %s after %.1f s", places.size() + 1, StepRoad.at(step.from), StepRoad.at(step.to), found.isEmpty() ? "misses" : "lands", (System.nanoTime() - began) / 1.0e9);
            found.forEach(this::takes);
            if (!found.isEmpty()) {
                return true;
            }
        }
        if (before.size() < size - 2 || beside.isEmpty()) {
            StepRoad.says("ROAD chain of %d, %s > %s, not asked, the piece's map has %d of %d places before it and %d ways over it", size, StepRoad.at(from), StepRoad.at(to), before.size(), size - 2, beside.size());
        }
        return false;
    }

    boolean presses(List<StepLand.Node> line, long nanos) {
        StepLand.Node from = line.get(0);
        StepLand.Node to = line.get(1);
        List<StepMap.Step> asked = board.presses == null ? new ArrayList<StepMap.Step>() : board.map.nodes.stream().filter(node -> like(node, from)).flatMap(node -> board.steps.from(node).stream())
                .filter(step -> !step.beside && !step.doors.isEmpty() && like(step.to, to)).limit(MOST_BESIDE).collect(Collectors.toList());
        for (StepMap.Step step : asked) {
            long began = System.nanoTime();
            StepArrival found = board.presses.landsPatient(board.start, step, nanos);
            StepRoad.says("ROAD button on the way, %s > %s from %s, %s after %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), StepRoad.at(board.start.node), found == null ? "misses" : "lands", (System.nanoTime() - began) / 1.0e9);
            if (found != null) {
                takes(found);
                return true;
            }
        }
        return false;
    }

    boolean runsUp(StepLand.Node to) {
        if (board.presses == null || !board.start.player.onGround) {
            return false;
        }
        for (StepMap.Step step : board.steps.from(board.start.node).stream().filter(step -> !step.beside && step.doors.isEmpty() && step.from.part != step.to.part && like(step.to, to)).limit(MOST_BESIDE).collect(Collectors.toList())) {
            for (int turn = board.presses.runUps(board.start, step); turn > 0; turn--) {
                long began = System.nanoTime();
                StepArrival found = board.presses.runsUp(board.start, step, RUN_UP_NANOS);
                StepRoad.says("ROAD run-up behind a button, %s > %s, %s after %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), found == null ? "misses" : "lands", (System.nanoTime() - began) / 1.0e9);
                if (found != null) {
                    takes(found);
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean like(StepLand.Node one, StepLand.Node node) {
        return one.kind == node.kind && (one == node || apart(one, node) == 0.0 || (node.swims() || node.dips()) && one.height == node.height && apart(one, node) <= BESIDE);
    }

    private static double apart(StepLand.Node one, StepLand.Node node) {
        return Math.hypot(one.x - node.x, one.z - node.z) + Math.abs(one.height - node.height);
    }

    void flies() {
        landings.add(new Landing(board.start));
        reached.add(board.start.node.part);
        double nearest = StepMap.NEVER;
        long gained = StepClock.nanos();
        while (!over.getAsBoolean() && StepClock.nanos() - gained < QUIET) {
            reach = reach == null ? board.steps.reach(this::price, null, 0.0) : reach;
            int known = reached.size();
            if (StepClock.nanos() - gained > SOON && lines()) {
                gained = reached.size() > known ? StepClock.nanos() : gained;
                continue;
            }
            reach = reach == null ? board.steps.reach(this::price, null, 0.0) : reach;
            Landing next = landings.stream().filter(one -> one.turn < TURNS.length && left(one.at) < StepMap.NEVER)
                    .min(Comparator.comparingDouble(one -> left(one.at) + PER_TURN * one.turn)).orElse(null);
            if (next == null) {
                return;
            }
            double left = left(next.at);
            if (left < nearest - BETTER) {
                nearest = left;
                gained = StepClock.nanos();
            }
            if (throwsOn && !next.thrown) {
                next.thrown = true;
                throwsAlong(next.at);
            } else {
                flies(next.at, TURNS[next.turn++]);
            }
        }
    }

    private void throwsAlong(StepArrival from) {
        List<StepLand.Node> way = new ArrayList<StepLand.Node>(Collections.singletonList(from.node));
        List<StepMap.Step> steps = new ArrayList<StepMap.Step>();
        double speed = speed(from);
        while (way.size() < MOST_THROWN) {
            StepMap.Step next = options(way.get(way.size() - 1), speed).stream().filter(step -> way.stream().noneMatch(node -> node.part == step.to.part)).findFirst().orElse(null);
            if (next == null || !plain(next) || !StepBeam.asks(next.from, next.to) || next.to.aim && !throwsHome) {
                break;
            }
            way.add(next.to);
            steps.add(next);
            speed = lands(next, speed);
            if (next.to.aim) {
                break;
            }
        }
        if (steps.isEmpty()) {
            return;
        }
        long began = StepClock.nanos();
        StepBeam beam = new StepBeam(board.worlds(from).at(from.tick), over);
        beam.flies(from, way, StepBeam.THROWS);
        throwing += StepClock.nanos() - began;
        thrown++;
        landedThrown += beam.levels.size();
        for (List<StepArrival> level : beam.levels) {
            for (int i = 0; i < Math.min(KEPT, level.size()); i++) {
                takesAll(from, level.get(i * (level.size() - 1) / Math.max(1, Math.min(KEPT, level.size()) - 1)));
            }
        }
        if (beam.levels.size() < steps.size() && !over.getAsBoolean()) {
            misses.merge(StepRoad.key(steps.get(beam.levels.size())), 1, Integer::sum);
            reach = null;
            if (beam.weak() > 0.0) {
                weak.merge(steps.get(beam.levels.size()), beam.weak(), Math::max);
            }
        }
        StepRoad.says("FLYER throws %d of %d from %s, stops at %s, %.3f s", beam.levels.size(), steps.size(), StepRoad.at(from.node), beam.levels.size() < steps.size() ? StepRoad.at(steps.get(beam.levels.size()).from) + " > " + StepRoad.at(steps.get(beam.levels.size()).to) : "the end", (StepClock.nanos() - began) / 1.0e9);
    }

    Map<StepMap.Step, Double> weak() {
        return weak;
    }

    private void takesAll(StepArrival from, StepArrival last) {
        if (last.node.hangs() && !board.worlds(last).holds(last.player, last.tick)) {
            return;
        }
        Deque<StepArrival> all = new ArrayDeque<StepArrival>();
        for (StepArrival one = last; one != from; one = one.before) {
            all.push(one);
        }
        all.stream().filter(taken::add).forEach(this::lands);
    }

    private boolean lines() {
        List<Landing> nearest = landings.stream().filter(one -> left(one.at) < StepMap.NEVER).sorted(Comparator.comparingDouble(one -> left(one.at))).limit(MOST_LINED).collect(Collectors.toList());
        for (Landing one : nearest) {
            List<StepMap.Step> options = options(one.at.node, speed(one.at));
            if (options.isEmpty() || !lined.add(Arrays.asList((long) System.identityHashCode(one), StepRoad.key(options.get(0))))) {
                continue;
            }
            if (climbs(one.at, options.get(0)) || corners(one.at, options.get(0)) || lines(one.at, options.get(0))) {
                return true;
            }
            misses.merge(StepRoad.key(options.get(0)), 1, Integer::sum);
            reach = null;
            return false;
        }
        return false;
    }

    private boolean climbs(StepArrival front, StepMap.Step missed) {
        List<StepLand.Node> way = new ArrayList<StepLand.Node>();
        int ticks = RUN_TICKS;
        double speed = speed(front);
        for (StepMap.Step next = missed; next != null; next = StepBounces.springs(next.to) && way.size() <= MOST_SLIMES ? options(next.to, speed).stream().findFirst().orElse(null) : null) {
            if (!plain(next)) {
                return false;
            }
            way.add(next.to);
            ticks += next.ticks;
            speed = lands(next, speed);
        }
        StepLand.Node last = way.get(way.size() - 1);
        if (last.slime || !last.stands() && !last.hangs() || front.node.swims() || front.node.dips()) {
            return false;
        }
        long began = StepClock.nanos();
        StepClock clock = StepClock.after(CLIMBING);
        FastWorld world = board.worlds(front).at(front.tick);
        StepArrival[] at = new StepArrival[1];
        StepClimb climb = new StepClimb(world, front.player, way, Math.min(MOST_CLIMBED, ticks), StepRoad.key(missed) + front.tick);
        double miss = climb.climbs(FLIGHTS, () -> over.getAsBoolean() || clock.over(), (keys, yaws) -> (at[0] = climbed(front, world, last, keys, yaws)) != null);
        StepRoad.says("FLYER climbs %s > %s over %d jumps, %s, nearest %.2f, %.3f s", StepRoad.at(front.node), StepRoad.at(last), way.size(), at[0] == null ? "misses" : "lands", miss, (StepClock.nanos() - began) / 1.0e9);
        if (at[0] != null) {
            lands(at[0]);
        }
        return at[0] != null;
    }

    private StepArrival climbed(StepArrival front, FastWorld world, StepLand.Node to, int[] keys, float[] yaws) {
        FastPlayer player = front.player.copy();
        Movement189 movement = Movement189.on(world);
        for (int i = 0; i < keys.length; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
        }
        StepLand.Node under = ground.under(player, world);
        StepArrival out = under == null || under.part != to.part ? null : new StepArrival(front, under, player, keys, yaws);
        return out == null || to.hangs() && !board.worlds(out).holds(player, out.tick) ? null : out;
    }

    private boolean corners(StepArrival front, StepMap.Step missed) {
        if (!StepCorners.asks(front, missed) || StepBounces.springs(missed.to)) {
            return false;
        }
        long began = StepClock.nanos();
        StepArrival hard = board.corners.lands(front, missed, HARD_LEVEL);
        boolean lands = hard != null && hard.node == missed.to;
        StepRoad.says("FLYER hard landing %s > %s %s, %.3f s", StepRoad.at(front.node), StepRoad.at(missed.to), lands ? "lands" : "misses", (StepClock.nanos() - began) / 1.0e9);
        if (lands) {
            Deque<StepArrival> all = new ArrayDeque<StepArrival>();
            for (StepArrival one = hard; one != null && landings.stream().map(landing -> landing.at).noneMatch(one::equals); one = one.before) {
                all.push(one);
            }
            all.forEach(this::lands);
        }
        return lands;
    }

    private boolean lines(StepArrival front, StepMap.Step missed) {
        LinkedList<StepMap.Step> line = new LinkedList<StepMap.Step>();
        double speed = speed(front);
        for (StepMap.Step next = missed; next != null; next = StepBounces.springs(next.to) && line.size() <= MOST_SLIMES ? options(next.to, speed).stream().findFirst().orElse(null) : null) {
            if (!plain(next)) {
                return false;
            }
            line.add(next);
            speed = lands(next, speed);
        }
        if (StepBounces.springs(line.getLast().to)) {
            return false;
        }
        return around(front, line) || back(front, line);
    }

    private boolean around(StepArrival front, List<StepMap.Step> line) {
        StepLand.Node own = front.node;
        if (!own.stands() || own.slime || own.moved()) {
            return false;
        }
        Map<StepMap.Step, Integer> ways = new HashMap<StepMap.Step, Integer>();
        for (StepMap.Step out : board.steps.from(own)) {
            StepMap.Step back = out.beside || !plain(out) || out.to.aim || out.to.slime || out.to.moved() || !out.to.stands() || out.to.part == own.part || out.to.part == line.get(0).to.part ? null
                    : board.steps.from(out.to).stream().filter(step -> step.to.part == own.part && !step.beside && plain(step)).findFirst().orElse(null);
            if (back != null) {
                ways.put(out, out.ticks + back.ticks);
            }
        }
        for (StepMap.Step out : ways.keySet().stream().sorted(Comparator.comparingInt(ways::get)).limit(MOST_ROUNDS).collect(Collectors.toList())) {
            List<StepLand.Node> nodes = new ArrayList<StepLand.Node>(Arrays.asList(own, out.to, own));
            line.forEach(step -> nodes.add(step.to));
            if (!over.getAsBoolean() && chains(front, nodes, PER_ROUND)) {
                return true;
            }
        }
        return false;
    }

    private boolean chains(StepArrival from, List<StepLand.Node> nodes, long nanos) {
        List<StepArrival> all = lands(from, nodes, nanos, HopChain.ROUNDS);
        all.forEach(this::lands);
        if (!all.isEmpty()) {
            StepRoad.says("FLYER chain of %d jumps from %s lands on %s", nodes.size() - 1, StepRoad.at(from.node), StepRoad.at(nodes.get(nodes.size() - 1)));
        }
        return !all.isEmpty();
    }

    private void lands(StepArrival at) {
        landed.add(StepRoad.key(at.before.node.part, at.node.part));
        takes(at);
    }

    private boolean back(StepArrival front, LinkedList<StepMap.Step> line) {
        StepArrival from = front;
        for (int back = 0; back < MOST_BACK && from.before != null && !over.getAsBoolean(); back++) {
            StepMap.Step into = board.step(from.before.node, from.node);
            if (into == null || !plain(into)) {
                return false;
            }
            line.addFirst(into);
            from = from.before;
            List<StepLand.Node> nodes = new ArrayList<StepLand.Node>(Collections.singletonList(from.node));
            line.forEach(step -> nodes.add(step.to));
            if (chains(from, nodes, PER_CHAIN)) {
                return true;
            }
            StepClock clock = StepClock.after(PER_LINE);
            long began = StepClock.nanos();
            StepArrival at = new StepRoadLine(scenes, board.worlds(from).at(from.tick), new ArrayList<StepMap.Step>(line), () -> over.getAsBoolean() || clock.over()).lands(from);
            StepRoad.says("FLYER line of %d jumps from %s to %s %s, %.3f s", line.size(), StepRoad.at(from.node), StepRoad.at(line.getLast().to), at == null ? "misses" : "lands", (StepClock.nanos() - began) / 1.0e9);
            if (at != null) {
                Deque<StepArrival> all = new ArrayDeque<StepArrival>();
                for (StepArrival one = at; one != from; one = one.before) {
                    all.push(one);
                }
                all.forEach(this::lands);
                return true;
            }
        }
        return false;
    }

    private void flies(StepArrival from, int[] turn) {
        List<StepMap.Step> options = options(from.node, speed(from));
        if (turn[0] >= options.size()) {
            return;
        }
        StepMap.Step first = options.get(turn[0]);
        if (!first.doors.isEmpty()) {
            clicks(from, first);
            return;
        }
        if (first.swims) {
            if (turn[1] == 2) {
                wades(from, null, first);
            }
            return;
        }
        boolean bounces = StepBounces.springs(first.to) && !first.to.aim;
        if (!plain(first) || bounces && turn[1] == 1) {
            return;
        }
        if (turn[1] == 2 && first.to.stands() && !first.to.aim) {
            StepMap.Step next = options(first.to, StepLand.JUMP).stream().filter(step -> step.to.part != from.node.part).findFirst().orElse(null);
            if (next != null && next.swims && next.doors.isEmpty()) {
                wades(from, first, next);
                return;
            }
        }
        List<StepLand.Node> line = line(from, first, turn[1]);
        if (line.size() == 2 && turn[1] > 1) {
            return;
        }
        long began = StepClock.nanos();
        List<StepArrival> found = lands(from, line, bounces ? BOUNCING : PER_JUMP * turn[1], bounces ? BOUNCES : 1);
        StepRoad.says("FLYER turn %d %d jumps %d %s > %s %s %.3f s", turn[0], turn[1], line.size() - 1, StepRoad.at(from.node), StepRoad.at(first.to), found.isEmpty() ? "misses" : "lands", (StepClock.nanos() - began) / 1.0e9);
        found.forEach(this::lands);
        if (found.isEmpty() && (turn[1] == 1 || bounces)) {
            misses.merge(StepRoad.key(first), 1, Integer::sum);
            reach = null;
        }
    }

    private void clicks(StepArrival from, StepMap.Step first) {
        if (board.presses == null || !clicked.add(new AbstractMap.SimpleEntry<StepArrival, StepMap.Step>(from, first))) {
            return;
        }
        int before = misses.getOrDefault(StepRoad.key(first), 0);
        long began = StepClock.nanos();
        StepArrival found = before > MOST_CLICKED ? null : board.presses.landsPatient(from, first, CLICKS << before);
        StepRoad.says("FLYER clicks from %s to %s %s, %.3f s", StepRoad.at(from.node), StepRoad.at(first.to), found == null ? "misses" : "lands", (StepClock.nanos() - began) / 1.0e9);
        if (found == null) {
            misses.merge(StepRoad.key(first), 1, Integer::sum);
            reach = null;
        } else {
            lands(found);
        }
    }

    private void wades(StepArrival from, StepMap.Step run, StepMap.Step first) {
        StepLand.Node shore = run == null ? from.node : run.to;
        List<StepLand.Node> way = new ArrayList<StepLand.Node>(through(shore, first));
        if (run != null) {
            way.add(0, shore);
        }
        long most = WADES << Math.min(MOST_WADED, misses.getOrDefault(StepRoad.key(first), 0) / WADED_MISS);
        StepArrival start = from;
        stops = Integer.MAX_VALUE;
        for (int back = 0; back <= RUNS_BACK; back++) {
            if (wades(start, way, most << back)) {
                return;
            }
            if (!runs(start) || over.getAsBoolean()) {
                break;
            }
            way.add(0, start.node);
            start = start.before;
        }
        if (stops < way.size()) {
            drowns(stops == way.size() - 1 ? start.node : way.get(way.size() - stops - 2), way.get(way.size() - stops - 1));
        }
        misses.merge(StepRoad.key(first), WADED_MISS, Integer::sum);
        Stream.concat(Stream.of(first.to), way.stream()).filter(StepFlyer::isWet).forEach(water -> sank.merge(cell(water), shore.height, Math::max));
        reach = null;
    }

    private boolean wades(StepArrival start, List<StepLand.Node> way, long most) {
        long began = StepClock.nanos();
        StepWorlds worlds = board.worlds(start);
        StepWade wade = new StepWade(worlds, way, WADED.incrementAndGet());
        boolean lands = wade.lands(start.player, start.tick, () -> over.getAsBoolean() || StepClock.nanos() - began > most * (1 + PER_WATER * Math.max(0, wade.crossed() - 1)));
        List<StepArrival> found = lands ? wade.arrivals(start, way) : Collections.emptyList();
        if (!found.isEmpty() && found.get(found.size() - 1).node.hangs() && !worlds.holds(found.get(found.size() - 1).player, found.get(found.size() - 1).tick)) {
            found = Collections.emptyList();
        }
        StepRoad.says("FLYER wades from %s to %s %s after %d tries, %.2f off, %.3f s", StepRoad.at(start.node), way.stream().map(StepRoad::at).collect(Collectors.joining(" > ")), found.isEmpty() ? "misses" : "lands", wade.flown, wade.nearest(), (StepClock.nanos() - began) / 1.0e9);
        stops = wade.flown < ENOUGH ? stops : Math.min(stops, way.size() - 1 - wade.reached());
        found.forEach(this::lands);
        return !found.isEmpty();
    }

    private void drowns(StepLand.Node a, StepLand.Node b) {
        if (!isWet(a) && !isWet(b)) {
            return;
        }
        Set<Integer> onto = board.map.nodes.stream().filter(node -> isBeside(node, b)).map(node -> node.part).collect(Collectors.toSet());
        board.map.nodes.stream().filter(node -> isBeside(node, a)).flatMap(node -> board.steps.from(node).stream()).filter(step -> onto.contains(step.to.part))
                .map(StepRoad::key).distinct().forEach(key -> drowned.merge(key, 1, Integer::sum));
    }

    private static boolean runs(StepArrival at) {
        return at.before != null && at.node.stands() && at.clicks.isEmpty() && !isWet(at.before.node) && !at.before.node.hangs() && at.keys.length <= MOST_RUN;
    }

    private List<StepLand.Node> through(StepLand.Node from, StepMap.Step first) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        waters(from, first, out);
        while (!out.get(out.size() - 1).aim && isWet(out.get(out.size() - 1)) && out.size() < MOST_WATERS) {
            StepLand.Node last = out.get(out.size() - 1);
            StepMap.Step next = options(last, StepLand.JUMP).stream().filter(step -> step.to.part != from.part && out.stream().noneMatch(node -> isBeside(node, step.to))).findFirst().orElse(null);
            if (next == null || !next.doors.isEmpty()) {
                break;
            }
            waters(last, next, out);
        }
        return out.stream().map(node -> node.dips() ? board.map.nodes.stream().filter(one -> one.swims() && isBeside(one, node)).findFirst().orElse(node) : node).collect(Collectors.toList());
    }

    private void waters(StepLand.Node from, StepMap.Step step, List<StepLand.Node> out) {
        StepMap.Step nearest = null;
        for (StepMap.Step into : out.size() < MOST_WATERS ? board.steps.from(from) : new ArrayList<StepMap.Step>()) {
            if (into.beside || !into.doors.isEmpty() || !into.to.swims() || isBeside(into.to, from) || into.ticks >= step.ticks || nearest != null && nearest.ticks <= into.ticks || isBeside(into.to, step.to) || out.contains(into.to)) {
                continue;
            }
            if (board.steps.from(into.to).stream().anyMatch(on -> !on.beside && on.doors.isEmpty() && on.to == step.to && on.ticks < step.ticks && into.ticks + on.ticks <= step.ticks + DETOUR)) {
                nearest = into;
            }
        }
        if (nearest == null) {
            out.add(step.to);
            return;
        }
        StepLand.Node between = nearest.to;
        out.add(between);
        waters(between, board.steps.from(between).stream().filter(on -> !on.beside && on.doors.isEmpty() && on.to == step.to).min(Comparator.comparingInt(on -> on.ticks)).get(), out);
    }

    private static List<Double> cell(StepLand.Node water) {
        return Arrays.asList(water.x, water.height, water.z);
    }

    private static boolean isWet(StepLand.Node node) {
        return node.swims() || node.dips();
    }

    private static boolean isBeside(StepLand.Node a, StepLand.Node b) {
        return a == b || a.part == b.part || isWet(a) && isWet(b) && a.x == b.x && a.z == b.z && a.height == b.height;
    }

    private void takes(StepArrival at) {
        board.takes(at);
        reached.add(at.node.part);
        FastPlayer p = at.player;
        for (Landing known : landings) {
            FastPlayer q = known.at.player;
            if (known.at.node.part == at.node.part && Math.hypot(p.posX - q.posX, p.posZ - q.posZ) < APART && Math.abs(p.posY - q.posY) < APART
                    && Math.hypot(p.motionX - q.motionX, p.motionZ - q.motionZ) < SAME_SPEED && Math.abs(p.motionY - q.motionY) < SAME_SPEED) {
                return;
            }
        }
        landings.add(new Landing(at));
    }

    private List<StepLand.Node> line(StepArrival from, StepMap.Step first, int most) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>(Arrays.asList(from.node.stands() ? first.edge : from.node, first.to));
        double speed = lands(first, speed(from));
        while (out.size() <= most && !out.get(out.size() - 1).aim) {
            StepMap.Step next = options(out.get(out.size() - 1), speed).stream().filter(step -> out.stream().noneMatch(node -> node.part == step.to.part)).findFirst().orElse(null);
            if (next == null || !plain(next)) {
                break;
            }
            out.add(next.to);
            speed = lands(next, speed);
        }
        return out;
    }

    private List<StepArrival> lands(StepArrival from, List<StepLand.Node> line, long nanos, int rounds) {
        StepClock clock = StepClock.after(nanos);
        List<HopGoal> places = new ArrayList<HopGoal>();
        line.forEach(node -> places.add(StepAsks.goal(node)));
        List<StepArrival> out = new ArrayList<StepArrival>();
        HopChain.lands(scenes, board.worlds(from).at(from.tick), from.player.copy(), places, () -> over.getAsBoolean() || clock.over(), (keys, yaws, way) -> {
            out.clear();
            out.addAll(landings(from, line, keys, yaws));
            StepArrival last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last.node.hangs() && !board.worlds(last).holds(last.player, last.tick)) {
                out.clear();
            }
            return !out.isEmpty();
        }, rounds);
        return out;
    }

    private List<StepArrival> landings(StepArrival from, List<StepLand.Node> line, int[] keys, float[] yaws) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepWorlds worlds = board.worlds(from);
        FastPlayer player = from.player.copy();
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        StepArrival at = from;
        int since = 0;
        for (int i = 0; i < keys.length; i++) {
            worlds.tick(movement, player, from.tick + i, keys[i], yaws[i]);
            StepLand.Node next = line.get(Math.min(out.size() + 1, line.size() - 1));
            boolean last = out.size() + 1 >= line.size() - 1;
            boolean ends = i == keys.length - 1;
            if (ends && !last) {
                return Collections.emptyList();
            }
            if (ends || !last && touches(player, next, worlds.at(from.tick + i + 1))) {
                at = new StepArrival(at, next, player.copy(), Arrays.copyOfRange(keys, since, i + 1), Arrays.copyOfRange(yaws, since, i + 1));
                out.add(at);
                since = i + 1;
            }
        }
        return out;
    }

    private boolean touches(FastPlayer player, StepLand.Node node, FastWorld world) {
        StepLand.Node under = ground.under(player, world);
        return under != null && under.part == node.part || StepAsks.goal(node).reached(player, world);
    }

    private double left(StepArrival at) {
        double speed = speed(at);
        return at.node.aim ? 0.0 : steps(at.node, speed).mapToDouble(step -> after(step, speed)).min().orElse(StepMap.NEVER);
    }

    private List<StepMap.Step> options(StepLand.Node at, double speed) {
        Map<Integer, StepMap.Step> best = new HashMap<Integer, StepMap.Step>();
        steps(at, speed).filter(step -> after(step, speed) < StepMap.NEVER)
                .forEach(step -> best.merge(step.to.part, step, (a, b) -> after(a, speed) <= after(b, speed) ? a : b));
        List<StepMap.Step> out = new ArrayList<StepMap.Step>(best.values());
        out.sort(Comparator.comparingDouble(step -> after(step, speed)));
        return out;
    }

    private Stream<StepMap.Step> steps(StepLand.Node at, double speed) {
        Collection<StepMap.Step> all = board.steps.from(at);
        return all.stream().filter(step -> !step.beside && step.to != at && (!springs(at) || step.carried(speed)));
    }

    private double after(StepMap.Step step, double speed) {
        return step.cost(speed) + price(step) + (step.to.aim ? 0.0 : board.steps.ends(step, reach, speed));
    }

    private double price(StepMap.Step step) {
        int missed = misses.getOrDefault(StepRoad.key(step), step.swims && step.from.height <= sank.getOrDefault(cell(step.to), Double.NEGATIVE_INFINITY) ? WADED_MISS : 0);
        return Math.min(DEAREST, PER_MISS * missed * (landed.contains(StepRoad.key(step)) ? 0.5 : Math.min(MOST_MISSES, missed)));
    }

    private static boolean plain(StepMap.Step step) {
        return step.doors.isEmpty() && !step.swims && (step.to.stands() || step.to.hangs());
    }

    private double speed(StepArrival at) {
        return springs(at.node) ? at.player.motionY : StepLand.JUMP;
    }

    private boolean springs(StepLand.Node node) {
        return StepBounces.springs(node) || node == board.start.node && board.start.springs();
    }

    boolean tried(StepMap.Step step) {
        return misses.containsKey(StepRoad.key(step));
    }

    private static double lands(StepMap.Step step, double speed) {
        return !StepBounces.springs(step.to) ? StepLand.JUMP : StepBounces.springs(step.from) ? StepBounces.strength(speed, step.to.height - step.from.height) : step.bounce;
    }
}
