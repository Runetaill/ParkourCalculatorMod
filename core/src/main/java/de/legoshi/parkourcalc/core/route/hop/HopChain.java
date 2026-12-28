package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

public final class HopChain {

    private static final int STAY = 10;
    private static final int MOST_HANGS = 3;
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
    private static final int[] SHIFTS = {1, 4, -1, -3};

    private static final class Stop {
        private final int place;
        private final HopNode node;
        private final List<Leg> legs = new ArrayList<Leg>();
        private int left = NEVER;

        private Stop(int place, HopNode node) {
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

        private Part(Stop from, List<HopNode> nodes, int stay, int air) {
            this.from = from;
            this.nodes = nodes;
            this.stay = stay;
            this.air = air;
        }

        private HopNode first() {
            return nodes.get(0);
        }

        private int cost() {
            return first().tick - PLACE_TICKS * from.place;
        }
    }

    private static final class Line {
        private final HopLines lines;
        private int[] shift;
        private LineDesk.Fit fit;
        private int next;

        private Line(HopLines lines) {
            this.lines = lines;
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
    private final PriorityQueue<Part> parts = new PriorityQueue<Part>(Comparator.comparingInt(Part::cost));
    private final PriorityQueue<Way> ways = new PriorityQueue<Way>(Comparator.comparingInt((Way way) -> way.cost + way.leg.left()));
    private final Stop first;
    private final Map<Object, Stop> stops = new LinkedHashMap<Object, Stop>();
    private final ArrayDeque<HopNode> ends = new ArrayDeque<HopNode>();
    private final Set<String> seen = new HashSet<String>();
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
        first = stop(0, start);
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
        while (!over.getAsBoolean()) {
            if (ends.isEmpty() && !ways.isEmpty()) {
                goes(ways.poll());
            } else if (!ends.isEmpty() && (fresh || lines.isEmpty())) {
                fresh = false;
                begins(ends.poll());
            } else if (!lines.isEmpty()) {
                fresh = true;
                Line line = lines.poll();
                if (line.fit.miss > -SPARE && closer(line)) {
                    lines.add(line);
                } else if (line.fit.miss < NEARLY && lands(line, landed)) {
                    return true;
                }
            } else {
                return false;
            }
        }
        return false;
    }

    private Stop stop(int place, HopNode at) {
        Object kind = Arrays.<Object>asList(place, at.kind, at.pad == null ? -1 : at.pad.id, at.y, at.vy, at.hits, at.slow, at.left == null ? -1 : at.left.id);
        return stops.computeIfAbsent(kind, key -> {
            Stop out = new Stop(place, at.before == null ? at : anywhere(at));
            parts.add(new Part(out, Collections.singletonList(out.node), 0, 0));
            return out;
        });
    }

    private HopNode anywhere(HopNode at) {
        double[] hull = HopRects.hull(at.into != null ? at.into : at.pad.rects());
        double fastest = FASTEST * HopTree.scale(tree.run);
        double past = fastest / PAST;
        return at.copy(new HopShade(new double[]{hull[0] - past, hull[1] + past, hull[2] - past, hull[3] + past}, fastest));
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
        way.node = way.leg.tail.after(way.before.node, way.leg.from);
        if (way.node != null && way.leg.to != null) {
            goesOn(way, way.leg.to);
        } else if (way.node != null && seen.add(way.node.text())) {
            ends.add(way.node);
        }
    }

    private void begins(HopNode end) {
        HopTail tail = root.like(end);
        HopTail loose = tail.eased(EASED);
        Line line = new Line(new HopLines(loose == null ? tail : loose, null, MORE_GROUND, 1));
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
        if (exact != null && exact.at.miss < LANDS) {
            new HopPath(exact.tail.start, exact.tail.goal, () -> out[0] || over.getAsBoolean()).opens(exact.tail.end(), (keys, yaws, end) -> out[0] |= landed.take(keys, yaws, end));
        }
        return out[0];
    }

    private void grows(Part part) {
        HopNode at = part.first();
        Map<Object, Map<Object, HopNode>> alike = new LinkedHashMap<Object, Map<Object, HopNode>>();
        for (HopNode node : part.nodes) {
            tree.grow(node, scene, next -> {
                if (follows(at, next, part.from.place)) {
                    next.bumps = 0;
                    next.home = next.home();
                    Object kind = Arrays.<Object>asList(next.kind, next.y, next.pad == null ? -1 : next.pad.id, next.rung == null ? -1 : next.rung.id, next.jumps);
                    alike.computeIfAbsent(kind, key -> new LinkedHashMap<Object, HopNode>()).putIfAbsent(Arrays.hashCode(next.shade.box()), next);
                }
            });
        }
        grown += part.nodes.size();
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
        if (next.ground) {
            if (!(arrives && last) && (arrives || nodes.stream().anyMatch(node -> isOn(node, place)))) {
                boolean near = at.ground || at.kind == HopNode.Kind.EDGE;
                part.from.legs.add(new Leg(root.like(next), part.from.node.tick, stop(arrives ? place + 1 : place, next), arrives ? 0 : near ? 1 : 2));
            }
        } else if (next.rung != null) {
            opens(new Part(part.from, nodes, 0, 0));
        } else if (part.air < MOST_AIR && (next.vy > 0.0 || next.y > Math.min(places.get(place).height, places.get(place + 1).height) - LEVEL)) {
            opens(new Part(part.from, nodes, 0, part.air + 1));
        }
    }

    private void opens(Part part) {
        if (parts.size() < MOST_OPEN) {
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

    private boolean follows(HopNode at, HopNode next, int place) {
        boolean near = next.rung != null && (isAt(next.rung, place) || isAt(next.rung, place + 1));
        switch (next.kind) {
            case FLY:
            case JUMP:
            case BUMP:
            case STEP:
            case EDGE:
                return !next.caught && next.rung == null;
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
