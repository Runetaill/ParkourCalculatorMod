package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.AbstractMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;

final class StepStroll {

    private static final int TRIES = 48;
    private static final int MOST = 3;
    private static final int LONGEST = 400;
    private static final int LOOKS = 6;
    private static final int STUCK = 20;
    private static final double NEAR = 0.8;
    private static final double STILL = 0.01;
    private static final double AT = 0.3;
    private static final double APART = 0.5;
    private static final double REACH = 5.0;
    static final int MOST_SPOTS = 16;

    private final StepBoard board;
    private final StepArrival from;
    private final StepLand.Node to;
    private final StepWorlds worlds;
    private final Movement189 movement;
    private final Random luck;
    private final List<StepLand.Node> way;
    private final double[] spot;
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];

    StepStroll(StepBoard board, StepArrival from, StepLand.Node to, long seed) {
        this(board, from, to, null, seed);
    }

    StepStroll(StepBoard board, StepArrival from, StepLand.Node to, double[] spot, long seed) {
        this.spot = spot;
        this.board = board;
        this.from = from;
        this.to = to;
        this.worlds = board.worlds(from);
        this.movement = Movement189.on(worlds.at(from.tick));
        this.luck = new Random(seed);
        this.way = way(from.node, to);
    }

    static List<Map.Entry<StepLand.Node, double[]>> spots(StepLand.Node from, Collection<StepLand.Node> to) {
        List<Map.Entry<StepLand.Node, double[]>> all = floor(from, to, REACH);
        List<Map.Entry<StepLand.Node, double[]>> out = new ArrayList<Map.Entry<StepLand.Node, double[]>>();
        Map.Entry<StepLand.Node, double[]> next = all.stream().min(Comparator.comparingDouble(one -> off(one.getValue()[0], one.getValue()[1], to))).orElse(null);
        while (next != null && out.size() < MOST_SPOTS) {
            out.add(next);
            next = all.stream().filter(one -> apart(one, out) >= APART).max(Comparator.comparingDouble(one -> apart(one, out) - 0.5 * off(one.getValue()[0], one.getValue()[1], to))).orElse(null);
        }
        return out;
    }

    static List<Map.Entry<StepLand.Node, double[]>> floor(StepLand.Node from, Collection<StepLand.Node> to, double reach) {
        Set<StepLand.Node> floor = Collections.newSetFromMap(new IdentityHashMap<StepLand.Node, Boolean>());
        Deque<StepLand.Node> open = new ArrayDeque<StepLand.Node>();
        floor.add(from);
        open.add(from);
        List<Map.Entry<StepLand.Node, double[]>> all = new ArrayList<Map.Entry<StepLand.Node, double[]>>();
        while (!open.isEmpty()) {
            StepLand.Node at = open.poll();
            for (double[] r : at.rects) {
                for (int i = 0; i < 9; i++) {
                    double x = r[0] + 0.5 * (i % 3) * (r[1] - r[0]);
                    double z = r[2] + 0.5 * (i / 3) * (r[3] - r[2]);
                    if (off(x, z, to) < reach) {
                        all.add(new AbstractMap.SimpleEntry<StepLand.Node, double[]>(at, new double[]{x, z}));
                    }
                }
            }
            for (StepLand.Hop hop : at.hops.values()) {
                if (hop.to.part == from.part && hop.to.stands() && hop.by.doors.isEmpty() && floor.add(hop.to)) {
                    open.add(hop.to);
                }
            }
        }
        return all;
    }

    static List<Map.Entry<StepLand.Node, double[]>> apart(List<Map.Entry<StepLand.Node, double[]>> all) {
        List<Map.Entry<StepLand.Node, double[]>> out = new ArrayList<Map.Entry<StepLand.Node, double[]>>();
        for (Map.Entry<StepLand.Node, double[]> one : all) {
            if (apart(one, out) >= APART) {
                out.add(one);
            }
        }
        return out;
    }

    private static double apart(Map.Entry<StepLand.Node, double[]> one, List<Map.Entry<StepLand.Node, double[]>> had) {
        return had.stream().mapToDouble(at -> Math.hypot(at.getValue()[0] - one.getValue()[0], at.getValue()[1] - one.getValue()[1])).min().orElse(REACH);
    }

    private static double off(double x, double z, Collection<StepLand.Node> to) {
        return to.stream().mapToDouble(node -> off(x, z, node)).min().orElse(StepMap.NEVER);
    }

    static double off(double x, double z, StepLand.Node to) {
        return off(x, z, to.rects);
    }

    static double off(double x, double z, double[][] rects) {
        double out = StepMap.NEVER;
        for (double[] r : rects) {
            out = Math.min(out, Math.hypot(Math.max(0.0, Math.max(r[0] - x, x - r[1])), Math.max(0.0, Math.max(r[2] - z, z - r[3]))));
        }
        return out;
    }

    void lands(List<StepArrival> landings) {
        lands(landings, MOST);
    }

    void lands(List<StepArrival> landings, int most) {
        FastPlayer p = new FastPlayer();
        for (int i = 0; i < TRIES && (!way.isEmpty() || spot != null && from.node == to) && landings.size() < most; i++) {
            p.copyFrom(from.player);
            int ticks = walks(p, 1 + luck.nextInt(LOOKS), luck.nextInt(3));
            if (ticks > 0) {
                landings.add(new StepArrival(from, to, p.copy(), Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks)));
            }
        }
    }

    private int walks(FastPlayer p, int look, int jumps) {
        int at = 0;
        int still = 0;
        double aside = 0.6 * (luck.nextDouble() - 0.5);
        for (int tick = 0; tick < LONGEST && still < STUCK; tick++) {
            while (at < way.size() - 1 && Math.hypot(way.get(at).x - p.posX, way.get(at).z - p.posZ) < NEAR) {
                at++;
            }
            boolean ends = spot != null && at + look - 1 >= way.size() - 1;
            StepLand.Node next = ends || way.isEmpty() ? to : way.get(Math.min(way.size() - 1, at + look - 1));
            double toX = ends ? spot[0] : next.x + aside;
            double toZ = ends ? spot[1] : next.z + aside;
            boolean leaps = p.onGround && (jumps == 1 || jumps == 2 && still > 0 || next.height > p.posY + 0.6);
            keys[tick] = leaps ? StepRuns.RUN | FastMovement.JUMP : StepRuns.RUN;
            yaws[tick] = (float) Math.toDegrees(Math.atan2(p.posX - toX, toZ - p.posZ));
            double x = p.posX;
            double z = p.posZ;
            worlds.tick(movement, p, from.tick + tick, keys[tick], yaws[tick]);
            still = Math.hypot(p.posX - x, p.posZ - z) < STILL ? still + 1 : 0;
            if (p.onGround) {
                StepLand.Node node = board.ground.under(p, worlds.at(from.tick + tick));
                if (spot == null ? node == to : node != null && node.part == to.part && Math.hypot(p.posX - spot[0], p.posZ - spot[1]) < AT) {
                    return tick + 1;
                }
                if (node != null && node.part != to.part) {
                    return 0;
                }
            }
        }
        return 0;
    }

    static List<StepLand.Node> way(StepLand.Node from, StepLand.Node to) {
        Map<StepLand.Node, Double> ticks = new IdentityHashMap<StepLand.Node, Double>();
        Map<StepLand.Node, StepLand.Node> before = new IdentityHashMap<StepLand.Node, StepLand.Node>();
        PriorityQueue<Map.Entry<Double, StepLand.Node>> open = new PriorityQueue<Map.Entry<Double, StepLand.Node>>(Comparator.comparingDouble(Map.Entry::getKey));
        ticks.put(from, 0.0);
        open.add(new AbstractMap.SimpleEntry<Double, StepLand.Node>(0.0, from));
        while (!open.isEmpty() && !before.containsKey(to)) {
            Map.Entry<Double, StepLand.Node> next = open.poll();
            StepLand.Node at = next.getValue();
            if (next.getKey() > ticks.get(at)) {
                continue;
            }
            for (StepLand.Hop hop : at.hops.values()) {
                double there = next.getKey() + hop.by.ticks;
                if (hop.to.part == from.part && hop.to.stands() && hop.by.doors.isEmpty() && there < ticks.getOrDefault(hop.to, StepMap.NEVER)) {
                    ticks.put(hop.to, there);
                    before.put(hop.to, at);
                    open.add(new AbstractMap.SimpleEntry<Double, StepLand.Node>(there, hop.to));
                }
            }
        }
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        for (StepLand.Node at = to; at != from && at != null; at = before.get(at)) {
            out.add(at);
        }
        Collections.reverse(out);
        return before.containsKey(to) ? out : Collections.<StepLand.Node>emptyList();
    }
}
