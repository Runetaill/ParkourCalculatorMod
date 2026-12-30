package de.legoshi.parkourcalc.core.route.hop;

import java.util.Arrays;

final class ReachCone {

    static final int PLACE = 0;
    static final int THROUGH = 1;
    static final int MOTION = 2;

    static final class Row {
        final int kind;
        final int tick;
        final int axis;
        final double sign;
        final double most;

        Row(int kind, int tick, int axis, double sign, double most) {
            this.kind = kind;
            this.tick = tick;
            this.axis = axis;
            this.sign = sign;
            this.most = most;
        }
    }

    static final byte OPEN = 0;
    static final byte NEVER = 1;
    static final byte TAKEN = 2;

    private static final double PUSH_COST = 1.0e-3;
    private static final double START_COST = 1.0e-4;
    private static final double PLACE_COST = 1.0e-5;
    private static final double CUT_COST = 0.1;
    private static final double HIT_COST = 1.0;
    private static final double SOFT = 1.0e-5;
    private static final int ROUNDS = 40;

    final int ticks;
    final double[] push;
    final double[] drag;
    final double carry;
    final double cut;
    final int sources;
    final double[][] half;
    final double[][] mid;
    private final double[] cost;
    private double ease = 1.0;

    final byte[][] hit;
    final byte[][] cuts;
    final double[][] face;
    double[] start;
    Row[] rows = new Row[0];
    double[] weight = new double[0];
    boolean news = true;

    private double[][] coef = new double[0][];
    private double[] room = new double[0];
    final double[][] pull;
    final double[][] made;

    ReachCone(double[] push, double[] drag, double carry, double cut, double[] start, double loose) {
        this.ticks = push.length;
        this.push = push;
        this.drag = drag;
        this.carry = carry;
        this.cut = cut;
        this.start = start;
        this.sources = 2 + 4 * ticks;
        half = new double[2][sources];
        mid = new double[2][sources];
        cost = new double[sources];
        half[0][1] = carry;
        cost[1] = START_COST;
        cost[0] = PLACE_COST;
        for (int k = 0; k < ticks; k++) {
            half[0][2 + k] = push[k];
            cost[2 + k] = PUSH_COST;
            half[0][2 + ticks + k] = cut;
            cost[2 + ticks + k] = CUT_COST;
            half[0][2 + 2 * ticks + k] = 1.0;
            cost[2 + 2 * ticks + k] = HIT_COST;
            half[0][2 + 3 * ticks + k] = drag[k];
            cost[2 + 3 * ticks + k] = HIT_COST;
        }
        half[1] = half[0].clone();
        hit = new byte[2][ticks];
        cuts = new byte[2][ticks];
        face = new double[2][ticks];
        pull = new double[2][sources];
        made = new double[2][sources];
    }

    ReachCone(ReachCone o) {
        ticks = o.ticks;
        push = o.push;
        drag = o.drag;
        carry = o.carry;
        cut = o.cut;
        sources = o.sources;
        half = o.half;
        mid = o.mid;
        cost = o.cost;
        start = o.start;
        hit = new byte[][]{o.hit[0].clone(), o.hit[1].clone()};
        cuts = new byte[][]{o.cuts[0].clone(), o.cuts[1].clone()};
        face = new double[][]{o.face[0].clone(), o.face[1].clone()};
        rows = o.rows;
        weight = o.weight;
        pull = new double[2][sources];
        made = new double[2][sources];
    }

    ReachCone with(Row... more) {
        ReachCone out = new ReachCone(this);
        Row[] all = Arrays.copyOf(rows, rows.length + more.length);
        double[] by = Arrays.copyOf(weight, all.length);
        int n = rows.length;
        out.news = false;
        for (Row row : more) {
            int same = -1;
            for (int i = 0; i < n && same < 0; i++) {
                same = all[i].kind == row.kind && all[i].tick == row.tick && all[i].axis == row.axis && all[i].sign == row.sign ? i : -1;
            }
            if (same < 0) {
                all[n++] = row;
                out.news = true;
            } else if (row.most < all[same].most) {
                out.news |= row.most < all[same].most - 1.0e-9;
                all[same] = row;
            }
        }
        out.rows = Arrays.copyOf(all, n);
        out.weight = Arrays.copyOf(by, n);
        return out;
    }

    private double fill(int kind, int tick, int axis, double[] c) {
        Arrays.fill(c, 0.0);
        byte[] hits = hit[axis];
        byte[] stops = cuts[axis];
        if (kind == MOTION) {
            double left = 1.0;
            for (int s = tick - 1; s >= 0; s--) {
                if (hits[s] == TAKEN) {
                    return 0.0;
                }
                if (hits[s] == OPEN) {
                    c[2 + 3 * ticks + s] = left;
                }
                left *= drag[s];
                c[2 + s] = left;
                if (stops[s] == OPEN) {
                    c[2 + ticks + s] = left;
                }
                if (stops[s] == TAKEN) {
                    return 0.0;
                }
            }
            c[1] = left;
            return 0.0;
        }
        double after = 0.0;
        for (int s = tick - 1; s >= 0; s--) {
            boolean through = kind == THROUGH && s == tick - 1;
            if (!through && hits[s] == TAKEN) {
                return face[axis][s];
            }
            if (!through && hits[s] == OPEN) {
                c[2 + 2 * ticks + s] = 1.0;
                c[2 + 3 * ticks + s] = after;
            }
            after = 1.0 + drag[s] * after;
            c[2 + s] = after;
            if (stops[s] == OPEN) {
                c[2 + ticks + s] = after;
            }
            if (stops[s] == TAKEN) {
                after = 0.0;
            }
        }
        c[1] = after;
        c[0] = 1.0;
        return start[2 * axis] + half(axis, 0);
    }

    void strikes(int axis, int tick, double low, double high) {
        for (int part = 0; part < 2; part++) {
            int q = 2 + (2 + part) * ticks + tick;
            double by = part == 0 ? 1.0 : drag[tick];
            half[axis][q] = (high - low) / 2.0 * by;
            mid[axis][q] = (high + low) / 2.0 * by;
        }
    }

    private double half(int axis, int q) {
        return q == 0 ? (start[2 * axis + 1] - start[2 * axis]) / 2.0 : half[axis][q];
    }

    private double cost(int q) {
        return cost[q];
    }

    private void sum(double[] by) {
        Arrays.fill(pull[0], 0.0);
        Arrays.fill(pull[1], 0.0);
        for (int i = 0; i < rows.length; i++) {
            if (by[i] != 0.0) {
                double[] to = pull[rows[i].axis];
                double[] c = coef[i];
                double w = -by[i] * rows[i].sign;
                for (int q = 0; q < sources; q++) {
                    to[q] += w * c[q];
                }
            }
        }
    }

    private double exact(double[] by) {
        double out = 0.0;
        double size = 0.0;
        for (int i = 0; i < rows.length; i++) {
            out += by[i] * room[i];
            size += by[i];
        }
        for (int q = 0; q < sources; q++) {
            double x = pull[0][q];
            double z = pull[1][q];
            out += q > 0 && q < 2 + ticks ? half[0][q] * Math.sqrt(x * x + z * z) : half(0, q) * Math.abs(x) + half(1, q) * Math.abs(z);
        }
        return out + 1.0e-9 * size;
    }

    private double value(double[] by) {
        double out = 0.0;
        for (int i = 0; i < rows.length; i++) {
            out += by[i] * room[i] + SOFT * ease * by[i] * by[i] / 2.0;
        }
        for (int q = 0; q < sources; q++) {
            double x = pull[0][q];
            double z = pull[1][q];
            if (q >= 1 && q < 2 + ticks) {
                out += smooth(Math.sqrt(x * x + z * z), half[0][q], cost(q));
            } else {
                out += smooth(Math.abs(x), half(0, q), cost(q)) + smooth(Math.abs(z), half(1, q), cost(q));
            }
        }
        return out;
    }

    private static double smooth(double g, double r, double cost) {
        double full = g * r;
        return full >= cost ? full - cost / 2.0 : full * full / (2.0 * cost);
    }

    boolean refuted() {
        int n = rows.length;
        coef = new double[n][sources];
        room = new double[n];
        for (int i = 0; i < n; i++) {
            Row row = rows[i];
            room[i] = row.most - row.sign * (fill(row.kind, row.tick, row.axis, coef[i]) + dot(coef[i], mid[row.axis]));
        }
        for (ease = 1.0; ease > 1.0e-9; ease *= 0.01) {
            if (solved()) {
                return true;
            }
            double off = 0.0;
            for (int i = 0; i < n; i++) {
                off = Math.max(off, rows[i].sign * dot(coef[i], made[rows[i].axis]) - room[i]);
            }
            if (off < 5.0e-6) {
                return false;
            }
        }
        return inward();
    }

    private boolean inward() {
        int n = rows.length;
        double[] by = new double[n];
        double[] gap = new double[n];
        Arrays.fill(by, 0.05);
        Arrays.fill(gap, 0.5);
        double[][] at = new double[2][sources];
        double[][] hold = new double[2][sources];
        double[][] go = new double[2][sources];
        double[][] grad = new double[2][sources];
        double[][] xx = new double[2][sources];
        double[] xz = new double[sources];
        for (int q = 0; q < sources; q++) {
            hold[0][q] = 0.05;
            hold[1][q] = 0.05;
        }
        double[][] bend = new double[n][n];
        double[] right = new double[n];
        boolean[] free = new boolean[n];
        Arrays.fill(free, true);
        double last = 1.0;
        for (int round = 0; round < 60; round++) {
            sum(by);
            if (exact(by) < 0.0) {
                weight = by;
                return true;
            }
            double off = 0.0;
            double mean = 0.0;
            int parts = n;
            double[] miss = new double[n];
            for (int i = 0; i < n; i++) {
                double reach = 0.0;
                int axis = rows[i].axis;
                for (int q = 0; q < sources; q++) {
                    reach += coef[i][q] * at[axis][q] * half(axis, q);
                }
                miss[i] = room[i] - rows[i].sign * reach - gap[i];
                off = Math.max(off, rows[i].sign * reach - room[i]);
                mean += by[i] * gap[i];
            }
            for (int q = 0; q < sources; q++) {
                boolean disk = q >= 1 && q < 2 + ticks;
                for (int axis = 0; axis < (disk ? 1 : 2); axis++) {
                    mean += hold[axis][q] * slack(at, axis, q, disk);
                    parts++;
                }
            }
            mean /= parts;
            if (off < 4.0e-6 && mean < 1.0e-7) {
                break;
            }
            double aim = mean * (round < 2 ? 0.5 : last > 0.7 ? 0.1 : last > 0.3 ? 0.4 : 0.9);
            for (int i = 0; i < n; i++) {
                Arrays.fill(bend[i], 0.0);
                bend[i][i] = gap[i] / by[i];
                right[i] = -(miss[i] + gap[i] - aim / by[i]);
            }
            for (int q = 0; q < sources; q++) {
                boolean disk = q >= 1 && q < 2 + ticks;
                double r0 = half(0, q);
                double r1 = half(1, q);
                double x = at[0][q];
                double z = at[1][q];
                if (disk) {
                    double w = slack(at, 0, q, true);
                    double h = cost(q) + 2.0 * hold[0][q];
                    double f = 4.0 * hold[0][q] / w;
                    double a = h + f * x * x;
                    double b = f * x * z;
                    double d = h + f * z * z;
                    double det = a * d - b * b;
                    xx[0][q] = d / det;
                    xx[1][q] = a / det;
                    xz[q] = -b / det;
                    double gx = cost(q) * x + 2.0 * x * aim / w - pull[0][q] * r0;
                    double gz = cost(q) * z + 2.0 * z * aim / w - pull[1][q] * r0;
                    grad[0][q] = -(xx[0][q] * gx + xz[q] * gz);
                    grad[1][q] = -(xx[1][q] * gz + xz[q] * gx);
                } else {
                    for (int axis = 0; axis < 2; axis++) {
                        double u = at[axis][q];
                        double w = slack(at, axis, q, false);
                        double h = cost(q) + 2.0 * hold[axis][q] + 4.0 * hold[axis][q] / w * u * u;
                        xx[axis][q] = 1.0 / h;
                        double g = cost(q) * u + 2.0 * u * aim / w - pull[axis][q] * half(axis, q);
                        grad[axis][q] = -g / h;
                    }
                    xz[q] = 0.0;
                }
                double[] r = {r0, r1};
                for (int i = 0; i < n; i++) {
                    double ci = coef[i][q] * rows[i].sign * r[rows[i].axis];
                    if (ci == 0.0) {
                        continue;
                    }
                    right[i] += ci * grad[rows[i].axis][q];
                    for (int j = 0; j <= i; j++) {
                        double cj = coef[j][q] * rows[j].sign * r[rows[j].axis];
                        bend[i][j] += ci * cj * (rows[i].axis == rows[j].axis ? xx[rows[i].axis][q] : xz[q]);
                    }
                }
            }
            double[] more = solve(bend, right, free, n);
            double long0 = 1.0;
            double long1 = 1.0;
            for (int q = 0; q < sources; q++) {
                double px = 0.0;
                double pz = 0.0;
                for (int i = 0; i < n; i++) {
                    double w = -coef[i][q] * rows[i].sign * more[i];
                    if (rows[i].axis == 0) {
                        px += w;
                    } else {
                        pz += w;
                    }
                }
                px *= half(0, q);
                pz *= half(1, q);
                go[0][q] = grad[0][q] + xx[0][q] * px + xz[q] * pz;
                go[1][q] = grad[1][q] + xx[1][q] * pz + xz[q] * px;
                boolean disk = q >= 1 && q < 2 + ticks;
                if (disk) {
                    long0 = Math.min(long0, until(at[0][q], at[1][q], go[0][q], go[1][q]));
                } else {
                    long0 = Math.min(long0, Math.min(until(at[0][q], 0.0, go[0][q], 0.0), until(at[1][q], 0.0, go[1][q], 0.0)));
                }
            }
            double[] wide = new double[n];
            for (int i = 0; i < n; i++) {
                wide[i] = (aim - gap[i] * more[i]) / by[i] - gap[i];
                long0 = wide[i] < 0.0 ? Math.min(long0, -0.95 * gap[i] / wide[i]) : long0;
                long1 = more[i] < 0.0 ? Math.min(long1, -0.95 * by[i] / more[i]) : long1;
            }
            double[][] held = new double[2][sources];
            for (int q = 0; q < sources; q++) {
                boolean disk = q >= 1 && q < 2 + ticks;
                for (int axis = 0; axis < (disk ? 1 : 2); axis++) {
                    double w = slack(at, axis, q, disk);
                    double dw = -2.0 * at[axis][q] * go[axis][q] - (disk ? 2.0 * at[1][q] * go[1][q] : 0.0);
                    held[axis][q] = (aim - hold[axis][q] * dw) / w - hold[axis][q];
                    long1 = held[axis][q] < 0.0 ? Math.min(long1, -0.95 * hold[axis][q] / held[axis][q]) : long1;
                }
            }
            double size = Math.min(long0, long1);
            last = size;
            for (int i = 0; i < n; i++) {
                gap[i] += size * wide[i];
                by[i] += size * more[i];
            }
            for (int q = 0; q < sources; q++) {
                for (int axis = 0; axis < 2; axis++) {
                    at[axis][q] += size * go[axis][q];
                    hold[axis][q] += size * held[axis][q];
                }
            }
        }
        weight = by;
        for (int axis = 0; axis < 2; axis++) {
            for (int q = 0; q < sources; q++) {
                made[axis][q] = at[axis][q] * half(axis, q);
            }
        }
        return false;
    }

    private static double slack(double[][] at, int axis, int q, boolean disk) {
        double x = at[axis][q];
        double z = disk ? at[1][q] : 0.0;
        return Math.max(1.0e-14, 1.0 - x * x - z * z);
    }

    private static double until(double x, double z, double dx, double dz) {
        double a = dx * dx + dz * dz;
        if (a < 1.0e-30) {
            return 1.0;
        }
        double b = x * dx + z * dz;
        double c = 1.0 - x * x - z * z;
        return Math.min(1.0, 0.95 * c / (b + Math.sqrt(b * b + a * c)));
    }

    private boolean solved() {
        int n = rows.length;
        double[] by = weight.clone();
        double[] slope = new double[n];
        double[][] bend = new double[n][n];
        sum(by);
        double now = value(by);
        for (int round = 0; round < ROUNDS; round++) {
            for (int i = 0; i < n; i++) {
                if (by[i] > 0.0) {
                    if (exact(by) < 0.0) {
                        weight = by;
                        return true;
                    }
                    break;
                }
            }
            makes();
            double worst = 0.0;
            boolean[] free = new boolean[n];
            int count = 0;
            for (int i = 0; i < n; i++) {
                slope[i] = room[i] + SOFT * ease * by[i] - rows[i].sign * dot(coef[i], made[rows[i].axis]);
                free[i] = by[i] > 0.0 || slope[i] < 0.0;
                worst = Math.max(worst, free[i] ? Math.abs(slope[i]) : 0.0);
                count += free[i] ? 1 : 0;
            }
            if (worst < 1.0e-8 || count == 0) {
                break;
            }
            bends(free, bend);
            double[] step = solve(bend, slope, free, count);
            for (boolean again = true; again;) {
                again = false;
                for (int i = 0; i < n; i++) {
                    if (free[i] && by[i] <= 0.0 && step[i] > 0.0) {
                        free[i] = false;
                        count--;
                        again = true;
                    }
                }
                if (again && count > 0) {
                    step = solve(bend, slope, free, count);
                }
            }
            if (count == 0) {
                break;
            }
            double longest = 0.0;
            double known = 0.2;
            for (int i = 0; i < n; i++) {
                longest = Math.max(longest, free[i] ? Math.abs(step[i]) : 0.0);
                known = Math.max(known, by[i]);
            }
            double size = Math.min(1.0, 4.0 * known / Math.max(1.0e-30, longest));
            boolean moved = false;
            double lead = 0.0;
            for (int halvings = 0; halvings < 30; halvings++) {
                double[] next = new double[n];
                lead = 0.0;
                for (int i = 0; i < n; i++) {
                    next[i] = free[i] ? Math.max(0.0, by[i] - size * step[i]) : by[i];
                    lead += slope[i] * (next[i] - by[i]);
                }
                sum(next);
                double value = value(next);
                if (value <= now + 1.0e-4 * lead && lead < 0.0) {
                    by = next;
                    moved = value < now - 1.0e-15;
                    now = value;
                    break;
                }
                if (lead <= 0.0 && lead > -1.0e-15) {
                    break;
                }
                double first = size;
                for (int i = 0; lead > 0.0 && i < n; i++) {
                    if (free[i] && by[i] > 0.0 && step[i] * first > by[i]) {
                        first = by[i] / step[i];
                    }
                }
                size = first < size ? first : size / 2.0;
            }
            if (!moved) {
                sum(by);
                makes();
                break;
            }
        }
        weight = by;
        return false;
    }

    private void makes() {
        for (int q = 0; q < sources; q++) {
            double x = pull[0][q];
            double z = pull[1][q];
            if (q >= 1 && q < 2 + ticks) {
                double g = Math.sqrt(x * x + z * z);
                double by = g * half[0][q] >= cost(q) ? half[0][q] / g : half[0][q] * half[0][q] / cost(q);
                made[0][q] = x * by;
                made[1][q] = z * by;
            } else {
                made[0][q] = box(x, half(0, q), cost(q));
                made[1][q] = box(z, half(1, q), cost(q));
            }
        }
    }

    private static double box(double g, double r, double cost) {
        return r <= 0.0 ? 0.0 : Math.abs(g) * r >= cost ? Math.copySign(r, g) : g * r * r / cost;
    }

    private void bends(boolean[] free, double[][] bend) {
        int n = rows.length;
        for (int i = 0; i < n; i++) {
            Arrays.fill(bend[i], 0.0);
            bend[i][i] = SOFT * ease;
        }
        for (int q = 0; q < sources; q++) {
            double x = pull[0][q];
            double z = pull[1][q];
            double xx;
            double zz;
            double xz = 0.0;
            if (q >= 1 && q < 2 + ticks) {
                double g = Math.sqrt(x * x + z * z);
                if (g * half[0][q] >= cost(q)) {
                    double s = half[0][q] / (g * g * g);
                    xx = s * z * z;
                    zz = s * x * x;
                    xz = -s * x * z;
                } else {
                    xx = half[0][q] * half[0][q] / cost(q);
                    zz = xx;
                }
            } else {
                double hx = half(0, q);
                double hz = half(1, q);
                xx = Math.abs(x) * hx >= cost(q) ? 0.0 : hx * hx / cost(q);
                zz = Math.abs(z) * hz >= cost(q) ? 0.0 : hz * hz / cost(q);
            }
            if (xx == 0.0 && zz == 0.0) {
                continue;
            }
            for (int i = 0; i < n; i++) {
                double ci = free[i] ? coef[i][q] * rows[i].sign : 0.0;
                if (ci == 0.0) {
                    continue;
                }
                boolean ix = rows[i].axis == 0;
                for (int j = 0; j <= i; j++) {
                    double cj = free[j] ? coef[j][q] * rows[j].sign : 0.0;
                    if (cj != 0.0) {
                        boolean jx = rows[j].axis == 0;
                        bend[i][j] += ci * cj * (ix ? jx ? xx : xz : jx ? xz : zz);
                    }
                }
            }
        }
    }

    private static double[] solve(double[][] a, double[] slope, boolean[] free, int count) {
        int[] at = new int[count];
        int n = 0;
        for (int i = 0; i < free.length; i++) {
            if (free[i]) {
                at[n++] = i;
            }
        }
        double[][] l = new double[n][n];
        double[] y = new double[n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j <= i; j++) {
                double s = a[at[i]][at[j]];
                for (int k = 0; k < j; k++) {
                    s -= l[i][k] * l[j][k];
                }
                l[i][j] = i == j ? Math.sqrt(Math.max(s, 1.0e-14)) : s / l[j][j];
            }
            double s = slope[at[i]];
            for (int k = 0; k < i; k++) {
                s -= l[i][k] * y[k];
            }
            y[i] = s / l[i][i];
        }
        double[] out = new double[free.length];
        for (int i = n - 1; i >= 0; i--) {
            double s = y[i];
            for (int k = i + 1; k < n; k++) {
                s -= l[k][i] * out[at[k]];
            }
            out[at[i]] = s / l[i][i];
        }
        return out;
    }

    private static double dot(double[] a, double[] b) {
        double out = 0.0;
        for (int q = 0; q < a.length; q++) {
            out += a[q] * b[q];
        }
        return out;
    }

    double[] places(int axis) {
        double[] out = new double[ticks + 1];
        double[] c = new double[sources];
        for (int t = 0; t <= ticks; t++) {
            out[t] = fill(PLACE, t, axis, c) + dot(c, made[axis]) + dot(c, mid[axis]);
        }
        return out;
    }

    double motion(int axis, int tick) {
        double[] c = new double[sources];
        return fill(MOTION, tick, axis, c) + dot(c, made[axis]) + dot(c, mid[axis]);
    }

    double stops(int axis, int tick) {
        return cuts[axis][tick] == OPEN ? made[axis][2 + ticks + tick] : 0.0;
    }

    double strikes(int axis, int tick) {
        if (hit[axis][tick] != OPEN) {
            return 0.0;
        }
        int w = 2 + 2 * ticks + tick;
        return Math.max(Math.abs(made[axis][w] + mid[axis][w]), Math.abs(made[axis][w + ticks] + mid[axis][w + ticks]));
    }
}
