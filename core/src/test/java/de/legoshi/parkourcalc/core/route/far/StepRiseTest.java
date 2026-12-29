package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepRiseTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private static boolean rises(MovementRules rules, double part) {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20).play(rules);
        for (int x = -3; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(2, 2, 0, BlockKind.of("minecraft:snow_layer", 2, 0.6F, new double[]{0, 0, 0, 1, part, 1}));
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, -2.5, 1.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(1.7, 2.0 + part, -0.3), new Vec3dCore(3.3, 2.0 + part, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        return land.nodes.stream().anyMatch(node -> node.hops.keySet().stream().anyMatch(to -> to.stands() && to.height == 2.0 + part));
    }

    @Test
    public void aJumpWithTheOldSpeedCutDoesNotRiseAFullBlockAndAQuarter() {
        assertFalse(rises(MovementRules.V1_8_9, 0.25));
        assertTrue(rises(MovementRules.V1_8_9, 0.1875));
    }

    @Test
    public void aJumpWithTheLaterSpeedCutDoes() {
        assertTrue(rises(MovementRules.V1_12_2, 0.25));
    }
}
