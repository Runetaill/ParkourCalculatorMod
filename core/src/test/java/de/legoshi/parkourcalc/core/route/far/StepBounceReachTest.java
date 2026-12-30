package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepBounceReachTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final double TOP = 1.0;
    private static final double HIGH_TOP = 10.0;
    private static final double INTO_THE_WATER = 0.84;
    private static final double TOO_WEAK = 0.45;
    private static final double WEAKEST = 0.45;
    private static final double STRONGEST = 1.2;
    private static final double GRADE = 0.01;

    @Test
    public void aPlannedBounceIsNeverOneThatIsRefusedAsTooFar() {
        int planned = 0;
        for (int gap = 4; gap <= 8; gap++) {
            StepBoard board = board(gap);
            StepLand.Node slime = board.map.nodes.stream().filter(StepBounces::springs).findFirst().get();
            StepBounces bounces = new StepBounces(board.steps, board.map.pace);
            for (double vy = WEAKEST; vy < STRONGEST; vy += GRADE) {
                StepMap.Step next = bounces.way(slime, vy).next;
                if (next != null) {
                    planned++;
                    assertFalse("a gap of " + gap + " blocks with " + vy + " up", StepGoals.tooFar(next, vy, board.map.pace));
                }
            }
        }
        assertTrue(planned > 0);
    }

    @Test
    public void aBounceIntoWaterIsPlannedFromTheStrengthThatReachesTheWater() {
        FastWorld world = new FastWorld(-20, -10, -20, 40, 30, 20);
        world.set(0, 5, 0, STONE);
        world.set(3, 0, 0, SLIME);
        for (int y = 6; y < 10; y++) {
            world.set(5, y, 0, WATER);
        }
        world.set(6, 9, 0, STONE);
        StepBoard board = board(world, 6.0, 6, HIGH_TOP);
        StepLand.Node slime = board.map.nodes.stream().filter(StepBounces::springs).findFirst().get();
        StepBounces bounces = new StepBounces(board.steps, board.map.pace);
        StepMap.Step next = bounces.way(slime, INTO_THE_WATER).next;
        assertNotNull(next);
        assertTrue(next.swims);
        assertNull(bounces.way(slime, TOO_WEAK).next);
    }

    private static StepBoard board(int gap) {
        FastWorld world = new FastWorld(-20, -10, -20, 40, 30, 20);
        world.set(0, 14, 0, STONE);
        world.set(3, 0, 0, SLIME);
        int x = 4 + gap;
        world.set(x, 0, 0, STONE);
        return board(world, 15.0, x, TOP);
    }

    private static StepBoard board(FastWorld world, double from, int x, double top) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, from, 0.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, top)), top);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        return new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
    }
}
