package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.button.PressSearch;
import de.legoshi.parkourcalc.core.route.far.StepWays;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class RowsParts {

    private static final int LEAST = 24;
    private static final int SIZE = 240;
    private static final int SHIFTS = 3;
    private static final int REFUSALS = 3;
    private static final double SAME = 2.0e-3;
    private static final double NEAR = 2.0e-2;
    private static final double FIRST_NANOS = 3.0e7;
    private static final double ON = 1.0e-5;
    private static final int STEERS = 60;
    private static final int LOST = 10;
    private static final int AGAIN = 4;
    private static final long STEER_NANOS = 50_000_000L;
    private static final int ROUNDS = 10;
    private static final double LONGER = 2.0;
    private static final long LEAST_MILLIS = 1500L;
    private static final long SWAP_MILLIS = 2500L;
    private static final long WAYS_SHARE = 3L;
    private static final int LANE_SHARE = 4;
    private static final double SHARED_SECONDS = 20.0;
    private static final double BEGINS = 3.0;
    private static final double FADES = 0.5;
    private static final double FAINT = 0.25;
    private static final long SHORTCUT_MILLIS = 3000L;
    private static final long LOOK_MILLIS = 100L;
    private static final int[] AROUND = {15, 30, 60};
    private static final int BEHIND = 60;
    private static final int WEB_TRIES = 2;
    private static final long PRESS_MILLIS = 6000L;
    private static final int LOOP_PASSES = 8;
    private static final int LOOP_TRIES = 3;
    private static final int[] CROSSES = {8, 3, 1};
    private static final int CROSS_PASSES = 12;
    private static final int BEFORE_LOOP = 60;
    private static final int BEHIND_LOOP = 200;

    interface Taker {
        Whole take(int[] keys, float[] yaws, int[] clicks);
    }

    static final class Whole {
        private final List<InputRow> rows;
        private final Played played;
        private final int[] clicks;
        private final FastWorld[] worlds;

        Whole(List<InputRow> rows, FastPlayer from, int[] clicks, FastWorld[] worlds) {
            this.rows = rows;
            this.clicks = clicks;
            this.worlds = worlds;
            played = RouteRows.play(rows, from, worlds);
        }

        private Whole with(Taker taker, int from, int to, Piece piece) {
            Played part = piece.way;
            int n = rows.size();
            int now = from + part.keys.length;
            int size = now + n - to;
            int[] keys = Arrays.copyOf(played.keys, size);
            float[] yaws = Arrays.copyOf(played.yaws, size);
            FastPlayer[] states = Arrays.copyOf(played.states, size + 1);
            FastWorld[] seen = new FastWorld[size + 1];
            for (int i = 0; i < seen.length; i++) seen[i] = i > from && i < now ? ModelReplay.at(piece.worlds, i - from) : ModelReplay.at(worlds, i <= from ? i : i - now + to);
            System.arraycopy(part.keys, 0, keys, from, part.keys.length);
            System.arraycopy(part.yaws, 0, yaws, from, part.yaws.length);
            System.arraycopy(part.states, 0, states, from, part.keys.length);
            System.arraycopy(played.keys, to, keys, now, n - to);
            System.arraycopy(played.yaws, to, yaws, now, n - to);
            System.arraycopy(played.states, to, states, now, n - to + 1);
            int[] pressed = clicks(from, to, piece.clicks, size - n);
            float[] plain = yaws.clone();
            float[] behind = Arrays.copyOfRange(played.yaws, to, n);
            System.arraycopy(FacingTurn.turned(part.end().yaw, behind, FacingTurn.spins(played.states[to].yaw, behind), n - to), 0, plain, now, n - to);
            Whole whole = taker.take(keys.clone(), plain, pressed);
            if (whole != null) return whole;
            float[] beside = beside(part.end(), now, keys, plain, states, seen);
            whole = beside == null ? null : taker.take(keys.clone(), beside, pressed);
            return whole != null ? whole : follows(keys, yaws, states, seen, from) ? taker.take(keys, yaws, pressed) : null;
        }

        int lands(int at, int least) {
            int t = at;
            while (t > least && !(played.states[t].onGround && !played.states[t - 1].onGround)) t--;
            return t > least ? t : at;
        }

        private static float[] beside(FastPlayer from, int at, int[] keys, float[] yaws, FastPlayer[] states, FastWorld[] seen) {
            if (at == keys.length) return null;
            FastPlayer start = from.copy();
            start.follows = false;
            float[] line = RowsUnspun.beside(start, Arrays.copyOfRange(keys, at, keys.length), Arrays.copyOfRange(yaws, at, keys.length), Arrays.copyOfRange(states, at, states.length), Arrays.copyOfRange(seen, at, seen.length));
            if (line == null) return null;
            System.arraycopy(line, 0, yaws, at, line.length);
            return yaws;
        }

        private int at(FastPlayer p, int from) {
            return IntStream.range(from, played.states.length).filter(i -> Part.isNear(played.states[i], p, SAME)).findFirst().orElse(-1);
        }

        private int[] clicks(int from, int to, int[] between, int by) {
            IntStream before = Arrays.stream(clicks).filter(click -> click <= from);
            IntStream after = Arrays.stream(clicks).filter(click -> click >= to).map(click -> click + by);
            return IntStream.concat(IntStream.concat(before, Arrays.stream(between).map(click -> click + from)), after).toArray();
        }

        private boolean follows(int[] keys, float[] yaws, FastPlayer[] states, FastWorld[] seen, int from) {
            FastPlayer p = played.states[from].copy();
            Movement189 movement = Movement189.on(seen[0]);
            int next = from;
            int lost = 0;
            for (int i = from; i < keys.length; i++) {
                if (i >= next && !Part.isBeside(p, states[i], ON)) {
                    int end = Math.min(keys.length, i + STEERS);
                    long until = System.nanoTime() + STEER_NANOS;
                    RowsReturn.Result back = RowsReturn.after(Arrays.copyOfRange(seen, i, end + 1), p.copy(), Arrays.copyOf(keys, end), Arrays.copyOf(yaws, end), Arrays.copyOf(states, end + 1), i, () -> System.nanoTime() > until);
                    lost = back.keys == null ? lost + 1 : 0;
                    if (lost > LOST) return false;
                    next = i + (back.keys == null ? 1 : back.keys.length);
                    if (back.keys != null) {
                        System.arraycopy(back.keys, 0, keys, i, back.keys.length);
                        System.arraycopy(back.yaws, 0, yaws, i, back.yaws.length);
                    }
                }
                yaws[i] = FacingTurn.turned(p.yaw, yaws[i]);
                p.yaw = yaws[i];
                movement.world(seen[i]);
                movement.tick(p, keys[i]);
            }
            return true;
        }
    }

    private static final class Piece {
        private final Played way;
        private final int[] clicks;
        private final double[] pitches;
        private final FastWorld[] worlds;

        private Piece(Played way, int[] clicks, double[] pitches, FastWorld[] worlds) {
            this.way = way;
            this.clicks = clicks;
            this.pitches = pitches;
            this.worlds = worlds;
        }
    }

    private static final class Crossing {
        private final Played other;
        private final List<RowsCross.Match> matches;
        private final RowsCross.Swap swap;
        private int shift;

        private Crossing(Played other, List<RowsCross.Match> matches, RowsCross.Swap swap) {
            this.other = other;
            this.matches = matches;
            this.swap = swap;
        }
    }

    interface Maker {
        Part part(int from, int to);
    }

    static final class Part {
        private final FastWorld[] worlds;
        private final RouteGoal goal;
        private final List<InputRow> rows;
        private final boolean last;
        private Whole old;
        private int end;
        private final int[] spins;
        private int from;
        private int size;
        private volatile Piece now;
        private Piece taken;
        private volatile int refused;
        private final Set<Long> swapped = new HashSet<Long>();
        private int times;
        private boolean busy;
        private boolean apart;
        private boolean steers;
        private Crossing crossing;

        Part(Whole whole, int from, int to, RouteGoal goal) {
            int[] clicks = Arrays.stream(whole.clicks).filter(click -> click > from && click < to).map(click -> click - from).toArray();
            FastWorld[] seen = IntStream.rangeClosed(from, to).mapToObj(i -> ModelReplay.at(whole.worlds, i)).toArray(FastWorld[]::new);
            this.from = from;
            size = to - from;
            this.goal = goal;
            last = to == whole.rows.size();
            old = whole;
            end = to;
            rows = whole.rows.subList(from, to);
            worlds = new FastWorld[]{ModelReplay.at(whole.worlds, from)};
            now = new Piece(RouteRows.play(rows, whole.played.states[from], seen), clicks, RouteRows.pitches(0.0, rows), seen);
            taken = now;
            spins = FacingTurn.spins(now.way.states[0].yaw, now.way.yaws);
        }

        int from() {
            return from;
        }

        int size() {
            return size;
        }

        RouteGoal goal() {
            return goal;
        }

        FastWorld[] worlds() {
            return worlds;
        }

        FastWorld world() {
            return worlds[0];
        }

        FastPlayer start() {
            return now.way.states[0];
        }

        StepWays.Way way() {
            Played way = now.way;
            return new StepWays.Way(way.keys, way.yaws, way.states);
        }

        boolean isLost() {
            return refused >= REFUSALS;
        }

        boolean isAhead() {
            return now != taken && now.way.keys.length < size;
        }

        boolean isNear(int first, int last, int by) {
            return Math.abs(from - first) < by && Math.abs(from + size - last) < by;
        }

        Part on(Whole whole) {
            return new Part(whole, from, from + size, goal);
        }

        private boolean presses() {
            return taken.clicks.length > 0;
        }

        synchronized boolean takes(int[] keys, float[] yaws) {
            if (!isWanted(keys.length)) return false;
            Played next = new Played(keys, turned(yaws), now.way.states[0], worlds);
            if (!last && (!isNear(next.end(), now.way.end(), SAME) || !steers && !goesOn(next.end()))) return false;
            now = new Piece(next, now.clicks, now.pitches, worlds);
            return true;
        }

        private synchronized boolean takes(RoutePresser.Pressed pressed, FastWorld[] plain) {
            if (!isWanted(pressed.keys.length) || pressed.clicks.length > now.clicks.length) return false;
            FastWorld[] seen = pressed.worlds.on(plain, 0);
            Played next = new Played(pressed.keys, turned(pressed.yaws), now.way.states[0], seen);
            if (!last && !isNear(next.end(), now.way.end(), SAME)) return false;
            now = new Piece(next, pressed.clicks, Arrays.stream(pressed.pitches).mapToDouble(pitch -> pitch == null ? 0.0 : pitch).toArray(), seen);
            return true;
        }

        private boolean isWanted(int ticks) {
            return ticks < now.way.keys.length && refused < REFUSALS;
        }

        private float[] turned(float[] yaws) {
            return FacingTurn.turned(now.way.states[0].yaw, yaws, spins, rows.size());
        }

        private synchronized void loses(Piece lost) {
            now = now == lost ? taken : now;
            refused++;
        }

        synchronized void moves(Whole before, Whole after) {
            int start = after.at(before.played.states[from], 0);
            int stop = start < 0 ? -1 : last ? after.rows.size() : after.at(before.played.states[from + size], start + 1);
            if (stop < 0) {
                refused = REFUSALS;
                return;
            }
            from = start;
            size = stop - start;
            old = after;
            end = stop;
        }

        private boolean goesOn(FastPlayer from) {
            FastPlayer p = from.copy();
            Movement189 movement = Movement189.on(worlds[0]);
            float[] behind = Arrays.copyOfRange(old.played.yaws, end, old.rows.size());
            float[] yaws = FacingTurn.turned(p.yaw, behind, FacingTurn.spins(old.played.states[end].yaw, behind), behind.length);
            for (int i = end; i < old.rows.size(); i++) {
                p.yaw = yaws[i - end];
                movement.world(ModelReplay.at(old.worlds, i));
                movement.tick(p, old.played.keys[i]);
                if (!isNear(p, old.played.states[i + 1], NEAR)) return false;
            }
            return true;
        }

        private static boolean isNear(FastPlayer p, FastPlayer q, double near) {
            return p.onGround == q.onGround && p.sprinting == q.sprinting && Math.abs(p.posY - q.posY) <= near && isBeside(p, q, near);
        }

        private static boolean isBeside(FastPlayer p, FastPlayer q, double near) {
            return Math.abs(p.posX - q.posX) <= near && Math.abs(p.posZ - q.posZ) <= near && Math.abs(p.motionX - q.motionX) <= near && Math.abs(p.motionZ - q.motionZ) <= near;
        }

        private void presses(RouteEngine.Task task, int hands, List<ButtonHint> hints, long millis) {
            try (RouteTimes.Span span = RouteTimes.span("shortens: clicks")) {
                pressed(task, hands, hints, millis);
            }
        }

        private void pressed(RouteEngine.Task task, int hands, List<ButtonHint> hints, long millis) {
            Piece old = now;
            FastWorld[] plain = RouteWorld.stretched(worlds, old.way.keys.length);
            long until = System.currentTimeMillis() + millis;
            RouteEngine.Task pressing = task.to(goal, worlds, old.way.states[0], () -> now.way.keys.length, () -> task.over() || refused >= REFUSALS || System.currentTimeMillis() > until).on(hands);
            RoutePresser.Known known = new RoutePresser.Known(old.way.keys, old.way.yaws, old.pitches, old.clicks);
            RoutePresser presser = new PressSearch(hands, hints);
            if (presser.pressed(pressing, 0.0F, false, known) == null) return;
            presser.search(pressing, 0.0F, false, known, pressed -> takes(pressed, plain));
            presser.calm(pressing.until(() -> true));
        }

        private void swaps(RouteEngine.Task task) {
            long swaps = System.currentTimeMillis() + SWAP_MILLIS;
            BooleanSupplier over = () -> task.over() || refused >= REFUSALS || System.currentTimeMillis() > swaps;
            for (Played way = null; way != now.way && !over.getAsBoolean(); ) {
                way = now.way;
                new RowsSwap(worlds, goal, swapped, over, this::takes).swap(way);
            }
        }

        private void loops(RouteEngine.Task task) {
            new RowsLoops(worlds[0], () -> task.over() || refused >= REFUSALS, this::takes).cuts(now.way);
        }

        private void crosses(RouteEngine.Task task) {
            RowsCross.takes(worlds[0], now.way, crossing.shift, crossing.other, crossing.matches, crossing.swap, () -> task.over() || refused >= REFUSALS, this::takes);
        }

        void webs(RouteEngine.Task task) {
            new RowsWeb(worlds, () -> task.over() || refused >= REFUSALS, this::takes).enters(now.way);
        }

        private void shorten(RouteEngine.Task task, int hands, int sharers, double nanos) {
            try (RouteTimes.Span span = RouteTimes.span("shortens: pieces")) {
                cuts(task, hands, sharers, nanos);
            }
        }

        private void cuts(RouteEngine.Task task, int hands, int sharers, double nanos) {
            swaps(task);
            FastPlayer from = now.way.states[0];
            RowsCut cut = new RowsCut(rows, Collections.<InputRow>emptyList(), from, worlds, worlds);
            if (!last) cut.keepsEnd();
            cut.shares(sharers);
            long millis = (long) (LEAST_MILLIS * nanos / FIRST_NANOS);
            cut.waysUntil(during(task, hands, millis + millis / WAYS_SHARE, () -> false));
            cut.spans(() -> now.way, during(task, hands, millis, () -> cut.isThrough(now.way, nanos)), this::takes, () -> {
            });
            RouteEngine.Task others = during(task, hands, millis / WAYS_SHARE, () -> false);
            if (apart) cut.waysWithChains(() -> now.way, others, this::takes);
            else if (millis >= SHORTCUT_MILLIS) cut.shortcuts(() -> now.way, others, this::takes);
            else cut.ways(() -> now.way, others, this::takes);
            if (apart) swaps(task);
        }

        private RouteEngine.Task during(RouteEngine.Task task, int hands, long millis, BooleanSupplier over) {
            long until = System.currentTimeMillis() + millis;
            return task.to(goal, worlds, now.way.states[0], () -> now.way.keys.length, () -> refused >= REFUSALS || System.currentTimeMillis() > until || over.getAsBoolean()).on(hands);
        }
    }

    private final Taker taker;
    private final Supplier<Whole> newest;
    private final RouteGoal goal;
    private final List<ButtonHint> hints;
    private Whole whole;
    private List<Part> parts;
    private int next;
    private volatile int open;
    private RowsDetours detours;
    private volatile boolean isOver;
    private volatile int lane;
    private int least;
    private int threads;
    private volatile int working;
    private long shared;
    private final Map<List<Object>, Integer> webbed = new HashMap<List<Object>, Integer>();
    private final Map<List<Object>, Integer> looped = new HashMap<List<Object>, Integer>();
    private final Set<List<Object>> crossed = new HashSet<List<Object>>();
    private final double[] saved = new double[2];
    private final double[] spent = new double[2];

    RowsParts(Whole whole, RouteGoal goal, List<ButtonHint> hints, Taker taker) {
        this(whole, goal, hints, taker, () -> null);
    }

    RowsParts(Whole whole, RouteGoal goal, List<ButtonHint> hints, Taker taker, Supplier<Whole> newest) {
        this.newest = newest;
        this.hints = hints;
        this.whole = whole;
        this.goal = goal;
        this.taker = taker;
    }

    void shorten(RouteEngine.Task task) {
        boolean isLong = whole.rows.size() > RouteJob.LONG_TICKS;
        least = whole.rows.size() > 2 * RowsDetours.LONG ? task.threads / LANE_SHARE : 0;
        threads = task.threads;
        working = threads;
        detours = least > 0 ? new RowsDetours() : null;
        looks();
        for (int i = 0; i < threads - least && detours != null; i++) {
            int nth = i;
            task.beside(() -> detours.work(task, () -> nth < threads - working, () -> task.over() || isOver));
        }
        try {
            shorten(task, isLong);
        } finally {
            isOver = true;
        }
    }

    private void looks() {
        if (detours == null) return;
        detours.looks(whole, steady(whole), (from, to) -> part(from, to));
    }

    private int aside() {
        return Math.max(lane, detours != null && detours.hasWebs() ? least : 0);
    }

    private void shares() {
        double seconds = (System.nanoTime() - shared) / 1.0e9;
        if (detours == null || seconds * threads < SHARED_SECONDS) return;
        shared = System.nanoTime();
        spent[0] += seconds * working;
        spent[1] += seconds * (threads - working);
        double[] rate = {saved[0] / spent[0], lane == 0 ? BEGINS : saved[1] / spent[1]};
        lane = rate[1] > rate[0] ? Math.min(threads - least, lane + least) : lane == 0 ? 0 : Math.max(rate[1] < FAINT * rate[0] ? 0 : least, lane - least);
        for (int i = 0; i < saved.length; i++) {
            saved[i] *= FADES;
            spent[i] *= FADES;
        }
    }

    private void shorten(RouteEngine.Task task, boolean isLong) {
        shared = System.nanoTime();
        loops(task);
        begins(parts(SIZE, false));
        crew(task, task.threads, () -> false, () -> {
            for (Part part = next(); part != null && !task.over(); part = next()) part.swaps(task);
        });
        for (int round = 0; round < ROUNDS && !task.over(); round++) {
            begins(task);
            working = threads - aside();
            round(task.on(working), round, isLong);
        }
    }

    private void loops(RouteEngine.Task task) {
        for (int pass = 0; pass < LOOP_PASSES && !task.over(); pass++) {
            begins(loops());
            if (parts.isEmpty()) return;
            crew(task, Math.min(task.threads, parts.size()), () -> false, () -> {
                for (Part part = next(); part != null && !task.over(); part = next()) part.loops(task);
            });
        }
    }

    private List<Part> loops() {
        List<Part> out = new ArrayList<Part>();
        List<int[]> taken = new ArrayList<int[]>();
        TreeSet<Integer> events = events(whole);
        FastPlayer[] states = whole.played.states;
        for (int[] loop : RowsLoops.longest(states, events)) {
            int[] window = window(loop[0], loop[1], events);
            if (window == null || taken.stream().anyMatch(other -> window[0] < other[1] && window[1] > other[0])) continue;
            if (looped.merge(web(states[loop[1]], states[loop[1]]), 1, Integer::sum) > LOOP_TRIES) continue;
            taken.add(window);
            out.add(steering(window));
        }
        return out;
    }

    private int[] window(int first, int last, TreeSet<Integer> events) {
        Integer before = events.floor(first);
        Integer after = events.higher(first);
        int least = before == null ? 0 : before + 1;
        int most = after == null ? whole.rows.size() : after;
        int from = whole.lands(Math.max(least, first - BEFORE_LOOP), least);
        int to = Math.min(most, last + BEHIND_LOOP);
        while (to < most && !lands(to)) to++;
        return from > first || last > most ? null : new int[]{from, to};
    }

    private Part steering(int[] window) {
        Part part = part(window[0], window[1]);
        part.steers = true;
        return part;
    }

    void crosses(RouteEngine.Task task, Whole other) {
        crossed.clear();
        for (int least : CROSSES) {
            for (int pass = 0; pass < CROSS_PASSES && !task.over(); pass++) {
                begins(crossings(other, least));
                if (parts.isEmpty()) break;
                crew(task, Math.min(task.threads, parts.size()), () -> false, () -> {
                    for (Part part = next(); part != null && !task.over(); part = next()) part.crosses(task);
                });
            }
        }
    }

    private List<Part> crossings(Whole other, int least) {
        List<Part> out = new ArrayList<Part>();
        TreeSet<Integer> events = events(whole);
        for (int[] own : steady(whole)) {
            for (int[] span : steady(other)) {
                if (ModelReplay.at(whole.worlds, own[0]) != ModelReplay.at(other.worlds, span[0])) continue;
                List<RowsCross.Match> matches = RowsCross.matches(whole.played.states, own[0], own[1], other.played.states, span[0], span[1]);
                for (RowsCross.Swap swap : RowsCross.swaps(matches, least)) {
                    RowsCross.Match in = matches.get(swap.first);
                    RowsCross.Match back = matches.get(swap.last);
                    int[] window = window(in.own, back.own, events);
                    if (window == null || out.stream().anyMatch(part -> window[0] < part.from + part.size && window[1] > part.from)) continue;
                    if (!crossed.add(web(whole.played.states[in.own], whole.played.states[back.own]))) continue;
                    Part part = steering(window);
                    part.crossing = new Crossing(other.played, matches, swap);
                    part.crossing.shift = part.from;
                    out.add(part);
                }
            }
        }
        return out;
    }

    private void webs(RouteEngine.Task task) {
        begins(webs());
        if (parts.isEmpty()) return;
        crew(task, Math.min(task.threads, parts.size()), () -> false, () -> {
            for (Part part = next(); part != null && !task.over(); part = next()) part.webs(task);
        });
    }

    List<Part> webs() {
        Map<Part, Integer> out = new LinkedHashMap<Part, Integer>();
        FastPlayer[] states = whole.played.states;
        int n = whole.rows.size();
        int at = 0;
        TreeSet<Integer> events = events(whole);
        for (int in = 1; in < n; in++) {
            if (!states[in].inWeb) continue;
            int last = in;
            while (last < n && states[last].inWeb) last++;
            Integer before = events.floor(in);
            Integer after = events.higher(in);
            int least = Math.max(at, before == null ? 0 : before + 1);
            int most = after == null ? n : after;
            int from = whole.lands(Math.max(least, whole.lands(in, least) - 1), least);
            int to = Math.min(most, last + BEHIND);
            while (to < most && !lands(to)) to++;
            boolean isFree = last - in >= RowsWeb.LEAST && least <= in && (after == null || after > last);
            boolean isWanted = isFree && webbed.merge(web(states[in], states[last]), 1, Integer::sum) <= WEB_TRIES;
            if (isWanted) {
                out.put(part(from, to), in - last);
                at = to;
            }
            in = isWanted ? to : last;
        }
        return out.keySet().stream().sorted(Comparator.comparingInt(out::get)).collect(Collectors.toList());
    }

    private static List<Object> web(FastPlayer in, FastPlayer out) {
        return Arrays.<Object>asList(Math.round(in.posX), Math.round(in.posY), Math.round(in.posZ), Math.round(out.posX), Math.round(out.posY), Math.round(out.posZ));
    }

    private void begins(RouteEngine.Task task) {
        follows(newest.get());
        loops(task);
        if (detours == null) webs(task);
        looks();
        if (detours != null && !detours.hasWebs()) detours.webs(webs());
    }

    private void round(RouteEngine.Task task, int round, boolean isLong) {
        double nanos = FIRST_NANOS * Math.pow(LONGER, round);
        long millis = PRESS_MILLIS << round / 2;
        begins(cuts(round, isLong));
        int hands = Math.max(1, task.threads / Math.max(1, parts.size()));
        int sharers = Math.max(1, task.threads / hands);
        crew(task, sharers, () -> hands == 1 && returns(), () -> work(task, hands, sharers, nanos, millis));
    }

    private List<Part> cuts(int round, boolean isLong) {
        if (whole.clicks.length == 0) return parts(SIZE * (SHIFTS - round % SHIFTS) / SHIFTS, false);
        if (isLong && round % 3 == 2) return around(AROUND[round / 3 % AROUND.length]);
        return parts((isLong ? round % 3 : round % 2) == 0 ? SIZE : SIZE / 2, round % 2 == 0);
    }

    private void begins(List<Part> parts) {
        this.parts = parts;
        parts.forEach(part -> part.apart = detours != null);
        next = 0;
        open = parts.size();
    }

    private void crew(RouteEngine.Task task, int hands, BooleanSupplier grows, Runnable work) {
        List<Thread> crew = new ArrayList<Thread>();
        for (int i = 0; i < hands; i++) crew.add(task.beside(work));
        for (int i = 0; i < crew.size(); i++) waits(crew.get(i), () -> {
            if (grows.getAsBoolean()) crew.add(task.beside(work));
        });
        joins();
    }

    private void waits(Thread t, Runnable looks) {
        try {
            while (t.isAlive()) {
                t.join(LOOK_MILLIS);
                joins();
                looks.run();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void work(RouteEngine.Task task, int hands, int sharers, double nanos, long millis) {
        for (Part part = next(); part != null && !task.over(); part = next()) {
            if (part.presses()) part.presses(task, hands, hints, millis);
            else part.shorten(task, hands, sharers, nanos);
            leaves(part, true);
            if (hands == 1 && retires()) return;
        }
        RouteEngine.Task waiting = task.until(() -> open == 0);
        for (Part part = again(); part != null && !waiting.over(); part = again()) {
            if (part.presses()) part.presses(waiting, 1, hints, millis << part.times);
            else part.shorten(waiting, 1, sharers, nanos * Math.pow(LONGER, part.times));
            leaves(part, false);
            if (retires()) return;
        }
    }

    private synchronized boolean retires() {
        boolean out = working > threads - aside();
        working -= out ? 1 : 0;
        return out;
    }

    private synchronized boolean returns() {
        boolean in = open > 0 && working < threads - aside();
        working += in ? 1 : 0;
        return in;
    }

    private synchronized void leaves(Part part, boolean first) {
        part.busy = false;
        part.times++;
        open -= first ? 1 : 0;
    }

    private synchronized Part again() {
        Part least = null;
        for (Part part : parts) {
            if (part.busy || part.times == 0 || part.times > AGAIN || part.refused >= REFUSALS) continue;
            least = least == null || part.times < least.times ? part : least;
        }
        if (least != null) least.busy = true;
        return least;
    }

    private synchronized Part next() {
        if (next == parts.size()) return null;
        parts.get(next).busy = true;
        return parts.get(next++);
    }

    private void follows(Whole newer) {
        if (newer == null || newer.rows.size() >= whole.rows.size()) return;
        turns(newer, null);
    }

    private void turns(Whole newer, Part by) {
        Whole old = whole;
        whole = newer;
        parts.stream().filter(part -> part != by && part.refused < REFUSALS).forEach(part -> part.moves(old, newer));
        if (detours != null) detours.moves(old, newer);
    }

    private void wanders() {
        if (detours == null) return;
        for (Part part : detours.parts()) {
            Piece now = part.now;
            if (part.isLost() || !part.isAhead()) continue;
            Whole joined = whole.with(taker, part.from, part.from + part.size, now);
            if (joined == null) {
                part.loses(now);
                continue;
            }
            part.taken = now;
            saved[1] += whole.rows.size() - joined.rows.size();
            turns(joined, null);
            looks();
        }
    }

    private void joins() {
        shares();
        follows(newest.get());
        wanders();
        for (Part part : parts) {
            Piece now = part.now;
            if (now == part.taken || part.refused >= REFUSALS || now.way.keys.length >= part.size) continue;
            int to = part.from + part.size;
            Whole joined = whole.with(taker, part.from, to, now);
            if (joined == null) {
                part.loses(now);
                continue;
            }
            int saved = part.size - now.way.keys.length;
            this.saved[0] += part.steers ? 0 : saved;
            Whole before = whole;
            whole = joined;
            if (detours != null) detours.moves(before, joined);
            part.taken = now;
            part.size = now.way.keys.length;
            parts.stream().filter(other -> other.from > part.from).forEach(other -> other.from -= saved);
        }
    }

    private List<Part> around(int ticks) {
        List<Part> out = new ArrayList<Part>();
        List<Part> between = new ArrayList<Part>();
        int n = whole.rows.size();
        int at = 0;
        for (int[] span : spans(ticks)) {
            int from = Math.max(at, span[0] - ticks);
            int to = Math.min(n, span[1] + ticks);
            while (from > at && !lands(from)) from--;
            while (to < n && !lands(to)) to++;
            parts(at, from, SIZE / 2, between);
            int first = span[0];
            if (from < first && Arrays.stream(whole.clicks).anyMatch(click -> click == first)) add(from, to, out);
            at = to;
        }
        parts(at, n, SIZE / 2, between);
        out.addAll(between);
        return out;
    }

    private List<int[]> spans(int ticks) {
        List<int[]> out = new ArrayList<int[]>();
        for (int event : events(whole)) {
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && event - last[1] <= 2 * ticks) last[1] = event;
            else out.add(new int[]{event, event});
        }
        return out;
    }

    private static TreeSet<Integer> events(Whole whole) {
        TreeSet<Integer> out = new TreeSet<Integer>();
        Arrays.stream(whole.clicks).forEach(out::add);
        IntStream.range(1, whole.rows.size()).filter(i -> ModelReplay.at(whole.worlds, i) != ModelReplay.at(whole.worlds, i - 1)).forEach(out::add);
        return out;
    }

    private boolean lands(int row) {
        return whole.played.states[row].onGround && !whole.played.states[row - 1].onGround;
    }

    private void add(int from, int to, List<Part> out) {
        out.add(part(from, to));
    }

    private Part part(int from, int to) {
        FastPlayer p = whole.played.states[to];
        return new Part(whole, from, to, to == whole.rows.size() ? goal : new NearGoal(p.posX, p.posY, p.posZ, SAME));
    }

    private static List<int[]> steady(Whole whole) {
        List<int[]> out = new ArrayList<int[]>();
        Set<Integer> clicks = new HashSet<Integer>();
        Arrays.stream(whole.clicks).forEach(clicks::add);
        TreeSet<Integer> events = events(whole);
        events.add(whole.rows.size());
        int from = 0;
        for (int event : events) {
            if (event == whole.rows.size() || clicks.contains(event)) out.add(new int[]{from, event});
            from = clicks.contains(event) ? event + 1 : event;
        }
        return out;
    }

    private List<Part> parts(int first, boolean keepsView) {
        List<Part> out = new ArrayList<Part>();
        int n = whole.rows.size();
        Set<Integer> clicks = new HashSet<Integer>();
        Arrays.stream(whole.clicks).forEach(clicks::add);
        TreeSet<Integer> events = events(whole);
        events.add(n);
        int from = 0;
        for (int event : events) {
            if (event == n || clicks.contains(event)) parts(from, event, first, out);
            from = keepsView && clicks.contains(event) ? event + 1 : event;
        }
        return out;
    }

    private void parts(int from, int end, int first, List<Part> out) {
        int n = whole.rows.size();
        int size = first;
        for (int at = from; at < end; size = SIZE) {
            int to = end - at <= size + SIZE / 2 ? end : at + size;
            while (to < n && to > at && !whole.played.states[to].onGround) to--;
            if (to - at < LEAST) return;
            add(at, to, out);
            at = to;
        }
    }
}
