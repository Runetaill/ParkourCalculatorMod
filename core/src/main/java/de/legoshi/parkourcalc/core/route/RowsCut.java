package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.RowsSpans.Known;
import de.legoshi.parkourcalc.core.route.RowsSpans.Span;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;
import de.legoshi.parkourcalc.core.route.wild.RouteWild;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class RowsCut {

    private static final double SAME_HEIGHT = 1.0e-9;
    private static final double NEAR = 0.1;
    private static final long SPAN_MOST_NANOS = 600_000_000L;
    private static final long STAYS_MOST_NANOS = 10_000_000_000L;
    private static final long QUIET_NANOS = 1_500_000_000L;
    private static final long IDLE_NANOS = 20_000_000L;
    private static final int AGAIN = 6;
    private static final int LATE = 6;
    private static final int MOST_ARRIVALS = 8;
    private static final double LIKE = 0.1;
    private static final double LIKE_SPEED = 0.03;
    private static final double CARRIED = 0.5;
    private static final long CARRY_NANOS = 200_000_000L;

    private final Played old;
    private final RowsSpans spans;
    private final Supplier<RouteHops> engines;
    private final AtomicInteger busy = new AtomicInteger();
    private volatile boolean settled;
    private volatile JoinedCut joined;
    private final int size;
    private final FastWorld[] before;
    private final FastWorld[] later;

    RowsCut(List<InputRow> route, List<InputRow> behind, FastPlayer from, FastWorld[] before, FastWorld[] later) {
        this(route, behind, from, before, later, sharing(new HopScenes()));
    }

    RowsCut(List<InputRow> route, List<InputRow> behind, FastPlayer from, FastWorld[] before, FastWorld[] later, Supplier<RouteHops> engines) {
        this.engines = engines;
        this.before = before;
        this.later = later;
        size = route.size();
        List<InputRow> all = new ArrayList<InputRow>(route);
        all.addAll(behind);
        old = RouteRows.play(all, from, worlds(0, size, all.size()));
        spans = new RowsSpans(before);
    }

    private static Supplier<RouteHops> sharing(HopScenes scenes) {
        return () -> new RouteHops(scenes);
    }

    boolean cut(Played way, int below, BooleanSupplier over, RouteEngine.Found found) {
        boolean any = false;
        for (int saved = Math.max(1, size - below + 1); saved < size; saved++) {
            int[] keys = null;
            float[] yaws = null;
            double least = Double.POSITIVE_INFINITY;
            for (int at = 0; at < way.keys.length && at + saved <= size && !over.getAsBoolean(); at++) {
                if (!same(way.states[at], old.states[at + saved])) continue;
                RowsReturn.Result back = RowsReturn.back(worlds(at, size - saved, old.keys.length), way.states[at].copy(), Arrays.copyOfRange(old.keys, at + saved, old.keys.length),
                        Arrays.copyOfRange(old.yaws, at + saved, old.yaws.length), Arrays.copyOfRange(old.states, at + saved, old.states.length), 0, null, 1, old.keys.length, over);
                if (back.keys == null) continue;
                int[] allKeys = Arrays.copyOf(way.keys, size - saved);
                float[] allYaws = Arrays.copyOf(way.yaws, size - saved);
                for (int i = at; i < allKeys.length; i++) {
                    boolean bent = i - at < back.ticks;
                    allKeys[i] = old.keys[i + saved];
                    allYaws[i] = bent ? back.yaws[i - at] : old.yaws[i + saved];
                }
                double rough = rough(way.states[0].yaw, allYaws);
                if (rough >= least) continue;
                least = rough;
                keys = allKeys;
                yaws = allYaws;
            }
            if (keys == null || !found.take(keys, yaws)) return any;
            any = true;
        }
        return any;
    }

    boolean settled() {
        return settled;
    }

    void spans(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found, int stay, Runnable then) {
        AtomicLong gain = new AtomicLong(System.nanoTime());
        BooleanSupplier quiet = () -> System.nanoTime() - gain.get() > QUIET_NANOS;
        RouteEngine.Found gains = (keys, yaws) -> {
            boolean taken = found.take(keys, yaws);
            if (taken) gain.set(System.nanoTime());
            return taken;
        };
        joined = JoinedCut.fits(task.goal, before) ? new JoinedCut(before[0], task.goal) : null;
        List<Thread> crew = new ArrayList<Thread>();
        for (int i = 1; i < task.threads; i++) {
            boolean stays = i <= stay;
            if (joined != null && i == 1 && stay > 1) {
                crew.add(task.beside(() -> {
                    while (!task.over()) {
                        if (!joins(now, task, gains)) {
                            LockSupport.parkNanos(IDLE_NANOS);
                        }
                    }
                }));
                continue;
            }
            crew.add(task.beside(() -> work(now, task, stays ? () -> false : quiet, stays ? STAYS_MOST_NANOS : SPAN_MOST_NANOS, gains)));
        }
        work(now, task, quiet, SPAN_MOST_NANOS, gains);
        then.run();
        for (Thread t : crew) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void work(Supplier<Played> now, RouteEngine.Task task, BooleanSupplier ends, long most, RouteEngine.Found found) {
        while (!task.over() && !ends.getAsBoolean()) {
            Played way = now.get();
            Span span = way == null ? null : spans.next(way, most);
            if (span == null) {
                if (most != STAYS_MOST_NANOS) return;
                boolean alone = busy.get() == 0;
                boolean joins = joins(now, task, found);
                settled = alone && !joins && busy.get() == 0;
                if (!joins) {
                    LockSupport.parkNanos(IDLE_NANOS);
                }
                continue;
            }
            settled = false;
            busy.incrementAndGet();
            boolean done = false;
            Piece piece = span.lead == null ? new Piece(way, span.from, span.to) : new Piece(way, span.from, span.to, span.lead);
            try {
                done = asks(piece, span, now, task, found);
            } finally {
                spans.ends(span, done, piece.arrivals);
                busy.decrementAndGet();
            }
        }
    }

    private boolean asks(Piece piece, Span span, Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        Known known = span.known;
        long nanos = Math.max(1L, span.nanos - known.used);
        known.used = span.nanos;
        if (span.lead == null && span.isEasy()) {
            known.wild = known.wild == null ? new RouteWild(Arrays.copyOfRange(piece.way.keys, piece.from, piece.to), Arrays.copyOfRange(piece.way.yaws, piece.from, piece.to), System.nanoTime()) : known.wild;
            piece.lets = false;
            shorten(piece, nanos, now, task, known.wild, found);
            piece.lets = true;
        }
        if (piece.taken || piece.gone) return false;
        known.hops = known.hops == null ? engines.get() : known.hops;
        shorten(piece, nanos, now, task, known.hops, found);
        return known.hops.isSpent();
    }

    private boolean joins(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        busy.incrementAndGet();
        try {
            return joined != null && joined.next(now, task, found);
        } finally {
            busy.decrementAndGet();
        }
    }

    static final class Arrival {
        private final int[] keys;
        private final float[] yaws;
        private final FastPlayer player;

        private Arrival(int[] keys, float[] yaws, FastPlayer player) {
            this.keys = keys;
            this.yaws = yaws;
            this.player = player;
        }

        int ticks() {
            return keys.length;
        }

        boolean joins(List<Arrival> all) {
            if (all.stream().anyMatch(this::isLike)) return false;
            if (all.size() == MOST_ARRIVALS) {
                Arrival last = Collections.max(all, Comparator.comparingInt(Arrival::ticks));
                if (last.ticks() <= ticks()) return false;
                all.remove(last);
            }
            return all.add(this);
        }

        private boolean isLike(Arrival other) {
            return keys.length >= other.keys.length && Far.of(player.posX - other.player.posX, player.posZ - other.player.posZ) < LIKE
                    && Far.of(player.motionX - other.player.motionX, player.motionZ - other.player.motionZ) < LIKE_SPEED;
        }
    }

    private static final class Piece {
        private Played way;
        private int from;
        private int to;
        private final Arrival lead;
        private final FastPlayer first;
        private final FastPlayer last;
        private final List<Arrival> arrivals = new ArrayList<Arrival>();
        private boolean taken;
        private boolean lets = true;
        private volatile boolean gone;
        private Played seen;

        private Piece(Played way, int from, int to) {
            this(way, from, to, new Arrival(new int[0], new float[0], way.states[from]));
        }

        private Piece(Played way, int from, int to, Arrival lead) {
            this.way = way;
            this.from = from;
            this.to = to;
            this.lead = lead;
            first = way.states[from];
            last = to == way.keys.length ? null : way.states[to];
            seen = way;
        }

        private boolean moves(Played now) {
            int start = RowsSpans.place(now, first, 0);
            int end = start < 0 ? -1 : last == null ? now.keys.length : RowsSpans.place(now, last, start + 1);
            if (end < 0) {
                return false;
            }
            way = now;
            from = start;
            to = end;
            return true;
        }

        private void looks(Played now) {
            if (now != null && now != seen && !taken) {
                seen = now;
                gone = !moves(now);
            }
        }
    }

    private void shorten(Piece piece, long nanos, Supplier<Played> now, RouteEngine.Task task, RouteEngine engine, RouteEngine.Found found) {
        long until = System.nanoTime() + nanos;
        int at = piece.from + piece.lead.keys.length;
        int most = piece.to - at;
        BooleanSupplier over = () -> {
            piece.looks(now.get());
            return piece.gone || System.nanoTime() > until;
        };
        int n = piece.way.keys.length;
        RouteEngine.Task part = task.to(piece.last == null ? task.goal : near(piece.last), worlds(at, n, n - at), piece.lead.player, () -> most, over);
        engine.search(part, (keys, yaws) -> takes(piece, joined(piece.lead.keys, keys), joined(piece.lead.yaws, yaws), now, found));
    }

    private boolean takes(Piece piece, int[] keys, float[] yaws, Supplier<Played> now, RouteEngine.Found found) {
        for (int again = 0; again < AGAIN; again++) {
            Played seen = now.get();
            if (seen != null && seen != piece.way && !piece.moves(seen)) {
                return false;
            }
            if (splices(piece, keys, yaws, found)) {
                piece.taken = true;
                return true;
            }
            if (now.get() == seen) {
                return false;
            }
        }
        return false;
    }

    private boolean splices(Piece piece, int[] keys, float[] yaws, RouteEngine.Found found) {
        Played way = piece.way;
        int n = way.keys.length;
        int at = piece.from + keys.length;
        int saved = piece.to - at;
        if (saved <= 0) return false;
        int[] some = keys;
        RowsReturn.Result back = null;
        if (piece.to < n) {
            FastPlayer p = played(piece, keys, yaws);
            if (!same(p, way.states[piece.to])) return false;
            back = returns(piece, at, p);
            for (int late = 0; back.keys == null && piece.lets && p.sprinting && !way.states[piece.to].sprinting && late < Math.min(LATE, 2 * keys.length); late++) {
                some = lets(keys, late / 2 + 1, late % 2 == 1);
                FastPlayer q = played(piece, some, yaws);
                back = same(q, way.states[piece.to]) && !q.sprinting ? returns(piece, at, q) : back;
            }
            if (back.keys == null) {
                boolean fresh = new Arrival(keys, yaws, p).joins(piece.arrivals);
                return fresh && piece.lets && bends(piece, keys, yaws, p, found);
            }
        }
        int[] allKeys = Arrays.copyOf(way.keys, n - saved);
        float[] allYaws = Arrays.copyOf(way.yaws, n - saved);
        System.arraycopy(some, 0, allKeys, piece.from, keys.length);
        System.arraycopy(yaws, 0, allYaws, piece.from, keys.length);
        for (int i = at; i < n - saved; i++) {
            allKeys[i] = way.keys[i + saved];
            allYaws[i] = i - at < back.ticks ? back.yaws[i - at] : way.yaws[i + saved];
        }
        return found.take(allKeys, allYaws);
    }

    private boolean bends(Piece piece, int[] keys, float[] yaws, FastPlayer came, RouteEngine.Found found) {
        Played way = piece.way;
        int n = way.keys.length;
        int[] allKeys = joined(keys, Arrays.copyOfRange(way.keys, piece.to, n));
        float[] allYaws = joined(yaws, Arrays.copyOfRange(way.yaws, piece.to, n));
        FastPlayer[] states = new FastPlayer[allKeys.length + 1];
        FastPlayer p = way.states[piece.from].copy();
        FastWorld[] worlds = worlds(piece.from, way.keys.length - piece.to + piece.from + keys.length, allKeys.length);
        Movement189 movement = Movement189.on(worlds[0]);
        for (int i = 0; i < keys.length; i++) {
            states[i] = p.copy();
            p.yaw = yaws[i];
            movement.world(worlds[i]);
            movement.tick(p, keys[i]);
        }
        System.arraycopy(way.states, piece.to, states, keys.length, n - piece.to + 1);
        RowsReturn.Result back = RowsReturn.back(worlds, way.states[piece.from].copy(), allKeys, allYaws, states, keys.length, came, keys.length + 1, allKeys.length, () -> false);
        if (back.keys == null) return false;
        System.arraycopy(back.yaws, 0, allYaws, 0, back.ticks);
        return found.take(joined(Arrays.copyOf(way.keys, piece.from), allKeys), joined(Arrays.copyOf(way.yaws, piece.from), allYaws));
    }

    private FastPlayer played(Piece piece, int[] keys, float[] yaws) {
        FastPlayer p = piece.way.states[piece.from].copy();
        Movement189 movement = Movement189.on(before[0]);
        for (int i = 0; i < keys.length; i++) {
            p.yaw = yaws[i];
            movement.world(before[Math.min(piece.from + i, before.length - 1)]);
            movement.tick(p, keys[i]);
        }
        return p;
    }

    private RowsReturn.Result returns(Piece piece, int at, FastPlayer p) {
        Played way = piece.way;
        int n = way.keys.length;
        return RowsReturn.back(worlds(at, n - piece.to + at, n), p.copy(), Arrays.copyOfRange(way.keys, piece.to, n), Arrays.copyOfRange(way.yaws, piece.to, n), Arrays.copyOfRange(way.states, piece.to, n + 1), 1, n);
    }

    private static int[] lets(int[] keys, int late, boolean walks) {
        int[] out = keys.clone();
        out[keys.length - late] &= ~FastMovement.W;
        for (int i = keys.length - late + 1; walks && i < keys.length; i++) {
            out[i] &= ~FastMovement.SPRINT;
        }
        return out;
    }

    boolean carries(Played way, Played base, Supplier<Played> now, RouteEngine.Found found) {
        Played route = now.get();
        if (route == null || route == base) return false;
        int same = 0;
        while (same < Math.min(way.keys.length, base.keys.length) && way.keys[same] == base.keys[same] && way.yaws[same] == base.yaws[same]) same++;
        List<Integer> joints = RowsSpans.joints(way, before);
        for (int i = joints.size() - 1; i >= 0; i--) {
            int from = joints.get(i);
            int start = from > same ? -1 : RowsSpans.place(route, way.states[from], 0);
            if (start >= 0) return carries(way, from, joints.subList(i + 1, joints.size()), route, start, now, found);
        }
        return false;
    }

    private boolean carries(Played way, int from, List<Integer> joints, Played route, int start, Supplier<Played> now, RouteEngine.Found found) {
        List<int[]> ends = new ArrayList<int[]>();
        for (int joint : joints) {
            for (int to = start + joint - from + 1; to <= route.keys.length; to++) {
                boolean last = joint == way.keys.length && to == route.keys.length;
                if (last || same(way.states[joint], route.states[to]) && Far.of(way.states[joint].posX - route.states[to].posX, way.states[joint].posZ - route.states[to].posZ) < CARRIED) {
                    ends.add(new int[]{joint, to});
                }
            }
        }
        ends.sort(Comparator.comparingInt(end -> end[0] - end[1]));
        long until = System.nanoTime() + CARRY_NANOS;
        for (int[] end : ends) {
            if (System.nanoTime() > until) return false;
            if (takes(new Piece(route, start, end[1]), Arrays.copyOfRange(way.keys, from, end[0]), Arrays.copyOfRange(way.yaws, from, end[0]), now, found)) return true;
        }
        return false;
    }

    private static int[] joined(int[] first, int[] then) {
        int[] out = Arrays.copyOf(first, first.length + then.length);
        System.arraycopy(then, 0, out, first.length, then.length);
        return out;
    }

    private static float[] joined(float[] first, float[] then) {
        float[] out = Arrays.copyOf(first, first.length + then.length);
        System.arraycopy(then, 0, out, first.length, then.length);
        return out;
    }

    private static NearGoal near(FastPlayer p) {
        return new NearGoal(p.posX, p.posY, p.posZ, NEAR);
    }

    static boolean same(FastPlayer p, FastPlayer q) {
        return p.onGround == q.onGround && p.inWater == q.inWater && Math.abs(p.posY - q.posY) < SAME_HEIGHT && Math.abs(p.motionY - q.motionY) < SAME_HEIGHT;
    }

    private static double rough(float from, float[] yaws) {
        double sum = 0.0;
        for (int i = 0; i < yaws.length; i++) {
            double turn = Math.IEEEremainder(yaws[i] - (i == 0 ? from : yaws[i - 1]), 360.0);
            sum += turn * turn;
        }
        return sum;
    }

    private FastWorld[] worlds(int from, int end, int count) {
        FastWorld[] out = new FastWorld[count + 1];
        for (int i = 0; i < out.length; i++) {
            int t = from + i;
            out[i] = t < end ? before[Math.min(t, before.length - 1)] : later[Math.min(t - end, later.length - 1)];
        }
        return out;
    }
}
