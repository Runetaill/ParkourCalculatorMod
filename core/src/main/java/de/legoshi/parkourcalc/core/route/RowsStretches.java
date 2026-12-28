package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.far.StepWays;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

final class RowsStretches {

    static final int LONG = 250;
    private static final int SIZE = 160;
    private static final int EVERY = 80;
    private static final long TURN_NANOS = 200_000_000L;

    interface Maker {
        StepWays ways(Stretch stretch, int sharers);
    }

    static final class Place {
        final Played way;
        final int from;
        final int to;
        private final StepWays.Way part;

        private Place(Played way, int from, int to) {
            this.way = way;
            this.from = from;
            this.to = to;
            part = new StepWays.Way(Arrays.copyOfRange(way.keys, from, to), Arrays.copyOfRange(way.yaws, from, to), Arrays.copyOfRange(way.states, from, to + 1));
        }

        private boolean isNear(int first, int last) {
            return Math.abs(from - first) < EVERY / 2 && Math.abs(to - last) < EVERY / 2;
        }
    }

    static final class Stretch {
        final FastPlayer first;
        final FastPlayer last;
        private volatile Place place;
        private StepWays ways;
        private long spent;
        private boolean busy;

        private Stretch(Played way, int from, int to) {
            first = way.states[from];
            last = to == way.keys.length ? null : way.states[to];
            place = new Place(way, from, to);
        }

        private boolean moves(Played now) {
            int from = RowsSpans.place(now, first, 0);
            int to = from < 0 ? -1 : last == null ? now.keys.length : RowsSpans.place(now, last, from + 1);
            if (to < 0) {
                return false;
            }
            place = new Place(now, from, to);
            return true;
        }

        Place place() {
            return place;
        }

        StepWays.Way part() {
            return place.part;
        }
    }

    private final Maker maker;
    private List<Stretch> stretches = new ArrayList<Stretch>();
    private Played seen;

    RowsStretches(Maker maker) {
        this.maker = maker;
    }

    boolean work(Played way, BooleanSupplier over) {
        Stretch next = way == null ? null : next(way);
        if (next == null) {
            return false;
        }
        long began = System.nanoTime();
        boolean[] full = {false};
        try {
            next.ways.work(() -> {
                full[0] = System.nanoTime() - began > TURN_NANOS;
                return full[0] || over.getAsBoolean();
            });
        } finally {
            ends(next, Math.max(TURN_NANOS, System.nanoTime() - began));
        }
        return full[0];
    }

    private synchronized Stretch next(Played way) {
        looks(way);
        Stretch next = stretches.stream().filter(one -> !one.busy).min(Comparator.comparingLong(one -> one.spent)).orElse(null);
        if (next != null) {
            next.busy = true;
            next.ways = next.ways == null ? maker.ways(next, stretches.size()) : next.ways;
        }
        return next;
    }

    private synchronized void ends(Stretch stretch, long nanos) {
        stretch.busy = false;
        stretch.spent += nanos;
    }

    synchronized List<Stretch> looks(Played way) {
        if (way == null || way == seen) {
            return stretches;
        }
        seen = way;
        List<Stretch> kept = stretches.stream().filter(one -> one.moves(way)).collect(Collectors.toCollection(ArrayList::new));
        List<Stretch> all = new ArrayList<Stretch>();
        int n = way.keys.length;
        for (int at = 0; at == 0 || at + EVERY < n; at += EVERY) {
            int from = lands(way, at, 0);
            int to = n - from < SIZE + EVERY / 2 ? n : lands(way, from + SIZE, from + EVERY);
            Stretch near = kept.stream().filter(one -> one.place.isNear(from, to)).findFirst().orElse(null);
            all.add(near == null ? new Stretch(way, from, to) : near);
            kept.remove(near);
        }
        stretches = all;
        return all;
    }

    private static int lands(Played way, int at, int least) {
        int t = at;
        while (t > least && !(way.states[t].onGround && !way.states[t - 1].onGround)) {
            t--;
        }
        return t > least ? t : at;
    }
}
