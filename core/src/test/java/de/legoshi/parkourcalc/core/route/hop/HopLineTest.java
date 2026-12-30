package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

@RunWith(Parameterized.class)
public class HopLineTest {

    private static final int MOST_TRIES = 200;

    @Parameters(name = "{0}")
    public static List<String> courses() {
        return Arrays.asList("fence-tops", "long-mix", "quick-hops", "stair-run-up");
    }

    @Parameter
    public String name;

    @Test
    public void aRouteLandsAgainFromItsStartAndOneTickLater() {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        HopLine line = HopLine.of(task.world, states(course, task), goal(task), null, () -> false);
        assertNotNull("the route is not rebuilt", line);
        assertEquals(course.keys.length, line.ticks());
        lands(course, task, line, line.ticks());
        lands(course, task, line, line.ticks() + 1);
    }

    @Test
    public void aTickWithoutChangesKeepsItsPlace() {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        HopLine line = HopLine.of(task.world, states(course, task), goal(task), null, () -> false);
        int[] runs = line.lands(task.origin(), goal(task), line.ticks(), 1, () -> false, (keys, yaws, end) -> true);
        assertNotNull(runs);
        assertEquals(line.parts(), runs.length);
        int[] same = {line.shifted(0, runs), line.shifted(line.ticks(), runs)};
        assertArrayEquals(new int[]{0, line.ticks()}, same);
    }

    @Test
    public void aSingleStateIsNoLine() {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        assertNull(HopLine.missing(new HopScenes(), task.world, new FastPlayer[]{task.origin()}, goal(task), false, () -> false));
    }

    private static void lands(RouteCourseFile course, RouteEngine.Task task, HopLine line, int ticks) {
        int[][] taken = {null};
        assertNotNull("no way with " + ticks + " ticks", line.lands(task.origin(), goal(task), ticks, MOST_TRIES, () -> false, (keys, yaws, end) -> {
            taken[0] = keys;
            assertEquals("the way does not replay", keys.length, course.landsAt(keys, yaws));
            return true;
        }));
    }

    private static HopGoal goal(RouteEngine.Task task) {
        AABB pad = task.goal.region();
        return HopGoal.stand(pad.min.x, pad.max.x, pad.min.z, pad.max.z, pad.min.y);
    }

    private static FastPlayer[] states(RouteCourseFile course, RouteEngine.Task task) {
        return ModelReplay.states(new FastWorld[]{task.world}, 0, task.origin(), course.keys, course.yaws);
    }
}
