package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.RowsSpans.Known;
import de.legoshi.parkourcalc.core.route.RowsSpans.Span;
import de.legoshi.parkourcalc.core.route.far.StepShortcuts;
import de.legoshi.parkourcalc.core.route.far.StepSkips;
import de.legoshi.parkourcalc.core.route.far.StepWays;
import de.legoshi.parkourcalc.core.route.far.WayShapes;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RungGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRest;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.LineWays;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsJoined;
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

    private static final int OTHERS = 8;
    private static final int LONG_OTHERS = 2;
    private static final int LINES = 4;
    private static final long OTHERS_NANOS = 400_000_000L;
    private static final double WEAKER = 1.0e-3;
    private static final double NEAR = 0.1;
    private static final double SLOW = 0.2;
    private static final double JOINED_NANOS = 2.0e8;
    private static final double JOINED_SHARE = 16.0;
    private static final double JOINED_THROUGH_NANOS = 1.8e10;
    private static final long TURN_NANOS = 200_000_000L;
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
    private final HopScenes scenes;
    private final Supplier<RouteHops> engines;
    private final Object waysLock = new Object();
    private StepWays ways;
    private RouteEngine.Task waysTask;
    private StepShortcuts shortcuts;
    private volatile RowsStretches stretches;
    private final WayShapes shapes = new WayShapes();
    private final AtomicInteger busy = new AtomicInteger();
    private volatile boolean settled;
    private volatile long firstWay;
    private volatile Through asked;
    private volatile Through through;
    private volatile JoinedCut joined;
    private volatile LineWays lines;
    private volatile StepSkips skips;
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
        this(route, behind, from, before, later, scenes, () -> new RouteHops(scenes));
        scenes.covers(before[0], old.states);
    }

    RowsCut(List<InputRow> route, List<InputRow> behind, FastPlayer from, FastWorld[] before, FastWorld[] later, HopScenes scenes, Supplier<RouteHops> engines) {
        this.scenes = scenes;
        this.engines = engines;
        this.later = later;
        size = route.size();
        this.before = ModelReplay.until(before, size);
        still = this.before.length == 1;
        List<InputRow> all = new ArrayList<InputRow>(route);
        all.addAll(behind);
        old = RouteRows.play(all, from, worlds(0, size, all.size()));
        spans = new RowsSpans(this.before);
    }

    boolean cut(Played way, int below, BooleanSupplier over, RouteEngine.Found found) {
        boolean any = false;
        for (int saved = Math.max(1, size - below + 1); saved < size; saved++) {
            RowsJoined best = null;
            double least = Double.POSITIVE_INFINITY;
            for (int at = 0; at < way.keys.length && at + saved <= size && !over.getAsBoolean(); at++) {
                if (!way.states[at].isLevelWith(old.states[at + saved])) continue;
                RowsReturn.Result back = RowsReturn.after(worlds(at, size - saved, old.keys.length), way.states[at].copy(), old.keys, old.yaws, old.states, at + saved, over);
                if (back.keys == null) continue;
                RowsJoined all = RowsJoined.within(Arrays.copyOf(old.keys, size), Arrays.copyOf(old.yaws, size), 0, at + saved, Arrays.copyOf(way.keys, at), Arrays.copyOf(way.yaws, at), back);
                double rough = rough(way.states[0].yaw, all.yaws);
                if (rough >= least) continue;
                least = rough;
                best = all;
            }
            if (best == null || !found.take(best.keys, best.yaws)) return any;
            any = true;
        }
        return any;
    }

    boolean settled() {
        return settled && isStretched();
    }

    private boolean isStretched() {
        RowsStretches all = stretches;
        LineWays plans = lines;
        return (all == null || all.isThrough()) && (plans == null || plans.isThrough());
    }

    boolean isThrough() {
        long last = looked.get();
        if (System.nanoTime() - last > LOOK_NANOS && looked.compareAndSet(last, System.nanoTime())) {
            looks(seen);
        }
        Through quiet = through;
        return quiet != null && System.nanoTime() - quiet.at > THROUGH_QUIET_NANOS && isStretched();
    }

    boolean isThrough(Played way, double nanos) {
        return spans.isThrough(way, nanos);
    }

    void keepsEnd() {
        spans.keepsEnd = true;
    }

    void waysUntil(RouteEngine.Task task) {
        waysTask = task;
    }

    void shares(int sharers) {
        spans.sharers = sharers;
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
        boolean ends = single != null && single.way == way && (joinedRank(way) > JOINED_THROUGH_NANOS || System.nanoTime() - single.at > way.keys.length * ROW_NANOS);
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
        joined = spans.keepsEnd || JoinedCut.fits(task.goal) ? new JoinedCut(scenes, before, task.goal, spans.keepsEnd) : null;
        lines = LINES == 0 || spans.keepsEnd || !JoinedCut.fits(task.goal) ? null : new LineWays(scenes, JoinedCut.stand(task.goal), 0);
        double since = task.threads >= MANY ? 0.0 : task.threads > FEW ? SOON_NANOS : THROUGH_NANOS;
        BooleanSupplier begins = () -> since == 0.0 || spans.isThrough(now.get(), since);
        List<Thread> crew = new ArrayList<Thread>();
        for (int i = 1; i < task.threads; i++) {
            boolean joins = task.threads >= MANY && i == 1;
            boolean others = still && i >= task.threads - Math.max(1, task.threads / (size > RowsStretches.LONG ? LONG_OTHERS : OTHERS));
            boolean lined = lines != null && i <= Math.max(1, task.threads / LINES) && task.threads > FEW;
            crew.add(task.beside(() -> {
                if (lined) {
                    lines(now, task, found);
                    work(now, task, () -> false, false, found);
                    return;
                }
                if (others) {
                    work(now, task, () -> isOlder(now, OTHERS_NANOS), joins, found);
                    ways(now, task, found);
                }
                work(now, task, () -> false, joins, found);
            }));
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

    private boolean isOlder(Supplier<Played> now, long nanos) {
        if (firstWay == 0L && now.get() != null) {
            firstWay = System.nanoTime();
        }
        return firstWay != 0L && System.nanoTime() - firstWay > nanos;
    }

    void ways(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        while (now.get() == null) {
            if (task.over()) {
                return;
            }
            LockSupport.parkNanos(IDLE_NANOS);
        }
        if (waysTask != null || now.get().keys.length <= RowsStretches.LONG) {
            ways(task, now, found).work(task::over);
            return;
        }
        synchronized (waysLock) {
            stretches = stretches != null ? stretches : new RowsStretches((stretch, sharers) -> ways(stretch, sharers, task, now, found));
        }
        while (!task.over()) {
            if (!stretches.work(now.get(), task::over)) {
                LockSupport.parkNanos(IDLE_NANOS);
            }
        }
    }

    private StepWays ways(RowsStretches.Stretch stretch, int sharers, RouteEngine.Task task, Supplier<Played> now, RouteEngine.Found found) {
        RouteEngine.Task part = task.to(stretch.last == null ? task.goal : near(stretch.last), before, stretch.first, () -> stretch.part().ticks(), () -> false);
        return new StepWays(part, scenes, stretch::part, (keys, yaws) -> {
            RowsStretches.Place place = stretch.place();
            Piece piece = new Piece(place.way, place.from, place.to);
            piece.lets = false;
            boolean taken = takes(piece, keys, yaws, now, found);
            stretches.looks(now.get());
            return taken;
        }, sharers * spans.sharers, shapes);
    }

    private void lines(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        while (!task.over()) {
            Played way = now.get();
            boolean any = way != null && lines.work(before, () -> now.get().states, task::over, (route, from, to, keys, yaws) -> {
                Played old = now.get();
                if (old.states != route) {
                    return false;
                }
                Piece piece = new Piece(old, from, to);
                piece.lets = false;
                return takes(piece, keys, yaws, now, found);
            });
            if (!any) {
                LockSupport.parkNanos(IDLE_NANOS);
            }
        }
    }

    List<Thread> skips(Supplier<Played> now, RouteEngine.Task task, BooleanSupplier quiet, RouteEngine.Found found) {
        List<Thread> crew = new ArrayList<Thread>();
        if (size <= RowsStretches.LONG) {
            return crew;
        }
        StepSkips all = new StepSkips(before, new Supplier<StepWays.Way>() {
            private StepWays.Way last;

            @Override
            public synchronized StepWays.Way get() {
                Played way = now.get();
                last = way == null || last != null && last.states == way.states ? last : new StepWays.Way(way.keys, way.yaws, way.states);
                return last;
            }
        }, (route, from, to, keys, yaws) -> {
            Played old = now.get();
            Played known = old != null && old.states == route.states ? old : new Played(route.keys, route.yaws, route.states[0], before);
            Piece piece = new Piece(known, from, to);
            piece.lets = false;
            return takes(piece, keys, yaws, now, found);
        });
        skips = all;
        for (int i = 0; i < task.threads; i++) {
            crew.add(task.beside(() -> {
                while (!task.over()) {
                    if (!quiet.getAsBoolean() || !all.work(task::over)) {
                        LockSupport.parkNanos(IDLE_NANOS);
                    }
                }
            }));
        }
        return crew;
    }

    boolean isSkipped() {
        return size <= RowsStretches.LONG || skips != null && skips.isThrough();
    }

    void waysWithChains(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        ways(task, now, found).withChainsSoon().work(task::over);
    }

    void shortcuts(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        StepWays all = ways(task, now, found);
        synchronized (waysLock) {
            shortcuts = shortcuts != null ? shortcuts : new StepShortcuts(task, all, () -> way(now), spans.sharers);
        }
        while (!task.over()) {
            shortcuts.work(turn(task));
            all.work(turn(task));
        }
    }

    private static BooleanSupplier turn(RouteEngine.Task task) {
        long until = System.nanoTime() + TURN_NANOS;
        return () -> task.over() || System.nanoTime() > until;
    }

    private static StepWays.Way way(Supplier<Played> now) {
        Played way = now.get();
        return new StepWays.Way(way.keys, way.yaws, way.states);
    }

    private StepWays ways(RouteEngine.Task task, Supplier<Played> now, RouteEngine.Found found) {
        synchronized (waysLock) {
            ways = ways != null ? ways : new StepWays(waysTask == null ? task : waysTask, scenes, () -> way(now), found, spans.sharers);
            return ways;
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
                spans.ends(span, done, piece.arrivals, piece.saved);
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
        if (to < way.keys.length && piece.last.onGround && steady(piece) != null) {
            known.search.follows(rest(piece), (keys, yaws, rejoined) -> {
                Piece longer = new Piece(way, from, to + rejoined, piece.lead);
                RowsJoined all = RowsJoined.after(piece.lead.keys, piece.lead.yaws, keys, yaws);
                piece.taken |= takes(longer, all.keys, all.yaws, now, found);
                piece.saved += longer.saved;
                return piece.taken;
            });
        }
        shorten(piece, span.nanos, now, task, known.search, found);
        return known.search.isSpent();
    }

    private FastWorld steady(Piece piece) {
        return ModelReplay.steady(before, piece.from, Math.min(piece.way.keys.length, piece.to + HopRest.LONGEST + 1));
    }

    private synchronized HopRest rest(Piece piece) {
        Played way = piece.way;
        if (way != restsOf) {
            restsOf = way;
            rests.clear();
        }
        return rests.computeIfAbsent(piece.to, from -> new HopRest(scenes, ModelReplay.at(before, piece.to), way.states, from, spans.keepsEnd ? null : goal));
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
        private int saved;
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
        engine.search(part, (keys, yaws) -> {
            RowsJoined all = RowsJoined.after(piece.lead.keys, piece.lead.yaws, keys, yaws);
            return takes(piece, all.keys, all.yaws, now, found);
        });
    }

    private boolean takes(Piece piece, int[] keys, float[] yaws, Supplier<Played> now, RouteEngine.Found found) {
        for (int again = 0; again < AGAIN; again++) {
            Played seen = now.get();
            if (seen != null && seen != piece.way && !piece.moves(seen)) {
                return false;
            }
            if (splices(piece, keys, yaws, found)) {
                piece.taken = true;
                piece.saved += seen == null ? 0 : Math.max(1, seen.keys.length - now.get().keys.length);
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
            if (!p.isLevelWith(way.states[piece.to])) return false;
            back = returns(way, at, p, piece.to);
            for (int late = 0; back.keys == null && piece.lets && p.sprinting && !way.states[piece.to].sprinting && late < Math.min(LATE, 2 * keys.length); late++) {
                some = lets(keys, late / 2 + 1, late % 2 == 1);
                FastPlayer q = played(piece, some, yaws);
                back = q.isLevelWith(way.states[piece.to]) && !q.sprinting ? returns(way, at, q, piece.to) : back;
            }
            if (back.keys == null) {
                return new Arrival(keys, yaws, p).joins(piece.arrivals) && !piece.lets && steady(piece) != null && rejoins(piece, keys, yaws, found);
            }
        }
        RowsJoined all = RowsJoined.within(way.keys, way.yaws, piece.from, piece.to, some, yaws, back);
        return found.take(all.keys, all.yaws);
    }

    private boolean rejoins(Piece piece, int[] keys, float[] yaws, RouteEngine.Found found) {
        Played way = piece.way;
        int from = piece.from;
        int to = piece.to;
        return rest(piece).joins(ModelReplay.states(before, from, way.states[from], keys, yaws), () -> piece.gone, (allKeys, allYaws, rejoined) -> splices(new Piece(way, from, to + rejoined), allKeys, allYaws, found));
    }

    private FastPlayer played(Piece piece, int[] keys, float[] yaws) {
        return ModelReplay.states(before, piece.from, piece.way.states[piece.from], keys, yaws)[keys.length];
    }

    private RowsReturn.Result returns(Played way, int at, FastPlayer p, int to) {
        int n = way.keys.length;
        return RowsReturn.after(worlds(at, n - to + at, n), p, way.keys, way.yaws, way.states, to, () -> false);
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
                if (last || way.states[joint].isLevelWith(route.states[to]) && Far.of(way.states[joint].posX - route.states[to].posX, way.states[joint].posZ - route.states[to].posZ) < CARRIED) {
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

    private static NearGoal near(FastPlayer p) {
        return p.motionY < SLOW ? new NearGoal(p.posX, p.posY, p.posZ, NEAR) : new NearGoal(p.posX, p.posY, p.posZ, NEAR, p.motionY - WEAKER);
    }

    private static RungGoal rung(FastPlayer p) {
        return new RungGoal((int) Math.floor(p.posX), (int) Math.floor(p.posY), (int) Math.floor(p.posZ));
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
            out[i] = t < end ? ModelReplay.at(before, t) : ModelReplay.at(later, t - end);
        }
        return out;
    }
}
