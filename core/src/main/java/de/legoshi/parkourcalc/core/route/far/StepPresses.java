package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

final class StepPresses {

    static final int SLOT = -10;
    static final int ROUNDS = 6;
    private static final int MOST = 90;
    private static final long FIRST_NANOS = 1_000_000_000L;
    private static final long LONGER_NANOS = 3_000_000_000L;
    private static final int QUICK = 2;

    private final StepBoard board;
    private final StepPresser presser;
    private final RoutePresser.Found found;
    private final float pitch;
    private final boolean goesOn;

    StepPresses(StepBoard board, StepPresser presser, float pitch, boolean goesOn, RoutePresser.Found found) {
        this.board = board;
        this.presser = presser;
        this.pitch = pitch;
        this.goesOn = goesOn;
        this.found = found;
    }

    int rounds(StepArrival via, StepMap.Step step) {
        return board.map.doors.asks(step.from, step.to, step.doors, board.worlds(via).at(via.tick)).size();
    }

    StepArrival lands(StepArrival via, StepMap.Step step, int level) {
        StepWorlds worlds = board.worlds(via);
        List<List<List<PressedBlocks>>> asks = board.map.doors.asks(step.from, step.to, step.doors, worlds.at(via.tick));
        if (level >= Math.max(QUICK, asks.size())) {
            return null;
        }
        long until = StepClock.nanos() + (level < asks.size() ? FIRST_NANOS : LONGER_NANOS);
        StepPresser.Leg leg;
        try (RouteTimes.Span span = RouteTimes.span("presses a button")) {
            leg = presser.press(via.player, worlds.from(via.tick), asks.get(level % asks.size()), goal(step), MOST, () -> board.task.over() || StepClock.nanos() > until);
        }
        if (leg == null) {
            return null;
        }
        StepArrival out = new StepArrival(via, step.to, leg.player, leg.keys, leg.yaws);
        out.worlds = new StepWorlds(leg.worlds[0], leg.worlds, out.tick);
        out.clicks = leg.clicks.stream().map(click -> new StepPresser.Click(click.blocks, via.tick + click.tick)).collect(Collectors.toList());
        return out;
    }

    private HopGoal goal(StepMap.Step step) {
        StepLand.Node to = step.to;
        RouteGoal goal = board.ends(step) ? board.task.goal : board.ground.goal(to);
        return to.hangs() ? StepTrial.holding(to) : to.swims() ? StepTrial.boost(to) : to.dips() ? StepTrial.dip(goal, to) : StepTrial.on(goal, to);
    }

    boolean takes(StepArrival last) {
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>();
        for (StepArrival at = last; at != null; at = at.before) {
            clicks.addAll(0, at.clicks);
        }
        clicks = Collections.unmodifiableList(clicks);
        RoutePresser.Pressed route = presser.joined(board.task.origin(), board.worlds.from(0), last.allKeys(), last.allYaws(), clicks, pitch, goesOn);
        return route != null && found.take(route);
    }
}
