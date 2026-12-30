package de.legoshi.parkourcalc.core.route.hop;

import java.util.Arrays;
import java.util.List;

final class ReachGround {

    private final double[] xs;
    private final double[] zs;
    private final boolean[][] solid;

    ReachGround(List<double[]> rects, double[] area) {
        double[] x = new double[2 * rects.size()];
        double[] z = new double[2 * rects.size()];
        for (int i = 0; i < rects.size(); i++) {
            double[] r = rects.get(i);
            x[2 * i] = Math.max(area[0], r[0]);
            x[2 * i + 1] = Math.min(area[1], r[1]);
            z[2 * i] = Math.max(area[2], r[2]);
            z[2 * i + 1] = Math.min(area[3], r[3]);
        }
        xs = distinct(x);
        zs = distinct(z);
        solid = new boolean[Math.max(0, xs.length - 1)][Math.max(0, zs.length - 1)];
        for (double[] r : rects) {
            for (int i = 0; i + 1 < xs.length; i++) {
                double mx = (xs[i] + xs[i + 1]) / 2.0;
                if (mx > r[0] - 1.0e-6 && mx < r[1] + 1.0e-6) {
                    for (int j = 0; j + 1 < zs.length; j++) {
                        double mz = (zs[j] + zs[j + 1]) / 2.0;
                        solid[i][j] |= mz > r[2] - 1.0e-6 && mz < r[3] + 1.0e-6;
                    }
                }
            }
        }
    }

    private static double[] distinct(double[] all) {
        Arrays.sort(all);
        int n = 0;
        for (double v : all) {
            if (n == 0 || v > all[n - 1] + 1.0e-6) {
                all[n++] = v;
            }
        }
        return Arrays.copyOf(all, n);
    }

    double[] around(double x, double z) {
        int i = at(xs, x);
        int j = at(zs, z);
        if (i < 0 || j < 0 || !solid[i][j]) {
            return null;
        }
        double[] a = grown(i, j, true);
        double[] b = grown(i, j, false);
        return least(a, x, z) >= least(b, x, z) ? a : b;
    }

    private static double least(double[] r, double x, double z) {
        return Math.min(Math.min(x - r[0], r[1] - x), Math.min(z - r[2], r[3] - z));
    }

    private double[] grown(int i, int j, boolean first) {
        int[] r = {i, i, j, j};
        for (int turn = 0; turn < 2; turn++) {
            if (first == (turn == 0)) {
                while (r[0] > 0 && full(r[0] - 1, r[0] - 1, r[2], r[3])) {
                    r[0]--;
                }
                while (r[1] + 1 < solid.length && full(r[1] + 1, r[1] + 1, r[2], r[3])) {
                    r[1]++;
                }
            } else {
                while (r[2] > 0 && full(r[0], r[1], r[2] - 1, r[2] - 1)) {
                    r[2]--;
                }
                while (r[3] + 1 < zs.length - 1 && full(r[0], r[1], r[3] + 1, r[3] + 1)) {
                    r[3]++;
                }
            }
        }
        return new double[]{xs[r[0]], xs[r[1] + 1], zs[r[2]], zs[r[3] + 1]};
    }

    private boolean full(int i0, int i1, int j0, int j1) {
        for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
                if (!solid[i][j]) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int at(double[] all, double v) {
        if (all.length < 2 || v <= all[0] || v >= all[all.length - 1]) {
            return -1;
        }
        int at = Arrays.binarySearch(all, v);
        return at >= 0 ? at : -at - 2;
    }
}
