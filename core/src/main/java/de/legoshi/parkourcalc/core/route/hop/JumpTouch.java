package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class JumpTouch {

    public interface Places {
        List<double[]> floors(double[] rect, double height);

        boolean hangs(int x, int y, int z);
    }

    private static final double AROUND = 1.6;
    private static final double ABOVE = 1.3;
    private static final double BELOW = 1.3;
    private static final double NEAR = 1.0e-3;
    private static final double CLIMB = 0.1176;
    private static final double ROOM = 6.0;
    private static final int MOST_SITES = 400;
    private static final double SAME = 1.0e-6;

    private static final class Site {
        final double[][] rects;
        final double height;
        final boolean hangs;
        final int[] cell;

        Site(double[][] rects, double height, boolean hangs, int[] cell) {
            this.rects = rects;
            this.height = height;
            this.hangs = hangs;
            this.cell = cell;
        }
    }

    private final JumpProof proof;
    private final Places places;
    private final FastWorld[] worlds;
    private final double fastest;
    private final double rise;
    private final int parts;
    private final List<Site> sites = new ArrayList<Site>();

    JumpTouch(JumpProof proof, Places places, FastWorld[] worlds, double fastest, double rise, int parts) {
        this.proof = proof;
        this.places = places;
        this.worlds = worlds;
        this.fastest = fastest;
        this.rise = rise;
        this.parts = parts;
    }

    boolean lands(double[][] floor, double height, int[] ladder, double[][] goal, double goalHeight, boolean hangs, int extra, BooleanSupplier over) {
        double[][] from = ladder == null ? floor : new double[][]{{ladder[0], ladder[0] + 1.0, ladder[2], ladder[2] + 1.0}};
        sites.add(new Site(from, height, ladder != null, ladder));
        sites.add(new Site(goal, goalHeight, hangs, null));
        gathers(from, height, goal, goalHeight);
        if (sites.size() == 2) {
            return false;
        }
        if (sites.size() > MOST_SITES) {
            return true;
        }
        int n = sites.size();
        double[][] legs = new double[n][n];
        for (int a = 0; a < n; a++) {
            for (int b = 0; b < n; b++) {
                legs[a][b] = a == b || b == 0 || a == 1 ? Double.POSITIVE_INFINITY : ticks(sites.get(a), sites.get(b));
            }
        }
        double most = least(sites.get(0), sites.get(1)) + extra;
        legs[0][1] = Double.POSITIVE_INFINITY;
        boolean[][] asked = new boolean[n][n];
        while (true) {
            List<Integer> way = way(legs, most);
            if (way.isEmpty()) {
                return false;
            }
            boolean open = true;
            for (int i = way.size() - 1; i > 0 && open; i--) {
                int a = way.get(i - 1);
                int b = way.get(i);
                if (!asked[a][b]) {
                    if (over.getAsBoolean()) {
                        return true;
                    }
                    asked[a][b] = true;
                    double real = asks(sites.get(a), sites.get(b));
                    open = real <= legs[a][b];
                    legs[a][b] = Math.max(legs[a][b], real);
                }
            }
            if (open) {
                return true;
            }
        }
    }

    private double asks(Site a, Site b) {
        if (walks(a, b)) {
            return 0.0;
        }
        int out = a.cell != null ? proof.leastTicks(a.cell[0], a.cell[1], a.cell[2], b.rects, b.height, b.hangs, parts) : proof.leastTicks(a.rects, a.height, 0.0, b.rects, b.height, b.hangs, parts);
        return out == JumpProof.NEVER ? Double.POSITIVE_INFINITY : 0.0;
    }

    private static List<Integer> way(double[][] legs, double most) {
        int n = legs.length;
        double[] far = new double[n];
        int[] by = new int[n];
        boolean[] done = new boolean[n];
        Arrays.fill(far, Double.POSITIVE_INFINITY);
        far[0] = 0.0;
        while (true) {
            int at = -1;
            for (int i = 0; i < n; i++) {
                if (!done[i] && far[i] <= most && (at < 0 || far[i] < far[at])) {
                    at = i;
                }
            }
            if (at < 0) {
                return Collections.emptyList();
            }
            if (at == 1) {
                List<Integer> out = new ArrayList<Integer>();
                for (int i = 1; i != 0; i = by[i]) {
                    out.add(0, i);
                }
                out.add(0, 0);
                return out;
            }
            done[at] = true;
            for (int i = 0; i < n; i++) {
                if (far[at] + legs[at][i] < far[i]) {
                    far[i] = far[at] + legs[at][i];
                    by[i] = at;
                }
            }
        }
    }

    private static boolean walks(Site a, Site b) {
        double up = b.height - a.height;
        return gap(a, b) <= NEAR && (a.hangs || b.hangs ? up <= 1.0 + NEAR && up >= -1.0 - NEAR : Math.abs(up) <= MovementRules.STEP_HEIGHT + NEAR);
    }

    private double ticks(Site a, Site b) {
        double top = a.height + (a.hangs ? 1.0 : 0.0);
        if (b.height - top > rise) {
            return Double.POSITIVE_INFINITY;
        }
        if (walks(a, b)) {
            return a.hangs && b.height > a.height ? (b.height - a.height) / CLIMB / 2.0 : 1.0;
        }
        return least(a, b);
    }

    static double falls(double from, double to) {
        return ROOM + Math.sqrt(2.0 * Math.max(0.0, from - to) / MovementRules.GRAVITY);
    }

    private double least(Site a, Site b) {
        double drop = a.height - b.height - (b.hangs ? 1.0 : 0.0);
        double fall = drop <= 0.0 ? b.height > a.height ? 4.0 : 1.0 : Math.sqrt(2.0 * drop / MovementRules.GRAVITY);
        return Math.max(fall, gap(a, b) / fastest);
    }

    private static double gap(Site a, Site b) {
        double out = Double.POSITIVE_INFINITY;
        for (double[] p : a.rects) {
            for (double[] q : b.rects) {
                out = Math.min(out, Math.hypot(Math.max(0.0, Math.max(q[0] - p[1], p[0] - q[1])), Math.max(0.0, Math.max(q[2] - p[3], p[2] - q[3]))));
            }
        }
        return out;
    }

    private void gathers(double[][] from, double height, double[][] goal, double goalHeight) {
        double[] to = HopRects.hull(goal);
        double[] near = null;
        double best = Double.POSITIVE_INFINITY;
        for (double[] rect : from) {
            double far = Math.hypot(Math.max(0.0, Math.max(to[0] - rect[1], rect[0] - to[1])), Math.max(0.0, Math.max(to[2] - rect[3], rect[2] - to[3])));
            if (far < best) {
                best = far;
                near = rect;
            }
        }
        double west = Math.min(near[0], to[0]) - AROUND;
        double east = Math.max(near[1], to[1]) + AROUND;
        double north = Math.min(near[2], to[2]) - AROUND;
        double south = Math.max(near[3], to[3]) + AROUND;
        double low = Math.min(height, goalHeight) - BELOW;
        double high = Math.max(height, goalHeight) + ABOVE;
        for (int x = (int) Math.floor(west); x <= (int) Math.floor(east); x++) {
            for (int z = (int) Math.floor(north); z <= (int) Math.floor(south); z++) {
                for (int y = (int) Math.floor(low) - 2; y <= (int) Math.floor(high); y++) {
                    for (int i = 0; i < worlds.length; i++) {
                        BlockKind kind = worlds[i].at(x, y, z);
                        if (i == 0 || !kind.equals(worlds[0].at(x, y, z))) {
                            gathers(kind, x, y, z, low, high);
                        }
                    }
                }
            }
        }
    }

    private void gathers(BlockKind kind, int x, int y, int z, double low, double high) {
        for (int i = 0; i < kind.boxCount; i++) {
            double top = y + kind.boxes[6 * i + 4];
            if (top >= low && top <= high) {
                double[][] rects = unknown(kind.grown(i, x, z), top);
                if (rects.length > 0) {
                    sites.add(new Site(rects, top, false, null));
                }
            }
        }
        if (y + 1.0 >= low && y <= high && kind.has(BlockKind.LADDER) && !places.hangs(x, y, z)) {
            sites.add(new Site(new double[][]{{x, x + 1.0, z, z + 1.0}}, y, true, new int[]{x, y, z}));
        }
    }

    private double[][] unknown(double[] rect, double top) {
        List<double[]> out = new ArrayList<double[]>();
        out.add(rect);
        for (double[] floor : places.floors(rect, top)) {
            out = without(out, floor, SAME);
        }
        for (int x = (int) Math.floor(rect[0]) - 1; x <= (int) Math.floor(rect[1]) + 1; x++) {
            for (int z = (int) Math.floor(rect[2]) - 1; z <= (int) Math.floor(rect[3]) + 1; z++) {
                for (int y = (int) Math.floor(top) - 1; y <= (int) Math.floor(top + MovementRules.HEIGHT) && !out.isEmpty(); y++) {
                    BlockKind kind = worlds[0].at(x, y, z);
                    boolean stays = kind.boxCount > 0;
                    for (int i = 1; i < worlds.length && stays; i++) {
                        stays = worlds[i].at(x, y, z).equals(kind);
                    }
                    for (int i = 0; i < kind.boxCount && stays; i++) {
                        if (y + kind.boxes[6 * i + 1] < top + MovementRules.HEIGHT - NEAR && y + kind.boxes[6 * i + 4] > top + NEAR) {
                            out = without(out, kind.grown(i, x, z), SAME);
                        }
                    }
                }
            }
        }
        return out.toArray(new double[0][]);
    }

    static List<double[]> without(List<double[]> rects, double[] cut, double by) {
        List<double[]> out = new ArrayList<double[]>();
        for (double[] r : rects) {
            double west = Math.max(r[0], cut[0] - by);
            double east = Math.min(r[1], cut[1] + by);
            double north = Math.max(r[2], cut[2] - by);
            double south = Math.min(r[3], cut[3] + by);
            if (west >= east || north >= south) {
                out.add(r);
                continue;
            }
            for (double[] rest : new double[][]{{r[0], west, r[2], r[3]}, {east, r[1], r[2], r[3]}, {west, east, r[2], north}, {west, east, south, r[3]}}) {
                if (rest[1] - rest[0] > SAME && rest[3] - rest[2] > SAME) {
                    out.add(rest);
                }
            }
        }
        return out;
    }
}
