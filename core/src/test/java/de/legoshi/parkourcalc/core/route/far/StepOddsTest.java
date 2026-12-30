package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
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

    @Test
    public void aWayThroughATrapdoorCostsTheJumpsFromItsButtonToo() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        for (int[] at : new int[][]{{-3, 4, 0}, {2, 4, 0}, {3, 0, 0}, {-3, 5, 2}}) {
            world.set(at[0], at[1], at[2], STONE);
        }
        for (int y = 1; y < 5; y++) {
            for (int[] at : new int[][]{{2, 0}, {4, 0}, {3, 1}, {3, -1}}) {
                world.set(at[0], y, at[1], STONE);
            }
        }
        world.set(3, 4, 0, BlockKind.of("minecraft:iron_trapdoor", 9, 0.6F, new double[]{0, 0.8125, 0, 1, 1, 1}));
        world.set(-3, 5, 1, BlockKind.of("minecraft:wooden_button", 4, 0.6F, new double[0]));
        ButtonHint hint = new ButtonHint(new BlockOverride(1, 30, 3, 4, 0, "minecraft:air", "minecraft:iron_trapdoor").withButton(new int[]{-3, 5, 1}), BlockKind.EMPTY);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, -2.5, 5.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 2.7, 4.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        StepLand land = new StepLand(world, null, start, goal.region(), StepScope.FIRST.wider().wider(), StepDoors.in(world, Collections.singletonList(hint)), StepCrew.ALONE, () -> false);
        StepMap map = new StepMap(land, goal.region());
        List<StepMap.Step> all = land.nodes.stream().flatMap(node -> map.known(node).stream()).collect(Collectors.toList());
        StepMap.Step press = all.stream().filter(step -> !step.legs.isEmpty() && step.from.x < 0.0 && step.to.height == 1.0).findFirst().get();
        double jumps = press.legs.stream().mapToDouble(StepMap.Step::risk).sum();
        assertTrue(jumps > 5.0);
        assertTrue(press.risk() + " under " + jumps, press.risk() >= jumps);
        assertEquals(press.risk(), press.opened().risk(), 1.0E-3);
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
