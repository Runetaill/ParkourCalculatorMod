package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class StepRoadSight {

    private static final class Seen {
        private final StepArrival at;
        private final StepRoad.Place before;
        private final FastPlayer player;
        private final StepPark.Stop stop;
        private final List<StepPresser.Click> clicks;

        private Seen(StepRoad.Place place) {
            this.at = place.at;
            this.before = place.from.before;
            this.player = place.from.player;
            this.stop = place.from.stop;
            this.clicks = new ArrayList<StepPresser.Click>(place.from.running);
            clicks.addAll(at.clicks);
        }
    }

    private final StepBoard board;
    private final Map<StepRoad.Place, Seen> all = new HashMap<StepRoad.Place, Seen>();
    private final List<StepRoad.Place> now = new ArrayList<StepRoad.Place>();

    StepRoadSight(StepRoad road) {
        this.board = road.first;
        road.shows(place -> {
            now.add(place);
            for (StepRoad.Place on = place; on != null && !all.containsKey(on); on = on.from.before) {
                all.put(on, new Seen(on));
            }
        });
    }

    Collection<StepRoad.Place> places() {
        return now;
    }

    Deque<double[]> way(StepRoad.Place end) {
        Deque<double[]> chain = new ArrayDeque<double[]>();
        Set<Seen> on = new HashSet<Seen>();
        for (Seen seen = all.get(end); seen != null && on.add(seen); seen = all.get(seen.before)) {
            chain.addFirst(StepSight.places(worlds(seen, seen.at.tick), seen.player, 0, seen.at.keys, seen.at.yaws));
            Seen before = all.get(seen.before);
            if (before != null && seen.stop != null) {
                int tick = before.at.tick;
                chain.addFirst(StepSight.places(worlds(before, tick + seen.stop.keys.length), before.at.player, tick, seen.stop.keys, seen.stop.yaws));
            }
        }
        return chain;
    }

    private StepWorlds worlds(Seen seen, int ticks) {
        return new StepWorlds(board.task).clicked(0, ticks + 1, seen.clicks);
    }
}
