package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepRushedTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private static StepMap.Step over(int blocks, int down) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        for (int x = -2; x <= 0; x++) {
            world.set(x, down, 0, STONE);
        }
        world.set(1 + blocks, 0, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, down + 1.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(blocks + 0.7, 1.0, -0.3), new Vec3dCore(blocks + 2.3, 1.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        return new StepMap(land, goal).from(land.start).stream().filter(step -> step.to.aim || step.to.height == 1.0).findFirst().get();
    }

    @Test
    public void aLongJumpWithALittleFallCountsAsRushed() {
        assertTrue(over(9, 10).rushed);
    }

    @Test
    public void theSameJumpWithMoreFallDoesNot() {
        assertFalse(over(9, 16).rushed);
        assertFalse(over(3, 0).rushed);
    }
}
