package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteCourseFile;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.Parameterized;
import org.junit.runners.Parameterized.Parameter;
import org.junit.runners.Parameterized.Parameters;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(Parameterized.class)
public class HopRestTest {

    private static final double HELD = 0.01;
    private static final float OFF = 4.0F;

    @Parameters(name = "{0}")
    public static List<String> courses() {
        return Arrays.asList("fence-tops", "ice-run", "long-mix", "quick-hops");
    }

    @Parameter
    public String name;

    @Test
    public void rowsThatLandBesideTheOldOnesAreBroughtBackOntoThem() {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        FastPlayer[] old = play(task, course.keys, course.yaws, course.keys.length);
        int landing = landing(old);
        FastPlayer[] played = turned(task, course, landing);
        HopRest rest = new HopRest(new HopScenes(), task.world, old, landing, null);
        int from = landing;
        int[] back = {0};
        assertTrue(rest.joins(played, () -> false, (keys, yaws, rejoined) -> {
            FastPlayer end = play(task, keys, yaws, keys.length)[keys.length];
            FastPlayer then = old[from + rejoined];
            assertEquals(from + rejoined, keys.length);
            assertEquals(then.posX, end.posX, HELD);
            assertEquals(then.posY, end.posY, 0.0);
            assertEquals(then.posZ, end.posZ, HELD);
            assertEquals(then.motionX, end.motionX, HELD);
            assertEquals(then.motionZ, end.motionZ, HELD);
            back[0] = rejoined;
            return true;
        }));
        assertTrue(back[0] > 0);
    }

    @Test
    public void rowsUpToTheEndOnlyHaveToReachTheGoal() {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        FastPlayer[] old = play(task, course.keys, course.yaws, course.keys.length);
        int landing = landing(old);
        HopRest rest = new HopRest(new HopScenes(), task.world, old, landing, task.goal);
        int[] rows = {0};
        assertTrue(rest.joins(turned(task, course, landing), () -> false, (keys, yaws, rejoined) -> {
            rows[0] = keys.length;
            return GoalReach.of(task.goal).reached(play(task, keys, yaws, keys.length)[keys.length]);
        }));
        assertEquals(course.keys.length, rows[0]);
    }

    private static int landing(FastPlayer[] old) {
        int landing = 2;
        while (!old[landing].onGround || old[landing - 1].onGround) {
            landing++;
        }
        return landing;
    }

    private static FastPlayer[] turned(RouteEngine.Task task, RouteCourseFile course, int landing) {
        float[] yaws = course.yaws.clone();
        yaws[landing - 1] += OFF;
        return play(task, course.keys, yaws, landing);
    }

    private static FastPlayer[] play(RouteEngine.Task task, int[] keys, float[] yaws, int ticks) {
        FastPlayer[] out = new FastPlayer[ticks + 1];
        Movement189 movement = Movement189.on(task.world);
        FastPlayer player = task.origin();
        player.follows = false;
        out[0] = player.copy();
        for (int i = 0; i < ticks; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
            out[i + 1] = player.copy();
        }
        return out;
    }
}
