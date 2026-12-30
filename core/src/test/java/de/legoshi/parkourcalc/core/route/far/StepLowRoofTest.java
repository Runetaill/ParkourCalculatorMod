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

public class StepLowRoofTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 5, 0.6F, new double[]{0, 0, 0, 0.125, 1, 1});

    @Test
    public void aLadderIsLeftFromAsHighAsALowRoofLets() {
        assertTrue(leaves(4.5));
    }

    @Test
    public void aRoofRightAboveTheRungKeepsThePlayerFromLeavingHigher() {
        assertFalse(leaves(4.0));
    }

    private static boolean leaves(double roof) {
        FastWorld world = new FastWorld(-10, -5, -10, 10, 10, 10);
        world.set(0, 0, 0, STONE);
        for (int y = 1; y < 3; y++) {
            world.set(-1, y, 0, STONE);
            world.set(0, y, 0, LADDER);
        }
        world.set(0, 4, 0, BlockKind.of("minecraft:stone_slab", 8, 0.6F, new double[]{0, roof - 4.0, 0, 1, 1, 1}));
        world.set(2, 1, 0, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, 0.0F);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(1.7, 2.0, -0.3), new Vec3dCore(3.3, 2.0, 1.3));
        StepLand map = new StepLand(world, null, start, goal, StepScope.FIRST, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        StepLand.Node rung = map.nodes.stream().filter(node -> node.hangs() && node.height == 2.0).findFirst().get();
        return rung.hops.values().stream().anyMatch(hop -> hop.to.stands() && hop.to.height == 2.0);
    }
}
