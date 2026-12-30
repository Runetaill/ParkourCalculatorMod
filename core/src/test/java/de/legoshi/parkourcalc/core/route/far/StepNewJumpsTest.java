package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class StepNewJumpsTest {

    private static final long LONG = 5_000_000_000L;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-40, -10, -40, 40, 40, 40);

    @Test(timeout = 60000)
    public void aJumpThatLandsIsGivenWithItsKeysAndAskedOnlyOnce() {
        StepBoard board = board();
        StepArrival from = board.start;
        StepMap.Step step = step(board, 5.5);
        assertTrue(board.direct.isOpen(from, step));
        StepArrival landing = board.direct.lands(from, step, LONG);
        assertNotNull(landing);
        assertTrue(landing.keys.length > 5);
        assertEquals(5.5, landing.player.posX, 0.81);
        assertFalse(board.direct.isOpen(from, step));
        assertFalse(board.direct.refuses(from, step, 0));
    }

    @Test(timeout = 60000)
    public void aJumpNobodyTriedIsAskedAFewTimesAndThenLeftAlone() {
        StepBoard board = board();
        StepMap.Step step = step(board, 5.5);
        for (int round = 0; round < 2; round++) {
            assertTrue(board.direct.isOpen(board.start, step));
            assertEquals(round, board.direct.fanned(board.start, step));
        }
        assertFalse(board.direct.isOpen(board.start, step));
    }

    @Test(timeout = 60000)
    public void theFirstQuestionLandsAnEasyJumpWithoutListingAllWaysToFlyIt() {
        StepBoard board = board();
        StepArrival from = board.start;
        StepMap.Step step = step(board, 5.5);
        StepArrival landing = board.direct.fans(from, step, board.direct.fanned(from, step));
        assertNotNull(landing);
        assertEquals(5.5, landing.player.posX, 0.81);
        assertTrue(board.direct.isOpen(from, step));
    }

    private StepMap.Step step(StepBoard board, double x) {
        return board.steps.from(board.map.start).stream().filter(step -> step.to.stands() && Math.abs(step.to.x - x) < 0.6 && !step.beside).findFirst().get();
    }

    private StepBoard board() {
        for (int x = -2; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(5, 0, 0, STONE);
        world.set(8, 0, 0, STONE);
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 7.7, 9.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, player, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
    }
}
