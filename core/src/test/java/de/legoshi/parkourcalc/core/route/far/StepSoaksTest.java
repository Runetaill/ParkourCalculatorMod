package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

public class StepSoaksTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);

    @Test
    public void waterThatOnlyAPlayerWithSpeedReachesIsDearOnASmallFloor() {
        assertEquals(StepSoaks.NEEDS_SPEED, price(5, 5, 1, false, false), 0.0);
        assertEquals(0.0, price(5, 5, 12, false, false), 0.0);
    }

    @Test
    public void waterOnTopOfAWallHigherThanAnyJumpIsOutOfReach() {
        assertEquals(StepSoaks.OUT_OF_REACH, price(5, 5, 1, true, true), 0.0);
        assertEquals(StepSoaks.OUT_OF_REACH, price(5, 5, 12, false, true), 0.0);
    }

    @Test
    public void waterBehindOtherWaterCostsWhatTheFirstWaterCosts() {
        assertEquals(StepSoaks.NEEDS_SPEED, price(5, 6, 1, true, false), 0.0);
    }

    @Test
    public void waterCloseByCostsNothingMore() {
        assertEquals(0.0, price(3, 3, 1, false, true), 0.0);
    }

    private static double price(int x, int to, int length, boolean hasRunIn, boolean onAWall) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        for (int i = 0; i <= length; i++) {
            world.set(-i, 0, 0, STONE);
        }
        for (int i = 5; i < 15 && hasRunIn; i++) {
            world.set(-i, 0, 0, STONE);
        }
        for (int i = x; i <= to; i++) {
            world.set(i, 2, 0, onAWall ? STONE : BlockKind.EMPTY);
            world.set(i, 3, 0, WATER);
        }
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, to - 0.3, to + 1.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 3.0);
        StepLand map = new StepLand(world, null, start, goal.region(), () -> false);
        StepLand.Node pool = map.nodes.stream().filter(node -> (node.swims() || node.dips()) && (int) Math.floor(node.x) == to).findFirst().orElse(null);
        assertNotNull(pool);
        StepLand.Node from = map.nodes.stream().filter(node -> node.stands() && node.region[0] <= 0.5 && node.region[1] >= 0.5 && node.height == 1.0 && node.region[2] <= 0.5 && node.region[3] >= 0.5).findFirst().get();
        return map.soaks.price(from, pool, map.nodes);
    }
}
