package de.legoshi.parkourcalc.core.route.far;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

final class StepRoadEnd {

    private final StepBoard board;
    private final List<int[]> keys = new ArrayList<int[]>();
    private final List<float[]> yaws = new ArrayList<float[]>();
    private final List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>();
    private int ticks;

    StepRoadEnd(StepBoard board, StepRoad.Place end) {
        this.board = board;
        LinkedList<StepRoad.Place> all = new LinkedList<StepRoad.Place>();
        for (StepRoad.Place at = end; at != null; at = at.from.before) {
            all.addFirst(at);
        }
        for (StepRoad.Place place : all) {
            if (place.from.stop != null) {
                adds(place.from.stop.keys, place.from.stop.yaws);
            }
            for (StepPresser.Click click : place.at.clicks) {
                clicks.add(new StepPresser.Click(click.blocks, click.tick + ticks));
            }
            adds(place.at.keys, place.at.yaws);
        }
    }

    private void adds(int[] some, float[] turns) {
        keys.add(some);
        yaws.add(turns);
        ticks += some.length;
    }

    StepArrival last() {
        int[] all = new int[ticks];
        float[] turns = new float[ticks];
        int at = 0;
        for (int i = 0; i < keys.size(); i++) {
            System.arraycopy(keys.get(i), 0, all, at, keys.get(i).length);
            System.arraycopy(yaws.get(i), 0, turns, at, yaws.get(i).length);
            at += keys.get(i).length;
        }
        StepWorlds worlds = board.worlds.clicked(0, ticks, clicks);
        StepArrival out = new StepArrival(board.start, board.map.aims.get(0), worlds.plays(board.start, all, turns), all, turns);
        out.worlds = worlds;
        out.clicks = clicks;
        return out;
    }

    boolean takes() {
        StepArrival last = last();
        return StepWorlds.on(last.player, board.task.goal) && board.closes(last);
    }
}
