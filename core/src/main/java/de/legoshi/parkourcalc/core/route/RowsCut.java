package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.RowsSpans.Known;
import de.legoshi.parkourcalc.core.route.RowsSpans.Span;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RungGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRest;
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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class RowsCut {

    private static final double SAME_HEIGHT = 1.0e-9;
    private static final double NEAR = 0.1;
    private static final double JOINED_NANOS = 2.0e8;
    private static final double JOINED_SHARE = 5.6;
    private static final long IDLE_NANOS = 20_000_000L;
    private static final int FEW = 2;
    private static final int MANY = 5;
    private static final double SOON_NANOS = 4.0e8;
    private static final double THROUGH_NANOS = 6.4e9;
    private static final long THROUGH_QUIET_NANOS = 2_000_000_000L;
    private static final long ROW_NANOS = 100_000_000L;
    private static final long LOOK_NANOS = 20_000_000L;
    private static final long LEFT_NANOS = 1_000_000_000L;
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
    private volatile Through asked;
    private volatile Through through;
    private volatile JoinedCut joined;
    private Played joinedOn;
    private long joinedFor;
    private int joining;
    private boolean dry;
    private volatile Played seen;
    private final AtomicLong looked = new AtomicLong();
    private final Map<Integer, HopRest> rests = new HashMap<Integer, HopRest>();
    private Played restsOf;
    private final boolean still;
    private volatile RouteGoal goal;
    private final int size;
    private final FastWorld[] before;
    private final FastWorld[] later;

    RowsCut(List<InputRow> route, List<InputRow> behind, FastPlayer from, FastWorld[] before, FastWorld[] later) {
        this(route, behind, from, before, later, new HopScenes());
    }

    private RowsCut(List<InputRow> route, List<InputRow> behind, FastPlayer from, FastWorld[] before, FastWorld[] later, HopScenes scenes) {
        this(route, behind, from, before, later, () -> new RouteHops(scenes));
        scenes.covers(before[0], old.states);
    }

    RowsCut(List<InputRow> route, List<InputRow> behind, FastPlayer from, FastWorld[] before, FastWorld[] later, Supplier<RouteHops> engines) {
        this.engines = engines;
        this.before = before;
        this.later = later;
        size = route.size();
        still = Arrays.stream(before).allMatch(world -> world == before[0]);
        List<InputRow> all = new ArrayList<InputRow>(route);
        all.addAll(behind);
        old = RouteRows.play(all, from, worlds(0, size, all.size()));
        spans = new RowsSpans(before);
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

    boolean isThrough() {
        long last = looked.get();
        if (System.nanoTime() - last > LOOK_NANOS && looked.compareAndSet(last, System.nanoTime())) {
            looks(seen);
        }
        Through quiet = through;
        return quiet != null && System.nanoTime() - quiet.at > THROUGH_QUIET_NANOS;
    }

    private void looks(Played way) {
        Through last = through;
        seen = way;
        if (way == null || last != null && last.way == way) {
            return;
        }
        Through single = asked;
        if ((single == null || single.way != way) && spans.isThrough(way, THROUGH_NANOS)) {
            single = new Through(way, System.nanoTime());
            asked = single;
        }
        boolean ends = single != null && single.way == way && (joinedRank(way) > THROUGH_NANOS || System.nanoTime() - single.at > way.keys.length * ROW_NANOS);
        through = ends ? new Through(way, System.nanoTime()) : null;
    }

    private static final class Through {
        private final Played way;
        private final long at;

        private Through(Played way, long at) {
            this.way = way;
            this.at = at;
        }
    }

    void spans(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found, Runnable then) {
        goal = task.goal;
        joined = JoinedCut.fits(task.goal, before) ? new JoinedCut(before[0], task.goal) : null;
        double since = task.threads >= MANY ? 0.0 : task.threads > FEW ? SOON_NANOS : THROUGH_NANOS;
        BooleanSupplier begins = () -> since == 0.0 || spans.isThrough(now.get(), since);
        List<Thread> crew = new ArrayList<Thread>();
        for (int i = 1; i < task.threads; i++) {
            boolean joins = task.threads >= MANY && i == 1;
            crew.add(task.beside(() -> work(now, task, () -> false, joins, found)));
        }
        crew.add(task.beside(() -> {
            work(now, task, begins, false, found);
            then.run();
            work(now, task, () -> false, false, found);
        }));
        try {
            waits(crew, task);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waits(List<Thread> crew, RouteEngine.Task task) throws InterruptedException {
        long over = 0L;
        for (Thread t : crew) {
            while (t.isAlive() && (over == 0L || System.nanoTime() - over < LEFT_NANOS)) {
                t.join(LOOK_NANOS / 1_000_000L);
                over = over == 0L && task.over() ? System.nanoTime() : over;
            }
        }
    }

    private void work(Supplier<Played> now, RouteEngine.Task task, BooleanSupplier ends, boolean joins, RouteEngine.Found found) {
        while (!task.over() && !ends.getAsBoolean()) {
            Played way = now.get();
            looks(way);
            if (way != null && (joins || spans.isThrough(way, joinedRank(way))) && joins(way, now, task, found)) {
                continue;
            }
            Span span = way == null || joined != null && spans.isThrough(way) ? null : spans.next(way);
            if (span == null) {
                boolean alone = busy.get() == 0;
                boolean any = way != null && joins(way, now, task, found);
                settled = alone && !any && busy.get() == 0;
                if (!any) {
                    LockSupport.parkNanos(IDLE_NANOS);
                }
                continue;
            }
            settled = joined == null && spans.isThrough(way);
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
        if (span.isWild()) {
            known.runs = known.runs == null ? new RouteWild(Arrays.copyOfRange(piece.way.keys, piece.from, piece.to), Arrays.copyOfRange(piece.way.yaws, piece.from, piece.to), System.nanoTime()) : known.runs;
            piece.lets = false;
            shorten(piece, span.nanos, now, task, known.runs, found);
            return false;
        }
        known.search = known.search == null ? engines.get().along(Arrays.copyOfRange(piece.way.states, piece.from, piece.to + 1)) : known.search;
        Played way = piece.way;
        int from = piece.from;
        int to = piece.to;
        if (still && to < way.keys.length && piece.last.onGround) {
            known.search.follows(rest(way, to), (keys, yaws, rejoined) -> {
                Piece longer = new Piece(way, from, to + rejoined, piece.lead);
                piece.taken |= takes(longer, joined(piece.lead.keys, keys), joined(piece.lead.yaws, yaws), now, found);
                return piece.taken;
            });
        }
        shorten(piece, span.nanos, now, task, known.search, found);
        return known.search.isSpent();
    }

    private synchronized HopRest rest(Played way, int to) {
        if (way != restsOf) {
            restsOf = way;
            rests.clear();
        }
        return rests.computeIfAbsent(to, from -> new HopRest(before[0], way.states, from, goal));
    }

    private boolean joins(Played way, Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        if (joined == null) {
            return false;
        }
        busy.incrementAndGet();
        joins(way);
        boolean any = true;
        try {
            any = joined.next(now, task, found);
            return any;
        } finally {
            joined(way, any);
            busy.decrementAndGet();
        }
    }

    private synchronized void joins(Played way) {
        if (way != joinedOn) {
            joinedOn = way;
            joinedFor = 0L;
            joining = 0;
            dry = false;
        }
        joinedFor -= System.nanoTime();
        joining++;
    }

    private synchronized void joined(Played way, boolean any) {
        if (way == joinedOn) {
            joinedFor += System.nanoTime();
            joining--;
            dry |= !any && joining == 0;
        }
    }

    private synchronized double joinedRank(Played way) {
        if (joined == null || way == null || dry && way == joinedOn) {
            return Double.POSITIVE_INFINITY;
        }
        return way != joinedOn ? 0.0 : joining * JOINED_NANOS + (joinedFor + joining * System.nanoTime()) * JOINED_SHARE / way.keys.length;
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
        RouteEngine.Task part = task.to(piece.last == null ? task.goal : piece.last.onGround ? near(piece.last) : rung(piece.last), worlds(at, n, n - at), piece.lead.player, () -> most, over);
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
            if (!piece.last.onGround) {
                new Arrival(keys, yaws, p).joins(piece.arrivals);
                return false;
            }
            if (!same(p, way.states[piece.to])) return false;
            back = returns(piece, at, p);
            for (int late = 0; back.keys == null && piece.lets && p.sprinting && !way.states[piece.to].sprinting && late < Math.min(LATE, 2 * keys.length); late++) {
                some = lets(keys, late / 2 + 1, late % 2 == 1);
                FastPlayer q = played(piece, some, yaws);
                back = same(q, way.states[piece.to]) && !q.sprinting ? returns(piece, at, q) : back;
            }
            if (back.keys == null) {
                return new Arrival(keys, yaws, p).joins(piece.arrivals) && !piece.lets && still && rejoins(piece, keys, yaws, found);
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

    private boolean rejoins(Piece piece, int[] keys, float[] yaws, RouteEngine.Found found) {
        Played way = piece.way;
        int from = piece.from;
        int to = piece.to;
        return rest(way, to).joins(states(piece, keys, yaws), () -> piece.gone, (allKeys, allYaws, rejoined) -> splices(new Piece(way, from, to + rejoined), allKeys, allYaws, found));
    }

    private FastPlayer played(Piece piece, int[] keys, float[] yaws) {
        return states(piece, keys, yaws)[keys.length];
    }

    private FastPlayer[] states(Piece piece, int[] keys, float[] yaws) {
        FastPlayer[] out = new FastPlayer[keys.length + 1];
        Movement189 movement = Movement189.on(before[0]);
        out[0] = piece.way.states[piece.from].copy();
        for (int i = 0; i < keys.length; i++) {
            FastPlayer p = out[i].copy();
            p.yaw = yaws[i];
            movement.world(before[Math.min(piece.from + i, before.length - 1)]);
            movement.tick(p, keys[i]);
            out[i + 1] = p;
        }
        return out;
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

    private static RungGoal rung(FastPlayer p) {
        return new RungGoal((int) Math.floor(p.posX), (int) Math.floor(p.posY), (int) Math.floor(p.posZ));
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
