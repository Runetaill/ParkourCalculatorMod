package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Path;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteStretchesTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int TICKS = RouteStretches.LONG + 60;

    @Test
    public void aLongShakyWayIsCalmedInStretchesThatFitTogether() {
        FastWorld world = new FastWorld(-10, -5, -10, 10, 10, 130);
        for (int x = -10; x < 10; x++) {
            for (int z = -10; z < 130; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        FastPlayer from = new FastPlayer();
        new Movement189(world).setPosition(from, 0.5, 1.0, 0.5);
        from.motionY = -0.0784000015258789;
        from.onGround = true;
        int[] keys = new int[TICKS];
        float[] yaws = new float[TICKS];
        Arrays.fill(keys, FastMovement.W | FastMovement.SPRINT);
        for (int t = 0; t < TICKS; t++) {
            yaws[t] = t % 4 < 2 ? 25.0F : -25.0F;
        }
        FastWorld[] worlds = {world};
        RouteSpot goal = new RouteSpot(ModelReplay.states(worlds, 0, from, keys, yaws)[TICKS]);
        long ends = System.nanoTime() + 60_000_000_000L;
        double[] least = {Double.MAX_VALUE};
        double[] enough = {0.0};
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 2, () -> TICKS, () -> least[0] < enough[0] || System.nanoTime() > ends, Thread::new);
        Path path = new Path(keys, yaws, 0.0F, 0, null);
        enough[0] = 0.5 * RouteCalmed.worth(task, path);
        new RouteCalmed().calm(task, path, false, (nextKeys, nextYaws) -> {
            assertEquals(TICKS, nextKeys.length);
            assertTrue(GoalReach.of(goal).reached(ModelReplay.states(worlds, 0, from, nextKeys, nextYaws)[TICKS]));
            least[0] = Math.min(least[0], RouteCalmed.worth(task, path.with(nextKeys, nextYaws)));
            return true;
        });
        assertTrue(least[0] < enough[0]);
    }
}
