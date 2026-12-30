package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.far.StepWays;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;

final class RowsStretches {

    static final int LONG = 350;
    private static final int SIZE = 160;
    private static final int EVERY = 80;
    private static final double HAIR = 5.0e-4;
    private static final long TURN_NANOS = 200_000_000L;
    private static final int MOST_OPEN = (int) Math.max(6L, Runtime.getRuntime().maxMemory() / 80_000_000L);
    private static final long THROUGH_NANOS = 8_000_000_000L;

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
        private volatile StepWays ways;
        private long spent;
        private boolean busy;

        private Stretch(Played way, int from, int to) {
            first = way.states[from];
            last = to == way.keys.length ? null : way.states[to];
            place = new Place(way, from, to);
        }

        private boolean moves(Played now) {
            int from = RowsSpans.place(now, first, 0, HAIR);
            int to = from < 0 ? -1 : last == null ? now.keys.length : RowsSpans.place(now, last, from + 1, HAIR);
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
    private volatile List<Stretch> stretches = new ArrayList<Stretch>();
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
            if (next.ways == null) {
                next.ways = maker.ways(next, stretches.size());
            }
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
        boolean full = stretches.stream().filter(one -> one.busy || one.ways != null).count() >= MOST_OPEN;
        Stretch next = least(one -> one.ways != null || !full);
        Stretch closed = full ? least(one -> one.ways == null) : null;
        if (next != null && closed != null && next.spent >= closed.spent + THROUGH_NANOS) {
            next.ways = null;
            next = closed;
        }
        if (next != null) {
            next.busy = true;
        }
        return next;
    }

    private Stretch least(Predicate<Stretch> may) {
        return stretches.stream().filter(one -> !one.busy && may.test(one)).min(Comparator.comparingLong(one -> one.spent)).orElse(null);
    }

    synchronized boolean isThrough() {
        return stretches.stream().allMatch(one -> one.spent >= THROUGH_NANOS);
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
