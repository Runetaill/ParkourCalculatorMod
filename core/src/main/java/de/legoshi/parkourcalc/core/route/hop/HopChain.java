package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

public final class HopChain {

    private static final int STAY = 10;
    private static final int SHORT_STAY = 4;
    private static final int MOST_HANGS = 3;
    private static final int FIRST_HANGS = 12;
    private static final int[] MOST_TURNS = {1, 1, 2, 3};
    private static final double NEAR_SIDE = 0.2;
    private static final double WIDE_SIDE = 0.5;
    private static final int AGAIN = 2;
    private static final int WAIT = 8;
    private static final double NEAR_SPEED = 0.06;
    private static final double WORTH = 1.0;
    private static final int MOST_PRESSES = 1;
    private static final int FAIR = 50;
    private static final int FIRST_TURN = 15;
    private static final int TURN = 4;
    private static final double PATIENCE = 8.0;
    private static final int WATER_TICKS = 40;
    private static final int WEB_TICKS = 20;
    private static final double DRIFTS = 0.5;
    private static final int MOST_CHANGES = 2;
    private static final int[] ALIKE = {2, 2, 8, 32};
    private static final double NEAR_Y = 0.25;
    private static final double NEAR_VY = 0.1;
    private static final double NEAR_KICK = 0.1;
    private static final double NEAR_RUNG = 0.1;
    private static final int MOST_AIR = 90;
    private static final int[] MOST_EXTRA = {4, 4, 8, 8};
    private static final int MOST_ROOMS = 6;
    private static final int MOST_OPEN = 100_000;
    private static final int MOST_KEPT = 4_000;
    private static final long HEAP_PER_NODE = 20_000L;
    private static final int NEVER = 1_000_000;
    private static final int[] MOST_GROWN = {1_500, 25_000, 25_000, 100_000};
    public static final int ROUNDS = MOST_GROWN.length;
    private static final int[] MOST_WALKED = {1_500, 25_000, 25_000, Integer.MAX_VALUE};
    private static final int[] MOST_LINES = {60, 400, 400, Integer.MAX_VALUE};
    private static final double PAST = 0.91;
    private static final double FASTEST = 0.36;
    private static final int PLACE_TICKS = 12;
    private static final int EXTRA_TICKS = 10;
    private static final int MORE_GROUND = 6;
    private static final int MORE_SWIMS = 4;
    private static final int SHORT_SWIM = 4;
    private static final int FIRST_STEPS = 1000;
    private static final int MORE_STEPS = 50;
    private static final int QUICK_STEPS = 100;
    private static final int SPLIT_STEPS = 100;
    private static final int MOST_SPLITS = 20;
    private static final double NEAR = 0.1;
    private static final double NEAR_PER_TICK = 0.15;
    private static final double EASED = 0.3;
    private static final double FARTHEST = 3.0;
    private static final double ALMOST = 0.02;
    private static final double BETTER = 1.0e-4;
    private static final double SPARE = 0.004;
    private static final double NEARLY = 5.0e-3;
    private static final double LANDS = 1.0e-5;
    private static final double LEVEL = 0.01;
    private static final double SAME = 1.0e-7;
    private static final Object FINISH = new Object();
    private static final Object WEB = new Object();
    private static final int[] SHIFTS = {1, 4, -1, -3};

    private static final class Stop {
        private final int place;
        private final boolean wet;
        private final HopNode node;
        private final List<Leg> legs = new ArrayList<Leg>();
        private final Map<Object, Integer> known = new HashMap<Object, Integer>();
        private final List<HopNode> arrived = new ArrayList<HopNode>();
        private int left = NEVER;
        private int soonest = NEVER;
        private int grown;
        private int sunk;
        private int extra;

        private void starts(int cheaper) {
            extra = cheaper;
            grown = 0;
            sunk = 0;
            legs.clear();
            known.clear();
            arrived.clear();
        }

        private int span(int tick) {
            return Integer.SIZE - Integer.numberOfLeadingZeros((tick - node.tick) / SHORT_SWIM);
        }

        private boolean waits(Stop to, int presses, HopNode at) {
            int tick = at.tick;
            Object like = Arrays.asList(to, presses, span(tick), at.rung == null ? 0L : Math.round(at.y / NEAR_RUNG));
            Integer first = known.get(like);
            if (first == null || first >= 0 && tick >= first + WAIT) {
                known.put(like, first == null ? tick : -1);
                return true;
            }
            return false;
        }

        private boolean finishes(HopNode end, int most) {
            HopNode at = end;
            HopNode caught = end;
            while (at.tick > node.tick && at.rung == end.rung) {
                caught = at;
                at = at.before;
            }
            Object walls = Arrays.stream(end.line()).filter(one -> one.tick > node.tick && one.kind == HopNode.Kind.CLIMB).map(one -> one.side + one.wall).collect(Collectors.toSet());
            return known.merge(Arrays.asList(FINISH, text(at), caught.y, walls), 1, Integer::sum) <= most;
        }

        private boolean crosses(HopNode at, int most) {
            return known.merge(Arrays.asList(WEB, at.caught, Math.round(at.y / NEAR_Y), sides(at, WIDE_SIDE)), 1, Integer::sum) <= most;
        }

        private boolean reaches(HopNode at, int most) {
            Object like = Arrays.asList(Math.round(at.y / NEAR_Y), sides(at, NEAR_SIDE));
            if (known.merge(like, 1, Integer::sum) > most) {
                return false;
            }
            int wider = 0;
            for (HopNode one : arrived) {
                wider += Math.abs(one.y - at.y) < NEAR_Y && Math.abs(one.vy - at.vy) < NEAR_VY && at.shade.inside(one.shade) ? 1 : 0;
            }
            if (wider < most) {
                arrived.add(at);
            }
            return wider < most;
        }

        private boolean takes(HopNode next, HopNode touched, int presses, int most) {
            Object like = Arrays.<Object>asList(next.kind, next.flow != null, next.rises, touched.flow == null ? 0 : span(next.tick), presses, next.side, touched.rung != null && next.y >= touched.rung.top ? climbed(next) : -1, next.rung == null || next.before.rung != null ? null : next.y, next.rung == null ? -1 : next.rung.id, Math.round(next.y / (touched.rung == null ? NEAR_Y : NEAR_RUNG)), Math.round(next.vy / NEAR_VY), node.kind != HopNode.Kind.START ? null : next.flow != null ? sides(next, WIDE_SIDE) : next.kind == HopNode.Kind.HANG ? hangs(next) : null);
            return (most > ALIKE[1] || !changes(next)) && known.merge(like, 1, Integer::sum) <= most;
        }

        private static List<Long> sides(HopNode at, double near) {
            return Arrays.stream(at.shade.box()).mapToLong(side -> Math.round(side / near)).boxed().collect(Collectors.toList());
        }

        private Stop(int place, HopNode node, int extra, boolean wet) {
            this.wet = wet;
            this.extra = extra;
            this.place = place;
            this.node = node;
        }
    }

    private static int ticks(HopNode at, int from) {
        int sunk = 0;
        for (HopNode node = at; node != null && node.tick > from; node = node.before) {
            sunk += node.caught ? 1 : 0;
        }
        return at.tick - from - sunk + sunk / WEB_TICKS;
    }

    private static final class Leg {
        private final HopTail tail;
        private final int from;
        private final Stop to;
        private final int extra;

        private Leg(HopTail tail, int from, Stop to, int extra) {
            this.tail = tail;
            this.from = from;
            this.to = to;
            this.extra = extra;
        }

        private int cost() {
            return ticks(tail.end(), from) + EXTRA_TICKS * extra;
        }

        private int left() {
            return to == null ? 0 : to.left;
        }

        private int soonest() {
            return tail.end().tick - from + (to == null ? 0 : to.soonest);
        }
    }

    private static final class Way {
        private final Way before;
        private final Leg leg;
        private final int extra;
        private final int cost;
        private final Map<HopNode, List<HopNode>> grown = new IdentityHashMap<HopNode, List<HopNode>>();
        private HopNode node;
        private int late;

        private Way(Way before, Leg leg) {
            this.before = before;
            this.leg = leg;
            extra = before == null ? 0 : before.extra + leg.extra;
            cost = before == null ? 0 : before.cost + leg.cost();
        }

        private int rests() {
            int freed = 0;
            if (grown.size() > MOST_KEPT) {
                freed = grown.values().stream().mapToInt(List::size).sum();
                grown.clear();
            }
            return freed;
        }

        private List<Stop> stops() {
            List<Stop> out = new ArrayList<Stop>();
            for (Way way = this; way.leg != null; way = way.before) {
                out.add(way.leg.to);
            }
            return out;
        }
    }

    private static final class Part {
        private final Stop from;
        private final List<HopNode> nodes;
        private final int stay;
        private final int air;
        private final int turns;
        private final int presses;
        private final int cost;
        private final boolean sank;

        private Part(Stop from, List<HopNode> nodes, int stay, int air) {
            this(from, nodes, stay, air, 0, 0);
        }

        private Part(Stop from, List<HopNode> nodes, int stay, int air, int turns, int presses) {
            sank = sank(nodes.get(0), from);
            cost = from.node.tick + ticks(nodes.get(0), from.node.tick) - PLACE_TICKS * from.place + EXTRA_TICKS * from.extra + (sank ? from.sunk : from.grown) / FAIR + (from.node.flow != null && from.wet ? WATER_TICKS : 0);
            this.presses = presses;
            this.turns = turns;
            this.from = from;
            this.nodes = nodes;
            this.stay = stay;
            this.air = air;
        }

        private HopNode first() {
            return nodes.get(0);
        }

        private HopNode touched() {
            HopNode at = first();
            while (at.tick > from.node.tick && !isSoft(at)) {
                at = at.before;
            }
            return isSoft(at) ? at : null;
        }

        private static boolean sank(HopNode end, Stop from) {
            HopNode at = end;
            while (at.tick > from.node.tick && !at.caught) {
                at = at.before;
            }
            return at.tick > from.node.tick;
        }

        private boolean keepsOn() {
            HopNode at = first();
            return at.before != null && at.before.tick > from.node.tick && goesOn(at.before, at);
        }

        private boolean touches() {
            return touched() != null;
        }
    }

    private static final class Varied {
        private final HopNode end;
        private final double miss;

        private Varied(HopNode end, double miss) {
            this.end = end;
            this.miss = miss;
        }
    }

    private static final class Sort {
        private final PriorityQueue<Varied> varied = new PriorityQueue<Varied>(Comparator.comparingDouble((Varied like) -> like.miss));
        private double least = Double.POSITIVE_INFINITY;
        private int vain;

        private double due() {
            return varied.isEmpty() ? Double.POSITIVE_INFINITY : varied.peek().miss * (1.0 + vain / PATIENCE);
        }
    }

    private static final class Split {
        private final int[] shift;
        private final LineDesk.Fit fit;

        private Split(int[] shift, LineDesk.Fit fit) {
            this.shift = shift;
            this.fit = fit;
        }
    }

    private static final class Line {
        private final HopLines lines;
        private final double before;
        private int[] shift;
        private LineDesk.Fit fit;
        private int next;
        private boolean asked;
        private boolean settled;
        private boolean isSplit;

        private Line(HopLines lines, double before) {
            this.lines = lines;
            this.before = before;
            shift = new int[lines.landings.size()];
        }

        private int[] shifted() {
            int[] out = shift.clone();
            out[next / SHIFTS.length] += SHIFTS[next % SHIFTS.length];
            next = (next + 1) % (shift.length * SHIFTS.length);
            return out;
        }

        private void takes(int[] to, LineDesk.Fit better) {
            int all = shift.length * SHIFTS.length;
            next = all == 0 ? 0 : (next + all - 1) % all;
            shift = to;
            fit = better;
        }
    }

    private final int mostGrown;
    private final int mostLines;
    private final int mostExtra;
    private final int mostWalked;
    private final int alike;
    private final boolean slides;
    private final int turns;
    private final HopTree tree;
    private final HopScene scene;
    private final HopTail root;
    private final List<HopGoal> places;
    private BooleanSupplier over = () -> false;
    private final PriorityQueue<Part> parts = new PriorityQueue<Part>(Comparator.comparingInt((Part part) -> part.cost));
    private final PriorityQueue<Way> ways = new PriorityQueue<Way>(Comparator.comparingInt((Way way) -> way.cost + way.leg.left() + way.late));
    private Stop first;
    private final Map<Object, Stop> stops = new LinkedHashMap<Object, Stop>();
    private final ArrayDeque<HopNode> ends = new ArrayDeque<HopNode>();
    private final Map<Object, Sort> sorts = new LinkedHashMap<Object, Sort>();
    private final Map<List<Stop>, Integer> asked = new HashMap<List<Stop>, Integer>();
    private final Set<String> seen = new HashSet<String>();
    private final Set<Object> tried = new HashSet<Object>();
    private final PriorityQueue<Line> lines = new PriorityQueue<Line>(Comparator.comparingDouble((Line line) -> line.fit.miss));
    private long grown;
    private long kept;
    private int begun;
    private int walked;
    private IntSupplier most = () -> NEVER;
    private Way start;
    private boolean fresh = true;
    private boolean varies;

    private HopChain(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places, int round) {
        this.alike = ALIKE[round];
        this.turns = MOST_TURNS[round];
        slides = alike > ALIKE[0];
        mostGrown = MOST_GROWN[round];
        mostLines = MOST_LINES[round];
        mostExtra = MOST_EXTRA[round];
        mostWalked = MOST_WALKED[round];
        this.places = places;
        HopGoal goal = places.get(places.size() - 1);
        tree = new HopTree(goal, from);
        scene = HopTail.apart(scenes, world, from, around(from, places));
        HopNode start = tree.root(scene);
        start.home = start;
        start.scene = scene;
        root = new HopTail(from, start.line(), goal, new ConcurrentHashMap<Long, Double>());
        first = stop(0, start, 0);
    }

    public static boolean lands(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places, BooleanSupplier over, HopLine.Landed landed) {
        return lands(scenes, world, from, places, over, landed, ROUNDS);
    }

    public static boolean lands(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places, BooleanSupplier over, HopLine.Landed landed, int rounds) {
        return lands(scenes, world, from, places, over, landed, rounds, () -> NEVER);
    }

    public static boolean lands(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places, BooleanSupplier over, HopLine.Landed landed, int rounds, IntSupplier most) {
        Search search = new Search(scenes, world, from, places, rounds);
        search.most = most;
        return search.lands(over, landed);
    }

    public static final class Search {

        private final HopScenes scenes;
        private final FastWorld world;
        private final FastPlayer from;
        private final List<HopGoal> places;
        private final int rounds;
        private IntSupplier most = () -> NEVER;
        private HopChain chain;
        private int round;
        private boolean cut = true;

        public Search(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places) {
            this(scenes, world, from, places, ROUNDS);
        }

        private Search(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places, int rounds) {
            this.scenes = scenes;
            this.world = world;
            this.from = from;
            this.places = places;
            this.rounds = Math.min(rounds, ROUNDS);
        }

        public boolean lands(BooleanSupplier over, HopLine.Landed landed) {
            while (round < rounds && !over.getAsBoolean()) {
                if (chain == null && !cut && ALIKE[round] == ALIKE[round - 1]) {
                    round++;
                    continue;
                }
                chain = chain == null ? new HopChain(scenes, world, from, places, round) : chain;
                HopChain now = chain;
                chain.over = () -> over.getAsBoolean() || now.isFull();
                chain.most = most;
                if (chain.lands(landed)) {
                    return true;
                }
                if (chain.isFull()) {
                    chain = null;
                    round = rounds;
                    return false;
                }
                if (over.getAsBoolean()) {
                    return false;
                }
                cut = !chain.parts.isEmpty() || chain.begun >= chain.mostLines || chain.walked >= chain.mostWalked;
                chain = null;
                round++;
            }
            return false;
        }

        public boolean isDone() {
            return round >= rounds;
        }

        public long size() {
            return chain == null ? 0L : chain.kept;
        }
    }

    private static double[][] around(FastPlayer from, List<HopGoal> places) {
        List<double[]> out = new ArrayList<double[]>();
        out.add(new double[]{from.posX, from.posY, from.posZ});
        for (HopGoal place : places) {
            out.add(new double[]{place.box[0], place.height, place.box[2]});
            out.add(new double[]{place.box[1], place.height, place.box[3]});
        }
        return out.toArray(new double[0][]);
    }

    private boolean isFull() {
        return kept > Runtime.getRuntime().maxMemory() / HEAP_PER_NODE;
    }

    private boolean lands(HopLine.Landed landed) {
        while (!parts.isEmpty() && grown < HeapFloor.room(mostGrown) && !over.getAsBoolean()) {
            grows(parts.poll());
        }
        if (start == null) {
            if (over.getAsBoolean()) {
                return false;
            }
            measures();
            start = new Way(null, null);
            start.node = first.node;
            goesOn(start, first);
        }
        while (!over.getAsBoolean() && (begun < mostLines || !lines.isEmpty() && lines.peek().fit.miss < NEARLY)) {
            if (begun < mostLines && ends.isEmpty() && !ways.isEmpty() && walked < mostWalked) {
                Way way = ways.poll();
                int late = way.leg.to == null ? Math.max(0, asked.getOrDefault(way.stops(), 0) - FIRST_TURN) / TURN : 0;
                if (late > way.late) {
                    way.late = late;
                    ways.add(way);
                } else {
                    walked++;
                    goes(way);
                    if (way.node == null && over.getAsBoolean()) {
                        walked--;
                        ways.add(way);
                    }
                }
            } else if (begun < mostLines && next() != null && (varies || ends.isEmpty())) {
                varies = false;
                Sort sort = next();
                sort.vain++;
                Varied like = sort.varied.poll();
                begins(like.end, like.miss);
            } else if (begun < mostLines && !ends.isEmpty() && (fresh || lines.isEmpty())) {
                fresh = false;
                varies = true;
                begins(ends.poll(), Double.POSITIVE_INFINITY);
            } else if (!lines.isEmpty()) {
                fresh = true;
                Line line = lines.poll();
                if (line.fit.miss <= 0.0 && line.fit.miss > -SPARE && !line.asked) {
                    if (lands(line, landed)) {
                        return true;
                    }
                    line.asked = !over.getAsBoolean();
                    lines.add(line);
                } else if (line.fit.miss > -SPARE && closer(line) || over.getAsBoolean()) {
                    lines.add(line);
                } else if (line.fit.miss < NEARLY && lands(line, landed)) {
                    return true;
                } else if (over.getAsBoolean()) {
                    lines.add(line);
                } else if (line.fit.miss < Math.min(WORTH, line.before - BETTER)) {
                    Sort sort = sort(line.lines.root.end());
                    if (line.fit.miss < sort.least - BETTER) {
                        sort.least = line.fit.miss;
                        sort.vain = 0;
                    }
                    varies(start, line.lines.root.end().line(), line.fit.miss);
                    touches(start, line);
                    if (over.getAsBoolean()) {
                        lines.add(line);
                    }
                }
            } else {
                return false;
            }
        }
        return false;
    }

    private Stop stop(int place, HopNode at, int extra) {
        Object high = !isSoft(at) ? (Object) at.y : (Object) Math.round(at.y / (at.kind == HopNode.Kind.PRESS ? NEAR_KICK : NEAR_Y));
        Object fast = !isSoft(at) ? (Object) at.vy : (Object) Math.round(at.vy / NEAR_VY);
        Object kind = Arrays.<Object>asList(place, at.kind, floor(at), high, fast, at.hits, at.slow, at.caught, at.kind == HopNode.Kind.PRESS ? at.side + at.wall : isSoft(at) ? fastest(at) : 0.0, at.rung == null ? -1 : at.rung.id, at.left == null ? -1 : at.left.id, at.flow == null || at.over == null ? null : pool(at));
        Stop known = stops.get(kind);
        if (known != null && extra < known.extra) {
            known.starts(extra);
            parts.removeIf(part -> part.from == known);
            parts.add(new Part(known, Collections.singletonList(known.node), 0, 0));
        }
        if (known != null || extra > mostExtra) {
            return known;
        }
        Stop out = new Stop(place, at.before == null ? at : anywhere(at), extra, first != null && first.node.flow == null && !places.get(place).swims);
        stops.put(kind, out);
        parts.add(new Part(out, Collections.singletonList(out.node), 0, 0));
        return out;
    }

    private static List<Long> pool(HopNode at) {
        return Arrays.stream(HopRects.hull(at.over)).mapToLong(Math::round).boxed().collect(Collectors.toList());
    }

    private double fastest(HopNode at) {
        double most = FASTEST * HopTree.scale(tree.run);
        double fastest = Math.max(at.shade.fastest(0), at.shade.fastest(1));
        return !isSoft(at) || at.kind == HopNode.Kind.PRESS ? most : Math.min(most, NEAR_SPEED * Math.ceil(fastest / NEAR_SPEED));
    }

    private HopNode anywhere(HopNode at) {
        double[] hull = at.rung != null ? at.rung.cell().clone() : HopRects.hull(at.flow != null && at.over != null ? at.over : at.into != null ? at.into : at.pad.rects());
        double[] here = at.shade.box();
        for (int side = 0; side < hull.length; side++) {
            hull[side] = Double.isInfinite(hull[side]) ? here[side] : hull[side];
        }
        double fastest = fastest(at);
        double past = fastest / PAST;
        HopShade out = new HopShade(new double[]{hull[0] - past, hull[1] + past, hull[2] - past, hull[3] + past}, fastest);
        for (int axis = 0; axis < 2; axis++) {
            out = here[2 * axis + 1] - here[2 * axis] < SAME && at.kind == HopNode.Kind.PRESS && at.side / 2 == axis ? out.pinned(axis, here[2 * axis]) : out;
        }
        return at.copy(out);
    }

    private void measures() {
        for (boolean changed = true; changed; ) {
            changed = false;
            for (Stop stop : stops.values()) {
                for (Leg leg : stop.legs) {
                    int left = leg.cost() + leg.left();
                    changed |= left < stop.left;
                    stop.left = Math.min(stop.left, left);
                    int soonest = leg.soonest();
                    changed |= soonest < stop.soonest;
                    stop.soonest = Math.min(stop.soonest, soonest);
                }
            }
        }
    }

    private void goesOn(Way way, Stop stop) {
        for (Leg leg : stop.legs) {
            if (leg.left() < NEVER && way.extra + leg.extra <= mostExtra && ways.size() < MOST_OPEN) {
                ways.add(new Way(way, leg));
            }
        }
    }

    private void goes(Way way) {
        if (way.before.node.tick + way.leg.soonest() > most.getAsInt()) {
            return;
        }
        HopNode from = way.before.node;
        HopNode[] line = way.leg.tail.end().line();
        boolean same = from.y == line[way.leg.from].y && from.vy == line[way.leg.from].vy;
        way.node = same ? way.leg.tail.after(from, way.leg.from) : again(way.before, line, way.leg.from, way.leg.to == null);
        boolean lands = way.leg.tail.end().ground;
        for (int i = 0; way.node == null && same && lands && i < SHORT_STAY && !over.getAsBoolean(); i++) {
            HopNode stood = from;
            from = nexts(stood).stream().filter(next -> next.kind == HopNode.Kind.LAND && next.ground && isSame(next.pad, stood.pad) && next.y == stood.y && next.vy == stood.vy).findFirst().orElse(null);
            if (from == null || from.tick + way.leg.soonest() > most.getAsInt()) {
                break;
            }
            way.node = way.leg.tail.after(from, way.leg.from);
        }
        if (way.node != null && way.leg.to != null) {
            if (!isSoft(way.node) || way.leg.to.reaches(way.node, alike)) {
                goesOn(way, way.leg.to);
            }
        } else if (way.node != null && seen.add(text(way.node))) {
            ends.add(way.node);
            asked.merge(way.stops(), 1, Integer::sum);
        }
    }

    private HopNode again(Way from, HopNode[] line, int first, boolean ends) {
        return again(from, from.node, line, first + 1, ends, 0);
    }

    private HopNode again(Way from, HopNode at, HopNode[] line, int i, boolean ends, int changes) {
        if (at == null || i == line.length) {
            return at == null || !ends ? at : ended(at);
        }
        if (over.getAsBoolean()) {
            return null;
        }
        HopNode out = again(from, like(from, at, line[i]), line, i + 1, ends, changes);
        if (out == null && changes < MOST_CHANGES && i + 1 < line.length && isLoose(line[i]) && !goesOn(line[i], line[i + 1])) {
            out = again(from, like(from, at, line[i + 1]), line, i + 2, ends, changes + 1);
        }
        if (out == null && changes <= MOST_CHANGES && isLoose(line[i - 1]) && !goesOn(line[i - 1], line[i])) {
            out = again(from, like(from, at, line[i - 1]), line, i, ends, changes + 1);
        }
        return out;
    }

    private static boolean goesOn(HopNode a, HopNode b) {
        return a.kind == b.kind && a.rises == b.rises && a.side == b.side && (a.flow == null) == (b.flow == null);
    }

    private HopNode ended(HopNode at) {
        HopNode last = at.copy(at.shade);
        last.into = last.into == null ? new double[][]{root.goal.box} : HopRects.meet(last.into, root.goal.box);
        last.ends = true;
        return last.into == null || root.goal.within(at) == null || !root.goal.ends(at) ? null : last;
    }

    private Sort next() {
        Sort out = null;
        for (Sort sort : sorts.values()) {
            out = !sort.varied.isEmpty() && (out == null || sort.due() < out.due()) ? sort : out;
        }
        return out;
    }

    private Sort sort(HopNode end) {
        List<Object> like = new ArrayList<Object>();
        for (HopNode at : end.line()) {
            Object one = at.kind == HopNode.Kind.CLIMB ? (Object) at.side : at.pad == null ? null : at.pad;
            if (one != null && (like.isEmpty() || !one.equals(like.get(like.size() - 1)))) {
                like.add(one);
            }
        }
        return sorts.computeIfAbsent(like, key -> new Sort());
    }

    private void varies(Way start, HopNode[] line, double miss) {
        for (int i = 1; i < line.length && !over.getAsBoolean(); i++) {
            kept -= start.rests();
            boolean begins = line[i].kind == HopNode.Kind.SWIM && (line[i - 1].kind != line[i].kind || line[i - 1].rises != line[i].rises);
            boolean grabs = line[i].rung != null && line[i - 1].rung == null && line[i - 1].kind == HopNode.Kind.FLY;
            for (int how = 0; how < 3 && grabs; how++) {
                List<HopNode> next = new ArrayList<HopNode>(Arrays.asList(line));
                if (how == 2) {
                    next.add(i, line[i - 1]);
                } else {
                    next.set(i - how, line[i - 1 + how]);
                }
                HopNode end = again(start, next.toArray(new HopNode[0]), 0, true);
                if (end != null && seen.add(text(end))) {
                    sort(end).varied.add(new Varied(end, miss));
                }
            }
            for (int how = 0; how < 4 && begins; how++) {
                List<HopNode> next = new ArrayList<HopNode>(Arrays.asList(line));
                HopNode at = line[i].copy(line[i].shade);
                at.rises ^= how == 2;
                if (how == 1) {
                    next.remove(i);
                } else if (how == 0 || how == 3) {
                    next.addAll(i, Collections.nCopies(how == 0 ? 1 : MORE_SWIMS, at));
                } else {
                    next.set(i, at);
                }
                HopNode end = again(start, next.toArray(new HopNode[0]), 0, true);
                if (end != null && seen.add(text(end))) {
                    sort(end).varied.add(new Varied(end, miss));
                }
            }
        }
    }

    private void touches(Way start, Line line) {
        HopTail tail = line.lines.shifted(line.shift);
        HopNode[] nodes = tail == null ? new HopNode[0] : tail.end().line();
        int[] slots = line.lines.shape.nodes(line.shift, Math.max(0, nodes.length - 1));
        for (int i = 1; i < nodes.length && !over.getAsBoolean(); i++) {
            kept -= start.rests();
            HopNode at = nodes[i].kind == HopNode.Kind.FLY ? again(start, Arrays.copyOf(nodes, i), 0, false) : null;
            for (HopNode wall : at == null ? Collections.<HopNode>emptyList() : start.grown.computeIfAbsent(at, this::nexts)) {
                double saves = wall.kind != HopNode.Kind.PRESS || wall.flow != null ? 0.0 : line.fit.saves(slots[i], wall.side, wall.wall - (wall.side < 2 ? tail.start.posX : tail.start.posZ));
                if (saves <= 0.0) {
                    continue;
                }
                HopNode[] next = nodes.clone();
                next[i] = wall;
                HopNode end = again(start, next, 0, true);
                if (end != null && seen.add(text(end) + i + Arrays.deepToString(wall.into))) {
                    sort(end).varied.add(new Varied(end, line.fit.miss - saves));
                }
            }
        }
    }

    private static String text(HopNode end) {
        StringBuilder out = new StringBuilder();
        for (HopNode at : end.line()) {
            out.append(at.kind.ordinal()).append(at.flow == null ? "" : at.rises ? "u" : "s").append(at.caught ? "w" : "").append(at.kind != HopNode.Kind.PRESS && at.kind != HopNode.Kind.CLIMB ? "" : at.side);
            out.append(at.rung == null || at.before == null || at.before.rung != null ? "" : "y" + Math.round(at.y / NEAR_RUNG));
            out.append(at.pad == null || at.kind != HopNode.Kind.LAND || at.before.pad == at.pad ? "" : "p" + at.pad.id).append(' ');
        }
        return out.toString();
    }

    private HopNode like(Way from, HopNode at, HopNode like) {
        HopNode out = null;
        for (HopNode node : from.grown.computeIfAbsent(at, this::nexts)) {
            if (isLike(node, like) && (out == null || Arrays.deepEquals(node.into, like.into))) {
                out = node;
            }
        }
        return out;
    }

    private List<HopNode> nexts(HopNode at) {
        List<HopNode> out = new ArrayList<HopNode>();
        tree.grow(at, scene, node -> {
            node.bumps = 0;
            node.home = node.home();
            out.add(node);
        });
        kept += out.size();
        return out;
    }

    private static boolean isLoose(HopNode node) {
        return node.kind == HopNode.Kind.FLY || node.kind == HopNode.Kind.SWIM || order(node) >= 0;
    }

    private static boolean isLike(HopNode a, HopNode b) {
        return a.kind == b.kind && a.jumps == b.jumps && a.rises == b.rises && a.side == b.side && a.ground == b.ground && a.caught == b.caught
                && (a.flow == null) == (b.flow == null) && (a.vy == HopWater.KICK) == (b.vy == HopWater.KICK) && a.pad == b.pad && a.rung == b.rung;
    }

    private void begins(HopNode end, double before) {
        begun += before < Double.POSITIVE_INFINITY ? 0 : 1;
        HopTail tail = root.like(end);
        HopTail loose = tail.eased(EASED);
        loose = loose == null ? tail : loose;
        boolean isTimed = most.getAsInt() < NEVER;
        LineDesk.Fit fit = isTimed ? quick(loose, end.tick) : null;
        if (isTimed && fit == null) {
            return;
        }
        Line line = new Line(new HopLines(loose, null, isTimed ? 0 : MORE_GROUND, 1, true), before);
        if (line.lines.isQuick()) {
            line.fit = isTimed ? fit : LineDesk.fits(line.lines.shape, line.shift, null, null, FARTHEST, FIRST_STEPS);
            if (line.fit != null) {
                lines.add(line);
            }
        }
    }

    private LineDesk.Fit quick(HopTail loose, int ticks) {
        LineShape still = HopLines.still(loose, true);
        return still == null ? null : LineDesk.fits(still, new int[still.count.length], null, null, slack(ticks), QUICK_STEPS);
    }

    private double slack(int ticks) {
        return most.getAsInt() >= NEVER ? FARTHEST : Math.min(FARTHEST, NEAR + NEAR_PER_TICK * (most.getAsInt() - ticks));
    }

    private boolean closer(Line line) {
        if (line.fit.miss > slack(line.lines.shape.ticks(line.shift))) {
            return false;
        }
        boolean isTimed = most.getAsInt() < NEVER;
        int[] best = null;
        LineDesk.Fit least = line.fit;
        for (int i = 0; i < line.shift.length * SHIFTS.length && !over.getAsBoolean() && (best == null || isTimed); i++) {
            int[] to = line.shifted();
            if (line.lines.shape.ticks(to) > most.getAsInt()) {
                continue;
            }
            LineDesk.Fit fit = LineDesk.fits(line.lines.shape, to, line.fit, null, least.miss, line.settled ? FIRST_STEPS : MORE_STEPS);
            if (fit != null && fit.miss < least.miss - BETTER && line.lines.shifted(to) != null) {
                best = to;
                least = fit;
            }
        }
        if (best != null) {
            line.takes(best, least);
            line.settled = false;
            return true;
        }
        if (!isTimed || over.getAsBoolean()) {
            return false;
        }
        if (line.settled) {
            return line.fit.miss < ALMOST && !line.isSplit && splits(line);
        }
        line.settled = true;
        LineDesk.Fit fit = LineDesk.fits(line.lines.shape, line.shift, null, null, line.fit.miss, FIRST_STEPS);
        boolean isBetter = fit != null && fit.miss < line.fit.miss - BETTER;
        line.fit = isBetter ? fit : line.fit;
        return isBetter || line.fit.miss < ALMOST;
    }

    private boolean splits(Line line) {
        line.isSplit = true;
        PriorityQueue<Split> open = new PriorityQueue<Split>(Comparator.comparingDouble((Split split) -> split.fit.miss));
        Set<List<Integer>> seen = new HashSet<List<Integer>>();
        Set<Long> grown = new HashSet<Long>();
        Split least = new Split(line.shift, line.fit);
        open.add(least);
        while (!open.isEmpty() && grown.size() < MOST_SPLITS && least.fit.miss > 0.0) {
            Split from = open.poll();
            if (!grown.add(Math.round(from.fit.miss / SAME))) {
                continue;
            }
            int gaps = from.shift.length + 1;
            for (int i = 0; i < gaps * gaps && least.fit.miss > 0.0; i++) {
                if (over.getAsBoolean()) {
                    line.isSplit = false;
                    return false;
                }
                int[] to = Arrays.copyOf(from.shift, gaps);
                to[i / gaps]--;
                to[i % gaps]++;
                to = Arrays.copyOf(to, gaps - 1);
                if (line.lines.shape.ticks(to) > most.getAsInt() || !seen.add(Arrays.stream(to).boxed().collect(Collectors.toList()))) {
                    continue;
                }
                LineDesk.Fit fit = LineDesk.fits(line.lines.shape, to, from.fit, null, NEAR, SPLIT_STEPS);
                if (fit != null) {
                    Split next = new Split(to, fit);
                    open.add(next);
                    least = fit.miss < least.fit.miss - BETTER && line.lines.shifted(to) != null ? next : least;
                }
            }
        }
        if (least.shift == line.shift) {
            return false;
        }
        line.takes(least.shift, least.fit);
        return true;
    }

    private boolean lands(Line line, HopLine.Landed landed) {
        HopLines.Line exact = line.lines.exact(line.shift, line.fit, over);
        boolean[] out = {false};
        Object kind = exact == null ? null : Arrays.asList(exact.tail.end().tick, Math.round(exact.at.miss / SAME));
        if (exact != null && exact.at.miss < LANDS && tried.add(kind)) {
            new HopPath(exact.tail.start, exact.tail.goal, () -> out[0] || over.getAsBoolean()).opens(exact.tail.end(), (keys, yaws, end) -> out[0] |= landed.take(keys, yaws, end));
            if (!out[0] && over.getAsBoolean()) {
                tried.remove(kind);
            }
        }
        return out[0];
    }

    private void grows(Part part) {
        HopNode at = part.first();
        Map<Object, Map<Object, HopNode>> alike = new LinkedHashMap<Object, Map<Object, HopNode>>();
        for (HopNode node : part.nodes) {
            tree.grow(node, scene, next -> {
                if (follows(at, next, part.from)) {
                    next.bumps = 0;
                    next.home = next.home();
                    Object kind = Arrays.<Object>asList(next.kind, next.side, next.y, next.vy, next.flow != null, next.caught, floor(next), next.rung == null ? -1 : next.rung.id, next.jumps);
                    alike.computeIfAbsent(kind, key -> new LinkedHashMap<Object, HopNode>()).putIfAbsent(Arrays.hashCode(next.shade.box()), next);
                }
            });
        }
        grown += part.nodes.size();
        part.from.grown += part.sank ? 0 : part.nodes.size();
        part.from.sunk += part.sank ? part.nodes.size() : 0;
        for (Map<Object, HopNode> nodes : alike.values()) {
            goesOn(part, widest(nodes.values()));
        }
    }

    private static List<HopNode> widest(Collection<HopNode> nodes) {
        List<HopNode> out = new ArrayList<HopNode>(nodes);
        out.sort(Comparator.comparingDouble(node -> -area(node.shade.box())));
        return out.size() > MOST_ROOMS ? new ArrayList<HopNode>(out.subList(0, MOST_ROOMS)) : out;
    }

    private static double area(double[] box) {
        return (box[1] - box[0]) * (box[3] - box[2]);
    }

    private void goesOn(Part part, List<HopNode> nodes) {
        HopNode at = part.first();
        HopNode next = nodes.get(0);
        int place = part.from.place;
        if (at.caught != next.caught && (at.ground || !next.ground) && !part.from.crosses(next, alike)) {
            return;
        }
        if (at.ground && next.ground && next.kind == HopNode.Kind.LAND && isSame(next.pad, at.pad) && next.y == at.y && next.vy <= 0.0) {
            if (part.stay < STAY) {
                opens(new Part(part.from, nodes, part.stay + 1, 0));
                runs(part, nodes);
            }
            return;
        }
        if (at.ground && part.stay != 0 && part.stay != STAY && part.from != first) {
            return;
        }
        boolean last = place + 2 == places.size();
        boolean arrives = false;
        for (HopNode node : nodes) {
            if (isOn(node, place + 1) || !last && isOnFloor(node, place + 1)) {
                arrives = true;
                if (last) {
                    ends(part.from, node);
                }
            }
        }
        int presses = part.presses + (next.kind == HopNode.Kind.PRESS && next.flow == null ? 1 : 0);
        if (presses > MOST_PRESSES) {
            return;
        }
        boolean climbs = next.rung != null && !last && isAt(next.rung, place + 1) && places.get(place + 1).level(next.y);
        arrives |= climbs;
        boolean catches = next.rung != null && last && isAt(next.rung, place + 1) && places.get(place + 1).level(next.y);
        if (catches && arrives) {
            return;
        }
        boolean enters = climbs || !catches && isSoft(next) && !isSoft(at) && at.kind != HopNode.Kind.START || next.flow != null && next.kind == HopNode.Kind.PRESS;
        if (next.ground || enters) {
            if (!(arrives && last) && (arrives || enters || nodes.stream().anyMatch(node -> isOn(node, place) || isOnFloor(node, place)))) {
                int extra = !arrives && part.sank ? 2 * AGAIN : arrives || next.rung != null && isAt(next.rung, place + 1) ? 0 : next.kind == HopNode.Kind.PRESS ? part.from.node.kind == HopNode.Kind.PRESS && part.from.node.side == next.side ? AGAIN : 1 : enters ? AGAIN : 1;
                Stop to = stop(arrives ? place + 1 : place, next, part.from.extra + extra);
                if (to != null && (!part.touches() && !part.sank && !isSoft(next) || part.from.waits(to, presses, next))) {
                    part.from.legs.add(new Leg(root.like(next), part.from.node.tick, to, extra));
                }
            }
        } else if (next.flow != null) {
            int turned = part.turns + (at.flow != null && at.rises != next.rises ? 1 : 0);
            if (turned <= turns && part.air < MOST_AIR) {
                opens(new Part(part.from, nodes, 0, part.air + 1, turned, presses));
            }
        } else if (next.rung != null) {
            int turned = part.turns + (order(next) < order(at) && next.y < next.rung.top ? 1 : 0);
            if (turned <= turns) {
                opens(new Part(part.from, nodes, 0, 0, turned, presses));
            }
        } else if (part.air < MOST_AIR && (next.vy > 0.0 || next.y > Math.min(low(place), low(place + 1)) - LEVEL || isOverWater(next))) {
            opens(new Part(part.from, nodes, 0, part.air + (next.caught ? 0 : 1), part.turns, presses));
        }
    }

    private void runs(Part part, List<HopNode> nodes) {
        int place = part.from.place + 1;
        boolean last = place + 1 == places.size();
        for (HopNode node : nodes) {
            if (isOn(node, place) && (last || !isOn(part.first(), place))) {
                if (last) {
                    ends(part.from, node);
                } else {
                    Stop to = stop(place, node, part.from.extra);
                    if (to != null) {
                        part.from.legs.add(new Leg(root.like(node), part.from.node.tick, to, 0));
                    }
                    return;
                }
            }
        }
    }

    private void opens(Part part) {
        if (parts.size() < MOST_OPEN && (!part.touches() || part.from.takes(part.first(), part.touched(), part.presses, alike) || part.keepsOn())) {
            parts.add(part);
            kept += part.nodes.size();
        }
    }

    private void ends(Stop from, HopNode node) {
        HopNode last = node.copy(node.shade);
        last.into = last.into == null ? new double[][]{root.goal.box} : HopRects.meet(last.into, root.goal.box);
        last.ends = true;
        if (last.into != null && (!root.goal.climbs || from.finishes(node, alike))) {
            from.legs.add(new Leg(root.like(last), from.node.tick, null, 0));
        }
    }

    private boolean isOn(HopNode node, int place) {
        return places.get(place).ends(node) && places.get(place).within(node) != null;
    }

    private boolean isOnFloor(HopNode node, int place) {
        HopGoal goal = places.get(place);
        return node.ground && node.pad != null && !goal.climbs && goal.level(node.y) && Arrays.stream(node.pad.tops).anyMatch(top -> HopRects.touch(top, goal.box));
    }

    private boolean follows(HopNode at, HopNode next, Stop from) {
        int place = from.place;
        boolean near = next.rung != null && (isAt(next.rung, place) || isAt(next.rung, place + 1));
        switch (next.kind) {
            case FLY:
            case JUMP:
                return next.rung == null;
            case BUMP:
            case STEP:
            case EDGE:
            case SWIM:
                return !next.caught && next.rung == null;
            case PRESS:
                return next.flow == null ? slides && next.rung == null : next.vy == HopWater.KICK;
            case LAND:
                return next.rung == null || near;
            case SLIDE:
            case CLIMB:
            case HANG:
                return !next.caught && near && (next.kind != HopNode.Kind.HANG || hangs(at) < (from.node.kind == HopNode.Kind.START ? FIRST_HANGS : MOST_HANGS));
            default:
                return false;
        }
    }

    private boolean isOverWater(HopNode node) {
        double[] box = node.shade.box();
        for (HopWater.Pool pool : node.caught ? Collections.<HopWater.Pool>emptyList() : scene.water.pools) {
            double drifts = DRIFTS * (1.0 + node.y - pool.low);
            for (double[] rect : pool.low < node.y ? pool.rects : new double[0][]) {
                if (HopRects.touch(rect, new double[]{box[0] - drifts, box[1] + drifts, box[2] - drifts, box[3] + drifts})) {
                    return true;
                }
            }
        }
        return false;
    }

    private double low(int place) {
        HopGoal goal = places.get(place);
        return goal.swims ? goal.low() : goal.height;
    }

    private boolean isAt(HopRung rung, int place) {
        return places.get(place).climbs && HopRects.touch(rung.cell(), places.get(place).box);
    }

    private static boolean isSoft(HopNode node) {
        return node.flow != null || node.rung != null;
    }

    private static int floor(HopNode node) {
        return node.pad == null ? -1 : 2 * node.pad.id + (node.pad.past == null ? 0 : 1);
    }

    private static boolean isSame(HopPad a, HopPad b) {
        return a == b || a != null && b != null && a.id == b.id && a.id != HopPad.NONE;
    }

    private static int order(HopNode node) {
        return node.kind == HopNode.Kind.SLIDE ? 0 : node.kind == HopNode.Kind.CLIMB ? 1 : node.kind == HopNode.Kind.HANG ? 2 : -1;
    }

    private static int climbed(HopNode node) {
        HopNode at = node;
        while (at != null && at.kind != HopNode.Kind.CLIMB) {
            at = at.before;
        }
        return at == null ? -1 : at.side;
    }

    private static boolean changes(HopNode at) {
        for (HopNode node = at; node.kind == HopNode.Kind.CLIMB && node.before != null; node = node.before) {
            if (node.before.kind == HopNode.Kind.CLIMB && node.before.side != node.side) {
                return true;
            }
        }
        return false;
    }

    private static int hangs(HopNode at) {
        int out = 0;
        for (HopNode node = at; node != null && node.kind == HopNode.Kind.HANG; node = node.before) {
            out++;
        }
        return out;
    }
}
