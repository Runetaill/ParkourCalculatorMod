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

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(Parameterized.class)
public class HopTailTest {

    private static final List<String> OPEN = Arrays.asList("neo-push", "soul-start");
    private static final long MOST_NANOS = 10_000_000_000L;

    @Parameters(name = "{0}")
    public static List<String> courses() throws Exception {
        List<String> out = new ArrayList<String>();
        for (String file : new File(HopTailTest.class.getResource("/route").toURI()).list()) {
            out.add(file.replace(".json", ""));
        }
        out.removeAll(OPEN);
        out.sort(String::compareTo);
        return out;
    }

    @Parameter
    public String name;

    private static int sides(HopNode end, int most) {
        int out = 0;
        for (HopSides side = end.before.sides; side != null; side = side.before) {
            out += side.tick <= most ? 1 : 0;
        }
        return out;
    }

    @Test
    public void aKnownWayIsRebuiltAndLandsAgain() {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        FastPlayer[] states = new FastPlayer[course.keys.length + 1];
        Movement189 movement = Movement189.on(task.world);
        FastPlayer player = task.origin();
        player.follows = false;
        states[0] = player.copy();
        for (int i = 1; i < states.length; i++) {
            player.yaw = course.yaws[i - 1];
            movement.tick(player, course.keys[i - 1]);
            states[i] = player.copy();
        }
        AABB pad = task.goal.region();
        HopGoal goal = HopGoal.stand(pad.min.x, pad.max.x, pad.min.z, pad.max.z, pad.min.y);
        long end = System.nanoTime() + MOST_NANOS;
        BooleanSupplier over = () -> System.nanoTime() > end;
        HopTail line = HopTail.of(new HopScenes(), task.world, states, goal, over);
        assertTrue("the route is not rebuilt, stuck at " + line.stuck(), line.works());
        HopTail eased = line.eased(0.0);
        int half = course.keys.length / 2;
        assertEquals("sides of the walls are lost", sides(eased.end(), half), sides(eased.after(eased.end().line()[half], half), half));
        int[] ticks = {0};
        new HopPath(line.start, line.goal, over).opens(line.eased(0.0).end(), (keys, yaws, last) -> ticks[0] = course.landsAt(keys, yaws));
        assertTrue("lands at " + ticks[0], ticks[0] > 0 && ticks[0] <= course.keys.length);
    }
}
