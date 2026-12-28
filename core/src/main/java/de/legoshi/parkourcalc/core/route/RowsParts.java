package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.IntStream;

final class RowsParts {

    private static final int LEAST = 24;
    private static final int SIZE = 240;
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
    private static final long SHORTCUT_MILLIS = 3000L;
    private static final long LOOK_MILLIS = 300L;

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

        private Whole with(Taker taker, int from, int to, Played part) {
            int n = rows.size();
            int now = from + part.keys.length;
            int size = now + n - to;
            int[] keys = Arrays.copyOf(played.keys, size);
            float[] yaws = Arrays.copyOf(played.yaws, size);
            FastPlayer[] states = Arrays.copyOf(played.states, size + 1);
            FastWorld[] seen = new FastWorld[size + 1];
            for (int i = 0; i < seen.length; i++) seen[i] = ModelReplay.at(worlds, i <= from ? i : i < now ? from : i - now + to);
            System.arraycopy(part.keys, 0, keys, from, part.keys.length);
            System.arraycopy(part.yaws, 0, yaws, from, part.yaws.length);
            System.arraycopy(part.states, 0, states, from, part.keys.length);
            System.arraycopy(played.keys, to, keys, now, n - to);
            System.arraycopy(played.yaws, to, yaws, now, n - to);
            System.arraycopy(played.states, to, states, now, n - to + 1);
            if (!follows(keys, yaws, states, seen, from)) return null;
            return taker.take(keys, yaws, Arrays.stream(clicks).map(click -> click < to ? click : click - n + size).toArray());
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

    private static final class Part {
        private final FastWorld[] worlds;
        private final RouteGoal goal;
        private final List<InputRow> rows;
        private final boolean last;
        private final Whole old;
        private final int end;
        private final int[] spins;
        private int from;
        private volatile Played now;
        private Played taken;
        private volatile int refused;
        private final Set<Long> swapped = new HashSet<Long>();
        private int times;
        private boolean busy;

        private Part(Whole whole, int from, int to, RouteGoal goal) {
            this.from = from;
            this.goal = goal;
            last = to == whole.rows.size();
            old = whole;
            end = to;
            rows = whole.rows.subList(from, to);
            worlds = new FastWorld[]{ModelReplay.at(whole.worlds, from)};
            now = RouteRows.play(rows, whole.played.states[from], worlds);
            taken = now;
            spins = FacingTurn.spins(now.states[0].yaw, now.yaws);
        }

        private synchronized boolean takes(int[] keys, float[] yaws) {
            if (keys.length >= now.keys.length || refused >= REFUSALS) return false;
            Played next = new Played(keys, FacingTurn.turned(now.states[0].yaw, yaws, spins, rows.size()), now.states[0], worlds[0]);
            if (!last && (!isNear(next.end(), now.end(), SAME) || !goesOn(next.end()))) return false;
            now = next;
            return true;
        }

        private synchronized void loses(Played way) {
            now = now == way ? taken : now;
            refused++;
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

        private void shorten(RouteEngine.Task task, int hands, int sharers, double nanos) {
            long swaps = System.currentTimeMillis() + SWAP_MILLIS;
            BooleanSupplier over = () -> task.over() || refused >= REFUSALS || System.currentTimeMillis() > swaps;
            for (Played way = null; way != now && !over.getAsBoolean(); ) {
                way = now;
                new RowsSwap(worlds, goal, swapped, over, this::takes).swap(way);
            }
            FastPlayer from = now.states[0];
            RowsCut cut = new RowsCut(rows, Collections.<InputRow>emptyList(), from, worlds, worlds);
            if (!last) cut.keepsEnd();
            cut.shares(sharers);
            long millis = (long) (LEAST_MILLIS * nanos / FIRST_NANOS);
            cut.spans(() -> now, during(task, hands, millis, () -> cut.isThrough(now, nanos)), this::takes, () -> {
            });
            RouteEngine.Task others = during(task, hands, millis, () -> false);
            if (millis >= SHORTCUT_MILLIS) cut.shortcuts(() -> now, others, this::takes);
            else cut.ways(() -> now, others, this::takes);
        }

        private RouteEngine.Task during(RouteEngine.Task task, int hands, long millis, BooleanSupplier over) {
            long until = System.currentTimeMillis() + millis;
            return task.to(goal, worlds, now.states[0], () -> now.keys.length, () -> refused >= REFUSALS || System.currentTimeMillis() > until || over.getAsBoolean()).on(hands);
        }
    }

    private final Taker taker;
    private final Supplier<Whole> newest;
    private final RouteGoal goal;
    private Whole whole;
    private List<Part> parts;
    private int next;
    private volatile int open;

    RowsParts(Whole whole, RouteGoal goal, Taker taker) {
        this(whole, goal, taker, () -> null);
    }

    RowsParts(Whole whole, RouteGoal goal, Taker taker, Supplier<Whole> newest) {
        this.newest = newest;
        this.whole = whole;
        this.goal = goal;
        this.taker = taker;
    }

    void shorten(RouteEngine.Task task) {
        for (int round = 0; round < ROUNDS && !task.over(); round++) {
            Whole other = newest.get();
            whole = other == null ? whole : other;
            double nanos = FIRST_NANOS * Math.pow(LONGER, round);
            parts = parts(round % 2 == 0 ? SIZE : SIZE / 2);
            next = 0;
            open = parts.size();
            List<Thread> crew = new ArrayList<Thread>();
            int hands = Math.max(1, task.threads / Math.max(1, parts.size()));
            int sharers = Math.max(1, task.threads / hands);
            for (int i = 0; i < sharers; i++) {
                crew.add(task.beside(() -> work(task, hands, sharers, nanos)));
            }
            for (Thread t : crew) waits(t);
            joins();
        }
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

    private void work(RouteEngine.Task task, int hands, int sharers, double nanos) {
        for (Part part = next(); part != null && !task.over(); part = next()) {
            part.shorten(task, hands, sharers, nanos);
            leaves(part, true);
        }
        RouteEngine.Task waiting = task.until(() -> open == 0);
        for (Part part = again(); part != null && !waiting.over(); part = again()) {
            part.shorten(waiting, 1, sharers, nanos * Math.pow(LONGER, part.times));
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

    private void joins() {
        for (Part part : parts) {
            Played now = part.now;
            if (now == part.taken) continue;
            int to = part.from + part.taken.keys.length;
            Whole joined = whole.with(taker, part.from, to, now);
            if (joined == null) {
                part.loses(now);
                continue;
            }
            int saved = part.taken.keys.length - now.keys.length;
            whole = joined;
            part.taken = now;
            parts.stream().filter(other -> other.from > part.from).forEach(other -> other.from -= saved);
        }
    }

    private List<Part> parts(int first) {
        List<Part> out = new ArrayList<Part>();
        int n = whole.rows.size();
        Set<Integer> clicks = new HashSet<Integer>();
        Arrays.stream(whole.clicks).forEach(clicks::add);
        TreeSet<Integer> events = new TreeSet<Integer>(clicks);
        IntStream.range(1, n).filter(i -> ModelReplay.at(whole.worlds, i) != ModelReplay.at(whole.worlds, i - 1)).forEach(events::add);
        events.add(n);
        int from = 0;
        for (int event : events) {
            if (event == n || clicks.contains(event)) parts(from, event, first, out);
            from = event;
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
            FastPlayer p = whole.played.states[to];
            out.add(new Part(whole, at, to, to == n ? goal : new NearGoal(p.posX, p.posY, p.posZ, SAME)));
            at = to;
        }
    }
}
