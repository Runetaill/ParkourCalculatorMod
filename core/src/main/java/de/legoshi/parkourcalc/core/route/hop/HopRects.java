package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.concurrent.RunGroup;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.stream.IntStream;

public final class HopRects {

    static final double TOUCH = 1.0e-6;

    private static final double SAME = 1.0e-9;
    private static final double NEAR = 1.0e-6;

    private HopRects() {
    }

    static double[][] shrunk(double[][] rects, double by) {
        double[][] out = new double[rects.length][];
        for (int i = 0; i < out.length; i++) {
            out[i] = new double[]{rects[i][0] + by, rects[i][1] - by, rects[i][2] + by, rects[i][3] - by};
        }
        return out;
    }

    public static double[] hull(double[][] rects) {
        double[] out = {Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY};
        for (double[] r : rects) {
            out[0] = Math.min(out[0], r[0]);
            out[1] = Math.max(out[1], r[1]);
            out[2] = Math.min(out[2], r[2]);
            out[3] = Math.max(out[3], r[3]);
        }
        return out;
    }

    static double[] hull(double[] a, double[] b) {
        return new double[]{Math.min(a[0], b[0]), Math.max(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[3], b[3])};
    }

    static double[] hull(double[][] rects, double[] box) {
        double[] out = null;
        for (double[] r : rects) {
            if (touch(r, box)) {
                out = out == null ? r : new double[]{Math.min(out[0], r[0]), Math.max(out[1], r[1]), Math.min(out[2], r[2]), Math.max(out[3], r[3])};
            }
        }
        return out;
    }

    static double[] holding(double[][] rects, double x, double z) {
        for (double[] r : rects) {
            if (x > r[0] - NEAR && x < r[1] + NEAR && z > r[2] - NEAR && z < r[3] + NEAR) {
                return r;
            }
        }
        return null;
    }

    public static boolean touch(double[] a, double[] b) {
        return a[0] <= b[1] && b[0] <= a[1] && a[2] <= b[3] && b[2] <= a[3];
    }

    static boolean across(double[] a, double[] b) {
        return a[0] < b[1] && b[0] < a[1] && a[2] < b[3] && b[2] < a[3];
    }

    static boolean over(double[] a, double[] b) {
        return a[0] + TOUCH < b[1] && b[0] + TOUCH < a[1] && a[2] + TOUCH < b[3] && b[2] + TOUCH < a[3];
    }

    static double[] reach(double[] known, double x, double y, double z) {
        return known == null ? new double[]{x, x, y, y, z, z} : new double[]{Math.min(known[0], x), Math.max(known[1], x), Math.min(known[2], y), Math.max(known[3], y), Math.min(known[4], z), Math.max(known[5], z)};
    }

    public static double gap(double[][] a, double[][] b) {
        double out = Double.POSITIVE_INFINITY;
        for (double[] one : a) {
            for (double[] two : b) {
                out = Math.min(out, gap(one, two));
            }
        }
        return out;
    }

    public static double gap(double[] a, double[] b) {
        double x = Math.max(0.0, Math.max(a[0] - b[1], b[0] - a[1]));
        double z = Math.max(0.0, Math.max(a[2] - b[3], b[2] - a[3]));
        return Math.sqrt(x * x + z * z);
    }

    static List<double[]> rooms(double[] from, double[] to, double[][] walls) {
        double[] box = {Math.min(from[0], to[0]) - NEAR, Math.max(from[1], to[1]) + NEAR, Math.min(from[2], to[2]) - NEAR, Math.max(from[3], to[3]) + NEAR};
        List<double[]> near = null;
        for (double[] wall : walls) {
            if (across(wall, box)) {
                near = near == null ? new ArrayList<double[]>() : near;
                near.add(wall);
            }
        }
        if (near == null) {
            return Collections.singletonList(box);
        }
        double[][] cuts = {cuts(box, near, 0), cuts(box, near, 2)};
        int wide = cuts[1].length - 1;
        boolean[] shut = new boolean[(cuts[0].length - 1) * wide];
        BitSet doors = new BitSet();
        double[] cell = new double[4];
        for (int i = 0; i < shut.length; i++) {
            cell(cell, cuts, i / wide, i % wide);
            for (int w = 0; w < near.size() && !shut[i]; w++) {
                shut[i] = inside(cell, near.get(w));
            }
            doors.set(i, !shut[i] && gap(cell, from) <= NEAR);
        }
        List<double[]> out = new ArrayList<double[]>();
        for (int door = doors.nextSetBit(0); door >= 0; door = doors.nextSetBit(door + 1)) {
            double[] room = null;
            BitSet open = new BitSet();
            open.set(door, !shut[door]);
            for (int i = door; open.get(i); i = Math.max(0, open.nextSetBit(0))) {
                open.clear(i);
                shut[i] = true;
                cell(cell, cuts, i / wide, i % wide);
                room = room == null ? cell.clone() : widened(room, cell);
                opens(open, shut, i - wide);
                opens(open, shut, i + wide);
                opens(open, shut, i % wide == 0 ? i : i - 1);
                opens(open, shut, i % wide == wide - 1 ? i : i + 1);
            }
            if (room != null) {
                out.add(room);
            }
        }
        return out;
    }

    private static void cell(double[] out, double[][] cuts, int x, int z) {
        out[0] = cuts[0][x];
        out[1] = cuts[0][x + 1];
        out[2] = cuts[1][z];
        out[3] = cuts[1][z + 1];
    }

    private static double[] widened(double[] room, double[] by) {
        room[0] = Math.min(room[0], by[0]);
        room[1] = Math.max(room[1], by[1]);
        room[2] = Math.min(room[2], by[2]);
        room[3] = Math.max(room[3], by[3]);
        return room;
    }

    private static void opens(BitSet open, boolean[] shut, int next) {
        if (next >= 0 && next < shut.length && !shut[next]) {
            open.set(next);
        }
    }

    private static double[] cuts(double[] box, List<double[]> walls, int axis) {
        double[] all = new double[2 + 2 * walls.size()];
        int count = 0;
        all[count++] = box[axis];
        all[count++] = box[axis + 1];
        for (double[] wall : walls) {
            for (int side = axis; side < axis + 2; side++) {
                if (wall[side] > box[axis] && wall[side] < box[axis + 1]) {
                    all[count++] = wall[side];
                }
            }
        }
        Arrays.sort(all, 0, count);
        int kept = 1;
        for (int i = 1; i < count; i++) {
            if (all[i] > all[kept - 1]) {
                all[kept++] = all[i];
            }
        }
        return Arrays.copyOf(all, kept);
    }

    static List<double[]> around(double[][] rects, double[] box) {
        List<double[]> out = new ArrayList<double[]>();
        for (double[] rect : rects) {
            double[] part = touch(rect, box) ? part(rect, box) : null;
            boolean more = part != null;
            for (int i = out.size() - 1; i >= 0 && more; i--) {
                more = !inside(part, out.get(i));
                if (more && inside(part(out.get(i), box), rect)) {
                    out.remove(i);
                }
            }
            if (more) {
                out.add(rect);
            }
        }
        return out;
    }

    static double[] part(double[] a, double[] b) {
        return new double[]{Math.max(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.min(a[3], b[3])};
    }

    public static double[] meet(double[] a, double[] b) {
        return Math.max(a[0], b[0]) < Math.min(a[1], b[1]) && Math.max(a[2], b[2]) < Math.min(a[3], b[3]) ? part(a, b) : null;
    }

    static double[][] meet(double[][] rects, double[] box) {
        List<double[]> out = new ArrayList<double[]>();
        for (double[] rect : rects) {
            double[] both = meet(rect, box);
            if (both != null) {
                out.add(both);
            }
        }
        return out.isEmpty() ? null : out.toArray(new double[0][]);
    }

    public static List<double[]> without(List<double[]> from, double[] cut) {
        List<double[]> out = new ArrayList<double[]>();
        for (double[] r : from) {
            double west = Math.max(r[0], Math.min(r[1], cut[0]));
            double east = Math.max(r[0], Math.min(r[1], cut[1]));
            double north = Math.max(r[2], Math.min(r[3], cut[2]));
            double south = Math.max(r[2], Math.min(r[3], cut[3]));
            for (double[] part : new double[][]{{r[0], west, r[2], r[3]}, {east, r[1], r[2], r[3]}, {west, east, r[2], north}, {west, east, south, r[3]}}) {
                if (part[1] - part[0] > NEAR && part[3] - part[2] > NEAR) {
                    out.add(part);
                }
            }
        }
        return out;
    }

    static boolean covered(double[] rect, List<double[]> covers) {
        return new Covers(covers).holds(rect);
    }

    static final class Covers {
        private final double[][] rects;
        private final int[] order;
        private final double widest;

        Covers(List<double[]> covers) {
            rects = covers.toArray(new double[0][]);
            order = IntStream.range(0, rects.length).boxed().sorted(Comparator.comparingDouble(i -> rects[i][0])).mapToInt(i -> i).toArray();
            widest = covers.stream().mapToDouble(rect -> rect[1] - rect[0]).max().orElse(0.0);
        }

        boolean holds(double[] rect) {
            int from = 0;
            int to = order.length;
            while (from < to) {
                int middle = (from + to) >>> 1;
                if (rects[order[middle]][0] < rect[0] - widest - NEAR) {
                    from = middle + 1;
                } else {
                    to = middle;
                }
            }
            int[] near = null;
            int count = 0;
            for (int i = from; i < order.length && rects[order[i]][0] <= rect[1]; i++) {
                if (touch(rect, rects[order[i]])) {
                    if (inside(rect, rects[order[i]])) {
                        return true;
                    }
                    near = near == null ? new int[4] : count == near.length ? Arrays.copyOf(near, 2 * count) : near;
                    near[count++] = order[i];
                }
            }
            if (count < 2) {
                return false;
            }
            Arrays.sort(near, 0, count);
            List<double[]> found = new ArrayList<double[]>(count);
            for (int i = 0; i < count; i++) {
                found.add(rects[near[i]]);
            }
            for (double[] cover : joined(found)) {
                if (inside(rect, cover)) {
                    return true;
                }
            }
            return false;
        }
    }

    static double[][] joined(List<double[]> rects) {
        double[][] all = rects.toArray(new double[0][]);
        int count = all.length;
        long[] changed = new long[count];
        long[] checked = new long[count];
        long now = 1L;
        boolean again = count > 1;
        while (again) {
            again = false;
            for (int i = 0; i < count; i++) {
                RunGroup.check();
                long since = checked[i];
                checked[i] = now;
                double[] a = all[i];
                for (int j = count - 1; j > i; j--) {
                    double[] b = all[j];
                    if (a[0] <= b[1] && b[0] <= a[1] && a[2] <= b[3] && b[2] <= a[3] && (changed[i] >= since || changed[j] >= since)) {
                        double[] one = one(a, b);
                        if (one != null) {
                            all[i] = a = one;
                            changed[i] = ++now;
                            count--;
                            System.arraycopy(all, j + 1, all, j, count - j);
                            System.arraycopy(changed, j + 1, changed, j, count - j);
                            System.arraycopy(checked, j + 1, checked, j, count - j);
                            again = true;
                        }
                    }
                }
                now++;
            }
        }
        return count == all.length ? all : Arrays.copyOf(all, count);
    }

    private static double[] one(double[] a, double[] b) {
        boolean x = same(a[0], b[0]) && same(a[1], b[1]);
        boolean z = same(a[2], b[2]) && same(a[3], b[3]);
        if (x || z) {
            return new double[]{Math.min(a[0], b[0]), Math.max(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[3], b[3])};
        }
        return inside(a, b) ? b : inside(b, a) ? a : null;
    }

    static boolean inside(double[] a, double[] b) {
        return a[0] >= b[0] - SAME && a[1] <= b[1] + SAME && a[2] >= b[2] - SAME && a[3] <= b[3] + SAME;
    }

    static boolean within(double[] a, double[] b, int axis) {
        return a[axis * 2] >= b[axis * 2] && a[axis * 2 + 1] <= b[axis * 2 + 1];
    }

    private static boolean same(double a, double b) {
        return Math.abs(a - b) < SAME;
    }
}
