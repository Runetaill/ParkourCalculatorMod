package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RouteHopsBounceTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double HIGHER = 0.1;
    private static final long MOST_NANOS = 10_000_000_000L;

    @Test
    public void aGoalOnSlimeWaitsForTheBounceItAsksFor() {
        FastPlayer soonest = lands(Double.NEGATIVE_INFINITY);
        assertNotNull(soonest);
        FastPlayer higher = lands(soonest.motionY + HIGHER);
        assertNotNull(higher);
        assertTrue(higher.motionY >= soonest.motionY + HIGHER);
    }

    private static FastPlayer lands(double rises) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 40, 30);
        world.set(0, 2, 0, STONE);
        for (int x = -1; x <= 1; x++) {
            world.set(x, 0, 1, SLIME);
            world.set(x, 0, 2, SLIME);
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 3.0, 0.5);
        start.onGround = true;
        FastPlayer[] out = new FastPlayer[1];
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, new NearGoal(0.5, 1.0, 2.0, 1.0, rises), 1, () -> 0, () -> out[0] != null || System.nanoTime() > until, Thread::new);
        new RouteHops().search(task, (keys, yaws) -> {
            out[0] = out[0] == null ? ModelReplay.states(new FastWorld[]{world}, 0, start, keys, yaws)[keys.length] : out[0];
            return true;
        });
        return out[0];
    }
}
