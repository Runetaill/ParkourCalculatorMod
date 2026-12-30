package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;

final class WildTops {

    static final double NEAR = 1.2;
    static final int AXES = 4;
    private static final double SAME = 1.0e-6;
    private static final double INSIDE = 1.0e-5;
    private static final double LEAP = 4.5;
    private static final double HIGHEST = 1.6;
    private static final int MOST_AIMS = 128;
    private static final int BESIDE = 3;
    private static final int MISSES = 6;
    private static final int LOOKS = 8;
    private static final double REACH = 6.0;
    private static final double UP = 1.3;
    private static final double DOWN = 4.0;

    static final class Miss {
        final WildArrival from;
        int[] keys;
        float[] yaws;
        double off;
        int tries;

        Miss(WildArrival from, int[] keys, float[] yaws, double off) {
            this.from = from;
            this.keys = keys;
            this.yaws = yaws;
            this.off = off;
        }

        int ends() {
            return from.tick + keys.length;
        }
    }

    static class Top {
        private static final Miss[] NONE = {};
        final double height;
        final double[] rect;
        private double[] stands;
        final boolean goal;
        volatile Miss[] misses = NONE;
        int index;
        volatile double worst = NEAR;
        volatile boolean reached;
        private volatile Top[] above;
        private volatile Rise rise;
        WildWeb[] webs = {};
        int visits;

        Top(double height, double[] rect, boolean goal) {
            this.height = height;
            this.rect = rect;
            this.stands = rect;
            this.goal = goal;
        }

        double off(double x, double z) {
            return Far.of(Math.max(0.0, Math.max(stands[0] - x, x - stands[1])), Math.max(0.0, Math.max(stands[2] - z, z - stands[3])));
        }

        double off(double x, double z, FastPlayer p) {
            return off(x, z) + (goal ? off(p.posX, p.posZ) : 0.0);
        }

        double misses(double[] at, double[] off, double x, double z, FastPlayer p, FastPlayer free) {
            boolean over = off(x, z) > 0.0;
            off[0] = over || goal ? outside(over ? x : p.posX, stands[0], stands[1]) : 0.0;
            off[1] = over || goal ? outside(over ? z : p.posZ, stands[2], stands[3]) : 0.0;
            off[2] = off[3] = 0.0;
            System.arraycopy(off, 0, at, 0, AXES);
            return off(x, z, p);
        }

        static double outside(double at, double low, double high) {
            return at < low ? at - low - INSIDE : at > high ? at - high + INSIDE : 0.0;
        }

        boolean crossed(double y, FastPlayer p) {
            return p.posY < y && y >= height && p.posY <= height;
        }

        boolean holds(FastPlayer p) {
            return p.onGround && Math.abs(p.posY - height) < SAME && off(p.posX, p.posZ) == 0.0;
        }
    }

    private static final class Rise {
        private final int seen;
        private final double height;

        private Rise(int seen, double height) {
            this.seen = seen;
            this.height = height;
        }
    }

    static final class Cell {
        private static final Cell NONE = new Cell(new Top[0]);

        final Top[] tops;
        private volatile Top[][] bands;

        private Cell(Top[] tops) {
            this.tops = tops;
        }

        private Cell with(Top top) {
            Cell out = new Cell(Arrays.copyOf(tops, tops.length + 1));
            out.tops[tops.length] = top;
            return out;
        }

        private Top[] between(double low, double high, int floor, int count) {
            int band = WildPlace.floor(low) - floor;
            if (tops.length == 0 || high - low > 1.0 || band < 0 || band >= count) {
                return tops;
            }
            Top[][] all = bands;
            if (all == null) {
                all = new Top[count][];
                for (int i = 0; i < count; i++) {
                    double from = floor + i;
                    all[i] = Arrays.stream(tops).filter(top -> top.height >= from && top.height <= from + 2.0).toArray(Top[]::new);
                }
                bands = all;
            }
            return all[band];
        }
    }

    private final int[] low;
    private final int wide;
    private final int deep;
    private final int tall;
    private final Cell[] cells;
    private final List<Top> all = new ArrayList<Top>();
    volatile WildAim[] aims = {};
    private final double springs;
    private final boolean knows;
    private volatile int reached;
    final List<Top> near = new ArrayList<Top>();

    WildTops(FastWorld[] timed, AABB goal, int[] low, int[] high, double springs, boolean knows) {
        this.knows = knows;
        FastWorld[] worlds = timed.length == 1 ? timed : new FastWorld[]{timed[0], timed[timed.length - 1]};
        this.springs = springs;
        this.low = low;
        this.wide = high[0] - low[0] + 1;
        this.deep = high[2] - low[2] + 1;
        this.tall = high[1] - low[1] + 1;
        this.cells = new Cell[wide * deep];
        Arrays.fill(cells, Cell.NONE);
        boolean stands = false;
        List<int[]> webs = new ArrayList<int[]>();
        for (int x = low[0]; x <= high[0]; x++) {
            for (int z = low[2]; z <= high[2]; z++) {
                for (int y = low[1]; y <= high[1]; y++) {
                    if (!knows && worlds[0].at(x, y, z).has(BlockKind.WEB)) {
                        webs.add(new int[]{x, y, z});
                    }
                    for (int i = 0; i < worlds.length; i++) {
                        BlockKind kind = worlds[i].at(x, y, z);
                        for (int box = 0; box < kind.boxCount && (i == 0 || !kind.equals(worlds[0].at(x, y, z))); box++) {
                            stands |= top(worlds[i], kind.boxes, box * 6, x, y, z, goal);
                        }
                    }
                }
            }
        }
        if (!stands) {
            add(new Top((goal.min.y + goal.max.y) / 2.0, new double[]{goal.min.x, goal.max.x, goal.min.z, goal.max.z}, true));
        }
        webs.forEach(web -> webs(worlds[0], web));
        if (!knows) {
            FastWorld[] different = Arrays.stream(timed).distinct().toArray(FastWorld[]::new);
            all.forEach(top -> stands(different, top));
        }
    }

    private boolean top(FastWorld world, double[] box, int at, int x, int y, int z, AABB goal) {
        double height = y + box[at + 4];
        int over = (int) Math.floor(height + 0.01);
        if (over > y && covers(world.at(x, over, z))) {
            return false;
        }
        double wider = MovementRules.HALF_WIDTH;
        double[] rect = {x + box[at] - wider, x + box[at + 3] + wider, z + box[at + 2] - wider, z + box[at + 5] + wider};
        double[] on = {Math.max(rect[0], goal.min.x), Math.min(rect[1], goal.max.x), Math.max(rect[2], goal.min.z), Math.min(rect[3], goal.max.z)};
        boolean ends = height > goal.min.y - 0.01 && height < goal.max.y + 0.01 && on[0] <= on[1] && on[2] <= on[3];
        if (ends || !knows) {
            add(new Top(height, ends ? on : rect, ends));
        }
        return ends;
    }

    private static void stands(FastWorld[] worlds, Top top) {
        List<double[]> free = free(worlds, top);
        if (free.isEmpty()) {
            top.reached = !top.goal;
            return;
        }
        double[] hull = HopRects.hull(free.toArray(new double[0][]));
        for (int side = 0; side < hull.length; side += 2) {
            hull[side] = Math.max(top.rect[side], hull[side] - INSIDE);
            hull[side + 1] = Math.min(top.rect[side + 1], hull[side + 1] + INSIDE);
        }
        top.stands = hull;
    }

    private void webs(FastWorld world, int[] web) {
        for (Top top : around(web[0] + 0.5, web[2] + 0.5)) {
            if (top.webs.length == 0 && web[1] + 1.0 > top.height && web[1] < top.height + MovementRules.HEIGHT && apart(top.rect, WildWeb.around(web[0], web[2])) == 0.0) {
                top.webs = WildWeb.all(top, free(new FastWorld[]{world}, top).toArray(new double[0][]), world);
            }
        }
    }

    private static List<double[]> free(FastWorld[] worlds, Top top) {
        List<double[]> out = new ArrayList<double[]>(Collections.singletonList(top.rect));
        double wide = MovementRules.HALF_WIDTH;
        for (int x = (int) Math.floor(top.rect[0] - wide); x <= Math.floor(top.rect[1] + wide); x++) {
            for (int z = (int) Math.floor(top.rect[2] - wide); z <= Math.floor(top.rect[3] + wide); z++) {
                for (int y = (int) Math.floor(top.height) - 1; y <= Math.floor(top.height + MovementRules.HEIGHT); y++) {
                    BlockKind kind = worlds[0].at(x, y, z);
                    boolean stays = true;
                    for (int i = 1; stays && i < worlds.length; i++) {
                        stays = kind.equals(worlds[i].at(x, y, z));
                    }
                    for (int box = 0; stays && box < kind.boxCount; box++) {
                        if (y + kind.boxes[box * 6 + 4] > top.height + SAME && y + kind.boxes[box * 6 + 1] < top.height + MovementRules.HEIGHT - SAME && HopRects.touch(kind.grown(box, x, z), top.rect)) {
                            out = HopRects.without(out, kind.grown(box, x, z));
                        }
                    }
                }
            }
        }
        return out;
    }

    private static boolean covers(BlockKind kind) {
        double[] b = kind.boxes;
        return kind.boxCount > 0 && b[1] < 0.5 && b[0] == 0.0 && b[2] == 0.0 && b[3] == 1.0 && b[5] == 1.0;
    }

    private void add(Top top) {
        top.index = all.size();
        all.add(top);
        for (int x = Math.max(0, (int) Math.floor(top.rect[0] - NEAR) - low[0]); x <= Math.min(wide - 1, (int) Math.floor(top.rect[1] + NEAR) - low[0]); x++) {
            for (int z = Math.max(0, (int) Math.floor(top.rect[2] - NEAR) - low[2]); z <= Math.min(deep - 1, (int) Math.floor(top.rect[3] + NEAR) - low[2]); z++) {
                cells[x * deep + z] = cells[x * deep + z].with(top);
            }
        }
    }

    Top[] around(double x, double z) {
        return cell(x, z).tops;
    }

    Top[] between(double x, double z, double from, double to) {
        return cell(x, z).between(from, to, low[1], tall);
    }

    private Cell cell(double x, double z) {
        int i = WildPlace.floor(x) - low[0];
        int k = WildPlace.floor(z) - low[2];
        return i < 0 || k < 0 || i >= wide || k >= deep ? Cell.NONE : cells[i * deep + k];
    }

    Top within(FastPlayer p, SplittableRandom random) {
        for (int i = 0; i < LOOKS; i++) {
            double way = random.nextDouble() * Math.PI * 2.0;
            double far = REACH * Math.sqrt(random.nextDouble());
            Top[] all = around(p.posX + far * StrictMath.cos(way), p.posZ + far * StrictMath.sin(way));
            Top top = all.length == 0 ? null : all[random.nextInt(all.length)];
            if (top != null && !top.reached && top.height < p.posY + UP && top.height > p.posY - DOWN) {
                return top;
            }
        }
        return null;
    }

    boolean lifts(Top floor, double to) {
        if (knows) {
            return false;
        }
        Rise rise = floor.rise;
        int now = reached;
        if (rise == null || rise.seen != now) {
            double least = Double.POSITIVE_INFINITY;
            for (Top top : above(floor)) {
                least = top.reached ? least : Math.min(least, top.height);
            }
            floor.rise = rise = new Rise(now, least);
        }
        return rise.height <= to + springs;
    }

    double liftsBelow(Top floor, double to) {
        double most = Double.NEGATIVE_INFINITY;
        for (Top top : above(floor)) {
            most = !top.reached && top.height <= to + springs ? Math.max(most, top.height) : most;
        }
        return most;
    }

    boolean lifts(double from, double most) {
        return most > from + springs;
    }

    Top lifted(Top floor, double from, double to) {
        for (Top top : knows ? new Top[0] : above(floor)) {
            if (!top.reached && top.height > from + springs && top.height <= to + springs) {
                return top;
            }
        }
        return null;
    }

    private Top[] above(Top floor) {
        Top[] above = floor.above;
        if (above == null) {
            floor.above = above = all.stream().filter(top -> top.height > floor.height + springs && top.height <= floor.height + springs + HIGHEST && apart(top.rect, floor.rect) < LEAP).toArray(Top[]::new);
        }
        return above;
    }

    private static double apart(double[] a, double[] b) {
        return Far.of(Math.max(0.0, Math.max(a[0] - b[1], b[0] - a[1])), Math.max(0.0, Math.max(a[2] - b[3], b[2] - a[3])));
    }

    WildAim known(WildAim aim) {
        for (WildAim known : aims) {
            if (known.same(aim)) {
                return known;
            }
        }
        if (aims.length >= MOST_AIMS) {
            return null;
        }
        WildAim[] more = Arrays.copyOf(aims, aims.length + 1);
        more[aims.length] = aim;
        aims = more;
        return aim;
    }

    boolean reaches(FastPlayer p) {
        for (WildAim aim : aims) {
            if (!aim.reached && aim.holds(p)) {
                return true;
            }
        }
        for (Top top : around(p.posX, p.posZ)) {
            if (fresh(top) && top.holds(p)) {
                return true;
            }
        }
        return false;
    }

    void reached(FastPlayer p) {
        for (WildAim aim : aims) {
            aim.reached |= aim.holds(p);
        }
        for (Top top : around(p.posX, p.posZ)) {
            if (fresh(top) && top.holds(p)) {
                reached(top, BESIDE);
            }
        }
        near.removeIf(top -> top.reached);
    }

    private static boolean fresh(Top top) {
        return !top.goal && !top.reached;
    }

    private void reached(Top top, int beside) {
        top.reached = true;
        reached++;
        top.misses = Top.NONE;
        for (Top next : beside == 0 ? new Top[0] : around((top.rect[0] + top.rect[1]) / 2.0, (top.rect[2] + top.rect[3]) / 2.0)) {
            if (fresh(next) && Math.abs(next.height - top.height) < SAME) {
                reached(next, beside - 1);
            }
        }
    }

    boolean wants(Top top, WildArrival from, double off) {
        Miss worst = worst(top.misses, from);
        return !top.reached && (!full(top.misses, worst, from) || off < worst.off);
    }

    void misses(Top top, Miss next) {
        Miss[] old = top.misses;
        Miss worst = worst(old, next.from);
        boolean full = full(old, worst, next.from);
        Miss[] now = Arrays.copyOf(old, full ? old.length : old.length + 1);
        for (int i = 0, to = 0; full && i < old.length; i++) {
            if (old[i] != worst) {
                now[to++] = old[i];
            }
        }
        now[now.length - 1] = next;
        double most = now.length < MISSES ? NEAR : 0.0;
        for (Miss miss : now) {
            most = Math.max(most, now.length < MISSES ? 0.0 : miss.off);
        }
        top.misses = now;
        top.worst = most;
        if (old.length == 0 && !(top instanceof WildAim)) {
            near.add(top);
        }
    }

    void drops(Top top, Miss miss) {
        top.misses = Arrays.stream(top.misses).filter(one -> one != miss).toArray(Miss[]::new);
        top.worst = NEAR;
        if (top.misses.length == 0) {
            near.remove(top);
        }
    }

    private static boolean full(Miss[] misses, Miss worst, WildArrival from) {
        return misses.length >= MISSES || worst != null && worst.from == from;
    }

    private static Miss worst(Miss[] misses, WildArrival from) {
        Miss worst = null;
        for (Miss known : misses) {
            if (known.from == from) {
                return known;
            }
            worst = worst == null || known.off > worst.off ? known : worst;
        }
        return worst;
    }
}
