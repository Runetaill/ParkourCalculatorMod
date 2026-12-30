package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepRoadLeaps {

    private static final double FARTHEST = 45.0;
    private static final double STRAIGHT = 15.0;
    private static final int MOST_TICKS = 70;
    private static final int MOST_STARTS = 10;
    private static final int MOST_LINES = 40;
    private static final int NOWHERE = Integer.MIN_VALUE;
    private static final int PER_LEAP = 8;
    private static final long PER_START = 700_000_000L;
    private static final long PER_SPOT = 500_000_000L;
    private static final long PER_CHAIN = 100_000_000L;
    private static final long MOST_CHAINS = 3_000_000_000L;
    private static final int MOST_RESTS = 4;
    private static final int MOST_SIDES = 40;
    private static final double SIDE_NEAR = 4.5;
    private static final double SIDE_PER_TICK = 1.5;
    private static final long PER_SIDE = 80_000_000L;
    private static final long MOST_ASIDE = 3_000_000_000L;
    private static final long FIRST_SLICE = 200_000_000L;
    private static final long FIRST_CHAIN = 100_000_000L;
    private static final int SPOTS = 3;
    private static final int DEEPEST = 2;
    private static final int OWN_HOPS = 3;
    private static final int OFF_PLAN = 4;
    private static final int EDGE_WAITS = 4;
    private static final double SAME = 1.0e-6;
    private static final long MOST_STILL = 16_000_000_000L;
    private static final long MOST_GROWN = Math.min(50_000L, Runtime.getRuntime().maxMemory() / 48_000L);
    private static final long FIRST = 15_000_000_000L;
    private static final int SHARE = 8;
    private static final long MOST_NANOS = 10_000_000_000L;
    private static final long PER_TURN = 4_000_000_000L;
    private static final long MOST_HASTY = 7_000_000_000L;
    private static final int HASTE = 3;
    private static final long PER_LINE = 1_500_000_000L;
    private static final double FARTHEST_LINE = 80.0;
    private static final int MOST_LEGS = 6;
    private static final int MOST_LOOSE = 2;
    private static final int MOST_SLIMES = 2;
    private static final int MOST_ASKED = 4;
    private static final double GRADES = 20.0;
    private static final double SPARE = 0.02;

    interface Lands {
        void lands(StepLand.Node from, FastPlayer rest, StepArrival at);
    }

    private final StepGround ground;
    private final FastWorld world;
    private final FastPlayer like;
    private final BooleanSupplier over;
    private final Deque<StepMap.Step> open = new ArrayDeque<StepMap.Step>();
    private final Deque<StepMap.Step> halfway = new ArrayDeque<StepMap.Step>();
    private final Deque<StepMap.Step> later = new ArrayDeque<StepMap.Step>();
    private final Map<Long, Integer> rounds = new HashMap<Long, Integer>();
    private final Map<StepMap.Step, Deep> deep = new LinkedHashMap<StepMap.Step, Deep>();
    private final Map<Long, Deep> stands = new LinkedHashMap<Long, Deep>();
    private final Map<Long, Integer> asked = new HashMap<Long, Integer>();
    private final Map<StepMap.Step, List<StepMap.Step>> onward = new HashMap<StepMap.Step, List<StepMap.Step>>();
    private final Map<Long, Long> took = new HashMap<Long, Long>();
    private final Set<List<Number>> begun = new HashSet<List<Number>>();
    private final Set<Long> landed = new HashSet<Long>();
    private final Deque<StepMap.Step> known = new ArrayDeque<StepMap.Step>();
    private final Set<Long> moving = new HashSet<Long>();
    private final Map<Long, StepAsks.Flight> flights = new HashMap<Long, StepAsks.Flight>();
    private final long began = System.nanoTime();
    private int busy;
    private int turns;
    private long spent;

    StepRoadLeaps(StepGround ground, FastWorld world, FastPlayer like, BooleanSupplier over) {
        this.ground = ground;
        this.world = world;
        this.like = like;
        this.over = over;
    }

    synchronized void asks(StepMap.Step step, List<StepMap.Step> plan) {
        if (step.to.slime ? !leavesSlime(step, plan) : !isPlain(step) || step.to.aim) {
            return;
        }
        if (halfway.remove(step)) {
            halfway.addFirst(step);
        } else if (open.remove(step) || asked.merge(StepRoad.key(step), 1, Integer::sum) <= MOST_ASKED) {
            open.addLast(step);
        }
    }

    void lands(StepMap.Step step) {
        lands(step, null);
    }

    synchronized void lands(StepMap.Step step, StepAsks.Flight flight) {
        if (!isPlain(step) || step.to.slime || step.to.aim) {
            return;
        }
        boolean fresh = landed.add(StepRoad.key(step));
        if (flight != null && flights.put(StepRoad.key(step), flight) == null) {
            open.remove(step);
            known.addLast(step);
        } else if (fresh && flight == null && !open.contains(step)) {
            open.add(step);
        }
    }

    private synchronized StepAsks.Flight flight(StepMap.Step step) {
        return flights.remove(StepRoad.key(step));
    }

    private boolean flies(StepMap.Step step, Lands lands) {
        StepAsks.Flight flight = flight(step);
        FastPlayer rest = flight == null ? null : StepPark.rests(world, step.edge, like, new double[]{flight.from.posX, flight.from.posZ});
        StepArrival at = rest == null ? null : flown(step.from, rest, step.to, flight.keys, flight.yaws);
        if (at != null) {
            lands.lands(step.from, rest, at);
        } else if (flight != null && Math.hypot(flight.from.motionX, flight.from.motionZ) > SAME) {
            moves(step);
        }
        return at != null;
    }

    private synchronized void moves(StepMap.Step step) {
        moving.add(StepRoad.key(step));
    }

    synchronized void forgets() {
        asked.clear();
        begun.clear();
        stands.clear();
        took.clear();
        rounds.values().removeIf(round -> round > DEEPEST);
    }

    private synchronized boolean isLanded(StepMap.Step step) {
        return landed.remove(StepRoad.key(step));
    }

    private boolean leavesSlime(StepMap.Step step, List<StepMap.Step> plan) {
        List<StepMap.Step> out = new ArrayList<StepMap.Step>();
        for (StepMap.Step next : plan.subList(plan.indexOf(step) + 1, plan.size())) {
            if (next.from.part == next.to.part) {
                continue;
            }
            out.add(next);
            if (!isPlain(next) && !entersWater(next) || next.beside || out.size() > MOST_SLIMES || next.to.aim) {
                return false;
            }
            if (!next.to.slime) {
                onward.put(step, out);
                return isPlain(step);
            }
        }
        return false;
    }

    private static boolean entersWater(StepMap.Step step) {
        return step.doors.isEmpty() && step.from.slime && step.to.swims() && !step.to.moved();
    }

    private static boolean isPlain(StepMap.Step step) {
        return step.doors.isEmpty() && !step.swims && (step.to.stands() || step.to.hangs()) && !step.to.moved();
    }

    synchronized StepMap.Step next(int hands, Predicate<StepMap.Step> landed, List<Long> ahead) {
        if (!known.isEmpty()) {
            busy++;
            return known.pollFirst();
        }
        if (busy >= Math.max(1, hands / PER_LEAP) || spent > FIRST + (System.nanoTime() - began) / SHARE * hands) {
            return null;
        }
        halfway.removeIf(landed.or(open::contains));
        later.removeIf(landed.or(open::contains));
        deep.keySet().removeIf(landed);
        StepMap.Step planned = turns % OFF_PLAN == OFF_PLAN - 1 ? null : planned(ahead);
        if (planned != null) {
            busy++;
            turns++;
            return planned;
        }
        List<Deque<StepMap.Step>> waits = Stream.of(open, halfway, later).filter(queue -> !queue.isEmpty()).collect(Collectors.toList());
        Deque<StepMap.Step> now = waits.isEmpty() ? open : waits.get(turns % waits.size());
        StepMap.Step out = now == open ? now.pollLast() : first(now, ahead);
        busy += out == null ? 0 : 1;
        turns += out == null ? 0 : 1;
        return out;
    }

    private StepMap.Step planned(List<Long> ahead) {
        StepMap.Step best = null;
        for (long key : ahead) {
            for (Deque<StepMap.Step> queue : Arrays.asList(open, halfway, later)) {
                for (StepMap.Step step : queue) {
                    best = StepRoad.key(step) == key && (best == null || turnsOf(step) < turnsOf(best)) ? step : best;
                }
            }
        }
        open.remove(best);
        halfway.remove(best);
        later.remove(best);
        return best;
    }

    private long turnsOf(StepMap.Step step) {
        Deep first = stands.get(StepRoad.key(step));
        Deep then = deep.get(step);
        return ((first == null ? 0L : first.spent) + (then == null ? 0L : then.spent)) / PER_TURN + rounds.getOrDefault(StepRoad.key(step), 0) * (MOST_STILL / PER_TURN);
    }

    private static StepMap.Step first(Deque<StepMap.Step> queue, List<Long> ahead) {
        for (long key : ahead) {
            for (StepMap.Step step : queue) {
                if (StepRoad.key(step) == key) {
                    queue.remove(step);
                    return step;
                }
            }
        }
        return queue.pollFirst();
    }

    synchronized void drops() {
        busy--;
    }

    private synchronized void again(StepMap.Step step) {
        deep.remove(step);
        if (rounds.merge(StepRoad.key(step), 1, Integer::sum) <= DEEPEST && !later.contains(step)) {
            later.addLast(step);
        }
    }

    private synchronized int round(StepMap.Step step) {
        return rounds.getOrDefault(StepRoad.key(step), 0);
    }

    private synchronized void keeps(StepMap.Step step, Deep open) {
        if (open != null && later.contains(step)) {
            deep.put(step, open);
        }
    }

    private synchronized Deep takes(StepMap.Step step) {
        return deep.remove(step);
    }

    private synchronized void keeps(long key, Deep open) {
        if (open != null) {
            stands.put(key, open);
            fits();
        }
    }

    private void fits() {
        List<Deep> all = new ArrayList<Deep>(stands.values());
        all.addAll(deep.values());
        long grown = all.stream().mapToLong(Deep::grown).sum();
        for (Iterator<Deep> oldest = all.iterator(); oldest.hasNext() && grown > HeapFloor.room(MOST_GROWN); ) {
            Deep one = oldest.next();
            grown -= one.grown();
            one.forgets();
        }
    }

    private static boolean lands(StepArrival at, Lands lands) {
        if (at != null) {
            lands.lands(at.before.node, at.before.player, at);
        }
        return at != null;
    }

    private synchronized void rests(StepMap.Step step, Deep open) {
        deep.put(step, open);
        fits();
        if (!later.contains(step)) {
            later.addFirst(step);
        }
    }

    private synchronized void ends(long since) {
        busy--;
        spent += StepClock.nanos() - since;
    }

    boolean leaps(StepMap steps, StepMap.Step step, IntPredicate reached, Lands lands) {
        long now = StepClock.nanos();
        long since = now - took(step);
        boolean stood = false;
        BooleanSupplier ends = () -> over.getAsBoolean() || StepClock.nanos() - now > PER_TURN;
        int tries = 0;
        int landed = 0;
        boolean joined = false;
        boolean quick = isLanded(step);
        if (quick && flies(step, lands)) {
            ends(StepClock.nanos());
            StepRoad.says("ROAD leaps %s > %s as checked", StepRoad.at(step.from), StepRoad.at(step.to));
            return true;
        }
        Deep first = null;
        if (!quick && round(step) > 0 && after(step).isEmpty()) {
            return deeper(steps, step, lands);
        }
        try {
            HopScenes scenes = HopScenes.narrow();
            List<StepMap.Step> after = after(step);
            Deep stands = after.isEmpty() ? stands(steps, scenes, step) : null;
            boolean fresh = stands != null && !stands.isThrough();
            StepArrival still = fresh ? stands.lands(now, PER_TURN) : null;
            keeps(StepRoad.key(step), stands);
            if (still == null && fresh && !stands.isThrough() && !over.getAsBoolean()) {
                StepRoad.says("ROAD leaps %s > %s waits after %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), stands.spent / 1.0e9);
                waits(step);
                return true;
            }
            tries += fresh && still == null ? 1 : 0;
            since = StepClock.nanos() - took(step);
            stood = true;
            if (still != null) {
                landed++;
                joined = true;
                tries++;
                StepRoad.says("ROAD start on %s at %.3f %.3f lands on %s", StepRoad.at(still.before.node), still.before.player.posX, still.before.player.posZ, StepRoad.at(still.node));
                lands.lands(still.before.node, still.before.player, still);
            }
            first = still == null ? stands : null;
            boolean ready = still != null || quick;
            for (StepLand.Node from : ready ? new ArrayList<StepLand.Node>() : sides(steps, step)) {
                FastPlayer rest = landed >= MOST_LOOSE || StepClock.nanos() - since > MOST_ASIDE || ends.getAsBoolean() || !beginsAside(from, step.to) ? null : StepPark.rests(world, ground, from, like);
                StepArrival at = rest == null ? null : hops(scenes, from, rest, step.to, PER_SIDE);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed++;
                    joined |= reached.test(from.part);
                    StepRoad.says("ROAD side way from %s lands on %s, %d ticks", StepRoad.at(from), StepRoad.at(at.node), at.tick);
                    lands.lands(from, rest, at);
                }
            }
            List<List<StepMap.Step>> lines = ready ? new ArrayList<List<StepMap.Step>>() : lines(steps, step, after);
            lines.sort(Comparator.comparing(line -> !reached.test(line.get(0).from.part)));
            for (List<StepMap.Step> line : lines) {
                StepLand.Node from = line.get(0).from;
                boolean known = reached.test(from.part);
                StepArrival at = joined || !known && landed >= MOST_LOOSE || StepClock.nanos() - since > MOST_CHAINS || ends.getAsBoolean() || !begins(line, step, 0) ? null : chains(scenes, line);
                if (at != null) {
                    landed++;
                    tries++;
                    joined |= known;
                    StepRoad.says("ROAD chain of %d jumps from %s lands on %s, %d ticks, known %b", line.size(), StepRoad.at(from), StepRoad.at(at.node), at.tick, known);
                    lands.lands(from, at.before.player, at);
                }
            }
            for (int i = 0; i < lines.size() + Math.min(MOST_STARTS, lines.size()); i++) {
                boolean hasty = i < lines.size();
                List<StepMap.Step> line = lines.get(i % lines.size());
                StepLand.Node from = line.get(0).from;
                boolean known = reached.test(from.part);
                FastPlayer rest = joined || !known && landed >= MOST_LOOSE || StepClock.nanos() - since > (hasty ? MOST_HASTY : MOST_NANOS) || ends.getAsBoolean() || !begins(line, step, hasty ? HASTE : 1) ? null : StepPark.rests(world, ground, from, like);
                StepArrival at = rest == null ? null : lines(scenes, rest, line, line.size() - 2 - after.size(), hasty);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed++;
                    joined |= known;
                    StepRoad.says("ROAD line of %d jumps from %s lands on %s, %d ticks, known %b", line.size(), StepRoad.at(from), StepRoad.at(at.node), at.tick, known);
                    lands.lands(from, rest, at);
                }
            }
            for (StepLand.Node from : landed > 0 ? new ArrayList<StepLand.Node>() : starts(steps, step)) {
                FastPlayer rest = landed > 0 || StepClock.nanos() - since > MOST_NANOS || !after.isEmpty() || ends.getAsBoolean() || !begins(from, step.to) ? null : StepPark.rests(world, ground, from, like);
                StepArrival at = rest == null ? null : leaps(scenes, from, rest, step.to);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed++;
                    lands.lands(from, rest, at);
                }
            }
        } finally {
            ends(quick ? StepClock.nanos() : now);
            synchronized (this) {
                took.put(StepRoad.key(step), stood ? StepClock.nanos() - since : took(step));
            }
        }
        if (landed == 0 && !quick && StepClock.nanos() - now > PER_TURN && StepClock.nanos() - since < MOST_NANOS && !over.getAsBoolean()) {
            StepRoad.says("ROAD leaps %s > %s halfway, %d starts, %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), tries, (StepClock.nanos() - since) / 1.0e9);
            waits(step);
            return true;
        }
        StepRoad.says("ROAD leaps %s > %s %s, %d starts, %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), landed > 0 ? "lands" : "misses", tries, (StepClock.nanos() - since) / 1.0e9);
        if (landed == 0 && quick) {
            waits(step);
        } else if (landed == 0 && after(step).isEmpty()) {
            again(step);
            if (first != null) {
                first.most += MOST_NANOS << 1;
            }
            keeps(step, first);
        }
        return landed > 0 || tries == 0 || quick || over.getAsBoolean();
    }

    private boolean deeper(StepMap steps, StepMap.Step step, Lands lands) {
        long now = StepClock.nanos();
        int round = round(step);
        Deep open = takes(step);
        boolean landed = false;
        try {
            open = open == null ? deep(steps, step, MOST_NANOS << round) : open;
            landed = lands(open.lands(now, PER_TURN), lands);
        } finally {
            ends(now);
        }
        if (over.getAsBoolean()) {
            return true;
        }
        if (!landed && !open.isThrough()) {
            rests(step, open);
            return true;
        }
        StepRoad.says("ROAD leaps %s > %s %s, round %d, %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), landed ? "lands" : "misses", round, open.spent / 1.0e9);
        if (!landed) {
            again(step);
        }
        return landed;
    }

    private Deep deep(StepMap steps, StepMap.Step step, long most) {
        Deque<Try> tries = new ArrayDeque<Try>();
        HopScenes scenes = HopScenes.narrow();
        for (StepLand.Node from : starts(steps, step)) {
            Set<List<Double>> spots = new HashSet<List<Double>>();
            for (int spot = 0; spot < SPOTS; spot++) {
                FastPlayer rest = StepPark.rests(world, ground, from, like, step.to, spot);
                if (rest != null && spots.add(Arrays.asList(rest.posX, rest.posZ))) {
                    tries.add(new Try(scenes, from, rest, step, 0));
                }
            }
        }
        return new Deep(most, tries);
    }

    final class Deep {
        private long most;
        private final Deque<Try> tries;
        private long spent;

        private Deep(long most, Deque<Try> tries) {
            this.most = most;
            this.tries = tries;
        }

        private long grown() {
            return tries.stream().mapToLong(Try::grown).sum();
        }

        private void forgets() {
            tries.forEach(one -> one.search = null);
        }

        boolean isThrough() {
            return tries.isEmpty() || spent > most;
        }

        StepArrival lands(long since, long turn) {
            long before = spent - (StepClock.nanos() - since);
            while (!isThrough() && !over.getAsBoolean() && StepClock.nanos() - since < turn) {
                Try now = Collections.min(tries, Comparator.comparingLong(Try::rank));
                tries.remove(now);
                now.runs(HeapFloor.room(MOST_GROWN) - grown());
                spent = before + StepClock.nanos() - since;
                if (now.landing != null) {
                    StepRoad.says("ROAD lands %s > %s with %d hops before, slice %.1f s, after %.1f s", StepRoad.at(now.from), StepRoad.at(now.to), now.hops, now.slice / 2.0e9, spent / 1.0e9);
                    tries.clear();
                    return now.landing;
                }
                if (!now.ended) {
                    tries.addLast(now);
                }
                if (now.isFull()) {
                    tries.remove(Collections.max(tries, Comparator.comparingLong(Try::grown)));
                }
            }
            return null;
        }
    }

    private final class Try {
        private final StepLand.Node from;
        private final FastPlayer rest;
        private final HopScenes scenes;
        private final StepMap.Step step;
        private final StepLand.Node to;
        private final int hops;
        private HopSearch search;
        private StepArrival landing;
        private StepClock clock = StepClock.after(0L);
        private long slice;
        private long most;
        private int turns;
        private boolean ended;
        private int later;

        private Try(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepMap.Step step, int hops) {
            this.scenes = scenes;
            this.from = from;
            this.rest = rest;
            this.step = step;
            this.to = step.to;
            this.hops = hops;
            this.slice = hops == 0 ? FIRST_SLICE : FIRST_CHAIN;
        }

        private HopSearch begins() {
            HopSearch out = new HopSearch(scenes, true, new FastWorld[]{world}, rest.copy(), StepAsks.goal(to), this::rests, (keys, yaws, line) -> {
                landing = landing == null ? flown(from, rest, to, keys.clone(), yaws.clone()) : landing;
                return true;
            });
            out.shorterThan(MOST_TICKS);
            return out;
        }

        private boolean rests() {
            return landing != null || over.getAsBoolean() || clock.over() || isFull();
        }

        private long rank() {
            return 2L * turns + later;
        }

        private long grown() {
            return search == null ? 0L : search.grown;
        }

        private boolean isFull() {
            return !ended && grown() > most;
        }

        private void runs(long mostGrown) {
            most = mostGrown;
            clock = StepClock.after(slice);
            slice *= 2;
            turns++;
            if (hops > 0) {
                ended = chains();
                return;
            }
            landing = search == null ? glides(from, rest, to) : null;
            search = search == null && landing == null ? begins() : search;
            ended = landing != null || search.run(this::rests);
        }

        private boolean chains() {
            List<HopGoal> places = new ArrayList<HopGoal>(Collections.nCopies(hops + 1, StepAsks.goal(step.edge)));
            places.add(StepAsks.goal(to));
            HopChain.lands(scenes, world, rest.copy(), places, this::rests, (keys, yaws, line) -> {
                landing = landing == null ? flown(from, rest, to, keys.clone(), yaws.clone()) : landing;
                return landing != null;
            }, HopChain.ROUNDS);
            return landing != null || !rests();
        }
    }

    private List<StepLand.Node> sides(StepMap steps, StepMap.Step step) {
        StepLand.Node to = step.to;
        if (!after(step).isEmpty() || !to.stands() || to.slime) {
            return new ArrayList<StepLand.Node>();
        }
        double own = steps.left(to);
        Map<Integer, StepLand.Node> best = new HashMap<Integer, StepLand.Node>();
        for (StepLand.Node from : steps.nodes()) {
            double fall = from.height - to.height;
            if (fall < -StepLand.JUMP * 3.0 || Math.hypot(from.x - to.x, from.z - to.z) > SIDE_NEAR + SIDE_PER_TICK * Math.sqrt(Math.max(0.0, fall))) {
                continue;
            }
            double left = steps.left(from);
            if (from.part != step.from.part && from.part != to.part && from.stands() && !from.slime && !from.moved() && left > own && left < StepMap.NEVER) {
                best.merge(from.part, from, (x, y) -> steps.left(x) <= steps.left(y) ? x : y);
            }
        }
        return best.values().stream().sorted(Comparator.comparingDouble(steps::left)).limit(MOST_SIDES).collect(Collectors.toList());
    }

    private synchronized long took(StepMap.Step step) {
        return took.getOrDefault(StepRoad.key(step), 0L) >= MOST_NANOS ? 0L : took.getOrDefault(StepRoad.key(step), 0L);
    }

    synchronized void waits(StepMap.Step step) {
        if (!open.contains(step) && !halfway.contains(step)) {
            halfway.addLast(step);
        }
    }

    private synchronized boolean begins(List<StepMap.Step> line, StepMap.Step step, int kind) {
        List<Number> out = new ArrayList<Number>();
        out.add(StepRoad.key(step));
        out.add(kind);
        line.forEach(leg -> out.add(leg.from.part));
        return begun.add(out);
    }

    private synchronized boolean begins(StepLand.Node from, StepLand.Node to) {
        return begun.add(Arrays.<Number>asList(from.part, to.part));
    }

    private synchronized boolean beginsAside(StepLand.Node from, StepLand.Node to) {
        return begun.add(Arrays.<Number>asList(from.part, to.part, 0));
    }

    private Deep stands(StepMap steps, HopScenes scenes, StepMap.Step step) {
        boolean fresh;
        boolean moves;
        synchronized (this) {
            fresh = !stands.containsKey(StepRoad.key(step));
            moves = moving.contains(StepRoad.key(step));
        }
        Deep out = stands(scenes, step);
        if (fresh) {
            begins(step.from, step.to);
            Deep back = deep(steps, step, MOST_STILL);
            back.tries.forEach(one -> one.later = moves ? -1 : 1);
            out.tries.addAll(back.tries);
        }
        return out;
    }

    Deep stands(HopScenes scenes, StepMap.Step step) {
        synchronized (this) {
            Deep known = stands.remove(StepRoad.key(step));
            if (known != null) {
                return known;
            }
        }
        Deque<Try> tries = new ArrayDeque<Try>();
        for (double[] spot : standing(step)) {
            double[] inside = StepAsks.inside(step.edge, spot[0], spot[1]);
            boolean later = inside != null && Math.hypot(inside[0] - spot[0], inside[1] - spot[1]) > SAME;
            FastPlayer rest = StepPark.rests(world, step.edge, like, spot);
            StepLand.Node under = rest == null ? null : ground.under(rest, world);
            for (int hops = 0; under != null && under.part == step.from.part && hops <= OWN_HOPS; hops += OWN_HOPS) {
                Try one = new Try(scenes, step.from, rest, step, hops);
                one.later = later ? EDGE_WAITS : 0;
                tries.add(one);
            }
        }
        return new Deep(MOST_STILL, tries);
    }

    private List<double[]> standing(StepMap.Step step) {
        if (!step.from.stands() || step.from.slime || step.from.moved()) {
            return new ArrayList<double[]>();
        }
        List<double[]> edge = new ArrayList<double[]>(StepAsks.spots(world, step.edge, step.to));
        edge.sort(Comparator.comparingDouble(spot -> -Math.hypot(spot[0] - step.to.x, spot[1] - step.to.z)));
        List<double[]> out = new ArrayList<double[]>();
        for (double[] spot : edge) {
            double[] inside = StepAsks.inside(step.edge, spot[0], spot[1]);
            out.add(inside == null ? spot : inside);
        }
        edge.stream().filter(spot -> StepAsks.inside(step.edge, spot[0], spot[1]) != null).forEach(out::add);
        return out;
    }

    private StepArrival chains(HopScenes scenes, List<StepMap.Step> line) {
        StepLand.Node from = line.get(0).from;
        if (!from.stands() || from.slime || from.moved()) {
            return null;
        }
        List<double[]> spots = new ArrayList<double[]>(StepAsks.spots(world, from, line.get(line.size() - 1).to));
        spots.sort(Comparator.comparingDouble(spot -> -Math.hypot(spot[0] - line.get(0).to.x, spot[1] - line.get(0).to.z)));
        for (double[] spot : spots.subList(0, Math.min(MOST_RESTS, spots.size()))) {
            FastPlayer rest = over.getAsBoolean() ? null : StepPark.rests(world, from, like, spot);
            StepLand.Node under = rest == null ? null : ground.under(rest, world);
            StepArrival at = under == null || under.part != from.part ? null : chains(scenes, rest, line);
            if (at != null) {
                return at;
            }
        }
        return null;
    }

    private StepArrival chains(HopScenes scenes, FastPlayer rest, List<StepMap.Step> line) {
        StepClock clock = StepClock.after(PER_CHAIN);
        StepArrival[] out = {null};
        List<HopGoal> places = new ArrayList<HopGoal>();
        places.add(StepAsks.goal(line.get(0).from));
        line.forEach(leg -> places.add(StepAsks.goal(leg.to)));
        HopChain.lands(scenes, world, rest.copy(), places, () -> over.getAsBoolean() || clock.over(), (keys, yaws, end) -> {
            out[0] = flown(line.get(0).from, rest, line.get(line.size() - 1).to, keys.clone(), yaws.clone());
            return out[0] != null;
        });
        return out[0];
    }

    private StepArrival leaps(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepLand.Node to) {
        StepArrival glided = glides(from, rest, to);
        return glided != null ? glided : hops(scenes, from, rest, to, PER_START);
    }

    private StepArrival glides(StepLand.Node from, FastPlayer rest, StepLand.Node to) {
        StepArrival at = StepAsks.glides(world, new StepArrival(from, rest), to);
        return at == null ? null : flown(from, rest, to, at.keys, at.yaws);
    }

    private StepArrival hops(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepLand.Node to, long nanos) {
        StepClock clock = StepClock.after(nanos);
        StepArrival[] out = {null};
        BooleanSupplier ends = () -> out[0] != null || over.getAsBoolean() || clock.over();
        HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, rest.copy(), StepAsks.goal(to), ends, (keys, yaws, line) -> {
            out[0] = out[0] == null ? flown(from, rest, to, keys.clone(), yaws.clone()) : out[0];
            return true;
        });
        search.shorterThan(MOST_TICKS);
        search.run(ends);
        return out[0];
    }

    private StepArrival lines(HopScenes scenes, FastPlayer rest, List<StepMap.Step> line, int kept, boolean hasty) {
        int haste = hasty ? HASTE : 1;
        StepClock clock = StepClock.after(PER_LINE / haste);
        StepArrival at = new StepRoadLine(scenes, world, line, haste, kept, () -> over.getAsBoolean() || clock.over()).lands(new StepArrival(line.get(0).from, rest));
        return at == null ? null : flown(line.get(0).from, rest, line.get(line.size() - 1).to, at.allKeys(), at.allYaws());
    }

    private synchronized List<StepMap.Step> after(StepMap.Step step) {
        return onward.getOrDefault(step, new ArrayList<StepMap.Step>());
    }

    static List<List<StepMap.Step>> lines(StepMap steps, StepMap.Step step, List<StepMap.Step> after) {
        PriorityQueue<Leg> next = new PriorityQueue<Leg>(Comparator.comparingDouble((Leg leg) -> leg.ticks));
        Set<List<Integer>> done = new HashSet<List<Integer>>();
        Map<List<Integer>, Leg> found = new HashMap<List<Integer>, Leg>();
        Leg last = null;
        double wanted = 0.0;
        for (int i = after.size(); i >= 0; i--) {
            StepMap.Step leg = i == 0 ? step : after.get(i - 1);
            wanted = needs(leg, wanted);
            last = new Leg(leg, last, wanted, 0.0, false);
        }
        if (wanted >= StepMap.NEVER) {
            return new ArrayList<List<StepMap.Step>>();
        }
        Leg first = last;
        next.add(first);
        while (!next.isEmpty()) {
            Leg leg = next.poll();
            StepLand.Node at = leg.step.from;
            if (!done.add(Arrays.asList(at.id, (int) (GRADES * leg.needs), leg.via))) {
                continue;
            }
            if (leg != first && at.part != step.from.part && at.part != step.to.part && at.stands() && !at.slime && !at.moved()) {
                found.putIfAbsent(Arrays.asList(leg.via, at.part), leg);
            }
            for (StepMap.Step into : steps.into(at)) {
                double needs = into.from.part == at.part ? leg.needs : needs(into, leg.needs);
                double ticks = leg.ticks + into.ticks;
                if (ticks <= FARTHEST_LINE && needs < StepMap.NEVER && into.doors.isEmpty() && !into.swims && !(into.beside && leg.needs > 0.0 && into.from.part != at.part)) {
                    Leg before = new Leg(into, leg, needs, ticks, true);
                    if (before.legs <= MOST_LEGS + after.size()) {
                        next.add(before);
                    }
                }
            }
        }
        List<List<StepMap.Step>> out = new ArrayList<List<StepMap.Step>>();
        Map<Integer, Integer> ranks = new HashMap<Integer, Integer>();
        Map<Leg, Integer> turns = new HashMap<Leg, Integer>();
        List<Leg> all = found.values().stream().sorted(Comparator.comparingDouble(leg -> leg.ticks - STRAIGHT * straight(leg.step.from, step))).collect(Collectors.toList());
        all.forEach(leg -> turns.put(leg, ranks.merge(leg.via, 1, Integer::sum)));
        all.stream().sorted(Comparator.comparing(turns::get)).limit(MOST_LINES).forEach(leg -> out.add(leg.line()));
        return out;
    }

    private static double needs(StepMap.Step into, double wanted) {
        boolean springs = StepBounces.springs(into.from);
        double least = springs ? into.needs() : 0.0;
        if (wanted <= 0.0) {
            return least;
        }
        if (into.bounce < wanted - SPARE) {
            return StepMap.NEVER;
        }
        if (!springs) {
            return 0.0;
        }
        double out = Math.max(least, StepLand.JUMP);
        while (out <= into.from.bounce + SPARE && StepBounces.strength(out, into.to.height - into.from.height) < wanted - SPARE) {
            out += SPARE;
        }
        return out > into.from.bounce + SPARE ? StepMap.NEVER : out;
    }

    private static final class Leg {
        final StepMap.Step step;
        final Leg next;
        final double needs;
        final double ticks;
        final int legs;
        final int via;

        Leg(StepMap.Step step, Leg next, double needs, double ticks, boolean back) {
            this.step = step;
            this.next = next;
            this.needs = needs;
            this.ticks = ticks;
            this.legs = (next == null ? 0 : next.legs) + (jumps() ? 1 : 0);
            this.via = next != null && next.via != NOWHERE ? next.via : back && jumps() ? step.from.part : NOWHERE;
        }

        private boolean jumps() {
            return !step.beside && step.from.part != step.to.part;
        }

        List<StepMap.Step> line() {
            List<StepMap.Step> out = new ArrayList<StepMap.Step>();
            for (Leg leg = this; leg != null; leg = leg.next) {
                if (leg.jumps()) {
                    out.add(leg.step);
                }
            }
            return out;
        }
    }

    StepArrival flown(StepLand.Node from, FastPlayer rest, StepLand.Node to, int[] keys, float[] yaws) {
        FastPlayer player = rest.copy();
        Movement189 movement = Movement189.on(world);
        for (int i = 0; i < keys.length; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
        }
        StepLand.Node under = ground.under(player, world);
        boolean slips = to.hangs() && !StepWorlds.holds(new FastWorld[]{world}, player);
        return slips || under == null || under.part != to.part ? null : new StepArrival(new StepArrival(from, rest), to, player, keys, yaws);
    }

    private static List<StepLand.Node> starts(StepMap steps, StepMap.Step step) {
        Map<Integer, Double> ticks = new HashMap<Integer, Double>();
        Map<Integer, StepLand.Node> found = new HashMap<Integer, StepLand.Node>();
        Set<Integer> done = new HashSet<Integer>();
        PriorityQueue<StepLand.Node> next = new PriorityQueue<StepLand.Node>(Comparator.comparingDouble((StepLand.Node node) -> ticks.get(node.id)));
        ticks.put(step.from.id, 0.0);
        next.add(step.from);
        while (!next.isEmpty()) {
            StepLand.Node at = next.poll();
            if (!done.add(at.id)) {
                continue;
            }
            if (at.part != step.to.part && at.stands() && !at.slime && !at.moved()) {
                found.putIfAbsent(at.part, at);
            }
            for (StepMap.Step into : steps.into(at)) {
                double all = ticks.get(at.id) + into.ticks;
                if (all <= FARTHEST && into.doors.isEmpty() && !into.swims && !done.contains(into.from.id) && all < ticks.getOrDefault(into.from.id, StepMap.NEVER)) {
                    next.remove(into.from);
                    ticks.put(into.from.id, all);
                    next.add(into.from);
                }
            }
        }
        List<StepLand.Node> out = new ArrayList<StepLand.Node>(found.values());
        out.sort(Comparator.comparingDouble(node -> node.part == step.from.part ? -StepMap.NEVER : ticks.get(node.id) - STRAIGHT * straight(node, step)));
        return out.subList(0, Math.min(MOST_STARTS, out.size()));
    }

    private static double straight(StepLand.Node node, StepMap.Step step) {
        double ax = step.from.x - node.x;
        double az = step.from.z - node.z;
        double bx = step.to.x - step.from.x;
        double bz = step.to.z - step.from.z;
        double both = Math.hypot(ax, az) * Math.hypot(bx, bz);
        return both == 0.0 ? 0.0 : (ax * bx + az * bz) / both;
    }
}
