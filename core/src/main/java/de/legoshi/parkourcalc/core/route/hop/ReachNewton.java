package de.legoshi.parkourcalc.core.route.hop;

import java.util.Arrays;

final class ReachNewton {

    private static final double SOFT = 1.0e-5;
    private static final int ROUNDS = 40;
    private static final int HALVINGS = 30;
    private static final double SETTLED = 1.0e-8;

    private int rows;
    private int sources;
    private int disks;
    private double ease;
    private int[] axis = new int[0];
    private double[][] coef = new double[0][0];
    private double[] room;
    private int[] origin = new int[0];
    private double[][] half;
    private double[] cost;
    private final double[][] pull = new double[2][];
    private final double[][] made = new double[2][];
    private double[][] bend;
    private double[][] low;
    private double[] slope;
    private double[] next;
    private double[] y;
    private double[] step;
    private double[] held;
    private int[] at;
    private int[] some;
    private boolean[] free;

    void fits(int many, int wide) {
        if (axis.length < many || origin.length < wide) {
            int n = Math.max(axis.length, many + 8);
            int m = Math.max(origin.length, wide);
            axis = new int[n];
            coef = new double[n][m];
            room = new double[n];
            origin = new int[m];
            half = new double[2][m];
            cost = new double[m];
            for (int side = 0; side < 2; side++) {
                pull[side] = new double[m];
                made[side] = new double[m];
            }
            bend = new double[n][n];
            low = new double[n][n];
            slope = new double[n];
            next = new double[n];
            y = new double[n];
            step = new double[n];
            held = new double[n];
            at = new int[n];
            some = new int[n];
            free = new boolean[n];
        }
    }

    void takes(ReachCone.Row[] all, double[][] full, double[] rooms, int wide, int lastDisk, double[][] radius, double firstX, double firstZ, double[] price) {
        rows = all.length;
        sources = 0;
        for (int i = 0; i < rows; i++) {
            axis[i] = all[i].axis;
            room[i] = rooms[i];
        }
        for (int q = 1; q < lastDisk; q++) {
            adds(all, full, q, radius[0][q], radius[1][q], price[q]);
        }
        disks = sources;
        adds(all, full, 0, firstX, firstZ, price[0]);
        for (int q = lastDisk; q < wide; q++) {
            adds(all, full, q, radius[0][q], radius[1][q], price[q]);
        }
    }

    private void adds(ReachCone.Row[] all, double[][] full, int q, double x, double z, double price) {
        if (x <= 0.0 && z <= 0.0) {
            return;
        }
        boolean used = false;
        for (int i = 0; i < rows; i++) {
            double c = full[i][q] * all[i].sign;
            coef[i][sources] = c;
            used |= c != 0.0;
        }
        if (used) {
            origin[sources] = q;
            half[0][sources] = x;
            half[1][sources] = z;
            cost[sources++] = price;
        }
    }

    void gives(double[][] out, int wide) {
        for (int side = 0; side < 2; side++) {
            Arrays.fill(out[side], 0, wide, 0.0);
            for (int q = 0; q < sources; q++) {
                out[side][origin[q]] = made[side][q];
            }
        }
    }

    double off() {
        double out = 0.0;
        for (int i = 0; i < rows; i++) {
            out = Math.max(out, dot(coef[i], made[axis[i]]) - room[i]);
        }
        return out;
    }

    private double dot(double[] a, double[] b) {
        double s0 = 0.0;
        double s1 = 0.0;
        double s2 = 0.0;
        double s3 = 0.0;
        int q = 0;
        for (; q + 3 < sources; q += 4) {
            s0 += a[q] * b[q];
            s1 += a[q + 1] * b[q + 1];
            s2 += a[q + 2] * b[q + 2];
            s3 += a[q + 3] * b[q + 3];
        }
        for (; q < sources; q++) {
            s0 += a[q] * b[q];
        }
        return s0 + s1 + (s2 + s3);
    }

    private void sum(double[] by) {
        Arrays.fill(pull[0], 0, sources, 0.0);
        Arrays.fill(pull[1], 0, sources, 0.0);
        for (int i = 0; i < rows; i++) {
            if (by[i] != 0.0) {
                adds(pull[axis[i]], coef[i], -by[i]);
            }
        }
    }

    private void adds(double[] to, double[] c, double w) {
        for (int q = 0; q < sources; q++) {
            to[q] += w * c[q];
        }
    }

    private double exact(double[] by) {
        double out = 0.0;
        double size = 0.0;
        for (int i = 0; i < rows; i++) {
            out += by[i] * room[i];
            size += by[i];
        }
        double[] px = pull[0];
        double[] pz = pull[1];
        for (int q = 0; q < disks; q++) {
            out += half[0][q] * Math.sqrt(px[q] * px[q] + pz[q] * pz[q]);
        }
        for (int q = disks; q < sources; q++) {
            out += half[0][q] * Math.abs(px[q]) + half[1][q] * Math.abs(pz[q]);
        }
        return out + 1.0e-9 * size;
    }

    private double value(double[] by) {
        double out = 0.0;
        for (int i = 0; i < rows; i++) {
            out += by[i] * room[i] + SOFT * ease * by[i] * by[i] / 2.0;
        }
        double[] px = pull[0];
        double[] pz = pull[1];
        for (int q = 0; q < disks; q++) {
            out += smooth(Math.sqrt(px[q] * px[q] + pz[q] * pz[q]) * half[0][q], cost[q]);
        }
        for (int q = disks; q < sources; q++) {
            out += smooth(Math.abs(px[q]) * half[0][q], cost[q]) + smooth(Math.abs(pz[q]) * half[1][q], cost[q]);
        }
        return out;
    }

    private static double smooth(double full, double cost) {
        return full >= cost ? full - cost / 2.0 : full * full / (2.0 * cost);
    }

    private void makes() {
        for (int q = 0; q < disks; q++) {
            double x = pull[0][q];
            double z = pull[1][q];
            double r = half[0][q];
            double g = Math.sqrt(x * x + z * z);
            double by = g * r >= cost[q] ? r / g : r * r / cost[q];
            made[0][q] = x * by;
            made[1][q] = z * by;
        }
        for (int side = 0; side < 2; side++) {
            for (int q = disks; q < sources; q++) {
                double g = pull[side][q];
                double r = half[side][q];
                made[side][q] = Math.abs(g) * r >= cost[q] ? Math.copySign(r, g) : g * r * r / cost[q];
            }
        }
    }

    private void bends(int count) {
        for (int i = 0; i < count; i++) {
            Arrays.fill(bend[at[i]], 0, rows, 0.0);
            bend[at[i]][at[i]] = SOFT * ease;
        }
        for (int q = 0; q < sources; q++) {
            double x = pull[0][q];
            double z = pull[1][q];
            double hx = half[0][q];
            double xx;
            double zz;
            double xz = 0.0;
            if (q < disks) {
                double g = Math.sqrt(x * x + z * z);
                if (g * hx >= cost[q]) {
                    double s = hx / (g * g * g);
                    xx = s * z * z;
                    zz = s * x * x;
                    xz = -s * x * z;
                } else {
                    xx = hx * hx / cost[q];
                    zz = xx;
                }
            } else {
                double hz = half[1][q];
                xx = Math.abs(x) * hx >= cost[q] ? 0.0 : hx * hx / cost[q];
                zz = Math.abs(z) * hz >= cost[q] ? 0.0 : hz * hz / cost[q];
            }
            if (xx == 0.0 && zz == 0.0) {
                continue;
            }
            int n = 0;
            for (int i = 0; i < count; i++) {
                double c = coef[at[i]][q];
                if (c != 0.0) {
                    some[n] = at[i];
                    held[n++] = c;
                }
            }
            for (int i = 0; i < n; i++) {
                boolean ix = axis[some[i]] == 0;
                double toX = held[i] * (ix ? xx : xz);
                double toZ = held[i] * (ix ? xz : zz);
                double[] row = bend[some[i]];
                for (int j = 0; j <= i; j++) {
                    row[some[j]] += held[j] * (axis[some[j]] == 0 ? toX : toZ);
                }
            }
        }
    }

    private int lists() {
        int n = 0;
        for (int i = 0; i < rows; i++) {
            if (free[i]) {
                at[n++] = i;
            }
        }
        return n;
    }

    private void solves(int n) {
        for (int i = 0; i < n; i++) {
            double[] from = bend[at[i]];
            double[] li = low[i];
            for (int j = 0; j <= i; j++) {
                double s = from[at[j]];
                double[] lj = low[j];
                for (int k = 0; k < j; k++) {
                    s -= li[k] * lj[k];
                }
                li[j] = i == j ? Math.sqrt(Math.max(s, 1.0e-14)) : s / lj[j];
            }
            double s = slope[at[i]];
            for (int k = 0; k < i; k++) {
                s -= li[k] * y[k];
            }
            y[i] = s / li[i];
        }
        Arrays.fill(step, 0, rows, 0.0);
        for (int i = n - 1; i >= 0; i--) {
            double s = y[i];
            for (int k = i + 1; k < n; k++) {
                s -= low[k][i] * step[at[k]];
            }
            step[at[i]] = s / low[i][i];
        }
    }

    boolean refutes(double[] by, double ease) {
        this.ease = ease;
        sum(by);
        double now = value(by);
        for (int round = 0; round < ROUNDS; round++) {
            if (exact(by) < 0.0) {
                return true;
            }
            makes();
            double worst = 0.0;
            for (int i = 0; i < rows; i++) {
                slope[i] = room[i] + SOFT * ease * by[i] - dot(coef[i], made[axis[i]]);
                free[i] = by[i] > 0.0 || slope[i] < 0.0;
                worst = Math.max(worst, free[i] ? Math.abs(slope[i]) : 0.0);
            }
            int count = lists();
            if (worst < SETTLED || count == 0) {
                break;
            }
            bends(count);
            for (boolean again = true; again && count > 0; ) {
                solves(count);
                again = false;
                for (int i = 0; i < rows; i++) {
                    if (free[i] && by[i] <= 0.0 && step[i] > 0.0) {
                        free[i] = false;
                        again = true;
                    }
                }
                count = again ? lists() : count;
            }
            if (count == 0) {
                break;
            }
            double value = moves(by, now);
            if (!(value < now - 1.0e-15)) {
                sum(by);
                makes();
                break;
            }
            now = value;
        }
        return false;
    }

    private double moves(double[] by, double now) {
        double longest = 0.0;
        double known = 0.2;
        for (int i = 0; i < rows; i++) {
            longest = Math.max(longest, free[i] ? Math.abs(step[i]) : 0.0);
            known = Math.max(known, by[i]);
        }
        double size = Math.min(1.0, 4.0 * known / Math.max(1.0e-30, longest));
        for (int halvings = 0; halvings < HALVINGS; halvings++) {
            double lead = 0.0;
            for (int i = 0; i < rows; i++) {
                next[i] = free[i] ? Math.max(0.0, by[i] - size * step[i]) : by[i];
                lead += slope[i] * (next[i] - by[i]);
            }
            sum(next);
            double value = value(next);
            if (value <= now + 1.0e-4 * lead && lead < 0.0) {
                System.arraycopy(next, 0, by, 0, rows);
                return value;
            }
            if (lead <= 0.0 && lead > -1.0e-15) {
                break;
            }
            double first = size;
            for (int i = 0; lead > 0.0 && i < rows; i++) {
                if (free[i] && by[i] > 0.0 && step[i] * first > by[i]) {
                    first = by[i] / step[i];
                }
            }
            size = first < size ? first : size / 2.0;
        }
        return now;
    }
}
