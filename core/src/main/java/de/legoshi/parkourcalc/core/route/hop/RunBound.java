package de.legoshi.parkourcalc.core.route.hop;

import java.util.Arrays;

final class RunBound {

    private static final int MOST = 160;
    private static final double[] SOFT = {3.0e-2, 3.0e-3, 3.0e-4, 3.0e-5, 5.0e-6};
    private static final int STEPS = 30;
    private static final int HALVINGS = 30;
    private static final double HOLD = 0.01;
    private static final double SMALL = 1.0e-9;
    private static final double FIRST = 0.1;

    private final double[] push = new double[MOST];
    private final double[] kept = new double[MOST];
    private final double[][] box = new double[MOST + 1][];
    private final int[] at = new int[MOST + 1];
    private final double[][] gain = new double[MOST][MOST + 1];
    private int ticks;
    private int boxes;

    void begins(double[] rect) {
        ticks = 0;
        Arrays.fill(box, null);
        box[0] = rect;
    }

    boolean hasRoom(int more) {
        return ticks + more < MOST;
    }

    void moves(double most, double keeps) {
        push[ticks] = most;
        kept[ticks] = keeps;
        ticks++;
    }

    void inside(double[] rect) {
        box[ticks] = rect;
    }

    double misses(double enough) {
        gains();
        int n = 2 * boxes;
        double[] x = towardsTheEnd(new double[n]);
        double[] slope = new double[n];
        double[][] bend = new double[n][n];
        double[] step = new double[n];
        double[] trial = new double[n];
        double best = bound(x);
        for (double soft : SOFT) {
            double now = value(x, soft, slope, bend);
            for (int i = 0; i < STEPS && best <= enough && solves(bend, slope, step); i++) {
                double falls = 0.0;
                for (int k = 0; k < n; k++) {
                    falls += slope[k] * step[k];
                }
                double scale = falls > 1.0e-14 ? shortened(x, step, trial, soft, now, falls) : 0.0;
                if (scale == 0.0) {
                    break;
                }
                System.arraycopy(trial, 0, x, 0, n);
                now = value(x, soft, slope, bend);
                best = Math.max(best, bound(x));
                if (falls * scale < 1.0e-3 * soft * soft) {
                    break;
                }
            }
        }
        return best;
    }

    private double[] towardsTheEnd(double[] x) {
        double[] end = box[ticks];
        double dx = end[0] + end[1] - box[0][0] - box[0][1];
        double dz = end[2] + end[3] - box[0][2] - box[0][3];
        double far = Math.max(SMALL, Math.hypot(dx, dz));
        x[x.length - 2] = -FIRST * dx / far;
        x[x.length - 1] = -FIRST * dz / far;
        return x;
    }

    private double shortened(double[] x, double[] step, double[] trial, double soft, double now, double falls) {
        double scale = 1.0;
        for (int i = 0; i < HALVINGS; i++) {
            for (int k = 0; k < x.length; k++) {
                trial[k] = x[k] - scale * step[k];
            }
            if (value(trial, soft, null, null) <= now - 1.0e-4 * scale * falls) {
                return scale;
            }
            scale *= 0.5;
        }
        return 0.0;
    }

    private void gains() {
        boxes = 0;
        for (int t = 1; t <= ticks; t++) {
            if (box[t] != null) {
                at[boxes++] = t;
            }
        }
        for (int t = 0; t < ticks; t++) {
            double carried = 1.0;
            double sum = 0.0;
            int next = 0;
            for (int s = t + 1; s <= ticks; s++) {
                sum += carried;
                carried *= kept[s - 1];
                while (next < boxes && at[next] <= s) {
                    gain[t][next] = at[next] < s ? gain[t][next] : sum;
                    next++;
                }
            }
        }
    }

    private double bound(double[] x) {
        double size = Math.hypot(x[x.length - 2], x[x.length - 1]);
        return size < 1.0e-7 ? -1.0 : -value(x, 0.0, null, null) / size;
    }

    private double value(double[] x, double soft, double[] slope, double[][] bend) {
        int n = x.length;
        double sq = soft * soft;
        boolean bends = slope != null;
        double out = soft == 0.0 ? 0.0 : 0.5 * HOLD * (x[n - 2] * x[n - 2] + x[n - 1] * x[n - 1]);
        if (bends) {
            Arrays.fill(slope, 0.0);
            for (double[] row : bend) {
                Arrays.fill(row, 0.0);
            }
            for (int i = n - 2; i < n; i++) {
                slope[i] = HOLD * x[i];
                bend[i][i] = HOLD;
            }
        }
        for (int axis = 0; axis < 2; axis++) {
            out += rects(x, sq, slope, bend, axis);
        }
        int first = 0;
        for (int t = 0; t < ticks; t++) {
            while (at[first] <= t) {
                first++;
            }
            out += pushes(x, sq, slope, bend, t, first);
        }
        return out;
    }

    private double rects(double[] x, double sq, double[] slope, double[][] bend, int axis) {
        double out = 0.0;
        double sum = 0.0;
        for (int k = 0; k < boxes; k++) {
            int i = 2 * k + axis;
            double[] rect = box[at[k]];
            double middle = (rect[2 * axis] + rect[2 * axis + 1]) / 2.0;
            double half = (rect[2 * axis + 1] - rect[2 * axis]) / 2.0;
            double root = Math.sqrt(x[i] * x[i] + sq);
            out += middle * x[i] + half * root;
            sum += x[i];
            if (slope != null) {
                slope[i] += middle + half * x[i] / root;
                bend[i][i] += half * sq / (root * root * root) + SMALL;
            }
        }
        double middle = (box[0][2 * axis] + box[0][2 * axis + 1]) / 2.0;
        double half = (box[0][2 * axis + 1] - box[0][2 * axis]) / 2.0;
        double root = Math.sqrt(sum * sum + sq);
        if (slope != null) {
            double once = half * sum / root - middle;
            double twice = half * sq / (root * root * root);
            for (int k = 0; k < boxes; k++) {
                slope[2 * k + axis] += once;
                for (int m = 0; m <= k; m++) {
                    bend[2 * k + axis][2 * m + axis] += twice;
                }
            }
        }
        return out + half * root - middle * sum;
    }

    private double pushes(double[] x, double sq, double[] slope, double[][] bend, int t, int first) {
        double[] own = gain[t];
        double wx = 0.0;
        double wz = 0.0;
        for (int k = first; k < boxes; k++) {
            wx += own[k] * x[2 * k];
            wz += own[k] * x[2 * k + 1];
        }
        double root = Math.sqrt(wx * wx + wz * wz + sq);
        if (slope != null) {
            double each = push[t] / root;
            double ux = wx / root;
            double uz = wz / root;
            double xx = each * (1.0 - ux * ux);
            double xz = -each * ux * uz;
            double zz = each * (1.0 - uz * uz);
            for (int k = first; k < boxes; k++) {
                double gx = own[k];
                slope[2 * k] += push[t] * ux * gx;
                slope[2 * k + 1] += push[t] * uz * gx;
                double[] rowX = bend[2 * k];
                double[] rowZ = bend[2 * k + 1];
                for (int m = first; m <= k; m++) {
                    double both = gx * own[m];
                    rowX[2 * m] += xx * both;
                    if (m < k) {
                        rowX[2 * m + 1] += xz * both;
                    }
                    rowZ[2 * m] += xz * both;
                    rowZ[2 * m + 1] += zz * both;
                }
            }
        }
        return push[t] * root;
    }

    private static boolean solves(double[][] rows, double[] right, double[] out) {
        int n = right.length;
        for (int i = 0; i < n; i++) {
            double[] row = rows[i];
            double left = row[i];
            for (int j = 0; j < i; j++) {
                double sum = row[j];
                for (int k = 0; k < j; k++) {
                    sum -= row[k] * rows[j][k];
                }
                row[j] = sum / rows[j][j];
                left -= row[j] * row[j];
            }
            row[i] = Math.sqrt(left > 0.0 ? left : 1.0e-12);
        }
        for (int i = 0; i < n; i++) {
            double sum = right[i];
            for (int k = 0; k < i; k++) {
                sum -= rows[i][k] * out[k];
            }
            out[i] = sum / rows[i][i];
        }
        for (int i = n - 1; i >= 0; i--) {
            double sum = out[i];
            for (int k = i + 1; k < n; k++) {
                sum -= rows[k][i] * out[k];
            }
            out[i] = sum / rows[i][i];
        }
        return !Double.isNaN(out[0]);
    }
}
