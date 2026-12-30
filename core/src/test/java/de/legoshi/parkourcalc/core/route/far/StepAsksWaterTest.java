package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNull;

public class StepAsksWaterTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);

    @Test
    public void aJumpIntoWaterIsAskedAndRefusedBehindAWall() {
        FastPlayer start = new FastPlayer();
        FastWorld open = world(false);
        Movement189.on(open).setPosition(start, -2.5, 1.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(2.0, 1.0, 0.0), new Vec3dCore(3.0, 2.0, 1.0));
        StepLand land = new StepLand(open, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepLand.Node pool = land.pool(new int[]{2, 1, 0});
        StepMap.Step step = land.nodes.stream().filter(StepLand.Node::stands).flatMap(node -> map.from(node).stream())
                .filter(one -> one.to == pool || one.to == pool.dip).findFirst().get();
        StepAsks asks = new StepAsks(open, start, () -> false);
        List<StepMap.Step> run = asks.next(Collections.singletonList(step));
        assertEquals(Collections.singletonList(step), run);
        assertNull(asks.next(Collections.singletonList(step)));
        StepAsks.Answer glance = asks.lands(run);
        assertEquals(StepAsks.Answer.YES, glance == StepAsks.Answer.MAYBE ? asks.lands(run) : glance);
        assertNotEquals(StepAsks.Answer.YES, new StepAsks(world(true), start, () -> false).lands(run));
    }

    private static FastWorld world(boolean walled) {
        FastWorld world = new FastWorld(-20, -20, -20, 20, 20, 20);
        for (int x = -4; x <= 0; x++) {
            for (int z = -2; z <= 2; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        world.set(2, 1, 0, WATER);
        for (int y = -10; walled && y < 10; y++) {
            for (int z = -10; z <= 10; z++) {
                world.set(1, y, z, STONE);
            }
        }
        return world;
    }
}
