package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class StepRoadEnd {

    private final StepBoard board;
    private final Map<StepRoad.Place, StepArrival> known = new HashMap<StepRoad.Place, StepArrival>();

    StepRoadEnd(StepBoard board) {
        this.board = board;
    }

    boolean lands(StepRoad.Place end) {
        StepArrival last = arrival(end);
        FastPlayer there = last.worlds.plays(board.start, last.allKeys(), last.allYaws());
        if (!StepWorlds.on(there, board.task.goal)) {
            StepRoad.says("ROAD ends beside the goal at %s %s %s, on ground %b", there.posX, there.posY, there.posZ, there.onGround);
            return false;
        }
        return board.best() <= last.tick || board.closes(last);
    }

    StepRoad.Place broken(StepRoad.Place end) {
        StepArrival last = arrival(end);
        LinkedList<StepRoad.Place> chain = new LinkedList<StepRoad.Place>();
        for (StepRoad.Place place = end; place != null; place = place.from.before) {
            chain.addFirst(place);
        }
        for (StepRoad.Place place : chain) {
            StepArrival at = arrival(place);
            if (!StepRoad.near(last.worlds.plays(board.start, at.allKeys(), at.allYaws()), at.player, StepRoad.SAME)) {
                return place;
            }
        }
        return null;
    }

    int tick(StepRoad.Place place) {
        return arrival(place).tick;
    }

    void tells(Collection<StepRoad.Place> places) {
        places.stream().filter(place -> !place.at.node.aim).map(this::arrival).filter(at -> at != board.start).forEach(board::takes);
    }

    private StepArrival arrival(StepRoad.Place place) {
        StepArrival out = known.get(place);
        if (out == null) {
            StepArrival from = begins(place.from);
            out = place.at.keys.length == 0 ? from : adds(from, place.at.node, place.at, place.at.clicks);
            known.put(place, out);
        }
        return out;
    }

    private StepArrival begins(StepRoad.Start start) {
        if (start.before == null) {
            return board.start;
        }
        StepArrival from = arrival(start.before);
        return start.stop == null ? from : new StepArrival(from, start.node, start.player, start.stop.keys, start.stop.yaws);
    }

    private StepArrival adds(StepArrival from, StepLand.Node node, StepArrival like, List<StepPresser.Click> clicks) {
        StepArrival out = new StepArrival(from, node, like.player, like.keys, like.yaws);
        out.clicks = clicks.stream().map(click -> new StepPresser.Click(click.blocks, click.tick + from.tick)).collect(Collectors.toList());
        out.worlds = (from.worlds == null ? board.worlds : from.worlds).clicked(0, out.tick + StepRoadPiece.LATER, out.clicks);
        return out;
    }
}
