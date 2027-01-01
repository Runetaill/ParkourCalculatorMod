package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.concurrent.RunGroup;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

final class StepLand {

    enum Kind { START, STAND, HANG, SWIM, DIP }

    static final class Node {
        int id = -1;
        final Kind kind;
        final double height;
        final double[][] rects;
        final double[] region;
        double[] floor;
        final double x;
        final double z;
        final StepHops hops = new StepHops();
        final List<Hop> back = new ArrayList<Hop>();
        StepPatch cells;
        BitSet when;
        int door = StepDoors.NONE;
        boolean passes;
        boolean slime;
        int group;
        Node below;
        Node above;
        int part;
        double bounce;
        int wet;
        boolean near;
        boolean aim;
        volatile double off;
        private double away;
        private int seen;
        private int offered;
        int[] sides = new int[0];
        StepSoak soak;
        int deep;
        Node dip;
        private double there = Double.POSITIVE_INFINITY;
        private double launched = Double.NaN;
        StepLaunches.Job jobs;
        private volatile Map<Double, Flown> flown;
        private final Map<Integer, Set<Node>> graded = new ConcurrentHashMap<Integer, Set<Node>>(2);
        private volatile int[] beside;
        private volatile double soaked = Double.NEGATIVE_INFINITY;
        volatile int[] box;
        volatile BitSet pressed;

        private Node(Kind kind, double height, double[][] rects, double[] region) {
            this.kind = kind;
            this.height = height;
            this.rects = rects;
            this.region = region;
            this.floor = HopRects.hull(rects);
            this.x = (region[0] + region[1]) / 2.0;
            this.z = (region[2] + region[3]) / 2.0;
        }

        private Node(Node like) {
            this(like.kind, like.height, like.rects, like.region);
            this.floor = like.floor;
            this.cells = like.cells;
            this.when = like.when;
            this.door = like.door;
            this.passes = like.passes;
            this.slime = like.slime;
            this.wet = like.wet;
            this.bounce = like.bounce;
            this.sides = like.sides;
            this.soak = like.soak;
            this.deep = like.deep;
            this.launched = like.launched;
            this.box = like.box;
        }

        boolean same(Node other) {
            return kind == other.kind && slime == other.slime && aim == other.aim && Arrays.equals(region, other.region) && Math.abs(height - other.height) < HIGHER;
        }

        boolean moved() {
            return when != null && !when.get(0);
        }

        boolean stands() {
            return kind == Kind.STAND;
        }

        boolean hangs() {
            return kind == Kind.HANG;
        }

        boolean swims() {
            return kind == Kind.SWIM;
        }

        boolean dips() {
            return kind == Kind.DIP;
        }

        double[][] spots(double feet) {
            double[][] out = soak == null ? rects : soak.spots(feet);
            return out.length == 0 ? rects : out;
        }

        boolean boosts() {
            return sides.length > 0;
        }
    }

    private static final double LONG = 300.0;
    private static final class Flown {
        private final List<Seen> seen = new ArrayList<Seen>();
        private final Set<Node> stepped = new HashSet<Node>(0);
        private boolean passes;
    }

    static final class Notes {
        private final double[] gaps;
        private final int[] gapAt;
        private final Seen[] last;
        private final int[] lastAt;
        private int launches;
        private int flights;

        private Notes(int nodes) {
            this.gaps = new double[nodes];
            this.gapAt = new int[nodes];
            this.last = new Seen[nodes];
            this.lastAt = new int[nodes];
        }
    }

    static final class Launch {
        final Node node;
        final int shut;
        final double bounce;
        private final Notes notes;
        private Set<Node> missed;
        private double weaker;
        private Flown now = new Flown();
        private final List<Seen> seen = now.seen;

        private Launch(Node node, double bounce, int shut, Notes notes) {
            this.node = node;
            this.shut = shut;
            this.bounce = bounce;
            this.notes = notes;
            notes.launches++;
            notes.flights++;
        }

        void hop(Node to, int ticks, boolean swims, double bounce) {
            hop(to, ticks, swims, bounce, Double.NEGATIVE_INFINITY, false);
        }

        void hop(Node to, int ticks, boolean swims, double bounce, double soaked, boolean rushed) {
            sees(new Seen(to, ticks, swims, bounce, soaked, rushed, weaker, null));
        }

        void lands(Node to, int ticks, boolean swims, double bounce, double soaked, boolean rushed) {
            if (!known(to, ticks, swims, bounce, soaked, rushed)) {
                Seen out = new Seen(to, ticks, swims, bounce, soaked, rushed, weaker, notes.lastAt[to.id] == notes.flights ? notes.last[to.id] : null);
                notes.lastAt[to.id] = notes.flights;
                notes.last[to.id] = out;
                sees(out);
            }
        }

        private void sees(Seen one) {
            if (missed == null) {
                now.seen.add(one);
                return;
            }
            missed.remove(one.to);
            if (dives(node, one.to)) {
                missed.remove(one.to.dip);
            }
        }

        boolean isOver() {
            return missed != null && missed.isEmpty();
        }

        boolean known(Node to, int ticks, boolean swims, double bounce, double soaked, boolean rushed) {
            for (Seen one = notes.lastAt[to.id] == notes.flights ? notes.last[to.id] : null; one != null; one = one.before) {
                if (one.ticks <= ticks && one.swims == swims && one.bounce >= bounce && (rushed || !one.rushed) && (!swims || one.soaked <= soaked)) {
                    return true;
                }
            }
            return false;
        }

        double gap(Node to) {
            if (notes.gapAt[to.id] != notes.launches) {
                notes.gapAt[to.id] = notes.launches;
                notes.gaps[to.id] = HopRects.gap(node.rects, to.rects);
            }
            return notes.gaps[to.id];
        }

        boolean passes() {
            return now.passes;
        }

        void stepsUp(Node to) {
            now.stepped.add(to);
        }

        void meetsDoor() {
            now.passes = true;
        }

        private Flown flies(Runnable flight) {
            Flown before = now;
            now = new Flown();
            notes.flights++;
            flight.run();
            Flown out = now;
            now = before;
            notes.flights++;
            return out;
        }

        private void adds(Flown one) {
            now.seen.addAll(one.seen);
            now.passes |= one.passes;
            now.stepped.addAll(one.stepped);
        }

        void tells(StepLaunches launches, double there) {
            for (Seen one : seen) {
                launches.soon(one.to, Math.max(one.bounce, one.to.bounce), there + one.ticks);
            }
        }
    }

    private static final class Seen {
        private final Node to;
        private final int ticks;
        private final boolean swims;
        private final double bounce;
        private final double soaked;
        private final boolean rushed;
        private final double weaker;
        private final Seen before;

        private Seen(Node to, int ticks, boolean swims, double bounce, double soaked, boolean rushed, double weaker, Seen before) {
            this.before = before;
            this.to = to;
            this.ticks = ticks;
            this.swims = swims;
            this.bounce = bounce;
            this.soaked = soaked;
            this.rushed = rushed;
            this.weaker = weaker;
        }
    }

    static final class Leap {
        int ticks;
        boolean swims;
        double bounce;
        final int needs;
        double weaker = Double.POSITIVE_INFINITY;
        double soaked = Double.POSITIVE_INFINITY;
        boolean rushed = true;
        boolean guessed;
        boolean stepsUp;
        List<StepDoors.Door> doors = Collections.emptyList();
        private boolean shared;

        private Leap(int needs) {
            this.needs = needs;
        }

        private Leap copy() {
            Leap out = new Leap(needs);
            out.ticks = ticks;
            out.swims = swims;
            out.bounce = bounce;
            out.weaker = weaker;
            out.soaked = soaked;
            out.rushed = rushed;
            out.guessed = guessed;
            out.stepsUp = stepsUp;
            out.doors = doors;
            return out;
        }

        @Override
        public int hashCode() {
            return 31 * (31 * (31 * (31 * ticks + needs) + Double.hashCode(bounce)) + Double.hashCode(soaked)) + Double.hashCode(weaker);
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Leap)) {
                return false;
            }
            Leap leap = (Leap) other;
            return ticks == leap.ticks && needs == leap.needs && swims == leap.swims && rushed == leap.rushed && guessed == leap.guessed && stepsUp == leap.stepsUp
                    && Double.compare(bounce, leap.bounce) == 0 && Double.compare(weaker, leap.weaker) == 0 && Double.compare(soaked, leap.soaked) == 0 && doors.equals(leap.doors);
        }
    }

    static final class Hop {
        final Node from;
        final Node to;
        Leap by;

        private Hop(Node from, Node to, Leap by) {
            this.from = from;
            this.to = to;
            this.by = by;
        }

        private Hop like(Node from, Node to) {
            by.shared = true;
            return new Hop(from, to, by);
        }

        private Leap own() {
            by = by.shared ? by.copy() : by;
            return by;
        }
    }

    static final class Floor {
        static final int PART = 16;
        final Node[] nodes;
        final int[] boxes;
        final int[] parts;
        final int[] whole;

        private Floor(List<Node> nodes) {
            this.nodes = nodes.toArray(new Node[0]);
            this.boxes = new int[4 * this.nodes.length];
            for (int i = 0; i < this.nodes.length; i++) {
                this.nodes[i].cells.box(boxes, 4 * i);
            }
            this.parts = hulls(boxes, PART);
            this.whole = hulls(parts, Integer.MAX_VALUE);
        }

        private static int[] hulls(int[] boxes, int size) {
            int count = boxes.length / 4;
            int[] out = new int[4 * ((count - 1) / size + 1)];
            for (int i = 0; i < count; i++) {
                int at = 4 * (i / size);
                boolean first = i % size == 0;
                for (int side = 0; side < 4; side++) {
                    int own = boxes[4 * i + side];
                    out[at + side] = first ? own : side % 2 == 0 ? Math.min(out[at + side], own) : Math.max(out[at + side], own);
                }
            }
            return out;
        }
    }

    private static final double TILE = 3.0;
    private static final double WALKING = 0.3;
    private static final double HIGHER = 0.05;
    private static final double OVER = 0.3;
    private static final double SAME = 1.0e-6;
    private static final int SWIM_GAIN = 12;
    private static final int UP = 9;
    private static final int DOWN = 7;
    private static final int REST = 5;
    private static final double UNDER = 0.01;
    private static final int STROKE = 10;
    private static final int STEPS_OFF = 3;
    private static final double OUT = 0.3;
    private static final double BOBS = 0.13;
    private static final double BESIDE = 0.15;
    private static final double CARRIED = 0.3;
    private static final double BLIP = 3.0;
    private static final double RISING = 0.4;
    private static final double FASTEST = 0.6;
    private static final double DRIFTS_SIDE = 4.0;
    private static final double DRIFTS_BELOW = 12.0;
    private static final int DRIFTS = 10;
    static final double JUMP = 0.42;
    static final double GRADE = 0.02;
    private static final double IN = 0.001;
    private static final double WEAKER = 0.05;
    private static final double FINE = 0.001;
    private static final double MOST_BOUNCE = 4.0;
    private static final double HIGHER_BOUNCE = 1.0;

    private static final Node[] NOBODY = {};

    final StepScope scope;
    final StepBlocks blocks;
    private final StepDetour detour;
    private final Map<Node, Map<Node, Boolean>> walled = new HashMap<Node, Map<Node, Boolean>>();
    final StepDoors doors;
    final StepCrew crew;
    final List<Node> nodes = new ArrayList<Node>();
    final Node start;
    private static final double ROAMS = 0.36;
    private static final double SEEN = 60.0;
    private static final double KNOWN = 20.0;
    private static final int PLENTY = 20;
    private static final double FURTHEST = 16.0;
    private static final double MOST_LACKS = 2.0;
    private static final double DETOURS = 8.0;
    private static final long WALL_NANOS = 400_000_000L;
    private static final double NARROWER = 0.25;
    private static final double LACKS = 8.0;
    private static final int PER_PLACE = 3;
    private static final double OFFERED = 20.0;
    private static final int MOST_SEEN = 20;
    private static final double MORE = 1.1;

    List<Node> aims;
    private volatile boolean doubted;
    private volatile boolean led;
    private final List<Node> ends;
    private final TreeMap<Double, List<Node>> floors = new TreeMap<Double, List<Node>>();
    private StepHeights heights;
    List<Floor> levels;
    StepLows lows;
    final StepSoaks soaks;
    private final Map<List<Integer>, Node> cells = new HashMap<List<Integer>, Node>();
    private final Map<Long, Node> wet = new ConcurrentHashMap<Long, Node>();
    private final Map<List<Object>, Node> dips = new HashMap<List<Object>, Node>();
    private final Map<Integer, List<Node>> ladders = new HashMap<Integer, List<Node>>();
    private final int lowest;
    private final Rungs[] rungs;
    private final Queue<Notes> notes = new ConcurrentLinkedQueue<Notes>();
    private StepLaunches launches;
    private final PriorityQueue<Object[]> open = new PriorityQueue<Object[]>((a, b) -> Double.compare((Double) a[0], (Double) b[0]));
    private final AABB goal;
    final double jump;
    final double pace;
    final double apex;
    final double cut;
    private final Map<Double, double[]> strongest = new ConcurrentHashMap<Double, double[]>();

    StepLand(FastWorld world, FastWorld[] timeline, FastPlayer origin, AABB goal, BooleanSupplier stopped) {
        this(world, timeline, origin, goal, StepScope.FIRST, stopped);
    }

    StepLand(FastWorld world, FastWorld[] timeline, FastPlayer origin, AABB goal, StepScope scope, BooleanSupplier stopped) {
        this(world, timeline, origin, goal, scope, StepDoors.NOTHING, StepCrew.ALONE, stopped);
    }

    StepLand(FastWorld world, FastWorld[] timeline, FastPlayer origin, AABB goal, StepScope scope, StepDoors doors, StepCrew crew, BooleanSupplier stopped) {
        this.crew = crew;
        this.doors = doors;
        this.scope = scope;
        this.goal = goal;
        this.jump = Movement189.jumpMotion(origin.jumpBoost);
        this.cut = world.rules().speedCut;
        this.apex = StepFlight.apex(jump, cut);
        this.pace = (1.0 + 0.2 * Math.max(0, origin.speed)) * (1.0 - 0.15 * Math.max(0, origin.slowness));
        this.blocks = new StepBlocks(world, timeline, origin, goal, scope.room, doors, crew);
        this.detour = new StepDetour(blocks.worlds);
        this.soaks = new StepSoaks(origin, blocks.worlds, apex, pace);
        double[] at = {origin.posX, origin.posX, origin.posZ, origin.posZ};
        this.start = add(Kind.START, origin.posY, new double[][]{at}, at);
        for (int i = 0; i < blocks.surfaces.size(); i++) {
            tiles(i, blocks.surfaces.get(i));
        }
        for (int[] rung : blocks.rungs) {
            double[] cell = {rung[0], rung[0] + 1.0, rung[2], rung[2] + 1.0};
            Node node = add(Kind.HANG, rung[1], new double[][]{cell}, cell);
            Node below = cells.get(Arrays.asList(rung[0], rung[1] - 1, rung[2]));
            node.group = below != null ? below.group : node.group;
            node.below = below;
            if (below != null) {
                below.above = node;
            }
            cells.put(Arrays.asList(rung[0], rung[1], rung[2]), node);
            ladders.computeIfAbsent(rung[1], k -> new ArrayList<Node>()).add(node);
        }
        this.lowest = ladders.keySet().stream().mapToInt(y -> y).min().orElse(0);
        this.rungs = new Rungs[ladders.keySet().stream().mapToInt(y -> y - lowest + 1).max().orElse(0)];
        ladders.forEach((y, all) -> rungs[y - lowest] = new Rungs(blocks.grid, all));
        this.ends = on(goal);
        if (ends.isEmpty() && goal.max.y - goal.min.y < HIGHER && Double.isFinite(goal.max.x - goal.min.x + goal.max.z - goal.min.z)) {
            ends.add(air());
        }
        start.there = 0.0;
        lows = new StepLows(blocks, nodes);
        floor(start.height, true);
        begins(origin);
        aims(stopped);
        if (!doors.all.isEmpty()) {
            marks(origin, stopped);
        }
        blocks.forgetsWalls();
        notes.clear();
        shares();
    }

    private void shares() {
        Map<Leap, Leap> known = new ConcurrentHashMap<Leap, Leap>();
        crew.each(nodes.size(), i -> {
            for (Hop hop : nodes.get(i).hops.values()) {
                Leap same = known.putIfAbsent(hop.by, hop.by);
                hop.by = same == null ? hop.by : same;
                hop.by.shared = true;
            }
        });
    }

    StepLand(StepLand whole, FastPlayer origin, AABB goal, Predicate<Node> keeps, BooleanSupplier stopped) {
        this.crew = StepCrew.ALONE;
        this.doors = whole.doors;
        this.scope = whole.scope;
        this.goal = goal;
        this.jump = whole.jump;
        this.cut = whole.cut;
        this.apex = whole.apex;
        this.pace = whole.pace;
        this.blocks = whole.blocks;
        this.soaks = whole.soaks.anew();
        double[] at = {origin.posX, origin.posX, origin.posZ, origin.posZ};
        this.start = add(Kind.START, origin.posY, new double[][]{at}, at);
        Node[] own = new Node[whole.nodes.size()];
        for (Node node : whole.nodes) {
            if (node != whole.start && keeps.test(node)) {
                own[node.id] = known(new Node(node));
                own[node.id].group = node.group;
                own[node.id].part = node.part;
            }
        }
        for (Node node : whole.nodes) {
            Node out = own[node.id];
            if (out == null) {
                continue;
            }
            out.below = node.below == null ? null : own[node.below.id];
            out.above = node.above == null ? null : own[node.above.id];
            out.dip = node.dip == null || node.dip.id < 0 ? null : own[node.dip.id];
            for (Hop hop : node.hops.values()) {
                Node to = own[hop.to.id];
                if (to != null) {
                    Hop same = hop.like(out, to);
                    out.hops.adds(same);
                    to.back.add(same);
                }
            }
        }
        whole.floors.forEach((height, all) -> own(all, own).forEach(node -> floors.computeIfAbsent(height, k -> new ArrayList<Node>()).add(node)));
        whole.ladders.forEach((y, all) -> own(all, own).forEach(node -> ladders.computeIfAbsent(y, k -> new ArrayList<Node>()).add(node)));
        this.lowest = ladders.keySet().stream().mapToInt(y -> y).min().orElse(0);
        this.rungs = new Rungs[ladders.keySet().stream().mapToInt(y -> y - lowest + 1).max().orElse(0)];
        ladders.forEach((y, all) -> rungs[y - lowest] = new Rungs(blocks.grid, all));
        whole.cells.forEach((place, node) -> own(Collections.singletonList(node), own).forEach(one -> cells.put(place, one)));
        whole.wet.forEach((place, node) -> own(Collections.singletonList(node), own).forEach(one -> wet.put(place, one)));
        whole.dips.forEach((place, node) -> own(Collections.singletonList(node), own).forEach(one -> dips.put(place, one)));
        this.ends = on(goal);
        if (ends.isEmpty() && goal.max.y - goal.min.y < HIGHER && Double.isFinite(goal.max.x - goal.min.x + goal.max.z - goal.min.z)) {
            ends.add(air());
        }
        start.there = 0.0;
        detour = whole.detour;
        lows = whole.lows;
        floor(start.height, true);
        begins(origin);
        aims(stopped);
        if (!doors.all.isEmpty()) {
            marks(start, origin);
        }
        notes.clear();
    }

    private static List<Node> own(List<Node> all, Node[] own) {
        return all.stream().filter(node -> node.id >= 0 && own[node.id] != null).map(node -> own[node.id]).collect(Collectors.toList());
    }

    private void marks(FastPlayer origin, BooleanSupplier stopped) {
        List<Node> all = nodes.stream().filter(node -> node.near && (node.passes || node == start || node.hangs() || node.stands() && node.hops.keySet().stream().anyMatch(to -> to.when != null))).collect(Collectors.toList());
        crew.each(all.size(), i -> {
            if (!stopped.getAsBoolean()) {
                marks(all.get(i), origin);
            }
        });
    }

    private void marks(Node node, FastPlayer origin) {
        Map<Hop, List<StepDoors.Door>> shut = new LinkedHashMap<Hop, List<StepDoors.Door>>();
        for (Hop hop : node.hops.values()) {
            if (hop.to.when != null && (hop.to.moved() || hop.to.door == node.door && node.moved())) {
                hop.own().doors = Collections.singletonList(doors.all.get(hop.to.door));
            }
            List<StepDoors.Door> between = node.part == hop.to.part ? Collections.<StepDoors.Door>emptyList() : doors.between(node, hop.to);
            if (!between.isEmpty()) {
                shut.put(hop, between);
            }
        }
        Set<Node> closed = missed(node, origin, StepDoors.ALL, shut.keySet());
        shut.keySet().removeIf(hop -> !closed.contains(hop.to));
        Map<Integer, List<Hop>> crossed = new HashMap<Integer, List<Hop>>();
        shut.forEach((hop, between) -> {
            for (int i = 0; i < between.size() && between.size() > 1; i++) {
                crossed.computeIfAbsent(between.get(i).id, k -> new ArrayList<Hop>()).add(hop);
            }
        });
        Map<Integer, Set<Node>> alone = new HashMap<Integer, Set<Node>>();
        crossed.forEach((door, hops) -> alone.put(door, missed(node, origin, door, hops)));
        shut.forEach((hop, between) -> {
            List<StepDoors.Door> needed = between.stream().filter(door -> between.size() > 1 && alone.get(door.id).contains(hop.to)).collect(Collectors.toList());
            needed = needed.isEmpty() ? new ArrayList<StepDoors.Door>(between) : needed;
            hop.by.doors.stream().filter(door -> !between.contains(door)).forEach(needed::add);
            hop.own().doors = needed;
        });
    }

    private Set<Node> missed(Node node, FastPlayer origin, int shut, Collection<Hop> hops) {
        Set<Node> out = new HashSet<Node>();
        hops.forEach(hop -> out.add(hop.to));
        if (!out.isEmpty()) {
            Notes known = notes();
            Launch launch = new Launch(node, node.bounce, shut, known);
            launch.missed = out;
            if (node == start) {
                begun(origin, shut, launch);
            } else {
                launches(launch);
            }
            notes.add(known);
        }
        return out;
    }

    private static boolean dives(Node from, Node to) {
        return to.dip != null && !from.dips() && !(from.swims() && from.dip == to.dip);
    }

    void joins(Node from, Node to, int ticks) {
        hop(from, to, ticks, false, 0.0);
        reach(from);
    }

    void joined(BooleanSupplier stopped) {
        aims(stopped);
    }

    boolean leadsFurtherThan(StepLand other) {
        if (!leads()) {
            return !other.leads() && reaches() > MORE * other.reaches();
        }
        return !other.leads() || way() < other.way() || nodes.stream().filter(node -> node.near).count() > other.nodes.stream().filter(node -> node.near).count();
    }

    private long reaches() {
        return nodes.stream().filter(node -> node.there < Double.POSITIVE_INFINITY).count();
    }

    private double way() {
        return ends.stream().mapToDouble(node -> node.there).min().orElse(Double.POSITIVE_INFINITY);
    }

    boolean leads() {
        return ends.stream().anyMatch(node -> node.there < Double.POSITIVE_INFINITY);
    }

    private void aims(BooleanSupplier stopped) {
        spreads(stopped);
        nodes.forEach(node -> node.near = node.aim = false);
        ends.forEach(node -> node.off = 0.0);
        this.aims = isOpen() ? open() : ends;
        Deque<Node> due = new ArrayDeque<Node>(aims);
        for (Node node : aims) {
            node.near = true;
            node.aim = ends.contains(node) && node.there < Double.POSITIVE_INFINITY;
        }
        while (!due.isEmpty()) {
            for (Hop hop : due.poll().back) {
                if (!hop.from.near) {
                    hop.from.near = true;
                    due.add(hop.from);
                }
            }
        }
    }

    private Node add(Kind kind, double height, double[][] rects, double[] region) {
        return known(new Node(kind, height, rects, region));
    }

    private Node known(Node node) {
        if (node.id < 0) {
            node.id = nodes.size();
            node.group = node.part = -1 - node.id;
            nodes.add(node);
        }
        return node;
    }

    private Node air() {
        double[] rect = {goal.min.x, goal.max.x, goal.min.z, goal.max.z};
        Node node = add(Kind.STAND, (goal.min.y + goal.max.y) / 2.0, new double[][]{rect}, rect);
        node.cells = new StepPatch(blocks.grid).add(rect, false).packed();
        floors.computeIfAbsent(node.height, k -> new ArrayList<Node>()).add(node);
        heights = null;
        return node;
    }

    private void tiles(int surface, List<StepBlocks.Top> tops) {
        double[] hull = HopRects.hull(tops.stream().map(top -> top.block).toArray(double[][]::new));
        int wide = Math.max(1, (int) Math.round((hull[1] - hull[0]) / TILE));
        int deep = Math.max(1, (int) Math.round((hull[3] - hull[2]) / TILE));
        Map<Integer, List<StepBlocks.Top>> parts = new TreeMap<Integer, List<StepBlocks.Top>>();
        for (StepBlocks.Top top : tops) {
            int x = tile(top.block[0], top.block[1], hull[0], hull[1], wide);
            int z = tile(top.block[2], top.block[3], hull[2], hull[3], deep);
            parts.computeIfAbsent(z * wide + x, k -> new ArrayList<StepBlocks.Top>()).add(top);
        }
        List<Node> made = new ArrayList<Node>();
        for (List<StepBlocks.Top> part : parts.values()) {
            StepBlocks.Top first = part.get(0);
            double[] blocks = HopRects.hull(part.stream().map(top -> top.block).toArray(double[][]::new));
            for (double[][] rects : apart(part.stream().flatMap(top -> Arrays.stream(top.open)).collect(Collectors.toList()))) {
                boolean slime = first.slime() && Arrays.stream(rects).anyMatch(rect -> HopRects.meet(rect, blocks) != null);
                Node node = add(Kind.STAND, first.height, rects, slime ? blocks : wider(HopRects.hull(rects)));
                StepPatch cells = new StepPatch(this.blocks.grid);
                for (double[] rect : rects) {
                    cells.add(rect, false);
                }
                node.cells = cells.packed();
                node.slime = slime;
                while (slime && this.blocks.wets((int) Math.floor(node.x), (int) Math.floor(node.height) + node.wet, (int) Math.floor(node.z))) {
                    node.wet++;
                }
                node.when = first.when;
                node.door = first.door;
                node.group = surface;
                made.add(node);
                floors.computeIfAbsent(first.height, k -> new ArrayList<Node>()).add(node);
            }
        }
        double[] floor = HopRects.hull(tops.stream().flatMap(top -> Arrays.stream(top.open)).toArray(double[][]::new));
        made.forEach(node -> node.floor = floor);
        joins(made);
    }

    private void joins(List<Node> made) {
        double[][] hulls = made.stream().map(node -> HopRects.hull(node.rects)).toArray(double[][]::new);
        Map<List<Integer>, List<Integer>> places = new HashMap<List<Integer>, List<Integer>>();
        Map<Integer, List<Node>> parts = new HashMap<Integer, List<Node>>();
        for (int i = 0; i < made.size(); i++) {
            int own = i;
            around(hulls[i], place -> places.computeIfAbsent(place, k -> new ArrayList<Integer>()).add(own));
            parts.put(made.get(i).part, new ArrayList<Node>(Collections.singletonList(made.get(i))));
        }
        for (int i = 0; i < made.size(); i++) {
            Node a = made.get(i);
            int own = i;
            SortedSet<Integer> near = new TreeSet<Integer>();
            around(hulls[i], place -> places.get(place).stream().filter(j -> j > own && HopRects.touch(hulls[own], hulls[j])).forEach(near::add));
            if (near.isEmpty()) {
                continue;
            }
            StepPatch beside = a.cells.copy();
            beside.widen(false, null);
            for (int j : near) {
                Node b = made.get(j);
                if (beside.meets(b.cells)) {
                    int ticks = walk(a, b);
                    hop(a, b, ticks, false, 0.0);
                    hop(b, a, ticks, false, 0.0);
                    if (a.part != b.part) {
                        List<Node> joined = parts.remove(b.part);
                        joined.forEach(node -> node.part = a.part);
                        parts.get(a.part).addAll(joined);
                    }
                }
            }
        }
    }

    private static void around(double[] hull, Consumer<List<Integer>> takes) {
        for (int x = (int) Math.floor(hull[0] / TILE); x <= Math.floor(hull[1] / TILE); x++) {
            for (int z = (int) Math.floor(hull[2] / TILE); z <= Math.floor(hull[3] / TILE); z++) {
                takes.accept(Arrays.asList(x, z));
            }
        }
    }

    private static List<double[][]> apart(List<double[]> rects) {
        List<double[][]> out = new ArrayList<double[][]>();
        List<double[]> left = new LinkedList<double[]>(rects);
        while (!left.isEmpty()) {
            List<double[]> one = new ArrayList<double[]>(Collections.singletonList(left.remove(0)));
            for (int i = 0; i < one.size(); i++) {
                double[] rect = one.get(i);
                left.removeIf(other -> HopRects.touch(rect, other) && one.add(other));
            }
            out.add(one.toArray(new double[0][]));
        }
        return out;
    }

    private static double[] wider(double[] r) {
        return new double[]{r[0] - OVER, r[1] + OVER, r[2] - OVER, r[3] + OVER};
    }

    private static int tile(double low, double high, double from, double to, int count) {
        return Math.min(count - 1, (int) (((low + high) / 2.0 - from) / (to - from) * count));
    }

    private static int walk(Node a, Node b) {
        return Math.max(1, (int) Math.ceil(Far.of(a.x - b.x, a.z - b.z) / WALKING));
    }

    Iterable<Node> standing(double from, double to) {
        List<Node> out = new ArrayList<Node>();
        for (int i = floor(from, true), end = floor(to, false); i < end; i++) {
            Collections.addAll(out, levels.get(i).nodes);
        }
        return out;
    }

    int floor(double height, boolean same) {
        if (heights == null) {
            heights = new StepHeights(floors.keySet().stream().mapToDouble(Double::doubleValue).toArray());
            levels = floors.values().stream().map(Floor::new).collect(Collectors.toList());
        }
        return heights.first(height, same);
    }

    List<Node> hanging(int y) {
        return ladders.getOrDefault(y, Collections.<Node>emptyList());
    }

    Node[] hanging(int y, StepPatch cells) {
        Rungs level = y < lowest || y >= lowest + rungs.length ? null : rungs[y - lowest];
        return level == null || !cells.meets(level.box) ? NOBODY : level.nodes;
    }

    private static final class Rungs {
        private final Node[] nodes;
        private final int[] box;

        private Rungs(StepPatch.Grid grid, List<Node> nodes) {
            this.nodes = nodes.toArray(new Node[0]);
            this.box = StepPatch.box(grid, HopRects.hull(nodes.stream().map(node -> node.rects[0]).toArray(double[][]::new)));
        }
    }

    boolean within(Node node, double low, double high) {
        if (beside(node, low, floor(high, false)) || soaks(node, low, high)) {
            return true;
        }
        int y = (int) Math.floor(high);
        return y > Math.floor(low) && hanging(y).stream().anyMatch(rung -> HopRects.gap(node.region, rung.region) < BLIP);
    }

    private boolean soaks(Node node, double low, double high) {
        double known = node.soaked;
        if (known > high) {
            return false;
        }
        boolean out = blocks.soaks(node.region, low, high, BLIP);
        node.soaked = out ? known : Math.max(known, Math.nextUp(high));
        return out;
    }

    private boolean beside(Node node, double low, int end) {
        int[] seen = node.beside;
        if (seen != null && (seen[1] == 1 || seen[0] >= end)) {
            return seen[1] == 1 && seen[0] < end;
        }
        int from = seen == null ? floor(low, true) : seen[0];
        for (int i = from; i < end; i++) {
            for (Node to : levels.get(i).nodes) {
                if (HopRects.gap(node.region, to.region) < BLIP) {
                    node.beside = new int[]{i, 1};
                    return true;
                }
            }
        }
        node.beside = new int[]{Math.max(from, end), 0};
        return false;
    }

    Node pool(int[] at) {
        long place = StepGround.cell(at[0], at[1], at[2]);
        Node known = wet.get(place);
        return known == null ? pool(place, at) : known;
    }

    private synchronized Node pool(long place, int[] at) {
        return wet.computeIfAbsent(place, k -> {
            double[] cell = {at[0], at[0] + 1.0, at[2], at[2] + 1.0};
            Node node = new Node(Kind.SWIM, at[1], new double[][]{cell}, cell);
            node.floor = StepBlocks.around(at[0], at[2]);
            node.soak = blocks.soak(at[0], at[1], at[2]);
            node.sides = blocks.boosts(at[0], at[1], at[2]);
            node.dip = dip(at);
            return node;
        });
    }

    private Node dip(int[] at) {
        int[] span = blocks.span(at[0], at[1], at[2]);
        if (blocks.shallow(span)) {
            return null;
        }
        List<Object> place = Arrays.<Object>asList(span[0], span[1], span[2], span[3], span[4], span[5]);
        return dips.computeIfAbsent(place, k -> {
            double[] box = {span[0] - MovementRules.HALF_WIDTH + IN, span[1] + 1.0 + MovementRules.HALF_WIDTH - IN, span[2] - MovementRules.HALF_WIDTH + IN, span[3] + 1.0 + MovementRules.HALF_WIDTH - IN};
            Node node = new Node(Kind.DIP, span[5], new double[][]{box}, box);
            node.deep = span[5] - span[4];
            return node;
        });
    }

    private void hop(Node from, Node to, int ticks, boolean swims, double bounce) {
        hop(from, to, ticks, swims, bounce, Double.NEGATIVE_INFINITY, false, 0.0);
    }

    private void hop(Node from, Node to, int ticks, boolean swims, double bounce, double soaked, boolean rushed, double weaker) {
        known(to);
        if (dives(from, to)) {
            known(to.dip);
            hop(from, to.dip, ticks, swims, bounce, soaked, rushed, weaker);
            hop(to.dip, to, 1, true, 0.0);
            if ((from != start || ticks > 1) && !to.boosts()) {
                return;
            }
        }
        Hop hop = from.hops.get(to);
        boolean first = hop == null;
        if (first) {
            hop = new Hop(from, to, new Leap(from.slime ? StepFlight.needs(HopRects.gap(from.rects, to.rects), pace) : 0));
            from.hops.adds(hop);
            to.back.add(hop);
        }
        Leap by = hop.own();
        if (first || (by.swims == swims ? ticks < by.ticks : swims ? ticks + SWIM_GAIN < by.ticks : ticks <= by.ticks + SWIM_GAIN)) {
            by.ticks = ticks;
            by.swims = swims;
        }
        by.rushed &= rushed;
        by.weaker = Math.min(by.weaker, weaker);
        by.soaked = swims ? Math.min(by.soaked, soaked) : by.soaked;
        if (from.bounce > JUMP && !swims) {
            by.ticks = Math.min(by.ticks, soonest(hop));
        }
        double lands = bounce > 0.0 && from.slime && !swims ? Math.max(bounce, strongest(from.bounce, to.height - from.height)) : bounce;
        by.bounce = Math.max(by.bounce, lands);
        if (lands > to.bounce) {
            to.bounce = lands;
            offer(to, Math.min(to.there, from.there + by.ticks));
        }
    }

    private double strongest(double most, double rise) {
        double[] all = strongest.computeIfAbsent(rise, k -> {
            double[] out = new double[1 + (int) ((MOST_BOUNCE - JUMP) / FINE)];
            for (int i = 0; i < out.length; i++) {
                double up = JUMP + i * FINE;
                double lands = StepFlight.apex(up, cut) < rise ? 0.0 : StepBounces.strength(up, rise);
                out[i] = i == 0 ? lands : Math.max(out[i - 1], lands);
            }
            return out;
        });
        return all[(int) Math.max(0.0, Math.min(all.length - 1, (most - JUMP) / FINE))];
    }

    private void offer(Node node, double there) {
        node.there = there;
        if (launches != null) {
            launches.soon(node, node.bounce, there);
        }
        open.add(new Object[]{there + onward(node), node, there});
    }

    double onward(Node node) {
        double x = Math.max(0.0, Math.max(goal.min.x - node.x, node.x - goal.max.x));
        double z = Math.max(0.0, Math.max(goal.min.z - node.z, node.z - goal.max.z));
        double climb = (goal.min.y - node.height) / RISING;
        double fall = Math.sqrt(Math.max(0.0, node.height - goal.max.y) * 2.0 / MovementRules.GRAVITY);
        return Math.max(Far.of(x, z) / FASTEST, Math.max(climb, fall));
    }

    private void begins(FastPlayer origin) {
        takes(begun(origin, StepDoors.NONE));
        reach(start);
    }

    private Launch begun(FastPlayer p, int shut) {
        Notes known = notes();
        Launch out = new Launch(start, 0.0, shut, known);
        begun(p, shut, out);
        notes.add(known);
        return out;
    }

    private Notes notes() {
        Notes out = notes.poll();
        return out == null ? new Notes(nodes.size()) : out;
    }

    private void begun(FastPlayer p, int shut, Launch out) {
        StepPatch cells = new StepPatch(blocks.grid).add(start.rects[0], false);
        int[] at = {(int) Math.floor(p.posX), (int) Math.floor(p.posY), (int) Math.floor(p.posZ)};
        Node rung = this.cells.get(Arrays.asList(at[0], at[1], at[2]));
        if (p.inWeb) {
            for (Node node : standing(p.posY - DRIFTS_BELOW, p.posY + MovementRules.STEP_HEIGHT)) {
                double off = Far.of(node.x - p.posX, node.z - p.posZ);
                if (off < DRIFTS_SIDE) {
                    out.hop(node, (int) (DRIFTS + off / WALKING), false, 0.0);
                }
            }
        }
        if (rung != null) {
            out.hop(rung, 1, false, 0.0);
        }
        if (p.inWater) {
            for (int y = at[1]; y <= at[1] + 1; y++) {
                for (int[] pool : blocks.pools.getOrDefault(y, Collections.<int[]>emptyList())) {
                    if (cells.meets(StepBlocks.around(pool[0], pool[2]))) {
                        out.hop(pool(pool), 1, true, 0.0);
                    }
                }
            }
        }
        StepFlight flight = new StepFlight(this, out);
        cells.widen(true, blocks.walls(p.posY, p.posY + StepBlocks.TALL, shut));
        if (p.onGround) {
            for (Node node : standing(p.posY - SAME, p.posY + SAME)) {
                if (node.cells.meets(cells)) {
                    start.group = node.group;
                    start.part = node.part;
                    start.floor = node.floor;
                    start.slime |= node.slime && p.motionY > 0.0;
                    out.hop(node, 1, false, 0.0);
                }
            }
            flight.walks(cells.copy(), p.posY);
            flight.jumps(cells.copy(), p.posY, jump);
        }
        if (!p.onGround || p.motionY > 0.0) {
            flight.leaps(cells, p.posY, p.motionY, Math.max(BESIDE, Far.of(p.motionX, p.motionZ)), false, 0);
        }
    }

    boolean overlooked(Node from, Node to, int ticks) {
        return to.there == Double.POSITIVE_INFINITY && (open.isEmpty() || from.there + ticks + onward(to) < (Double) open.peek()[0]);
    }

    private void spreads(BooleanSupplier stopped) {
        launches = new StepLaunches(this, crew);
        try {
            for (Object[] next : open) {
                launches.soon((Node) next[1], ((Node) next[1]).bounce, (Double) next[2]);
            }
            takes(stopped);
        } finally {
            launches.ends();
            launches = null;
            nodes.forEach(node -> node.jobs = null);
            nodes.forEach(node -> node.flown = null);
        }
    }

    private void takes(BooleanSupplier stopped) {
        double most = Double.POSITIVE_INFINITY;
        while (!open.isEmpty() && !stopped.getAsBoolean()) {
            Object[] top = open.poll();
            Node node = (Node) top[1];
            if ((Double) top[0] > most) {
                open.add(top);
                return;
            }
            if ((Double) top[2] > node.there) {
                continue;
            }
            if (ends.contains(node)) {
                most = Math.min(most, node.there + (node.there < LONG ? scope.spare : Math.max(scope.spare, node.there)));
                launches.upTo(most);
            }
            if (launches(node, node.bounce)) {
                node.launched = node.bounce;
                takes(launches.launch(node, node.there));
            }
            reach(node);
        }
    }

    private void reach(Node node) {
        for (Hop hop : new ArrayList<Hop>(node.hops.values())) {
            if (node.there + hop.by.ticks < hop.to.there) {
                offer(hop.to, node.there + hop.by.ticks);
            }
        }
    }

    boolean launches(Node node, double bounce) {
        return !node.dips() && node.launched != bounce;
    }

    private void takes(Launch launch) {
        launch.node.passes |= launch.passes();
        for (Seen seen : launch.seen) {
            hop(launch.node, seen.to, seen.ticks, seen.swims, seen.bounce, seen.soaked, seen.rushed, seen.weaker);
        }
        for (Node to : launch.now.stepped) {
            Hop hop = launch.node.hops.get(to);
            if (hop != null && !hop.by.stepsUp) {
                hop.own().stepsUp = true;
            }
        }
    }

    Launch launched(Node node, double bounce, int shut) {
        Notes known = notes();
        Launch out = new Launch(node, bounce, shut, known);
        launches(out);
        notes.add(known);
        return out;
    }

    private Flown flown(Launch out, double key, Runnable flight) {
        if (out.shut != StepDoors.NONE) {
            return out.flies(flight);
        }
        Node node = out.node;
        Map<Double, Flown> flown = node.flown;
        if (flown == null) {
            synchronized (node.hops) {
                flown = node.flown == null ? new ConcurrentHashMap<Double, Flown>() : node.flown;
                node.flown = flown;
            }
        }
        return flown.computeIfAbsent(key, k -> out.flies(flight));
    }

    private void bounces(Launch out) {
        Node node = out.node;
        for (double bounce : bounces(node, out.bounce)) {
            Runnable flight = () -> {
                StepFlight up = new StepFlight(this, out);
                if (node.slime) {
                    up.bounces(new StepPatch(blocks.grid).add(node.region, false).keep(node.cells), node.height, bounce);
                } else {
                    up.leaps(node.cells.copy(), node.height, bounce, StepFlight.running(pace), false, 0);
                }
            };
            out.adds(bounce < out.bounce ? flown(out, bounce, flight) : out.flies(flight));
            out.weaker = bounce;
        }
        out.weaker = 0.0;
    }

    private void launches(Launch out) {
        Node node = out.node;
        StepFlight flight = new StepFlight(this, out);
        if (node.stands()) {
            if (out.bounce > 0.0) {
                bounces(out);
            }
            if (out.bounce == 0.0 || !node.slime) {
                StepPatch beside = node.cells.copy();
                beside.widen(true, null);
                for (Node up : standing(node.height + SAME, node.height + MovementRules.STEP_HEIGHT)) {
                    if (beside.meets(up.cells)) {
                        out.hop(up, walk(node, up), false, 0.0);
                    }
                }
            }
            Runnable runs = () -> {
                flight.walks(node.cells.copy(), node.height);
                flight.jumps(node.cells.copy(), node.height, jump);
            };
            out.adds(out.bounce > 0.0 ? flown(out, 0.0, runs) : out.flies(runs));
            return;
        }
        int x = (int) Math.floor(node.x);
        int y = (int) node.height;
        int z = (int) Math.floor(node.z);
        for (Node floor : standing(node.height - (node.swims() ? StepBlocks.WET : 0.0), node.height + (node.swims() ? 1.0 - StepBlocks.WET : 1.0 - SAME))) {
            if (floor.cells.meets(node.rects[0])) {
                out.hop(floor, STEPS_OFF, node.swims(), 0.0);
            }
        }
        if (node.hangs()) {
            climb(out, x, y + 1, z, UP);
            climb(out, x, y - 1, z, DOWN);
            leaves(flight, out, new double[]{y + 1.0, y}, StepFlight.RISE);
            ducks(flight, out);
            return;
        }
        for (int[] side : new int[][]{{1, 0, 0}, {-1, 0, 0}, {0, 0, 1}, {0, 0, -1}, {0, 1, 0}, {0, -1, 0}}) {
            if (blocks.wets(x + side[0], y + side[1], z + side[2])) {
                out.hop(pool(new int[]{x + side[0], y + side[1], z + side[2]}), STROKE, true, 0.0);
            }
        }
        leaves(flight, out, new double[]{y + 1.0 - StepBlocks.WET, y}, BOBS);
        kicks(flight, out, y + 1.0 - StepBlocks.WET);
        if (!blocks.wets(x, y - 1, z)) {
            sinks(flight, out);
        }
    }

    private static List<Double> bounces(Node node, double most) {
        List<Double> out = new ArrayList<Double>();
        double top = StepFlight.apex(JUMP) + HIGHER_BOUNCE;
        for (double bounce = JUMP; node.slime && bounce < most; bounce += WEAKER) {
            if (StepFlight.apex(bounce) >= top) {
                out.add(bounce);
                top = StepFlight.apex(bounce) + HIGHER_BOUNCE;
            }
        }
        out.add(most);
        return out;
    }

    private void sinks(StepFlight flight, Launch out) {
        Node node = out.node;
        double low = node.height - StepBlocks.SOAKED;
        StepPatch free = new StepPatch(blocks.grid).add(node.rects[0], false);
        for (Node floor : standing(low, node.height - StepBlocks.WET)) {
            if (floor.cells.meets(free.copy().drop(blocks.walls(floor.height, node.height + StepBlocks.TALL - StepBlocks.SOAKED, out.shut)))) {
                out.hop(floor, STROKE, true, 0.0);
            }
        }
        flight.leaps(free.drop(blocks.walls(low, low + StepBlocks.TALL, out.shut)), low, StepFlight.DROP, BESIDE, true, STROKE);
    }

    private void climb(Launch out, int x, int y, int z, int ticks) {
        Node next = cells.get(Arrays.asList(x, y, z));
        if (next != null && next.hangs() && (out.shut == StepDoors.NONE || !blocked(next, out.shut))) {
            out.hop(next, ticks, false, 0.0);
        }
    }

    private boolean blocked(Node rung, int shut) {
        StepPatch free = new StepPatch(blocks.grid).add(rung.rects[0], false).drop(blocks.walls(rung.height, rung.height + StepBlocks.TALL));
        return !free.empty() && free.drop(blocks.walls(rung.height, rung.height + StepBlocks.TALL, shut)).empty();
    }

    private void leaves(StepFlight flight, Launch launch, double[] heights, double vy) {
        Node node = launch.node;
        double[] wet = StepBlocks.around((int) Math.floor(node.x), (int) Math.floor(node.z));
        for (double[] from : node.swims() ? new double[][]{node.rects[0], wet} : node.rects) {
            for (double y : heights) {
                StepPatch free = new StepPatch(blocks.grid).add(from, false).drop(blocks.walls(y, y + StepBlocks.TALL, launch.shut));
                if (!free.empty()) {
                    flight.leaps(free, y, vy, node.swims() ? CARRIED : BESIDE, node.swims(), node.hangs() && y > node.height ? REST : 0);
                    if (!node.hangs()) {
                        return;
                    }
                }
            }
        }
    }

    private void kicks(StepFlight flight, Launch launch, double y) {
        double[] wet = launch.node.floor;
        double[] wider = {wet[0] - 2.0 * StepPatch.SIZE, wet[1] + 2.0 * StepPatch.SIZE, wet[2] - 2.0 * StepPatch.SIZE, wet[3] + 2.0 * StepPatch.SIZE};
        StepWalls high = blocks.walls(y, y + StepBlocks.TALL, launch.shut);
        StepWalls beside = blocks.walls(launch.node.height - 1.0, y + StepBlocks.TALL, launch.shut);
        for (boolean east : new boolean[]{true, false}) {
            StepPatch pressed = new StepPatch(blocks.grid).add(wider, false).keep(beside);
            pressed.slides(east, null);
            pressed.drop(beside).drop(high).keep(new StepPatch(blocks.grid).add(wet, false));
            if (!pressed.empty()) {
                flight.kicks(pressed, y, OUT, CARRIED, east);
            }
        }
    }

    private void ducks(StepFlight flight, Launch launch) {
        Node node = launch.node;
        for (double roof : blocks.roofs(node.height, node.height + 1.0)) {
            double y = roof - StepBlocks.TALL;
            for (double[] from : node.rects) {
                StepPatch free = new StepPatch(blocks.grid).add(from, false).drop(blocks.walls(y, y + StepBlocks.TALL, launch.shut)).keep(blocks.walls(roof, roof + UNDER));
                if (y > node.height && !free.empty()) {
                    flight.leaps(free, y, StepFlight.RISE, BESIDE, false, REST);
                }
            }
        }
    }

    private List<Node> on(AABB at) {
        double[] region = {at.min.x, at.max.x, at.min.z, at.max.z};
        List<Node> out = new ArrayList<Node>();
        for (Node node : standing(at.min.y - SAME, at.max.y + SAME)) {
            if (Arrays.stream(node.rects).anyMatch(rect -> HopRects.touch(rect, region))) {
                out.add(node);
            }
        }
        return out;
    }

    private List<Node> open() {
        double[] region = {goal.min.x, goal.max.x, goal.min.z, goal.max.z};
        List<Node> out = new ArrayList<Node>();
        for (Node node : nodes) {
            if (node.stands() && node.there < Double.POSITIVE_INFINITY && !ends.contains(node)) {
                node.away = away(node, region);
                out.add(node);
            }
        }
        if (out.isEmpty()) {
            return Collections.singletonList(start);
        }
        out.sort(Comparator.comparingDouble(node -> node.away));
        out.forEach(node -> node.off = node.away + SEEN * node.seen);
        List<Node> all = ends.stream().filter(node -> node.there < Double.POSITIVE_INFINITY).collect(Collectors.toList());
        all.addAll(out);
        return all;
    }

    private double away(Node node, double[] region) {
        return HopRects.gap(HopRects.hull(node.rects), region) / ROAMS + Far.climbs(goal.min.y - node.height, node.height - goal.max.y);
    }

    private double lacks(Node from, Node to) {
        int ticks = airs(from, to);
        return ticks == 0 ? Double.POSITIVE_INFINITY : StepFlight.needs(HopRects.gap(from.rects, to.rects), pace) - ticks;
    }

    private double off(Node from) {
        return from.hangs() ? MovementRules.LADDER_CLIMB : from.swims() ? OUT : Math.max(jump, from.bounce);
    }

    private boolean leavesRoom(Node from, Node to, long until) {
        Map<Node, Boolean> known = walled.computeIfAbsent(from, k -> new HashMap<Node, Boolean>());
        if (!known.containsKey(to) && System.nanoTime() - until < 0L) {
            known.put(to, isWalled(from, to));
        }
        return known.containsKey(to) && !known.get(to);
    }

    private boolean isWalled(Node from, Node to) {
        int most = airs(from, to) + (int) MOST_LACKS;
        double reach = HopRects.gap(from.rects, to.rects);
        while (reach < FURTHEST + DETOURS && StepFlight.needs(reach + NARROWER, pace) <= most) {
            reach += NARROWER;
        }
        double rests = from.stands() ? 0.0 : 1.0;
        return !detour.reaches(from.rects, from.height, to.rects, to.height, from.height + rests + StepFlight.apex(off(from)), reach);
    }

    private int airs(Node from, Node to) {
        double rise = to.height - from.height - (from.stands() ? 0.0 : 1.0);
        double vy = off(from);
        if (rise > StepFlight.apex(vy) + SAME) {
            return 0;
        }
        int ticks = 1;
        for (double y = vy, next = StepFlight.falling(vy); next > 0.0 || y + next >= rise; next = StepFlight.falling(next)) {
            y += next;
            ticks++;
        }
        return ticks;
    }

    boolean guesses(Set<Node> reached, int most, ToDoubleFunction<Node> left) {
        double[] region = {goal.min.x, goal.max.x, goal.min.z, goal.max.z};
        Map<Long, List<Node>> near = new HashMap<Long, List<Node>>();
        for (Node from : reached) {
            if (from.stands() || from.hangs() || from.swims()) {
                near.computeIfAbsent(cell(from.x, 0, from.z, 0), k -> new ArrayList<Node>()).add(from);
            }
        }
        Map<Node, Double> worth = new HashMap<Node, Double>();
        for (Node to : nodes) {
            if ((to.stands() || to.hangs()) && to != start && !reached.contains(to)) {
                double away = led ? left.applyAsDouble(to) : away(to, region) + (to.there < Double.POSITIVE_INFINITY ? KNOWN : 0.0);
                if (away < StepMap.NEVER) {
                    worth.put(to, away + OFFERED * to.offered);
                }
            }
        }
        List<Node> next = new ArrayList<Node>(worth.keySet());
        next.sort(Comparator.comparingDouble((Node to) -> worth.get(to)).thenComparingInt(to -> to.id));
        List<Object[]> all = new ArrayList<Object[]>();
        for (Node to : next) {
            if (all.size() >= PLENTY * most) {
                break;
            }
            RunGroup.check();
            for (int cell = 0; cell < 9; cell++) {
                for (Node from : near.getOrDefault(cell(to.x, cell / 3 - 1, to.z, cell % 3 - 1), Collections.<Node>emptyList())) {
                    if (from.part == to.part || from.hops.containsKey(to) || Far.of(from.x - to.x, from.z - to.z) > FURTHEST) {
                        continue;
                    }
                    double lacks = lacks(from, to);
                    if (lacks <= MOST_LACKS) {
                        all.add(new Object[]{worth.get(to) + LACKS * Math.max(0.0, lacks), from, to});
                    }
                }
            }
        }
        all.sort(Comparator.comparingDouble(one -> (Double) one[0]));
        Map<Node, Integer> given = new HashMap<Node, Integer>();
        long until = System.nanoTime() + WALL_NANOS;
        int count = 0;
        for (Object[] one : all) {
            Node from = (Node) one[1];
            Node to = (Node) one[2];
            if (count == most) {
                break;
            }
            if (given.getOrDefault(from, 0) >= PER_PLACE || given.getOrDefault(to, 0) >= PER_PLACE || !leavesRoom(from, to, until)) {
                continue;
            }
            given.merge(from, 1, Integer::sum);
            given.merge(to, 1, Integer::sum);
            to.offered++;
            hop(from, to, Math.max(1, StepFlight.needs(HopRects.gap(from.rects, to.rects), pace) + REST), false, 0.0);
            Hop hop = from.hops.get(to);
            if (hop != null) {
                hop.own().guessed = true;
            }
            reach(from);
            count++;
        }
        doubted |= count > 0;
        return count > 0;
    }

    private static long cell(double x, int dx, double z, int dz) {
        return (long) ((int) Math.floor(x / FURTHEST) + dx) << 32 | ((int) Math.floor(z / FURTHEST) + dz) & 0xFFFFFFFFL;
    }

    static boolean guessed(Node from, Node to) {
        Hop hop = from.hops.get(to);
        return hop != null && hop.by.guessed;
    }

    boolean beyond(Node node) {
        return isOpen() && node.there == Double.POSITIVE_INFINITY;
    }

    boolean isDoubted() {
        return doubted;
    }

    boolean isOpen() {
        return !led && (doubted || !leads());
    }

    void doubts() {
        led = doubted = true;
    }

    void sees(Node node) {
        if (isOpen() && node.seen < MOST_SEEN && !node.aim) {
            node.seen++;
            node.off = node.away + SEEN * node.seen;
        }
    }

    private static int soonest(Hop hop) {
        for (double bounce = JUMP; bounce < hop.from.bounce; bounce += WEAKER) {
            int ticks = flies(bounce, hop);
            if (ticks > 0) {
                return ticks;
            }
        }
        return hop.by.ticks;
    }

    static boolean carries(double bounce, Hop hop) {
        return flies(bounce, hop) > 0;
    }

    static int grade(double bounce) {
        return (int) Math.ceil((bounce - JUMP) / GRADE - SAME);
    }

    boolean lands(Hop hop, int grade) {
        Node node = hop.from;
        double bounce = JUMP + grade * GRADE;
        if (!node.slime || node == start || hop.by.weaker <= 0.0 || grade <= 0 || bounce >= node.bounce || !hop.by.doors.isEmpty()) {
            return true;
        }
        Set<Node> there = node.graded.get(grade);
        if (there == null) {
            Notes known = notes();
            Launch out = new Launch(node, bounce, StepDoors.NONE, known);
            Flown flown = out.flies(() -> new StepFlight(this, out).bounces(node.cells.copy(), node.height, bounce));
            notes.add(known);
            there = new HashSet<Node>();
            for (Seen seen : flown.seen) {
                there.add(seen.to);
                if (dives(node, seen.to)) {
                    there.add(seen.to.dip);
                }
            }
            node.graded.put(grade, there);
        }
        return there.contains(hop.to);
    }

    static int flies(double bounce, Hop hop) {
        if (Math.max(bounce, JUMP) <= hop.by.weaker) {
            return 0;
        }
        double rise = hop.to.height - hop.from.height;
        double y = 0.0;
        int high = 0;
        double vy = Math.max(bounce, JUMP);
        for (int tick = 1; vy > 0.0 || y > rise; tick++) {
            boolean wet = StepFlight.soaks(y, hop.from.wet);
            vy = wet ? StepFlight.paddles(vy) : vy;
            y += vy;
            vy = wet ? StepFlight.wades(vy) : StepFlight.falling(vy);
            high = y >= rise ? tick : high;
        }
        return high > 0 && high >= hop.by.needs ? high + 1 : 0;
    }
}
