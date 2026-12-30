package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepOddsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final double UP = 3.0;

    @Test
    public void aWayThroughFloatingWaterIsFarLessLikelyThanAJump() {
        StepMap.Step jump = over(false, 1.0);
        assertFalse(jump.swims);
        assertTrue(StepOdds.lands(jump) > 0.6);
        StepMap.Step through = over(true, UP);
        assertTrue(through.swims);
        assertTrue(StepOdds.lands(through) < 0.2);
        assertTrue(StepOdds.price(through) > StepOdds.price(jump) + 200.0);
    }

    @Test
    public void aFarWayThroughFloatingWaterCostsMoreThanAnyJump() {
        StepMap.Step far = steps(true, UP, 7).stream().filter(step -> step.swims && step.to.x > 6.0).findFirst().get();
        assertTrue(StepOdds.price(far) > 600.0);
    }

    private static StepMap.Step over(boolean wet, double height) {
        return steps(wet, height, 4).stream().filter(step -> step.to.stands() && step.to.x > 3.0 && step.to.height == height).findFirst()
                .orElseThrow(() -> new AssertionError("no step to " + height));
    }

    private static List<StepMap.Step> steps(boolean wet, double height, int away) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        world.set(0, 0, 0, STONE);
        for (int y = 1; y < 4 && wet; y++) {
            world.set(2, y, 0, WATER);
            world.set(away, y, 0, WATER);
        }
        world.set(away, (int) height - 1, 0, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, away - 0.3, away + 1.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), height);
        StepLand map = new StepLand(world, null, start, goal.region(), () -> false);
        return new StepMap(map, goal.region()).known(map.start);
    }
}
