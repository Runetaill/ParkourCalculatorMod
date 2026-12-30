package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

final class StepRoadLeaps {

    private static final double FARTHEST = 45.0;
    private static final double STRAIGHT = 15.0;
    private static final int MOST_TICKS = 70;
    private static final int MOST_STARTS = 10;
    private static final int PER_LEAP = 8;
    private static final long FIRST_SLICE = 100_000_000L;
    private static final int SPOTS = 3;
    private static final long FIRST = 15_000_000_000L;
    private static final int SHARE = 8;
    private static final long MOST_NANOS = 8_000_000_000L;
    private static final long PER_LINE = 1_500_000_000L;
    private static final double FARTHEST_LINE = 80.0;
    private static final int MOST_LEGS = 6;
    private static final int MOST_LOOSE = 2;
    private static final int MOST_SLIMES = 2;
    private static final int MOST_ASKED = 4;
    private static final int DEEPEST = 2;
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
    private final Deque<StepMap.Step> later = new ArrayDeque<StepMap.Step>();
    private final Map<Long, Integer> asked = new HashMap<Long, Integer>();
    private final Map<StepMap.Step, List<StepMap.Step>> onward = new HashMap<StepMap.Step, List<StepMap.Step>>();
    private final Set<List<Number>> begun = new HashSet<List<Number>>();
    private final long began = System.nanoTime();
    private int busy;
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

    synchronized StepMap.Step next(int hands, Predicate<StepMap.Step> landed) {
        if (busy >= Math.max(1, hands / PER_LEAP) || spent > FIRST + (System.nanoTime() - began) / SHARE * hands) {
            return null;
        }
        later.removeIf(landed.or(open::contains));
        StepMap.Step out = open.pollLast();
        if (out == null && !later.isEmpty()) {
            out = later.pollFirst();
            asked.merge(StepRoad.key(out), 1, Integer::sum);
        }
        busy += out == null ? 0 : 1;
        return out;
    }

    private synchronized void again(StepMap.Step step, int round) {
        if (round < DEEPEST && !later.contains(step)) {
            later.addLast(step);
        }
    }

    boolean leaps(StepMap steps, StepMap.Step step, IntPredicate reached, Lands lands) {
        long since = StepClock.nanos();
        int round = round(step);
        long most = MOST_NANOS << round;
        int tries = 0;
        int landed = 0;
        boolean joined = false;
        try {
            HopScenes scenes = HopScenes.narrow();
            List<StepMap.Step> after = after(step);
            List<List<StepMap.Step>> lines = lines(steps, step, after);
            lines.sort(Comparator.comparing(line -> !reached.test(line.get(0).from.part)));
            for (List<StepMap.Step> line : lines) {
                StepLand.Node from = line.get(0).from;
                boolean known = reached.test(from.part);
                FastPlayer rest = joined || !known && landed >= MOST_LOOSE || StepClock.nanos() - since > most / 2 || over.getAsBoolean() || !begins(from, step, round) ? null : StepPark.rests(world, ground, from, like, step.to, round);
                StepArrival at = rest == null ? null : lines(scenes, rest, line, PER_LINE << round);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed++;
                    joined |= known;
                    StepRoad.says("ROAD line of %d jumps from %s lands on %s, %d ticks, known %b", line.size(), StepRoad.at(from), StepRoad.at(at.node), at.tick, known);
                    lands.lands(from, rest, at);
                }
            }
            List<Try> open = landed > 0 || !after.isEmpty() ? new ArrayList<Try>() : tries(scenes, starts(steps, step), step.to, round);
            tries += open.size();
            for (long slice = FIRST_SLICE; landed == 0 && !open.isEmpty() && !over.getAsBoolean() && StepClock.nanos() - since < most; slice *= 2) {
                for (int i = 0; landed == 0 && i < open.size() && !over.getAsBoolean() && StepClock.nanos() - since < most; i++) {
                    Try now = open.get(i);
                    now.runs(slice);
                    if (now.landing != null) {
                        landed++;
                        lands.lands(now.from, now.rest, now.landing);
                    }
                }
                open.removeIf(now -> now.ended);
            }
        } finally {
            synchronized (this) {
                busy--;
                spent += StepClock.nanos() - since;
            }
        }
        StepRoad.says("ROAD leaps %s > %s %s, round %d, %d starts, %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), landed > 0 ? "lands" : "misses", round, tries, (StepClock.nanos() - since) / 1.0e9);
        if (landed == 0 && tries > 0) {
            again(step, round);
        }
        return landed > 0 || tries == 0 || over.getAsBoolean();
    }

    private synchronized int round(StepMap.Step step) {
        return Math.min(DEEPEST, asked.getOrDefault(StepRoad.key(step), 1) - 1);
    }

    private synchronized boolean begins(StepLand.Node from, StepMap.Step step, int round) {
        return begun.add(Arrays.<Number>asList(from.part, StepRoad.key(step), round));
    }

    private synchronized boolean begins(StepLand.Node from, StepLand.Node to, int round) {
        return begun.add(Arrays.<Number>asList(from.part, to.part, round));
    }

    private List<Try> tries(HopScenes scenes, List<StepLand.Node> starts, StepLand.Node to, int round) {
        List<Try> out = new ArrayList<Try>();
        for (StepLand.Node from : starts) {
            Set<List<Double>> spots = new HashSet<List<Double>>();
            for (int spot = 0; spot < SPOTS && begins(from, to, round * SPOTS + spot); spot++) {
                FastPlayer rest = StepPark.rests(world, ground, from, like, to, spot);
                if (rest != null && spots.add(Arrays.asList(rest.posX, rest.posZ))) {
                    out.add(new Try(scenes, from, rest, to, spots.size() == 1));
                }
            }
        }
        return out;
    }

    private final class Try {
        private final StepLand.Node from;
        private final FastPlayer rest;
        private final HopScenes scenes;
        private final StepLand.Node to;
        private final boolean first;
        private HopSearch search;
        private StepArrival landing;
        private StepClock clock = StepClock.after(0L);
        private boolean ended;

        private Try(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepLand.Node to, boolean first) {
            this.scenes = scenes;
            this.from = from;
            this.rest = rest;
            this.to = to;
            this.first = first;
        }

        private HopSearch begins() {
            StepArrival glided = first ? StepAsks.glides(world, new StepArrival(from, rest), to) : null;
            landing = glided == null ? null : flown(from, rest, to, glided.keys, glided.yaws);
            HopSearch out = new HopSearch(scenes, true, new FastWorld[]{world}, rest.copy(), StepAsks.goal(to), this::rests, (keys, yaws, line) -> {
                landing = landing == null ? flown(from, rest, to, keys.clone(), yaws.clone()) : landing;
                return true;
            });
            out.shorterThan(MOST_TICKS);
            return out;
        }

        private boolean rests() {
            return landing != null || over.getAsBoolean() || clock.over();
        }

        private void runs(long nanos) {
            clock = StepClock.after(nanos);
            search = search == null ? begins() : search;
            ended = landing != null || search.run(this::rests);
        }
    }

    private StepArrival lines(HopScenes scenes, FastPlayer rest, List<StepMap.Step> line, long nanos) {
        StepClock clock = StepClock.after(nanos);
        StepArrival at = new StepRoadLine(scenes, world, line, () -> over.getAsBoolean() || clock.over()).lands(new StepArrival(line.get(0).from, rest));
        return at == null ? null : flown(line.get(0).from, rest, line.get(line.size() - 1).to, at.allKeys(), at.allYaws());
    }

    private synchronized List<StepMap.Step> after(StepMap.Step step) {
        return onward.getOrDefault(step, new ArrayList<StepMap.Step>());
    }

    static List<List<StepMap.Step>> lines(StepMap steps, StepMap.Step step, List<StepMap.Step> after) {
        PriorityQueue<Leg> next = new PriorityQueue<Leg>(Comparator.comparingDouble((Leg leg) -> leg.ticks));
        Set<List<Integer>> done = new HashSet<List<Integer>>();
        Map<Integer, Leg> found = new HashMap<Integer, Leg>();
        Leg last = null;
        double wanted = 0.0;
        for (int i = after.size(); i >= 0; i--) {
            StepMap.Step leg = i == 0 ? step : after.get(i - 1);
            wanted = needs(leg, wanted);
            last = new Leg(leg, last, wanted, 0.0);
        }
        if (wanted >= StepMap.NEVER) {
            return new ArrayList<List<StepMap.Step>>();
        }
        Leg first = last;
        next.add(first);
        while (!next.isEmpty()) {
            Leg leg = next.poll();
            StepLand.Node at = leg.step.from;
            if (!done.add(Arrays.asList(at.id, (int) (GRADES * leg.needs)))) {
                continue;
            }
            if (leg != first && at.part != step.from.part && at.part != step.to.part && at.stands() && !at.slime && !at.moved()) {
                found.putIfAbsent(at.part, leg);
            }
            for (StepMap.Step into : steps.into(at)) {
                double needs = into.from.part == at.part ? leg.needs : needs(into, leg.needs);
                double ticks = leg.ticks + into.ticks;
                if (ticks <= FARTHEST_LINE && needs < StepMap.NEVER && into.doors.isEmpty() && !into.swims && !(into.beside && leg.needs > 0.0 && into.from.part != at.part)) {
                    Leg before = new Leg(into, leg, needs, ticks);
                    if (before.legs <= MOST_LEGS + after.size()) {
                        next.add(before);
                    }
                }
            }
        }
        List<List<StepMap.Step>> out = new ArrayList<List<StepMap.Step>>();
        found.values().stream().sorted(Comparator.comparingDouble(leg -> leg.ticks - STRAIGHT * straight(leg.step.from, step))).limit(MOST_STARTS).forEach(leg -> out.add(leg.line()));
        return out;
    }

    private static double needs(StepMap.Step into, double wanted) {
        boolean springs = StepBounces.springs(into.from);
        double least = springs ? into.weakest() : 0.0;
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

        Leg(StepMap.Step step, Leg next, double needs, double ticks) {
            this.step = step;
            this.next = next;
            this.needs = needs;
            this.ticks = ticks;
            this.legs = (next == null ? 0 : next.legs) + (jumps() ? 1 : 0);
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

    private StepArrival flown(StepLand.Node from, FastPlayer rest, StepLand.Node to, int[] keys, float[] yaws) {
        FastPlayer player = rest.copy();
        Movement189 movement = Movement189.on(world);
        for (int i = 0; i < keys.length; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
        }
        StepLand.Node under = ground.under(player, world);
        return under == null || under.part != to.part ? null : new StepArrival(new StepArrival(from, rest), to, player, keys, yaws);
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
