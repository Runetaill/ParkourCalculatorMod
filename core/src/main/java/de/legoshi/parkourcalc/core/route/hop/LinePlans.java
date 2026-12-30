package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

public final class LinePlans {

    static final double SLACK = 0.3;
    static final double HELD = 0.005;
    static final double NEARLY = 3.0e-3;
    static final double LANDS = 1.0e-5;

    private static final java.util.concurrent.atomic.AtomicInteger COUNT = new java.util.concurrent.atomic.AtomicInteger();

    static final class Leg {
        final HopTail tail;
        final Object from;
        final Object to;
        final int ticks;
        final int waits;
        final String name;
        final double[][] spots;
        final int nth = COUNT.incrementAndGet();
        double free = Double.NaN;
        private long mark;
        private final LineStays[] apart = new LineStays[LineFree.SPEEDS.length];
        private LineStays own;

        Leg(HopTail tail, Object from, Object to, FastPlayer[] part, String name) {
            this.tail = tail;
            spots = part == null ? null : Arrays.stream(part).map(p -> new double[]{p.posX, p.posZ}).toArray(double[][]::new);
            this.from = from;
            this.to = to;
            this.name = name;
            HopNode[] line = tail.end().line();
            ticks = line.length - 1;
            int still = 0;
            while (still + 2 < line.length && line[still].repeats(line[still + 1])) {
                still++;
            }
            waits = still;
        }

        int least() {
            return ticks - waits;
        }

        LineStays apart() {
            return apart(0);
        }

        synchronized LineStays apart(int slow) {
            if (apart[slow] == null) {
                HopTail alone = LineFree.tail(Collections.singletonList(this), LineFree.SPEEDS[slow]);
                apart[slow] = alone == null ? LineStays.NONE : new LineStays(alone);
            }
            return apart[slow];
        }

        synchronized LineStays own() {
            if (own == null) {
                own = new LineStays(tail);
            }
            return own;
        }

        long mark() {
            if (mark == 0L) {
                mark = HopTail.mark(tail.end());
            }
            return mark;
        }
    }

    final HopScenes scenes;
    final FastWorld world;
    final HopScene whole;
    final Map<Object, List<Leg>> legs = new ConcurrentHashMap<Object, List<Leg>>();
    final Map<String, Leg> marks = new HashMap<String, Leg>();

    public LinePlans(HopScenes scenes, FastWorld world, List<FastPlayer[]> all) {
        this.scenes = scenes;
        this.world = world;
        List<double[]> places = new ArrayList<double[]>();
        for (FastPlayer[] way : all) {
            for (FastPlayer p : way) {
                places.add(new double[]{p.posX, p.posY, p.posZ});
            }
        }
        whole = HopTail.apart(scenes, world, all.get(0)[0], places.toArray(new double[0][]));
    }

    HopPad pad(int id) {
        for (HopPad pad : whole.pads) {
            if (pad.id == id) {
                return pad;
            }
        }
        return null;
    }

    private final Map<Object, Object> cuts = new ConcurrentHashMap<Object, Object>();

    Leg cut(FastPlayer[] still, int from, int to) {
        FastPlayer a = still[from];
        FastPlayer b = still[to];
        Object mark = Arrays.<Object>asList(to - from, a.posX, a.posZ, a.motionX, a.motionZ, b.posX, b.posZ, b.motionX, b.motionZ);
        Object known = cuts.computeIfAbsent(mark, key -> {
            Leg leg = leg(Arrays.copyOfRange(still, from, to + 1), key(still, from), "");
            return leg == null ? "" : leg;
        });
        return known instanceof Leg ? (Leg) known : null;
    }

    static List<Integer> landings(FastPlayer[] s) {
        List<Integer> out = new ArrayList<Integer>();
        out.add(0);
        for (int i = 1; i < s.length; i++) {
            if (s[i].onGround && !s[i - 1].onGround) {
                out.add(i);
            }
        }
        return out;
    }

    Object key(FastPlayer[] s, int at) {
        return at > 0 && !s[at - 1].onGround ? key(s[at], s[at - 1]) : key(s[at]);
    }

    Object key(FastPlayer p) {
        return key(p, p);
    }

    private Object key(FastPlayer p, FastPlayer was) {
        HopPad best = null;
        double near = 0.5;
        double[] spot = {was.posX, was.posX, was.posZ, was.posZ};
        for (HopPad pad : whole.pads) {
            if (pad.height == p.posY) {
                for (double[] top : pad.tops) {
                    double gap = HopRects.gap(top, spot);
                    if (gap < near) {
                        near = gap;
                        best = pad;
                    }
                }
            }
        }
        return best == null ? null : key(best.id, p.collidedHorizontally, p.motionY);
    }

    static Object key(int pad, boolean hits, double up) {
        return Arrays.<Object>asList(pad, hits, up > 0.0 ? Math.round(up * 1.0e6) : 0L);
    }

    public static final class Goal {
        final HopGoal goal;

        public Goal(double x0, double x1, double z0, double z1, double y) {
            this(HopGoal.stand(x0, x1, z0, z1, y));
        }

        public Goal(HopGoal goal) {
            this.goal = goal;
        }

        boolean takes(FastPlayer p) {
            return p.onGround && p.posY == goal.height && p.posX >= goal.box[0] && p.posX <= goal.box[1] && p.posZ >= goal.box[2] && p.posZ <= goal.box[3];
        }
    }

    static final Object GOAL = "goal";
    Goal goal;

    static HopGoal pad(FastPlayer p) {
        return HopGoal.stand(p.posX - 3, p.posX + 3, p.posZ - 3, p.posZ + 3, p.posY);
    }

    Leg leg(FastPlayer[] part, Object first, String name) {
        part[0] = runs(part[0]);
        Object from = first;
        Object to = key(part, part.length - 1);
        why = "keys " + from + " " + to;
        if (from == null || to == null) {
            return null;
        }
        boolean goes = goal != null && goal.takes(part[part.length - 1]);
        to = goes ? GOAL : to;
        HopTail tail = HopTail.of(HopTail.scene(scenes, world, part), part, goes ? goal.goal : pad(part[part.length - 1]), () -> false);
        why = "stuck " + tail.stuck();
        return tail.works() ? new Leg(tail, from, to, part, name) : null;
    }

    static FastPlayer runs(FastPlayer p) {
        FastPlayer out = p.copy();
        out.jumpMovementFactor = p.onGround && !p.collidedHorizontally ? MovementRules.SPRINT_AIR_PUSH : p.jumpMovementFactor;
        return out;
    }

    String why = "";

    public int[] learns(FastPlayer[] played, String name) {
        FastPlayer[] s = ModelReplay.still(played);
        List<Integer> at = landings(s);
        int[] out = new int[2];
        for (int i = 1; i < at.size(); i++) {
            Leg leg = null;
            int to = i;
            for (; leg == null && to < Math.min(at.size(), i + 3); to++) {
                leg = leg(Arrays.copyOfRange(s, at.get(i - 1), at.get(to) + 1), key(s, at.get(i - 1)), name + at.get(i - 1));
            }
            out[leg == null ? 1 : 0]++;
            if (leg != null) {
                adds(leg);
            }
        }
        return out;
    }

    synchronized boolean adds(Leg leg) {
        String mark = leg.from + " " + leg.to + " " + leg.least() + " " + leg.tail.text().replaceAll("^S?L*", "") + sides(leg.tail);
        Leg old = marks.get(mark);
        if (old != null && old.ticks <= leg.ticks) {
            return false;
        }
        marks.put(mark, leg);
        List<Leg> all = legs.computeIfAbsent(leg.from, key -> new CopyOnWriteArrayList<Leg>());
        all.remove(old);
        all.add(leg);
        return true;
    }

    private static String sides(HopTail tail) {
        StringBuilder out = new StringBuilder();
        for (HopNode node : tail.end().line()) {
            out.append(node.side < 0 ? "" : node.side + "@" + Math.round(node.wall * 100) + " ");
        }
        return out.toString();
    }

    static final class Plan {
        final int from;
        final int to;
        final List<Leg> legs;
        final int ticks;

        Plan(int from, int to, List<Leg> legs, int ticks) {
            this.from = from;
            this.to = to;
            this.legs = legs;
            this.ticks = ticks;
        }
    }

    private static final class Path {
        final Path before;
        final Leg leg;
        final int cost;
        final int left;

        Path(Path before, Leg leg, int cost, int left) {
            this.before = before;
            this.leg = leg;
            this.cost = cost;
            this.left = left;
        }

        boolean visits(Object key) {
            for (Path at = this; at != null && at.leg != null; at = at.before) {
                if (at.leg.to.equals(key) || at.leg.from.equals(key)) {
                    return true;
                }
            }
            return false;
        }

        List<Leg> legs() {
            List<Leg> out = new ArrayList<Leg>();
            for (Path at = this; at.leg != null; at = at.before) {
                out.add(0, at.leg);
            }
            return out;
        }
    }

    List<List<Leg>> ways(Object from, Object to, int most, int count) {
        Map<Object, Integer> left = new HashMap<Object, Integer>();
        Map<Object, List<Leg>> into = new HashMap<Object, List<Leg>>();
        legs.values().forEach(all -> all.forEach(leg -> into.computeIfAbsent(leg.to, key -> new ArrayList<Leg>()).add(leg)));
        PriorityQueue<Object[]> near = new PriorityQueue<Object[]>(Comparator.comparingInt((Object[] one) -> (Integer) one[0]));
        near.add(new Object[]{0, to});
        while (!near.isEmpty()) {
            Object[] one = near.poll();
            if (left.containsKey(one[1]) || (Integer) one[0] > most) {
                continue;
            }
            left.put(one[1], (Integer) one[0]);
            for (Leg leg : into.getOrDefault(one[1], new ArrayList<Leg>())) {
                near.add(new Object[]{(Integer) one[0] + leg.ticks, leg.from});
            }
        }
        List<List<Leg>> out = new ArrayList<List<Leg>>();
        PriorityQueue<Path> open = new PriorityQueue<Path>(Comparator.comparingInt((Path path) -> path.cost + path.left));
        if (left.containsKey(from)) {
            open.add(new Path(null, null, 0, left.get(from)));
        }
        int looked = 0;
        while (!open.isEmpty() && out.size() < count && looked++ < 200_000) {
            Path path = open.poll();
            Object at = path.leg == null ? from : path.leg.to;
            if (path.leg != null && at.equals(to)) {
                out.add(path.legs());
                continue;
            }
            for (Leg leg : legs.getOrDefault(at, new ArrayList<Leg>())) {
                Integer rest = left.get(leg.to);
                if (rest != null && !path.visits(leg.to) && path.cost + leg.ticks + rest <= most) {
                    open.add(new Path(path, leg, path.cost + leg.ticks, rest));
                }
            }
        }
        return out;
    }

    public interface Taken {
        boolean take(int[] keys, float[] yaws, FastPlayer end);
    }

    static final class Try {
        final HopLines lines;
        final int most;
        int[] shift;
        LineDesk.Fit fit;
        int next;
        boolean stuck;
        final String name;

        Try(HopLines lines, int most, String name) {
            this.lines = lines;
            this.most = most;
            this.name = name;
            shift = new int[lines.landings.size()];
        }

        double miss() {
            return fit == null ? 9.0 : fit.miss;
        }
    }

    static HopTail begun(FastPlayer start, Leg leg) {
        HopNode[] line = leg.tail.end().line();
        double[] spot = {start.posX, start.posX, start.posZ, start.posZ};
        boolean stands = line[1].over == null || Arrays.stream(line[1].over).anyMatch(rect -> HopRects.gap(rect, spot) < 1.0e-6);
        return stands ? new HopTail(start, line, leg.tail.goal, new HashMap<Long, Double>()) : null;
    }

    static HopTail joined(HopTail head, List<HopTail> rest) {
        HopTail out = head == null ? null : head.eased(SLACK);
        for (HopTail next : rest) {
            out = out == null ? null : out.then(next);
        }
        return out;
    }

    static Try begins(LineDesk desk, HopTail loose, double[][] spots, int most, int steps, String name) {
        HopLines lines = new HopLines(loose, null, 0, 1, true);
        if (!lines.isQuick()) {
            return null;
        }
        Try out = new Try(lines, most, name);
        out.fit = desk.fit(lines.shape, out.shift, null, spots, 3.0, steps);
        return out.fit == null ? null : out;
    }

    static boolean closer(LineDesk desk, Try line, int steps, BooleanSupplier over) {
        int[] fewer = line.lines.shape.fewer;
        int excess = line.lines.shape.ticks(line.shift) - line.most;
        int[] best = null;
        LineDesk.Fit fit = null;
        double cap = excess > 0 ? 3.0 : line.miss();
        for (int less = 0; less < fewer.length && !over.getAsBoolean(); less++) {
            if (-line.shift[less] >= fewer[less]) {
                continue;
            }
            for (int more = excess > 0 ? -1 : 0; more < (excess > 0 ? 0 : fewer.length); more++) {
                if (more == less) {
                    continue;
                }
                int[] to = line.shift.clone();
                to[less]--;
                if (more >= 0) {
                    to[more]++;
                }
                LineDesk.Fit next = desk.fit(line.lines.shape, to, line.fit, null, fit == null ? cap : fit.miss, steps);
                if (next != null && (fit == null ? next.miss < cap : next.miss < fit.miss) && line.lines.shifted(to) != null) {
                    fit = next;
                    best = to;
                    if (excess <= 0 && next.miss < line.miss() - 1.0e-4) {
                        line.shift = best;
                        line.fit = fit;
                        return true;
                    }
                }
            }
        }
        if (best == null) {
            line.stuck = true;
            return false;
        }
        line.shift = best;
        line.fit = fit;
        return true;
    }

    static boolean lands(Try line, BooleanSupplier over, Taken taken) {
        HopLines.Line exact = line.lines.exact(line.shift, line.fit, over);
        boolean[] out = {false};
        if (exact != null && exact.at.miss < LANDS) {
            new HopPath(exact.tail.start, exact.tail.goal, () -> out[0] || over.getAsBoolean()).opens(exact.tail.end(), (keys, yaws, end) -> out[0] |= taken.take(Arrays.copyOf(keys, keys.length), Arrays.copyOf(yaws, yaws.length), end));
        }
        return out[0];
    }
}
