package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.stream.Collectors;

final class StepRoadSeams {

    private static final int STOPS = 10;
    private static final double GOAL = 1000.0;
    private static final double TOLD = 5.0;
    private static final double ALIKE = 0.03;
    private static final int MOST_MENDED = 2;
    private static final long BENDING = 60_000_000L;
    private static final long ALL_BENDING = 400_000_000L;
    private static final int BENDS = 3;
    private static final int BENDS_BACK = 40;
    private static final double[] BY = {0.003, 0.03, 0.3, 2.0};

    interface Mender {
        StepArrival mends(StepLand.Node from, FastPlayer planned, FastPlayer real, StepArrival at);
    }

    private static final class Trial {
        private final StepPark.Stop stop;
        private final FastPlayer player;
        private final List<StepPresser.Click> running;
        private final Map<StepRoad.Place, StepArrival> holds = new HashMap<StepRoad.Place, StepArrival>();
        private double lost;

        private Trial(StepPark.Stop stop, FastPlayer player, List<StepPresser.Click> running) {
            this.stop = stop;
            this.player = player;
            this.running = running;
        }

        private boolean isOf(StepRoad.Start start) {
            return stop == start.stop && player == start.player && running == start.running;
        }
    }

    private final RouteEngine.Task task;
    private final StepRoad.Place end;
    private final Map<StepRoad.Start, Trial> now = new HashMap<StepRoad.Start, Trial>();
    private final Map<StepRoad.Start, StepRoad.Place> befores = new HashMap<StepRoad.Start, StepRoad.Place>();
    private final Map<StepRoad.Place, StepArrival> ats = new HashMap<StepRoad.Place, StepArrival>();
    private final Map<StepRoad.Start, Trial> known;
    private final Map<StepRoad.Place, StepArrival> seen;
    private final Map<StepRoad.Start, List<StepRoad.Place>> places = new HashMap<StepRoad.Start, List<StepRoad.Place>>();
    private final Map<StepRoad.Place, List<StepRoad.Start>> starts = new HashMap<StepRoad.Place, List<StepRoad.Start>>();
    private final Map<StepRoad.Place, Double> worth = new HashMap<StepRoad.Place, Double>();
    final Set<StepRoad.Place> held = new HashSet<StepRoad.Place>();
    final Set<StepRoad.Start> begun = new HashSet<StepRoad.Start>();
    Mender mender;
    int anew;
    int mended;
    int bent;
    long took;
    private long bending;

    StepRoadSeams(RouteEngine.Task task, Collection<StepRoad.Place> all, List<StepRoad.Start> starts, StepRoad.Place end) {
        this.task = task;
        this.end = end;
        for (StepRoad.Place place : all) {
            places.computeIfAbsent(place.from, k -> new ArrayList<StepRoad.Place>()).add(place);
            knows(place);
        }
        for (StepRoad.Start start : starts) {
            knows(start);
            if (start.before != null) {
                this.starts.computeIfAbsent(start.before, k -> new ArrayList<StepRoad.Start>()).add(start);
                befores.put(start, start.before);
                knows(start.before);
            }
        }
        known = new HashMap<StepRoad.Start, Trial>(now);
        seen = new HashMap<StepRoad.Place, StepArrival>(ats);
    }

    private void knows(StepRoad.Place place) {
        ats.put(place, place.at);
        knows(place.from);
    }

    private void knows(StepRoad.Start start) {
        now.computeIfAbsent(start, same -> new Trial(start.stop, start.player, start.running));
    }

    void joins(StepRoad.Start root, StepRoad.Place before, StepPark.Stop stop, List<StepPresser.Click> running) {
        knows(before);
        befores.put(root, before);
        now.put(root, new Trial(stop, root.player, running));
    }

    boolean fits(Collection<StepRoad.Place> all, Collection<StepRoad.Start> starts) {
        if (!all.stream().allMatch(place -> known.containsKey(place.from) && (!seen.containsKey(place) || seen.get(place) == place.at)) || !starts.stream().allMatch(start -> known.containsKey(start) && known.get(start).isOf(start))) {
            return false;
        }
        for (StepRoad.Place place : all) {
            if (!seen.containsKey(place) && begun.contains(place.from)) {
                ats.put(place, place.at);
                StepArrival at = plays(place, now.get(place.from).player, now.get(place.from).running);
                if (at != null) {
                    ats.put(place, at);
                    held.add(place);
                }
            }
        }
        return true;
    }

    void applies() {
        for (StepRoad.Start start : begun) {
            Trial best = now.get(start);
            start.player = best.player;
            start.running = best.running;
            start.stop = best.stop;
            start.renewed = true;
        }
        for (StepRoad.Place place : held) {
            place.at = ats.get(place);
            place.others.clear();
        }
    }

    void renews(StepRoad.Start root, StepRoad.Place wrong) {
        long since = System.nanoTime();
        Deque<StepRoad.Start> open = new ArrayDeque<StepRoad.Start>();
        open.add(root);
        while (!open.isEmpty()) {
            StepRoad.Start start = open.poll();
            Trial best = best(start, wrong);
            if (best == null || !begun.add(start)) {
                continue;
            }
            if (best.lost > 0.0) {
                bends(start, best, wrong);
            }
            if (RouteWhy.on() && best.lost > 0.0) {
                tells(start, best);
            }
            if (mender != null && best.lost > 0.0) {
                mends(start, best, wrong);
            }
            now.put(start, best);
            best.holds.forEach((place, at) -> {
                ats.put(place, at);
                held.add(place);
                open.addAll(starts.getOrDefault(place, new ArrayList<StepRoad.Start>()));
            });
        }
        took = System.nanoTime() - since;
    }

    private void mends(StepRoad.Start start, Trial best, StepRoad.Place wrong) {
        Trial old = now.get(start);
        if (!best.running.isEmpty() || !old.running.isEmpty() || !StepPark.rests(best.player) || !StepPark.rests(old.player)) {
            return;
        }
        places.getOrDefault(start, new ArrayList<StepRoad.Place>()).stream().filter(place -> place != wrong && !best.holds.containsKey(place) && ats.get(place).clicks.isEmpty())
                .sorted(Comparator.comparingDouble(place -> -worth(place))).limit(MOST_MENDED).forEach(place -> {
            StepArrival anew = mender.mends(start.node, old.player, best.player, ats.get(place));
            if (anew != null) {
                best.holds.put(place, anew);
                best.lost -= worth(place);
                mended++;
            }
        });
    }

    private Trial best(StepRoad.Start start, StepRoad.Place wrong) {
        Trial old = now.get(start);
        StepRoad.Place before = befores.get(start);
        if (before == null) {
            return trial(start, null, old.player, old.running, wrong);
        }
        StepArrival from = ats.get(before);
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>(now.get(before.from).running);
        clicks.addAll(from.clicks);
        Trial best = old.stop != null ? null : trial(start, null, from.player.copy(), StepRoad.running(clicks, from.tick), wrong);
        if (best != null && (best.lost == 0.0 || !StepPark.rests(best.player) || !StepPark.rests(old.player))) {
            return best;
        }
        StepWorlds worlds = new StepWorlds(task).clicked(0, from.tick + StepRoadPiece.LATER, clicks);
        FastPlayer spot = old.player;
        StepPark.Stop first = old.stop == null ? null : StepPark.same(worlds, from, spot, old.stop);
        first = first == null ? StepPark.onto(worlds, from, spot) : first;
        StepPark.Stop stop = best == null || first != null && first.keys.length > 0 ? first : null;
        for (int i = 0; i < STOPS && first != null && (best == null || best.lost > 0.0); i++) {
            if (stop != null) {
                Trial trial = trial(start, stop, stop.player, StepRoad.running(clicks, from.tick + stop.keys.length), wrong);
                anew += i == 1 ? 1 : 0;
                best = best == null || trial.lost < best.lost ? trial : best;
            }
            stop = best.lost == 0.0 ? null : StepPark.again(worlds, from, spot, first, i);
        }
        return best;
    }

    private Trial trial(StepRoad.Start start, StepPark.Stop stop, FastPlayer player, List<StepPresser.Click> running, StepRoad.Place wrong) {
        Trial out = new Trial(stop, player, running);
        for (StepRoad.Place place : places.getOrDefault(start, new ArrayList<StepRoad.Place>())) {
            StepArrival at = place == wrong ? null : plays(place, player, running);
            if (at == null) {
                out.lost += place == wrong ? 0.0 : worth(place);
            } else {
                out.holds.put(place, at);
            }
        }
        return out;
    }

    private void bends(StepRoad.Start start, Trial best, StepRoad.Place wrong) {
        for (StepRoad.Place place : places.getOrDefault(start, new ArrayList<StepRoad.Place>())) {
            if (place == wrong || best.holds.containsKey(place) || bending > ALL_BENDING) {
                continue;
            }
            long since = StepClock.nanos();
            StepArrival at = bent(place, now.get(start), best);
            bending += StepClock.nanos() - since;
            if (at != null) {
                best.holds.put(place, at);
                best.lost -= worth(place);
                bent++;
            }
        }
    }

    private StepArrival bent(StepRoad.Place place, Trial old, Trial next) {
        StepArrival at = ats.get(place);
        StepWorlds before = worlds(at, old.running);
        StepWorlds worlds = worlds(at, next.running);
        FastPlayer[] planned = new FastPlayer[at.keys.length];
        FastPlayer p = old.player.copy();
        Movement189 moves = Movement189.on(before.at(0));
        for (int i = 0; i < planned.length; i++) {
            before.tick(moves, p, i, at.keys[i], at.yaws[i]);
            planned[i] = p.copy();
        }
        if (!StepRoad.near(p, at.player, ALIKE)) {
            return null;
        }
        Set<Integer> clicked = at.clicks.stream().map(click -> click.tick).collect(Collectors.toSet());
        Random random = new Random(planned.length);
        StepClock clock = StepClock.after(BENDING);
        float[] best = at.yaws;
        FastPlayer[] mine = new FastPlayer[planned.length + 1];
        mine[0] = next.player.copy();
        int most = alike(worlds, mine, 0, at.keys, best, planned);
        while (most < planned.length && !clock.over()) {
            float[] yaws = best.clone();
            int first = Math.max(0, most - BENDS_BACK);
            double by = BY[random.nextInt(BY.length)];
            for (int i = random.nextInt(BENDS); i >= 0; i--) {
                int tick = first + random.nextInt(most + 1 - first);
                if (!clicked.contains(tick)) {
                    yaws[tick] += (float) (by * random.nextGaussian());
                }
            }
            FastPlayer[] other = mine.clone();
            int alike = alike(worlds, other, first, at.keys, yaws, planned);
            if (alike >= most) {
                most = alike;
                best = yaws;
                mine = other;
            }
        }
        if (most < planned.length) {
            return null;
        }
        StepArrival bent = new StepArrival(at.before, at.node, planned.length == 0 ? at.player : planned[planned.length - 1], at.keys, best);
        bent.clicks = at.clicks;
        return plays(task, place, bent, next.player, next.running);
    }

    private static int alike(StepWorlds worlds, FastPlayer[] states, int from, int[] keys, float[] yaws, FastPlayer[] planned) {
        FastPlayer p = states[from].copy();
        Movement189 moves = Movement189.on(worlds.at(from));
        for (int i = from; i < planned.length; i++) {
            worlds.tick(moves, p, i, keys[i], yaws[i]);
            if (!StepRoad.near(p, planned[i], ALIKE)) {
                return i;
            }
            states[i + 1] = p.copy();
        }
        return planned.length;
    }

    private void tells(StepRoad.Start start, Trial best) {
        for (StepRoad.Place place : places.getOrDefault(start, new ArrayList<StepRoad.Place>())) {
            if (best.holds.containsKey(place) || worth(place) < TOLD) {
                continue;
            }
            StepArrival at = ats.get(place);
            Trial old = now.get(start);
            StepWorlds[] worlds = {worlds(at, old.running), worlds(at, best.running)};
            FastPlayer[] both = {old.player.copy(), best.player.copy()};
            Movement189[] moves = {Movement189.on(worlds[0].at(0)), Movement189.on(worlds[1].at(0))};
            int i = 0;
            while (i < at.keys.length && StepRoad.near(both[0], both[1], ALIKE)) {
                for (int side = 0; side < both.length; side++) {
                    worlds[side].tick(moves[side], both[side], i, at.keys[i], at.yaws[i]);
                }
                i++;
            }
            RouteWhy.says("ROAD seam %.1f %.2f %.1f loses %.0f at tick %d of %d, %d and %d clicks run, planned %s, real %s", start.node.x, start.node.height, start.node.z, worth(place), i, at.keys.length, old.running.size(), best.running.size(), both[0].describe(), both[1].describe());
        }
    }

    private StepWorlds worlds(StepArrival at, List<StepPresser.Click> running) {
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>(running);
        clicks.addAll(at.clicks);
        return new StepWorlds(task).clicked(0, at.tick + 1, clicks);
    }

    private double worth(StepRoad.Place place) {
        Double known = worth.get(place);
        if (known == null) {
            known = place == end ? GOAL : 1.0;
            for (StepRoad.Start start : starts.getOrDefault(place, new ArrayList<StepRoad.Start>())) {
                for (StepRoad.Place next : places.getOrDefault(start, new ArrayList<StepRoad.Place>())) {
                    known += worth(next);
                }
            }
            worth.put(place, known);
        }
        return known;
    }

    private StepArrival plays(StepRoad.Place place, FastPlayer player, List<StepPresser.Click> running) {
        return plays(task, place, ats.get(place), player, running);
    }

    static StepArrival plays(RouteEngine.Task task, StepRoad.Place place, StepArrival at, FastPlayer player, List<StepPresser.Click> running) {
        StepArrival from = new StepArrival(place.from.node, player);
        List<StepPresser.Click> own = at.clicks.stream().filter(click -> running.stream().noneMatch(before -> repeats(before, click))).collect(Collectors.toList());
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>(running);
        clicks.addAll(own);
        FastPlayer real = new StepWorlds(task).clicked(0, at.tick + 1, clicks).plays(from, at.keys, at.yaws);
        if (!StepRoad.near(real, at.player, at.node.aim ? StepRoad.SAME : ALIKE)) {
            return null;
        }
        StepArrival out = at.keys.length == 0 ? from : new StepArrival(from, at.node, real, at.keys, at.yaws);
        out.clicks = own;
        return out;
    }

    private static boolean repeats(StepPresser.Click before, StepPresser.Click click) {
        return click.blocks.byHand() && before.blocks.byHand() && Arrays.equals(click.blocks.button, before.blocks.button) && click.blocks.opens() == before.blocks.opens();
    }
}
