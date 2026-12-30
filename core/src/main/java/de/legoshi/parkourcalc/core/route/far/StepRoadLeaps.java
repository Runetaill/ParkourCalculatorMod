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
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.Predicate;
import java.util.stream.Collectors;

final class StepRoadLeaps {

    private static final double FARTHEST = 45.0;
    private static final double STRAIGHT = 15.0;
    private static final double REACHED = 15.0;
    private static final int MOST_TICKS = 70;
    private static final int MOST_STARTS = 10;
    private static final int MOST_LINES = 40;
    private static final double LEAST_ROOM = 4.0;
    private static final double MOST_ROOM = 8.0;
    private static final long PER_ROOMY_CHAIN = 250_000_000L;
    private static final int NOWHERE = Integer.MIN_VALUE;
    private static final int PER_LEAP = 2;
    private static final int FIRST_LOOKS = 2;
    private static final long PER_START = 700_000_000L;
    private static final long PER_SPOT = 500_000_000L;
    private static final long PER_CHAIN = 100_000_000L;
    private static final long MOST_CHAINS = 3_000_000_000L;
    private static final long FIRST_CHAINS = 1_200_000_000L;
    private static final int MOST_RESTS = 4;
    private static final int MOST_SIDES = 40;
    private static final double SIDE_NEAR = 4.5;
    private static final double SIDE_PER_TICK = 1.5;
    private static final long PER_SIDE = 80_000_000L;
    private static final long MOST_ASIDE = 5_000_000_000L;
    private static final long FIRST_SLICE = 100_000_000L;
    private static final int SPOTS = 3;
    private static final int DEEPEST = 2;
    private static final long MOST_GROWN = Math.min(50_000L, Runtime.getRuntime().maxMemory() / 48_000L);
    private static final long FIRST = 15_000_000_000L;
    private static final int SHARE = 4;
    private static final int MOST_AHEAD = 2;
    private static final int NEXT = 3;
    private static final long MOST_NANOS = 10_000_000_000L;
    private static final long PER_TURN = 2_500_000_000L;
    private static final long SOON = 8_000_000_000L;
    private static final double WELL_INSIDE = 0.15;
    private static final long OWN_FIRST = 3_000_000_000L;
    private static final long SOON_IN_DOUBT = 3_000_000_000L;
    private static final long LOOKS = 1_000_000_000L;
    private static final long MOST_HASTY = 7_000_000_000L;
    private static final int HASTE = 3;
    private static final long PER_LINE = 1_500_000_000L;
    private static final double FARTHEST_LINE = 80.0;
    private static final int MOST_LEGS = 6;
    private static final int MOST_VIAS = 3;
    private static final int MOST_LOOSE = 2;
    private static final int MOST_SLIMES = 2;
    private static final int MOST_ASKED = 4;
    private static final double GRADES = 20.0;
    private static final double SPARE = 0.02;
    private static final long PER_BOUNCE = 150_000_000L;
    private static final long THROWING = 800_000_000L;
    private static final int URGENT = 1;
    private static final long AROUND = 1_000_000_000L;
    private static final int ROUNDS_AROUND = 3;
    private static final int ROUNDS_APART = 1_000;
    private static final int MOST_LOOKS = 3;
    private static final int THROWS_PER_SPOT = 400;
    private static final long HARD = 2_000_000_000L;
    private static final int MOST_CONTACTS = 8;
    private static final long MENDING = 2_000_000_000L;
    private static final long STARTING = 2_000_000_000L;
    private static final long RUNNING_IN = 2_500_000_000L;
    private static final long BOUNCING_IN = 4_000_000_000L;
    private static final int MOST_RUNS_IN = 2;
    private static final int MOST_RUN_LEGS = 4;
    private static final double RUN_ROOM = 1.5;
    private static final double RUN_ASIDE = 0.9;
    private static final double[] RUN_ASIDES = {0.0, 0.3, -0.3, 0.7, -0.7};
    private static final double RUN_REACH = 14.0;
    private static final double RUN_STEP = 0.2;
    private static final double RUN_UP = 3.2;

    private static final long CLIMBING = 1_000_000_000L;
    private static final int FLIGHTS = 40_000;
    private static final int LONG_FLIGHTS = 120_000;
    private static final int MOST_CLIMBS = 12;
    private static final int MOST_SPOTS = 3;
    private static final int RUN_TICKS = 24;
    private static final int MOST_CLIMBED = 110;
    private static final int LEAST_ROUNDS = 2;

    interface Lands {
        void lands(StepLand.Node from, FastPlayer rest, StepArrival at);
    }

    private final Set<List<Long>> ownAsked = new HashSet<List<Long>>();
    private BiPredicate<StepMap.Step, Integer> front = (step, part) -> false;
    private final Map<Long, Integer> thrown = new ConcurrentHashMap<Long, Integer>();
    private final StepGround ground;
    private final FastWorld world;
    private final FastPlayer like;
    private final BooleanSupplier over;
    private final Deque<StepMap.Step> open = new ArrayDeque<StepMap.Step>();
    private final Deque<StepMap.Step> later = new ArrayDeque<StepMap.Step>();
    private final Map<Long, Integer> rounds = new HashMap<Long, Integer>();
    private final Map<StepMap.Step, Deep> deep = new LinkedHashMap<StepMap.Step, Deep>();
    private final Map<Long, Integer> asked = new HashMap<Long, Integer>();
    private final Map<StepMap.Step, List<StepMap.Step>> onward = new HashMap<StepMap.Step, List<StepMap.Step>>();
    private final Map<Long, Long> took = new HashMap<Long, Long>();
    private final Map<Long, Long> looked = new HashMap<Long, Long>();
    private final Set<List<Number>> begun = new HashSet<List<Number>>();
    private final Set<Long> landed = new HashSet<Long>();
    private final Set<Long> solved = new HashSet<Long>();
    private final Map<Thread, Turn> running = new HashMap<Thread, Turn>();
    private final Map<Long, Long> sought = new HashMap<Long, Long>();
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
        if (!open.contains(step) && asked.merge(StepRoad.key(step), 1, Integer::sum) <= MOST_ASKED) {
            open.add(step);
        }
    }

    synchronized void lands(StepMap.Step step) {
        if (round(step) == 0 && isPlain(step) && !step.to.slime && !step.to.aim && landed.add(StepRoad.key(step)) && !open.contains(step)) {
            open.add(step);
        }
    }

    synchronized boolean waits(StepMap.Step step) {
        return round(step) == 0 && open.contains(step);
    }

    synchronized void forgets() {
        asked.clear();
        Set<Long> goesOn = took.keySet().stream().filter(this::isUnderWay).collect(Collectors.toSet());
        begun.removeIf(look -> !goesOn.contains(look.get(0).longValue()));
        took.keySet().retainAll(goesOn);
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

    static boolean isPlain(StepMap.Step step) {
        return step.doors.isEmpty() && !step.swims && (step.to.stands() || step.to.hangs()) && !step.to.moved();
    }

    synchronized StepMap.Step next(int hands, Predicate<StepMap.Step> landed, List<Long> ahead) {
        long most = FIRST + (System.nanoTime() - began) / SHARE * hands;
        StepMap.Step urgent = busy >= Math.max(1, hands / PER_LEAP) + 1 ? null : planned(open, ahead.subList(0, Math.min(URGENT, ahead.size())));
        if (urgent == null && busy < Math.max(FIRST_LOOKS, hands / 2) && spent <= MOST_AHEAD * most) {
            urgent = planned(open.stream().filter(step -> isFree(step) && !solved.contains(StepRoad.key(step)) && !landed.test(step) && round(step) == 0 && took(step) == 0L).collect(Collectors.toCollection(ArrayDeque::new)), ahead);
            open.remove(urgent);
        }
        if (urgent == null && (busy >= Math.max(1, hands / PER_LEAP) || spent > MOST_AHEAD * most)) {
            return null;
        }
        open.removeIf(step -> solved.contains(StepRoad.key(step)));
        later.removeIf(landed.or(open::contains));
        deep.keySet().removeIf(landed);
        StepMap.Step out = urgent != null ? urgent : planned(open, ahead.subList(0, Math.min(NEXT, ahead.size())));
        out = out == null ? planned(later, ahead.subList(0, Math.min(NEXT, ahead.size()))) : out;
        if (out == null && spent <= most) {
            boolean waits = open.isEmpty() || turns % 2 == 1 && !later.isEmpty();
            out = planned(waits ? later : open, ahead);
            out = out == null && !waits ? free(open.descendingIterator()) : out;
            out = out == null ? free(later.iterator()) : out;
        }
        StepMap.Step begun = out == null ? null : begunBeside(out);
        if (begun != null) {
            later.remove(begun);
            open.remove(begun);
            later.addLast(out);
            out = begun;
        }
        busy += out == null ? 0 : 1;
        if (out != null) {
            running.put(Thread.currentThread(), new Turn(out));
        }
        turns += out == null ? 0 : 1;
        return out;
    }

    private StepMap.Step begunBeside(StepMap.Step out) {
        if (round(out) > 0 || deep.containsKey(out) || !after(out).isEmpty()) {
            return null;
        }
        for (StepMap.Step step : deep.keySet()) {
            if (isFree(step) && (later.contains(step) || open.contains(step)) && StepRoad.isBeside(step.from, out.from) && StepRoad.isBeside(step.to, out.to)) {
                return step;
            }
        }
        return null;
    }

    private boolean isFree(StepMap.Step step) {
        long key = StepRoad.key(step);
        return running.values().stream().noneMatch(turn -> StepRoad.key(turn.step) == key);
    }

    private StepMap.Step free(Iterator<StepMap.Step> from) {
        while (from.hasNext()) {
            StepMap.Step step = from.next();
            if (isFree(step)) {
                from.remove();
                return step;
            }
        }
        return null;
    }

    private StepMap.Step planned(Deque<StepMap.Step> from, List<Long> ahead) {
        for (long key : ahead) {
            for (StepMap.Step step : from) {
                if (StepRoad.key(step) == key && isFree(step)) {
                    from.remove(step);
                    return step;
                }
            }
        }
        return null;
    }

    synchronized void drops() {
        busy--;
        running.remove(Thread.currentThread());
    }

    private synchronized void again(StepMap.Step step, boolean first) {
        deep.remove(step);
        if (rounds.merge(StepRoad.key(step), 1, Integer::sum) <= DEEPEST && !later.contains(step)) {
            if (first) {
                later.addFirst(step);
            } else {
                later.addLast(step);
            }
        }
    }

    private synchronized int round(StepMap.Step step) {
        return rounds.getOrDefault(StepRoad.key(step), 0);
    }

    private synchronized void keeps(StepMap.Step step, Deep open) {
        if (open != null && later.contains(step)) {
            holds(step, open);
        }
    }

    private synchronized void solves(StepMap.Step step) {
        solved.add(StepRoad.key(step));
    }

    private synchronized Deep takes(StepMap.Step step) {
        return deep.remove(step);
    }

    private synchronized void rests(StepMap.Step step, Deep open) {
        holds(step, open);
        if (!later.contains(step)) {
            later.addFirst(step);
        }
    }

    private void holds(StepMap.Step step, Deep open) {
        deep.put(step, open);
        long grown = deep.values().stream().mapToLong(Deep::grown).sum();
        for (Iterator<Deep> oldest = deep.values().iterator(); oldest.hasNext() && grown > HeapFloor.room(MOST_GROWN); ) {
            Deep one = oldest.next();
            grown -= one.grown();
            one.forgets();
        }
    }

    private synchronized void ends(long since) {
        busy--;
        Turn turn = running.remove(Thread.currentThread());
        spent += StepClock.nanos() - since;
        if (turn != null) {
            sought.merge(StepRoad.key(turn.step), StepClock.nanos() - since, Long::sum);
        }
    }

    boolean leaps(StepMap steps, StepMap.Step step, IntPredicate reached, Lands lands) {
        boolean quick = isLanded(step);
        if (!quick && (took(step) > 0L || round(step) > 0) && after(step).isEmpty() && looksAgain(step, lands)) {
            return true;
        }
        if (!quick && round(step) > 0 && after(step).isEmpty()) {
            return deeper(steps, step, reached, lands);
        }
        long before = StepClock.nanos();
        Parts parts = new Parts(step);
        if (!quick && took(step) == 0L && after(step).isEmpty() && (parts.took("climbs", climbs(steps, step, reached, lands)) || parts.took("throws", throwsOnto(steps, step, reached, lands)) || parts.took("runs in", runsIn(steps, step, lands, RUNNING_IN / SHARE)) || parts.took("every spot", throwsAround(step, AROUND, 0, ROUNDS_AROUND, lands)))) {
            ends(before);
            return true;
        }
        long now = StepClock.nanos();
        synchronized (this) {
            spent += now - before;
        }
        long since = now - took(step);
        BooleanSupplier ends = () -> over.getAsBoolean() || StepClock.nanos() - before > PER_TURN;
        int tries = 0;
        int landed = 0;
        int aside = 0;
        boolean joined = false;
        Deep first = null;
        try {
            HopScenes scenes = HopScenes.narrow();
            List<StepMap.Step> after = after(step);
            StepArrival still = after.isEmpty() && (quick || begins(step.from, step.to)) ? still(scenes, step) : null;
            parts.took("still", still != null);
            if (still != null) {
                landed++;
                joined = reached.test(step.from.part);
                tries++;
                StepRoad.says("ROAD still start at %.3f %.3f lands on %s", still.before.player.posX, still.before.player.posZ, StepRoad.at(still.node));
                lands.lands(step.from, still.before.player, still);
            }
            if (still == null && !quick && after.isEmpty() && since == now && parts.took("starts", startsQuickly(steps, step, reached, lands))) {
                landed++;
                tries++;
                return true;
            }
            if (still == null && !quick && after.isEmpty() && since == now && parts.took("runs in again", runsIn(steps, step, lands, step.from.slime ? BOUNCING_IN : RUNNING_IN))) {
                landed++;
                tries++;
                return true;
            }
            boolean begins = still == null && after.isEmpty() && since == now;
            long turn = before;
            if (begins && !quick) {
                long chaining = StepClock.nanos();
                int chained = chained(scenes, step, sorted(steps, step, after, reached), false, 0, reached, lands, () -> StepClock.nanos() - chaining > FIRST_CHAINS || ends.getAsBoolean()).size();
                landed += chained;
                tries += chained;
                parts.took("first chains", chained > 0);
                if (chained > 0) {
                    return true;
                }
                turn += StepClock.nanos() - chaining;
            }
            boolean own = quick && still == null && after.isEmpty() && asksOwn(steps, step, reached);
            first = own || begins && !quick ? new Deep(steps, step, reached, own ? OWN_FIRST : MOST_NANOS, own) : takes(step);
            boolean soon = still == null && first != null && !first.hadItsTurn() && first.lands(turn, PER_TURN, lands);
            parts.took("deep", soon);
            boolean goesOn = !soon && first != null && !first.hadItsTurn();
            long lined = since + looks(step, begins || still != null || soon || goesOn ? StepClock.nanos() - now : 0L);
            landed += soon ? 1 : 0;
            tries += soon ? 1 : 0;
            boolean ready = still != null || soon || goesOn;
            for (StepLand.Node from : ready ? new ArrayList<StepLand.Node>() : sides(steps, step)) {
                FastPlayer rest = landed >= MOST_LOOSE || StepClock.nanos() - lined > MOST_ASIDE || ends.getAsBoolean() || !beginsAside(from, step.to) ? null : StepPark.rests(world, ground, from, like);
                StepArrival at = rest == null ? null : hops(scenes, from, rest, step, PER_SIDE);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed++;
                    joined |= reached.test(from.part);
                    aside += reached.test(from.part) ? 0 : 1;
                    StepRoad.says("ROAD side way from %s lands on %s, %d ticks", StepRoad.at(from), StepRoad.at(at.node), at.tick);
                    lands.lands(from, rest, at);
                }
            }
            List<List<StepMap.Step>> lines = ready ? new ArrayList<List<StepMap.Step>>() : sorted(steps, step, after, reached);
            for (StepLand.Node from : chained(scenes, step, lines, joined, landed, reached, lands, () -> StepClock.nanos() - lined > MOST_CHAINS || ends.getAsBoolean())) {
                landed++;
                tries++;
                joined |= reached.test(from.part);
            }
            for (int i = 0; i < lines.size() + Math.min(MOST_STARTS, lines.size()); i++) {
                boolean hasty = i < lines.size();
                List<StepMap.Step> line = lines.get(i % lines.size());
                StepLand.Node from = line.get(0).from;
                boolean known = reached.test(from.part);
                FastPlayer rest = joined || !known && landed >= MOST_LOOSE || StepClock.nanos() - lined > (hasty ? MOST_HASTY : MOST_NANOS) || ends.getAsBoolean() || !begins(line, step, hasty ? HASTE : 1) ? null : StepPark.rests(world, ground, from, like);
                StepArrival at = rest == null ? null : lines(scenes, rest, line, line.size() - 2 - after.size(), hasty);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed++;
                    joined |= known;
                    StepRoad.says("ROAD line of %d jumps from %s lands on %s, %d ticks, known %b", line.size(), StepRoad.at(from), StepRoad.at(at.node), at.tick, known);
                    lands.lands(from, rest, at);
                }
            }
            for (StepLand.Node from : landed > aside ? new ArrayList<StepLand.Node>() : starts(steps, step, reached)) {
                FastPlayer rest = landed > aside || StepClock.nanos() - lined > MOST_NANOS || !after.isEmpty() || ends.getAsBoolean() || !begins(from, step.to) ? null : StepPark.rests(world, ground, from, like);
                StepArrival at = rest == null ? null : leaps(scenes, from, rest, step);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed++;
                    StepRoad.says("ROAD single start from %s lands on %s, %d ticks", StepRoad.at(from), StepRoad.at(at.node), at.tick);
                    lands.lands(from, rest, at);
                }
            }
            parts.took("lines", landed > 0 && !ready);
        } finally {
            ends(now);
            synchronized (this) {
                took.put(StepRoad.key(step), Math.max(1L, StepClock.nanos() - since));
                if (landed > aside) {
                    solved.add(StepRoad.key(step));
                }
            }
        }
        if (landed == aside && StepClock.nanos() - before > PER_TURN && StepClock.nanos() - since < MOST_NANOS + looks(step, 0L) && !over.getAsBoolean()) {
            waits(step, first);
            return true;
        }
        StepRoad.says("ROAD leaps %s > %s %s, %d starts, %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), landed > aside ? "lands" : aside > 0 ? "lands aside" : "misses", tries, (StepClock.nanos() - since) / 1.0e9);
        if (landed == aside && after(step).isEmpty()) {
            again(step, quick);
            keeps(step, first);
        }
        return landed > 0 || tries == 0 || quick || over.getAsBoolean();
    }

    private static List<List<StepMap.Step>> sorted(StepMap steps, StepMap.Step step, List<StepMap.Step> after, IntPredicate reached) {
        List<List<StepMap.Step>> out = lines(steps, step, after);
        out.sort(Comparator.comparing(line -> !reached.test(line.get(0).from.part)));
        return out;
    }

    private List<StepLand.Node> chained(HopScenes scenes, StepMap.Step step, List<List<StepMap.Step>> lines, boolean joined, int landed, IntPredicate reached, Lands lands, BooleanSupplier ends) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        for (List<StepMap.Step> line : lines) {
            StepLand.Node from = line.get(0).from;
            boolean known = reached.test(from.part);
            StepArrival at = joined || !known && landed + out.size() >= MOST_LOOSE || ends.getAsBoolean() || !begins(line, step, 0) ? null : chains(scenes, line);
            if (at != null) {
                out.add(from);
                joined |= known;
                StepRoad.says("ROAD chain of %d jumps from %s lands on %s, %d ticks, known %b", line.size(), StepRoad.at(from), StepRoad.at(at.node), at.tick, known);
                lands.lands(from, at.before.player, at);
            }
        }
        return out;
    }

    private boolean climbs(StepMap steps, StepMap.Step step, IntPredicate reached, Lands lands) {
        long began = StepClock.nanos();
        StepClock clock = StepClock.after(CLIMBING);
        BooleanSupplier ends = () -> over.getAsBoolean() || clock.over();
        List<List<StepMap.Step>> ways = new ArrayList<List<StepMap.Step>>();
        lines(steps, step, new ArrayList<StepMap.Step>()).stream().sorted(Comparator.comparing(line -> !reached.test(line.get(0).from.part))).limit(MOST_CLIMBS).forEach(ways::add);
        if (step.from.stands() && !step.from.slime) {
            ways.add(0, Collections.singletonList(step));
        }
        double nearest = Double.POSITIVE_INFINITY;
        int looks = 0;
        for (List<StepMap.Step> way : ways) {
            StepLand.Node from = way.get(0).from;
            boolean alone = way.size() == 1;
            List<FastPlayer> rests = alone ? StepAsks.rests(world, like, step).stream().limit(MOST_SPOTS).collect(Collectors.toList()) : new ArrayList<FastPlayer>();
            FastPlayer still = rests.isEmpty() ? StepPark.rests(world, ground, from, like) : null;
            if (still != null) {
                rests.add(still);
            }
            int ticks = RUN_TICKS;
            List<StepLand.Node> onto = new ArrayList<StepLand.Node>();
            for (StepMap.Step leg : way) {
                ticks += leg.ticks;
                if (leg.from.part != leg.to.part) {
                    onto.add(leg.to);
                }
            }
            for (FastPlayer rest : rests) {
                if (ends.getAsBoolean() || onto.isEmpty()) {
                    break;
                }
                StepClimb climb = new StepClimb(world, rest, onto, Math.min(MOST_CLIMBED, ticks), StepRoad.key(step) + looks);
                StepArrival[] at = new StepArrival[1];
                double miss = climb.climbs(alone ? LONG_FLIGHTS : FLIGHTS, ends, (keys, yaws) -> (at[0] = flown(from, rest, step.to, keys, yaws)) != null);
                if (at[0] != null) {
                    StepRoad.says("ROAD climbs from %s over %d jumps onto %s, %d ticks, %.2f s", StepRoad.at(from), onto.size(), StepRoad.at(step.to), at[0].tick, (StepClock.nanos() - began) / 1.0e9);
                    lands.lands(from, rest, at[0]);
                    return true;
                }
                nearest = Math.min(nearest, miss);
                looks += miss < StepClimb.FAR && climb.rounds() >= (alone ? LEAST_ROUNDS : 1) ? 1 : 0;
            }
        }
        StepRoad.says("ROAD climbs %s > %s in vain, nearest %.2f, %d looks, %d ways, %.2f s", StepRoad.at(step.from), StepRoad.at(step.to), nearest, looks, ways.size(), (StepClock.nanos() - began) / 1.0e9);
        return false;
    }

    private boolean throwsOnto(StepMap steps, StepMap.Step step, IntPredicate reached, Lands lands) {
        long began = StepClock.nanos();
        StepClock clock = StepClock.after(THROWING);
        BooleanSupplier ends = () -> over.getAsBoolean() || clock.over();
        List<List<StepLand.Node>> ways = new ArrayList<List<StepLand.Node>>();
        ways.add(Arrays.asList(step.from, step.to));
        for (List<StepMap.Step> line : lines(steps, step, new ArrayList<StepMap.Step>())) {
            List<StepLand.Node> way = new ArrayList<StepLand.Node>(Collections.singletonList(line.get(0).from));
            line.forEach(leg -> way.add(leg.to));
            ways.add(way);
        }
        ways.sort(Comparator.comparing(way -> !reached.test(way.get(0).part)));
        for (List<StepLand.Node> way : ways) {
            StepLand.Node from = way.get(0);
            FastPlayer rest = ends.getAsBoolean() || !StepBeam.asks(from, way.get(1)) ? null : StepPark.rests(world, ground, from, like);
            if (rest == null) {
                continue;
            }
            StepBeam beam = new StepBeam(world, ends);
            beam.flies(new StepArrival(from, rest), way, StepBeam.THROWS);
            for (StepArrival at : beam.levels.size() < way.size() - 1 ? new ArrayList<StepArrival>() : beam.levels.get(way.size() - 2)) {
                StepArrival flown = flown(from, rest, step.to, at.allKeys(), at.allYaws());
                if (flown != null) {
                    StepRoad.says("ROAD throws from %s over %d jumps land on %s, %d ticks, %.2f s", StepRoad.at(from), way.size() - 1, StepRoad.at(step.to), flown.tick, (StepClock.nanos() - began) / 1.0e9);
                    lands.lands(from, rest, flown);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean looksAgain(StepMap.Step step, Lands lands) {
        int looks = thrown.merge(StepRoad.key(step), 1, Integer::sum);
        long throwing = StepClock.nanos();
        boolean out = looks <= MOST_LOOKS && throwsAround(step, HARD, looks * ROUNDS_APART, Integer.MAX_VALUE, lands);
        if (out) {
            ends(throwing);
        } else {
            synchronized (this) {
                spent += StepClock.nanos() - throwing;
            }
        }
        return out;
    }

    boolean bounces(StepMap steps, StepMap.Step bounce, StepLand.Node own, IntPredicate reached, Lands lands, long most) {
        StepClock clock = StepClock.after(most);
        double wanted = needs(bounce, 0.0);
        Set<Integer> seen = new HashSet<Integer>(Arrays.asList(bounce.from.part, bounce.to.part));
        List<StepLand.Node> from = steps.into(bounce.from).stream().filter(into -> !into.from.slime && into.doors.isEmpty() && StepBeam.asks(into.from, bounce.from) && needs(into, wanted) < StepMap.NEVER)
                .map(into -> into.from).filter(node -> reached.test(node.part) || node.part == own.part || steps.left(node) >= steps.left(bounce.to))
                .sorted(Comparator.comparing((StepLand.Node node) -> node.part != own.part).thenComparing(node -> !reached.test(node.part)).thenComparingDouble(node -> Math.hypot(node.x - bounce.from.x, node.z - bounce.from.z)))
                .filter(node -> seen.add(node.part)).collect(Collectors.toList());
        for (StepLand.Node node : from) {
            StepClock turn = StepClock.after(PER_BOUNCE);
            BooleanSupplier ends = () -> over.getAsBoolean() || clock.over() || turn.over();
            FastPlayer rest = ends.getAsBoolean() ? null : StepPark.rests(world, ground, node, like);
            if (rest == null) {
                continue;
            }
            StepBeam beam = new StepBeam(world, ends);
            beam.flies(new StepArrival(node, rest), Arrays.asList(node, bounce.from, bounce.to), StepBeam.THROWS);
            for (StepArrival at : beam.levels.size() < 2 ? new ArrayList<StepArrival>() : beam.levels.get(1)) {
                StepArrival flown = flown(node, rest, bounce.to, at.allKeys(), at.allYaws());
                if (flown != null) {
                    StepRoad.says("ROAD bounces from %s off %s onto %s, %d ticks, reached %b", StepRoad.at(node), StepRoad.at(bounce.from), StepRoad.at(bounce.to), flown.tick, reached.test(node.part));
                    lands.lands(node, rest, flown);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean throwsAround(StepMap.Step step, long most, int from, int to, Lands lands) {
        if (!StepBeam.asks(step.edge, step.to) || StepBounces.springs(step.from)) {
            return false;
        }
        StepClock clock = StepClock.after(most);
        BooleanSupplier ends = () -> over.getAsBoolean() || clock.over();
        List<FastPlayer> rests = step.edge.hangs() ? StepAsks.rests(world, like, step) : StepAsks.everyRest(world, like, step.edge);
        Collections.shuffle(rests, new Random(StepRoad.key(step)));
        for (int round = from; round < to; round++) {
            for (FastPlayer rest : rests) {
                if (ends.getAsBoolean()) {
                    return false;
                }
                if (throwsFrom(step, rest, StepRoad.key(step) + round, ends, lands)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean throwsFrom(StepMap.Step step, FastPlayer rest, long seed, BooleanSupplier ends, Lands lands) {
        boolean[] landed = {false};
        new StepToss(world, like, step.edge, step.to).from(Collections.singletonList(rest), seed).gathers(THROWS_PER_SPOT, THROWS_PER_SPOT, ends, (start, end, keys, yaws) -> {
            StepArrival flown = flown(step.from, rest, step.to, keys, yaws);
            if (flown == null) {
                return 0.0;
            }
            StepRoad.says("ROAD throws from every spot of %s land on %s from %.3f %.3f, %d ticks", StepRoad.at(step.from), StepRoad.at(step.to), rest.posX, rest.posZ, flown.tick);
            lands.lands(step.from, rest, flown);
            landed[0] = true;
            return Double.NaN;
        });
        return landed[0];
    }

    private boolean startsQuickly(StepMap steps, StepMap.Step step, IntPredicate reached, Lands lands) {
        StepClock clock = StepClock.after(STARTING);
        HopScenes scenes = HopScenes.narrow();
        for (StepLand.Node from : starts(steps, step, reached)) {
            FastPlayer rest = over.getAsBoolean() || clock.over() ? null : StepPark.rests(world, ground, from, like);
            StepArrival at = rest == null ? null : leaps(scenes, from, rest, step);
            if (at != null) {
                StepRoad.says("ROAD first start from %s lands on %s, %d ticks", StepRoad.at(from), StepRoad.at(at.node), at.tick);
                lands.lands(from, rest, at);
                return true;
            }
        }
        return false;
    }

    private boolean runsIn(StepMap steps, StepMap.Step step, Lands lands, long nanos) {
        Set<Integer> begun = new HashSet<Integer>();
        for (List<StepMap.Step> line : lines(steps, step, new ArrayList<StepMap.Step>())) {
            StepLand.Node from = line.get(0).from;
            if (begun.size() >= MOST_RUNS_IN || over.getAsBoolean()) {
                return false;
            }
            if (line.size() < 2 || line.size() > MOST_RUN_LEGS || begun.contains(from.part) || !step.from.slime && straight(from, step) < RUN_ASIDE) {
                continue;
            }
            FastPlayer rest = furthestBack(from, step.from.slime ? line.get(0) : step, step.from.slime ? 0.0 : RUN_ROOM);
            if (rest == null) {
                continue;
            }
            begun.add(from.part);
            long since = StepClock.nanos();
            StepArrival at = chains(HopScenes.narrow(), rest, line, nanos);
            StepRoad.says("ROAD runs in from %s at %.2f %.2f over %d jumps to %s, %s after %.1f s", StepRoad.at(from), rest.posX, rest.posZ, line.size(), StepRoad.at(step.to), at == null ? "misses" : "lands", (StepClock.nanos() - since) / 1.0e9);
            if (at != null) {
                lands.lands(from, rest, at);
                return true;
            }
        }
        return false;
    }

    private FastPlayer furthestBack(StepLand.Node from, StepMap.Step step, double room) {
        double far = Math.hypot(step.to.x - step.from.x, step.to.z - step.from.z);
        if (far == 0.0) {
            return null;
        }
        double dx = (step.to.x - step.from.x) / far;
        double dz = (step.to.z - step.from.z) / far;
        for (double aside : RUN_ASIDES) {
            double front = StepMap.NEVER;
            double back = 0.0;
            for (double along = 0.0; along < RUN_REACH; along += RUN_STEP) {
                if (isOn(from, step.from.x - along * dx + aside * dz, step.from.z - along * dz - aside * dx)) {
                    front = Math.min(front, along);
                    back = along;
                }
            }
            for (double along = Math.min(back, front + RUN_UP); along >= front + room; along -= RUN_STEP) {
                FastPlayer rest = StepPark.rests(world, from, like, new double[]{step.from.x - along * dx + aside * dz, step.from.z - along * dz - aside * dx});
                StepLand.Node under = rest == null ? null : ground.under(rest, world);
                if (under != null && under.part == from.part) {
                    return rest;
                }
            }
        }
        return null;
    }

    private static boolean isOn(StepLand.Node floor, double x, double z) {
        for (double[] rect : floor.rects) {
            if (x >= rect[0] && x <= rect[1] && z >= rect[2] && z <= rect[3]) {
                return true;
            }
        }
        return false;
    }

    private boolean deeper(StepMap steps, StepMap.Step step, IntPredicate reached, Lands lands) {
        long now = StepClock.nanos();
        int round = round(step);
        Deep open = takes(step);
        boolean landed = false;
        try {
            open = open == null ? new Deep(steps, step, reached, MOST_NANOS, false) : open;
            landed = open.lands(now, PER_TURN, lands);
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
        if (landed) {
            solves(step);
        } else {
            again(step, false);
        }
        return landed;
    }

    private static final class Parts {
        private final StepMap.Step step;
        private long since = StepClock.nanos();

        private Parts(StepMap.Step step) {
            this.step = step;
        }

        private boolean took(String part, boolean lands) {
            long now = StepClock.nanos();
            StepRoad.says("ROAD part %s of %s > %s %s, %.2f s", part, StepRoad.at(step.from), StepRoad.at(step.to), lands ? "lands" : "misses", (now - since) / 1.0e9);
            since = now;
            return lands;
        }
    }

    private final class Deep {
        private final long most;
        private final StepMap.Step step;
        private final Deque<Try> tries = new ArrayDeque<Try>();
        private final HopScenes scenes = HopScenes.narrow();
        private long spent;
        private long ownSpent;

        private Deep(StepMap steps, StepMap.Step step, IntPredicate reached, long most, boolean own) {
            this.step = step;
            this.most = most;
            HopGoal wide = StepAsks.goal(step.to);
            HopGoal goal = step.to.hangs() ? wide.inside(WELL_INSIDE) : wide;
            List<Try> edges = new ArrayList<Try>();
            if (step.from.stands() && !step.from.slime && !step.from.moved() && (!own || front.test(step, step.from.part))) {
                onFloor(step).forEach(rest -> tries.add(new Try(scenes, step.from, rest, step.to, goal)));
            }
            for (StepLand.Node from : starts(steps, step, reached)) {
                Set<List<Double>> spots = new HashSet<List<Double>>();
                for (int spot = 0; spot < SPOTS && (!own || front.test(step, from.part)); spot++) {
                    FastPlayer rest = StepPark.rests(world, ground, from, like, step.to, spot);
                    if (rest != null && spots.add(Arrays.asList(rest.posX, rest.posZ))) {
                        tries.add(new Try(scenes, from, rest, step.to, goal));
                        if (spot == 0 && goal != wide) {
                            edges.add(new Try(scenes, from, rest, step.to, wide));
                        }
                    }
                }
            }
            tries.addAll(edges);
        }

        private Try next() {
            Try out = ownSpent > OWN_FIRST ? null : tries.stream().filter(one -> front.test(step, one.from.part)).findFirst().orElse(null);
            if (out == null) {
                return tries.pollFirst();
            }
            tries.remove(out);
            return out;
        }

        private long grown() {
            return tries.stream().mapToLong(Try::grown).sum();
        }

        private void forgets() {
            tries.forEach(one -> one.search = null);
            scenes.forgets();
        }

        private boolean hadItsTurn() {
            return isThrough() || spent > SOON;
        }

        private boolean isThrough() {
            return tries.isEmpty() || spent > most;
        }

        private boolean lands(long since, long turn, Lands lands) {
            long before = spent;
            while (!isThrough() && !over.getAsBoolean() && StepClock.nanos() - since < turn) {
                Try now = next();
                long started = StepClock.nanos();
                now.runs(HeapFloor.room(MOST_GROWN) - grown(), turn + since - StepClock.nanos());
                spent = before + StepClock.nanos() - since;
                ownSpent += front.test(step, now.from.part) ? StepClock.nanos() - started : 0L;
                if (now.landing != null) {
                    StepRoad.says("ROAD deep start at %s lands on %s, %d ticks", StepRoad.at(now.from), StepRoad.at(now.to), now.landing.tick);
                    lands.lands(now.from, now.rest, now.landing);
                    return true;
                }
                if (!now.ended) {
                    tries.addLast(now);
                }
                if (now.isFull()) {
                    tries.remove(Collections.max(tries, Comparator.comparingLong(Try::grown)));
                }
            }
            return false;
        }
    }

    private static final class Turn {
        private final StepMap.Step step;
        private final long began = StepClock.nanos();

        private Turn(StepMap.Step step) {
            this.step = step;
        }
    }

    private final class Try {
        private final StepLand.Node from;
        private final FastPlayer rest;
        private final HopScenes scenes;
        private final StepLand.Node to;
        private final HopGoal goal;
        private HopSearch search;
        private StepArrival landing;
        private StepClock clock = StepClock.after(0L);
        private long slice = FIRST_SLICE;
        private long most;
        private boolean ended;

        private Try(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepLand.Node to, HopGoal goal) {
            this.goal = goal;
            this.scenes = scenes;
            this.from = from;
            this.rest = rest;
            this.to = to;
        }

        private HopSearch begins() {
            HopSearch out = new HopSearch(scenes, true, new FastWorld[]{world}, rest.copy(), goal, this::rests, (keys, yaws, line) -> {
                landing = landing == null ? flown(from, rest, to, keys.clone(), yaws.clone()) : landing;
                return landing != null;
            });
            out.within(MOST_TICKS);
            return out;
        }

        private boolean rests() {
            return landing != null || over.getAsBoolean() || clock.over() || isFull();
        }

        private long grown() {
            return search == null ? 0L : search.grown;
        }

        private boolean isFull() {
            return !ended && grown() > most;
        }

        private void runs(long mostGrown, long left) {
            most = mostGrown;
            clock = StepClock.after(Math.min(slice, left));
            slice *= 2;
            search = search == null ? begins() : search;
            ended = landing != null || search.run(this::rests);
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
        return best.values().stream().sorted(Comparator.comparingDouble(steps::left)).limit(MOST_SIDES).sorted(Comparator.comparingDouble(from -> StepReachNeed.of(from, to))).collect(Collectors.toList());
    }

    private synchronized long looks(StepMap.Step step, long more) {
        return looked.merge(StepRoad.key(step), more, Long::sum);
    }

    private synchronized long took(StepMap.Step step) {
        return isUnderWay(StepRoad.key(step)) ? took.get(StepRoad.key(step)) : 0L;
    }

    private boolean isUnderWay(long key) {
        return took.containsKey(key) && took.get(key) < MOST_NANOS + looked.getOrDefault(key, 0L);
    }

    synchronized boolean soughtInVain(StepMap.Step step, boolean sure) {
        return isInVain(step, 0L, sure);
    }

    synchronized List<StepMap.Step> inVain(Predicate<StepMap.Step> sure, long earlier) {
        return running.entrySet().stream().filter(one -> isInVain(one.getValue().step, earlier + StepClock.nanos(one.getKey()) - one.getValue().began, sure.test(one.getValue().step))).map(one -> one.getValue().step).collect(Collectors.toList());
    }

    static long patience(boolean sure) {
        return sure ? SOON : SOON_IN_DOUBT;
    }

    private boolean isInVain(StepMap.Step step, long now, boolean sure) {
        return sought.getOrDefault(StepRoad.key(step), 0L) + now >= patience(sure) && !solved.contains(StepRoad.key(step));
    }

    private synchronized void waits(StepMap.Step step, Deep begun) {
        if (begun != null) {
            holds(step, begun);
        }
        if (!open.contains(step)) {
            open.addFirst(step);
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

    private StepArrival still(HopScenes scenes, StepMap.Step step) {
        if (!step.from.stands() || step.from.slime || step.from.moved()) {
            return null;
        }
        StepArrival at = stands(scenes, step);
        double[] spot = at == null ? null : StepAsks.inside(step.edge, at.before.player.posX, at.before.player.posZ);
        FastPlayer rest = spot == null || over.getAsBoolean() ? null : StepPark.rests(world, step.edge, like, spot);
        StepArrival inside = rest == null ? null : hops(scenes, step.from, rest, step, PER_SPOT);
        return inside != null ? inside : at;
    }

    private List<FastPlayer> onFloor(StepMap.Step step) {
        List<FastPlayer> rests = new ArrayList<FastPlayer>();
        for (double[] spot : StepAsks.spots(world, step.edge, step.to)) {
            FastPlayer rest = StepPark.rests(world, step.edge, like, spot);
            StepLand.Node under = rest == null ? null : ground.under(rest, world);
            if (under != null && under.part == step.from.part) {
                rests.add(rest);
            }
        }
        return rests;
    }

    private StepArrival stands(HopScenes scenes, StepMap.Step step) {
        long since = StepClock.nanos();
        List<FastPlayer> rests = onFloor(step);
        for (FastPlayer rest : rests) {
            StepArrival at = over.getAsBoolean() || StepClock.nanos() - since > LOOKS ? null : chains(scenes, rest, Collections.singletonList(step));
            at = at != null || StepClock.nanos() - since > LOOKS || over.getAsBoolean() ? at : glides(step.from, rest, step.to);
            if (at != null) {
                return at;
            }
        }
        for (FastPlayer rest : rests) {
            StepArrival at = over.getAsBoolean() || StepClock.nanos() - since > LOOKS ? null : hops(scenes, step.from, rest, step, PER_SPOT);
            if (at != null) {
                return at;
            }
        }
        return rests.isEmpty() || over.getAsBoolean() || StepClock.nanos() - since > LOOKS ? null : own(scenes, step.from, rests.get(0), step);
    }

    private StepArrival own(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepMap.Step step) {
        StepArrival[] out = {null};
        StepAsks.hops(world, scenes, rest, step, over, (keys, yaws, line) -> {
            out[0] = flown(from, rest, step.to, keys.clone(), yaws.clone());
            return out[0] != null;
        });
        return out[0];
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
        return chains(scenes, rest, line, room(line.get(0).from, line.get(line.size() - 1)) >= LEAST_ROOM ? PER_ROOMY_CHAIN : PER_CHAIN);
    }

    private StepArrival chains(HopScenes scenes, FastPlayer rest, List<StepMap.Step> line, long nanos) {
        StepClock clock = StepClock.after(nanos);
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

    private StepArrival leaps(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepMap.Step step) {
        StepArrival glided = glides(from, rest, step.to);
        return glided != null ? glided : hops(scenes, from, rest, step, PER_START);
    }

    private StepArrival glides(StepLand.Node from, FastPlayer rest, StepLand.Node to) {
        StepArrival at = StepAsks.glides(world, new StepArrival(from, rest), to);
        return at == null ? null : flown(from, rest, to, at.keys, at.yaws);
    }

    private StepArrival hops(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepMap.Step step, long nanos) {
        StepLand.Node to = step.to;
        StepClock clock = StepClock.after(nanos);
        StepArrival[] out = {null};
        BooleanSupplier ends = () -> out[0] != null || over.getAsBoolean() || clock.over();
        HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, rest.copy(), StepAsks.goal(to), ends, (keys, yaws, line) -> {
            out[0] = out[0] == null ? flown(from, rest, to, keys.clone(), yaws.clone()) : out[0];
            return out[0] != null;
        });
        search.within(MOST_TICKS);
        search.run(ends);
        return out[0] == null || StepRoadLine.stays(world, out[0]) ? out[0] : lines(scenes, rest, Collections.singletonList(step), 0, false);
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
        Map<List<Integer>, Double> asked = new HashMap<List<Integer>, Double>();
        Map<List<Integer>, Integer> vias = new HashMap<List<Integer>, Integer>();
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
            if (!done.add(leg.place()) || vias.merge(Arrays.asList(at.id, (int) (GRADES * leg.needs)), 1, Integer::sum) > MOST_VIAS) {
                continue;
            }
            if (leg != first && at.part != step.from.part && at.part != step.to.part && at.stands() && !at.slime && !at.moved() && steps.left(at) >= steps.left(step.to)) {
                found.putIfAbsent(Arrays.asList(leg.via, at.part), leg);
            }
            for (StepMap.Step into : steps.into(at)) {
                double needs = into.from.part == at.part ? leg.needs : needs(into, leg.needs);
                double ticks = leg.ticks + into.ticks;
                if (ticks <= FARTHEST_LINE && needs < StepMap.NEVER && into.doors.isEmpty() && !into.swims && !(into.beside && leg.needs > 0.0 && into.from.part != at.part)) {
                    Leg before = new Leg(into, leg, needs, ticks, true);
                    List<Integer> place = before.place();
                    if (before.legs <= MOST_LEGS + after.size() && ticks < asked.getOrDefault(place, Double.POSITIVE_INFINITY)) {
                        asked.put(place, ticks);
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
        Iterator<Leg> nearest = all.stream().sorted(Comparator.comparing(turns::get)).iterator();
        Iterator<Leg> roomy = all.stream().filter(leg -> room(leg.step.from, step) >= LEAST_ROOM).sorted(Comparator.comparingDouble((Leg leg) -> -Math.min(MOST_ROOM, room(leg.step.from, step))).thenComparingDouble(leg -> leg.ticks)).iterator();
        Set<Leg> picked = new LinkedHashSet<Leg>();
        while (picked.size() < MOST_LINES && nearest.hasNext()) {
            if (roomy.hasNext()) {
                picked.add(roomy.next());
            }
            picked.add(nearest.next());
        }
        picked.forEach(leg -> out.add(leg.line()));
        return out;
    }

    static double room(StepLand.Node from, StepMap.Step step) {
        return straight(from, step) * Math.hypot(step.from.x - from.x, step.from.z - from.z);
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

        List<Integer> place() {
            return Arrays.asList(step.from.id, (int) (GRADES * needs), via);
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

    StepArrival mends(StepLand.Node from, FastPlayer planned, FastPlayer real, StepArrival at) {
        List<StepLand.Node> contacts = contacts(from, planned, at);
        if (contacts.isEmpty() || contacts.size() > MOST_CONTACTS || contacts.get(contacts.size() - 1).part != at.node.part) {
            return null;
        }
        long since = StepClock.nanos();
        StepClock clock = StepClock.after(MENDING);
        List<HopGoal> places = new ArrayList<HopGoal>();
        places.add(StepAsks.goal(from));
        contacts.forEach(node -> places.add(StepAsks.goal(node)));
        StepArrival[] out = {null};
        HopChain.lands(HopScenes.narrow(), world, real.copy(), places, () -> over.getAsBoolean() || clock.over(), (keys, yaws, end) -> {
            out[0] = flown(from, real, at.node, keys.clone(), yaws.clone());
            return out[0] != null;
        });
        StepRoad.says("ROAD %s the broken way of %d landings from %s to %s, %.2f s", out[0] == null ? "can't mend" : "mends", contacts.size(), StepRoad.at(from), StepRoad.at(at.node), (StepClock.nanos() - since) / 1.0e9);
        return out[0];
    }

    private List<StepLand.Node> contacts(StepLand.Node from, FastPlayer planned, StepArrival at) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        FastPlayer player = planned.copy();
        Movement189 movement = Movement189.on(world);
        StepLand.Node last = from;
        boolean flew = false;
        for (int i = 0; i < at.keys.length; i++) {
            player.yaw = at.yaws[i];
            movement.tick(player, at.keys[i]);
            StepLand.Node under = player.onGround || i == at.keys.length - 1 ? ground.under(player, world) : null;
            if (under != null && (flew || under.part != last.part)) {
                out.add(under);
                last = under;
            }
            flew = !player.onGround;
        }
        return out;
    }

    boolean passes(FastPlayer rest, StepArrival at, int part) {
        FastPlayer player = rest.copy();
        Movement189 movement = Movement189.on(world);
        int[] keys = at.allKeys();
        float[] yaws = at.allYaws();
        for (int i = 0; i < keys.length; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
            StepLand.Node under = player.onGround ? ground.under(player, world) : null;
            if (under != null && under.part == part) {
                return true;
            }
        }
        return false;
    }

    StepRoadLeaps with(BiPredicate<StepMap.Step, Integer> front) {
        this.front = front;
        return this;
    }

    private boolean asksOwn(StepMap steps, StepMap.Step step, IntPredicate reached) {
        List<Integer> parts = starts(steps, step, reached).stream().map(node -> node.part).filter(part -> front.test(step, part)).collect(Collectors.toList());
        synchronized (this) {
            return parts.stream().filter(part -> ownAsked.add(Arrays.asList(StepRoad.key(step), (long) part))).count() > 0;
        }
    }

    private List<StepLand.Node> starts(StepMap steps, StepMap.Step step, IntPredicate reached) {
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
            if (at.part != step.to.part && at.stands() && !at.slime && !at.moved() && (at.part == step.from.part || front.test(step, at.part) || steps.left(at) >= steps.left(step.to))) {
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
        out.sort(Comparator.comparingDouble(node -> node.part == step.from.part ? -StepMap.NEVER : ticks.get(node.id) - STRAIGHT * straight(node, step) - (front.test(step, node.part) ? FARTHEST : reached.test(node.part) ? REACHED : 0.0)));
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
