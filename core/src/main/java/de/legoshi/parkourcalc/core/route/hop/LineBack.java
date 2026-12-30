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

final class LineBack {

    private static final int HOLDS = 30;
    private static final int DEEPEST = 110;
    private static final int KEPT = 12;
    private static final int BEHIND = 2;
    private static final int MOST_WAITS = 5;
    private static final int LATER = 2;
    private static final int LOOSER = 2;
    private static final int STEPS = 160;
    private static final int NEAR = 30;

    private static final int FREE = 2;
    private static final int SAME = 2;
    private static final int DEARER = 3;

    static final class Label {
        final LinePlans.Leg first;
        final int left;
        final int to;
        final Label next;
        private final int waits;
        private final HopTail rest;
        private final boolean whole;
        private HopTail near;
        private LineDesk.Fit fit;
        private int[] more;

        private Label(LinePlans.Leg first, HopTail rest, int left, int to) {
            this.first = first;
            this.rest = rest;
            this.left = left;
            this.to = to;
            next = null;
            waits = 0;
            near = rest;
            whole = true;
        }

        private Label(LinePlans.Leg first, int waits, Label next, LineDesk.Fit fit) {
            this(first, waits, next);
            this.fit = fit;
        }

        private Label(LinePlans.Leg first, int waits, Label next) {
            this.first = first;
            this.waits = waits;
            this.next = next;
            rest = null;
            left = next.left - first.ticks - waits;
            to = next.to;
            int ticks = 0;
            Label end = this;
            while (end.next != null && ticks < NEAR) {
                ticks += end.first.ticks + end.waits;
                end = end.next;
            }
            whole = end.next == null && ticks < NEAR;
            near = near(NEAR);
        }

        private LineDesk.Fit warm(HopTail tail, int ticks) {
            if (fit == null) {
                return null;
            }
            int[] of = new int[tail.end().line().length];
            Arrays.fill(of, -1);
            int to = FREE + ticks;
            int from = FREE;
            Label at = this;
            for (int nth = 1; at != null; nth++, at = at.next) {
                int extra = more == null || nth >= more.length ? 0 : more[nth];
                int most = at.next == null ? Integer.MAX_VALUE : at.first.ticks + at.waits - Math.max(0, extra);
                for (int k = 1; k <= most && to + k < of.length; k++) {
                    of[to + k] = from + k;
                }
                if (at.next == null) {
                    break;
                }
                for (int k = 1; k <= extra && to + most + k < of.length; k++) {
                    of[to + most + k] = from + most;
                }
                from += at.first.ticks + at.waits - extra;
                to += at.first.ticks + at.waits;
                if (to >= of.length) {
                    break;
                }
            }
            return fit.moved(of, first.tail.start.posX - tail.start.posX, first.tail.start.posZ - tail.start.posZ);
        }

        private HopTail near(int most) {
            if (next == null) {
                return rest;
            }
            int ticks = first.ticks + waits;
            HopTail after = ticks >= most ? null : next.near(most - ticks);
            return ticks >= most ? first.tail : after == null ? null : first.own().then(after, waits);
        }

        private boolean isLike(Ask one) {
            Label a = next;
            Label b = one.next;
            if (a == null || !first.to.equals(one.leg.to) || first.mark() != one.leg.mark()) {
                return false;
            }
            while (a.next != null && b.next != null && a.first.to.equals(b.first.to)) {
                a = a.next;
                b = b.next;
            }
            return a.next == null && b.next == null && a.to == b.to;
        }

        private void forgets() {
            for (Label label = this; label != null; label = label.next) {
                label.near = null;
                label.fit = null;
            }
        }

        HopTail rest() {
            HopTail after = next == null ? null : next.rest();
            return next == null ? rest : after == null ? null : first.own().then(after, waits);
        }
    }

    private static final class Ask {
        private final int left;
        private final LineReach.Pieces.Group group;
        private final LinePlans.Leg leg;
        private final Label next;

        private Ask(int left, LineReach.Pieces.Group group, LinePlans.Leg leg, Label next) {
            this.left = left;
            this.group = group;
            this.leg = leg;
            this.next = next;
        }
    }

    private final LineReach reach;
    private final LineReach.Pieces pieces;
    private final FastPlayer[] still;
    final Map<Object, List<Label>> at = new HashMap<Object, List<Label>>();
    private final Map<Object, List<LineReach.Pieces.Group>> groups = new HashMap<Object, List<LineReach.Pieces.Group>>();
    private final Map<Object, List<LinePlans.Leg>> into = new HashMap<Object, List<LinePlans.Leg>>();
    private final Map<Object, Map<Object, Integer>> before = new HashMap<Object, Map<Object, Integer>>();
    private final Map<Object, Integer> latest = new HashMap<Object, Integer>();
    private final Map<Object, Integer> hoped = new HashMap<Object, Integer>();
    private Map<Object, Integer> soonest;

    LineBack(LineReach reach, LineReach.Pieces pieces) {
        this.reach = reach;
        this.pieces = pieces;
        still = reach.still;
        for (Object pad : pieces.read()) {
            for (LineReach.Pieces.Group group : pieces.from(pad)) {
                groups.computeIfAbsent(group.to, key -> new ArrayList<LineReach.Pieces.Group>()).add(group);
            }
        }
        for (List<LinePlans.Leg> all : pieces.plans.legs.values()) {
            for (LinePlans.Leg leg : all) {
                into.computeIfAbsent(leg.to, key -> new ArrayList<LinePlans.Leg>()).add(leg);
            }
        }
    }

    void looks(LineDesk desk, Map<Object, Integer> soonest, int from, int first, int last, BooleanSupplier over) {
        this.soonest = soonest;
        PriorityQueue<Ask> open = new PriorityQueue<Ask>(Comparator.comparingInt((Ask one) -> -one.left));
        boolean goes = false;
        for (int k : reach.landings) {
            LinePlans.Leg leg = reach.old(k);
            if (k < first || k > last || leg == null) {
                continue;
            }
            HopTail rest = null;
            int to = k;
            int count = 0;
            List<LinePlans.Leg> legs = new ArrayList<LinePlans.Leg>();
            while (reach.old(to) != null && (to < k + HOLDS || count < BEHIND) && (count == 0 || rest != null)) {
                rest = count == 0 ? leg.tail : rest.then(reach.old(to).tail);
                legs.add(reach.old(to));
                to += reach.old(to).ticks;
                count++;
            }
            if (rest == null) {
                continue;
            }
            Label label = new Label(leg, rest, k, to);
            label.fit = fitted(desk, legs, to);
            goes |= to == still.length - 1;
            adds(label);
            grows(label, from, open);
        }
        List<LinePlans.Leg> ends = new ArrayList<LinePlans.Leg>();
        if (goes) {
            ends.addAll(into.getOrDefault(LinePlans.GOAL, Collections.<LinePlans.Leg>emptyList()));
            groups.getOrDefault(LinePlans.GOAL, Collections.<LineReach.Pieces.Group>emptyList()).forEach(group -> ends.addAll(group.kept()));
        }
        for (LinePlans.Leg leg : ends) {
            Label label = new Label(leg, leg.tail, still.length - 1 - leg.ticks, still.length - 1);
            label.fit = fitted(desk, Collections.singletonList(leg), still.length - 1);
            adds(label);
            grows(label, from, open);
        }
        lates(latest, 0);
        while (!open.isEmpty() && !over.getAsBoolean()) {
            Ask one = open.poll();
            Object pad = one.leg == null ? one.group.from : one.leg.from;
            Object to = one.leg == null ? one.group.to : one.leg.to;
            List<Label> known = at.getOrDefault(pad, Collections.<Label>emptyList());
            if (one.leg != null && known.stream().anyMatch(label -> label.left >= one.left && label.isLike(one))) {
                continue;
            }
            if (known.size() >= KEPT && known.get(KEPT - 1).left >= one.left || known.stream().filter(label -> label.left >= one.left && label.first.to.equals(to)).count() >= SAME) {
                continue;
            }
            if (one.leg == null) {
                one.group.kept().forEach(leg -> grows(one.next, leg, from, open));
                continue;
            }
            int waits = pieces.waits(one.leg, one.next.first);
            Label label = waits < 0 ? null : fits(desk, one, waits);
            if (label != null) {
                adds(label);
                grows(label, from, open);
            }
        }
        lates(hoped, DEARER);
        groups.clear();
        into.clear();
        before.clear();
        at.values().forEach(all -> all.forEach(Label::forgets));
    }

    private Map<Object, Integer> before(Object pad) {
        return before.computeIfAbsent(pad, key -> {
            Map<Object, Integer> out = new HashMap<Object, Integer>();
            for (LinePlans.Leg leg : into.getOrDefault(pad, Collections.<LinePlans.Leg>emptyList())) {
                out.merge(leg.from, leg.least(), Math::min);
            }
            for (LineReach.Pieces.Group group : groups.getOrDefault(pad, Collections.<LineReach.Pieces.Group>emptyList())) {
                out.merge(group.from, group.least(), Math::min);
            }
            return out;
        });
    }

    private void lates(Map<Object, Integer> out, int more) {
        PriorityQueue<Object[]> next = new PriorityQueue<Object[]>(Comparator.comparingInt((Object[] one) -> -(Integer) one[1]));
        at.forEach((pad, all) -> next.add(new Object[]{pad, all.get(0).left}));
        while (!next.isEmpty()) {
            Object[] one = next.poll();
            if (out.putIfAbsent(one[0], (Integer) one[1]) == null) {
                before(one[0]).forEach((pad, ticks) -> {
                    if (!out.containsKey(pad) && ticks < still.length) {
                        next.add(new Object[]{pad, (Integer) one[1] - ticks - more});
                    }
                });
            }
        }
    }

    int hoped(Object pad) {
        return hoped.getOrDefault(pad, -1);
    }

    int latest(Object pad) {
        return latest.getOrDefault(pad, -1);
    }

    private LineDesk.Fit fitted(LineDesk desk, List<LinePlans.Leg> legs, int to) {
        HopTail tail = LineFree.tail(legs);
        HopTail held = tail == null ? null : pinned(tail, to);
        return held == null ? null : LineFree.fits(desk, held, LinePlans.NEARLY, 8 * STEPS);
    }

    private void grows(Label label, int from, PriorityQueue<Ask> open) {
        for (LinePlans.Leg leg : into.getOrDefault(label.first.from, Collections.<LinePlans.Leg>emptyList())) {
            grows(label, leg, from, open);
        }
        for (LineReach.Pieces.Group group : groups.getOrDefault(label.first.from, Collections.<LineReach.Pieces.Group>emptyList())) {
            int left = label.left - group.least();
            if (left >= soonest.getOrDefault(group.from, Integer.MAX_VALUE) && label.to - left <= DEEPEST + HOLDS) {
                open.add(new Ask(left, group, null, label));
            }
        }
    }

    private void grows(Label label, LinePlans.Leg leg, int from, PriorityQueue<Ask> open) {
        int left = label.left - leg.least();
        if (left >= Math.max(from, soonest.getOrDefault(leg.from, from)) && label.to - left <= DEEPEST + HOLDS) {
            open.add(new Ask(left, null, leg, label));
        }
    }

    private void adds(Label label) {
        List<Label> all = at.computeIfAbsent(label.first.from, key -> new ArrayList<Label>());
        int nth = 0;
        while (nth < all.size() && all.get(nth).left >= label.left) {
            nth++;
        }
        all.add(nth, label);
    }

    private Label fits(LineDesk desk, Ask one, int waits) {
        if (one.next.near == null) {
            return null;
        }
        LineDesk.Fit fit = fits(desk, one.leg, one.next, waits);
        if (fit != null) {
            return new Label(one.leg, waits, one.next, fit);
        }
        int[] more = new int[1 + LATER];
        Label next = one.next;
        for (int nth = LATER; nth > 0; nth--) {
            for (more[nth] = LOOSER; more[nth] > 0; more[nth]--) {
                Label longer = later(one.next, more);
                if (longer != null) {
                    next = longer;
                    break;
                }
            }
        }
        int own = Math.max(MOST_WAITS, waits);
        while (next != null && own > waits && one.leg.apart().then(next.near, own) == null) {
            own--;
        }
        fit = next == null ? null : fits(desk, one.leg, next, own);
        if (fit == null) {
            return null;
        }
        int least = waits;
        for (LineDesk.Fit less = null; least < own; least++) {
            less = fits(desk, one.leg, next, least);
            if (less != null) {
                fit = less;
                break;
            }
        }
        return fewer(desk, one, least, more, new Label(one.leg, least, next, fit));
    }

    private Label fewer(LineDesk desk, Ask one, int own, int[] more, Label best) {
        for (int nth = more.length - 1; nth > 0; nth--) {
            int low = 0;
            int high = more[nth];
            while (low < high) {
                int half = (low + high) / 2;
                more[nth] = half;
                Label less = later(one.next, more);
                LineDesk.Fit fit = less == null ? null : fits(desk, one.leg, less, own);
                if (fit != null) {
                    high = half;
                    Label made = new Label(one.leg, own, less, fit);
                    best = made.left > best.left ? made : best;
                } else {
                    low = half + 1;
                }
            }
            more[nth] = high;
        }
        return best;
    }

    private List<LinePlans.Leg> alike(LinePlans.Leg leg) {
        for (LineReach.Pieces.Group group : pieces.from(leg.from)) {
            if (group.to.equals(leg.to)) {
                return group.kept();
            }
        }
        return Collections.emptyList();
    }

    private Label later(Label at, int[] more) {
        Label out = later(at, more, 1);
        if (out != null && out != at) {
            out.fit = at.fit;
            out.more = more.clone();
        }
        return out;
    }

    private Label later(Label at, int[] more, int nth) {
        if (nth >= more.length || at.next == null) {
            return at;
        }
        Label next = later(at.next, more, nth + 1);
        Label out = next == null ? null : next == at.next && more[nth] == 0 ? at : new Label(at.first, at.waits + more[nth], next);
        if (out != null && out.near == null && more[nth] != 0) {
            int all = at.first.ticks + at.waits + more[nth];
            for (LinePlans.Leg other : alike(at.first)) {
                if (other != at.first && other.ticks <= all) {
                    Label made = new Label(other, all - other.ticks, next);
                    if (made.near != null) {
                        return made;
                    }
                }
            }
        }
        return out == null || out.near == null ? null : out;
    }

    private LineDesk.Fit fits(LineDesk desk, LinePlans.Leg leg, Label next, int waits) {
        HopTail tail = leg.apart().then(next.near, waits);
        HopTail held = tail == null || !next.whole ? tail : pinned(tail, next.to);
        if (held == null) {
            return null;
        }
        LineDesk.Fit from = next.warm(held, leg.ticks + waits);
        LineDesk.Fit fit = LineFree.fits(desk, held, from, LinePlans.NEARLY, STEPS);
        if (from != null && (fit == null || fit.miss >= LinePlans.NEARLY)) {
            fit = LineFree.fits(desk, held, LinePlans.NEARLY, STEPS);
        }
        return fit != null && fit.miss < LinePlans.NEARLY ? fit : null;
    }

    HopTail pinned(HopTail tail, int to) {
        return pinned(tail, to, LinePlans.HELD);
    }

    HopTail pinned(HopTail tail, int to, double wide) {
        if (to == still.length - 1 && pieces.plans.goal != null) {
            return tail;
        }
        int ticks = tail.end().tick;
        FastPlayer[] last = new FastPlayer[ticks + 1];
        last[ticks] = still[to];
        last[ticks - 1] = still[to - 1];
        return tail.pinned(last, wide);
    }
}
