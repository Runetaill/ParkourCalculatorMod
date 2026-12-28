package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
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
    private static final int EACH = 6;
    private static final int MOST_WAITING = 4000;

    static final class Found {
        final Played way;
        final int from;
        final int to;
        final int[] keys;
        final float[] yaws;
        private final double rank;

        private Found(Played way, WildCourse.Window window, WildCard.Find find) {
            this.way = way;
            from = window.from;
            to = window.to;
            keys = find.keys;
            yaws = find.yaws;
            rank = find.off - (to - from - keys.length);
        }
    }

    private final FastWorld[] worlds;
    private final RouteGoal goal;
    private final Function<FastPlayer, RouteGoal> near;
    private final Supplier<Played> now;
    private final BooleanSupplier over;
    private final Map<WildCourse, Played> ways = new HashMap<WildCourse, Played>();
    private List<Found> waiting = new ArrayList<Found>();
    private WildCourse course;
    private Played courseOf;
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
        Map<Integer, List<Found>> by = new HashMap<Integer, List<Found>>();
        Played way;
        synchronized (this) {
            way = ways.get(course);
        }
        if (way == null) return;
        for (WildCard.Find find : finds) {
            by.computeIfAbsent(find.window, key -> new ArrayList<Found>()).add(new Found(way, course.windows.get(find.window), find));
        }
        Collection<List<Found>> all = by.values();
        for (List<Found> one : all) one.sort(Comparator.comparingDouble(found -> found.rank));
        synchronized (this) {
            played += finds.size();
            for (List<Found> one : all) waiting.addAll(one.subList(0, Math.min(EACH, one.size())));
            waiting.sort(Comparator.comparingDouble(found -> -found.rank));
            if (waiting.size() > MOST_WAITING) waiting = new ArrayList<Found>(waiting.subList(waiting.size() - MOST_WAITING, waiting.size()));
        }
    }

    synchronized Found next() {
        if (waiting.isEmpty()) return null;
        checked++;
        return waiting.remove(waiting.size() - 1);
    }

    synchronized String tells() {
        return played + " shorter stretches, " + checked + " checked, " + kept + " kept, " + waiting.size() + " left";
    }

    synchronized void fits(Found found) {
        kept++;
        waiting.removeIf(other -> other.way == found.way && other.from == found.from && other.to == found.to && other.keys.length >= found.keys.length);
    }

    static boolean fits(FastWorld[] worlds) {
        return Arrays.stream(worlds).allMatch(world -> world == worlds[0]);
    }
}
