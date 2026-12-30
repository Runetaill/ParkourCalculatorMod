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
    private static final ThreadLocal<Draft> SECOND = ThreadLocal.withInitial(Draft::new);
    private static final int SLOTS = 32;
    private static final int DEEP = 8;
    private static final ThreadLocal<Ring> RING = ThreadLocal.withInitial(Ring::new);

    private static final class Slot {
        private final Thread thread = Thread.currentThread();
        private double[] all = new double[128];
        private HopShade owner;
    }

    private static final class Ring {
        private final Slot[] slots = new Slot[SLOTS];
        private int next;

        private Slot takes(HopShade owner, Draft from) {
            Slot out = slots[next];
            if (out == null) {
                out = slots[next] = new Slot();
            }
            next = next + 1 == SLOTS ? 0 : next + 1;
            int n = from.count;
            if (out.all.length < 2 * n) {
                out.all = new double[4 * n];
            }
            System.arraycopy(from.at, 0, out.all, 0, n);
            System.arraycopy(from.speed, 0, out.all, n, n);
            out.owner = owner;
            return out;
        }
    }

    private static final class Draft {
        private double[] at = new double[64];
        private double[] speed = new double[64];
        private double[] cut = new double[128];
        private final char[] ends = new char[WAYS];
        private final double[] low = new double[WAYS];
        private final double[] high = new double[WAYS];
        private int count;

        private static Draft begin() {
            return DRAFT.get().empty();
        }

        private static Draft second() {
            return SECOND.get().empty();
        }

        private Draft empty() {
            count = 0;
            return this;
        }

        private void add(double q, double w) {
            holds(count + 1);
            at[count] = q;
            speed[count++] = w;
        }

        private void adds(HopShade from, double[] all, int way) {
            int first = from.first(way);
            adds(all, first, all, from.half() + first, from.end(way) - first);
            ends(way);
        }

        private void adds(double[] places, int q0, double[] speeds, int w0, int n) {
            holds(count + n);
            System.arraycopy(places, q0, at, count, n);
            System.arraycopy(speeds, w0, speed, count, n);
            count += n;
        }

        private void speeds(double[] all, int from, int n, boolean turns) {
            for (int i = 0; i < n; i++) {
                speed[count + i] = turns ? -all[from + i] : all[from + i];
            }
            count += n;
        }

        private void holds(int most) {
            if (at.length < most) {
                at = Arrays.copyOf(at, 2 * most);
                speed = Arrays.copyOf(speed, 2 * most);
            }
        }

        private void ends(int way) {
            ends[way] = (char) count;
        }

        private void bounds(int way) {
            double least = Double.POSITIVE_INFINITY;
            double most = Double.NEGATIVE_INFINITY;
            for (int i = way == 0 ? 0 : ends[way - 1]; i < ends[way]; i++) {
                double q = at[i];
                least = q < least ? q : least;
                most = q > most ? q : most;
            }
            low[way] = least;
            high[way] = most;
        }

        private void halves(double[] from, int q0, double[] fast, int w0, int n, double limit, double sign) {
            holds(count + 2 * n);
            double[] atOut = at;
            double[] speedOut = speed;
            int out = count;
            double here = sign * from[q0] - limit;
            for (int i = 0; i < n; i++) {
                int j = i + 1 == n ? 0 : i + 1;
                double q = from[q0 + i];
                double w = fast[w0 + i];
                double next = sign * from[q0 + j] - limit;
                if (here >= 0.0) {
                    atOut[out] = q;
                    speedOut[out++] = w;
                }
                if (here >= 0.0 != next >= 0.0) {
                    double part = here / (here - next);
                    atOut[out] = q + part * (from[q0 + j] - q);
                    speedOut[out++] = w + part * (fast[w0 + j] - w);
                }
                here = next;
            }
            count = out;
        }

        private boolean cuts(double[] places, int q0, double[] speeds, int w0, int n, boolean under, double low, boolean over, double high) {
            int first = count;
            if (under) {
                halves(places, q0, speeds, w0, n, low, 1.0);
            } else {
                adds(places, q0, speeds, w0, n);
            }
            return count > first && (!over || cuts(first, high));
        }

        private boolean cuts(int first, double low, double high) {
            int n = count - first;
            int inside = 0;
            for (int i = first; i < count; i++) {
                inside += at[i] >= low ? 1 : 0;
            }
            if (inside == 0) {
                return false;
            }
            if (inside < n) {
                again(first, low, 1.0);
            }
            return cuts(first, high);
        }

        private boolean cuts(int first, double high) {
            int inside = 0;
            for (int i = first; i < count; i++) {
                inside += at[i] <= high ? 1 : 0;
            }
            if (inside == 0) {
                return false;
            }
            if (inside < count - first) {
                again(first, -high, -1.0);
            }
            return true;
        }

        private void again(int first, double limit, double sign) {
            int n = count - first;
            if (cut.length < 2 * n) {
                cut = new double[4 * n];
            }
            System.arraycopy(at, first, cut, 0, n);
            System.arraycopy(speed, first, cut, n, n);
            count = first;
            halves(cut, 0, cut, n, n, limit, sign);
        }
    }

    private final double slack;
    private final double[] bounds = new double[SPAN];
    private final HopShade source;
    private final UnaryOperator<HopShade> made;
    private final Slot slot;
    private final int deep;
    private volatile double[] all;
    private volatile boolean rested;
    private boolean stays;
    private final char end0;
    private final char end1;
    private final char end2;
    private final char end3;

    private HopShade(Draft from, double slack) {
        this(from, slack, null, null);
        int n = from.count;
        double[] out = new double[2 * n];
        System.arraycopy(from.at, 0, out, 0, n);
        System.arraycopy(from.speed, 0, out, n, n);
        all = out;
    }

    private HopShade(Draft from, double slack, HopShade source, UnaryOperator<HopShade> made) {
        this.slack = slack;
        this.source = source;
        this.made = made;
        deep = source == null ? 0 : source.all != null ? 1 : source.deep + 1;
        for (int way = 0, i = 0; way < WAYS; way++) {
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (int end = from.ends[way]; i < end; i++) {
                double q = from.at[i];
                low = q < low ? q : low;
                high = q > high ? q : high;
            }
            bounds[2 * way] = low;
            bounds[2 * way + 1] = high;
        }
        end0 = from.ends[0];
        end1 = from.ends[1];
        end2 = from.ends[2];
        end3 = from.ends[3];
        slot = made == null ? null : RING.get().takes(this, from);
    }

    private HopShade(double slack, HopShade source, UnaryOperator<HopShade> made, int n0, int n1, int n2, int n3) {
        this.slack = slack;
        this.source = source;
        this.made = made;
        deep = source.all != null ? 1 : source.deep + 1;
        end0 = (char) n0;
        end1 = (char) (n0 + n1);
        end2 = (char) (n0 + n1 + n2);
        end3 = (char) (n0 + n1 + n2 + n3);
        slot = null;
    }

    void rests() {
        if (made != null) {
            rested = true;
            all = null;
        }
    }

    HopShade stays() {
        stays = true;
        if (deep >= DEEP && all == null && !rested) {
            settles();
        }
        return this;
    }

    private HopShade then(Draft out, UnaryOperator<HopShade> step) {
        return new HopShade(out, slack, from(), on(step));
    }

    private HopShade later(int n0, int n1, int n2, int n3, UnaryOperator<HopShade> step) {
        return new HopShade(slack, from(), on(step), n0, n1, n2, n3);
    }

    private HopShade from() {
        return stays || made == null ? this : source;
    }

    private UnaryOperator<HopShade> on(UnaryOperator<HopShade> step) {
        UnaryOperator<HopShade> first = made;
        return stays || first == null ? step : from -> step.apply(first.apply(from));
    }

    private double[] ready() {
        double[] out = all;
        Slot own = slot;
        return out != null ? out : own != null && own.thread == Thread.currentThread() && own.owner == this ? own.all : null;
    }

    private double[] made() {
        double[] out = ready();
        return out != null ? out : rested ? made.apply(source).made() : settles();
    }

    double[] settles() {
        double[] out = all;
        if (out == null) {
            double[] from = ready();
            out = Arrays.copyOf(from == null ? made.apply(source).made() : from, 2 * end3);
            rested = false;
            all = out;
        }
        return out;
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
        double[] out = ready();
        return out == null ? settles() : out;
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
        return bounds[2 * way];
    }

    double most(int way) {
        return bounds[2 * way + 1];
    }

    double fastest(int way) {
        double out = 0.0;
        double[] all = corners();
        int half = half();
        for (int i = first(way), end = end(way); i < end; i++) {
            double v = Math.abs(all[half + i]);
            out = v > out ? v : out;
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
        if (ready() == null || other.ready() == null) {
            settles();
            other.settles();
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
            double at = q[j];
            double speed = q[half + j];
            double x = (q[i] - at) * turn;
            double v = (q[half + i] - speed) * LEAD * turn;
            double least = -NEAR * Math.sqrt(x * x + v * v);
            for (int k = from; k < to; k++) {
                if (x * (a[apart + k] - speed) * LEAD - v * (a[k] - at) < least) {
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
        return bounds;
    }

    boolean reaches(double[] box, double lead, double push) {
        double[] all = corners();
        int half = half();
        for (int way = 0; way < WAYS; way++) {
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (int i = first(way), end = end(way); i < end; i++) {
                double v = all[i] + lead * all[half + i];
                low = v < low ? v : low;
                high = v > high ? v : high;
            }
            double wide = way < 2 ? push : push * DIAGONAL;
            if (low - wide > high(way, box) || high + wide < low(way, box)) {
                return false;
            }
        }
        return true;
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

    private double[] slackened(double[] rect) {
        return slack == 0.0 ? rect : new double[]{rect[0] - slack, rect[1] + slack, rect[2] - slack, rect[3] + slack};
    }

    HopShade within(double[] rect) {
        double[] box = slackened(rect);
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
            double low = low(way, box);
            double high = high(way, box);
            int first = first(way);
            if (!out.cuts(all, first, all, half() + first, end(way) - first, least(way) < low, low, most(way) > high, high)) {
                return null;
            }
            out.ends(way);
        }
        return then(out, shade -> shade.within(rect));
    }

    HopShade moved(double push, double drag) {
        double[] all = made();
        Draft out = Draft.begin();
        moves(out, all, push, drag);
        return then(out, shade -> shade.moved(push, drag));
    }

    HopShade movedWithin(double push, double drag, double[] rect) {
        double[] all = made();
        Draft there = Draft.second();
        moves(there, all, push, drag);
        double[] box = slackened(rect);
        double[] low = there.low;
        double[] high = there.high;
        boolean whole = true;
        for (int way = 0; way < WAYS; way++) {
            there.bounds(way);
            if (high[way] < low(way, box) || low[way] > high(way, box)) {
                return null;
            }
            whole &= low[way] >= low(way, box) && high[way] <= high(way, box);
        }
        if (whole) {
            return then(there, shade -> shade.moved(push, drag));
        }
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            double least = low(way, box);
            double most = high(way, box);
            int first = way == 0 ? 0 : there.ends[way - 1];
            if (!out.cuts(there.at, first, there.speed, first, there.ends[way] - first, low[way] < least, least, high[way] > most, most)) {
                return null;
            }
            out.ends(way);
        }
        return then(out, shade -> shade.movedWithin(push, drag, rect));
    }

    private void moves(Draft out, double[] all, double push, double drag) {
        for (int way = 0; way < WAYS; way++) {
            moved(out, all, way, way < 2 ? push : push * DIAGONAL, drag);
            out.ends(way);
        }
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
        out.holds(out.count + 2 * (end - from));
        double[] at = out.at;
        double[] speed = out.speed;
        int first = out.count;
        int count = first;
        double here = all[from] + all[half + from];
        double v = all[half + from];
        double before = side(here - all[end - 1] - all[half + end - 1], v - all[half + end - 1]);
        for (int i = from; i < end; i++) {
            int j = i + 1 == end ? from : i + 1;
            double fast = all[half + j];
            double there = all[j] + fast;
            double after = side(there - all[i] - v, fast - v);
            for (int turn = before == after ? 1 : 0; turn < 2; turn++) {
                double to = turn == 0 ? before : after;
                double q = here + to * push;
                double w = (v + to * push) * drag;
                if (count == first || Math.abs(q - at[count - 1]) + Math.abs(w - speed[count - 1]) > SAME) {
                    at[count] = q;
                    speed[count++] = w;
                }
            }
            before = after;
            here = there;
            v = fast;
        }
        out.count = count;
    }

    private static double side(double along, double up) {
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
        HopShade out = later(end0, end1 - end0, end2 - end1, end3 - end2, shade -> shade.slowedNow(part));
        System.arraycopy(bounds, 0, out.bounds, 0, SPAN);
        return out;
    }

    private HopShade slowedNow(double part) {
        double[] all = made();
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            for (int i = first(way); i < end(way); i++) {
                out.add(all[i], all[half() + i] * part);
            }
            out.ends(way);
        }
        return then(out, shade -> shade.slowedNow(part));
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
        pins(out, all, axis, wall);
        return then(out, shade -> shade.pinned(axis, wall));
    }

    HopShade pinnedWithin(int axis, double wall, double[] rect) {
        double[] box = slackened(rect);
        boolean whole = true;
        for (int way = 0; way < WAYS; way++) {
            double least = pinned(way, axis, wall, 0);
            double most = pinned(way, axis, wall, 1);
            if (most < low(way, box) || least > high(way, box)) {
                return null;
            }
            whole &= least >= low(way, box) && most <= high(way, box);
        }
        if (whole) {
            int n = end(1 - axis) - first(1 - axis);
            HopShade out = later(axis == 0 ? 1 : n, axis == 1 ? 1 : n, n, n, shade -> shade.pinned(axis, wall));
            for (int side = 0; side < SPAN; side++) {
                out.bounds[side] = pinned(side / 2, axis, wall, side % 2);
            }
            return out;
        }
        double[] all = made();
        Draft there = Draft.second();
        pins(there, all, axis, wall);
        Draft out = Draft.begin();
        for (int way = 0; way < WAYS; way++) {
            double least = low(way, box);
            double most = high(way, box);
            int first = way == 0 ? 0 : there.ends[way - 1];
            if (!out.cuts(there.at, first, there.speed, first, there.ends[way] - first, pinned(way, axis, wall, 0) < least, least, pinned(way, axis, wall, 1) > most, most)) {
                return null;
            }
            out.ends(way);
        }
        return then(out, shade -> shade.pinnedWithin(axis, wall, rect));
    }

    private double pinned(int way, int axis, double wall, int side) {
        if (way == axis) {
            return wall;
        }
        if (way < 2) {
            return bounds[2 * way + side];
        }
        double along = bounds[2 * (1 - axis) + (way == 3 && axis == 0 ? 1 - side : side)];
        return way == 3 && axis == 0 ? wall - along : along + (way == 3 ? -wall : wall);
    }

    private void pins(Draft out, double[] all, int axis, double wall) {
        int from = first(1 - axis);
        int end = end(1 - axis);
        int half = half();
        int n = end - from;
        out.holds(3 * n + 1);
        for (int way = 0; way < WAYS; way++) {
            if (way == axis) {
                out.add(wall, 0.0);
            } else {
                boolean turns = way == 3 && axis == 0;
                double off = way < 2 ? 0.0 : way == 3 && axis == 1 ? -wall : wall;
                double[] at = out.at;
                for (int i = 0, to = out.count; i < n; i++) {
                    at[to + i] = turns ? off - all[from + i] : way < 2 ? all[from + i] : all[from + i] + off;
                }
                out.speeds(all, half + from, n, turns);
            }
            out.ends(way);
        }
    }
}
