package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepWallKickTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);

    @Test
    public void aKickOffAWallDoesNotReachABlockOnTheOtherSideOfThePool() {
        assertFalse(leavesTo(0, 2));
    }

    @Test
    public void aKickOffAWallReachesABlockAlongTheWall() {
        assertTrue(leavesTo(2, 0));
    }

    private static boolean leavesTo(int x, int z) {
        FastWorld world = new FastWorld(-12, -10, -12, 14, 16, 14);
        world.set(0, 3, 0, WATER);
        for (int y = 0; y <= 6; y++) {
            for (int side = -4; side <= 4; side++) {
                world.set(side, y, -1, STONE);
            }
        }
        world.set(x, 3, z, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 2.9, 0.0, 0.0, 0.0, 0.0, 0.0F);
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true), Constraint.range(Constraint.Field.Z, z - 0.3, z + 1.3, true, true)), 4.0);
        StepLand map = new StepLand(world, null, start, goal.region(), () -> false);
        return map.nodes.stream().filter(StepLand.Node::swims).flatMap(pool -> pool.hops.keySet().stream()).anyMatch(to -> to.stands() && to.height == 4.0);
    }
}
