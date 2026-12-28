package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;

final class CardCut implements WildCard.Asks {

    private static final int MOST_LANDINGS = 3;
    private static final int LEAST_TICKS = 3;
    private static final int MOST_TICKS = 60;
    private static final int EACH = 2;
    private static final int MOST_REFUSED = 4;
    private static final float NEARER = 0.7F;
    private static final int MOST_WAITING = 4000;

    static final class Found {
        final Played way;
        final int from;
        final int to;
        final int[] keys;
        final float[] yaws;
        private final Asked asked;
        private final float off;

        private Found(Played way, WildCourse.Window window, WildCard.Find find, Asked asked) {
            this.way = way;
            from = window.from;
            to = window.to;
            keys = find.keys;
            yaws = find.yaws;
            off = find.off;
            this.asked = asked;
        }

        private double rank() {
            return asked.refused + off;
        }
    }

    private static final class Asked {
        private int refused;
        private float least = Float.MAX_VALUE;

        private boolean takes(float off) {
            return refused < MOST_REFUSED || off < NEARER * least;
        }
    }

    private final FastWorld[] worlds;
    private final RouteGoal goal;
    private final Function<FastPlayer, RouteGoal> near;
    private final Supplier<Played> now;
    private final BooleanSupplier over;
    private final Map<WildCourse, Played> ways = new HashMap<WildCourse, Played>();
    private final Map<List<Object>, Asked> asked = new HashMap<List<Object>, Asked>();
    private List<Found> waiting = new ArrayList<Found>();
    private WildCourse course;
    private Played courseOf;
    private final long began = System.nanoTime();
    private long first;
    private int played;
    private int checked;
    private int kept;

    CardCut(FastWorld[] worlds, RouteGoal goal, Function<FastPlayer, RouteGoal> near, Supplier<Played> now, BooleanSupplier over) {
        this.worlds = worlds;
        this.goal = goal;
        this.near = near;
        this.now = now;
        this.over = over;
    }

    @Override
    public WildCourse course() {
        if (over.getAsBoolean()) return null;
        Played way = now.get();
        if (way == null) return null;
        if (way != courseOf) {
            courseOf = way;
            course = new WildCourse(worlds[0], way.states, way.keys, way.yaws, windows(way));
            synchronized (this) {
                ways.clear();
                ways.put(course, way);
            }
        }
        return course.windows.isEmpty() ? null : course;
    }

    private List<WildCourse.Window> windows(Played way) {
        List<Integer> joints = RowsSpans.joints(way, worlds);
        List<WildCourse.Window> out = new ArrayList<WildCourse.Window>();
        for (int a = 0; a < joints.size(); a++) {
            int from = joints.get(a);
            int landings = 0;
            for (int b = a + 1; b < joints.size() && landings < MOST_LANDINGS && joints.get(b) - from <= MOST_TICKS; b++) {
                int to = joints.get(b);
                if (!RowsSpans.lands(way, to)) continue;
                landings++;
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
                WildCourse.Window window = course.windows.get(alike.get(0).window);
                Asked before = asked.computeIfAbsent(RowsSpans.name(way, window.from, window.to, alike.get(0).keys.length), key -> new Asked());
                for (WildCard.Find find : alike.subList(0, Math.min(EACH, alike.size()))) {
                    if (before.takes(find.off)) waiting.add(new Found(way, window, find, before));
                }
            }
            if (waiting.size() > MOST_WAITING) {
                waiting.sort(Comparator.comparingDouble(Found::rank));
                waiting = new ArrayList<Found>(waiting.subList(0, MOST_WAITING / 2));
            }
        }
    }

    synchronized Found next() {
        Found best = null;
        for (int i = waiting.size() - 1; i >= 0; i--) {
            Found one = waiting.get(i);
            if (!one.asked.takes(one.off)) drops(i);
            else if (best == null || one.rank() < best.rank()) best = one;
        }
        if (best == null) return null;
        waiting.remove(best);
        checked++;
        return best;
    }

    private void drops(int i) {
        Found last = waiting.remove(waiting.size() - 1);
        if (i < waiting.size()) waiting.set(i, last);
    }

    synchronized String tells() {
        return "first answer after " + first / 1_000_000L + " ms, " + played + " shorter stretches, " + checked + " checked, " + kept + " kept, " + waiting.size() + " left";
    }

    synchronized void ends(Found found, boolean fits) {
        if (fits) {
            kept++;
            waiting.removeIf(other -> other.way == found.way && other.from == found.from && other.to == found.to && other.keys.length >= found.keys.length);
        } else {
            found.asked.refused++;
            found.asked.least = Math.min(found.asked.least, found.off);
        }
    }

    static boolean fits(FastWorld[] worlds) {
        return Arrays.stream(worlds).allMatch(world -> world == worlds[0]);
    }
}
