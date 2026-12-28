package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsJoined;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

final class CardCut implements WildCard.Asks {

    private static final int LEAST_TICKS = 3;
    private static final int MOST_TICKS = 120;
    private static final int EACH = 6;
    private static final int ENOUGH = 2;
    private static final int MOST_REFUSED = 12;
    private static final float NEARER = 0.7F;
    private static final int MOST_WAITING = 4000;
    private static final int MOST_FITTING = 4000;
    private static final int SETS = 6;
    private static final int MOST_WAYS = 32;
    private static final long JOIN_NANOS = 100_000_000L;

    private static final class Tried {
        private final Played way;
        private final int from;
        private final int to;
        private final WildCard.Find find;
        private final int nth;
        private final Asked asked;
        private final Asked window;

        private Tried(Played way, WildCourse.Window part, WildCard.Find find, int nth, Asked asked, Asked window) {
            this.way = way;
            from = part.from;
            to = part.to;
            this.find = find;
            this.nth = nth;
            this.asked = asked;
            this.window = window;
        }

        private int saved() {
            return to - from - find.keys.length;
        }

        private boolean isDue() {
            return asked.takes(find.off) && window.fitting(saved()) < ENOUGH;
        }

        private boolean isBefore(Tried other) {
            return nth != other.nth ? nth < other.nth : saved() > other.saved();
        }
    }

    private static final class Asked {
        private int refused;
        private float least = Float.MAX_VALUE;
        private final List<Integer> fitting = new ArrayList<Integer>();

        private boolean takes(float off) {
            return refused < MOST_REFUSED || off < NEARER * least;
        }

        private long fitting(int saved) {
            return fitting.stream().filter(other -> other >= saved).count();
        }
    }

    private static final class Fitting {
        private final FastPlayer first;
        private final FastPlayer landed;
        private final FastPlayer joined;
        private final WildCard.Find find;
        private final int size;
        private final int ticks;
        private int from;
        private int to;
        private int end;

        private Fitting(Played way, int from, int to, WildCard.Find find, int end) {
            FastPlayer[] states = way.states;
            first = states[from];
            landed = states[to];
            joined = end == states.length - 1 ? null : states[end];
            this.find = find;
            size = to - from;
            ticks = end - from;
        }

        private int saved() {
            return size - find.keys.length;
        }

        private boolean isOn(Played way) {
            from = RowsSpans.place(way, first, 0);
            to = from + size;
            end = from + ticks;
            int n = way.keys.length;
            return from >= 0 && end <= n && way.states[to].isAt(landed) && (joined == null ? end == n : way.states[end].isAt(joined));
        }
    }

    private final FastWorld[] worlds;
    private final RouteGoal goal;
    private final Function<FastPlayer, RouteGoal> near;
    private final Supplier<Played> now;
    private final BooleanSupplier over;
    private final Map<WildCourse, Played> ways = new LinkedHashMap<WildCourse, Played>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<WildCourse, Played> eldest) {
            return size() > MOST_WAYS;
        }
    };
    private final Map<List<Object>, Asked> asked = new HashMap<List<Object>, Asked>();
    private List<Tried> waiting = new ArrayList<Tried>();
    private List<Fitting> fitting = new ArrayList<Fitting>();
    private boolean fresh;
    private boolean joining;
    private long since;
    private int running;
    private WildCourse course;
    private Played courseOf;
    private final long began = System.nanoTime();
    private long first;
    private int played;
    private int checked;
    private int fits;
    private int kept;
    private int routes;

    CardCut(FastWorld[] worlds, RouteGoal goal, Function<FastPlayer, RouteGoal> near, Supplier<Played> now, BooleanSupplier over) {
        this.worlds = worlds;
        this.goal = goal;
        this.near = near;
        this.now = now;
        this.over = over;
    }

    @Override
    public synchronized WildCourse course() {
        if (over.getAsBoolean()) return null;
        Played way = now.get();
        if (way == null) return null;
        if (way != courseOf) {
            courseOf = way;
            course = new WildCourse(worlds[0], way.states, way.keys, way.yaws, windows(way));
            ways.put(course, way);
        }
        return course.windows.isEmpty() ? null : course;
    }

    private List<WildCourse.Window> windows(Played way) {
        List<Integer> joints = RowsSpans.joints(way, worlds);
        List<WildCourse.Window> out = new ArrayList<WildCourse.Window>();
        for (int a = 0; a < joints.size(); a++) {
            int from = joints.get(a);
            for (int b = a + 1; b < joints.size() && joints.get(b) - from <= MOST_TICKS; b++) {
                int to = joints.get(b);
                if (!RowsSpans.lands(way, to)) continue;
                if (to - from >= LEAST_TICKS) out.add(new WildCourse.Window(from, to, to == way.keys.length ? goal : near.apply(way.states[to])));
            }
        }
        return out;
    }

    @Override
    public void finds(WildCourse course, List<WildCard.Find> finds) {
        Played way;
        synchronized (this) {
            way = ways.get(course);
            played += finds.size();
            first = first == 0L ? System.nanoTime() - began : first;
        }
        if (way == null) return;
        Map<List<Object>, List<WildCard.Find>> by = new HashMap<List<Object>, List<WildCard.Find>>();
        for (WildCard.Find find : finds) by.computeIfAbsent(Arrays.<Object>asList(find.window, find.keys.length), key -> new ArrayList<WildCard.Find>()).add(find);
        synchronized (this) {
            for (List<WildCard.Find> alike : by.values()) {
                alike.sort(Comparator.comparingDouble(find -> find.off));
                WildCourse.Window part = course.windows.get(alike.get(0).window);
                Asked before = asked.computeIfAbsent(RowsSpans.name(way, part.from, part.to, alike.get(0).keys.length), key -> new Asked());
                Asked window = asked.computeIfAbsent(RowsSpans.name(way, part.from, part.to, 0), key -> new Asked());
                for (int i = 0; i < Math.min(EACH, alike.size()); i++) {
                    Tried next = new Tried(way, part, alike.get(i), i, before, window);
                    if (next.isDue()) waiting.add(next);
                }
            }
            if (waiting.size() > MOST_WAITING) waiting = new ArrayList<Tried>(waiting.subList(waiting.size() - MOST_WAITING / 2, waiting.size()));
        }
    }

    boolean checks(RouteEngine.Found found) {
        Tried next = next();
        if (next != null) {
            int end = -1;
            try {
                end = end(next);
            } finally {
                ends(next, end);
            }
            return true;
        }
        List<Fitting> all = joins();
        if (all == null) return false;
        try {
            join(all, found);
        } finally {
            joined();
        }
        return true;
    }

    private synchronized Tried next() {
        if (fresh && !joining && System.nanoTime() - since > JOIN_NANOS) return null;
        Tried best = null;
        for (int i = waiting.size() - 1; i >= 0; i--) {
            Tried one = waiting.get(i);
            if (!one.isDue()) drops(i);
            else if (best == null || one.isBefore(best)) best = one;
        }
        if (best == null) return null;
        waiting.remove(best);
        checked++;
        running++;
        return best;
    }

    private void drops(int i) {
        Tried last = waiting.remove(waiting.size() - 1);
        if (i < waiting.size()) waiting.set(i, last);
    }

    private int end(Tried tried) {
        Played way = tried.way;
        int n = way.keys.length;
        FastPlayer p = played(way.states[tried.from], tried.find.keys, tried.find.yaws);
        if (tried.to == n) return isAtGoal(p) ? n : -1;
        RowsReturn.Result back = returns(way, tried.to, p);
        return back == null ? -1 : tried.to + back.ticks;
    }

    private boolean isAtGoal(FastPlayer p) {
        return GoalReach.of(goal).reached(p);
    }

    private FastPlayer played(FastPlayer from, int[] keys, float[] yaws) {
        return ModelReplay.states(worlds, 0, from, keys, yaws)[keys.length];
    }

    private RowsReturn.Result returns(Played way, int to, FastPlayer p) {
        if (!p.isLevelWith(way.states[to])) return null;
        FastWorld[] behind = new FastWorld[way.keys.length - to + 1];
        Arrays.fill(behind, worlds[0]);
        RowsReturn.Result back = RowsReturn.after(behind, p, way.keys, way.yaws, way.states, to, () -> false);
        return back.keys == null ? null : back;
    }

    private synchronized void ends(Tried tried, int end) {
        running--;
        if (end < 0) {
            tried.asked.refused++;
            tried.asked.least = Math.min(tried.asked.least, tried.find.off);
            return;
        }
        fits++;
        tried.window.fitting.add(tried.saved());
        fits(new Fitting(tried.way, tried.from, tried.to, tried.find, end));
    }

    private void fits(Fitting next) {
        fitting.add(next);
        since = fresh ? since : System.nanoTime();
        fresh = true;
    }

    synchronized void fits(Played way, int from, int to, int[] keys, float[] yaws, int back) {
        fits(new Fitting(way, from, to, new WildCard.Find(0, keys, yaws, 0.0F), to + back));
    }

    private synchronized List<Fitting> joins() {
        if (!fresh || joining || running > 0 && System.nanoTime() - since < JOIN_NANOS) return null;
        fresh = false;
        joining = true;
        return new ArrayList<Fitting>(fitting);
    }

    private synchronized void joined() {
        joining = false;
    }

    private void join(List<Fitting> all, RouteEngine.Found found) {
        for (int set = 0; set < SETS && !over.getAsBoolean(); set++) {
            Played way = now.get();
            all.removeIf(one -> !one.isOn(way));
            List<Fitting> best = best(all, way.keys.length);
            if (best.isEmpty()) break;
            List<Fitting> used = new ArrayList<Fitting>();
            RowsJoined route = route(way, best, used);
            if (!used.isEmpty() && found.take(route.keys, route.yaws)) {
                synchronized (this) {
                    kept += used.size();
                    routes++;
                }
            } else if (now.get() == way) {
                all.remove(best.get(best.size() - 1));
            }
            all.removeAll(best.stream().filter(one -> !used.contains(one)).collect(Collectors.toList()));
        }
        synchronized (this) {
            Played way = now.get();
            fitting.removeIf(one -> !one.isOn(way));
            if (fitting.size() > MOST_FITTING) fitting = new ArrayList<Fitting>(fitting.subList(MOST_FITTING / 2, fitting.size()));
        }
    }

    private static List<Fitting> best(List<Fitting> all, int n) {
        Map<Integer, List<Fitting>> by = all.stream().collect(Collectors.groupingBy(one -> one.end));
        int[] saved = new int[n + 1];
        Fitting[] last = new Fitting[n + 1];
        for (int t = 1; t <= n; t++) {
            saved[t] = saved[t - 1];
            for (Fitting one : by.getOrDefault(t, Collections.<Fitting>emptyList())) {
                if (saved[one.from] + one.saved() <= saved[t]) continue;
                saved[t] = saved[one.from] + one.saved();
                last[t] = one;
            }
        }
        List<Fitting> out = new ArrayList<Fitting>();
        for (int t = n; t > 0; t = last[t] == null ? t - 1 : last[t].from) {
            if (last[t] != null) out.add(0, last[t]);
        }
        return out;
    }

    private RowsJoined route(Played way, List<Fitting> best, List<Fitting> used) {
        int n = way.keys.length;
        RowsJoined out = RowsJoined.after(new int[0], new float[0], new int[0], new float[0]);
        FastPlayer p = way.states[0];
        int at = 0;
        for (Fitting one : best) {
            if (one.from < at) continue;
            int[] keys = Arrays.copyOfRange(way.keys, at, one.from);
            float[] yaws = Arrays.copyOfRange(way.yaws, at, one.from);
            FastPlayer first = played(p, keys, yaws);
            FastPlayer landed = played(first, one.find.keys, one.find.yaws);
            RowsReturn.Result back = one.to == n ? null : returns(way, one.to, landed);
            if (one.to == n ? !isAtGoal(landed) : back == null) continue;
            RowsJoined found = RowsJoined.after(keys, yaws, one.find.keys, one.find.yaws);
            out = RowsJoined.after(out.keys, out.yaws, found.keys, found.yaws);
            if (back != null) out = RowsJoined.after(out.keys, out.yaws, back.keys, back.yaws);
            p = back == null ? landed : played(landed, back.keys, back.yaws);
            at = back == null ? n : one.to + back.ticks;
            used.add(one);
        }
        return RowsJoined.after(out.keys, out.yaws, Arrays.copyOfRange(way.keys, at, n), Arrays.copyOfRange(way.yaws, at, n));
    }

    synchronized String tells() {
        return "first answer after " + first / 1_000_000L + " ms, " + played + " shorter stretches, " + checked + " checked, " + fits + " go on, " + kept + " kept in " + routes + " routes, " + waiting.size() + " left";
    }
}
