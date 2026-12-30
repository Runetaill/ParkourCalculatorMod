package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class HopPath {

    private static final double SAME = 2.0e-5;
    private static final double GUIDED = 1.0e-5;
    private static final double MOST_ROOM = 0.02;
    private static final double ENOUGH = 0.0;
    private static final double WIDE_ENOUGH = 0.004;
    private static final double LEAST = 2.0e-7;
    private static final double NEARLY = -2.0e-3;
    private static final double ALMOST = -1.0e-2;
    private static final double EASED = 1.3;
    private static final double CORNER = Math.sqrt(2.0);
    private static final double[] KEPT = {0.3, 0.8};
    private static final double FINE = 1.0e-7;
    private static final double PRESSES = 0.02;
    private static final double TINY = 1.0e-9;
    private static final double TOUCH = 1.0e-7;
    private static final double OUTSIDE = 1.0e-6;
    private static final double QUICK = 0.005 + 1.0e-5;
    private static final double SLOW = 0.005 - 1.0e-5;
    private static final int CUTS = 8;
    private static final int FORKS = 12;
    private static final double NEAR = 3.0e-3;
    private static final double DEEP = 0.05;
    private static final double DUE = 1.0e-5;
    private static final double SURELY = 0.99;
    private static final int MOST_WAYS = 600;
    private static final int FEW_WAYS = 40;
    private static final double SLANT = 45.0;
    private static final int CLAMPS = 8;
    private static final int SETTLED = 2;
    private static final double LADDER = MovementRules.LADDER_SPEED;
    private static final int LANDINGS = 8;
    private static final int STEERS = 40;
    private static final int STEERED = 2;
    private static final int BACK = 24;
    private static final int LEAST_BACK = 3;
    private static final double[] LEAPS = {0.0, 0.29, -0.29, 0.58, -0.58, 0.87, -0.87, 1.16, -1.16, 1.5, -1.5, 1.9, -1.9, 2.5, -2.5};
    private static final double SLANTED = 0.1;
    private static final int MOST_FIXES = 60;
    private static final long MOST_LOOKED = 200L;
    private static final double FULL = 0.99;
    private static final double HALF = 0.5;
    private static final double ARC = Math.cos(0.15);
    private static final int CELLS = 2;
    private static final double CELL = 360.0 / 65536.0;

    private static final class Way {
        private final HopSides sides;
        private final double hope;
        private Way from;
        private double[] room;
        private HopProof why;
        private int waits;
        private boolean shut;
        private double bound = Double.POSITIVE_INFINITY;

        private Way(HopSides sides, double hope, Way from) {
            this(sides, hope);
            this.from = from;
        }

        private Way(HopSides sides, double hope) {
            this.sides = sides;
            this.hope = hope;
        }
    }

    private static final class Right {
        private final HopNode.Anchor anchor;
        private final int at;
        private final FastPlayer[] states;
        private int[] keys;
        private float[] yaws;
        private int ticks;

        private Right(HopNode.Anchor anchor, int at, int most) {
            this.anchor = anchor;
            this.at = at;
            states = new FastPlayer[most + 1];
        }
    }

    private static final class Hit {
        private final int tick;
        private final double[] rect;
        private final boolean here;

        private Hit(int tick, double[] rect, boolean here) {
            this.tick = tick;
            this.rect = rect;
            this.here = here;
        }
    }

    private static final int SPARE = 16;
    private static final List<List<Hit>> NO_HITS = Collections.emptyList();

    interface Landed {
        void at(int[] keys, float[] yaws, FastPlayer end);
    }

    private final HopNode.Anchor origin;
    private HopNode.Anchor anchor;
    private boolean fresh;
    private boolean looks;
    private FastPlayer join;
    boolean anchors;
    private final HopGoal goal;
    private final BooleanSupplier stopped;
    private HopDesk desk;
    private final int[] keys = new int[HopDesk.MOST];
    private final float[] yaws = new float[HopDesk.MOST];
    private final double[][] error = new double[2][HopDesk.MOST];
    private final double[][] fixed = new double[2][HopDesk.MOST];
    private final double[][] aimed = new double[2][HopDesk.MOST];
    private final boolean[] slants = new boolean[HopDesk.MOST];
    private final double[][] flowed = new double[HopDesk.MOST][];
    int first;
    private int most = MOST_WAYS;
    private int tries;
    private int forks;
    private boolean leans;
    private double room = KEPT[0];
    private HopSides kept;
    HopSides base;
    private Right right;
    double[][] guide;
    private int offset;
    private HopNode[] line;
    private int ticks;
    double miss;
    double margin;
    boolean told;
    private byte[] stills;
    private double nearly = NEARLY;
    private double almost = ALMOST;
    private boolean eased;
    boolean rough;
    private double closes = Double.NaN;
    private Closest closest;
    private long more;
    private long began;
    private boolean cutting;
    private HopProof why;
    long solves;
    long cap = Long.MAX_VALUE;
    long landings;

    HopPath(FastPlayer start, HopGoal goal, BooleanSupplier stopped) {
        this.origin = new HopNode.Anchor(start, new int[0], new float[0]);
        this.goal = goal;
        this.stopped = stopped;
    }

    void eases(double slack) {
        eased = true;
        nearly = -slack;
        almost = Math.min(ALMOST, -EASED * slack);
    }

    double[] weight() {
        return desk.weight();
    }

    double[][][] spots() {
        double[][][] out = new double[2][2][];
        for (int axis = 0; axis < 2; axis++) {
            out[0][axis] = Arrays.copyOf(desk.at[axis], ticks + 1);
            out[1][axis] = Arrays.copyOf(desk.speed[axis], ticks + 1);
        }
        return out;
    }

    boolean opens(HopNode end, Landed landed) {
        return opens(end, landed != null, landed);
    }

    static final class Closest {
        final double miss;
        final double[][][] spots;
        final double[] weight;

        private Closest(double miss, double[][][] spots, double[] weight) {
            this.miss = miss;
            this.spots = spots;
            this.weight = weight;
        }
    }

    Closest closest(HopNode end, double slack, double tighter, long more) {
        eases(slack);
        closest = null;
        closes = more > 0L ? tighter : 0.0;
        this.more = more;
        opens(end, null);
        closes = Double.NaN;
        return closest;
    }

    private boolean closes(PriorityQueue<Way> open) {
        closest = new Closest(-desk.margin, spots(), weight());
        if (closes == 0.0 || desk.margin > -DUE) {
            return false;
        }
        eases(closes * closest.miss);
        cap = solves - began + more;
        List<Way> rest = new ArrayList<Way>(open);
        open.clear();
        for (Way way : rest) {
            if (way.bound >= nearly) {
                open.add(way);
            }
        }
        return true;
    }

    static Supplier<double[][]> looking(FastPlayer start, HopGoal goal, HopNode end) {
        return () -> {
            HopPath path = new HopPath(start, goal, () -> false);
            path.fresh = path.looks = true;
            path.cap = MOST_LOOKED;
            double[][] places = path.opens(end, true, null) ? path.places() : null;
            return places == null || path.anchor == path.origin ? places : joined(path.anchor, start, end.line(), places);
        };
    }

    private static double[][] joined(HopNode.Anchor anchor, FastPlayer start, HopNode[] line, double[][] rest) {
        int past = anchor.keys.length;
        double[][] out = Arrays.copyOf(new double[0][], past + rest.length);
        FastPlayer p = start.copy();
        Movement189 movement = Movement189.on(line[0].scene.world);
        for (int i = 0; i < past; i++) {
            out[i] = new double[]{p.posX, p.posY, p.posZ};
            p.yaw = anchor.yaws[i];
            movement.world(line[i].scene.world);
            movement.tick(p, anchor.keys[i]);
        }
        System.arraycopy(rest, 0, out, past, rest.length);
        return out;
    }

    private double[][] places() {
        if (miss != 0.0) {
            return null;
        }
        double[][] out = new double[ticks + 1][];
        for (int i = 0; i <= ticks; i++) {
            out[i] = new double[]{desk.at[0][i], line[i].y, desk.at[1][i]};
        }
        return out;
    }

    boolean opens(HopNode end, boolean exact, Landed landed) {
        line = end.line();
        ticks = end.tick;
        HopNode root = end.root();
        anchor = root == null ? origin : root.anchor;
        if (root != null) {
            line = Arrays.copyOfRange(line, root.tick, line.length);
            ticks -= root.tick;
        }
        HopSides known = null;
        for (HopNode at = end.before; at != null && known == null && at != root; at = at.before) {
            known = at.sides;
        }
        return opens(end, known, exact, landed);
    }

    void joins(HopNode end, int from, int to, HopNode.Anchor by, FastPlayer[] old, Landed landed) {
        joins(end, from, to, by, old, old.length > 0, landed);
    }

    boolean joins(HopNode end, int from, int to, HopNode.Anchor by, FastPlayer[] old, boolean stands, Landed landed) {
        line = Arrays.copyOfRange(end.line(), from, to + 1);
        ticks = to - from;
        anchor = by;
        fresh = true;
        HopSides known = null;
        for (HopNode node = end; node != null; node = node.root()) {
            for (HopSides side = node.sides; side != null; side = side.before) {
                int at = side.tick - from + (node.root() == null ? 0 : node.root().tick);
                known = at < 1 || at > ticks ? known : new HopSides(known, at, side.side, side.limit);
            }
        }
        for (int i = 0; i < old.length; i++) {
            double[] spot = {old[i].posX, old[i].posX, old[i].posZ, old[i].posZ};
            for (int side = 0; side < 4; side++) {
                known = new HopSides(known, ticks - i, side, spot[side] + (side % 2 == 0 ? SAME : -SAME));
            }
        }
        anchors = stands;
        join = old.length > 0 ? old[0] : null;
        boolean out = opens(line[ticks], known, true, landed);
        anchors = false;
        return out;
    }

    private boolean opens(HopNode end, HopSides known, boolean exact, Landed landed) {
        miss = Double.POSITIVE_INFINITY;
        margin = Double.NEGATIVE_INFINITY;
        if (ticks > HopDesk.MOST) {
            return false;
        }
        desk = desk == null || desk.most < ticks ? new HopDesk(Math.min(HopDesk.MOST, ticks + SPARE)) : desk;
        desk.warm = 0;
        for (HopNode at = end.before; at != null && desk.warm == 0 && anchor == origin; at = at.before) {
            if (at.inputs != null) {
                desk.warm = at.tick;
                System.arraycopy(at.inputs, 0, desk.input[0], 0, at.tick);
                System.arraycopy(at.inputs, at.tick, desk.input[1], 0, at.tick);
            }
        }
        stills = anchor == origin && end.before != null && end.before.stills != null && end.before.stills.length == 2 * ticks ? end.before.stills : null;
        Arrays.fill(flowed, null);
        PriorityQueue<Way> open = new PriorityQueue<Way>(Comparator.comparingDouble((Way way) -> closest == null ? 0.0 : -way.bound).thenComparingDouble(way -> way.hope));
        open.add(new Way(known, 0.0));
        if (known != base && !told) {
            open.add(new Way(base, 1.0));
        }
        began = solves;
        boolean out = false;
        Set<Room> seen = new HashSet<Room>();
        List<double[]> dead = new ArrayList<double[]>();
        for (int ways = 0; !open.isEmpty() && !stopped.getAsBoolean(); ways++) {
            if (ways >= most || solves - began > cap) {
                if (!looks) {
                    end.vague = true;
                }
                return true;
            }
            Way way = open.poll();
            leans = false;
            if (isGone(way)) {
                ways--;
                continue;
            }
            double[] room = way.from == null ? start(way.sides) : tighter(way);
            way.room = room;
            HopProof learned = fresh ? null : proven(room);
            if (learned != null) {
                refuse(way, learned, false);
                ways--;
                continue;
            }
            dress(way.sides);
            HopProof tight = shut();
            if (tight != null) {
                refuse(way, tight, false);
                ways--;
                continue;
            }
            if (isInside(room, dead) || !seen.add(new Room(room))) {
                unknown(way);
                ways--;
                continue;
            }
            if (!solve()) {
                miss = Math.min(miss, -desk.margin);
                dead.add(room);
                HopProof by = fresh ? null : prove();
                if (by == null) {
                    unknown(way);
                } else {
                    refuse(way, by, true);
                }
                continue;
            }
            if (branched(way, open)) {
                continue;
            }
            if (!fresh && anchor == origin) {
                end.inputs = Arrays.copyOf(desk.input[0], 2 * ticks);
                System.arraycopy(desk.input[1], 0, end.inputs, ticks, ticks);
            }
            if (exact) {
                leans = true;
                if (!solve()) {
                    miss = Math.min(miss, -desk.margin);
                    dead.add(room);
                    unknown(way);
                    continue;
                }
                if (branched(way, open)) {
                    continue;
                }
            }
            miss = 0.0;
            margin = desk.margin;
            if (closes == closes) {
                end.sides = way.sides;
                if (!closes(open)) {
                    return true;
                }
                continue;
            }
            if (!fresh) {
                end.sides = way.sides;
            }
            if (landed == null) {
                return true;
            }
            out = true;
            if (lands(way.sides, landed)) {
                if (!fresh) {
                    end.sides = kept;
                }
                return true;
            }
        }
        return out;
    }

    HopSides kept() {
        return kept;
    }

    private boolean branched(Way way, PriorityQueue<Way> open) {
        List<List<Hit>> all = hits();
        int had = open.size();
        way.why = new HopProof(almost);
        if (!all.isEmpty()) {
            List<Hit> hits = deepest(all);
            split(way, forced(way, all, hits), hits, open);
            if (open.size() == had && hits.size() > 1) {
                way.why = new HopProof(almost);
                split(way, way.sides, hits.subList(0, 1), open);
            }
        } else if (!spread(way, open)) {
            return false;
        }
        way.waits = open.size() - had;
        if (way.waits == 0 && !way.why.open) {
            refuse(way, way.why, true);
        }
        return true;
    }

    private static boolean isGone(Way way) {
        for (Way at = way.from; at != null; at = at.from) {
            if (at.shut) {
                return true;
            }
        }
        return false;
    }

    private static void unknown(Way way) {
        if (way.from != null && way.from.why != null) {
            way.from.why.open = true;
        }
    }

    private void refuse(Way way, HopProof by, boolean isNew) {
        int n = ticks + 1;
        boolean keeps = isNew;
        while (true) {
            if (keeps && !fresh) {
                keep(by);
            }
            way.shut = true;
            Way up = way.from;
            if (up == null || up.shut) {
                return;
            }
            if (by.holds(up.room, n)) {
                keeps = false;
                way = up;
                continue;
            }
            for (int k = 0; k < by.count; k++) {
                if (up.room[by.side[k] * n + by.tick[k]] >= by.limit[k]) {
                    up.why.add(by.side[k], by.tick[k], by.limit[k]);
                }
            }
            up.why.needs(by.home, by.push);
            up.why.least = Math.max(up.why.least, by.least);
            if (--up.waits > 0 || up.why.open) {
                return;
            }
            way = up;
            by = up.why;
            keeps = true;
        }
    }

    private boolean isLaterStart(int i) {
        return i > 0 && line[i].anchor != null;
    }

    private void keep(HopProof by) {
        HopNode at = line[by.home];
        if (isLaterStart(by.home)) {
            return;
        }
        boolean kid = by.push < Double.POSITIVE_INFINITY;
        HopProof[] had = kid ? at.kids : at.proofs;
        HopProof[] out = had == null ? new HopProof[1] : Arrays.copyOf(had, had.length + 1);
        out[out.length - 1] = by;
        if (kid) {
            at.kids = out;
        } else {
            at.proofs = out;
        }
    }

    private HopProof proven(double[] room) {
        for (int i = ticks; i >= 0; i--) {
            if (isLaterStart(i)) {
                continue;
            }
            HopProof[] known = line[i].proofs;
            for (int k = known == null ? -1 : known.length - 1; k >= 0; k--) {
                if (known[k].least <= almost && known[k].holds(room, ticks + 1)) {
                    return known[k];
                }
            }
            known = i < ticks ? line[i].kids : null;
            for (int k = known == null ? -1 : known.length - 1; k >= 0; k--) {
                if (known[k].least <= almost && known[k].allows(line[i + 1]) && known[k].holds(room, ticks + 1)) {
                    return known[k];
                }
            }
        }
        return null;
    }

    private HopProof prove() {
        if (!desk.refuted) {
            return null;
        }
        for (int i = 0; i < ticks; i++) {
            if (line[i + 1].flow != null || branches(0, i) || branches(1, i)) {
                return null;
            }
        }
        double[][] proof = desk.proof(almost);
        if (proof == null) {
            return null;
        }
        HopProof out = new HopProof(almost);
        int last = (int) proof[0][0];
        boolean kid = last > 0 && last > desk.settled && line[last].side < 0;
        out.needs(kid ? last - 1 : last, kid ? line[last].push : Double.POSITIVE_INFINITY);
        for (int k = 1; k < proof.length; k++) {
            out.add((int) proof[k][0] + (proof[k][2] > 0.0 ? 0 : 2), (int) proof[k][1], proof[k][3]);
        }
        return out;
    }

    private boolean branches(int axis, int i) {
        return desk.drag[axis][i] != keeps(i) || desk.edge[axis][i] == desk.edge[axis][i];
    }

    boolean isBlamed(HopNode end, boolean exact) {
        most = exact ? MOST_WAYS : FEW_WAYS;
        boolean opens = opens(end, exact, null);
        most = MOST_WAYS;
        return !opens;
    }

    private double[] room() {
        int n = ticks + 1;
        double[] out = new double[4 * n];
        for (int axis = 0; axis < 2; axis++) {
            for (int i = 0; i < n; i++) {
                out[axis * n + i] = desk.low[axis][i];
                out[(axis + 2) * n + i] = -desk.high[axis][i];
            }
        }
        return out;
    }

    private double[] start(HopSides sides) {
        dress(sides);
        return room();
    }

    private double[] tighter(Way way) {
        int n = ticks + 1;
        double[] out = way.from.room.clone();
        for (HopSides at = way.sides; at != way.from.sides; at = at.before) {
            int axis = at.side / 2;
            if (at.tick > 0 && line[at.tick].side / 2 == axis && line[at.tick].side >= 0) {
                continue;
            }
            int k = (at.side % 2 == 0 ? axis + 2 : axis) * n + at.tick;
            out[k] = Math.max(out[k], at.side % 2 == 0 ? -at.limit : at.limit);
        }
        return out;
    }

    private static final class Room {
        private final double[] room;
        private final int hash;

        private Room(double[] room) {
            this.room = room;
            this.hash = Arrays.hashCode(room);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Room && Arrays.equals(room, ((Room) other).room);
        }
    }

    private HopProof shut() {
        for (int axis = 0; axis < 2; axis++) {
            for (int i = 1; i <= ticks; i++) {
                if (!pinned(axis, i - 1) && desk.high[axis][i] - desk.low[axis][i] < 2.0 * LEAST || eased && pinned(axis, i - 1) && Math.min(desk.high[axis][i] - desk.pin[axis][i - 1], desk.pin[axis][i - 1] - desk.low[axis][i]) < LEAST) {
                    HopProof out = new HopProof(Double.NEGATIVE_INFINITY);
                    out.needs(i, Double.POSITIVE_INFINITY);
                    out.add(axis, i, desk.low[axis][i]);
                    out.add(axis + 2, i, -desk.high[axis][i]);
                    return out;
                }
            }
        }
        return null;
    }

    private static boolean isInside(double[] room, List<double[]> others) {
        for (double[] other : others) {
            int i = 0;
            while (i < room.length && room[i] >= other[i]) {
                i++;
            }
            if (i == room.length) {
                return true;
            }
        }
        return false;
    }

    private void dress(HopSides sides) {
        desk.clear(ticks);
        desk.at[0][0] = anchor.player.posX;
        desk.at[1][0] = anchor.player.posZ;
        desk.speed[0][0] = cut(anchor.player.motionX) * (line[0].caught ? HopTree.WEB : 1.0);
        desk.speed[1][0] = cut(anchor.player.motionZ) * (line[0].caught ? HopTree.WEB : 1.0);
        for (int i = 0; i < ticks; i++) {
            HopNode next = line[i + 1];
            desk.push[i] = next.push;
            desk.more[0][i] = flow(0, i);
            desk.more[1][i] = flow(1, i);
            if (next.over != null) {
                within(i, HopRects.hull(next.over));
            }
            if (next.into != null) {
                within(i + 1, HopRects.hull(next.into));
            }
            desk.carry[i + 1] = next.carry;
            if (next.side >= 0) {
                int axis = next.side / 2;
                desk.pin[axis][i] = next.wall;
                desk.toward[axis][i] = next.side % 2 == 0 ? -1.0 : 1.0;
                if (next.shore != null) {
                    desk.nextLow[1 - axis][i + 1] = next.shore[0];
                    desk.nextHigh[1 - axis][i + 1] = next.shore[1];
                }
            }
        }
        for (HopSides at = sides; at != null; at = at.before) {
            int axis = at.side / 2;
            if (at.tick > 0 && desk.pin[axis][at.tick - 1] == desk.pin[axis][at.tick - 1]) {
                continue;
            }
            if (at.side % 2 == 0) {
                desk.high[axis][at.tick] = Math.min(desk.high[axis][at.tick], at.limit);
            } else {
                desk.low[axis][at.tick] = Math.max(desk.low[axis][at.tick], at.limit);
            }
        }
    }

    private double keeps(int i) {
        return line[i + 1].drag * (line[i + 1].caught ? HopTree.WEB : 1.0);
    }

    private static double cut(double v) {
        return Math.abs(v) < 0.005 ? 0.0 : v;
    }

    private void within(int i, double[] box) {
        desk.low[0][i] = Math.max(desk.low[0][i], box[0]);
        desk.high[0][i] = Math.min(desk.high[0][i], box[1]);
        desk.low[1][i] = Math.max(desk.low[1][i], box[2]);
        desk.high[1][i] = Math.min(desk.high[1][i], box[3]);
    }

    private boolean solve() {
        if (!leans) {
            return solve(false) || desk.margin > almost && cuts();
        }
        return solve(true) && isTrue() || desk.margin > almost && (forks() || cuts() && settle());
    }

    private boolean solve(boolean stops) {
        return stills != null && solve(stops, offset == 0 ? stills : Arrays.copyOfRange(stills, 2 * offset, stills.length)) || solve(stops, null);
    }

    private boolean solve(boolean stops, byte[] known) {
        for (int axis = 0; axis < 2; axis++) {
            for (int i = 0; i < ticks; i++) {
                desk.cap[axis][i] = Double.NaN;
                desk.edge[axis][i] = Double.NaN;
                desk.drag[axis][i] = keeps(i);
            }
        }
        for (int i = 0; known != null && i < 2 * ticks; i++) {
            int still = still(known, i % 2, i / 2);
            if (still != 0 && !pinned(i % 2, i / 2)) {
                desk.drag[i % 2][i / 2] = 0.0;
                desk.side[i % 2][i / 2] = -still;
                desk.edge[i % 2][i / 2] = still * SLOW / line[i / 2 + 1].drag;
            }
        }
        if (hangs()) {
            clamps(0.0);
        }
        for (int round = 0; round < CLAMPS; round++) {
            boolean solved = solveOnce(almost);
            boolean flows = round < CLAMPS - 1 && flows();
            boolean clamped = (solved || flows || desk.margin > -DEEP) && clamps();
            if (!solved && !flows) {
                if (!clamped || round == CLAMPS - 1) {
                    return false;
                }
                continue;
            }
            boolean stopped = stops && stops(round, known);
            if (!flows && !clamped && !stopped) {
                break;
            }
        }
        return desk.margin >= (leans ? LEAST : nearly);
    }

    private int still(byte[] known, int axis, int i) {
        return known == null ? 0 : known[2 * (offset + i) + axis];
    }

    private boolean forks() {
        solve(false);
        forks = FORKS;
        return desk.margin >= LEAST && fork();
    }

    private boolean settle() {
        forks = FORKS;
        return fork();
    }

    private boolean isTrue() {
        for (int i = 0; i < ticks - 1; i++) {
            for (int axis = 0; axis < 2; axis++) {
                double v = desk.speed[axis][i + 1];
                if (v != 0.0 && Math.abs(v) < SLOW + TINY && !pinned(axis, i)) {
                    return false;
                }
            }
        }
        return true;
    }

    private boolean fork() {
        for (int i = 0; i < ticks - 1; i++) {
            for (int axis = 0; axis < 2; axis++) {
                double v = desk.speed[axis][i + 1];
                if (v != 0.0 && Math.abs(v) < SLOW + TINY && !pinned(axis, i)) {
                    return fork(axis, i, Math.signum(v));
                }
            }
        }
        return true;
    }

    private boolean fork(int axis, int i, double way) {
        double drag = desk.drag[axis][i];
        double edge = desk.edge[axis][i];
        double side = desk.side[axis][i];
        double[][] cases = {{0.0, way * SLOW, -way}, {drag, way * QUICK, way}, {drag, -way * QUICK, -way}};
        for (double[] one : cases) {
            if (forks <= 0) {
                return false;
            }
            desk.drag[axis][i] = one[0];
            desk.edge[axis][i] = one[1] / line[i + 1].drag;
            desk.side[axis][i] = one[2];
            if (solveOnce(almost) && desk.margin >= LEAST && fork()) {
                return true;
            }
            forks--;
        }
        desk.drag[axis][i] = drag;
        desk.edge[axis][i] = edge;
        desk.side[axis][i] = side;
        return false;
    }

    private boolean cuts() {
        boolean exact = leans;
        leans = false;
        cutting = exact;
        boolean out = (!exact || solveOnce(almost)) && cuts(exact ? LEAST : nearly);
        cutting = false;
        leans = exact;
        return out && (!exact || solveOnce(almost));
    }

    private boolean cuts(double least) {
        boolean[][] kept = new boolean[2][ticks];
        for (int tries = 0; tries < CUTS; tries++) {
            double was = desk.margin;
            desk.bound();
            double all = 0.0;
            double most = 0.0;
            int axis = 0;
            int at = 0;
            for (int a = 0; a < 2; a++) {
                for (int i = 0; i < ticks - 1; i++) {
                    double v = desk.speed[a][i + 1];
                    if (Math.abs(v) >= 2.0 * SLOW || v == 0.0 || kept[a][i] || pinned(a, i) || desk.edge[a][i] == desk.edge[a][i]) {
                        continue;
                    }
                    double gain = -desk.worth[a][i + 1] * Math.signum(v) * Math.min(SLOW, Math.abs(v));
                    all += Math.abs(desk.worth[a][i + 1]) * SLOW;
                    if (gain > most) {
                        most = gain;
                        axis = a;
                        at = i;
                    }
                }
            }
            if (was + all < least) {
                return false;
            }
            kept[axis][at] = true;
            double side = -Math.signum(desk.speed[axis][at + 1]);
            desk.drag[axis][at] = 0.0;
            desk.side[axis][at] = side;
            desk.edge[axis][at] = -side * SLOW / line[at + 1].drag;
            boolean solved = solveOnce(almost);
            if (solved && desk.margin >= least) {
                return true;
            }
            if (!solved || desk.margin <= was) {
                desk.drag[axis][at] = keeps(at);
                desk.edge[axis][at] = Double.NaN;
                if (!solveOnce(almost)) {
                    return false;
                }
            }
        }
        return false;
    }

    private boolean hangs() {
        for (int i = 1; i <= ticks; i++) {
            if (line[i].clamps) {
                return true;
            }
        }
        return false;
    }

    private boolean clamps() {
        return clamps(1.0);
    }

    private boolean clamps(double steers) {
        boolean out = false;
        for (int axis = 0; axis < 2; axis++) {
            double speed = desk.speed[axis][0];
            for (int i = 0; i < ticks; i++) {
                double from = speed + desk.more[axis][i];
                double w = from + steers * desk.push[i] * desk.input[axis][i];
                boolean most = desk.edge[axis][i] == desk.edge[axis][i];
                boolean capped = desk.cap[axis][i] == desk.cap[axis][i];
                if (line[i + 1].clamps && !pinned(axis, i) && !capped && Math.abs(w) > LADDER - (most && leans ? NEAR : -TINY)) {
                    capped = most || Math.abs(from) - desk.push[i] > LADDER;
                    desk.cap[axis][i] = capped ? Math.signum(w) * LADDER : Double.NaN;
                    desk.edge[axis][i] = Math.signum(w) * LADDER;
                    desk.side[axis][i] = capped ? Math.signum(w) : -Math.signum(w);
                    out = true;
                }
                w = line[i + 1].clamps ? Math.max(-LADDER, Math.min(LADDER, w)) : w;
                speed = pinned(axis, i) ? 0.0 : w * desk.drag[axis][i];
            }
        }
        return out;
    }

    private boolean flows() {
        boolean out = false;
        for (int i = 0; i < ticks; i++) {
            if (line[i + 1].flow != null) {
                double[] next = line[i].scene.water.flow(desk.at[0][i], line[i].y, desk.at[1][i]);
                if (next[0] != flow(0, i) || next[2] != flow(1, i)) {
                    desk.more[0][i] += next[0] - flow(0, i);
                    desk.more[1][i] += next[2] - flow(1, i);
                    flowed[i] = next;
                    out = true;
                }
            }
        }
        return out;
    }

    private boolean stops(int round, byte[] known) {
        boolean out = false;
        for (int i = 0; i < ticks - 1; i++) {
            for (int axis = 0; axis < 2; axis++) {
                double was = desk.drag[axis][i];
                if (pinned(axis, i) || still(known, axis, i) != 0) {
                    continue;
                }
                double way = desk.at[axis][i + 1] - desk.at[axis][i];
                boolean slow = cut(way * line[i + 1].drag) == 0.0;
                boolean still = slow && (was == 0.0 || round < SETTLED);
                if (slow && !still && desk.edge[axis][i] != desk.edge[axis][i]) {
                    desk.side[axis][i] = way < 0.0 ? -1.0 : 1.0;
                    desk.edge[axis][i] = desk.side[axis][i] * QUICK / line[i + 1].drag;
                    out = true;
                }
                desk.drag[axis][i] = still ? 0.0 : keeps(i);
                out |= desk.drag[axis][i] != was;
            }
        }
        return out;
    }

    private boolean solveOnce(double least) {
        solves++;
        desk.refuted = false;
        for (int axis = 0; axis < 2; axis++) {
            if (desk.at[axis][0] < desk.low[axis][0] - TINY || desk.at[axis][0] > desk.high[axis][0] + TINY) {
                desk.margin = -DEEP;
                return false;
            }
            for (int i = 1; i <= ticks; i++) {
                if (desk.low[axis][i] > desk.high[axis][i]) {
                    desk.margin = -DEEP;
                    return false;
                }
            }
        }
        desk.fair = leans || eased && !rough || cutting ? Double.NaN : nearly;
        boolean wide = desk.widest(MOST_ROOM, leans ? WIDE_ENOUGH : ENOUGH, least);
        desk.warm = wide ? ticks : 0;
        if (!wide) {
            return false;
        }
        if (!leans) {
            return true;
        }
        double kept = desk.margin < 0.0 ? desk.margin - LEAST : desk.margin * room;
        for (int i = 0; i < ticks; i++) {
            double x = desk.at[0][ticks] - desk.at[0][0];
            double z = desk.at[1][ticks] - desk.at[1][0];
            double far = Math.max(TINY, Far.of(x, z));
            desk.aim[0][i] = x / far;
            desk.aim[1][i] = z / far;
        }
        desk.lean(kept, FINE);
        return true;
    }

    private List<List<Hit>> hits() {
        List<List<Hit>> all = NO_HITS;
        List<Hit> last = null;
        for (int i = first; i < ticks; i++) {
            HopNode next = line[i + 1];
            HopWalls walls = next.walls;
            if (walls == null) {
                walls = HopWalls.of(line[i], next);
                next.walls = walls;
            }
            Hit hit = walls.rects.length == 0 ? null : hit(i, walls);
            if (hit == null) {
                last = null;
                continue;
            }
            if (last == null || !Arrays.equals(hit.rect, last.get(0).rect)) {
                last = new ArrayList<Hit>();
                all = all.isEmpty() ? new ArrayList<List<Hit>>() : all;
                all.add(last);
            }
            last.add(hit);
        }
        return all;
    }

    private List<Hit> deepest(List<List<Hit>> all) {
        why = null;
        List<Hit> out = all.get(0);
        double most = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < all.size() && all.size() > 1; i++) {
            double least = Double.POSITIVE_INFINITY;
            for (int side = 0; side < 4; side++) {
                double far = 0.0;
                for (Hit hit : all.get(i)) {
                    double off = deep(hit, side);
                    far = far > off ? far : off;
                }
                least = far < least ? far : least;
            }
            if (least > most) {
                most = least;
                out = all.get(i);
            }
        }
        return out;
    }

    private HopSides forced(Way way, List<List<Hit>> all, List<Hit> but) {
        HopSides out = way.sides;
        for (List<Hit> hits : all) {
            for (int k = 0; k < hits.size() && hits != but; k++) {
                int only = only(hits.get(k));
                if (only >= 0) {
                    blames(way, hits.get(k));
                    out = past(out, hits, k, k + 1, only);
                }
            }
        }
        return out;
    }

    private int only(Hit hit) {
        why = null;
        int only = -1;
        for (int side = 0; side < 4; side++) {
            if (deep(hit, side) < Double.POSITIVE_INFINITY) {
                if (only >= 0) {
                    return -1;
                }
                only = side;
            }
        }
        return only;
    }

    private void blames(Way way, Hit hit) {
        needs(way, hit);
        for (int side = 0; side < 4; side++) {
            deep(hit, side);
        }
    }

    private void needs(Way way, Hit hit) {
        HopNode past = hit.here ? null : line[hit.tick + 1];
        way.why.needs(Math.min(ticks, hit.tick + 1), Double.POSITIVE_INFINITY);
        way.why.open |= past != null && (past.side >= 0 || past.kind == HopNode.Kind.EDGE);
        why = way.why;
    }

    private Hit hit(int i, HopWalls walls) {
        double under = Math.max(0.0, -desk.margin);
        for (int k = 0; k < walls.rects.length; k++) {
            double[] r = walls.rects[k];
            int kind = walls.kinds[k];
            double x = desk.at[0][kind == HopWalls.HERE ? i : i + 1];
            double z = desk.at[1][kind <= HopWalls.ACROSS ? i : i + 1];
            double least = (i == 0 && kind != HopWalls.WEB ? TOUCH : TINY) + (eased ? 0.0 : under);
            if (x > r[0] + least && x < r[1] - least && z > r[2] + least && z < r[3] - least && !(under > 0.0 && eased && isBeside(r, kind == HopWalls.HERE ? i : i + 1, kind <= HopWalls.ACROSS ? i : i + 1))) {
                return new Hit(kind == HopWalls.WEB ? i + 1 : i, r, kind == HopWalls.HERE || kind == HopWalls.WEB);
            }
        }
        return null;
    }

    private void offer(PriorityQueue<Way> open, Way way) {
        way.bound = way.from == null ? way.bound : Math.min(way.from.bound, desk.margin < 0.0 ? SURELY * desk.margin : Double.POSITIVE_INFINITY);
        for (HopSides side = guide == null ? null : way.sides; side != null; side = side.before) {
            double off = (guide[side.side / 2][side.tick] - side.limit) * (side.side % 2 == 0 ? 1.0 : -1.0);
            if (off > GUIDED && !(side.tick > 0 && pinned(side.side / 2, side.tick - 1))) {
                unknown(way);
                return;
            }
        }
        open.add(way);
    }

    private boolean isBeside(double[] rect, int i, int j) {
        return desk.high[0][i] <= rect[0] + TINY || desk.low[0][i] >= rect[1] - TINY || desk.high[1][j] <= rect[2] + TINY || desk.low[1][j] >= rect[3] - TINY;
    }

    private void split(Way way, HopSides sides, List<Hit> hits, PriorityQueue<Way> open) {
        int n = hits.size();
        needs(way, hits.get(0));
        way.why.needs(Math.min(ticks, hits.get(n - 1).tick + 1), Double.POSITIVE_INFINITY);
        way.why.open |= n > 1;
        double[][] first = new double[4][n + 1];
        double[][] rest = new double[4][n + 1];
        for (int side = 0; side < 4; side++) {
            for (int k = 0; k < n; k++) {
                first[side][k + 1] = first[side][k] + deep(hits.get(k), side);
            }
            for (int k = n - 1; k >= 0; k--) {
                rest[side][k] = rest[side][k + 1] + deep(hits.get(k), side);
            }
            if (rest[side][0] < Double.POSITIVE_INFINITY) {
                offer(open, new Way(past(sides, hits, 0, n, side), way.hope + rest[side][0], way));
            }
        }
        for (int a = 0; a < 4; a++) {
            for (int b = 0; b < 4; b++) {
                for (int k = 1; k < n && a / 2 != b / 2; k++) {
                    double sum = first[a][k] + rest[b][k];
                    if (sum < Double.POSITIVE_INFINITY) {
                        offer(open, new Way(past(past(sides, hits, 0, k, a), hits, k, n, b), way.hope + sum, way));
                    }
                }
            }
        }
    }

    private HopSides cheapest(HopSides sides, List<Hit> hits) {
        why = null;
        double best = Double.POSITIVE_INFINITY;
        HopSides out = null;
        for (int side = 0; side < 4; side++) {
            double sum = 0.0;
            for (Hit hit : hits) {
                sum += deep(hit, side);
            }
            if (sum < best) {
                best = sum;
                out = past(sides, hits, 0, hits.size(), side);
            }
        }
        return out;
    }

    private double deep(Hit hit, int side) {
        int axis = side / 2;
        int i = axis == 0 && !hit.here ? hit.tick + 1 : hit.tick;
        double limit = limit(hit.rect, side);
        double sign = side % 2 == 0 ? 1.0 : -1.0;
        double[] box = line[i].shade.box();
        double best = side % 2 == 0 ? box[axis * 2] : box[axis * 2 + 1];
        double other = side % 2 == 0 ? desk.low[axis][i] : desk.high[axis][i];
        if (sign * (best - limit) > TINY) {
            return Double.POSITIVE_INFINITY;
        }
        if (sign * (other - limit) > -LEAST) {
            if (why != null) {
                why.add(side % 2 == 0 ? axis : axis + 2, i, sign * other);
            }
            return Double.POSITIVE_INFINITY;
        }
        return Math.max(0.0, sign * (desk.at[axis][i] - limit));
    }

    private static double limit(double[] rect, int side) {
        return rect[side];
    }

    private HopSides past(HopSides out, List<Hit> hits, int from, int to, int side) {
        for (int k = from; k < to; k++) {
            Hit hit = hits.get(k);
            double limit = limit(hit.rect, side);
            if (hit.here || side / 2 == 1) {
                out = new HopSides(out, hit.tick, side, limit);
            }
            if (!hit.here) {
                out = new HopSides(out, hit.tick + 1, side, limit);
            }
        }
        return out;
    }

    private boolean spread(Way way, PriorityQueue<Way> open) {
        for (int i = 0; i < ticks; i++) {
            HopNode next = line[i + 1];
            if (spread(way, open, next.over, i, i + 1, isStepped(i)) || spread(way, open, next.into, i + 1, i + 1, false)) {
                return true;
            }
        }
        return false;
    }

    private boolean isStepped(int i) {
        HopNode node = line[i];
        return i > 0 && node.steps(line[i + 1]) && (node.over == null || stands(node.over, i - 1));
    }

    private boolean spread(Way way, PriorityQueue<Way> open, double[][] rects, int i, int near, boolean steps) {
        if (rects == null || rects.length < 2 || stands(rects, i) || steps && stands(rects, i + 1)) {
            return false;
        }
        if (way.why != null) {
            way.why.needs(near, Double.POSITIVE_INFINITY);
        }
        places(way, open, rects, i);
        if (steps) {
            places(way, open, rects, i + 1);
        }
        return true;
    }

    private void places(Way way, PriorityQueue<Way> open, double[][] rects, int i) {
        double[] at = {desk.at[0][i], desk.at[0][i], desk.at[1][i], desk.at[1][i]};
        double[] seen = line[i].shade.box();
        for (double[] r : rects) {
            if (HopRects.meet(r, seen) != null || i == 0) {
                HopSides sides = way.sides;
                for (int side = 0; side < 4; side++) {
                    sides = new HopSides(sides, i, side ^ 1, r[side]);
                }
                offer(open, new Way(sides, way.hope + HopRects.gap(r, at), way));
            }
        }
    }

    private boolean stands(double[][] rects, int i) {
        double out = TINY + (eased ? CORNER : 1.0) * Math.max(0.0, -desk.margin);
        double[] at = {desk.at[0][i], desk.at[0][i], desk.at[1][i], desk.at[1][i]};
        for (double[] r : rects) {
            if (HopRects.gap(r, at) <= out) {
                return true;
            }
        }
        return false;
    }

    private boolean lands(HopSides sides, Landed landed) {
        boolean out = false;
        right = null;
        for (int i = 0; i < KEPT.length && !out; i++) {
            room = KEPT[i];
            out = replays(sides, LANDINGS, landed);
        }
        out = out || steers(sides, landed) || walks(sides, landed);
        room = KEPT[0];
        return out;
    }

    private boolean steers(HopSides sides, Landed landed) {
        HopNode[] whole = line;
        int all = ticks;
        HopNode.Anchor from = anchor;
        List<Right> steps = new ArrayList<Right>();
        int back = BACK;
        int farthest = -1;
        boolean out = false;
        room = KEPT[1];
        for (int round = 0; round < STEERS && !out && !stopped.getAsBoolean(); round++) {
            if (right != null) {
                steps.add(right);
                int far = right.at + right.ticks;
                back = far <= farthest ? Math.max(LEAST_BACK, back / 2) : back;
                farthest = Math.max(farthest, far);
            } else if (steps.size() > 1) {
                steps.remove(steps.size() - 1);
                back *= 2;
            }
            Right best = steps.isEmpty() ? null : steps.get(steps.size() - 1);
            int cut = best == null ? 0 : best.ticks - back;
            if (cut <= 0) {
                break;
            }
            int past = best.anchor.keys.length;
            int[] allKeys = Arrays.copyOf(best.anchor.keys, past + cut);
            float[] allYaws = Arrays.copyOf(best.anchor.yaws, past + cut);
            System.arraycopy(best.keys, 0, allKeys, past, cut);
            System.arraycopy(best.yaws, 0, allYaws, past, cut);
            anchor = new HopNode.Anchor(best.states[cut], allKeys, allYaws);
            int later = best.at + cut - offset;
            offset += later;
            line = Arrays.copyOfRange(whole, offset, whole.length);
            ticks = all - offset;
            desk.warm = desk.warm > 0 && later >= 0 ? ticks : 0;
            for (int axis = 0; axis < 2 && desk.warm > 0; axis++) {
                System.arraycopy(desk.input[axis], later, desk.input[axis], 0, ticks);
            }
            HopSides left = later(sides, offset);
            Arrays.fill(flowed, null);
            right = null;
            out = replays(left, STEERED, landed);
        }
        offset = 0;
        line = whole;
        ticks = all;
        anchor = from;
        desk.warm = 0;
        kept = sides;
        return out;
    }

    private static HopSides later(HopSides sides, int by) {
        HopSides left = null;
        for (HopSides side = sides; side != null; side = side.before) {
            left = side.tick < by ? left : new HopSides(left, side.tick - by, side.side, side.limit);
        }
        return left;
    }

    private void forgets() {
        for (int axis = 0; axis < 2; axis++) {
            Arrays.fill(error[axis], 0, ticks, 0.0);
            Arrays.fill(fixed[axis], 0, ticks, Double.NaN);
            Arrays.fill(aimed[axis], 0, ticks, Double.NaN);
        }
        Arrays.fill(slants, false);
    }

    private boolean walks(HopSides sides, Landed landed) {
        HopNode[] whole = line;
        int all = ticks;
        HopNode.Anchor from = anchor;
        HopNode.Anchor now = from;
        HopSides left = sides;
        boolean out = false;
        room = KEPT[1];
        for (int at = 0; now != null && at < all && !out && settles(whole, at, now, left); at++) {
            write();
            HopSides ahead = later(kept, 1);
            int key = keys[0];
            float yaw = yaws[0];
            HopNode.Anchor best = null;
            double most = Double.NEGATIVE_INFINITY;
            for (int cell = -CELLS; cell <= CELLS && !out; cell++) {
                HopNode.Anchor next = ticked(now, whole[at], whole[at + 1], key, (float) (yaw + cell * CELL));
                if (next != null && at == all - 1) {
                    out = anchors ? joins(next.player) : goal.reached(next.player, whole[at].scene.world);
                    if (out) {
                        landed.at(next.keys, next.yaws, next.player);
                    }
                } else if (next != null && settles(whole, at + 1, next, ahead) && desk.margin > most) {
                    most = desk.margin;
                    best = next;
                    left = kept;
                }
            }
            now = best;
        }
        offset = 0;
        line = whole;
        ticks = all;
        anchor = from;
        kept = sides;
        return out;
    }

    private boolean settles(HopNode[] whole, int at, HopNode.Anchor by, HopSides sides) {
        anchor = by;
        offset = at;
        line = Arrays.copyOfRange(whole, at, whole.length);
        ticks = line.length - 1;
        desk.warm = 0;
        Arrays.fill(flowed, null);
        forgets();
        tries = 0;
        return settles(sides);
    }

    private static HopNode.Anchor ticked(HopNode.Anchor from, HopNode here, HopNode next, int key, float yaw) {
        FastPlayer p = from.player.copy();
        p.yaw = yaw;
        Movement189.on(here.scene.world).tick(p, key);
        if (Math.abs(p.posY - next.y) >= OUTSIDE || p.onGround != next.ground || p.collidedHorizontally && !next.hits) {
            return null;
        }
        int past = from.keys.length;
        int[] keys = Arrays.copyOf(from.keys, past + 1);
        float[] yaws = Arrays.copyOf(from.yaws, past + 1);
        keys[past] = key;
        yaws[past] = yaw;
        return new HopNode.Anchor(p, keys, yaws);
    }

    private boolean replays(HopSides sides, int rounds, Landed landed) {
        kept = sides;
        forgets();
        for (int round = 0; round < rounds && !stopped.getAsBoolean(); round++) {
            if (!settles()) {
                return false;
            }
            landings++;
            write();
            FastPlayer p = anchor.player.copy();
            Movement189 movement = Movement189.on(line[0].scene.world);
            boolean right = true;
            Right seen = new Right(anchor, offset, ticks);
            boolean missed = false;
            double x = p.posX;
            double z = p.posZ;
            double vx = desk.speed[0][0];
            double vz = desk.speed[1][0];
            for (int i = 0; i < ticks; i++) {
                p.yaw = yaws[i];
                movement.world(line[i].scene.world);
                movement.tick(p, keys[i]);
                right &= Math.abs(p.posY - line[i + 1].y) < OUTSIDE && p.onGround == line[i + 1].ground;
                boolean free = !p.collidedHorizontally || line[i + 1].hits;
                if (!right && !missed && line[i + 1].jumps && line[i + 1].hits && Math.abs(p.posY - line[i].y) < OUTSIDE) {
                    slides(i, x, z, vx, vz);
                }
                missed |= !right;
                if (right && (free || p.motionX != 0.0)) {
                    vx = learn(0, i, x, p.posX, vx);
                }
                if (right && (free || p.motionZ != 0.0)) {
                    vz = learn(1, i, z, p.posZ, vz);
                }
                right &= free;
                if (right) {
                    seen.ticks = i + 1;
                    seen.states[i + 1] = p.copy();
                }
                x = p.posX;
                z = p.posZ;
                if (anchors ? right && i == ticks - 1 && joins(p) : goal.reached(p, line[i].scene.world) && (!goal.climbs || goal.swims || i == ticks - 1)) {
                    int past = anchor.keys.length;
                    int[] allKeys = Arrays.copyOf(anchor.keys, past + i + 1);
                    float[] allYaws = Arrays.copyOf(anchor.yaws, past + i + 1);
                    System.arraycopy(keys, 0, allKeys, past, i + 1);
                    System.arraycopy(yaws, 0, allYaws, past, i + 1);
                    landed.at(allKeys, allYaws, p);
                    return true;
                }
            }
            if (this.right == null || this.right.ticks < seen.ticks) {
                seen.keys = Arrays.copyOf(keys, ticks);
                seen.yaws = Arrays.copyOf(yaws, ticks);
                this.right = seen;
            }
        }
        return false;
    }

    private boolean joins(FastPlayer p) {
        return join == null || Math.abs(p.posX - join.posX) + Math.abs(p.posZ - join.posZ) < 4.0 * SAME;
    }

    private void slides(int i, double x, double z, double vx, double vz) {
        for (int axis = 0; axis < 2; axis++) {
            if (!pinned(axis, i) || pinned(1 - axis, i)) {
                continue;
            }
            double toward = desk.toward[axis][i];
            double least = toward * (desk.pin[axis][i] - (axis == 0 ? x + vx : z + vz) - flow(axis, i) - error[axis][i]) / push(i);
            double into = Math.max(0.0, least + PRESSES);
            double along = Math.signum(input(1 - axis, i)) * Math.sqrt(Math.max(0.0, 1.0 - into * into));
            if (into < toward * input(axis, i) - PRESSES) {
                fixed[axis][i] = toward * into;
                fixed[1 - axis][i] = along;
            }
        }
    }

    private double learn(int axis, int i, double from, double to, double speed) {
        double way = to - from;
        if (pinned(axis, i)) {
            boolean far = Math.abs(to - desk.pin[axis][i]) > OUTSIDE;
            error[axis][i] = far ? way - speed - flow(axis, i) - push(i) * input(axis, i) : error[axis][i];
            return 0.0;
        }
        if (!line[i + 1].clamps || Math.abs(way) < LADDER - TINY) {
            error[axis][i] = way - speed - flow(axis, i) - push(i) * input(axis, i);
        }
        return way * desk.drag[axis][i];
    }

    private double[] slanted(int i) {
        double side = (line[i + 1].push - MovementRules.SPRINT_JUMP_PUSH) / HopTree.SCALE * Math.sqrt(0.5);
        return new double[]{MovementRules.SPRINT_JUMP_PUSH + side, side};
    }

    private double push(int i) {
        if (slants[i]) {
            return Far.of(slanted(i)[0], slanted(i)[1]);
        }
        boolean lags = i > 0 && isFixed(i - 1) && Far.of(fixed[0][i - 1], fixed[1][i - 1]) < FULL && !line[i].ground;
        return lags ? Math.min(line[i + 1].push, MovementRules.AIR_PUSH) : line[i + 1].push;
    }

    private double flow(int axis, int i) {
        return line[i + 1].flow == null ? 0.0 : flowed[i] == null ? line[i + 1].flow[2 * axis] : flowed[i][2 * axis];
    }

    private double input(int axis, int i) {
        return isFixed(i) ? fixed[axis][i] : desk.input[axis][i];
    }

    private boolean isAimed(int i) {
        return aimed[0][i] == aimed[0][i];
    }

    private boolean isFixed(int i) {
        return fixed[0][i] == fixed[0][i];
    }

    private boolean pinned(int axis, int i) {
        return desk.pin[axis][i] == desk.pin[axis][i];
    }

    private boolean settles() {
        tries = 0;
        return settles(kept);
    }

    private boolean settles(HopSides sides) {
        boolean settled = false;
        while (tries++ < MOST_FIXES && !stopped.getAsBoolean()) {
            dress(sides);
            for (int i = 0; i < ticks; i++) {
                desk.push[i] = push(i);
                for (int axis = 0; axis < 2; axis++) {
                    desk.more[axis][i] = flow(axis, i) + error[axis][i] + (isFixed(i) ? desk.push[i] * fixed[axis][i] : 0.0);
                }
                desk.push[i] = isFixed(i) ? 0.0 : desk.push[i];
                if (isAimed(i)) {
                    desk.chord[0][i] = aimed[0][i];
                    desk.chord[1][i] = aimed[1][i];
                    desk.far[i] = ARC;
                }
            }
            if (!solve()) {
                return false;
            }
            List<List<Hit>> hits = hits();
            PriorityQueue<Way> parts = new PriorityQueue<Way>(Comparator.comparingDouble((Way way) -> way.hope));
            if (hits.isEmpty() && !spread(new Way(sides, 0.0), parts)) {
                settled = true;
                break;
            }
            sides = hits.isEmpty() ? parts.isEmpty() ? null : parts.poll().sides : cheapest(sides, hits.get(0));
            if (sides == null) {
                return false;
            }
        }
        if (!settled) {
            return false;
        }
        int i = loose();
        if (i < 0) {
            kept = sides;
            return true;
        }
        for (double[] way : ways(i)) {
            boolean arc = !pinned(0, i) && !pinned(1, i) && Far.of(way[0], way[1]) > FULL;
            for (int axis = 0; axis < 2; axis++) {
                fixed[axis][i] = arc ? Double.NaN : way[axis];
                aimed[axis][i] = arc ? way[axis] : Double.NaN;
            }
            if (settles(sides)) {
                return true;
            }
            slants[i] = arc && line[i + 1].jumps && line[i + 1].push > line[i + 1].calm && desk.margin > -SLANTED;
            if (slants[i] && settles(sides)) {
                return true;
            }
            slants[i] = false;
        }
        for (int axis = 0; axis < 2; axis++) {
            fixed[axis][i] = Double.NaN;
            aimed[axis][i] = Double.NaN;
        }
        return false;
    }

    private int loose() {
        int first = -1;
        for (int i = 0; i < ticks; i++) {
            if (!isFixed(i) && !isAimed(i) && Far.of(desk.input[0][i], desk.input[1][i]) < FULL) {
                if (line[i + 1].jumps) {
                    return i;
                }
                first = first < 0 ? i : first;
            }
        }
        return first;
    }

    private double[][] ways(int i) {
        double x = desk.input[0][i];
        double z = desk.input[1][i];
        for (int axis = 0; axis < 2; axis++) {
            if (pinned(axis, i)) {
                double along = axis == 0 ? z : x;
                double into = desk.toward[axis][i] * Math.sqrt(Math.max(0.0, 1.0 - along * along));
                return new double[][]{axis == 0 ? new double[]{into, along} : new double[]{along, into}};
            }
        }
        double far = Math.min(1.0, Far.of(x, z));
        double middle = StrictMath.atan2(z, x);
        double side = i == 0 || x * input(1, i - 1) - z * input(0, i - 1) > 0.0 ? 1.0 : -1.0;
        List<double[]> out = new ArrayList<double[]>();
        HopNode next = line[i + 1];
        if (!next.jumps) {
            turned(out, middle, side, far, 1.0);
            out.add(far < HALF ? 0 : out.size(), new double[2]);
        } else {
            double calm = next.calm / next.push;
            if (far < calm) {
                turned(out, middle, side, far / calm, calm);
            }
            out.add(far < calm * HALF ? 0 : out.size(), new double[2]);
            for (double turn : LEAPS) {
                out.add(new double[]{Math.cos(middle + side * turn), Math.sin(middle + side * turn)});
            }
        }
        return out.toArray(new double[0][]);
    }

    private static void turned(List<double[]> out, double middle, double side, double part, double push) {
        for (double turn : new double[]{Math.acos(part), -Math.acos(part)}) {
            out.add(new double[]{push * Math.cos(middle + side * turn), push * Math.sin(middle + side * turn)});
        }
    }

    private void write() {
        double before = anchor.player.yaw;
        for (int i = 0; i < ticks; i++) {
            double far = Far.of(input(0, i), input(1, i));
            boolean jumps = line[i + 1].jumps;
            boolean calm = jumps && isFixed(i) && far < FULL;
            double yaw = far == 0.0 ? before : Math.toDegrees(StrictMath.atan2(-input(0, i), input(1, i))) + (calm ? SLANT - 180.0 : slants[i] ? Math.toDegrees(StrictMath.atan2(slanted(i)[1], slanted(i)[0])) : jumps ? 0.0 : SLANT);
            yaw = before + Math.IEEEremainder(yaw - before, 360.0);
            yaws[i] = (float) yaw;
            before = yaw;
            keys[i] = FastMovement.SPRINT | (jumps ? FastMovement.JUMP : 0)
                    | (far == 0.0 ? 0 : calm ? FastMovement.S | FastMovement.D : jumps && !slants[i] ? FastMovement.W : FastMovement.W | FastMovement.A)
                    | (line[i + 1].holds ? FastMovement.SNEAK : 0) | (line[i + 1].rises ? FastMovement.JUMP : 0);
        }
    }
}
