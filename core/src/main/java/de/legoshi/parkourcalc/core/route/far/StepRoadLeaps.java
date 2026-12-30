package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class StepRoadLeaps {

    private static final double FARTHEST = 45.0;
    private static final double STRAIGHT = 15.0;
    private static final int MOST_TICKS = 70;
    private static final int MOST_STARTS = 10;
    private static final int PER_LEAP = 8;
    private static final long PER_START = 700_000_000L;
    private static final long FIRST = 15_000_000_000L;
    private static final int SHARE = 8;

    interface Lands {
        void lands(StepLand.Node from, FastPlayer rest, StepArrival at);
    }

    private final StepGround ground;
    private final FastWorld world;
    private final FastPlayer like;
    private final BooleanSupplier over;
    private final Deque<StepMap.Step> open = new ArrayDeque<StepMap.Step>();
    private final Set<Long> asked = new HashSet<Long>();
    private final long began = System.nanoTime();
    private int busy;
    private long spent;

    StepRoadLeaps(StepGround ground, FastWorld world, FastPlayer like, BooleanSupplier over) {
        this.ground = ground;
        this.world = world;
        this.like = like;
        this.over = over;
    }

    synchronized void asks(StepMap.Step step) {
        if (step.doors.isEmpty() && !step.swims && (step.to.stands() || step.to.hangs()) && !step.to.slime && !step.to.aim && !step.to.moved() && asked.add(StepRoad.key(step))) {
            open.add(step);
        }
    }

    synchronized StepMap.Step next(int hands) {
        StepMap.Step out = busy >= Math.max(1, hands / PER_LEAP) || spent > FIRST + (System.nanoTime() - began) / SHARE * hands ? null : open.pollLast();
        busy += out == null ? 0 : 1;
        return out;
    }

    boolean leaps(StepMap steps, StepMap.Step step, Lands lands) {
        long since = System.nanoTime();
        int tries = 0;
        boolean landed = false;
        try {
            HopScenes scenes = HopScenes.narrow();
            for (StepLand.Node from : starts(steps, step)) {
                FastPlayer rest = landed || over.getAsBoolean() ? null : StepPark.rests(world, ground, from, like);
                StepArrival at = rest == null ? null : leaps(scenes, from, rest, step.to);
                tries += rest == null ? 0 : 1;
                if (at != null) {
                    landed = true;
                    lands.lands(from, rest, at);
                }
            }
        } finally {
            synchronized (this) {
                busy--;
                spent += System.nanoTime() - since;
            }
        }
        StepRoad.says("ROAD leaps %s > %s %s, %d starts, %.1f s", StepRoad.at(step.from), StepRoad.at(step.to), landed ? "lands" : "misses", tries, (System.nanoTime() - since) / 1.0e9);
        return landed;
    }

    private StepArrival leaps(HopScenes scenes, StepLand.Node from, FastPlayer rest, StepLand.Node to) {
        long until = System.nanoTime() + PER_START;
        StepArrival[] out = {null};
        BooleanSupplier ends = () -> out[0] != null || over.getAsBoolean() || System.nanoTime() > until;
        HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, rest.copy(), StepAsks.goal(to), ends, (keys, yaws, line) -> {
            out[0] = out[0] == null ? flown(from, rest, to, keys.clone(), yaws.clone()) : out[0];
            return true;
        });
        search.shorterThan(MOST_TICKS);
        search.run(ends);
        return out[0];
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
