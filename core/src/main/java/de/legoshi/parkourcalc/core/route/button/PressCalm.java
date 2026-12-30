package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.smooth.RouteCalm;
import de.legoshi.parkourcalc.core.route.smooth.RouteSmoother;

import java.util.function.Predicate;

final class PressCalm {

    private PressCalm() {
    }

    static void calm(RouteEngine.Task task, FastWorld[] plain, PressWay found, long nanos, Predicate<PressWay> calmer) {
        FastPlayer origin = task.origin();
        FastWorld[] worlds = found.over(plain, 0);
        RouteSmoother.Task way = new RouteSmoother.Task(worlds[0], worlds, origin, task.goal, 0, null, found.keys, found.yaws, nanos * found.keys.length, task::over);
        ClickViews views = new ClickViews(found.done);
        if (found.done.stream().allMatch(press -> press.blocks.pistons.isEmpty())) {
            FastPlayer[] states = ModelReplay.states(worlds, 0, origin, found.keys, found.yaws);
            views.keeps(new LateBlocks(worlds, found.blocks(), 0, found.keys.length, task.goal), found.keys, states, found.yaws, views.pitches(states, found.yaws));
        }
        new RouteCalm().smooth(way.keeping(views),
                (keys, yaws) -> {
                    FastPlayer[] played = ModelReplay.states(worlds, 0, origin, keys, yaws);
                    return PressWay.isClear(worlds, played, found.done) && calmer.test(found.turned(played, keys, yaws));
                });
    }

    static double worth(RouteEngine.Task task, FastWorld[] plain, PressWay way) {
        FastWorld[] worlds = way.over(plain, 0);
        return new RouteSmoother.Task(worlds[0], worlds, task.origin(), task.goal, 0, null, way.keys, way.yaws, 0L, task::over).worth(way.keys, way.yaws);
    }
}
