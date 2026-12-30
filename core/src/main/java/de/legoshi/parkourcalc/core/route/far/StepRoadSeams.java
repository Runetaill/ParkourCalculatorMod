package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class StepRoadSeams {

    private static final int STOPS = 10;
    private static final double GOAL = 1000.0;
    private static final double TOLD = 5.0;
    private static final double ALIKE = 0.03;

    private static final class Trial {
        private StepPark.Stop stop;
        private FastPlayer player;
        private List<StepPresser.Click> running;
        private final Map<StepRoad.Place, StepArrival> holds = new HashMap<StepRoad.Place, StepArrival>();
        private double lost;
    }

    private final RouteEngine.Task task;
    private final StepRoad.Place end;
    private final Map<StepRoad.Start, List<StepRoad.Place>> places = new HashMap<StepRoad.Start, List<StepRoad.Place>>();
    private final Map<StepRoad.Place, List<StepRoad.Start>> starts = new HashMap<StepRoad.Place, List<StepRoad.Start>>();
    private final Map<StepRoad.Place, Double> worth = new HashMap<StepRoad.Place, Double>();
    final Set<StepRoad.Place> held = new HashSet<StepRoad.Place>();
    final Set<StepRoad.Start> begun = new HashSet<StepRoad.Start>();
    int anew;

    StepRoadSeams(RouteEngine.Task task, Collection<StepRoad.Place> all, List<StepRoad.Start> starts, StepRoad.Place end) {
        this.task = task;
        this.end = end;
        all.forEach(place -> places.computeIfAbsent(place.from, k -> new ArrayList<StepRoad.Place>()).add(place));
        for (StepRoad.Start start : starts) {
            if (start.before != null) {
                this.starts.computeIfAbsent(start.before, k -> new ArrayList<StepRoad.Start>()).add(start);
            }
        }
    }

    void renews(StepRoad.Start root, StepRoad.Place wrong) {
        Deque<StepRoad.Start> open = new ArrayDeque<StepRoad.Start>();
        open.add(root);
        while (!open.isEmpty()) {
            StepRoad.Start start = open.poll();
            Trial best = best(start, wrong);
            if (best == null || !begun.add(start)) {
                continue;
            }
            if (RouteWhy.on() && best.lost > 0.0) {
                tells(start, best);
            }
            start.player = best.player;
            start.running = best.running;
            start.stop = best.stop;
            start.renewed = true;
            best.holds.forEach((place, at) -> {
                place.at = at;
                place.others.clear();
                held.add(place);
                open.addAll(starts.getOrDefault(place, new ArrayList<StepRoad.Start>()));
            });
        }
    }

    private Trial best(StepRoad.Start start, StepRoad.Place wrong) {
        if (start.before == null) {
            return trial(start, null, start.player, start.running, wrong);
        }
        Trial best = start.stop != null ? null : trial(start, null, start.before.at.player.copy(), StepRoad.running(start.before, 0), wrong);
        if (best != null && (best.lost == 0.0 || !StepPark.rests(best.player) || !StepPark.rests(start.player))) {
            return best;
        }
        StepArrival from = start.before.at;
        StepWorlds worlds = new StepWorlds(task).clicked(0, from.tick + StepRoadPiece.LATER, StepRoad.clicks(start.before));
        FastPlayer spot = start.player;
        StepPark.Stop first = start.stop == null ? null : StepPark.same(worlds, from, spot, start.stop);
        first = first == null ? StepPark.onto(worlds, from, spot) : first;
        StepPark.Stop stop = best == null || first != null && first.keys.length > 0 ? first : null;
        for (int i = 0; i < STOPS && first != null && (best == null || best.lost > 0.0); i++) {
            if (stop != null) {
                Trial trial = trial(start, stop, stop.player, StepRoad.running(start.before, stop.keys.length), wrong);
                anew += i == 1 ? 1 : 0;
                best = best == null || trial.lost < best.lost ? trial : best;
            }
            stop = best.lost == 0.0 ? null : StepPark.again(worlds, from, spot, first, i);
        }
        return best;
    }

    private Trial trial(StepRoad.Start start, StepPark.Stop stop, FastPlayer player, List<StepPresser.Click> running, StepRoad.Place wrong) {
        Trial out = new Trial();
        out.stop = stop;
        out.player = player;
        out.running = running;
        for (StepRoad.Place place : places.getOrDefault(start, new ArrayList<StepRoad.Place>())) {
            StepArrival at = place == wrong ? null : plays(task, place, player, running);
            if (at == null) {
                out.lost += place == wrong ? 0.0 : worth(place);
            } else {
                out.holds.put(place, at);
            }
        }
        return out;
    }

    private void tells(StepRoad.Start start, Trial best) {
        for (StepRoad.Place place : places.getOrDefault(start, new ArrayList<StepRoad.Place>())) {
            if (best.holds.containsKey(place) || worth(place) < TOLD) {
                continue;
            }
            StepArrival at = place.at;
            FastPlayer[] both = {start.player, best.player};
            for (int i = 0; i <= at.keys.length; i++) {
                int[] keys = Arrays.copyOf(at.keys, i);
                float[] yaws = Arrays.copyOf(at.yaws, i);
                both[0] = replays(place, start.player, start.running, keys, yaws);
                both[1] = replays(place, best.player, best.running, keys, yaws);
                if (!StepRoad.near(both[0], both[1], ALIKE) || i == at.keys.length) {
                    RouteWhy.says("ROAD seam %.1f %.2f %.1f loses %.0f at tick %d of %d, %d and %d clicks run, planned %s, real %s", start.node.x, start.node.height, start.node.z, worth(place), i, at.keys.length, start.running.size(), best.running.size(), both[0].describe(), both[1].describe());
                    break;
                }
            }
        }
    }

    private FastPlayer replays(StepRoad.Place place, FastPlayer player, List<StepPresser.Click> running, int[] keys, float[] yaws) {
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>(running);
        clicks.addAll(place.at.clicks);
        return new StepWorlds(task).clicked(0, place.at.tick + 1, clicks).plays(new StepArrival(place.from.node, player), keys, yaws);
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

    static StepArrival plays(RouteEngine.Task task, StepRoad.Place place, FastPlayer player, List<StepPresser.Click> running) {
        StepArrival at = place.at;
        StepArrival from = new StepArrival(place.from.node, player);
        List<StepPresser.Click> own = at.clicks.stream().filter(click -> running.stream().noneMatch(before -> repeats(before, click))).collect(Collectors.toList());
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>(running);
        clicks.addAll(own);
        FastPlayer real = new StepWorlds(task).clicked(0, at.tick + 1, clicks).plays(from, at.keys, at.yaws);
        if (!StepRoad.near(real, at.player, place.at.node.aim ? StepRoad.SAME : ALIKE)) {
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
