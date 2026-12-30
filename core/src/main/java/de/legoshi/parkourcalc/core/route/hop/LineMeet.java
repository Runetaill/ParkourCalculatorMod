package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.BooleanSupplier;

final class LineMeet {

    private static final int[] BEHIND = {0, 25, 25, 60, 100};
    private static final double[] WIDE_ENDS = {LinePlans.HELD, LinePlans.HELD, 2.0e-4, 2.0e-4, 2.0e-4};
    private static final int LONGEST = 260;
    private static final int ALIKE = 3;
    private static final int STEPS = 200;
    private static final int FULL = 8;
    private static final int REACHES = 2;
    private static final int AFTER = 1;
    private static final int OVER = 8;
    private static final double WIDE = 0.12;
    private static final int SOONER = 12;
    private static final int LANDS = 5;
    private static final int WAYS = 2;
    private static final double SURELY = 2.0e-4;
    private static final int[] STRETCHES = {6, 3, 1};
    private static final int AROUND = 3;
    private static final int MOVED = 60;
    private static final double FARTHEST = 0.2;
    private static final int STRETCHED = 12;
    private static final double CLOSE = 0.03;
    private static final double BETTER = 0.9;

    private static final class Label {
        private final HopTail tail;
        private final int ticks;
        private final Object pad;
        private final LinePlans.Leg last;
        private final int late;
        private final boolean fresh;

        private Label(HopTail tail, int ticks, Object pad, LinePlans.Leg last, int late, boolean fresh) {
            this.tail = tail;
            this.ticks = ticks;
            this.pad = pad;
            this.last = last;
            this.late = late;
            this.fresh = fresh;
        }
    }

    private static final class Fitted {
        private final HopLines lines;
        private final int[] shift;
        private final LineDesk.Fit fit;

        private Fitted(HopLines lines, int[] shift, LineDesk.Fit fit) {
            this.lines = lines;
            this.shift = shift;
            this.fit = fit;
        }
    }

    private static final class Near {
        private final Label at;
        private final LineBack.Label to;
        private final Fitted fit;
        private final int waits;
        private final int room;

        private Near(Label at, LineBack.Label to, Fitted fit, int waits, int room) {
            this.at = at;
            this.to = to;
            this.fit = fit;
            this.waits = waits;
            this.room = room;
        }
    }

    private final LineReach reach;
    private final LineReach.Pieces pieces;
    private final LineBack back;
    private final FastPlayer[] still;
    private final int from;
    private final int less;
    private final PriorityQueue<Label> open = new PriorityQueue<Label>(Comparator.comparingInt((Label one) -> one.ticks - one.late));
    private final Map<Object, Integer> seen = new HashMap<Object, Integer>();
    private final PriorityQueue<Near> nears = new PriorityQueue<Near>(Comparator.comparingDouble((Near one) -> one.fit.fit.miss));
    private boolean won;
    int opened;

    LineMeet(LineReach reach, LineReach.Pieces pieces, LineBack back, int from, int less) {
        this.reach = reach;
        this.pieces = pieces;
        this.back = back;
        still = reach.still;
        this.from = from;
        this.less = less;
        Object pad = reach.pad(from);
        if (pad != null && pad != LinePlans.GOAL) {
            open.add(new Label(null, 0, pad, null, back.best(pad) - from, false));
        }
    }

    boolean goesOn(LineDesk desk, int most, BooleanSupplier over, LineReach.Joins joins) {
        while (!open.isEmpty() && opened < most && !won && !over.getAsBoolean()) {
            opens(desk, open.poll(), over, joins);
        }
        for (int i = 0; i < STRETCHED && !nears.isEmpty() && !won && !over.getAsBoolean(); i++) {
            Near one = nears.poll();
            ends(desk, one, over, joins);
        }
        return won;
    }

    private void opens(LineDesk desk, Label at, BooleanSupplier over, LineReach.Joins joins) {
        opened++;
        meets(desk, at, over, joins);
        List<LinePlans.Leg> legs = new ArrayList<LinePlans.Leg>(pieces.plans.legs.getOrDefault(at.pad, Collections.<LinePlans.Leg>emptyList()));
        for (LineReach.Pieces.Group group : pieces.from(at.pad)) {
            if (at.ticks + group.least() <= late(group.to) - less) {
                legs.addAll(group.kept());
            }
        }
        for (LinePlans.Leg leg : legs) {
            if (won || over.getAsBoolean()) {
                return;
            }
            int late = late(leg.to);
            int waits = at.last == null ? 0 : at.ticks + leg.ticks > late - less ? -1 : pieces.waits(at.last, leg);
            if (waits < 0 || at.ticks + leg.ticks + waits > late - less) {
                continue;
            }
            Object like = Arrays.asList(leg.to, at.ticks + leg.ticks + waits);
            if (seen.getOrDefault(like, 0) >= ALIKE) {
                continue;
            }
            HopTail tail = then(at, leg.tail, leg);
            Fitted fit = tail == null ? null : fits(desk, tail, at.ticks, waits, late - less - at.ticks - leg.ticks, CLOSE, over);
            HopTail made = fit == null || fit.fit.miss >= LinePlans.NEARLY ? null : fit.lines.shifted(fit.shift);
            if (made == null) {
                continue;
            }
            int ticks = made.end().tick;
            seen.merge(Arrays.asList(leg.to, ticks), 1, Integer::sum);
            boolean fresh = at.fresh || !reach.isOld(from + at.ticks, leg);
            Label label = new Label(made, ticks, leg.to, leg, late, fresh);
            if (leg.to == LinePlans.GOAL) {
                lands(desk, fit, still.length - 1, over, joins);
            } else {
                open.add(label);
            }
        }
    }

    private int late(Object pad) {
        return pad == LinePlans.GOAL ? still.length - 1 - from : back.best(pad) - from;
    }

    boolean isThrough() {
        return won || open.isEmpty();
    }

    private HopTail then(Label at, HopTail next, LinePlans.Leg first) {
        if (at.tail != null) {
            return at.tail.then(next);
        }
        HopTail begun = LinePlans.begun(still[from], first);
        return begun == null ? null : new HopTail(still[from], next.end().line(), next.goal, new HashMap<Long, Double>()).eased(LinePlans.SLACK);
    }

    private Fitted fits(LineDesk desk, HopTail tail, int joint, int least, int room, double slack, BooleanSupplier over) {
        HopLines lines = new HopLines(tail, null, FULL + FULL, 1, true);
        int nth = lines.isQuick() ? lines.landings.indexOf(joint) : -1;
        if (nth < 0) {
            return null;
        }
        int[] shift = new int[lines.landings.size()];
        shift[nth] = least;
        LineDesk.Fit none = desk.fit(lines.shape, shift, null, null, slack, STEPS);
        if (none != null && none.miss < LinePlans.NEARLY) {
            return new Fitted(lines, shift, none);
        }
        if (room <= least || over.getAsBoolean()) {
            return none == null ? null : new Fitted(lines, shift, none);
        }
        int first = Math.max(0, nth - REACHES);
        int last = Math.min(shift.length - 1, nth + AFTER);
        int[] full = null;
        LineDesk.Fit fit = null;
        for (int i = first; i <= last; i++) {
            int[] one = shift.clone();
            one[i] = FULL;
            LineDesk.Fit next = desk.fit(lines.shape, one, null, null, fit == null ? WIDE : fit.miss, STEPS);
            if (next != null && (fit == null || next.miss < fit.miss)) {
                fit = next;
                full = one;
            }
        }
        for (int i = first; fit != null && fit.miss >= LinePlans.NEARLY && i <= last; i++) {
            for (int step = FULL / 2; step > 0; step /= 2) {
                for (int way = -1; way <= 1; way += 2) {
                    int[] one = full.clone();
                    one[i] = Math.max(0, one[i] + way * step);
                    LineDesk.Fit next = Arrays.equals(one, full) ? null : desk.fit(lines.shape, one, fit, null, fit.miss, MOVED);
                    if (next != null && next.miss < fit.miss) {
                        fit = next;
                        full = one;
                    }
                }
            }
        }
        if (fit == null || fit.miss >= LinePlans.NEARLY) {
            return none == null ? null : new Fitted(lines, shift, none);
        }
        for (int step = FULL / 2; step > 0; step /= 2) {
            for (int i = first; i <= last; i++) {
                while (full[i] >= step && !over.getAsBoolean()) {
                    int[] fewer = full.clone();
                    fewer[i] -= step;
                    LineDesk.Fit next = desk.fit(lines.shape, fewer, fit, null, LinePlans.NEARLY, MOVED);
                    if (next == null || next.miss >= LinePlans.NEARLY) {
                        break;
                    }
                    full = fewer;
                    fit = next;
                }
            }
        }
        int sum = Arrays.stream(full).sum();
        if (sum > room && sum <= room + OVER) {
            LinePlans.Try line = new LinePlans.Try(lines, lines.shape.ticks(new int[full.length]) + room, "");
            line.shift = full;
            line.fit = fit;
            for (int move = 0; move < OVER && lines.shape.ticks(line.shift) > line.most && !line.stuck && !over.getAsBoolean(); move++) {
                LinePlans.closer(desk, line, MOVED, over);
            }
            sum = line.stuck ? room + 1 : Arrays.stream(line.shift).sum();
            full = line.shift;
            fit = line.fit;
        }
        return sum <= room && fit.miss < slack ? new Fitted(lines, full, fit) : none == null ? null : new Fitted(lines, shift, none);
    }

    private void meets(LineDesk desk, Label at, BooleanSupplier over, LineReach.Joins joins) {
        for (LineBack.Label to : back.at.getOrDefault(at.pad, Collections.<LineBack.Label>emptyList())) {
            int room = to.left - from - at.ticks - less;
            if (room < 0 || won || over.getAsBoolean()) {
                return;
            }
            if (!at.fresh && to.next == null) {
                continue;
            }
            int waits = at.last == null ? 0 : pieces.waits(at.last, to.first);
            if (waits < 0 || waits > room) {
                continue;
            }
            HopTail tail = to.rest() == null ? null : then(at, to.rest(), to.first);
            tail = tail == null || tail.end().tick > LONGEST ? null : back.pinned(tail, to.to);
            if (tail == null) {
                continue;
            }
            Fitted fit = fits(desk, tail, at.ticks, waits, room, FARTHEST, over);
            if (fit == null) {
                continue;
            }
            Near one = new Near(at, to, fit, waits, room);
            if (fit.fit.miss < LinePlans.NEARLY) {
                ends(desk, one, over, joins);
            } else if (fit.fit.miss < FARTHEST) {
                nears.add(one);
            }
        }
    }

    private void ends(LineDesk desk, Near one, BooleanSupplier over, LineReach.Joins joins) {
        HopTail rest = one.to.rest();
        int end = one.to.to;
        Fitted last = null;
        for (int nth = 0; nth < BEHIND.length; nth++) {
            int behind = BEHIND[nth];
            while (rest != null && end < one.to.to + behind && reach.old(end) != null) {
                LinePlans.Leg leg = reach.old(end);
                rest = rest.then(leg.tail);
                end += leg.ticks;
            }
            HopTail tail = rest == null ? null : then(one.at, rest, one.to.first);
            tail = tail == null || tail.end().tick > LONGEST ? null : back.pinned(tail, end, WIDE_ENDS[nth]);
            Fitted fit = tail == null ? null : last == null ? one.fit : longer(desk, tail, last.shift);
            if (fit == null) {
                return;
            }
            fit = fit.fit.miss < -SURELY ? fit : stretched(desk, fit, one.at.ticks, one.room, over);
            if (fit.fit.miss >= LinePlans.NEARLY) {
                return;
            }
            last = fit;
            if (lands(desk, fit, end, over, joins) || won) {
                return;
            }
        }
    }

    private static Fitted longer(LineDesk desk, HopTail tail, int[] before) {
        HopLines lines = new HopLines(tail, null, FULL + FULL, 1, true);
        if (!lines.isQuick() || lines.landings.size() < before.length) {
            return null;
        }
        int[] shift = Arrays.copyOf(before, lines.landings.size());
        LineDesk.Fit fit = desk.fit(lines.shape, shift, null, null, FARTHEST, STEPS);
        return fit == null ? null : new Fitted(lines, shift, fit);
    }

    private Fitted stretched(LineDesk desk, Fitted first, int joint, int most, BooleanSupplier over) {
        Fitted at = first;
        int nth = at.lines.landings.indexOf(joint);
        for (int step : STRETCHES) {
            while (at.fit.miss > -SURELY && at.fit.miss < FARTHEST && Arrays.stream(at.shift).sum() + step <= most && !over.getAsBoolean()) {
                Fitted next = null;
                for (int i = Math.max(0, nth - AROUND); i <= Math.min(at.shift.length - 1, nth + AROUND); i++) {
                    int[] shift = at.shift.clone();
                    shift[i] += step;
                    if (shift[i] > most) {
                        continue;
                    }
                    LineDesk.Fit fit = desk.fit(at.lines.shape, shift, at.fit, null, next == null ? at.fit.miss : next.fit.miss, MOVED);
                    if (fit != null && (next == null || fit.miss < next.fit.miss) && at.lines.shifted(shift) != null) {
                        next = new Fitted(at.lines, shift, fit);
                    }
                }
                if (next == null || next.fit.miss > 0.0 && next.fit.miss > BETTER * at.fit.miss) {
                    break;
                }
                at = next;
            }
        }
        return at;
    }

    private boolean lands(LineDesk desk, Fitted first, int to, BooleanSupplier over, LineReach.Joins joins) {
        List<Fitted> all = new ArrayList<Fitted>();
        Fitted at = first;
        for (int more = 0; at != null && more < SOONER && !over.getAsBoolean(); more++) {
            all.add(at);
            LinePlans.Try next = new LinePlans.Try(at.lines, at.lines.shape.ticks(at.shift) - 1, "");
            next.shift = at.shift.clone();
            next.fit = at.fit;
            LinePlans.closer(desk, next, MOVED, over);
            at = next.stuck || next.miss() > (all.isEmpty() ? LinePlans.NEARLY : SURELY) || at.lines.shape.ticks(next.shift) > next.most ? null : new Fitted(at.lines, next.shift, next.fit);
        }
        List<Object[]> ways = new ArrayList<Object[]>();
        int low = 0;
        int high = all.size() - 1;
        int nth = 0;
        for (int tries = 0; low <= high && tries < LANDS && !over.getAsBoolean(); tries++) {
            List<Object[]> some = exact(all.get(nth), over);
            if (some.isEmpty()) {
                high = nth - 1;
            } else {
                ways.addAll(0, some);
                low = nth + 1;
            }
            if (ways.isEmpty()) {
                break;
            }
            nth = (low + high + 1) / 2;
        }
        for (Object[] way : ways) {
            if (joins.joins(from, to, (int[]) way[0], (float[]) way[1])) {
                won = true;
                break;
            }
        }
        return won;
    }

    private static List<Object[]> exact(Fitted one, BooleanSupplier over) {
        LinePlans.Try line = new LinePlans.Try(one.lines, 0, "");
        line.shift = one.shift;
        line.fit = one.fit;
        List<Object[]> out = new ArrayList<Object[]>();
        LinePlans.lands(line, over, (keys, yaws, end) -> {
            out.add(new Object[]{keys, yaws});
            return out.size() >= WAYS;
        });
        return out;
    }
}
