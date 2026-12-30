package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.button.PressSearch;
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
import java.util.HashSet;
import java.util.IdentityHashMap;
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
    private static final long SHORTCUT_MILLIS = 3000L;
    private static final long LOOK_MILLIS = 100L;
    private static final int AROUND = 60;
    private static final long PRESS_MILLIS = 6000L;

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

    private static final class Part {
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
        private RowsCut.Learned known;
        private int times;
        private boolean busy;

        private Part(Whole whole, int from, int to, RouteGoal goal) {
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

        private boolean presses() {
            return taken.clicks.length > 0;
        }

        private synchronized boolean takes(int[] keys, float[] yaws) {
            if (!isWanted(keys.length)) return false;
            Played next = new Played(keys, turned(yaws), now.way.states[0], worlds);
            if (!last && (!isNear(next.end(), now.way.end(), SAME) || !goesOn(next.end()))) return false;
            now = new Piece(next, now.clicks, now.pitches, worlds);
            return true;
        }

        private synchronized boolean takes(RoutePresser.Pressed pressed, FastWorld[] plain) {
            if (!isWanted(pressed.keys.length) || pressed.clicks.length != now.clicks.length) return false;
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

        private synchronized void moves(Whole before, Whole after) {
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
                new RowsSwap(worlds, goal, known == null ? swapped : known.swapped, over, this::takes).swap(way);
            }
        }

        private void shorten(RouteEngine.Task task, int hands, int sharers, double nanos) {
            try (RouteTimes.Span span = RouteTimes.span("shortens: pieces")) {
                cuts(task, hands, sharers, nanos);
            }
        }

        private RowsCut cut() {
            RowsCut cut = known == null ? new RowsCut(rows, Collections.<InputRow>emptyList(), now.way.states[0], worlds, worlds) : new RowsCut(rows, now.way.states[0], worlds, known);
            if (!last) cut.keepsEnd();
            return cut;
        }

        private void cuts(RouteEngine.Task task, int hands, int sharers, double nanos) {
            swaps(task);
            RowsCut cut = cut();
            cut.shares(sharers);
            long millis = (long) (LEAST_MILLIS * nanos / FIRST_NANOS);
            cut.waysUntil(during(task, hands, millis + millis / WAYS_SHARE, () -> false));
            cut.spans(() -> now.way, during(task, hands, millis, () -> cut.isThrough(now.way, nanos)), this::takes, () -> {
            });
            RouteEngine.Task others = during(task, hands, (long) (millis / WAYS_SHARE * cut.waysShare()), () -> false);
            if (millis >= SHORTCUT_MILLIS) cut.shortcuts(() -> now.way, others, this::takes);
            else cut.ways(() -> now.way, others, this::takes);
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
    private Known known;
    private List<Part> parts;
    private int next;
    private volatile int open;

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
        known = isLong ? new Known() : null;
        begins(parts(SIZE, false));
        crew(task, task.threads, () -> {
            for (Part part = next(); part != null && !task.over(); part = next()) part.swaps(task);
        });
        for (int round = 0; round < ROUNDS && !task.over(); round++) {
            Whole other = newest.get();
            whole = other == null ? whole : other;
            double nanos = FIRST_NANOS * Math.pow(LONGER, round);
            long millis = PRESS_MILLIS << round / 2;
            begins(cuts(round, isLong));
            int hands = Math.max(1, task.threads / Math.max(1, parts.size()));
            int sharers = Math.max(1, task.threads / hands);
            crew(task, sharers, () -> work(task, hands, sharers, nanos, millis));
        }
    }

    private static final class Known {
        private final RowsSpans.Memory spans = new RowsSpans.Memory(true);
        private final RowsCut.Learned first = new RowsCut.Learned(spans);
        private final Map<FastWorld, RowsCut.Learned> worlds = new IdentityHashMap<FastWorld, RowsCut.Learned>();

        private void turns(List<Part> parts) {
            spans.turns();
            parts.forEach(part -> part.known = worlds.computeIfAbsent(part.worlds[0], one -> first.in()));
            worlds.values().retainAll(parts.stream().map(part -> part.known).collect(Collectors.toSet()));
        }
    }

    private List<Part> cuts(int round, boolean isLong) {
        if (whole.clicks.length == 0) return parts(SIZE * (SHIFTS - round % SHIFTS) / SHIFTS, false);
        if (isLong && round % 3 == 2) return around();
        return parts((isLong ? round % 3 : round % 2) == 0 ? SIZE : SIZE / 2, round % 2 == 0);
    }

    private void begins(List<Part> parts) {
        this.parts = parts;
        if (known != null) known.turns(parts);
        next = 0;
        open = parts.size();
    }

    private void crew(RouteEngine.Task task, int hands, Runnable work) {
        List<Thread> crew = new ArrayList<Thread>();
        for (int i = 0; i < hands; i++) crew.add(task.beside(work));
        for (Thread t : crew) waits(t);
        joins();
    }

    private void waits(Thread t) {
        try {
            while (t.isAlive()) {
                t.join(LOOK_MILLIS);
                joins();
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
        }
        RouteEngine.Task waiting = task.until(() -> open == 0);
        for (Part part = again(); part != null && !waiting.over(); part = again()) {
            if (part.presses()) part.presses(waiting, 1, hints, millis << part.times);
            else part.shorten(waiting, 1, sharers, nanos * Math.pow(LONGER, part.times));
            leaves(part, false);
        }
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
        parts.stream().filter(part -> part.refused < REFUSALS).forEach(part -> part.moves(whole, newer));
        whole = newer;
    }

    private void joins() {
        follows(newest.get());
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
            whole = joined;
            part.taken = now;
            part.size = now.way.keys.length;
            parts.stream().filter(other -> other.from > part.from).forEach(other -> other.from -= saved);
        }
    }

    private List<Part> around() {
        List<Part> out = new ArrayList<Part>();
        List<Part> between = new ArrayList<Part>();
        int n = whole.rows.size();
        int at = 0;
        for (int[] span : spans()) {
            int from = Math.max(at, span[0] - AROUND);
            int to = Math.min(n, span[1] + AROUND);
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

    private List<int[]> spans() {
        List<int[]> out = new ArrayList<int[]>();
        for (int event : events()) {
            int[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && event - last[1] <= 2 * AROUND) last[1] = event;
            else out.add(new int[]{event, event});
        }
        return out;
    }

    private TreeSet<Integer> events() {
        TreeSet<Integer> out = new TreeSet<Integer>();
        Arrays.stream(whole.clicks).forEach(out::add);
        IntStream.range(1, whole.rows.size()).filter(i -> ModelReplay.at(whole.worlds, i) != ModelReplay.at(whole.worlds, i - 1)).forEach(out::add);
        return out;
    }

    private boolean lands(int row) {
        return whole.played.states[row].onGround && !whole.played.states[row - 1].onGround;
    }

    private void add(int from, int to, List<Part> out) {
        FastPlayer p = whole.played.states[to];
        out.add(new Part(whole, from, to, to == whole.rows.size() ? goal : new NearGoal(p.posX, p.posY, p.posZ, SAME)));
    }

    private List<Part> parts(int first, boolean keepsView) {
        List<Part> out = new ArrayList<Part>();
        int n = whole.rows.size();
        Set<Integer> clicks = new HashSet<Integer>();
        Arrays.stream(whole.clicks).forEach(clicks::add);
        TreeSet<Integer> events = events();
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
