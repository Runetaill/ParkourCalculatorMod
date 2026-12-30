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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(Parameterized.class)
public class HopTightTest {

    private static final double FARTHEST = 3.0;
    private static final double ROOM = 1.0e-6;
    private static final double LEAST = 2.0e-7;
    private static final double MOST = 1.0e-5;

    @Parameters(name = "{0} {1}")
    public static List<Object[]> courses() {
        return Arrays.asList(new Object[][]{{"slime-bounce", 3}, {"wall-then-jump", 1}, {"neo-wall", 2}, {"neo-wall", 3}});
    }

    @Parameter
    public String name;

    @Parameter(1)
    public int side;

    private FastPlayer start;
    private HopNode end;
    private double[] box;
    private double top;

    @Test
    public void aLineWithHardlyAnyRoomLands() {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        start = task.origin();
        start.follows = false;
        FastPlayer[] states = ModelReplay.states(new FastWorld[]{task.world}, 0, start, course.keys, course.yaws);
        AABB pad = task.goal.region();
        top = pad.min.y;
        HopTail line = HopTail.of(new HopScenes(), task.world, states, HopGoal.stand(pad.min.x, pad.max.x, pad.min.z, pad.max.z, top), () -> false);
        assertTrue("the route is not rebuilt, stuck at " + line.stuck(), line.works());
        end = line.end();
        box = HopRects.hull(end.into);
        double fits = 0.0;
        double fails = FARTHEST;
        for (int i = 0; i < 60; i++) {
            double middle = (fits + fails) / 2.0;
            if (room(middle) > 0.0) {
                fits = middle;
            } else {
                fails = middle;
            }
        }
        double room = room(fits - ROOM);
        assertTrue("room " + room, room > LEAST && room < MOST);
        HopGoal goal = goal(fits - ROOM);
        int[] landed = {0};
        new HopPath(start, goal, () -> false).opens(end, (keys, yaws, at) -> {
            FastPlayer[] own = ModelReplay.states(new FastWorld[]{task.world}, 0, start, keys, yaws);
            assertTrue("the landing does not replay", goal.reached(own[keys.length], task.world));
            landed[0] = keys.length;
        });
        assertEquals("room " + room, course.keys.length, landed[0]);
    }

    private double room(double by) {
        HopGoal goal = goal(by);
        if (goal.box[0] >= goal.box[1] || goal.box[2] >= goal.box[3]) {
            return -1.0;
        }
        HopPath.Closest out = new HopPath(start, goal, () -> false).closest(end, 0.0, 0.7, 40L);
        return out == null ? -1.0 : -out.miss;
    }

    private HopGoal goal(double by) {
        double[] own = box.clone();
        own[side] += side % 2 == 0 ? by : -by;
        end.into = new double[][]{own};
        return HopGoal.stand(own[0], own[1], own[2], own[3], top);
    }
}
