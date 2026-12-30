package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepBoardIdleTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private static final class Presser implements StepPresser {
        @Override
        public Leg press(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, HopGoal goal, int most, Guide guide, int patience, BooleanSupplier stopped) {
            return null;
        }

        @Override
        public FastWorld[] opened(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most) {
            return worlds;
        }

        @Override
        public FastWorld[] around(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most) {
            return worlds;
        }

        @Override
        public RoutePresser.Pressed joined(FastPlayer start, FastWorld[] worlds, int[] keys, float[] yaws, List<Click> clicks, float pitch, boolean goesOn) {
            return null;
        }
    }

    @Test(timeout = 60000)
    public void aSearchWithButtonsSaysWhenNothingIsLeftToTry() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        world.set(0, 0, 0, STONE);
        world.set(0, 8, 8, STONE);
        FastPlayer stands = new FastPlayer();
        Movement189.on(world).reset(stands, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        stands.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 0.0, 1.0, true, true),
                Constraint.range(Constraint.Field.Z, 8.0, 9.0, true, true)), 9.0);
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        StepBoard[] made = new StepBoard[1];
        RouteEngine.Task task = new RouteEngine.Task(world, null, stands.following(), goal, 1, () -> 0, () -> made[0] != null && made[0].isIdle(), Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, doors, StepCrew.ALONE, () -> false);
        StepBoard board = new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, 1);
        board.presses = new StepPresses(board, new Presser(), 0.0F, false, route -> true);

        made[0] = board;

        assertFalse(board.isIdle());
        RouteSteps.runs(board, () -> false);

        assertTrue(board.isIdle());
    }
}
