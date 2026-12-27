package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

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
        final double height;
        final double[] rect;
        final boolean goal;
        final List<Miss> misses = new ArrayList<Miss>();
        volatile double worst = NEAR;
        volatile boolean reached;
        private volatile Top[] above;
        WildWeb[] webs = {};
        int visits;

        Top(double height, double[] rect, boolean goal) {
            this.height = height;
            this.rect = rect;
            this.goal = goal;
        }

        double off(double x, double z) {
            return Far.of(Math.max(0.0, Math.max(rect[0] - x, x - rect[1])), Math.max(0.0, Math.max(rect[2] - z, z - rect[3])));
        }

        double off(double x, double z, FastPlayer p) {
            return off(x, z) + (goal ? off(p.posX, p.posZ) : 0.0);
        }

        double misses(double[] at, double[] off, double x, double z, FastPlayer p, FastPlayer free) {
            boolean over = off(x, z) > 0.0;
            off[0] = over || goal ? outside(over ? x : p.posX, rect[0], rect[1]) : 0.0;
            off[1] = over || goal ? outside(over ? z : p.posZ, rect[2], rect[3]) : 0.0;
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

    private final int[] low;
    private final int wide;
    private final int deep;
    private final Top[][] cells;
    private final List<Top> all = new ArrayList<Top>();
    final List<WildAim> aims = new ArrayList<WildAim>();
    private final double springs;
    private final boolean knows;
    final List<Top> open = new ArrayList<Top>();

    WildTops(FastWorld[] worlds, AABB goal, int[] low, int[] high, double springs, boolean knows) {
        this.knows = knows;
        this.springs = springs;
        this.low = low;
        this.wide = high[0] - low[0] + 1;
        this.deep = high[2] - low[2] + 1;
        this.cells = new Top[wide * deep][0];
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

    private void webs(FastWorld world, int[] web) {
        for (Top top : around(web[0] + 0.5, web[2] + 0.5)) {
            if (top.webs.length == 0 && web[1] + 1.0 > top.height && web[1] < top.height + MovementRules.HEIGHT && apart(top.rect, WildWeb.around(web[0], web[2])) == 0.0) {
                top.webs = WildWeb.all(top, free(world, top).toArray(new double[0][]));
            }
        }
    }

    private static List<double[]> free(FastWorld world, Top top) {
        List<double[]> out = new ArrayList<double[]>(Collections.singletonList(top.rect));
        double wide = MovementRules.HALF_WIDTH;
        for (int x = (int) Math.floor(top.rect[0] - wide); x <= Math.floor(top.rect[1] + wide); x++) {
            for (int z = (int) Math.floor(top.rect[2] - wide); z <= Math.floor(top.rect[3] + wide); z++) {
                for (int y = (int) Math.floor(top.height) - 1; y <= Math.floor(top.height + MovementRules.HEIGHT); y++) {
                    BlockKind kind = world.at(x, y, z);
                    for (int box = 0; box < kind.boxCount; box++) {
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
        open.add(top);
        all.add(top);
        for (int x = Math.max(0, (int) Math.floor(top.rect[0] - NEAR) - low[0]); x <= Math.min(wide - 1, (int) Math.floor(top.rect[1] + NEAR) - low[0]); x++) {
            for (int z = Math.max(0, (int) Math.floor(top.rect[2] - NEAR) - low[2]); z <= Math.min(deep - 1, (int) Math.floor(top.rect[3] + NEAR) - low[2]); z++) {
                Top[] old = cells[x * deep + z];
                Top[] out = new Top[old.length + 1];
                System.arraycopy(old, 0, out, 0, old.length);
                out[old.length] = top;
                cells[x * deep + z] = out;
            }
        }
    }

    Top[] around(double x, double z) {
        int i = (int) Math.floor(x) - low[0];
        int k = (int) Math.floor(z) - low[2];
        return i < 0 || k < 0 || i >= wide || k >= deep ? new Top[0] : cells[i * deep + k];
    }

    boolean lifts(Top floor, double from, double to) {
        return lifted(floor, from, to) != null;
    }

    Top lifted(Top floor, double from, double to) {
        if (knows) {
            return null;
        }
        Top[] above = floor.above;
        if (above == null) {
            floor.above = above = all.stream().filter(top -> top.height > floor.height + springs && top.height <= floor.height + springs + HIGHEST && apart(top.rect, floor.rect) < LEAP).toArray(Top[]::new);
        }
        for (Top top : above) {
            if (!top.reached && top.height > from + springs && top.height <= to + springs) {
                return top;
            }
        }
        return null;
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
        if (aims.size() >= MOST_AIMS) {
            return null;
        }
        aims.add(aim);
        return aim;
    }

    void reached(FastPlayer p) {
        for (WildAim aim : aims) {
            aim.reached |= aim.holds(p);
        }
        for (Top top : around(p.posX, p.posZ)) {
            if (!top.goal && !top.reached && top.holds(p)) {
                reached(top, BESIDE);
            }
        }
        open.removeIf(top -> top.reached);
    }

    private void reached(Top top, int beside) {
        top.reached = true;
        top.misses.clear();
        for (Top next : beside == 0 ? new Top[0] : around((top.rect[0] + top.rect[1]) / 2.0, (top.rect[2] + top.rect[3]) / 2.0)) {
            if (!next.goal && !next.reached && Math.abs(next.height - top.height) < SAME) {
                reached(next, beside - 1);
            }
        }
    }

    void misses(Top top, Miss next) {
        Miss worst = null;
        for (Miss known : top.misses) {
            if (known.from == next.from) {
                worst = known;
                break;
            }
            worst = worst == null || known.off > worst.off ? known : worst;
        }
        boolean full = top.misses.size() >= MISSES || worst != null && worst.from == next.from;
        if (top.reached || full && worst.off <= next.off) {
            return;
        }
        if (full) {
            top.misses.remove(worst);
        }
        top.misses.add(next);
        top.worst = top.misses.size() < MISSES ? NEAR : top.misses.stream().mapToDouble(miss -> miss.off).max().orElse(NEAR);
    }
}
