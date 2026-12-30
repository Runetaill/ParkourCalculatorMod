package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteCourseFile;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(Parameterized.class)
public class HopNearTest {

    private static final long MOST_NANOS = 20_000_000_000L;

    @Parameters(name = "{0}")
    public static List<String> courses() {
        return Arrays.asList("fence-tops", "head-bump", "ice-run", "long-mix", "quick-hops", "slime-bounce", "stair-run-up", "water-dip");
    }

    @Parameter
    public String name;

    @Test
    public void aTickStoodStillAtTheStartIsWonBack() {
        winsBack(1);
    }

    @Test
    public void severalTicksStoodStillAreWonBackAtOnce() {
        winsBack(4);
    }

    private void winsBack(int still) {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        FastPlayer[] states = states(course, task, still);
        AABB pad = task.goal.region();
        HopTail line = HopTail.of(new HopScenes(), task.world, states, HopGoal.stand(pad.min.x, pad.max.x, pad.min.z, pad.max.z, pad.min.y), () -> false);
        assertTrue("the route is not rebuilt, stuck at " + line.stuck(), line.works());
        HopNear near = new HopNear(new HopScenes(), task.world, line, states);
        long end = System.nanoTime() + MOST_NANOS;
        BooleanSupplier over = () -> System.nanoTime() > end;
        int[] ticks = {0};
        HopSearch.Keys taken = (keys, yaws) -> {
            assertEquals("the route does not replay", keys.length, course.landsAt(keys, yaws));
            ticks[0] = keys.length;
            return true;
        };
        while (!near.isWon() && !over.getAsBoolean() && near.next(over, taken)) {
        }
        int most = course.keys.length + still / 2;
        assertTrue("won " + ticks[0] + " of " + most, ticks[0] > 0 && ticks[0] <= most);
    }

    private static FastPlayer[] states(RouteCourseFile course, RouteEngine.Task task, int still) {
        FastPlayer[] out = new FastPlayer[course.keys.length + still + 1];
        Movement189 movement = Movement189.on(task.world);
        FastPlayer player = task.origin();
        player.follows = false;
        out[0] = player.copy();
        for (int i = 1; i < out.length; i++) {
            player.yaw = i <= still ? player.yaw : course.yaws[i - still - 1];
            movement.tick(player, i <= still ? 0 : course.keys[i - still - 1]);
            out[i] = player.copy();
        }
        return out;
    }
}
