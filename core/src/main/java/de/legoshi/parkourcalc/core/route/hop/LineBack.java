package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.function.BooleanSupplier;

final class LineBack {

    private static final int HOLDS = 14;
    private static final int DEEPEST = 70;
    private static final int KEPT = 12;
    private static final int BEHIND = 2;
    private static final int MOST_WAITS = 5;
    private static final int STEPS = 200;
    private static final int NEAR = 30;

    static final class Label {
        final LinePlans.Leg first;
        final int left;
        final int to;
        final Label next;
        private final int waits;
        private final HopTail near;
        private final boolean whole;
        private HopTail rest;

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

        private Label(LinePlans.Leg first, int waits, Label next) {
            this.first = first;
            this.waits = waits;
            this.next = next;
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

        private HopTail near(int most) {
            if (next == null) {
                return rest;
            }
            int ticks = first.ticks + waits;
            HopTail after = ticks >= most ? null : next.near(most - ticks);
            return ticks >= most ? first.tail : after == null ? null : more(first.tail.then(after), first.ticks, waits);
        }

        synchronized HopTail rest() {
            if (rest == null) {
                HopTail after = next.rest();
                rest = after == null ? null : more(first.tail.then(after), first.ticks, waits);
            }
            return rest;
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

    private Map<Object, Integer> soonest;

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
            while (reach.old(to) != null && (to < k + HOLDS || count < BEHIND) && (count == 0 || rest != null)) {
                rest = count == 0 ? leg.tail : rest.then(reach.old(to).tail);
                to += reach.old(to).ticks;
                count++;
            }
            if (rest == null) {
                continue;
            }
            Label label = new Label(leg, rest, k, to);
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
            adds(label);
            grows(label, from, open);
        }
        while (!open.isEmpty() && !over.getAsBoolean()) {
            Ask one = open.poll();
            Object pad = one.leg == null ? one.group.from : one.leg.from;
            Object to = one.leg == null ? one.group.to : one.leg.to;
            List<Label> known = at.getOrDefault(pad, Collections.<Label>emptyList());
            if (known.size() >= KEPT && known.get(KEPT - 1).left >= one.left || known.stream().filter(label -> label.left >= one.left && label.first.to.equals(to)).count() >= 2) {
                continue;
            }
            if (one.leg == null) {
                one.group.kept().forEach(leg -> grows(one.next, leg, from, open));
                continue;
            }
            int waits = pieces.waits(one.leg, one.next.first);
            Label label = waits < 0 ? null : fits(desk, one, waits);
            if (label == null) {
                continue;
            }
            adds(label);
            grows(label, from, open);
        }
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

    private static HopTail more(HopTail tail, int joint, int waits) {
        for (int i = 0; i < waits && tail != null; i++) {
            HopNode longer = HopLines.more(new HopTree(tail.goal, tail.start), tail, joint);
            tail = longer == null ? null : tail.like(longer);
        }
        return tail;
    }

    private Label fits(LineDesk desk, Ask one, int waits) {
        HopTail tail = LineFree.tail(Collections.singletonList(one.leg));
        tail = tail == null || one.next.near == null ? null : more(tail.then(one.next.near), one.leg.ticks + 2, waits);
        for (int more = waits; tail != null && more <= Math.max(MOST_WAITS, waits); more++) {
            HopTail held = one.next.whole ? pinned(tail, one.next.to) : tail;
            LineDesk.Fit fit = held == null ? null : LineFree.fits(desk, held, 0.05, STEPS);
            if (fit == null) {
                return null;
            }
            if (fit.miss < LinePlans.NEARLY) {
                return new Label(one.leg, more, one.next);
            }
            tail = more(tail, one.leg.ticks + 2, 1);
        }
        return null;
    }

    int best(Object pad) {
        List<Label> all = at.get(pad);
        return all == null ? -1 : all.get(0).left;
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
