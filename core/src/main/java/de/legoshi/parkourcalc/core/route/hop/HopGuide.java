package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.concurrent.RunGroup;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class HopGuide {

    static final int NEVER = 1000;
    private static final int LATER = -1;
    private static final int LONGEST = HopCast.LONGEST;
    private static final int MOST_FLIGHTS = 1024;
    private static final double LEVEL = 1.0e-3;
    private static final double BOUNCE = 0.05;
    private static final int DETOUR = 2;
    private static final double NEAR = 3.0;
    private static final double OUT = 0.2;
    private static final double BUMPED = 2.0;
    private static final int[] NOWHERE = {};
    private static final Spot[] NONE = {};
    private static final double RUN = 0.36;
    private static final double HOPPED = 1.5;
    private static final double WALK = 0.3;
    private static final double BURST = 0.26;
    private static final double KEPT = 0.6 * MovementRules.AIR_DRAG;
    private static final double RISE = (MovementRules.LADDER_CLIMB - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
    private static final double LOOSE = (RISE - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
    static final double[] LEAD = new double[LONGEST];
    static final double[] PUSH = new double[LONGEST];
    private static final double[] GLIDE = new double[LONGEST];
    private static final double[] SWIM = new double[LONGEST];
    private static final double[] DRIFT = new double[LONGEST];
    private static final int[] CLIMBS = new int[LONGEST];
    private static final double[] LEAPS = new double[41];
    private static final double WIDE = 2.0;
    private static final double INCH = 0.05;
    private static final double BLIP = 0.55;
    private static final int BLIPS = 8;
    private static final double WALL = 0.5;
    private static final double SUNK = 0.8;
    private static final double SURGE = 0.3;
    private static final double SLOPE = 0.6 * MovementRules.AIR_DRAG;
    private static final double OVER = 1.25;
    static final int PARTS = 4;
    private static final int MISSED = 6;
    private static final int HEIGHTS = 4;
    private static final int SLIDES = 3;
    private static final int DEEPER = 4;
    private static final int SLACK = 6;
    private static final int MOST_WORK = 100000;
    private static final double PART = 1.0 / PARTS;
    private static final double[] SINK = new double[LONGEST];

    static {
        double air = MovementRules.SPRINT_AIR_PUSH;
        for (int k = 1; k < LONGEST; k++) {
            LEAD[k] = 1.0 + LEAD[k - 1] * MovementRules.AIR_DRAG;
            PUSH[k] = PUSH[k - 1] + air * LEAD[k];
            GLIDE[k] = 1.0 + GLIDE[k - 1] * MovementRules.WATER_DRAG;
            SWIM[k] = SWIM[k - 1] + MovementRules.AIR_PUSH * GLIDE[k];
            DRIFT[k] = DRIFT[k - 1] + HopWater.SWIM * GLIDE[k];
        }
        Arrays.fill(CLIMBS, NEVER);
        double leap = HopWater.KICK + HopWater.LIFT;
        double up = HopWater.KICK;
        for (int k = 1; k < LEAPS.length; k++) {
            LEAPS[k] = LEAPS[k - 1] + leap;
            leap = up;
            up = (up - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        }
        for (int k = LEAPS.length - 2; k >= 0; k--) {
            LEAPS[k] = Math.max(LEAPS[k], LEAPS[k + 1]);
        }
        CLIMBS[0] = 0;
        for (double kick = 0.01; kick <= HopWater.KICK; kick += 0.01) {
            double y = 0.0;
            int ticks = 1;
            for (double v = kick; v > 0.0; v = (v - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
                y += v;
                ticks++;
            }
            for (int i = 1; i * INCH < y + INCH; i++) {
                CLIMBS[i] = Math.min(CLIMBS[i], ticks);
            }
        }
        for (int i = 1; i < LONGEST; i++) {
            CLIMBS[i] = Math.min(CLIMBS[i], i > (int) (HopWater.KICK / INCH) ? 1 + CLIMBS[i - (int) Math.round(HopWater.KICK / INCH)] : NEVER);
        }
        double vy = RISE;
        for (int k = 1; k < LONGEST; k++) {
            SINK[k] = SINK[k - 1] + vy;
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        }
    }

    private static final class Spot {
        private final double low;
        private final double high;
        private final double[][] rects;
        private final double[] hull;
        private final boolean climbs;
        private final boolean slime;
        private final boolean wide;
        private double lands;
        private boolean swims;
        private boolean flows;
        private int left = NEVER;
        private int slow = NEVER;
        private int up = NEVER;
        private int down = NEVER;
        private int above = NEVER;
        private int below = NEVER;
        private int leaves;
        private boolean leads;
        private int first;
        private int last;
        private double tip;
        private final double[] walls = {Double.NaN, Double.NaN, Double.NaN, Double.NaN};
        private final double[] stops;
        private int[] next;
        private List<Roof> roofs = Collections.emptyList();
        private double[] dip;
        private int hop;
        private double pace;
        private double dark;
        private Object place;
        private double[][] shores = {};
        private double[][] exits;
        private double[] unders = {};
        private Spot[] steps = {};
        private int id = -1;
        private final double[] sides;
        private int[] hops;
        private int via;
        private int spreads = -1;

        private Spot(Spot known) {
            this(known.low, known.high, known.rects, known.climbs, known.slime);
            this.lands = known.lands;
            this.swims = known.swims;
            this.flows = known.flows;
            this.first = known.first;
            this.last = known.last;
            this.tip = known.tip;
            this.roofs = known.roofs;
            this.dip = known.dip;
            this.hop = known.hop;
            this.pace = known.pace;
            this.dark = known.dark;
            this.place = known.place;
            this.shores = known.shores;
            this.exits = known.exits;
            this.unders = known.unders;
            this.steps = known.steps;
            this.id = known.id;
            System.arraycopy(known.walls, 0, walls, 0, walls.length);
            System.arraycopy(known.stops, 0, stops, 0, stops.length);
        }

        private Spot(double low, double high, double[][] rects, boolean climbs, boolean slime) {
            this.low = low;
            this.high = high;
            this.rects = rects;
            this.hull = HopRects.hull(rects);
            this.sides = HopCast.sides(hull);
            this.stops = hull.clone();
            this.climbs = climbs;
            this.slime = slime;
            this.wide = !climbs && Math.max(hull[1] - hull[0], hull[3] - hull[2]) > WIDE;
        }
    }

    private static final class Floor {
        private final int[][] touch;
        private final int[][] grip;

        private Floor(int n) {
            this.touch = new int[2][n];
            this.grip = new int[2][n];
        }

        private void raise(boolean calm, int[][] to) {
            for (int i = 0; i < to[0].length; i++) {
                touch[calm ? 1 : 0][i] = Math.max(touch[calm ? 1 : 0][i], to[0][i]);
                grip[calm ? 1 : 0][i] = Math.max(grip[calm ? 1 : 0][i], to[1][i]);
            }
        }
    }

    private static final class Roof {
        private final double feet;
        private final double[] rect;

        private Roof(double feet, double[] rect) {
            this.feet = feet;
            this.rect = rect;
        }

        private boolean over(double[] a, double[] b) {
            return HopRects.gap(rect, a) < BUMPED && HopRects.across(rect, HopRects.hull(a, b));
        }
    }

    private static final class Flight {
        private final double[] heights = new double[LONGEST];
        private final double y;
        private final double vy;
        private final double roof;
        private final byte[] first;
        private final byte[] steps;
        private int[] order;
        private int[] least;
        private int spreads = -1;

        private Flight(double y, double vy, double roof, int spots) {
            this.y = y;
            this.vy = vy;
            this.roof = roof;
            this.first = new byte[spots];
            this.steps = new byte[spots];
            heights[0] = y;
            for (int k = 1; k < LONGEST; k++) {
                vy = Math.abs(vy) < MovementRules.SPEED_CUT_1_8 ? 0.0 : vy;
                heights[k] = heights[k - 1] + vy;
                if (vy > 0.0 && heights[k] > roof) {
                    heights[k] = roof;
                    vy = 0.0;
                }
                vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            }
        }

        private static int place(double y, double vy, double roof) {
            long mix = Double.doubleToRawLongBits(y) * 31 + Double.doubleToRawLongBits(vy);
            mix = (mix * 31 + Double.doubleToRawLongBits(roof)) * 0x9E3779B97F4A7C15L;
            return (int) (mix >>> 53);
        }

        private boolean is(double y, double vy, double roof) {
            return this.y == y && this.vy == vy && this.roof == roof;
        }
    }

    private static final class Leap {
        private final int[] ticks;
        private final int[] more;
        private final HopEdge[][] edges;

        private Leap(int[] ticks, int[] more, HopEdge[][] edges) {
            this.ticks = ticks;
            this.more = more;
            this.edges = edges;
        }
    }

    private final List<Roof> roofs;
    private final List<Spot> spots;
    private final int[] places;
    private final HopGoal goal;
    private final Map<Object, Map<Object, Integer>> leaps;
    private final HopRunup.Floors runs;
    private final HopCast cast;
    private final Flight[] flights = new Flight[2 * MOST_FLIGHTS];
    private int flown;
    private Flight flight;
    private double[] heights;
    private final Leap[][] rising;
    private final Leap[][] falling;
    private byte[][][] entered;
    private double[] reach;
    private double[] pushes;
    private final double jump;
    private final double rises;
    private final double top;
    private final double past;
    private final double fastest;
    private final double run;
    private final double quick;
    private int[] pools;
    private int spreads;
    private int[][] reached;
    private boolean aims;
    private boolean sorted;
    private int work;
    private final Floor[] floors;
    private final int[][] quicks;
    private final int[][] calms;
    private HopGuide map;
    private int[] origin;
    private int[] locals;
    private Shared shared;
    private HopGuide maker;

    private static final class Shared {
        private final AtomicReferenceArray<AtomicIntegerArray> quicks;
        private final AtomicReferenceArray<AtomicIntegerArray> calms;

        private Shared(int spots) {
            this.quicks = new AtomicReferenceArray<AtomicIntegerArray>(spots);
            this.calms = new AtomicReferenceArray<AtomicIntegerArray>(spots);
        }
    }

    HopGuide(Map<Object, Map<Object, Integer>> leaps, Collection<HopScene> scenes, int ids, HopGoal goal, double jump, double run, double top, double vy, double past, Runnable goesOn) {
        this.spots = new ArrayList<Spot>();
        this.roofs = new ArrayList<Roof>();
        this.goal = goal;
        this.past = past;
        this.jump = jump;
        this.rises = rises(jump) + LEVEL;
        this.run = run;
        this.quick = RUN * HopTree.scale(run);
        this.top = top;
        this.fastest = Math.abs(vy);
        Map<String, Spot> pools = new HashMap<String, Spot>();
        this.places = new int[ids];
        Set<List<Object>> covers = new HashSet<List<Object>>();
        Arrays.fill(places, -1);
        for (HopScene scene : scenes) {
            scene.roofs.forEach((level, rects) -> Arrays.stream(rects).filter(rect -> covers.add(Arrays.<Object>asList(level, rect[0], rect[1], rect[2], rect[3]))).forEach(rect -> roofs.add(new Roof(level - HopScene.TALL, rect))));
            for (HopPad pad : scene.pads) {
                goesOn.run();
                if (places[pad.id] < 0) {
                    places[pad.id] = spots.size();
                    spots.add(new Spot(pad.height, pad.height, pad.rects(), false, pad.slime));
                }
                stops(scene, spots.get(places[pad.id]));
            }
            for (HopRung rung : scene.rungs) {
                int parts = (rung.top - rung.low) * PARTS;
                if (places[rung.id] < 0) {
                    places[rung.id] = spots.size();
                    for (int part = 0; part < parts; part++) {
                        double y = rung.low + part * PART;
                        spots.add(new Spot(y, y + PART, new double[][]{rung.cell()}, true, false));
                    }
                }
                int first = places[rung.id];
                for (int part = 0; part < parts; part++) {
                    Spot spot = spots.get(first + part);
                    spot.first = first;
                    spot.last = first + parts - 1;
                    spot.tip = rung.top;
                    walls(scene, rung, spot.low, spot.walls);
                }
            }
            for (HopWater.Pool pool : scene.water.pools) {
                String key = "water " + pool.low + " " + pool.high + Arrays.deepToString(pool.rects);
                Spot spot = pools.computeIfAbsent(key, k -> new Spot(pool.low, pool.high, pool.open(scene), true, false));
                if (!spot.swims) {
                    spot.swims = true;
                    spot.flows = pool.flows;
                    spots.add(spot);
                }
                spot.shores = pool.shores(scene, spot.shores);
            }
        }
        roofs.sort(Comparator.comparingDouble((Roof roof) -> roof.feet));
        if (goal != HopGoal.NOWHERE && !goal.climbs && (goal.rises > 0.0 || spots.stream().noneMatch(spot -> goal.level(spot.low)))) {
            Spot aim = new Spot(goal.height, goal.height, HopRects.shrunk(new double[][]{goal.box}, -quick), false, false);
            aim.lands = goal.rises > 0.0 ? goal.rises / MovementRules.FALL_DRAG + MovementRules.GRAVITY - LEVEL : 0.0;
            spots.add(aim);
        }
        this.leaps = leaps;
        this.runs = HopRunup.floors(run);
        this.cast = new HopCast(runs);
        this.rising = new Leap[spots.size()][];
        this.falling = new Leap[spots.size()][];
        for (int i = 0; i < spots.size(); i++) {
            spots.get(i).id = i;
        }
        List<Integer> among = scenes.stream().map(scene -> scene.id).collect(Collectors.toList());
        for (Spot spot : spots) {
            spot.place = Arrays.asList(among, jump, run, past, spot.low, spot.high, Arrays.deepToString(spot.rects), spot.swims, spot.lands);
            spot.roofs = spot.climbs ? spot.roofs : roofs(spot.low, jump);
            List<Roof> dips = spot.roofs.stream().filter(roof -> roof.feet < spot.low + jump && roof.over(spot.hull, spot.hull)).collect(Collectors.toList());
            spot.dip = dips.isEmpty() ? null : HopRects.hull(dips.stream().map(roof -> roof.rect).toArray(double[][]::new));
            spot.hop = dips.isEmpty() ? 0 : HopRunup.low(dips.stream().mapToDouble(roof -> roof.feet).min().getAsDouble() - spot.low, jump);
            spot.pace = dips.isEmpty() ? quick : Math.max(quick, HopRunup.pace(spot.hop, run));
            spot.dark = dips.isEmpty() ? 0.0 : Far.of(spot.dip[1] - spot.dip[0], spot.dip[3] - spot.dip[2]) + 2.0 * HOPPED;
        }
        spots.stream().filter(spot -> spot.swims).forEach(spot -> spot.exits = exits(spot));
        spots.stream().filter(spot -> !spot.climbs && spot.lands == 0.0).forEach(spot -> {
            goesOn.run();
            spot.unders = unders(spot);
            spot.steps = Arrays.stream(spot.unders).filter(low -> low >= spot.low - MovementRules.STEP_HEIGHT).mapToObj(low -> step(low, HopRects.shrunk(spot.rects, -quick))).toArray(Spot[]::new);
        });
        this.shared = goal == HopGoal.NOWHERE ? new Shared(spots.size()) : null;
        this.floors = new Floor[spots.size()];
        this.quicks = new int[spots.size()][];
        this.calms = new int[spots.size()][];
        spread(goesOn);
        sort();
    }

    HopGuide(HopGuide map, HopGoal goal, FastPlayer start, int[] low, int[] high, int within) {
        this.map = map;
        this.goal = goal;
        this.past = map.past;
        this.jump = map.jump;
        this.rises = map.rises;
        this.run = map.run;
        this.quick = map.quick;
        this.top = high[1];
        this.fastest = Math.abs(start.motionY);
        this.leaps = map.leaps;
        this.runs = map.runs;
        this.cast = new HopCast(runs);
        this.spots = new ArrayList<Spot>();
        double[] box = {low[0] - HopScene.HALF, high[0] + 1.0 + HopScene.HALF, low[2] - HopScene.HALF, high[2] + 1.0 + HopScene.HALF};
        this.roofs = map.roofs.stream().filter(roof -> HopRects.across(roof.rect, box)).collect(Collectors.toList());
        double[] here = {start.posX, start.posX, start.posZ, start.posZ};
        double far = quick * within + NEAR;
        this.locals = new int[map.spots.size()];
        int[] from = new int[locals.length + 2];
        for (int i = 0; i < locals.length; i++) {
            Spot known = map.spots.get(i);
            boolean near = HopRects.across(known.hull, box) && known.high >= low[1] && known.low <= high[1] + 3.0 && HopRects.gap(here, known.hull) + HopRects.gap(known.hull, goal.box) <= far;
            locals[i] = near ? spots.size() : -1;
            if (near) {
                from[spots.size()] = i;
                spots.add(new Spot(known));
            }
        }
        if (!goal.climbs && (goal.rises > 0.0 || spots.stream().noneMatch(spot -> goal.level(spot.low)))) {
            Spot aim = new Spot(goal.height, goal.height, HopRects.shrunk(new double[][]{goal.box}, -quick), false, false);
            aim.lands = goal.rises > 0.0 ? goal.rises / MovementRules.FALL_DRAG + MovementRules.GRAVITY - LEVEL : 0.0;
            from[spots.size()] = -1;
            spots.add(aim);
        }
        int dead = spots.size();
        from[dead] = -1;
        Spot lost = new Spot(-NEVER, -NEVER, new double[][]{HopGoal.NOWHERE.box}, false, false);
        lost.place = lost;
        spots.add(lost);
        this.origin = Arrays.copyOf(from, spots.size());
        for (int i = 0; i < spots.size(); i++) {
            Spot spot = spots.get(i);
            spot.id = i;
            if (spot.climbs && !spot.swims) {
                Spot known = map.spots.get(origin[i]);
                spot.first = i > 0 && origin[i] > known.first && locals[origin[i] - 1] >= 0 ? spots.get(i - 1).first : i;
                spot.last = i;
                for (int j = spot.first; j < i; j++) {
                    spots.get(j).last = i;
                }
            }
        }
        for (int i = 0; i < locals.length; i++) {
            locals[i] = locals[i] < 0 ? dead : locals[i];
        }
        this.rising = new Leap[spots.size()][];
        this.falling = new Leap[spots.size()][];
        this.places = Arrays.stream(map.places).map(at -> at < 0 ? at : locals[at]).toArray();
        this.floors = new Floor[spots.size()];
        this.quicks = new int[spots.size()][];
        this.calms = new int[spots.size()][];
        spread(() -> { });
        sort();
    }

    private int shared(int from, int to, boolean calm) {
        AtomicReferenceArray<AtomicIntegerArray> rows = calm ? map.shared.calms : map.shared.quicks;
        if (rows.get(origin[to]) == null) {
            rows.compareAndSet(origin[to], null, new AtomicIntegerArray(map.spots.size()));
        }
        AtomicIntegerArray row = rows.get(origin[to]);
        int known = row.get(origin[from]);
        if (known == 0) {
            maker = maker == null ? new HopGuide(map) : maker;
            known = 1 + maker.between(maker.spots.get(origin[from]), maker.spots.get(origin[to]), calm ? MovementRules.LADDER_SPEED : quick);
            row.set(origin[from], known);
        }
        return known - 1;
    }

    private int leaps(HopScene scene, FastPlayer start, int at, boolean calm, HopLeap.Effort effort, int most, HopLeap.Hope hope, BooleanSupplier stopped) {
        Spot spot = spots.get(at);
        int seen = NEVER;
        for (HopPad pad : scene.pads) {
            if (places[pad.id] == at) {
                HopLeap leap = new HopLeap(scene, start, goal, pad, null, effort, most, past > 0.0, hope, stopped);
                seen = Math.min(seen, leap.stand(calm, run));
                work += leap.work;
            }
        }
        for (HopRung rung : scene.rungs) {
            int part = at - places[rung.id];
            if (effort != HopLeap.Effort.QUICK && spot.climbs && part >= 0 && part < (rung.top - rung.low) * PARTS) {
                HopLeap leap = new HopLeap(scene, start, goal, null, rung, effort, most, past > 0.0, hope, stopped);
                for (int i = 0; i < HEIGHTS; i++) {
                    seen = Math.min(seen, leap.hang(spot.high - LEVEL - i * PART / HEIGHTS, RISE));
                    seen = Math.min(seen, leap.hang(spot.high - LEVEL - i * PART / HEIGHTS, LOOSE));
                }
                seen = Math.min(seen, leap.hang(spot.low, -(MovementRules.LADDER_FALL + MovementRules.GRAVITY) * MovementRules.FALL_DRAG));
                work += leap.work;
            }
        }
        return seen;
    }

    private static boolean isBeyond(HopNode node, int id) {
        return node.beyond != null && (node.beyond[id >> 6] & 1L << id) != 0L;
    }

    private void refuses(HopNode node, int id) {
        if (node.beyond == null) {
            node.beyond = new long[(spots.size() >> 6) + 1];
        } else if (node.before != null && node.beyond == node.before.beyond) {
            node.beyond = node.beyond.clone();
        }
        node.beyond[id >> 6] |= 1L << id;
    }

    private int[] order() {
        if (flight.spreads != spreads) {
            flight.spreads = spreads;
            long[] keys = new long[spots.size()];
            int count = 0;
            for (Spot b : spots) {
                int left = b.left >= NEVER ? NEVER : b.climbs && !b.swims ? via(b) : b.left;
                int ticks = left >= NEVER ? LONGEST : first(b, 0) + (b.climbs ? 0 : 1);
                ticks = left < NEVER && b.unders.length > 0 ? Math.min(ticks, steps(b) + 1) : ticks;
                if (ticks < LONGEST) {
                    keys[count++] = (long) (ticks + left) << 32 | b.id;
                }
            }
            Arrays.sort(keys, 0, count);
            flight.order = new int[count];
            flight.least = new int[count];
            for (int i = 0; i < count; i++) {
                flight.order[i] = (int) keys[i];
                flight.least[i] = (int) (keys[i] >> 32);
            }
        }
        return flight.order;
    }

    private int via(Spot at) {
        if (at.spreads != spreads) {
            at.spreads = spreads;
            int best = Math.min(at.below, at.above);
            for (int i = at.id + 1; i <= at.last; i++) {
                Spot up = spots.get(i);
                best = Math.min(best, (int) Math.max(0.0, (up.low - at.high) / RISE) + Math.min(up.above, up.below));
            }
            for (int i = at.id - 1; i >= at.first; i--) {
                Spot down = spots.get(i);
                best = Math.min(best, (int) Math.max(0.0, (at.low - down.high) / MovementRules.LADDER_FALL) + Math.min(down.above, down.below));
            }
            at.via = best;
        }
        return at.via;
    }

    private int[] pools() {
        if (pools == null) {
            pools = IntStream.range(0, spots.size()).filter(i -> spots.get(i).swims).toArray();
        }
        return pools;
    }

    HopGuide(HopGuide known) {
        this(known, known.spots, known.floors, known.quicks, known.calms);
        this.aims = known.aims;
        this.sorted = known.sorted;
        this.entered = known.entered;
        this.reach = known.reach;
        this.pushes = known.pushes;
    }

    private HopGuide(HopGuide known, List<Spot> spots, Floor[] floors, int[][] quicks, int[][] calms) {
        this.spots = spots;
        this.floors = floors;
        this.quicks = quicks;
        this.calms = calms;
        this.leaps = known.leaps;
        this.runs = known.runs;
        this.cast = new HopCast(runs);
        this.rising = known.rising;
        this.falling = known.falling;
        this.roofs = known.roofs;
        this.places = known.places;
        this.goal = known.goal;
        this.jump = known.jump;
        this.rises = known.rises;
        this.top = known.top;
        this.fastest = known.fastest;
        this.past = known.past;
        this.run = known.run;
        this.quick = known.quick;
        this.map = known.map;
        this.shared = known.shared;
        this.origin = known.origin;
        this.locals = known.locals;
    }

    HopGuide exact(Collection<HopScene> scenes, FastPlayer start, HopNode root, HopLeap.Effort effort, int most, BooleanSupplier stopped) {
        int n = spots.size();
        List<Spot> fresh = new ArrayList<Spot>();
        spots.forEach(spot -> fresh.add(new Spot(spot)));
        HopGuide sharp = new HopGuide(this, fresh, new Floor[n], copy(quicks), copy(calms));
        boolean sure = effort != HopLeap.Effort.QUICK;
        int[][] done = new int[2][n];
        sharp.spread(() -> { });
        for (int[] vague = sharp.vague(root, done, sure); vague.length > 0 && sharp.left(root) < most && sharp.work < MOST_WORK && !stopped.getAsBoolean(); vague = sharp.vague(root, done, sure)) {
            for (int at : vague) {
                Spot spot = sharp.spots.get(at);
                int[] left = {spot.left, spot.slow};
                boolean one = spot.climbs || !sure;
                for (int calm = 0; calm < (one ? 1 : 2); calm++) {
                    if (left[calm] <= done[calm][at] || left[calm] >= NEVER) {
                        continue;
                    }
                    done[calm][at] = sure ? left[calm] + DEEPER : NEVER;
                    int[][] floor = sure ? sharp.floor(scenes, start, at, calm == 1, effort, done[calm][at], stopped) : sharp.known(scenes, start, at, stopped);
                    if (floor == null || stopped.getAsBoolean()) {
                        continue;
                    }
                    sharp.floors[at] = sharp.floors[at] == null ? new Floor(n) : sharp.floors[at];
                    sharp.floors[at].raise(calm == 1, floor);
                    if (one) {
                        sharp.floors[at].raise(true, floor);
                    }
                }
                done[1][at] = one ? done[0][at] : done[1][at];
            }
            sharp.spread(() -> { });
        }
        sharp.sort();
        return sharp.left(root) < NEVER ? sharp : this;
    }

    private void sort() {
        for (Spot spot : spots) {
            spot.next = Arrays.stream(spot.next).mapToLong(id -> (long) spots.get(id).left << 32 | id).sorted().mapToInt(key -> (int) key).toArray();
        }
        for (Spot spot : spots) {
            spot.hops = Arrays.stream(spot.next).map(id -> cost(spot.id, id, false)).toArray();
        }
        entered = new byte[spots.size()][][];
        reach = IntStream.range(0, LONGEST).mapToDouble(k -> k == 0 ? 0.0 : quick * lead(k, jump)).toArray();
        pushes = IntStream.range(0, LONGEST).mapToDouble(k -> k == 0 ? 0.0 : push(k, jump)).toArray();
        sorted = true;
    }

    private static int[][] copy(int[][] of) {
        return Arrays.stream(of).map(row -> row == null ? null : row.clone()).toArray(int[][]::new);
    }

    private int[][] known(Collection<HopScene> scenes, FastPlayer start, int at, BooleanSupplier stopped) {
        Map<Object, Integer> known = leaps.get(spots.get(at).place);
        int[][] out = known == null ? floor(scenes, start, at, false, HopLeap.Effort.QUICK, NEVER, stopped) : new int[2][spots.size()];
        Map<Object, Integer> fresh = new HashMap<Object, Integer>();
        for (int to = 0; to < out[0].length; to++) {
            if (known == null) {
                fresh.put(spots.get(to).place, out[0][to]);
            } else {
                out[0][to] = known.getOrDefault(spots.get(to).place, 0);
                opens(at, to, out[0][to] == 0 ? NEVER : out[0][to], false);
            }
        }
        if (known == null && !stopped.getAsBoolean()) {
            leaps.put(spots.get(at).place, fresh);
        }
        return out;
    }

    private void opens(int from, int to, int ticks, boolean calm) {
        if (quicks[to] != null) {
            quicks[to][from] = calm || quicks[to][from] < NEVER ? quicks[to][from] : ticks;
            calms[to][from] = spots.get(from).climbs || calm(from, to) < NEVER ? calms[to][from] : ticks;
        }
    }

    private int[][] floor(Collection<HopScene> scenes, FastPlayer start, int at, boolean calm, HopLeap.Effort effort, int most, BooleanSupplier stopped) {
        boolean sure = effort != HopLeap.Effort.QUICK;
        Spot spot = spots.get(at);
        int[][] out = new int[2][spots.size()];
        Arrays.fill(out[0], NEVER);
        Arrays.fill(out[1], sure ? NEVER : 0);
        HopLeap.Hope hope = new HopLeap.Hope() {
            @Override
            public int left(HopNode node, int most) {
                return sure ? HopGuide.this.left(node, most) : 0;
            }

            @Override
            public int left(HopNode node, double y, boolean grips) {
                int to = part(node, y);
                return to < 0 ? NEVER : !sure ? 0 : grips ? spots.get(to).up : spots.get(to).left;
            }

            @Override
            public void arrived(HopNode node, double y, int ticks, boolean grips) {
                int to = part(node, y);
                out[grips ? 1 : 0][to] = Math.min(out[grips ? 1 : 0][to], ticks);
                opens(at, to, ticks, calm);
            }
        };
        int seen = NEVER;
        reached = sure ? out : null;
        for (HopScene scene : scenes) {
            seen = Math.min(seen, leaps(scene, start, at, calm, effort, most, hope, stopped));
        }
        reached = null;
        if (seen == NEVER && sure) {
            return null;
        }
        if (sure) {
            int hops = calm ? hops(spot) : NEVER;
            for (int to = 0; to < spots.size(); to++) {
                Spot b = spots.get(to);
                Floor known = calm ? floors[at] : null;
                out[0][to] = b.left >= NEVER ? 0 : Math.min(least(out[0][to], seen, most, b.left), known == null ? NEVER : hops + known.touch[0][to]);
                out[1][to] = b.left >= NEVER ? 0 : Math.min(least(out[1][to], seen, most, b.up), known == null ? NEVER : hops + known.grip[0][to]);
            }
        }
        for (int to = 0; to < spots.size() && spot.slime; to++) {
            int bounces = bounces(spot, spots.get(to), HopRects.gap(spot.rects, spots.get(to).rects), calm ? MovementRules.LADDER_SPEED : quick);
            out[0][to] = Math.min(out[0][to], bounces);
            out[1][to] = Math.min(out[1][to], bounces);
        }
        return out;
    }

    private static int least(int found, int seen, int most, int left) {
        return Math.min(found, seen > most ? Math.max(0, most + 1 - left) : seen);
    }

    private int hops(Spot spot) {
        int best = hops(spot, Double.POSITIVE_INFINITY);
        for (Roof roof : spot.roofs) {
            best = roof.over(spot.hull, spot.hull) ? Math.min(best, hops(spot, roof.feet)) : best;
        }
        return best;
    }

    private int hops(Spot spot, double roof) {
        int flight = flight(spot.low, jump, roof);
        int out = 1;
        while (out < flight && heights[out] > spot.low) {
            out++;
        }
        return out;
    }

    private int[] vague(HopNode root, int[][] done, boolean sure) {
        int[] way = new int[spots.size()];
        Arrays.fill(way, NEVER);
        PriorityQueue<int[]> open = new PriorityQueue<int[]>((a, b) -> Integer.compare(a[0], b[0]));
        int here = root.rung != null ? cell(root) : root.ground ? place(root.pad) : HopPad.NONE;
        int flight = here == HopPad.NONE ? flight(root.y, root.vy, Double.POSITIVE_INFINITY) : 0;
        int best = NEVER;
        for (int i = 0; i < way.length; i++) {
            Spot spot = spots.get(i);
            int ticks = here == i ? 0 : here != HopPad.NONE ? NEVER : spot.swims ? (int) (gap(root.shade.box(), spot) / quick) : ticks(root, spot, flight);
            if (ticks < NEVER) {
                way[i] = ticks;
                best = Math.min(best, ticks + spot.left);
                open.add(new int[]{ticks, i});
            }
        }
        while (!open.isEmpty()) {
            int[] at = open.poll();
            if (at[0] > way[at[1]]) {
                continue;
            }
            for (int to : spots.get(at[1]).next) {
                int ticks = at[0] + cost(at[1], to, false);
                if (ticks < way[to]) {
                    way[to] = ticks;
                    open.add(new int[]{ticks, to});
                }
            }
        }
        int least = NEVER;
        int[] all = new int[way.length];
        for (int i = 0; i < way.length; i++) {
            Spot spot = spots.get(i);
            boolean fresh = spot.left > done[0][i] || spot.slow > done[1][i] && spot.slow < NEVER;
            all[i] = fresh && !spot.swims && spot.left > 0 ? way[i] + spot.left : NEVER;
            least = Math.min(least, all[i]);
        }
        int late = best + SLACK;
        int most = sure ? Math.min(least, late) : late;
        return best >= NEVER ? new int[0] : IntStream.range(0, way.length).filter(i -> all[i] <= most).toArray();
    }

    private boolean isCalm(HopNode node) {
        double most = HopLeap.calm(run);
        for (int way = 0; way < HopShade.WAYS; way++) {
            if (node.shade.fastest(way) > most * (way < 2 ? 1.0 : Math.sqrt(2.0))) {
                return false;
            }
        }
        return true;
    }

    private int leaps(int from, int to, int cost, boolean calm) {
        Spot a = spots.get(from);
        Spot b = spots.get(to);
        if (floors[from] == null || cost == NEVER || same(a, b) || isStep(a, b)) {
            return cost;
        }
        int floor = floors[from].touch[calm ? 1 : 0][to];
        return floor == NEVER ? Math.min(NEVER, cost + MISSED) : Math.max(cost, floor);
    }

    private int cost(int from, int to, boolean calm) {
        return leaps(from, to, calm ? calm(from, to) : quicks[to][from], calm);
    }

    private static boolean isStep(Spot a, Spot b) {
        double rise = b.low - a.low;
        return !a.climbs && !b.climbs && rise >= 0.0 && rise <= MovementRules.STEP_HEIGHT && HopRects.gap(a.hull, b.hull) == 0.0;
    }

    private static void stops(HopScene scene, Spot spot) {
        for (double[] rect : scene.sweep(spot.low, spot.low + OVER)) {
            for (int axis = 0; axis < 4; axis += 2) {
                boolean beside = rect[2 - axis] < spot.hull[3 - axis] && rect[3 - axis] > spot.hull[2 - axis];
                if (beside && rect[axis] > spot.hull[axis] && rect[axis] <= spot.hull[axis + 1]) {
                    spot.stops[axis + 1] = Double.POSITIVE_INFINITY;
                }
                if (beside && rect[axis + 1] < spot.hull[axis + 1] && rect[axis + 1] >= spot.hull[axis]) {
                    spot.stops[axis] = Double.NEGATIVE_INFINITY;
                }
            }
        }
    }

    private static void walls(HopScene scene, HopRung rung, double y, double[] out) {
        for (int side = 0; side < out.length; side++) {
            for (double feet = y; feet <= y + PART; feet += PART) {
                double wall = scene.wall(rung, side, feet);
                if (wall == wall && !(side % 2 == 0 ? out[side] > wall : out[side] < wall)) {
                    out[side] = wall;
                }
            }
        }
    }

    private void spread(Runnable goesOn) {
        int n = spots.size();
        spreads++;
        ArrayDeque<Integer> open = new ArrayDeque<Integer>();
        boolean[] leads = new boolean[n];
        for (int i = 0; i < n; i++) {
            Spot spot = spots.get(i);
            boolean ends = spot.climbs == goal.climbs && spot.swims == goal.swims && (goal.swims ? spot.high > goal.low() && spot.low < goal.high() : goal.level(spot.low) && (goal.rises <= 0.0 || spot.lands > 0.0)) && HopRects.gap(spot.hull, goal.box) <= HopRunup.PAST;
            spot.left = ends ? 0 : NEVER;
            spot.slow = spot.left;
            spot.below = spot.left;
            spot.above = NEVER;
            spot.up = ends && spot.climbs ? 0 : NEVER;
            spot.down = spot.up;
            if (ends) {
                leads[i] = true;
                open.add(i);
            }
        }
        aims = !open.isEmpty();
        while (!open.isEmpty()) {
            int to = open.poll();
            if (quicks[to] == null) {
                goesOn.run();
                between(to);
            }
            for (int from = 0; from < n; from++) {
                if (!leads[from] && quicks[to][from] < NEVER) {
                    leads[from] = true;
                    open.add(from);
                }
            }
        }
        for (int i = 0; i < n; i++) {
            int from = i;
            spots.get(i).next = IntStream.range(0, n).filter(to -> leads[to] && quicks[to][from] < NEVER).toArray();
        }
        for (Spot spot : spots) {
            spot.leads = spot.climbs && !spot.swims && leads(spot);
        }
        for (boolean moved = true; moved; ) {
            moved = false;
            for (int i = 0; i < n; i++) {
                RunGroup.check();
                moved |= spots.get(i).climbs ? climbs(i) : leaves(i);
            }
        }
    }

    private boolean leads(Spot spot) {
        for (int i = spot.id + 1; i <= spot.last; i++) {
            if (spots.get(i).down == 0) {
                return false;
            }
            for (int to : spots.get(i).next) {
                if (!same(spot, spots.get(to)) && Arrays.binarySearch(spot.next, to) < 0) {
                    return false;
                }
            }
        }
        return true;
    }

    private void between(int to) {
        int n = spots.size();
        Spot b = spots.get(to);
        quicks[to] = new int[n];
        calms[to] = new int[n];
        if (map != null && origin[to] >= 0) {
            for (int i = 0; i < n; i++) {
                RunGroup.check();
                Spot from = spots.get(i);
                boolean own = origin[i] < 0 || from.slime;
                quicks[to][i] = i == to ? NEVER : own ? between(from, b, quick) : shared(i, to, false);
                calms[to][i] = quicks[to][i] == NEVER || from.climbs ? NEVER : own ? between(from, b, MovementRules.LADDER_SPEED) : shared(i, to, true);
            }
            return;
        }
        for (int i = 0; i < n; i++) {
            RunGroup.check();
            Spot from = spots.get(i);
            quicks[to][i] = i == to ? NEVER : between(from, b, quick);
            calms[to][i] = quicks[to][i] == NEVER || from.climbs ? NEVER : LATER;
        }
    }

    private int calm(int from, int to) {
        int known = calms[to][from];
        if (known == LATER) {
            known = calms[to][from] = between(spots.get(from), spots.get(to), MovementRules.LADDER_SPEED);
        }
        return known;
    }

    private int after(int from, int to, boolean calm) {
        return after(from, to, calm ? calm(from, to) : quicks[to][from], 0, calm);
    }

    private int after(int from, int to, int ticks, int gone, boolean calm) {
        Spot b = spots.get(to);
        int cost = Math.max(ticks, leaps(from, to, ticks, calm) - gone);
        Spot at = spots.get(from);
        if (at.climbs && !at.swims && (!b.climbs || b.swims)) {
            return Math.max(cost + b.slow, enters(new HopShade(at.hull, MovementRules.LADDER_SPEED), at.hull, to, cost, NEVER));
        }
        if (!b.climbs || b.swims) {
            return Math.max(cost + (at.climbs ? b.slow : b.left), entered(at, to, cost + gone) - gone);
        }
        int grips = floors[from] == null ? cost : Math.max(cost, floors[from].grip[calm ? 1 : 0][to] - gone);
        return Math.min(cost + b.down, grips + b.up);
    }

    private int entered(Spot from, int id, int ticks) {
        Spot at = spots.get(id);
        if (!sorted || ticks >= LONGEST || !at.wide || at.left >= NEVER) {
            return enters(from.hull, id, ticks);
        }
        byte[][] row = entered[from.id];
        if (row == null) {
            row = entered[from.id] = new byte[spots.size()][];
        }
        if (row[id] == null) {
            row[id] = new byte[LONGEST];
        }
        int out = row[id][ticks];
        if (out == 0) {
            out = enters(from.hull, id, ticks) + 1;
            if (out <= Byte.MAX_VALUE) {
                row[id][ticks] = (byte) out;
            }
        }
        return out - 1;
    }

    private int enters(double[] box, int id, int ticks) {
        Spot at = spots.get(id);
        if (!at.wide || at.left >= NEVER) {
            return ticks + at.left;
        }
        if (at.left == 0) {
            double gap = gap(box, new double[][]{goal.box});
            int flies = Math.min(ticks, LONGEST - 1);
            return Math.max(ticks, (int) (past > 0.0 && flies > 0 ? ticks + walks(at, gap - past - quick * lead(flies, jump) - push(flies, jump)) : walks(at, gap)));
        }
        int best = NEVER;
        if (sorted) {
            int floor = ticks + at.left;
            for (int i = 0; i < at.next.length && best > floor; i++) {
                Spot b = spots.get(at.next[i]);
                if (ticks + b.left >= best) {
                    break;
                }
                int hop = at.hops[i];
                int least = ticks + hop + b.left;
                if (least < best) {
                    double walks = hop >= LONGEST ? 0.0 : gap(box, b) - past - reach[hop] - pushes[hop];
                    best = Math.min(best, Math.max(least, (int) walks(at, walks) + hop + b.left));
                }
            }
            return Math.max(floor, best);
        }
        for (int to : at.next) {
            Spot b = spots.get(to);
            int hop = cost(id, to, false);
            int least = ticks + hop + b.left;
            if (least < best) {
                double walks = hop > LONGEST ? 0.0 : gap(box, b) - past - quick * lead(hop, jump) - push(hop, jump);
                best = Math.min(best, Math.max(least, (int) walks(at, walks) + hop + b.left));
            }
        }
        return Math.max(ticks + at.left, best);
    }

    private int enters(HopShade from, double[] box, int id, int ticks, int most) {
        Spot at = spots.get(id);
        int known = enters(box, id, ticks);
        if (!at.wide || at.left == 0 || known >= most || ticks >= LONGEST) {
            return known;
        }
        Flight own = flight;
        int best = most;
        for (int i = 0; sorted && i < at.next.length && best > known; i++) {
            Spot b = spots.get(at.next[i]);
            if (ticks + b.left >= best) {
                break;
            }
            int hop = at.hops[i];
            if (ticks + hop + b.left < best) {
                best = Math.min(best, ticks + Math.max(hop, crosses(from, ticks, at, b, best - ticks)) + b.left);
            }
        }
        for (int to : sorted ? NOWHERE : at.next) {
            Spot b = spots.get(to);
            if (ticks + b.left < best) {
                best = Math.min(best, ticks + Math.max(cost(id, to, false), crosses(from, ticks, at, b, best - ticks)) + b.left);
            }
        }
        flies(own);
        return Math.max(known, best);
    }

    private int crosses(HopShade from, int gone, Spot at, Spot b, int most) {
        double rise = b.low - at.low;
        if (b.climbs || b.swims || rise >= 0.0 && rise <= MovementRules.STEP_HEIGHT) {
            return 0;
        }
        int out = Math.min(ticks(from, gone, at.low, at, b, jump, most), rise < 0.0 ? ticks(from, gone, at.low, at, b, 0.0, most) - 1 : NEVER);
        return Math.min(out, under(from, gone, at, b, most));
    }

    private int under(HopShade from, int gone, Spot at, Spot b, int most) {
        int out = NEVER;
        for (Spot step : b.low - at.low > MovementRules.STEP_HEIGHT ? b.steps : NONE) {
            if (step.low <= at.low + rises) {
                out = Math.min(out, ticks(from, gone, at.low, at, step, jump, Double.POSITIVE_INFINITY, most));
            }
        }
        return out;
    }

    private static Spot step(double low, double[][] rects) {
        Spot out = new Spot(low, low, rects, false, false);
        out.left = 0;
        return out;
    }

    private boolean leaves(int id) {
        Spot from = spots.get(id);
        int left = from.left;
        int slow = from.slow;
        for (int to : from.next) {
            int least = spots.get(to).left;
            if (least < NEVER) {
                left = quicks[to][id] + least < left ? Math.min(left, after(id, to, false)) : left;
                slow = least < slow && calm(id, to) + least < slow ? Math.min(slow, after(id, to, true)) : slow;
            }
        }
        boolean moved = left < from.left || slow < from.slow;
        from.left = left;
        from.slow = slow;
        return moved;
    }

    private boolean climbs(int id) {
        Spot from = spots.get(id);
        int up = from.up;
        int down = from.down;
        int leaves = NEVER;
        for (int next : from.next) {
            Spot to = spots.get(next);
            leaves = same(from, to) ? leaves : Math.min(leaves, quicks[next][id] + to.slow);
        }
        from.leaves = from.leads ? leaves : 0;
        for (int next : from.next) {
            Spot to = spots.get(next);
            boolean rises = to.low >= from.high;
            if (to.left >= NEVER) {
                continue;
            }
            if (same(from, to)) {
                int cost = cost(id, next, false);
                up = rises ? Math.min(up, Math.max(from.leaves, cost + Math.min(to.up, to.down))) : up;
                down = rises ? down : Math.min(down, cost + to.down);
                continue;
            }
            if (quicks[next][id] + to.left >= (rises ? Math.max(from.above, up) : Math.max(from.below, down))) {
                continue;
            }
            int after = after(id, next, false);
            if (rises) {
                from.above = Math.min(from.above, after);
                up = Math.min(up, after);
            } else {
                from.below = Math.min(from.below, after);
                down = Math.min(down, after);
            }
        }
        boolean moved = up < from.up || down < from.down;
        from.up = up;
        from.down = down;
        from.left = Math.min(from.left, Math.min(up, down));
        from.slow = from.left;
        return moved;
    }

    private static boolean same(Spot a, Spot b) {
        return a.climbs && b.climbs && !a.swims && !b.swims && a.hull[0] == b.hull[0] && a.hull[2] == b.hull[2];
    }

    private int between(Spot a, Spot b, double speed) {
        if (!a.climbs && !a.slime && b.low > a.low + rises + (b.climbs ? 0.0 : BLIP)) {
            return NEVER;
        }
        double gap = HopRects.gap(a.rects, b.rects);
        if (a.swims) {
            double up = b.low - a.high;
            if (b.swims && gap > 0.0) {
                up = Math.max(up, WALL);
            }
            return up > HopWater.HOP || gap > HopWater.FAR ? NEVER : 1 + Math.max(Math.max((int) (gap / quick), b.swims && gap > 0.0 ? CLIMBS[(int) (WALL / INCH)] : climbs(up, b)), sinks(a.low, -SUNK, b.high));
        }
        if (same(a, b)) {
            return a.high == b.low ? (int) (PART / RISE) : b.high == a.low ? (int) (PART / MovementRules.LADDER_FALL) : NEVER;
        }
        if (a.climbs && !b.climbs && gap == 0.0 && b.low >= a.low && b.low < a.high) {
            return 1;
        }
        if (a.climbs) {
            return off(a.low, a.high, a.tip, b, gap, gap, 0);
        }
        double rise = b.low - a.low;
        if (b.lands == 0.0 && rise >= 0.0 && rise <= MovementRules.STEP_HEIGHT && gap <= (past > 0.0 ? past + quick : 0.0)) {
            return 1;
        }
        int best = Math.min(leaves(a, jump, b, gap, speed), rise < 0.0 ? leaves(a, 0.0, b, gap, speed) : NEVER);
        for (Spot step : rise > MovementRules.STEP_HEIGHT && !a.climbs ? b.steps : NONE) {
            best = step.low <= a.low + rises ? Math.min(best, leaves(a, jump, step, HopRects.gap(a.rects, step.rects), speed)) : best;
        }
        if (best == NEVER && !b.climbs && b.lands == 0.0 && rise > MovementRules.STEP_HEIGHT && rise < BLIP + OVER) {
            best = Math.min(NEVER, BLIPS + leaves(a, jump, new Spot(b.low - BLIP, b.high - BLIP, b.rects, false, false), gap, speed));
        }
        return Math.min(best, bounces(a, b, gap, speed));
    }

    private int bounces(Spot a, Spot b, double gap, double speed) {
        int best = NEVER;
        double most = a.slime ? Math.max(fastest, fallen(top - a.low)) : 0.0;
        for (double up = BOUNCE; up < most + BOUNCE; up += BOUNCE) {
            best = Math.min(best, bounced(a, up, b, gap, speed));
        }
        return best;
    }

    private int bounced(Spot a, double up, Spot b, double gap, double speed) {
        int flight = flight(a.low, up - BOUNCE, Double.POSITIVE_INFINITY);
        double[] low = heights;
        flight(a.low, up, Double.POSITIVE_INFINITY);
        double[] high = heights;
        for (int k = 1; k < flight; k++) {
            boolean meets = b.climbs ? Math.max(high[k - 1], high[k]) >= b.low && Math.min(low[k - 1], low[k]) < b.high
                    : low[k + 1] <= b.low && high[k] >= b.low && low[k] - low[k + 1] > b.lands;
            if (meets && gap <= past + quick * lead(k, up) + push(k, up)) {
                int ticks = HopRunup.NEVER;
                for (double[] edge : a.rects) {
                    ticks = Math.min(ticks, HopShade.runup(a.hull, edge, b.hull, lead(k, up), push(k, up), speed, run, 0));
                }
                if (ticks < HopRunup.NEVER) {
                    return Math.min(NEVER, ticks + k + (b.swims ? dives(a, b, k, up) : b.climbs ? 0 : 1));
                }
            }
        }
        return NEVER;
    }

    private double[][] exits(Spot pool) {
        return spots.stream().filter(to -> to != pool).map(to -> new double[]{to.low, between(pool, to, quick)}).filter(exit -> exit[1] < NEVER).toArray(double[][]::new);
    }

    private double[] unders(Spot b) {
        return spots.stream().filter(a -> !a.climbs && a.low < b.low - LEVEL && a.low > b.low - MovementRules.STEP_HEIGHT - 1.0 && HopRects.gap(a.rects, b.rects) <= HopRunup.PAST + quick).mapToDouble(a -> a.low).distinct().toArray();
    }

    private static int dives(Spot pool, double y, double vy, int wall) {
        int best = NEVER;
        for (double[] exit : pool.exits) {
            best = Math.min(best, Math.max(0, HopWater.rises(y, vy, wall, pool.high, exit[0]) - (int) exit[1]));
        }
        return best;
    }

    private int dives(Spot from, Spot pool, int k, double up) {
        double gap = Double.POSITIVE_INFINITY;
        for (double[] rect : from.rects) {
            gap = Math.min(gap, gap(rect, pool.shores));
        }
        int wall = 1;
        while (k + wall < LONGEST - 1 && gap > past + quick * lead(k + wall, up) + push(k + wall, up)) {
            wall++;
        }
        return dives(pool, heights[k], heights[k + 1] - heights[k], wall);
    }

    private static double fallen(double deep) {
        double vy = 0.0;
        for (double y = 0.0; y < deep; y += vy) {
            vy = (vy + MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        }
        return vy;
    }

    private static int carried(HopNode node, Spot at, Spot b, double gap, int wall) {
        int best = NEVER;
        double y = node.y;
        double vy = Math.max(node.vy, -MovementRules.LADDER_FALL);
        for (int k = 1; k == 1 || vy > 0.0; k++) {
            y += vy;
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            best = Math.min(best, k + off(y, y, at.tip, b, Math.max(0.0, gap - k * MovementRules.LADDER_SPEED), 0.0, Math.max(0, wall - k)));
        }
        return best;
    }

    private static int off(double low, double high, double top, Spot b, double gap, double least, int wall) {
        int best = NEVER;
        for (int k = 1; k < LONGEST - 1 && k < best; k++) {
            double reach = MovementRules.LADDER_SPEED * LEAD[k] + PUSH[k];
            if (least > reach || b.low - SINK[k] > top + OUT || low + SINK[b.climbs ? k : k + 1] >= b.high + (b.climbs ? 0.0 : LEVEL)) {
                continue;
            }
            double up = b.low - high - SINK[k];
            double climbs = Math.max(0.0, Math.ceil(up / RISE - LEVEL));
            if (!b.climbs && low + climbs * RISE + SINK[k + 1] >= b.high + LEVEL) {
                climbs += Math.min(DETOUR, Math.max(0.0, Math.ceil((up - (climbs - 1.0) * RISE) / LOOSE - LEVEL) - 1.0));
            }
            double waits = Math.max(wall + climbs, (gap - reach) / MovementRules.LADDER_SPEED);
            best = Math.min(best, (int) Math.max(0.0, Math.ceil(waits - LEVEL)) + k + (b.climbs ? 0 : 1));
        }
        return best;
    }

    private static double rises(double up) {
        double out = 0.0;
        for (double vy = up; vy > 0.0; vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
            out += vy;
        }
        return out;
    }

    private List<Roof> roofs(double y, double up) {
        double top = y + rises(up);
        int from = firstRoof(y, true);
        return roofs.subList(from, Math.max(from, firstRoof(top, false)));
    }

    private int firstRoof(double feet, boolean above) {
        int low = 0;
        int high = roofs.size();
        while (low < high) {
            int middle = (low + high) >>> 1;
            if (above ? roofs.get(middle).feet > feet : roofs.get(middle).feet >= feet) {
                high = middle;
            } else {
                low = middle + 1;
            }
        }
        return low;
    }

    private int leaves(Spot a, double up, Spot b, double gap, double speed) {
        int best = leaves(a, up, Double.POSITIVE_INFINITY, b, gap, speed);
        double last = Double.NaN;
        for (Roof roof : up == jump ? a.roofs : Collections.<Roof>emptyList()) {
            if (roof.feet != last && roof.feet >= b.low && roof.over(a.hull, b.hull)) {
                last = roof.feet;
                best = Math.min(best, leaves(a, up, roof.feet, b, gap, speed));
            }
        }
        return best;
    }

    private int leaves(Spot a, double up, double roof, Spot b, double gap, double speed) {
        int flight = flight(a.low, up, roof);
        for (int k = first(b, 1); k < flight; k++) {
            if (gap <= past + quick * lead(k, up) + push(k, up) && meets(b, k)) {
                int ticks = HopRunup.NEVER;
                for (double[] edge : a.rects) {
                    ticks = Math.min(ticks, HopShade.runup(a.hull, edge, b.hull, lead(k, up), push(k, up), speed, run, up > 0.0 ? a.hop : 0));
                }
                if (ticks < HopRunup.NEVER) {
                    int off = up == 0.0 && ticks == 0 ? 1 : 0;
                    return Math.min(NEVER, Math.max(1, ticks + k + (b.swims ? dives(a, b, k, up) : b.climbs ? 0 : 1) - off));
                }
            }
        }
        return NEVER;
    }

    private static double lead(int k, double up) {
        return up > 0.0 ? 1.0 + SLOPE * LEAD[k - 1] : 1.0 + SLOPE * LEAD[k - 1];
    }

    private double push(int k, double up) {
        return (run + (up > 0.0 ? MovementRules.SPRINT_JUMP_PUSH : 0.0)) * lead(k, up) + PUSH[k - 1];
    }

    private void flies(Flight next) {
        flight = next;
        heights = next == null ? null : next.heights;
    }

    private int flight(double y, double vy, double roof) {
        int at = Flight.place(y, vy, roof);
        while (flights[at] != null && !flights[at].is(y, vy, roof)) {
            at = at + 1 & flights.length - 1;
        }
        if (flights[at] == null) {
            if (++flown > MOST_FLIGHTS) {
                Arrays.fill(flights, null);
                flown = 1;
                at = Flight.place(y, vy, roof);
            }
            flights[at] = new Flight(y, vy, roof, spots.size());
        }
        flies(flights[at]);
        return LONGEST - 1;
    }

    private int first(Spot b, int from) {
        if (b.id < 0) {
            return from;
        }
        int known = flight.first[b.id];
        if (known == 0) {
            int k = 0;
            while (k < LONGEST - 1 && !meets(b, k)) {
                k++;
            }
            known = k + 1;
            flight.first[b.id] = (byte) known;
        }
        return Math.max(from, known - 1);
    }

    private boolean meets(Spot b, int k) {
        if (b.climbs) {
            double before = heights[Math.max(0, k - 1)];
            return Math.max(before, heights[k]) >= b.low && Math.min(before, heights[k]) < b.high;
        }
        return heights[k + 1] <= b.low && heights[k] >= b.low && heights[k] - heights[k + 1] > b.lands;
    }

    boolean aims() {
        return aims;
    }

    int left(HopNode node) {
        return left(node, NEVER);
    }

    int left(HopNode node, int most) {
        double[] box = node.shade.box();
        if (goal.kicks() && !node.ground && node.y < goal.low()) {
            for (int id : pools()) {
                Spot pool = spots.get(id);
                if (node.y >= pool.low && node.y <= pool.high && gap(box, pool) == 0.0) {
                    return Math.max(HopWater.rises(node.y, node.vy, NEVER, pool.high, goal.low()), kicks(node, box));
                }
            }
        }
        if (goal.swims && !node.ground && goal.level(node.y)) {
            return Math.max((int) (HopRects.gap(box, goal.box) / quick), goal.kicks() ? kicks(node, box) : node.rung == null ? flies(node, most) : 0);
        }
        if (goal.climbs ? !goal.swims && node.rung != null && goal.level(node.y) : node.ground && goal.level(node.y)) {
            double gap = HopRects.gap(box, goal.box);
            int id = node.ground ? place(node.pad) : cell(node);
            if (id == HopPad.NONE || node.kind == HopNode.Kind.EDGE || spots.get(id).left == 0) {
                return (int) walks(id == HopPad.NONE ? null : spots.get(id), Math.max(0.0, gap - Math.min(BURST * HopTree.scale(run), Math.hypot(node.shade.fastest(0), node.shade.fastest(1)))));
            }
        }
        if (node.caught || node.ground && node.pad.id == HopPad.NONE) {
            return drifts(node, box);
        }
        return node.ground ? stands(node, box, most) : node.rung != null ? Math.min(hangs(node, box, most), leaving(node)) : flies(node, most);
    }

    private double walks(Spot at, double gap) {
        double dark = at == null ? 0.0 : Math.max(0.0, Math.min(at.dark, gap));
        return dark == 0.0 ? gap / quick : dark / at.pace + (gap - dark) / quick;
    }

    private int kicks(HopNode node, double[] box) {
        int best = NEVER;
        for (int id : pools()) {
            Spot pool = spots.get(id);
            if (node.y >= pool.low && node.y <= pool.high && gap(box, pool) == 0.0) {
                int wall = NEVER;
                for (double[] shore : pool.shores) {
                    wall = Math.min(wall, reaches(node, pool, shore));
                }
                best = Math.min(best, Math.max(wall, reaches(node, pool, goal.rim()) - 1));
            }
        }
        return best < NEVER ? best : 0;
    }

    private int rims(HopNode node, Spot pool, int k) {
        double keeps = Math.pow(MovementRules.AIR_DRAG, k);
        double pace = PUSH[k + 1] - PUSH[k];
        int out = 0;
        while (out < LONGEST - 1 && !node.shade.reaches(goal.rim(), LEAD[k] + keeps * GLIDE[out], PUSH[k] + pace * GLIDE[out] + (pool.flows ? DRIFT[out] : SWIM[out]))) {
            out++;
        }
        return Math.max(0, out - 1);
    }

    private static int leaving(HopNode node) {
        HopNode at = node;
        for (int i = 0; i < SLIDES && at.kind == HopNode.Kind.SLIDE && at.before != null; i++) {
            at = at.before;
        }
        return at != node && at.kind == HopNode.Kind.CLIMB && node.before.score >= node.tick ? node.before.score - node.tick : NEVER;
    }

    private int place(HopPad pad) {
        return pad.id == HopPad.NONE ? HopPad.NONE : places[pad.id];
    }

    private int drifts(HopNode node, double[] box) {
        int best = NEVER;
        double most = node.y + jump;
        for (int k = 1, flight = node.caught ? 0 : flight(node.y, jump, Double.POSITIVE_INFINITY); k < flight; k++) {
            most = Math.max(most, heights[k]);
        }
        for (Spot b : spots) {
            if (b.left < NEVER && b.low <= most) {
                best = Math.min(best, 1 + (int) (gap(box, b) / quick) + b.left);
            }
        }
        return best;
    }

    private int stands(HopNode node, double[] box, int most) {
        Spot at = spots.get(place(node.pad));
        boolean calm = isCalm(node);
        double speed = Math.hypot(node.shade.fastest(0), node.shade.fastest(1));
        boolean over = Arrays.stream(at.rects).noneMatch(rect -> HopRects.inside(box, rect));
        int best = most;
        for (int id : at.next) {
            Spot b = spots.get(id);
            if (b.left >= best) {
                if (sorted) {
                    break;
                }
                continue;
            }
            double gap = gap(box, b);
            double rise = b.low - at.low;
            int ticks = Math.min(ticks(node.shade, 0, node.y, at, b, jump, best), rise <= 0.0 ? ticks(node.shade, 0, node.y, at, b, 0.0, over ? best + 1 : best) - (over ? 1 : 0) : NEVER);
            if (b.lands == 0.0 && rise >= 0.0 && rise <= MovementRules.STEP_HEIGHT) {
                double walk = WALK * HopTree.scale(run);
                boolean bows = rise > jump || rise > 0.0 && at.roofs.stream().anyMatch(roof -> roof.feet < at.low + jump && HopRects.gap(box, roof.rect) <= quick);
                double pace = Math.max(walk, rise > 0.0 ? speed + run : 0.0) + (bows ? MovementRules.SPRINT_JUMP_PUSH : 0.0);
                int steps = 1;
                for (double left = gap - pace; left >= 0.0 && steps < ticks; left -= pace) {
                    pace = Math.max(walk, pace * KEPT + run);
                    steps++;
                }
                ticks = Math.min(ticks, steps);
            }
            ticks = Math.min(ticks, under(node.shade, 0, at, b, best));
            best = Math.min(best, after(place(node.pad), id, ticks, 0, calm));
            best = node.vy > 0.0 ? Math.min(best, ticks(node.shade, 0, node.y, at, b, node.vy, best) + b.left) : best;
        }
        return best;
    }

    private Leap leap(Spot at, Spot b, double up) {
        Leap[][] all = up > 0.0 ? rising : falling;
        Leap[] known = all[at.id];
        if (known == null) {
            known = all[at.id] = new Leap[spots.size()];
        }
        Leap out = known[b.id];
        if (out == null) {
            out = known[b.id] = leaps(at, b, up);
        }
        return out;
    }

    private Leap leaps(Spot at, Spot b, double up) {
        int[] more = new int[LONGEST];
        Arrays.fill(more, NEVER);
        leaps(at, b, up, Double.POSITIVE_INFINITY, more);
        double last = Double.NaN;
        for (Roof roof : up > 0.0 ? at.roofs : Collections.<Roof>emptyList()) {
            if (roof.feet != last && roof.feet >= b.low && roof.over(at.hull, b.hull)) {
                last = roof.feet;
                leaps(at, b, up, roof.feet, more);
            }
        }
        int[] ticks = IntStream.range(0, LONGEST).filter(k -> more[k] < NEVER).toArray();
        int[] rests = new int[ticks.length];
        HopEdge[][] edges = new HopEdge[ticks.length][];
        for (int i = 0; i < ticks.length; i++) {
            int k = ticks[i];
            rests[i] = k + more[k];
            edges[i] = Arrays.stream(at.rects).map(edge -> new HopEdge(at.hull, edge, b.hull, lead(k, up), push(k, up), up > 0.0 ? at.dip : null, at.hop)).toArray(HopEdge[]::new);
        }
        return new Leap(ticks, rests, edges);
    }

    private void leaps(Spot at, Spot b, double up, double roof, int[] more) {
        int flight = flight(at.low, up, roof);
        for (int k = first(b, 1); k < flight; k++) {
            if (meets(b, k)) {
                more[k] = Math.min(more[k], b.swims ? dives(at, b, k, up) : b.climbs ? 0 : 1);
            }
        }
    }

    private int ticks(HopShade from, int gone, Leap leap, Spot b, int most) {
        int best = NEVER;
        for (int i = 0; i < leap.ticks.length && leap.ticks[i] + b.left < most && leap.ticks[i] < best; i++) {
            int ticks = Math.min(best, most - b.left) - leap.more[i];
            for (HopEdge edge : leap.edges[i]) {
                ticks = Math.min(ticks, cast.runup(from, gone, edge, ticks));
            }
            best = Math.min(best, ticks + leap.more[i]);
        }
        return best;
    }

    private int ticks(HopShade from, int gone, double y, Spot at, Spot b, double up, int most) {
        if (y == at.low && (up == jump || up == 0.0)) {
            return ticks(from, gone, leap(at, b, up), b, most);
        }
        int best = ticks(from, gone, y, at, b, up, Double.POSITIVE_INFINITY, most);
        double last = Double.NaN;
        for (Roof roof : up == jump ? at.roofs : Collections.<Roof>emptyList()) {
            if (roof.feet != last && roof.feet >= b.low && roof.over(at.hull, b.hull)) {
                last = roof.feet;
                best = Math.min(best, ticks(from, gone, y, at, b, up, roof.feet, most));
            }
        }
        return best;
    }

    private int ticks(HopShade from, int gone, double y, Spot at, Spot b, double up, double roof, int most) {
        int flight = flight(y, up, roof);
        int best = NEVER;
        for (int k = first(b, 1); k < flight && k + b.left < most && k < best; k++) {
            if (meets(b, k)) {
                int ticks = NEVER;
                for (double[] edge : at.rects) {
                    ticks = Math.min(ticks, cast.runup(from, gone, new HopEdge(at.hull, edge, b.hull, lead(k, up), push(k, up), up > 0.0 ? at.dip : null, at.hop), ticks));
                }
                best = Math.min(best, ticks + k + (b.swims ? dives(at, b, k, up) : b.climbs ? 0 : 1));
            }
        }
        return best;
    }

    private static double gap(double[] box, Spot b) {
        return gap(box, b.rects);
    }

    private static double gap(double[] box, double[][] rects) {
        double out = Double.POSITIVE_INFINITY;
        for (double[] rect : rects) {
            out = Math.min(out, HopRects.gap(box, rect));
        }
        return out;
    }

    private int part(HopNode node, double y) {
        return node.ground ? place(node.pad) : cell(node.rung, y);
    }

    private int cell(HopNode node) {
        return cell(node.rung, node.y);
    }

    private int cell(HopRung rung, double y) {
        int part = Math.max(0, Math.min((rung.top - rung.low) * PARTS - 1, (int) ((y - rung.low) * PARTS)));
        return map == null ? places[rung.id] + part : locals[map.places[rung.id] + part];
    }

    private int hangs(HopNode node, double[] box, int most) {
        int best = most;
        Spot at = spots.get(cell(node));
        int flight = flight(node.y, node.vy, Double.POSITIVE_INFINITY);
        double top = node.y;
        int wall = node.side >= 0 ? 0 : wall(node, at, 0);
        double high = node.y;
        for (int k = 1; heights[k] > top; k++) {
            top = heights[k];
            high = Math.max(high, top - Math.max(0, k - wall) * RISE);
        }
        int leaves = NEVER;
        for (int id : at.next) {
            Spot b = spots.get(id);
            if (sorted && b.left >= best) {
                leaves = Math.min(leaves, best);
                break;
            }
            if (same(at, b)) {
                continue;
            }
            if (b.slow >= best) {
                leaves = Math.min(leaves, b.slow);
                continue;
            }
            double gap = gap(box, b);
            int ticks = Math.min(ticks(node, b, flight), off(node.y, high, at.tip, b, gap, 0.0, b.low > top ? wall : 0));
            ticks = ticks > 1 && !b.climbs ? Math.min(ticks, carried(node, at, b, gap, b.low > top ? wall : 0)) : ticks;
            int cost = node.vy > RISE + LEVEL ? Math.max(1, ticks) : leaps(cell(node), id, Math.max(1, ticks), false);
            leaves = Math.min(leaves, Math.max(1, ticks) + b.slow);
            best = Math.min(best, Math.max(cost + b.slow, enters(node.shade, box, id, cost, best)));
        }
        return climbs(node, cell(node), node.y, high, 0, wall, at.leads ? leaves : 0, best);
    }

    private static int climbs(double up, Spot b) {
        return up <= 0.0 ? 0 : b.climbs ? (int) (up / HopWater.KICK) : CLIMBS[Math.min(LONGEST - 1, (int) (up / INCH))];
    }

    private static int sinks(double y, double vy, double to) {
        int out = 0;
        while (y > to && out < NEVER) {
            y += vy;
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            out++;
        }
        return out;
    }

    private static int reaches(HopNode node, Spot pool, double[] to) {
        int ticks = 0;
        while (ticks < LONGEST - 1 && !node.shade.reaches(to, GLIDE[ticks], pool.flows ? DRIFT[ticks] : SWIM[ticks])) {
            ticks++;
        }
        return ticks;
    }

    private int swims(HopNode node, Spot pool, double[] box) {
        int best = NEVER;
        int wall = LONGEST;
        for (double[] shore : pool.shores) {
            wall = Math.min(wall, reaches(node, pool, shore));
        }
        for (int id : pool.next) {
            Spot b = spots.get(id);
            double wide = Double.POSITIVE_INFINITY;
            for (double[] rect : pool.rects) {
                wide = Math.min(wide, gap(rect, b));
            }
            double[] to = {b.hull[0] - wide, b.hull[1] + wide, b.hull[2] - wide, b.hull[3] + wide};
            int ticks = Math.max(HopWater.rises(node.y, node.vy, wall, pool.high, b.low), sinks(node.y, node.vy, b.high) - strides(wide));
            while (ticks + b.left < best && ticks < LONGEST - 1 && !node.shade.reaches(to, GLIDE[ticks], pool.flows ? DRIFT[ticks] : SWIM[ticks])) {
                ticks++;
            }
            if (!b.climbs || b.swims && wide > 0.0) {
                ticks = Math.max(ticks, (b.climbs ? CLIMBS[(int) (WALL / INCH)] : climbs(b.low - pool.high, b)) + reaches(node, pool, to));
            }
            best = Math.min(best, Math.max(ticks + strides(wide), leaves(node, pool, b, wall, best - b.left)) + b.left);
        }
        return best;
    }

    private static int leaves(HopNode node, Spot pool, Spot to, int wall, int most) {
        if (node.vy > HopWater.KICK) {
            return 0;
        }
        double y = node.y;
        double vy = node.vy;
        int flight = LEAPS.length - 1;
        for (int wet = 0; wet < LONGEST - 1 && wet < most; wet++) {
            double keeps = Math.pow(MovementRules.WATER_DRAG, wet);
            double[] swum = pool.flows ? DRIFT : SWIM;
            double pace = swum[wet + 1] - swum[wet];
            while (flight > 0 && node.shade.reaches(to.hull, GLIDE[wet] + keeps * LEAD[flight - 1], swum[wet] + pace * LEAD[flight - 1] + PUSH[flight - 1])) {
                flight--;
            }
            if (y + LEAPS[flight] >= to.low) {
                return wet + flight - (pool.flows ? 1 : 0);
            }
            y = Math.min(pool.high, y + vy + HopWater.LIFT);
            vy = wet + 1 >= wall ? HopWater.KICK : HopWater.sinks(vy + HopWater.LIFT);
        }
        return most;
    }

    private static int strides(double wide) {
        int out = 0;
        while (out < LONGEST - 1 && wide > SURGE * LEAD[out] + PUSH[out]) {
            out++;
        }
        return out;
    }

    private int flies(HopNode node, int most) {
        double[] box = node.shade.box();
        int wet = NEVER;
        for (int id : pools()) {
            Spot pool = spots.get(id);
            if (pool.left < NEVER && node.y >= pool.low && node.y <= pool.high) {
                boolean surely = false;
                boolean touches = false;
                for (double[] rect : pool.rects) {
                    surely |= HopRects.inside(box, rect);
                    touches |= HopRects.touch(rect, box);
                }
                wet = touches ? Math.min(wet, goal.swims && pool.left == 0 ? 0 : swims(node, pool, box)) : wet;
                if (surely) {
                    return wet;
                }
            }
        }
        int flight = flight(node.y, node.vy, Double.POSITIVE_INFINITY);
        int[] order = order();
        int[] least = this.flight.least;
        node.beyond = node.kind == HopNode.Kind.FLY && node.before != null ? node.before.beyond : null;
        HopNode pad = node.before;
        while (pad != null && !pad.ground && pad.rung == null) {
            pad = pad.before;
        }
        int off = pad == null || !pad.ground ? HopPad.NONE : place(pad.pad);
        boolean calm = off != HopPad.NONE && isCalm(pad);
        int best = most;
        for (int i = 0; i < order.length && least[i] < best; i++) {
            int id = order[i];
            if (isBeyond(node, id)) {
                continue;
            }
            Spot b = spots.get(id);
            boolean here = b.swims && node.y >= b.low && node.y <= b.high && gap(box, b) == 0.0;
            int ticks = !here ? Math.min(ticks(node, b, flight), b.unders.length > 0 ? steps(node, b, flight) : NEVER) : NEVER;
            int after = off == HopPad.NONE || ticks == NEVER || !b.climbs || b.swims ? 0 : after(off, id, ticks, node.tick - pad.tick, calm);
            ticks = off == HopPad.NONE || ticks == NEVER ? ticks : Math.max(ticks, leaps(off, id, ticks, calm) - node.tick + pad.tick);
            if (ticks == NEVER) {
                refuses(node, id);
            } else if (reached == null || node.tick - HopLeap.BEFORE - 1 + ticks < (b.climbs ? Math.max(reached[0][id], reached[1][id]) : reached[0][id])) {
                if (b.climbs && !b.swims) {
                    ticks = Math.max(after, climbs(node, id, b.low, b.high, ticks, wall(node, b, ticks), ticks + b.leaves, best)) - b.left;
                }
                best = Math.min(best, enters(node.shade, box, id, ticks, best));
            }
        }
        for (Roof roof : node.vy > 0.0 ? roofs(node.y, node.vy) : Collections.<Roof>emptyList()) {
            flight(node.y, node.vy, roof.feet);
            int bump = 1;
            while (heights[bump] < roof.feet && bump < flight) {
                bump++;
            }
            int[] under = node.shade.reaches(roof.rect, LEAD[bump - 1], PUSH[bump - 1]) ? order() : NOWHERE;
            for (int i = 0; i < under.length && this.flight.least[i] < best; i++) {
                Spot b = spots.get(under[i]);
                if (!b.climbs && roof.feet >= b.low && roof.over(box, b.hull)) {
                    best = Math.min(best, ticks(node, b, flight) + b.left);
                }
            }
        }
        return Math.min(best, wet);
    }

    private int climbs(HopNode node, int id, double low, double high, int ticks, int wall, int leaves, int most) {
        Spot at = spots.get(id);
        int best = Math.min(most, ticks + at.below);
        int time = ticks + wall;
        best = Math.min(best, Math.max(leaves, time + at.above));
        for (int i = id + 1; i <= at.last && time < best; i++) {
            Spot up = spots.get(i);
            time = Math.max(ticks + wall + (int) Math.max(0.0, (up.low - high) / RISE), ticks + wall(node, up, ticks));
            best = Math.min(best, Math.max(leaves, time + Math.min(up.above, up.below)));
        }
        for (int i = id - 1; i >= at.first; i--) {
            Spot down = spots.get(i);
            int slide = ticks + (int) Math.max(0.0, (low - down.high) / MovementRules.LADDER_FALL);
            best = Math.min(best, slide + Math.min(down.above, down.below));
        }
        return best;
    }

    private static int wall(HopNode node, Spot b, int ticks) {
        int best = NEVER;
        int reach = Math.min(ticks, LONGEST - 1);
        for (int side = 0; side < b.walls.length; side++) {
            if (b.walls[side] == b.walls[side]) {
                best = Math.min(best, node.shade.presses(side / 2, side % 2 == 0 ? -1.0 : 1.0, b.walls[side], LEAD[reach], PUSH[reach], reach));
            }
        }
        return best;
    }

    private int ticks(HopNode node, Spot b, int flight) {
        int best = NEVER;
        for (int k = first(b, 0); k < flight && k < best && (heights[k] >= b.low || heights[k + 1] > heights[k]); k++) {
            if (meets(b, k) && (node.before == null ? node.shade.reaches(b.stops, LEAD[k], PUSH[k]) : cast.reaches(node.shade, b.sides, k))) {
                if (b.swims && goal.kicks() && b.left == 0) {
                    best = Math.min(best, k + rims(node, b, k));
                    continue;
                }
                return k + (b.swims ? dives(node, b, k) : b.climbs ? 0 : 1);
            }
        }
        return best;
    }

    private int steps(Spot b) {
        int known = flight.steps[b.id];
        if (known == 0) {
            int k = 0;
            while (k < LONGEST - 1 && !steps(b, k)) {
                k++;
            }
            known = k + 1;
            flight.steps[b.id] = (byte) known;
        }
        return known - 1;
    }

    private int steps(HopNode node, Spot b, int flight) {
        for (int k = steps(b); k < flight && heights[k] >= b.low - MovementRules.STEP_HEIGHT; k++) {
            if (steps(b, k) && cast.reaches(node.shade, b.sides, k + 1)) {
                return k + 1;
            }
        }
        return NEVER;
    }

    private boolean steps(Spot b, int k) {
        return heights[k] < b.low && heights[k] >= b.low - MovementRules.STEP_HEIGHT && heights[k + 1] < heights[k] && isOver(b.unders, heights[k + 1], heights[k]);
    }

    private static boolean isOver(double[] floors, double low, double high) {
        for (double floor : floors) {
            if (floor >= low && floor <= high) {
                return true;
            }
        }
        return false;
    }

    private int dives(HopNode node, Spot pool, int k) {
        double y = heights[k];
        double vy = heights[k + 1] - y;
        int wall = LONGEST - 1;
        for (double[] shore : pool.shores) {
            int at = k;
            while (at < wall && !node.shade.reaches(shore, LEAD[at], PUSH[at])) {
                at++;
            }
            wall = Math.min(wall, at);
        }
        return dives(pool, y, vy, wall - k);
    }
}
