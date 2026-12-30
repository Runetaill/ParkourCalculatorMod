package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.BooleanSupplier;

public final class ReachPace {

    static final double TABLE = 1.0002;
    private static final double AIR = MovementRules.AIR_DRAG;
    private static final double AIR_PUSH = MovementRules.SPRINT_AIR_PUSH * TABLE;
    private static final double TINY = 1.0e-6;
    private static final int WIDE = 8;
    private static final int SIDES = 5;
    private static final int LONGEST = 40;
    private static final int GROUNDED = 3;
    private static final double SPARE_PACE = 0.05;
    private static final int ROUNDS = 200;
    private static final double SPARE = 0.005;
    private static final double APART = 4.0;

    private static final class Top {
        final int x;
        final int z;
        final double[] rect;
        final double low;
        final double high;
        final boolean loose;
        final boolean slime;
        final boolean water;
        boolean stood;
        double slip;
        volatile double[][] pace;
        volatile double[] roofs;
        volatile double[] flies;
        Fade[] fades;

        Top(int x, int z, double[] rect, double low, double high, boolean loose, boolean slime, boolean water) {
            this.x = x;
            this.z = z;
            this.rect = rect;
            this.low = low;
            this.high = high;
            this.loose = loose;
            this.slime = slime;
            this.water = water;
        }
    }

    private boolean[] slippery(int version) {
        FastWorld world = worlds[version];
        FastWorld first = worlds[0];
        boolean[] out = new boolean[first.maxY() - first.minY() + 1];
        int floor = (world.maxX() - world.minX() + 1) * (world.maxZ() - world.minZ() + 1);
        int[] at = {0};
        world.runs((kind, cells) -> {
            for (int row = at[0] / floor; kind.slipperiness > 0.6F && cells > 0 && row <= (at[0] + cells - 1) / floor; row++) {
                int y = world.minY() + row;
                if (y >= first.minY() && y <= first.maxY() && (version == 0 || !world.shares(first, y))) {
                    out[y - first.minY()] = true;
                }
            }
            at[0] += cells;
        });
        return out;
    }

    private static final class Fade {
        final double[] at = new double[LONGEST + 1];
        final double[] by = new double[LONGEST + 1];
        double spent;

        int lasts(double far, int ticks) {
            int k = Math.min(LONGEST, Math.max(0, ticks - 1));
            while (k < LONGEST && at[k] < far) {
                k++;
            }
            return k;
        }
    }

    final FastWorld[] worlds;
    final double ground;
    final double jump;
    private final double top;
    private final int depth;
    private double plain;
    double fastest;
    private final double[] quickest = new double[LONGEST + 1];
    private Top[] fast = new Top[0];
    private final double[] begin;
    private final AtomicReferenceArray<Top[]> columns;
    private final Map<Long, Top[]> beyond = new ConcurrentHashMap<Long, Top[]>();

    public ReachPace(FastWorld[] worlds, int speed, int slowness, int boost, double[] begin, int depth) {
        this.worlds = worlds;
        this.ground = Movement189.sprintSpeed(speed, slowness);
        this.jump = Movement189.jumpMotion(boost);
        this.depth = depth;
        this.begin = begin;
        this.columns = new AtomicReferenceArray<Top[]>((worlds[0].maxX() - worlds[0].minX() + 1) * (worlds[0].maxZ() - worlds[0].minZ() + 1));
        double y = 0.0;
        for (double vy = jump; vy > 0.0; vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
            y += vy;
        }
        this.top = y;
        settles();
    }

    private void settles() {
        FastWorld first = worlds[0];
        Set<Top> slick = new LinkedHashSet<Top>();
        double[] worst = {0.6F};
        for (FastWorld world : worlds) {
            world.runs((kind, cells) -> worst[0] = Math.max(worst[0], kind.slipperiness));
        }
        for (int i = 0; worst[0] > 0.6F && i < worlds.length; i++) {
            boolean[] slippery = slippery(i);
            for (int x = first.minX(); x <= first.maxX(); x++) {
                for (int z = first.minZ(); z <= first.maxZ(); z++) {
                    for (int y = first.minY(); y <= first.maxY(); y++) {
                        if (slippery[y - first.minY()] && worlds[i].at(x, y, z).slipperiness > 0.6F) {
                            for (int c = 0; c < 9; c++) {
                                for (Top top : column(x + c / 3 - 1, z + c % 3 - 1)) {
                                    if (top.stood && top.slip > 0.6F) {
                                        slick.add(top);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        plain = begin == null ? 0.0 : begin[3];
        for (int i = 0; i < 400; i++) {
            plain = Math.max(plain, leaps(plain, 0.6F));
        }
        double high = plain;
        for (int i = 0; i < 400 && !slick.isEmpty(); i++) {
            high = Math.max(high, leaps(high, worst[0]));
        }
        fast = slick.toArray(new Top[0]);
        for (Top top : fast) {
            top.pace = new double[][]{all(high)};
        }
        if (fast.length > 0) {
            patches(high);
        }
        List<Top> quick = new ArrayList<Top>();
        for (Top top : fast) {
            double[][] pace = new double[depth + 1][];
            pace[0] = most(all(plain), top.pace[0]);
            top.pace = pace;
            if (pace[0][0] > plain) {
                quick.add(top);
            }
        }
        fast = quick.toArray(new Top[0]);
        Map<Double, Fade> fades = new HashMap<Double, Fade>();
        double most = plain;
        for (Top top : fast) {
            top.fades = new Fade[SIDES];
            for (int d = 0; d < SIDES; d++) {
                top.fades[d] = fades.computeIfAbsent(top.pace[0][d], this::fades);
            }
            most = Math.max(most, top.pace[0][0]);
        }
        fastest = Math.max(most, leaps(most, worst[0])) + SPARE_PACE;
        for (int k = 0; k <= LONGEST; k++) {
            quickest[k] = flown(leaps(most, worst[0]), k);
        }
    }

    double farthest(int ticks) {
        double by = fastest;
        double out = 0.0;
        for (int k = 0; k < ticks; k++) {
            double push = k < GROUNDED ? walk(0.6F) + MovementRules.SPRINT_JUMP_PUSH * TABLE : AIR_PUSH;
            out += by + push;
            by = Math.min(fastest, (by + push) * AIR);
        }
        return out;
    }

    private Fade fades(double m) {
        Fade out = new Fade();
        out.by[0] = m;
        for (int k = 0; k < LONGEST; k++) {
            out.at[k + 1] = out.at[k] + out.by[k] + MovementRules.SPRINT_JUMP_PUSH + walk(0.6F);
            out.by[k + 1] = Math.max(touched(out.by[k]), leap(out.by[k], 0.6F));
        }
        int k = 0;
        while (k < LONGEST && out.by[k] > plain) {
            k++;
        }
        out.spent = k < LONGEST ? out.at[k] : Double.POSITIVE_INFINITY;
        return out;
    }

    private void patches(double high) {
        int[] group = new int[fast.length];
        for (int i = 0; i < group.length; i++) {
            group[i] = i;
        }
        for (int i = 0; i < fast.length; i++) {
            for (int k = 0; k < i; k++) {
                if (gap(fast[i].rect, fast[k].rect) < APART && Math.abs(fast[i].high - fast[k].high) < APART) {
                    int a = root(group, i);
                    int b = root(group, k);
                    group[Math.max(a, b)] = Math.min(a, b);
                }
            }
        }
        Map<Integer, List<Top>> all = new HashMap<Integer, List<Top>>();
        for (int i = 0; i < fast.length; i++) {
            all.computeIfAbsent(root(group, i), k -> new ArrayList<Top>()).add(fast[i]);
        }
        List<List<Top>> patches = new ArrayList<List<Top>>(all.values());
        int n = patches.size();
        double[][] hulls = new double[n][];
        double[] slips = new double[n];
        double[] lows = new double[n];
        double[] highs = new double[n];
        Arrays.fill(lows, Double.POSITIVE_INFINITY);
        Arrays.fill(highs, Double.NEGATIVE_INFINITY);
        double[] pace = new double[n];
        Arrays.fill(pace, plain);
        double[] enter = new double[n];
        for (int i = 0; i < n; i++) {
            List<double[]> rects = new ArrayList<double[]>();
            for (Top top : patches.get(i)) {
                rects.add(top.rect);
                lows[i] = Math.min(lows[i], top.high);
                highs[i] = Math.max(highs[i], top.high);
                slips[i] = Math.max(slips[i], top.slip);
            }
            hulls[i] = HopRects.hull(rects.toArray(new double[0][]));
        }
        int[] before = null;
        while (true) {
            int[] least = new int[n];
            for (int i = 0; i < n; i++) {
                least[i] = LONGEST;
                for (Top from : patches.get(i)) {
                    for (Top to : patches.get(i)) {
                        double rise = to.high - from.high;
                        if (rise <= top + TINY && least[i] > 1) {
                            least[i] = Math.min(least[i], Math.max(first(from, rise, pace[i] + SPARE), after(gap(from.rect, to.rect), pace[i] + SPARE, from.slip)));
                        }
                    }
                }
            }
            if (Arrays.equals(before, least)) {
                break;
            }
            before = least;
            for (int round = 0; round < ROUNDS; round++) {
                double off = 0.0;
                for (int i = 0; i < n; i++) {
                    double enters = plain;
                    for (int k = 0; k < n; k++) {
                        if (k != i) {
                            double drop = Math.max(0.0, lows[k] - highs[i]);
                            double rise = Math.max(0.0, lows[i] - highs[k]);
                            double far = Math.max(drop > 0.0 || rise > 0.0 ? 0.0 : APART, gap(hulls[i], hulls[k]));
                            int ticks = lasts(pace[k] + SPARE, far, Math.max(drops(drop), rise > 0.0 ? bounces(rise, true, false) : 1));
                            enters = ticks < LONGEST ? Math.max(enters, slowed(pace[k] + SPARE, ticks)) : enters;
                        }
                    }
                    enter[i] = enters;
                    double wide = hulls[i][1] - hulls[i][0];
                    double deep = hulls[i][3] - hulls[i][2];
                    double x = Math.hypot(gains(wide, enters, slips[i], least[i]), gains(deep, 0.0, slips[i], least[i]));
                    double z = Math.hypot(gains(wide, 0.0, slips[i], least[i]), gains(deep, enters, slips[i], least[i]));
                    double next = Math.max(pace[i], Math.max(gains(Math.hypot(wide, deep), enters, slips[i], least[i]), Math.max(x, z)));
                    off = Math.max(off, next - pace[i]);
                    pace[i] = next;
                }
                if (off < SPARE / 100.0) {
                    break;
                }
            }
        }
        for (int i = 0; i < n; i++) {
            for (Top top : patches.get(i)) {
                double x = SPARE + gains(hulls[i][1] - hulls[i][0], enter[i], slips[i], before[i]);
                double z = SPARE + gains(hulls[i][3] - hulls[i][2], enter[i], slips[i], before[i]);
                top.pace = new double[][]{{pace[i] + SPARE, x, x, z, z}};
            }
        }
    }

    private double gains(double room, double enters, double slip, int ticks) {
        double by = 0.0;
        double plus = 0.0;
        double times = 1.0;
        double far = 1.0;
        double out = enters;
        for (int n = 1; n < 200; n++) {
            for (int k = n == 1 ? 1 : 0; k < Math.max(2, ticks); k++) {
                plus += k == 1 ? walk(slip) + MovementRules.SPRINT_JUMP_PUSH * TABLE : AIR_PUSH;
                by += plus;
                far += times;
                double drag = k == 1 ? slip * AIR : AIR;
                plus *= drag;
                times *= drag;
            }
            double start = Math.min(enters, (room + 1.0e-6 - by) / far);
            if (start < 0.0) {
                break;
            }
            out = Math.max(out, times * start + plus);
        }
        return out;
    }

    private static int root(int[] group, int at) {
        int out = at;
        while (group[out] != out) {
            out = group[out];
        }
        return out;
    }

    private static double[] all(double m) {
        return new double[]{m, m, m, m, m};
    }

    private static double[] most(double[] a, double[] b) {
        double[] out = new double[SIDES];
        for (int d = 0; d < SIDES; d++) {
            out[d] = Math.max(a[d], b[d]);
        }
        return out;
    }

    private static double extent(double[] from, double[] to, int d) {
        int o = d < 3 ? 0 : 2;
        return (d & 1) == 1 ? to[o + 1] - from[o] : from[o + 1] - to[o];
    }

    private double[] field(double[] rect, double height) {
        double[] out = all(plain);
        if (fast.length == 0) {
            return out;
        }
        boolean covered = covered(rect, height);
        for (Top top : fast) {
            double far = gap(top.rect, rect);
            if (far > 3 * WIDE || far > top.fades[0].spent) {
                continue;
            }
            int ticks = top.fades[0].lasts(far, climbs(height - top.high, covered, false));
            for (int d = 0; d < SIDES && ticks < LONGEST; d++) {
                if (d == 0 || extent(top.rect, rect, d) >= plain) {
                    out[d] = Math.max(out[d], top.fades[d].by[ticks]);
                }
            }
        }
        return out;
    }

    private double[] flies(double[] rect, double height) {
        double[] out = all(flown(leaps(plain, 0.6F), after(WIDE, plain, 0.6F)));
        boolean covered = fast.length > 0 && covered(rect, height);
        for (Top top : fast) {
            double far = gap(top.rect, rect);
            double m = top.pace[0][0];
            if (far > (m > 0.8 ? 6 : 3) * WIDE) {
                continue;
            }
            int fall = climbs(height - top.high, covered, true);
            if (far >= WIDE) {
                int ticks = Math.max(fall, after(far, m, top.slip));
                for (int d = 0; d < SIDES; d++) {
                    double lands = flown(leaps(top.pace[0][d], top.slip), ticks);
                    out[d] = Math.max(out[d], d == 0 ? lands : Math.min(lands, room(extent(top.rect, rect, d), ticks, top.slip)));
                }
            }
            if (far - WIDE > top.fades[0].spent) {
                continue;
            }
            int chain = top.fades[0].lasts(far - WIDE, climbs(height - top.high, covered, false) - LONGEST / 2);
            if (chain < LONGEST && top.fades[0].by[chain] > plain) {
                int ticks = after(WIDE, top.fades[0].by[chain], 0.6F);
                for (int d = 0; d < SIDES; d++) {
                    if (d == 0 || extent(top.rect, rect, d) >= plain) {
                        out[d] = Math.max(out[d], 0.01 + flown(leaps(Math.max(plain, top.fades[d].by[chain]), 0.6F), ticks));
                    }
                }
            }
        }
        return out;
    }

    private int lasts(double m, double far, int ticks) {
        double at = 0.0;
        double by = m;
        int k = 0;
        while ((at < far || k + 1 < ticks) && k < LONGEST) {
            at += by + MovementRules.SPRINT_JUMP_PUSH + walk(0.6F);
            by = Math.max(touched(by), leap(by, 0.6F));
            k++;
        }
        return k;
    }

    private double slowed(double m, int ticks) {
        double by = m;
        for (int k = 0; k < ticks; k++) {
            by = Math.max(touched(by), leap(by, 0.6F));
        }
        return by;
    }

    private double room(double extent, int ticks, double slip) {
        double hit = Math.max(leaps(0.0, slip), AIR_PUSH * AIR / (1.0 - AIR)) + 0.01;
        return Math.max(hit, quickest(extent, ticks, slip, walk(slip)));
    }

    private static double quickest(double room, int ticks, double slip, double walk) {
        double none = covers(0.0, ticks, slip, walk);
        double one = covers(1.0, ticks, slip, walk) - none;
        return (room - none) / one;
    }

    private static double covers(double m, int ticks, double slip, double walk) {
        double at = 0.0;
        double by = m;
        for (int k = ticks - 1; k >= 1; k--) {
            double moved = by / (k == 1 ? slip * AIR : AIR);
            at += moved;
            by = moved - (k == 1 ? MovementRules.SPRINT_JUMP_PUSH * TABLE + walk : AIR_PUSH);
        }
        return at + by;
    }

    private double walk(double slip) {
        double drag = slip * AIR;
        return ground * MovementRules.GROUND_PUSH / (drag * drag * drag) * TABLE;
    }

    private static double touched(double m) {
        return (m + AIR_PUSH) * AIR;
    }

    private double leaps(double m, double slip) {
        return leap(Math.max(touched(m), walks(m, slip)), slip);
    }

    private double leap(double m, double slip) {
        return (m + walk(slip) + MovementRules.SPRINT_JUMP_PUSH * TABLE) * slip * AIR;
    }

    private double walks(double m, double slip) {
        return (m + walk(slip)) * slip * AIR;
    }

    private static double flown(double m, int ticks) {
        double free = AIR_PUSH * AIR / (1.0 - AIR);
        double out = m;
        for (int i = 2; i < ticks; i++) {
            out = (out + AIR_PUSH) * AIR;
        }
        return Math.max(free, out);
    }

    public double most() {
        double out = plain;
        for (Top top : fast) {
            out = Math.max(out, top.pace[0][0]);
        }
        return out;
    }

    public double[] motion(double[][] rects, double height) {
        return motion(rects, height, depth);
    }

    public double[] motion(double[][] rects, double height, int depth) {
        return motion(rects, height, depth, () -> false);
    }

    double[] motion(double[][] rects, double height, int depth, BooleanSupplier over) {
        double[] out = new double[SIDES];
        for (double[] rect : rects) {
            ReachStop.asks(over);
            out = most(out, motion(rect, height, depth));
        }
        return out;
    }

    private double[] motion(double[] rect, double height, int depth) {
        double[] most = field(rect, height);
        double near = most[0] + walk(0.6F) + MovementRules.SPRINT_JUMP_PUSH + 0.05;
        double slip = 0.6F;
        double[] out = new double[SIDES];
        double[] before = new double[SIDES];
        for (Top at : around(rect, 2.0 * near)) {
            if (!at.stood || Math.abs(at.high - height) > 2.0 * MovementRules.STEP_HEIGHT + TINY) {
                continue;
            }
            double far = gap(at.rect, rect);
            if (far > 2.0 * near) {
                continue;
            }
            double[] pace = arrives(at, depth);
            slip = Math.max(slip, at.slip);
            before = most(before, pace);
            if (far <= near && Math.abs(at.high - height) <= MovementRules.STEP_HEIGHT + TINY) {
                out = most(out, pace);
            }
        }
        for (int d = 0; d < SIDES; d++) {
            double once = Math.max(walks(most[d], 0.6F), walks(most[d], slip));
            double twice = Math.max(walks(once, 0.6F), walks(once, slip));
            double run = Math.max(walks(before[d], 0.6F), walks(before[d], slip));
            out[d] = Math.min(most[d], Math.max(out[d], Math.max(run, twice)));
        }
        return out;
    }

    private double[] arrives(Top to, int depth) {
        double[][] known = to.pace;
        if (known == null) {
            known = new double[this.depth + 1][];
            known[0] = field(to.rect, to.high);
            to.pace = known;
        }
        if (known[depth] == null) {
            double[] made = worked(to, depth);
            for (int d = 0; d < SIDES; d++) {
                made[d] = Math.min(made[d], known[0][d]);
            }
            known = to.pace.clone();
            known[depth] = made;
            to.pace = known;
        }
        return known[depth];
    }

    private double[] worked(Top to, int depth) {
        if (to.flies == null) {
            to.flies = flies(to.rect, to.high);
        }
        double[] out = to.flies.clone();
        if (begin != null && Math.abs(begin[0] - (to.rect[0] + to.rect[1]) / 2.0) < WIDE + 1 && Math.abs(begin[2] - (to.rect[2] + to.rect[3]) / 2.0) < WIDE + 1) {
            out = most(out, all(begin[3]));
        }
        Boolean covered = null;
        for (Top from : around(to.rect, WIDE)) {
            double rise = to.high - from.high;
            if (from.water && Math.abs(rise) < 3.0 && gap(from.rect, to.rect) < 2.0) {
                out = most(out, all((arrives(from, 0)[0] + AIR_PUSH) * MovementRules.WATER_DRAG));
                continue;
            }
            if (!from.stood || rise > top + TINY && !from.slime) {
                continue;
            }
            if (quickest[Math.min(LONGEST, drops(-rise - TINY))] <= least(out)) {
                continue;
            }
            double far = gap(from.rect, to.rect);
            double[] rough = arrives(from, 0);
            if (rise <= top + TINY && from != to) {
                int first = Math.max(first(from, rise, rough[0]), after(far, rough[0], from.slip));
                if (more(out, lands(from, to, rough, first, true))) {
                    double[] m = arrives(from, depth - 1);
                    first = Math.max(first(from, rise, m[0]), after(far, m[0], from.slip));
                    out = most(out, lands(from, to, m, first, true));
                }
            }
            if ((rise <= TINY || from.slime) && far > 0.0) {
                covered = covered == null && from.slime && rise > top ? (Boolean) covered(to.rect, to.high) : covered;
                int least = from.slime ? bounces(rise, covered != null && covered, true) : drops(-rise);
                int drop = Math.max(after(far, rough[0], from.slip), least);
                if (more(out, lands(from, to, rough, drop, false))) {
                    double[] m = arrives(from, depth - 1);
                    drop = Math.max(after(far, m[0], from.slip), least);
                    out = most(out, lands(from, to, m, drop, false));
                }
            }
        }
        return chained(to, out);
    }

    private static double least(double[] out) {
        double least = out[0];
        for (double one : out) {
            least = Math.min(least, one);
        }
        return least;
    }

    private double[] chained(Top to, double[] enters) {
        if (!to.stood) {
            return enters;
        }
        double x = to.rect[1] - to.rect[0];
        double z = to.rect[3] - to.rect[2];
        int ticks = first(to, 0.0, enters[0] + 0.1);
        double[] out = enters.clone();
        for (int d = 1; d < SIDES; d++) {
            out[d] = gains(d < 3 ? x : z, enters[d], to.slip, ticks);
        }
        double wide = Math.hypot(gains(x, enters[0], to.slip, ticks), gains(z, 0.0, to.slip, ticks));
        double deep = Math.hypot(gains(x, 0.0, to.slip, ticks), gains(z, enters[0], to.slip, ticks));
        double both = Math.hypot(Math.max(out[1], out[2]), Math.max(out[3], out[4]));
        out[0] = Math.max(enters[0], Math.min(both, Math.max(gains(Math.hypot(x, z), enters[0], to.slip, ticks), Math.max(wide, deep))));
        return out;
    }

    private boolean covered(double[] rect, double height) {
        for (Top at : around(rect, 4.0)) {
            if (!at.water && at.low >= height + MovementRules.HEIGHT - TINY && at.low < height + MovementRules.HEIGHT + 2.0) {
                return true;
            }
        }
        return false;
    }

    private int climbs(double rise, boolean covered, boolean direct) {
        if (rise <= top) {
            return drops(Math.max(0.0, -rise - 0.01));
        }
        double y = 0.0;
        double vy = 0.0;
        int k = 1;
        while (y < rise && k < LONGEST) {
            vy = vy / MovementRules.FALL_DRAG + MovementRules.GRAVITY;
            y += vy;
            k++;
        }
        k = covered ? Math.min(k, (int) Math.ceil(rise / 3.0)) : k;
        return Math.max(1, direct ? k : Math.min(k, (int) Math.floor(rise / MovementRules.STEP_HEIGHT)));
    }

    private int bounces(double rise, boolean covered, boolean direct) {
        return rise > top ? Math.max(2, climbs(rise, covered, direct)) : 2;
    }

    private static boolean more(double[] a, double[] b) {
        for (int d = 0; d < SIDES; d++) {
            if (b[d] > a[d]) {
                return true;
            }
        }
        return false;
    }

    private double[] lands(Top from, Top to, double[] m, int ticks, boolean jumps) {
        double[] out = new double[SIDES];
        for (int d = 0; d < SIDES; d++) {
            double plain = flown(jumps ? leaps(m[d], 0.6F) : walks(m[d], 0.6F), ticks);
            double slick = from.slip > 0.6F ? flown(jumps ? leaps(m[d], from.slip) : walks(m[d], from.slip), ticks) : 0.0;
            if (d > 0) {
                double room = extent(from.rect, to.rect, d);
                plain = Math.min(plain, room(room, ticks, 0.6F));
                slick = from.slip > 0.6F ? Math.min(slick, room(room, ticks, from.slip)) : 0.0;
            }
            out[d] = Math.max(plain, slick);
        }
        out[0] = Math.min(out[0], Math.hypot(Math.max(out[1], out[2]), Math.max(out[3], out[4])));
        return out;
    }

    private int first(Top from, double rise, double pace) {
        if (rise > jump - TINY && rise <= MovementRules.STEP_HEIGHT + TINY) {
            return 1;
        }
        int out = Math.min(ticks(rise, 9.0), beyond(rise, after(WIDE, pace, from.slip)));
        double[] roofs = roofs(from);
        for (int i = 0; i < roofs.length; i += 2) {
            if (roofs[i] >= rise - TINY) {
                int ticks = ticks(rise, Math.max(0.0, roofs[i]));
                if (ticks < out && after(roofs[i + 1], pace, from.slip) <= ticks) {
                    out = ticks;
                }
            }
        }
        return out;
    }

    private int beyond(double rise, int since) {
        double y = 0.0;
        double vy = jump;
        for (int k = 1; k < since && vy > 0.0; k++) {
            y += vy;
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        }
        return Math.max(since, ticks(rise, Math.max(y, rise)));
    }

    private double[] roofs(Top from) {
        double[] known = from.roofs;
        if (known != null) {
            return known;
        }
        List<double[]> all = new ArrayList<double[]>();
        for (Top at : around(from.rect, WIDE)) {
            double room = at.low - from.high - MovementRules.HEIGHT;
            if (!at.water && room > -TINY && room < top) {
                all.add(new double[]{room, gap(at.rect, from.rect)});
            }
        }
        all.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Double.compare(a[1], b[1]));
        double[] out = new double[2 * all.size()];
        int n = 0;
        double nearest = Double.POSITIVE_INFINITY;
        for (double[] one : all) {
            if (one[1] < nearest) {
                nearest = one[1];
                out[n++] = one[0];
                out[n++] = one[1];
            }
        }
        out = Arrays.copyOf(out, n);
        from.roofs = out;
        return out;
    }

    private int after(double far, double pace, double slip) {
        double at = pace + walk(0.6F);
        double by = pace + MovementRules.SPRINT_JUMP_PUSH + walk(0.6F);
        int k = 1;
        while (at < far && k < LONGEST) {
            at += by;
            by = by * (k == 1 ? slip * AIR : AIR) + AIR_PUSH;
            k++;
        }
        return k;
    }

    private int ticks(double rise, double room) {
        double y = 0.0;
        double vy = jump;
        for (int k = 1; k < 80; k++) {
            double next = y + vy;
            if (vy > 0.0) {
                if (next > room) {
                    next = Math.max(y, room);
                    vy = 0.0;
                }
            } else if (rise > next && rise <= y + 2.0 * TINY) {
                return k;
            }
            y = next;
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            vy = Math.abs(vy) < 0.005 ? 0.0 : vy;
        }
        return rise > 0.0 ? 1 : 80;
    }

    private static int drops(double by) {
        double y = 0.0;
        double vy = -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
        for (int k = 1; k < 80; k++) {
            y -= vy;
            if (y > by) {
                return k;
            }
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        }
        return 80;
    }

    private static double gap(double[] a, double[] b) {
        double x = Math.max(0.0, Math.max(a[0] - b[1], b[0] - a[1]));
        double z = Math.max(0.0, Math.max(a[2] - b[3], b[2] - a[3]));
        return Math.sqrt(x * x + z * z);
    }

    private Top[] around(double[] rect, double by) {
        int x0 = (int) Math.floor(rect[0] - by - 0.3);
        int z0 = (int) Math.floor(rect[2] - by - 0.3);
        int wide = Math.max(0, (int) Math.floor(rect[1] + by + 0.3) - x0 + 1);
        int deep = Math.max(0, (int) Math.floor(rect[3] + by + 0.3) - z0 + 1);
        int count = 0;
        for (int i = 0; i < wide * deep; i++) {
            count += column(x0 + i / deep, z0 + i % deep).length;
        }
        Top[] out = new Top[count];
        int at = 0;
        for (int i = 0; i < wide * deep && count > 0; i++) {
            Top[] column = column(x0 + i / deep, z0 + i % deep);
            System.arraycopy(column, 0, out, at, column.length);
            at += column.length;
        }
        return out;
    }

    private Top[] column(int x, int z) {
        FastWorld within = worlds[0];
        boolean inside = x >= within.minX() && x <= within.maxX() && z >= within.minZ() && z <= within.maxZ();
        int cell = inside ? (x - within.minX()) * (within.maxZ() - within.minZ() + 1) + z - within.minZ() : -1;
        Top[] known = inside ? columns.get(cell) : beyond.get(key(x, z));
        if (known != null) {
            return known;
        }
        List<Top> out = new ArrayList<Top>();
        FastWorld world = worlds[0];
        double[] rect = null;
        for (int y = world.minY(); y <= world.maxY(); y++) {
            BlockKind kind = world.at(x, y, z);
            boolean loose = false;
            for (int i = 1; i < worlds.length; i++) {
                loose |= !worlds[i].at(x, y, z).equals(kind);
            }
            for (int i = 0; i < (loose ? worlds.length : 1); i++) {
                BlockKind one = worlds[i].at(x, y, z);
                for (int b = 0; b < one.boxCount; b++) {
                    rect = same(rect, one.grown(b, x, z));
                    out.add(new Top(x, z, rect, y + one.boxes[6 * b + 1], y + one.boxes[6 * b + 4], loose, one.has(BlockKind.SLIME), false));
                }
                if (one.has(BlockKind.WATER)) {
                    out.add(new Top(x, z, new double[]{x - 0.3, x + 1.3, z - 0.3, z + 1.3}, y, y + 1.0, loose, false, true));
                }
            }
        }
        for (Top at : out) {
            at.stood = !at.water;
            for (Top over : out) {
                if (!over.loose && !over.water && over.low < at.high + MovementRules.HEIGHT - TINY && over.high > at.high + TINY && holds(over.rect, at.rect)) {
                    at.stood = false;
                }
            }
            if (at.stood) {
                at.slip = 0.6F;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        for (FastWorld one : worlds) {
                            at.slip = Math.max(at.slip, one.at(x + dx, (int) Math.floor(at.high + TINY) - 1, z + dz).slipperiness);
                        }
                    }
                }
            }
        }
        Top[] made = out.stream().filter(at -> at.stood || at.loose || at.water || out.stream().noneMatch(under -> !under.loose && !under.water && Math.abs(under.high - at.low) < TINY && holds(under.rect, at.rect))).toArray(Top[]::new);
        if (inside) {
            return columns.compareAndSet(cell, null, made) ? made : columns.get(cell);
        }
        Top[] first = beyond.putIfAbsent(key(x, z), made);
        return first == null ? made : first;
    }

    private static double[] same(double[] last, double[] rect) {
        return Arrays.equals(last, rect) ? last : rect;
    }

    private static long key(int x, int z) {
        return (long) x << 32 ^ z & 0xFFFFFFFFL;
    }

    private static boolean holds(double[] a, double[] b) {
        return a[0] <= b[0] + TINY && a[1] >= b[1] - TINY && a[2] <= b[2] + TINY && a[3] >= b[3] - TINY;
    }
}
