package de.legoshi.parkourcalc.core.route.hop;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class HopDesk {

    static final int MOST = 420;
    private static final double[] PARTS = {0.3, 0.15, 0.07, 0.03, 0.01, 0.003};
    private static final double START = 0.1;
    private static final double INSIDE = 0.97;
    private static final double LONGEST = 1.0 / INSIDE;
    private static final double CENTRED = 0.9;
    private static final double CALM = 0.1;
    private static final double ROUGH = 0.5;
    private static final double LEAN = 0.05;
    private static final double SETTLED = 1.0;
    private static final double AIMED = 0.1;
    private static final double HALFWAY = 0.5;
    private static final double SLOWER = 0.2;
    private static final double LOST = 1.0e-9;
    private static final double SURE = 1.0e-3;
    private static final double SAME = 1.0e-8;
    private static final double ROUND = 1.0e-14;
    private static final double PRESSED = 2.0e-5;
    private static final int MOST_STEPS = 50;
    private static final double NONE = Double.POSITIVE_INFINITY;

    final int most;
    int ticks;
    final double[] push;
    final double[][] drag;
    final double[][] more;
    final double[][] pin;
    final double[][] toward;
    final double[][] cap;
    final double[][] edge;
    final double[][] side;
    final double[][] low;
    final double[][] high;
    final double[][] nextLow;
    final double[][] nextHigh;
    final HopCarry[] carry;
    final double[][] at;
    final double[][] speed;
    final double[][] input;
    final double[][] aim;
    final double[][] chord;
    final double[] far;
    final double[][] worth;
    boolean refuted;
    int warm;
    double fair = Double.NaN;
    int settled;
    double margin;
    long steps;

    private static final int ROWS = 12;

    private final boolean[] isZ;
    private final boolean[] slants;
    private final double[] slantX;
    private final double[] slantZ;
    private final double[] onAt;
    private final double[] onSpeed;
    private final double[] onInput;
    private final double[] sign;
    private final double[] limit;
    private final double[] room;
    private final double[] over;
    private final double[] force;
    private final double[] pull;
    private final int[] first;
    private final int[] free;
    private final double[] gain;
    private final double[] turnX;
    private final double[] turnZ;
    private final double[] round;
    private final double[] bend;
    private final double[] arc;
    private final double[] flex;
    private final double[] inner;
    private final boolean[] plain;
    private double lid;
    private double up;
    private double gap;
    private boolean listed;

    HopDesk(int most) {
        this.most = most;
        push = new double[most];
        drag = new double[2][most];
        more = new double[2][most];
        pin = new double[2][most];
        toward = new double[2][most];
        cap = new double[2][most];
        edge = new double[2][most];
        side = new double[2][most];
        low = new double[2][most + 1];
        high = new double[2][most + 1];
        nextLow = new double[2][most + 1];
        nextHigh = new double[2][most + 1];
        carry = new HopCarry[most + 1];
        at = new double[2][most + 1];
        speed = new double[2][most + 1];
        input = new double[2][most];
        aim = new double[2][most];
        chord = new double[2][most];
        far = new double[most];
        worth = new double[2][most + 1];
        isZ = new boolean[ROWS * (most + 1)];
        slants = new boolean[ROWS * (most + 1)];
        slantX = new double[ROWS * (most + 1)];
        slantZ = new double[ROWS * (most + 1)];
        onAt = new double[ROWS * (most + 1)];
        onSpeed = new double[ROWS * (most + 1)];
        onInput = new double[ROWS * (most + 1)];
        sign = new double[ROWS * (most + 1)];
        limit = new double[ROWS * (most + 1)];
        room = new double[ROWS * (most + 1)];
        over = new double[ROWS * (most + 1)];
        force = new double[ROWS * (most + 1)];
        pull = new double[ROWS * (most + 1)];
        first = new int[most + 2];
        free = new int[most + 1];
        gain = new double[ROWS * most];
        turnX = new double[most];
        turnZ = new double[most];
        round = new double[most];
        bend = new double[most];
        arc = new double[most];
        flex = new double[most];
        inner = new double[most];
        plain = new boolean[most];
    }

    void clear(int count) {
        ticks = count;
        Arrays.fill(far, 0, count, Double.NaN);
        Arrays.fill(carry, 0, count + 1, null);
        for (int axis = 0; axis < 2; axis++) {
            Arrays.fill(more[axis], 0, count, 0.0);
            Arrays.fill(pin[axis], 0, count, Double.NaN);
            Arrays.fill(cap[axis], 0, count, Double.NaN);
            Arrays.fill(edge[axis], 0, count, Double.NaN);
            Arrays.fill(low[axis], 0, count + 1, -NONE);
            Arrays.fill(high[axis], 0, count + 1, NONE);
            Arrays.fill(nextLow[axis], 0, count + 1, -NONE);
            Arrays.fill(nextHigh[axis], 0, count + 1, NONE);
        }
    }

    private void list() {
        int count = 0;
        for (int i = 0; i <= ticks; i++) {
            first[i] = count;
            if (i < ticks) {
                plain[i] = true;
                for (int axis = 0; axis < 2; axis++) {
                    if (pinned(axis, i)) {
                        plain[i] = false;
                        row(count++, axis, 1.0, 1.0, push[i], toward[axis][i], pin[axis][i] - more[axis][i] + toward[axis][i] * PRESSED);
                    } else if (edge[axis][i] == edge[axis][i]) {
                        row(count++, axis, 0.0, 1.0, push[i], side[axis][i], edge[axis][i] - more[axis][i]);
                        if (drag[axis][i] == 0.0) {
                            row(count++, axis, 0.0, 1.0, push[i], -side[axis][i], -edge[axis][i] - more[axis][i]);
                        }
                    }
                    plain[i] &= !capped(axis, i);
                }
                plain[i] &= !arced(i);
            }
            free[i] = count;
            for (int axis = 0; axis < 2 && i > 0; axis++) {
                count = pair(count, axis, 0.0, low[axis][i], high[axis][i]);
                count = pair(count, axis, 1.0, nextLow[axis][i], nextHigh[axis][i]);
            }
            for (int side = 0; carry[i] != null && side < carry[i].sides.length; side++) {
                double[] rim = carry[i].sides[side];
                row(count, 0, 1.0, carry[i].far, 0.0, -1.0, rim[2]);
                slantX[count] = rim[0];
                slantZ[count] = rim[1];
                slants[count++] = true;
            }
        }
        first[ticks + 1] = count;
    }

    private int pair(int count, int axis, double onSpeed, double least, double most) {
        int out = count;
        if (least > -NONE) {
            row(out++, axis, 1.0, onSpeed, 0.0, 1.0, least);
        }
        if (most < NONE) {
            row(out++, axis, 1.0, onSpeed, 0.0, -1.0, most);
        }
        return out;
    }

    private void row(int k, int axis, double at, double speed, double input, double way, double least) {
        isZ[k] = axis == 1;
        slants[k] = false;
        onAt[k] = at;
        onSpeed[k] = speed;
        onInput[k] = input;
        sign[k] = way;
        limit[k] = way * least;
    }

    private double slanted(int k, double x, double z, double vx, double vz) {
        return slantX[k] * (x + onSpeed[k] * vx) + slantZ[k] * (z + onSpeed[k] * vz);
    }

    private double rooms() {
        double least = NONE;
        for (int i = 0; i <= ticks; i++) {
            for (int k = first[i]; k < first[i + 1]; k++) {
                int axis = isZ[k] ? 1 : 0;
                double value = slants[k] ? slanted(k, at[0][i], at[1][i], speed[0][i], speed[1][i])
                        : onAt[k] * at[axis][i] + onSpeed[k] * speed[axis][i] + (i < ticks ? onInput[k] * input[axis][i] : 0.0);
                room[k] = sign[k] * value - limit[k];
                least = Math.min(least, room[k]);
            }
        }
        return least;
    }

    double bound() {
        return bound(true);
    }

    private double bound(boolean tells) {
        double all = 0.0;
        double sum = 0.0;
        double atX = 0.0;
        double atZ = 0.0;
        double speedX = 0.0;
        double speedZ = 0.0;
        double[] dragX = drag[0];
        double[] dragZ = drag[1];
        double[] moreX = more[0];
        double[] moreZ = more[1];
        for (int i = ticks; i >= 0; i--) {
            double inX = 0.0;
            double inZ = 0.0;
            if (i < ticks && plain[i]) {
                speedX = atX + dragX[i] * speedX;
                speedZ = atZ + dragZ[i] * speedZ;
                sum += speedX * moreX[i] + speedZ * moreZ[i];
                inX = speedX * push[i];
                inZ = speedZ * push[i];
            } else if (i < ticks) {
                double byX = atX + drag[0][i] * speedX;
                double byZ = atZ + drag[1][i] * speedZ;
                sum += pinned(0, i) ? atX * pin[0][i] : capped(0, i) ? byX * cap[0][i] : byX * more[0][i];
                sum += pinned(1, i) ? atZ * pin[1][i] : capped(1, i) ? byZ * cap[1][i] : byZ * more[1][i];
                speedX = pinned(0, i) || capped(0, i) ? 0.0 : byX;
                speedZ = pinned(1, i) || capped(1, i) ? 0.0 : byZ;
                atX = pinned(0, i) ? 0.0 : atX;
                atZ = pinned(1, i) ? 0.0 : atZ;
                inX = speedX * push[i];
                inZ = speedZ * push[i];
            }
            for (int k = first[i]; k < first[i + 1]; k++) {
                double by = force[k] * sign[k];
                all += force[k];
                sum -= force[k] * limit[k];
                if (slants[k]) {
                    atX += by * slantX[k];
                    atZ += by * slantZ[k];
                    speedX += by * slantX[k] * onSpeed[k];
                    speedZ += by * slantZ[k] * onSpeed[k];
                } else if (isZ[k]) {
                    atZ += by * onAt[k];
                    speedZ += by * onSpeed[k];
                    inZ += by * onInput[k];
                } else {
                    atX += by * onAt[k];
                    speedX += by * onSpeed[k];
                    inX += by * onInput[k];
                }
            }
            if (i < ticks && arced(i)) {
                inX += arc[i] * chord[0][i];
                inZ += arc[i] * chord[1][i];
                sum -= arc[i] * far[i];
            }
            sum += Math.sqrt(inX * inX + inZ * inZ);
            worth[0][i] = speedX;
            worth[1][i] = speedZ;
        }
        for (int i = 0; tells && i <= ticks; i++) {
            worth[0][i] /= all;
            worth[1][i] /= all;
        }
        sum += atX * at[0][0] + speedX * speed[0][0] + atZ * at[1][0] + speedZ * speed[1][0];
        return all > 0.0 ? sum / all : NONE;
    }

    double[] weight() {
        double[] out = new double[ticks + 1];
        double top = 0.0;
        for (int i = 0; i <= ticks; i++) {
            for (int k = first[i]; k < first[i + 1]; k++) {
                out[i] += force[k];
            }
            top = Math.max(top, out[i]);
        }
        for (int i = 0; i <= ticks; i++) {
            out[i] /= top;
        }
        return out;
    }

    double[][] proof(double least) {
        Arrays.fill(arc, 0, ticks, 0.0);
        int count = first[ticks + 1];
        double[] kept = new double[count];
        double top = 0.0;
        for (int k = 0; k < count; k++) {
            kept[k] = force[k];
            top = Math.max(top, kept[k]);
        }
        boolean holds = false;
        for (int part = 0; part < PARTS.length && !holds; part++) {
            for (int k = 0; k < count; k++) {
                force[k] = kept[k] < PARTS[part] * top ? 0.0 : kept[k];
            }
            holds = bound() < least;
        }
        if (!holds) {
            return null;
        }
        for (int k = count - 1; k >= 0; k--) {
            double was = force[k];
            if (was > 0.0) {
                force[k] = 0.0;
                force[k] = bound() < least ? 0.0 : was;
            }
        }
        double spare = least - bound();
        List<double[]> out = new ArrayList<double[]>();
        double last = 0.0;
        settled = 0;
        for (int i = 0; i <= ticks; i++) {
            for (int k = first[i]; k < first[i + 1]; k++) {
                if (force[k] > 0.0) {
                    last = Math.max(last, k < free[i] ? i + 1 : i);
                    settled = Math.max(settled, k < free[i] ? i + 1 : onSpeed[k] == 0.0 ? i - 1 : i);
                    if (k >= free[i] && onSpeed[k] == 0.0) {
                        out.add(new double[]{isZ[k] ? 1 : 0, i, sign[k], limit[k] - spare});
                    }
                }
            }
        }
        out.add(0, new double[]{last});
        return out.toArray(new double[0][]);
    }

    private boolean reuses(double enough) {
        for (int axis = 0; axis < 2; axis++) {
            Arrays.fill(input[axis], warm, ticks, 0.0);
        }
        for (int i = warm; i < ticks; i++) {
            if (pinned(0, i) || pinned(1, i) || capped(0, i) || capped(1, i)) {
                return false;
            }
        }
        roll();
        if (warm < ticks) {
            double[] by = new double[2];
            for (int axis = 0; axis < 2; axis++) {
                double x = 0.0;
                double v = 0.0;
                for (int i = warm; i < ticks; i++) {
                    v += push[i];
                    x += v;
                    v *= drag[axis][i];
                }
                double least = low[axis][ticks];
                double top = high[axis][ticks];
                double wants = at[axis][ticks];
                double aims = top - least > 0.1 ? Math.max(least + 0.05, Math.min(top - 0.05, wants)) : 0.5 * (least + top);
                by[axis] = (aims - wants) / x;
            }
            double far = Math.sqrt(by[0] * by[0] + by[1] * by[1]);
            if (!(far <= 1.2)) {
                return false;
            }
            for (int i = warm; i < ticks; i++) {
                input[0][i] = by[0] / Math.max(1.0, far);
                input[1][i] = by[1] / Math.max(1.0, far);
            }
            roll();
        }
        list();
        listed = true;
        margin = rooms();
        return margin >= enough;
    }

    boolean widest(double most, double enough, double least) {
        listed = false;
        if (warm > 0 && reuses(enough)) {
            return true;
        }
        for (int i = 0; i < ticks; i++) {
            for (int axis = 0; axis < 2; axis++) {
                input[axis][i] = arced(i) ? chord[axis][i] * (1.0 + far[i]) * 0.5 : i < warm ? 0.95 * input[axis][i] : 0.0;
            }
        }
        roll();
        if (!listed) {
            list();
        }
        if (warm > 0) {
            margin = Math.min(most, rooms()) - 0.03;
            double all = 1.0 / (most - margin);
            for (int k = 0; k < first[ticks + 1]; k++) {
                all += 1.0 / (room[k] - margin);
            }
            spread(1.0 / all, most);
        } else {
            margin = Math.min(most, rooms()) - 1.0;
            spread(START, most);
        }
        double best = NONE;
        double share = CALM;
        for (int step = 0; step < MOST_STEPS; step++) {
            steps++;
            double mu = share * gap;
            back(mu, 0.0, most);
            double moved = forward(mu, most, true);
            if (margin >= enough) {
                return true;
            }
            if (moved != moved) {
                break;
            }
            best = Math.min(best, bound(false));
            if (best < least) {
                refuted = true;
                return false;
            }
            if (best < 0.0 && margin >= fair || best < fair && margin >= least) {
                return true;
            }
            if (Math.min(best, most) - margin < Math.max(SAME, SURE * Math.abs(margin))) {
                break;
            }
            share = moved > CENTRED ? CALM : ROUGH;
        }
        return margin >= least;
    }

    void lean(double kept, double finest) {
        margin = kept;
        list();
        rooms();
        spread(LEAN * SETTLED, NONE);
        double share = 1.0;
        for (int step = 0; step < MOST_STEPS; step++) {
            steps++;
            double mu = Math.max(finest, share * gap);
            back(mu, LEAN, NONE);
            double moved = forward(mu, NONE, false);
            if (moved != moved || moved > CENTRED && mu <= finest) {
                return;
            }
            if (mu < LEAN * AIMED) {
                aims();
            }
            share = moved > HALFWAY ? CALM : SLOWER;
        }
    }

    private void aims() {
        for (int i = 0; i < ticks; i++) {
            double far = Math.sqrt(input[0][i] * input[0][i] + input[1][i] * input[1][i]);
            if (far > LOST) {
                aim[0][i] = input[0][i] / far;
                aim[1][i] = input[1][i] / far;
            }
        }
    }

    private void spread(double mu, double most) {
        int count = first[ticks + 1];
        for (int k = 0; k < count; k++) {
            over[k] = 1.0 / (room[k] - margin);
            force[k] = mu * over[k];
        }
        for (int i = 0; i < ticks; i++) {
            inner[i] = 1.0 / Math.max(ROUND, 1.0 - input[0][i] * input[0][i] - input[1][i] * input[1][i]);
            round[i] = mu * inner[i];
            arc[i] = arced(i) ? mu / inside(i) : 0.0;
        }
        lid = mu / (most - margin);
        gap = mu;
    }

    private boolean arced(int i) {
        return far[i] == far[i];
    }

    private double inside(int i) {
        return chord[0][i] * input[0][i] + chord[1][i] * input[1][i] - far[i];
    }

    private boolean capped(int axis, int i) {
        return cap[axis][i] == cap[axis][i];
    }

    void roll() {
        for (int axis = 0; axis < 2; axis++) {
            double[] x = at[axis];
            double[] v = speed[axis];
            for (int i = 0; i < ticks; i++) {
                if (pinned(axis, i)) {
                    x[i + 1] = pin[axis][i];
                    v[i + 1] = 0.0;
                } else {
                    double w = capped(axis, i) ? cap[axis][i] : v[i] + push[i] * input[axis][i] + more[axis][i];
                    x[i + 1] = x[i] + w;
                    v[i + 1] = w * drag[axis][i];
                }
            }
        }
    }

    private boolean pinned(int axis, int i) {
        return pin[axis][i] == pin[axis][i];
    }

    private void back(double mu, double lean, double most) {
        double[] dragX = drag[0];
        double[] dragZ = drag[1];
        double[] inputX = input[0];
        double[] inputZ = input[1];
        double xx = 0.0;
        double xz = 0.0;
        double xa = 0.0;
        double xb = 0.0;
        double xm = 0.0;
        double zz = 0.0;
        double za = 0.0;
        double zb = 0.0;
        double zm = 0.0;
        double aa = 0.0;
        double ab = 0.0;
        double am = 0.0;
        double bb = 0.0;
        double bm = 0.0;
        double mm = most < NONE ? lid / (most - margin) : 0.0;
        double qx = 0.0;
        double qz = 0.0;
        double qa = 0.0;
        double qb = 0.0;
        double qm = most < NONE ? mu / (most - margin) - 1.0 : -1.0;
        for (int i = ticks; i >= 0; i--) {
            double huu = 0.0;
            double huw = 0.0;
            double hww = 0.0;
            double ru = 0.0;
            double rw = 0.0;
            double ux = 0.0;
            double uz = 0.0;
            double ua = 0.0;
            double ub = 0.0;
            double um = 0.0;
            double wx = 0.0;
            double wz = 0.0;
            double wa = 0.0;
            double wb = 0.0;
            double wm = 0.0;
            if (i < ticks) {
                double fx = dragX[i];
                double fz = dragZ[i];
                double c = push[i];
                double nxa = xx + fx * xa;
                double nzb = zz + fz * zb;
                aa = nxa + fx * (xa + fx * aa);
                bb = nzb + fz * (zb + fz * bb);
                double nza = xz + fx * za;
                double nxb = xz + fz * xb;
                ab = nxb + fx * (za + fz * ab);
                am = xm + fx * am;
                bm = zm + fz * bm;
                qa = qx + fx * qa;
                qb = qz + fz * qb;
                xa = nxa;
                za = nza;
                xb = nxb;
                zb = nzb;
                if (!plain[i]) {
                    double kx = pinned(0, i) ? 0.0 : 1.0;
                    double kz = pinned(1, i) ? 0.0 : 1.0;
                    double lx = capped(0, i) ? 0.0 : kx;
                    double lz = capped(1, i) ? 0.0 : kz;
                    xa *= lx;
                    za *= lx * kz;
                    xb *= lz * kx;
                    zb *= lz;
                    ab *= lx * lz;
                    aa *= lx;
                    bb *= lz;
                    am *= lx;
                    bm *= lz;
                    qa *= lx;
                    qb *= lz;
                    xx *= kx;
                    xz *= kx * kz;
                    xm *= kx;
                    zz *= kz;
                    zm *= kz;
                    qx *= kx;
                    qz *= kz;
                }
                ux = c * xa;
                uz = c * za;
                ua = c * aa;
                ub = c * ab;
                um = c * am;
                wx = c * xb;
                wz = c * zb;
                wa = ub;
                wb = c * bb;
                wm = c * bm;
                double x = inputX[i];
                double z = inputZ[i];
                double t = inner[i];
                double g = 2.0 * mu * t;
                double r2 = 2.0 * round[i];
                double h = 2.0 * r2 * t;
                huu = c * ua + r2 + h * x * x;
                huw = c * ub + h * x * z;
                hww = c * wb + r2 + h * z * z;
                ru = c * qa + g * x;
                rw = c * qb + g * z;
                if (lean > 0.0) {
                    ru -= lean * aim[0][i];
                    rw -= lean * aim[1][i];
                }
                if (!plain[i] && arced(i)) {
                    double r = 1.0 / inside(i);
                    double w = arc[i] * r;
                    ru -= mu * r * chord[0][i];
                    rw -= mu * r * chord[1][i];
                    huu += w * chord[0][i] * chord[0][i];
                    huw += w * chord[0][i] * chord[1][i];
                    hww += w * chord[1][i] * chord[1][i];
                }
                for (int k = first[i]; k < free[i]; k++) {
                    double r = over[k];
                    double g1 = mu * r * sign[k];
                    double h1 = force[k] * r;
                    double n = -h1 * sign[k];
                    double onX = onAt[k];
                    double onU = onInput[k];
                    mm += h1;
                    qm += mu * r;
                    if (isZ[k]) {
                        zz += h1 * onX;
                        zb += h1 * onX;
                        bb += h1;
                        zm += n * onX;
                        bm += n;
                        qz -= g1 * onX;
                        qb -= g1;
                        wz += h1 * onU * onX;
                        wb += h1 * onU;
                        wm += n * onU;
                        hww += h1 * onU * onU;
                        rw -= g1 * onU;
                    } else {
                        xx += h1 * onX;
                        xa += h1 * onX;
                        aa += h1;
                        xm += n * onX;
                        am += n;
                        qx -= g1 * onX;
                        qa -= g1;
                        ux += h1 * onU * onX;
                        ua += h1 * onU;
                        um += n * onU;
                        huu += h1 * onU * onU;
                        ru -= g1 * onU;
                    }
                }
            }
            for (int k = free[i]; k < first[i + 1]; k++) {
                double r = over[k];
                double g = mu * r;
                double h = force[k] * r;
                double onV = onSpeed[k];
                mm += h;
                qm += g;
                g *= sign[k];
                double n = -h * sign[k];
                if (slants[k]) {
                    double nx = slantX[k];
                    double nz = slantZ[k];
                    double na = nx * onV;
                    double nb = nz * onV;
                    xx += h * nx * nx;
                    xz += h * nx * nz;
                    xa += h * nx * na;
                    xb += h * nx * nb;
                    xm += n * nx;
                    zz += h * nz * nz;
                    za += h * nz * na;
                    zb += h * nz * nb;
                    zm += n * nz;
                    aa += h * na * na;
                    ab += h * na * nb;
                    am += n * na;
                    bb += h * nb * nb;
                    bm += n * nb;
                    qx -= g * nx;
                    qz -= g * nz;
                    qa -= g * na;
                    qb -= g * nb;
                } else if (isZ[k]) {
                    zz += h;
                    zm += n;
                    qz -= g;
                    if (onV != 0.0) {
                        zb += h;
                        bb += h;
                        bm += n;
                        qb -= g;
                    }
                } else {
                    xx += h;
                    xm += n;
                    qx -= g;
                    if (onV != 0.0) {
                        xa += h;
                        aa += h;
                        am += n;
                        qa -= g;
                    }
                }
            }
            if (i < ticks) {
                double det = -1.0 / (huu * hww - huw * huw);
                double iu = hww * det;
                double ic = -huw * det;
                double iw = huu * det;
                double k0 = iu * ux + ic * wx;
                double k1 = iu * uz + ic * wz;
                double k2 = iu * ua + ic * wa;
                double k3 = iu * ub + ic * wb;
                double k4 = iu * um + ic * wm;
                double k5 = ic * ux + iw * wx;
                double k6 = ic * uz + iw * wz;
                double k7 = ic * ua + iw * wa;
                double k8 = ic * ub + iw * wb;
                double k9 = ic * um + iw * wm;
                double su = iu * ru + ic * rw;
                double sw = ic * ru + iw * rw;
                xx += ux * k0 + wx * k5;
                xz += ux * k1 + wx * k6;
                xa += ux * k2 + wx * k7;
                xb += ux * k3 + wx * k8;
                xm += ux * k4 + wx * k9;
                zz += uz * k1 + wz * k6;
                za += uz * k2 + wz * k7;
                zb += uz * k3 + wz * k8;
                zm += uz * k4 + wz * k9;
                aa += ua * k2 + wa * k7;
                ab += ua * k3 + wa * k8;
                am += ua * k4 + wa * k9;
                bb += ub * k3 + wb * k8;
                bm += ub * k4 + wb * k9;
                mm += um * k4 + wm * k9;
                qx += ux * su + wx * sw;
                qz += uz * su + wz * sw;
                qa += ua * su + wa * sw;
                qb += ub * su + wb * sw;
                qm += um * su + wm * sw;
                int o = 12 * i;
                gain[o] = k0;
                gain[o + 1] = k1;
                gain[o + 2] = k2;
                gain[o + 3] = k3;
                gain[o + 4] = k4;
                gain[o + 5] = k5;
                gain[o + 6] = k6;
                gain[o + 7] = k7;
                gain[o + 8] = k8;
                gain[o + 9] = k9;
                gain[o + 10] = su;
                gain[o + 11] = sw;
            }
        }
        up = -qm / mm;
    }

    private double forward(double mu, double most, boolean moves) {
        double rise = moves ? up : 0.0;
        double x = 0.0;
        double z = 0.0;
        double vx = 0.0;
        double vz = 0.0;
        double sum = rise;
        double longest = LONGEST;
        double shrinks = INSIDE;
        double lids = 0.0;
        if (most < NONE) {
            double r = 1.0 / (most - margin);
            lids = mu * r - lid + lid * r * rise;
            shrinks = Math.max(shrinks, -lids / lid);
            longest = rise * longest > most - margin ? (most - margin) / rise : longest;
        }
        for (int i = 0; i <= ticks; i++) {
            double tx = 0.0;
            double tz = 0.0;
            if (i < ticks) {
                int o = 12 * i;
                tx = gain[o + 10] + gain[o] * x + gain[o + 1] * z + gain[o + 2] * vx + gain[o + 3] * vz + gain[o + 4] * rise;
                tz = gain[o + 11] + gain[o + 5] * x + gain[o + 6] * z + gain[o + 7] * vx + gain[o + 8] * vz + gain[o + 9] * rise;
                turnX[i] = tx;
                turnZ[i] = tz;
                double tt = tx * tx + tz * tz;
                double ut = input[0][i] * tx + input[1][i] * tz;
                double inv = inner[i];
                sum += tt;
                if ((tt * longest + 2.0 * ut) * longest * inv > 1.0) {
                    double left = 1.0 / inv;
                    double root = Math.sqrt(ut * ut + tt * left);
                    longest = ut > 0.0 ? left / (ut + root) : (root - ut) / tt;
                }
                double by = (mu + 2.0 * round[i] * ut) * inv - round[i];
                bend[i] = by;
                if (-by > shrinks * round[i]) {
                    shrinks = -by / round[i];
                }
                if (!plain[i] && arced(i)) {
                    double in = chord[0][i] * tx + chord[1][i] * tz;
                    double inside = inside(i);
                    longest = in < 0.0 ? Math.min(longest, inside / -in) : longest;
                    flex[i] = (mu - arc[i] * in) / inside - arc[i];
                    shrinks = Math.max(shrinks, -flex[i] / arc[i]);
                }
                for (int k = first[i]; k < free[i]; k++) {
                    double by1 = sign[k] * (isZ[k] ? onAt[k] * z + vz + onInput[k] * tz : onAt[k] * x + vx + onInput[k] * tx) - rise;
                    double r = over[k];
                    if (-by1 * r * longest > 1.0) {
                        longest = -1.0 / (by1 * r);
                    }
                    double less1 = (mu - force[k] * by1) * r - force[k];
                    pull[k] = less1;
                    if (-less1 > shrinks * force[k]) {
                        shrinks = -less1 / force[k];
                    }
                }
            }
            for (int k = free[i]; k < first[i + 1]; k++) {
                double by = slants[k] ? slanted(k, x, z, vx, vz) : isZ[k] ? z : x;
                if (onSpeed[k] != 0.0 && !slants[k]) {
                    by += isZ[k] ? vz : vx;
                }
                by = sign[k] * by - rise;
                double r = over[k];
                double f = force[k];
                if (-by * r * longest > 1.0) {
                    longest = -1.0 / (by * r);
                }
                double fall = (mu - f * by) * r - f;
                pull[k] = fall;
                if (-fall > shrinks * f) {
                    shrinks = -fall / f;
                }
            }
            if (i < ticks) {
                double wx = vx + push[i] * tx;
                double wz = vz + push[i] * tz;
                if (!plain[i]) {
                    wx = capped(0, i) ? 0.0 : wx;
                    wz = capped(1, i) ? 0.0 : wz;
                    x = pinned(0, i) ? -wx : x;
                    z = pinned(1, i) ? -wz : z;
                    vx = pinned(0, i) ? 0.0 : wx * drag[0][i];
                    vz = pinned(1, i) ? 0.0 : wz * drag[1][i];
                } else {
                    vx = wx * drag[0][i];
                    vz = wz * drag[1][i];
                }
                x += wx;
                z += wz;
            }
        }
        double part = Math.min(1.0, INSIDE * longest);
        double less = INSIDE / shrinks;
        if (!(sum + part + less < NONE)) {
            return Double.NaN;
        }
        lid += less * lids;
        margin += part * rise;
        moves(part, less, most);
        return Math.min(part, less);
    }

    private void moves(double part, double less, double most) {
        double[] atX = at[0];
        double[] atZ = at[1];
        double[] speedX = speed[0];
        double[] speedZ = speed[1];
        double sum = 0.0;
        int count = first[ticks + 1] + ticks;
        double x = atX[0];
        double z = atZ[0];
        double vx = speedX[0];
        double vz = speedZ[0];
        for (int i = 0; i <= ticks; i++) {
            double u = 0.0;
            double w = 0.0;
            if (i < ticks) {
                u = input[0][i] + part * turnX[i];
                w = input[1][i] + part * turnZ[i];
                input[0][i] = u;
                input[1][i] = w;
                double left = Math.max(ROUND, 1.0 - u * u - w * w);
                inner[i] = 1.0 / left;
                double by = round[i] + less * bend[i];
                round[i] = by;
                sum += by * left;
                if (!plain[i] && arced(i)) {
                    arc[i] += less * flex[i];
                    sum += arc[i] * inside(i);
                    count++;
                }
                for (int k = first[i]; k < free[i]; k++) {
                    double value = isZ[k] ? onAt[k] * z + vz + onInput[k] * w : onAt[k] * x + vx + onInput[k] * u;
                    sum += renew(k, sign[k] * value - limit[k], less);
                }
            }
            for (int k = free[i]; k < first[i + 1]; k++) {
                double value = slants[k] ? slanted(k, x, z, vx, vz) : isZ[k] ? z : x;
                if (onSpeed[k] != 0.0 && !slants[k]) {
                    value += isZ[k] ? vz : vx;
                }
                sum += renew(k, sign[k] * value - limit[k], less);
            }
            if (i < ticks) {
                double byX = vx + push[i] * u + more[0][i];
                double byZ = vz + push[i] * w + more[1][i];
                if (plain[i]) {
                    x += byX;
                    z += byZ;
                    vx = byX * drag[0][i];
                    vz = byZ * drag[1][i];
                } else {
                    byX = capped(0, i) ? cap[0][i] : byX;
                    byZ = capped(1, i) ? cap[1][i] : byZ;
                    x = pinned(0, i) ? pin[0][i] : x + byX;
                    z = pinned(1, i) ? pin[1][i] : z + byZ;
                    vx = pinned(0, i) ? 0.0 : byX * drag[0][i];
                    vz = pinned(1, i) ? 0.0 : byZ * drag[1][i];
                }
                atX[i + 1] = x;
                atZ[i + 1] = z;
                speedX[i + 1] = vx;
                speedZ[i + 1] = vz;
            }
        }
        if (most < NONE) {
            sum += lid * (most - margin);
            count++;
        }
        gap = sum / count;
    }

    private double renew(int k, double value, double less) {
        double by = value - margin;
        double f = force[k] + less * pull[k];
        room[k] = value;
        over[k] = 1.0 / by;
        force[k] = f;
        return f * by;
    }
}
