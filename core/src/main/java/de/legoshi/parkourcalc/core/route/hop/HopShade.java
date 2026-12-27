package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.Arrays;
import java.util.function.UnaryOperator;
import java.util.stream.IntStream;

public final class HopShade {

    private static final int LONGEST = 40;
    static final int WAYS = 4;
    private static final double DIAGONAL = Math.sqrt(2.0);
    private static final double FLAT = 1.0e-15;
    private static final double SAME = 1.0e-9;
    private static final double NEAR = 0.01;
    private static final int SPAN = 2 * WAYS;
    private static final double LEAD = 3.0;
    private static final double[] KEPT = IntStream.range(0, HopDesk.MOST).mapToDouble(ticks -> Math.pow(MovementRules.AIR_DRAG, ticks)).toArray();

    private static final ThreadLocal<Draft> DRAFT = ThreadLocal.withInitial(Draft::new);

    private static final class Draft {
        private double[] at = new double[64];
        private double[] speed = new double[64];
        private double[] cutAt = new double[64];
        private double[] cutSpeed = new double[64];
        private final char[] ends = new char[WAYS];
        private int count;

        private static Draft begin() {
            Draft out = DRAFT.get();
            out.count = 0;
            return out;
        }

        private void add(double q, double w) {
            if (count == at.length) {
                at = Arrays.copyOf(at, 2 * count);
                speed = Arrays.copyOf(speed, 2 * count);
            }
            at[count] = q;
            speed[count++] = w;
        }

        private void adds(HopShade from, double[] all, int way) {
            int half = from.half();
            for (int i = from.first(way), end = from.end(way); i < end; i++) {
                add(all[i], all[half + i]);
            }
            ends(way);
        }

        private void adds(int first, double q, double w) {
            if (count == first || Math.abs(q - at[count - 1]) + Math.abs(w - speed[count - 1]) > SAME) {
                add(q, w);
            }
        }

        private void ends(int way) {
            ends[way] = (char) count;
        }

        private void halves(int first, double limit, double sign) {
            int n = count - first;
            if (cutAt.length < n) {
                cutAt = new double[2 * n];
                cutSpeed = new double[2 * n];
            }
            double[] q = cutAt;
            double[] w = cutSpeed;
            System.arraycopy(at, first, q, 0, n);
            System.arraycopy(speed, first, w, 0, n);
            count = first;
            for (int i = 0; i < n; i++) {
                int j = i + 1 == n ? 0 : i + 1;
                double here = sign * q[i] - limit;
                double next = sign * q[j] - limit;
                if (here >= 0.0) {
                    add(q[i], w[i]);
                }
                if (here >= 0.0 != next >= 0.0) {
                    double part = here / (here - next);
                    add(q[i] + part * (q[j] - q[i]), w[i] + part * (w[j] - w[i]));
                }
            }
        }

        private boolean cuts(int first, double low, double high) {
            for (int side = 0; side < 2; side++) {
                double limit = side == 0 ? low : -high;
                double sign = side == 0 ? 1.0 : -1.0;
                int inside = 0;
                for (int i = first; i < count; i++) {
                    inside += sign * at[i] >= limit ? 1 : 0;
                }
                if (inside == 0) {
                    return false;
                }
                if (inside < count - first) {
                    halves(first, limit, sign);
                }
            }
            return true;
        }
    }

    private final double slack;
    private final double[] bounds = new double[SPAN];
    private final HopShade source;
    private final UnaryOperator<HopShade> made;
    private volatile double[] all;
    private boolean stays;
    private final char end0;
    private final char end1;
    private final char end2;
    private final char end3;

    private HopShade(Draft from, double slack) {
        this(from, slack, null, null);
    }

    private HopShade(Draft from, double slack, HopShade source, UnaryOperator<HopShade> made) {
        this.slack = slack;
        this.source = source;
        this.made = made;
        int n = from.count;
        double[] out = new double[2 * n];
        System.arraycopy(from.at, 0, out, 0, n);
        System.arraycopy(from.speed, 0, out, n, n);
        for (int way = 0, i = 0; way < WAYS; way++) {
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (int end = from.ends[way]; i < end; i++) {
                low = Math.min(low, from.at[i]);
                high = Math.max(high, from.at[i]);
            }
            bounds[way] = low;
            bounds[WAYS + way] = high;
        }
        all = out;
        end0 = from.ends[0];
        end1 = from.ends[1];
        end2 = from.ends[2];
        end3 = from.ends[3];
    }

    void rests() {
        if (made != null) {
            all = null;
        }
    }

    HopShade stays() {
        stays = true;
        return this;
    }

    private HopShade then(Draft out, UnaryOperator<HopShade> step) {
        UnaryOperator<HopShade> first = made;
        return stays || first == null ? new HopShade(out, slack, this, step) : new HopShade(out, slack, source, from -> step.apply(first.apply(from)));
    }

    private double[] made() {
        double[] out = all;
        return out == null ? made.apply(source).made() : out;
    }

    HopShade(double x, double z, double vx, double vz) {
        this(x, z, vx, vz, 0.0);
    }

    HopShade(double x, double z, double vx, double vz, double slack) {
        this(point(x, z, vx, vz), slack);
    }

    HopShade(double[] box, double fastest) {
        this(filled(box, fastest), 0.0);
    }

    private static Draft point(double x, double z, double vx, double vz) {
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            out.add(along(way, x, z), along(way, vx, vz));
            out.ends(way);
        }
        return out;
    }

    private static Draft filled(double[] box, double fastest) {
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            double low = low(way, box);
            double high = high(way, box);
            double v = way < 2 ? fastest : fastest * DIAGONAL;
            out.add(low, -v);
            out.add(high, -v);
            out.add(high, v);
            out.add(low, v);
            out.ends(way);
        }
        return out;
    }

    int first(int way) {
        return way == 0 ? 0 : way == 1 ? end0 : way == 2 ? end1 : end2;
    }

    int end(int way) {
        return way == 0 ? end0 : way == 1 ? end1 : way == 2 ? end2 : end3;
    }

    int half() {
        return end3;
    }

    double[] corners() {
        double[] out = all;
        if (out == null) {
            out = made();
            all = out;
        }
        return out;
    }

    private static double along(int way, double x, double z) {
        return way == 0 ? x : way == 1 ? z : way == 2 ? x + z : x - z;
    }

    static double low(int way, double[] box) {
        return way == 0 ? box[0] : way == 1 ? box[2] : way == 2 ? box[0] + box[2] : box[0] - box[3];
    }

    static double high(int way, double[] box) {
        return way == 0 ? box[1] : way == 1 ? box[3] : way == 2 ? box[1] + box[3] : box[1] - box[2];
    }

    double least(int way) {
        return bounds[way];
    }

    double most(int way) {
        return bounds[WAYS + way];
    }

    double fastest(int way) {
        double out = 0.0;
        double[] all = corners();
        int half = half();
        for (int i = first(way), end = end(way); i < end; i++) {
            out = Math.max(out, Math.abs(all[half + i]));
        }
        return out;
    }

    boolean spans(HopShade other) {
        for (int way = 0; way < WAYS; way++) {
            if (least(way) < other.least(way) - NEAR || most(way) > other.most(way) + NEAR) {
                return false;
            }
        }
        return true;
    }

    boolean inside(HopShade other) {
        if (!spans(other)) {
            return false;
        }
        for (int way = 0; way < WAYS; way++) {
            if (!other.holds(way, this)) {
                return false;
            }
        }
        return true;
    }

    private boolean holds(int way, HopShade other) {
        double[] q = corners();
        double[] a = other.corners();
        int first = first(way);
        int end = end(way);
        int half = half();
        int from = other.first(way);
        int to = other.end(way);
        int apart = other.half();
        double area = 0.0;
        for (int i = first, j = end - 1; i < end; j = i++) {
            area += (q[j] - q[first]) * (q[half + i] - q[half + first]) - (q[i] - q[first]) * (q[half + j] - q[half + first]);
        }
        double turn = area < 0.0 ? -1.0 : 1.0;
        for (int i = first, j = end - 1; i < end; j = i++) {
            double x = (q[i] - q[j]) * turn;
            double v = (q[half + i] - q[half + j]) * LEAD * turn;
            double least = -NEAR * Math.sqrt(x * x + v * v);
            for (int k = from; k < to; k++) {
                if (x * (a[apart + k] - q[half + j]) * LEAD - v * (a[k] - q[j]) < least) {
                    return false;
                }
            }
        }
        return true;
    }

    private static int full(double left) {
        return left <= 0.0 ? 0 : (int) Math.ceil(left / MovementRules.LADDER_SPEED - SAME);
    }

    double[] box() {
        return new double[]{least(0), most(0), least(1), most(1)};
    }

    boolean reaches(double[] box, double lead, double push) {
        double[] all = corners();
        int half = half();
        for (int way = 0; way < WAYS; way++) {
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (int i = first(way), end = end(way); i < end; i++) {
                double v = all[i] + lead * all[half + i];
                low = Math.min(low, v);
                high = Math.max(high, v);
            }
            double wide = way < 2 ? push : push * DIAGONAL;
            if (low - wide > high(way, box) || high + wide < low(way, box)) {
                return false;
            }
        }
        return true;
    }

    void spans(double lead, double push, double[] out) {
        double[] all = corners();
        int half = half();
        for (int way = 0; way < WAYS; way++) {
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (int i = first(way), end = end(way); i < end; i++) {
                double v = all[i] + lead * all[half + i];
                low = Math.min(low, v);
                high = Math.max(high, v);
            }
            double wide = way < 2 ? push : push * DIAGONAL;
            out[2 * way] = low - wide;
            out[2 * way + 1] = high + wide;
        }
    }

    static double kept(int ticks) {
        return KEPT[ticks];
    }

    static double gained(int ticks) {
        return MovementRules.SPRINT_AIR_PUSH * (1.0 - KEPT[ticks]) / (1.0 - MovementRules.AIR_DRAG) * MovementRules.AIR_DRAG;
    }

    int presses(int way, double sign, double wall, double lead, double push, int ticks) {
        double[] all = corners();
        double kept = KEPT[ticks];
        int best = LONGEST;
        int half = half();
        for (int i = first(way), end = end(way); i < end; i++) {
            double q = sign * (all[i] + lead * all[half + i]) + push;
            double v = sign * all[half + i] * kept + gained(ticks);
            double left = sign * wall - q;
            int k = 0;
            while (left > 0.0 && v + MovementRules.SPRINT_AIR_PUSH < MovementRules.LADDER_SPEED && k + full(left) < best) {
                v = Math.max(-MovementRules.LADDER_SPEED, v + MovementRules.SPRINT_AIR_PUSH);
                left -= v;
                v *= MovementRules.AIR_DRAG;
                k++;
            }
            best = Math.min(best, k + full(left));
        }
        return best;
    }

    public static int runup(double[] from, double[] to, double lead, double push, double most, double run) {
        return runup(from, from, to, lead, push, most, run, 0);
    }

    static int runup(double[] floor, double[] edge, double[] to, double lead, double push, double most, double run, int hop) {
        int out = 0;
        for (int way = 0; way < WAYS && out < HopRunup.NEVER; way++) {
            out = Math.max(out, runup(way, floor, edge, to, lead, push, most, run, hop));
        }
        return out;
    }

    private static int runup(int way, double[] floor, double[] edge, double[] to, double lead, double push, double most, double run, int hop) {
        double scale = way < 2 ? 1.0 : 1.0 / DIAGONAL;
        double low = low(way, to) * scale;
        double high = high(way, to) * scale;
        double first = low(way, edge) * scale;
        double last = high(way, edge) * scale;
        double back = low(way, floor) * scale;
        double front = high(way, floor) * scale;
        return last < low ? HopRunup.least(last - back, lead, low - last - push, most, run, hop)
                : first > high ? HopRunup.least(front - first, lead, first - high - push, most, run, hop) : 0;
    }

    HopShade within(double[] rect) {
        double[] box = slack == 0.0 ? rect : new double[]{rect[0] - slack, rect[1] + slack, rect[2] - slack, rect[3] + slack};
        boolean whole = true;
        for (int way = 0; way < WAYS; way++) {
            double low = low(way, box);
            double high = high(way, box);
            if (most(way) < low || least(way) > high) {
                return null;
            }
            whole &= least(way) >= low && most(way) <= high;
        }
        if (whole) {
            return this;
        }
        double[] all = made();
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            int first = out.count;
            out.adds(this, all, way);
            if (!out.cuts(first, low(way, box), high(way, box))) {
                return null;
            }
            out.ends(way);
        }
        return then(out, shade -> shade.within(rect));
    }

    HopShade moved(double push, double drag) {
        double[] all = made();
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            moved(out, all, way, way < 2 ? push : push * DIAGONAL, drag);
            out.ends(way);
        }
        return then(out, shade -> shade.moved(push, drag));
    }

    private void moved(Draft out, double[] all, int way, double push, double drag) {
        int half = half();
        int from = first(way);
        int end = end(way);
        if (end - from == 1) {
            double v = all[half + from];
            out.add(all[from] + v - push, (v - push) * drag);
            out.add(all[from] + v + push, (v + push) * drag);
            return;
        }
        int first = out.count;
        double before = side(all, half, end - 1, from);
        for (int i = from; i < end; i++) {
            double after = side(all, half, i, i + 1 == end ? from : i + 1);
            double v = all[half + i];
            out.adds(first, all[i] + v + before * push, (v + before * push) * drag);
            if (after != before) {
                out.adds(first, all[i] + v + after * push, (v + after * push) * drag);
            }
            before = after;
        }
    }

    private static double side(double[] all, int half, int i, int j) {
        double along = all[j] + all[half + j] - all[i] - all[half + i];
        double up = all[half + j] - all[half + i];
        return up - along >= FLAT ? 1.0 : -1.0;
    }

    boolean slowerThan(HopShade other, double by) {
        for (int way = 0; way < 2; way++) {
            for (int side = -1; side <= 1; side += 2) {
                if (speed(way, side) > other.speed(way, side) + by) {
                    return false;
                }
            }
        }
        return true;
    }

    private double speed(int way, int side) {
        double[] all = corners();
        double out = 0.0;
        for (int i = first(way), end = end(way); i < end; i++) {
            out = Math.max(out, side * all[half() + i]);
        }
        return out;
    }

    HopShade slowed(double part) {
        double[] all = made();
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            for (int i = first(way); i < end(way); i++) {
                out.add(all[i], all[half() + i] * part);
            }
            out.ends(way);
        }
        return then(out, shade -> shade.slowed(part));
    }

    HopShade clamped(double push, double drag, double limit) {
        double[] all = made();
        double[] slow = new double[WAYS];
        double[] fast = new double[WAYS];
        for (int way = 0; way < 2; way++) {
            slow[way] = Double.POSITIVE_INFINITY;
            fast[way] = Double.NEGATIVE_INFINITY;
            for (int i = first(way); i < end(way); i++) {
                slow[way] = Math.min(slow[way], all[half() + i] - push);
                fast[way] = Math.max(fast[way], all[half() + i] + push);
            }
            slow[way] = Math.max(-limit, Math.min(limit, slow[way]));
            fast[way] = Math.max(-limit, Math.min(limit, fast[way]));
        }
        slow[2] = slow[0] + slow[1];
        fast[2] = fast[0] + fast[1];
        slow[3] = slow[0] - fast[1];
        fast[3] = fast[0] - slow[1];
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            double a = least(way);
            double b = most(way);
            out.add(a + slow[way], slow[way] * drag);
            out.add(b + slow[way], slow[way] * drag);
            out.add(b + fast[way], fast[way] * drag);
            out.add(a + fast[way], fast[way] * drag);
            out.ends(way);
        }
        return then(out, shade -> shade.clamped(push, drag, limit));
    }

    HopShade heading(int heads, double low, double high) {
        return heading(heads, 1.0, low, high);
    }

    HopShade heading(int heads, double far, double low, double high) {
        double[] all = made();
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            if (way != heads) {
                out.adds(this, all, way);
                continue;
            }
            int first = out.count;
            for (int i = first(way); i < end(way); i++) {
                out.add(all[i] + far * all[half() + i], all[half() + i]);
            }
            if (!out.cuts(first, low, high)) {
                return null;
            }
            for (int i = first; i < out.count; i++) {
                out.at[i] -= far * out.speed[i];
            }
            out.ends(way);
        }
        return then(out, shade -> shade.heading(heads, far, low, high));
    }

    HopShade pinned(int axis, double wall) {
        double[] all = made();
        Draft out = Draft.begin();
        int from = first(1 - axis);
        int end = end(1 - axis);
        int half = half();
        for (int way = 0; way < WAYS; way++) {
            if (way == axis) {
                out.add(wall, 0.0);
            }
            for (int i = from; i < end && way != axis; i++) {
                double q = all[i];
                double w = all[half + i];
                if (way == 1 - axis) {
                    out.add(q, w);
                } else if (way == 2) {
                    out.add(wall + q, w);
                } else {
                    out.add(axis == 0 ? wall - q : q - wall, axis == 0 ? -w : w);
                }
            }
            out.ends(way);
        }
        return then(out, shade -> shade.pinned(axis, wall));
    }
}
