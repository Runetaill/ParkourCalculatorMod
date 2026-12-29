package de.legoshi.parkourcalc.core.route.hop;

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
import java.util.stream.Collectors;

public final class HopChain {

    private static final int STAY = 10;
    private static final int MOST_HANGS = 3;
    private static final int MOST_TURNS = 1;
    private static final double NEAR_SIDE = 0.2;
    private static final double WIDE_SIDE = 0.5;
    private static final int AGAIN = 2;
    private static final int WAIT = 8;
    private static final double NEAR_SPEED = 0.06;
    private static final double WORTH = 0.1;
    private static final int MOST_PRESSES = 1;
    private static final int FAIR = 50;
    private static final int MOST_CHANGES = 2;
    private static final int MOST_ALIKE = 2;
    private static final double NEAR_Y = 0.25;
    private static final double NEAR_VY = 0.1;
    private static final int MOST_AIR = 90;
    private static final int MOST_EXTRA = 4;
    private static final int MOST_ROOMS = 6;
    private static final int MOST_OPEN = 100_000;
    private static final int NEVER = 1_000_000;
    private static final int MOST_GROWN = 100_000;
    private static final double PAST = 0.91;
    private static final double FASTEST = 0.36;
    private static final int PLACE_TICKS = 12;
    private static final int EXTRA_TICKS = 10;
    private static final int MORE_GROUND = 6;
    private static final int FIRST_STEPS = 1000;
    private static final int MORE_STEPS = 150;
    private static final double EASED = 0.3;
    private static final double FARTHEST = 3.0;
    private static final double BETTER = 1.0e-4;
    private static final double SPARE = 0.004;
    private static final double NEARLY = 5.0e-3;
    private static final double LANDS = 1.0e-5;
    private static final double LEVEL = 0.01;
    private static final double SAME = 1.0e-7;
    private static final int[] SHIFTS = {1, 4, -1, -3};

    private static final class Stop {
        private final int place;
        private final int extra;
        private final HopNode node;
        private final List<Leg> legs = new ArrayList<Leg>();
        private final Map<Object, Integer> known = new HashMap<Object, Integer>();
        private int left = NEVER;
        private int grown;

        private boolean waits(Stop to, int presses, int tick) {
            Object like = Arrays.asList(to, presses);
            Integer first = known.get(like);
            if (first == null || first >= 0 && tick >= first + WAIT) {
                known.put(like, first == null ? tick : -1);
                return true;
            }
            return false;
        }

        private boolean reaches(HopNode at) {
            Object like = Arrays.asList(Math.round(at.y / NEAR_Y), sides(at, NEAR_SIDE));
            return known.merge(like, 1, Integer::sum) <= MOST_ALIKE;
        }

        private boolean takes(HopNode next, int presses) {
            Object like = Arrays.<Object>asList(next.kind, next.flow != null, next.rises, presses, next.side, next.rung == null ? -1 : next.rung.id, Math.round(next.y / NEAR_Y), Math.round(next.vy / NEAR_VY), node.before == null && node.kind == HopNode.Kind.START && next.flow != null ? sides(next, WIDE_SIDE) : null);
            return known.merge(like, 1, Integer::sum) <= MOST_ALIKE;
        }

        private static List<Long> sides(HopNode at, double near) {
            return Arrays.stream(at.shade.box()).mapToLong(side -> Math.round(side / near)).boxed().collect(Collectors.toList());
        }

        private Stop(int place, HopNode node, int extra) {
            this.extra = extra;
            this.place = place;
            this.node = node;
        }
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
            return tail.end().tick - from + EXTRA_TICKS * extra;
        }

        private int left() {
            return to == null ? 0 : to.left;
        }
    }

    private static final class Way {
        private final Way before;
        private final Leg leg;
        private final int extra;
        private final int cost;
        private final Map<HopNode, List<HopNode>> grown = new IdentityHashMap<HopNode, List<HopNode>>();
        private HopNode node;

        private Way(Way before, Leg leg) {
            this.before = before;
            this.leg = leg;
            extra = before == null ? 0 : before.extra + leg.extra;
            cost = before == null ? 0 : before.cost + leg.cost();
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

        private Part(Stop from, List<HopNode> nodes, int stay, int air) {
            this(from, nodes, stay, air, 0, 0);
        }

        private Part(Stop from, List<HopNode> nodes, int stay, int air, int turns, int presses) {
            cost = nodes.get(0).tick - PLACE_TICKS * from.place + EXTRA_TICKS * from.extra + from.grown / FAIR;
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

        private boolean isWet() {
            HopNode at = first();
            while (at.tick > from.node.tick && at.flow == null) {
                at = at.before;
            }
            return at.flow != null;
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

    private static final class Line {
        private final HopLines lines;
        private final double before;
        private int[] shift;
        private LineDesk.Fit fit;
        private int next;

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
            next = (next + all - 1) % all;
            shift = to;
            fit = better;
        }
    }

    private final HopTree tree;
    private final HopScene scene;
    private final HopTail root;
    private final List<HopGoal> places;
    private final BooleanSupplier over;
    private final LineDesk desk = new LineDesk();
    private final PriorityQueue<Part> parts = new PriorityQueue<Part>(Comparator.comparingInt((Part part) -> part.cost));
    private final PriorityQueue<Way> ways = new PriorityQueue<Way>(Comparator.comparingInt((Way way) -> way.cost + way.leg.left()));
    private final Stop first;
    private final Map<Object, Stop> stops = new LinkedHashMap<Object, Stop>();
    private final ArrayDeque<HopNode> ends = new ArrayDeque<HopNode>();
    private final PriorityQueue<Varied> varied = new PriorityQueue<Varied>(Comparator.comparingDouble((Varied like) -> like.miss));
    private final Set<String> seen = new HashSet<String>();
    private final Set<Object> tried = new HashSet<Object>();
    private final PriorityQueue<Line> lines = new PriorityQueue<Line>(Comparator.comparingDouble((Line line) -> line.fit.miss));
    private long grown;

    private HopChain(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places, BooleanSupplier over) {
        this.places = places;
        this.over = over;
        HopGoal goal = places.get(places.size() - 1);
        tree = new HopTree(goal, from);
        scene = HopTail.scene(scenes, world, from, around(from, places));
        HopNode start = tree.root(scene);
        start.home = start;
        start.scene = scene;
        root = new HopTail(from, start.line(), goal, new ConcurrentHashMap<Long, Double>());
        first = stop(0, start, 0);
    }

    public static boolean lands(HopScenes scenes, FastWorld world, FastPlayer from, List<HopGoal> places, BooleanSupplier over, HopLine.Landed landed) {
        return new HopChain(scenes, world, from, places, over).lands(landed);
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

    private boolean lands(HopLine.Landed landed) {
        while (!parts.isEmpty() && grown < MOST_GROWN && !over.getAsBoolean()) {
            grows(parts.poll());
        }
        measures();
        Way start = new Way(null, null);
        start.node = first.node;
        goesOn(start, first);
        boolean fresh = true;
        boolean varies = false;
        while (!over.getAsBoolean()) {
            if (ends.isEmpty() && !ways.isEmpty()) {
                goes(ways.poll());
            } else if (!varied.isEmpty() && (varies || ends.isEmpty())) {
                varies = false;
                Varied like = varied.poll();
                begins(like.end, like.miss);
            } else if (!ends.isEmpty() && (fresh || lines.isEmpty())) {
                fresh = false;
                varies = true;
                begins(ends.poll(), Double.POSITIVE_INFINITY);
            } else if (!lines.isEmpty()) {
                fresh = true;
                Line line = lines.poll();
                if (line.fit.miss > -SPARE && closer(line)) {
                    lines.add(line);
                } else if (line.fit.miss < NEARLY && lands(line, landed)) {
                    return true;
                } else if (line.fit.miss < Math.min(WORTH, line.before - BETTER)) {
                    varies(start, line.lines.root.end().line(), line.fit.miss);
                }
            } else {
                return false;
            }
        }
        return false;
    }

    private Stop stop(int place, HopNode at, int extra) {
        Object high = at.flow == null ? (Object) at.y : (Object) Math.round(at.y / NEAR_Y);
        Object fast = at.flow == null ? (Object) at.vy : (Object) Math.round(at.vy / NEAR_VY);
        Object kind = Arrays.<Object>asList(place, at.kind, at.pad == null ? -1 : at.pad.id, high, fast, at.hits, at.slow, at.flow == null ? 0.0 : fastest(at), at.left == null ? -1 : at.left.id);
        Stop known = stops.get(kind);
        if (known != null || extra > MOST_EXTRA) {
            return known;
        }
        Stop out = new Stop(place, at.before == null ? at : anywhere(at), extra);
        stops.put(kind, out);
        parts.add(new Part(out, Collections.singletonList(out.node), 0, 0));
        return out;
    }

    private double fastest(HopNode at) {
        double most = FASTEST * HopTree.scale(tree.run);
        double fastest = Math.max(at.shade.fastest(0), at.shade.fastest(1));
        return at.flow == null ? most : Math.min(most, NEAR_SPEED * Math.ceil(fastest / NEAR_SPEED));
    }

    private HopNode anywhere(HopNode at) {
        double[] hull = HopRects.hull(at.flow != null ? at.over : at.into != null ? at.into : at.pad.rects());
        double[] ends = at.flow == null && at.ground && at.pad != null ? HopRects.hull(at.pad.rects()) : at.shade.box();
        double fastest = fastest(at);
        double past = fastest / PAST;
        double[] box = new double[4];
        for (int side = 0; side < 4; side++) {
            box[side] = (Double.isInfinite(hull[side]) ? ends[side] : hull[side]) + (side % 2 == 0 ? -past : past);
        }
        return at.copy(new HopShade(box, fastest));
    }

    private void measures() {
        for (boolean changed = true; changed; ) {
            changed = false;
            for (Stop stop : stops.values()) {
                for (Leg leg : stop.legs) {
                    int left = leg.cost() + leg.left();
                    changed |= left < stop.left;
                    stop.left = Math.min(stop.left, left);
                }
            }
        }
    }

    private void goesOn(Way way, Stop stop) {
        for (Leg leg : stop.legs) {
            if (leg.left() < NEVER && way.extra + leg.extra <= MOST_EXTRA && ways.size() < MOST_OPEN) {
                ways.add(new Way(way, leg));
            }
        }
    }

    private void goes(Way way) {
        HopNode from = way.before.node;
        HopNode[] line = way.leg.tail.end().line();
        boolean same = from.y == line[way.leg.from].y && from.vy == line[way.leg.from].vy;
        way.node = same ? way.leg.tail.after(from, way.leg.from) : again(way.before, line, way.leg.from, way.leg.to == null);
        if (way.node != null && way.leg.to != null) {
            if (way.node.flow == null || way.leg.to.reaches(way.node)) {
                goesOn(way, way.leg.to);
            }
        } else if (way.node != null && seen.add(text(way.node))) {
            ends.add(way.node);
        }
    }

    private HopNode again(Way from, HopNode[] line, int first, boolean ends) {
        HopNode at = from.node;
        int changes = 0;
        for (int i = first + 1; i < line.length && at != null; i++) {
            HopNode next = like(from, at, line[i]);
            if (next == null && changes < MOST_CHANGES && i + 1 < line.length && isLoose(line[i])) {
                next = like(from, at, line[i + 1]);
                i += next == null ? 0 : 1;
                changes++;
            }
            if (next == null && changes <= MOST_CHANGES && isLoose(line[i - 1])) {
                next = like(from, at, line[i - 1]);
                i--;
                changes++;
            }
            at = next;
        }
        if (at != null && ends) {
            HopNode last = at.copy(at.shade);
            last.into = last.into == null ? new double[][]{root.goal.box} : HopRects.meet(last.into, root.goal.box);
            last.ends = true;
            return last.into == null || root.goal.within(at) == null || !root.goal.ends(at) ? null : last;
        }
        return at;
    }

    private void varies(Way start, HopNode[] line, double miss) {
        for (int i = 1; i < line.length; i++) {
            boolean begins = line[i].kind == HopNode.Kind.SWIM && (line[i - 1].kind != line[i].kind || line[i - 1].rises != line[i].rises);
            for (int how = 0; how < 3 && begins; how++) {
                List<HopNode> next = new ArrayList<HopNode>(Arrays.asList(line));
                HopNode at = line[i].copy(line[i].shade);
                at.rises ^= how == 2;
                if (how == 1) {
                    next.remove(i);
                } else if (how == 0) {
                    next.add(i, at);
                } else {
                    next.set(i, at);
                }
                HopNode end = again(start, next.toArray(new HopNode[0]), 0, true);
                if (end != null && seen.add(text(end))) {
                    varied.add(new Varied(end, miss));
                }
            }
        }
    }

    private static String text(HopNode end) {
        StringBuilder out = new StringBuilder();
        for (HopNode at : end.line()) {
            out.append(at.kind.ordinal()).append(at.flow == null ? "" : at.rises ? "u" : "s").append(at.kind != HopNode.Kind.PRESS ? "" : at.side).append(' ');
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
        return out;
    }

    private static boolean isLoose(HopNode node) {
        return node.kind == HopNode.Kind.FLY || node.kind == HopNode.Kind.SWIM;
    }

    private static boolean isLike(HopNode a, HopNode b) {
        return a.kind == b.kind && a.jumps == b.jumps && a.rises == b.rises && a.side == b.side && a.ground == b.ground && a.caught == b.caught
                && (a.flow == null) == (b.flow == null) && (a.vy == HopWater.KICK) == (b.vy == HopWater.KICK) && a.pad == b.pad && a.rung == b.rung;
    }

    private void begins(HopNode end, double before) {
        HopTail tail = root.like(end);
        HopTail loose = tail.eased(EASED);
        Line line = new Line(new HopLines(loose == null ? tail : loose, null, MORE_GROUND, 1), before);
        if (line.lines.isQuick()) {
            line.fit = desk.fit(line.lines.shape, line.shift, null, null, FARTHEST, FIRST_STEPS);
            if (line.fit != null) {
                lines.add(line);
            }
        }
    }

    private boolean closer(Line line) {
        for (int i = 0; i < line.shift.length * SHIFTS.length && !over.getAsBoolean(); i++) {
            int[] to = line.shifted();
            LineDesk.Fit fit = desk.fit(line.lines.shape, to, line.fit, null, line.fit.miss, MORE_STEPS);
            if (fit != null && fit.miss < line.fit.miss - BETTER) {
                line.takes(to, fit);
                return true;
            }
        }
        return false;
    }

    private boolean lands(Line line, HopLine.Landed landed) {
        HopLines.Line exact = line.lines.exact(line.shift, line.fit, over);
        boolean[] out = {false};
        if (exact != null && exact.at.miss < LANDS && tried.add(Arrays.asList(exact.tail.end().tick, Math.round(exact.at.miss / SAME)))) {
            new HopPath(exact.tail.start, exact.tail.goal, () -> out[0] || over.getAsBoolean()).opens(exact.tail.end(), (keys, yaws, end) -> out[0] |= landed.take(keys, yaws, end));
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
                    Object kind = Arrays.<Object>asList(next.kind, next.side, next.y, next.vy, next.flow != null, next.pad == null ? -1 : next.pad.id, next.rung == null ? -1 : next.rung.id, next.jumps);
                    alike.computeIfAbsent(kind, key -> new LinkedHashMap<Object, HopNode>()).putIfAbsent(Arrays.hashCode(next.shade.box()), next);
                }
            });
        }
        grown += part.nodes.size();
        part.from.grown += part.nodes.size();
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
        if (at.ground && next.ground && next.kind == HopNode.Kind.LAND && next.pad == at.pad && next.y == at.y && next.vy <= 0.0) {
            if (part.stay < STAY) {
                opens(new Part(part.from, nodes, part.stay + 1, 0));
            }
            return;
        }
        if (at.ground && part.stay != 0 && part.stay != STAY) {
            return;
        }
        boolean last = place + 2 == places.size();
        boolean arrives = false;
        for (HopNode node : nodes) {
            if (isOn(node, place + 1)) {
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
        boolean enters = next.flow != null && (at.flow == null && at.kind != HopNode.Kind.START || next.kind == HopNode.Kind.PRESS);
        if (next.ground || enters) {
            if (!(arrives && last) && (arrives || enters || nodes.stream().anyMatch(node -> isOn(node, place)))) {
                boolean near = enters || at.ground || at.kind == HopNode.Kind.EDGE;
                int extra = arrives || next.kind == HopNode.Kind.PRESS && at.kind != HopNode.Kind.PRESS ? 0 : enters ? AGAIN : near ? 1 : 2;
                Stop to = stop(arrives ? place + 1 : place, next, part.from.extra + extra);
                if (to != null && (!part.isWet() && next.flow == null || part.from.waits(to, presses, next.tick))) {
                    part.from.legs.add(new Leg(root.like(next), part.from.node.tick, to, extra));
                }
            }
        } else if (next.flow != null) {
            int turns = part.turns + (at.flow != null && at.rises != next.rises ? 1 : 0);
            if (turns <= MOST_TURNS && part.air < MOST_AIR) {
                opens(new Part(part.from, nodes, 0, part.air + 1, turns, presses));
            }
        } else if (next.rung != null) {
            opens(new Part(part.from, nodes, 0, 0));
        } else if (part.air < MOST_AIR && (next.vy > 0.0 || next.y > Math.min(low(place), low(place + 1)) - LEVEL)) {
            opens(new Part(part.from, nodes, 0, part.air + 1, part.turns, presses));
        }
    }

    private void opens(Part part) {
        if (parts.size() < MOST_OPEN && (!part.isWet() || part.from.takes(part.first(), part.presses))) {
            parts.add(part);
        }
    }

    private void ends(Stop from, HopNode node) {
        HopNode last = node.copy(node.shade);
        last.into = last.into == null ? new double[][]{root.goal.box} : HopRects.meet(last.into, root.goal.box);
        last.ends = true;
        if (last.into != null) {
            from.legs.add(new Leg(root.like(last), from.node.tick, null, 0));
        }
    }

    private boolean isOn(HopNode node, int place) {
        return places.get(place).ends(node) && places.get(place).within(node) != null;
    }

    private boolean follows(HopNode at, HopNode next, Stop from) {
        int place = from.place;
        boolean near = next.rung != null && (isAt(next.rung, place) || isAt(next.rung, place + 1));
        switch (next.kind) {
            case FLY:
            case JUMP:
            case BUMP:
            case STEP:
            case EDGE:
            case SWIM:
                return !next.caught && next.rung == null;
            case PRESS:
                return next.flow == null ? from.node.flow != null && next.rung == null : next.vy == HopWater.KICK;
            case LAND:
                return !next.caught && (next.rung == null || near);
            case SLIDE:
            case CLIMB:
            case HANG:
                return !next.caught && near && (!next.stays() || order(next) >= order(at)) && (next.kind != HopNode.Kind.HANG || hangs(at) < MOST_HANGS);
            default:
                return false;
        }
    }

    private double low(int place) {
        HopGoal goal = places.get(place);
        return goal.swims ? goal.low() : goal.height;
    }

    private boolean isAt(HopRung rung, int place) {
        return places.get(place).climbs && HopRects.touch(rung.cell(), places.get(place).box);
    }

    private static int order(HopNode node) {
        return node.kind == HopNode.Kind.SLIDE ? 0 : node.kind == HopNode.Kind.CLIMB ? 1 : node.kind == HopNode.Kind.HANG ? 2 : -1;
    }

    private static int hangs(HopNode at) {
        int out = 0;
        for (HopNode node = at; node != null && node.kind == HopNode.Kind.HANG; node = node.before) {
            out++;
        }
        return out;
    }
}
