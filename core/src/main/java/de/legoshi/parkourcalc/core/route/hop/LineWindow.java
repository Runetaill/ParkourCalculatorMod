package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class LineWindow {

    static final int STARTS = 30;
    private static final int SEES = 90;
    private static final int SOONEST = 15;
    private static final int BEHIND = 115;
    private static final int MOST_PADS = 40;
    private static final double OLD = 1.0e6;
    private static final double FASTER = 1.1;
    private static final double ALIKE = 1.0e-5;
    private static final long LOOKS = 100_000L;
    private static final int[] OPENED = {10, 30, 100, 300};

    private static final class Mine {
        private final Object pad;
        private final double gain;
        private final int ticks;

        private Mine(Object pad, double gain, int ticks) {
            this.pad = pad;
            this.gain = gain;
            this.ticks = ticks;
        }
    }

    private static final class Start {
        private final int at;
        private LineMeet meet;
        private int turns;
        private boolean busy;

        private Start(int at) {
            this.at = at;
        }
    }

    interface Job {
        void runs(LineDesk desk, BooleanSupplier over, LineReach.Joins joins);
    }

    private final LineReach reach;
    private final LineReach.Pieces pieces;
    final int first;
    final int last;
    private final int until;
    private final int less;
    private final List<Start> starts = new ArrayList<Start>();
    private final PriorityQueue<Mine> mines = new PriorityQueue<Mine>(Comparator.comparingDouble((Mine one) -> -one.gain));
    private final Set<Object> asked = new HashSet<Object>();
    private final Map<Object, Integer> soonest = new HashMap<Object, Integer>();
    private final double fastest;
    private int mining;
    private int mined;
    private LineBack back;
    private boolean looking;
    int moved;
    volatile boolean gone;

    LineWindow(LineReach reach, LineReach.Pieces pieces, List<Integer> at, int less) {
        this.reach = reach;
        this.pieces = pieces;
        this.less = less;
        first = at.get(0);
        last = at.get(at.size() - 1);
        until = Math.min(reach.still.length - 1, first + SEES + SOONEST);
        at.forEach(row -> starts.add(new Start(row)));
        double top = 0.0;
        for (int row = first + 1; row <= until; row++) {
            top = Math.max(top, far(reach.still[row - 1], reach.still[row]));
        }
        fastest = FASTER * top;
        for (int row : reach.landings(first, until)) {
            if (reach.isKnown(row) && soonest.putIfAbsent(reach.pad(row), row) == null) {
                mines.add(new Mine(reach.pad(row), OLD, row));
            }
        }
    }

    private static double far(FastPlayer a, FastPlayer b) {
        return Math.hypot(a.posX - b.posX, a.posZ - b.posZ);
    }

    private double gain(Object pad, int ticks) {
        double[][] tops = pieces.pad(pad).tops;
        double best = -1.0;
        for (int row = ticks + 1; row <= until; row++) {
            FastPlayer p = reach.still[row];
            double gap = Double.MAX_VALUE;
            for (double[] top : tops) {
                gap = Math.min(gap, HopRects.gap(top, new double[]{p.posX, p.posX, p.posZ, p.posZ}));
            }
            best = Math.max(best, row - ticks - gap / fastest);
        }
        return best;
    }

    private void asks(Object pad, int ticks) {
        Integer known = soonest.get(pad);
        if (pad == LinePlans.GOAL || known != null && known <= ticks) {
            return;
        }
        soonest.put(pad, ticks);
        double gain = gain(pad, ticks);
        if (gain >= less) {
            mines.add(new Mine(pad, gain, ticks));
        }
    }

    Job next(int turn) {
        if (gone) {
            return null;
        }
        if (turn == 0 && back == null) {
            while (!mines.isEmpty() && mined < MOST_PADS) {
                Mine one = mines.poll();
                if (asked.add(one.pad)) {
                    mining++;
                    mined += one.gain == OLD ? 0 : 1;
                    return (desk, over, joins) -> mines(one);
                }
                spreads(one);
            }
            if (mining == 0 && !looking) {
                looking = true;
                return (desk, over, joins) -> looks(desk, over);
            }
            return null;
        }
        if (back == null) {
            return null;
        }
        for (Start start : starts) {
            if (start.turns == turn && !start.busy) {
                start.busy = true;
                return (desk, over, joins) -> meets(start, desk, over, joins);
            }
        }
        return null;
    }

    List<Integer> rows() {
        List<Integer> out = new ArrayList<Integer>();
        starts.forEach(start -> out.add(start.at));
        return out;
    }

    boolean isThrough() {
        return gone || back != null && starts.stream().allMatch(start -> start.turns >= OPENED.length && !start.busy);
    }

    private void mines(Mine one) {
        pieces.groups(one.pad);
        synchronized (pieces) {
            mining--;
            spreads(one);
        }
    }

    private void spreads(Mine one) {
        for (LineReach.Pieces.Group group : pieces.from(one.pad)) {
            asks(group.to, one.ticks + group.least());
        }
    }

    private void looks(LineDesk desk, BooleanSupplier over) {
        long most = desk.steps() + LOOKS;
        for (int row : reach.landings(first, until + BEHIND)) {
            reach.old(row);
        }
        Map<Object, Integer> known;
        synchronized (pieces) {
            known = new HashMap<Object, Integer>(soonest);
        }
        LineBack made = new LineBack(reach, pieces);
        made.looks(desk, known, first, first + SOONEST, until, () -> desk.steps() > most || over.getAsBoolean());
        synchronized (pieces) {
            back = made;
            looking = false;
        }
    }

    private void meets(Start start, LineDesk desk, BooleanSupplier over, LineReach.Joins joins) {
        if (start.meet == null) {
            start.meet = new LineMeet(reach, pieces, back, start.at, less);
        }
        start.meet.goesOn(desk, OPENED[start.turns], over, joins);
        synchronized (pieces) {
            start.busy = false;
            start.turns = start.meet.isThrough() ? OPENED.length : start.turns + 1;
            if (start.turns >= OPENED.length) {
                start.meet = null;
            }
            if (isThrough()) {
                back.at.clear();
            }
        }
    }

    static int turns() {
        return OPENED.length;
    }

    boolean fits(FastPlayer[] states, int shift) {
        int end = Math.min(reach.still.length - 1, until + BEHIND);
        if (first + shift < 0 || end + shift >= states.length || end == reach.still.length - 1 != (end + shift == states.length - 1)) {
            return false;
        }
        for (int row = first; row <= end; row++) {
            FastPlayer a = reach.still[row];
            FastPlayer b = states[row + shift];
            if (Math.abs(a.posX - b.posX) > ALIKE || Math.abs(a.posZ - b.posZ) > ALIKE || a.posY != b.posY) {
                return false;
            }
        }
        return true;
    }
}
