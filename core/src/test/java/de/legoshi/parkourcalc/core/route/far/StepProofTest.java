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
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepProofTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    @Test(timeout = 60000)
    public void aJumpThatIsProvenImpossibleCostsMoreThanTheWayAroundIt() {
        StepBoard board = board();
        StepMap.Step near = step(board, 3, 6);
        StepMap.Step far = step(board, 3, 11);
        assertFalse(board.proof.neverLands(near));
        assertTrue(board.proof.neverLands(far));
        double cost = near.cost();
        board.proof.rules(near);
        board.proof.rules(far);
        assertFalse(near.never());
        assertEquals(cost, near.cost(), 0.0);
        assertTrue(far.never());
        assertTrue(far.cost() > StepScout.LOST);
    }

    @Test(timeout = 60000)
    public void aProvenJumpStaysOutWhenTheStepsAreMadeAnew() {
        StepBoard board = board();
        board.proof.rules(step(board, 3, 11));
        board.steps = new StepMap(board.map, board.task.goal.region(), board.steps);
        assertTrue(step(board, 3, 11).never());
        assertFalse(step(board, 3, 6).never());
    }

    @Test(timeout = 60000)
    public void aProofThatTheEndOfTheSearchCutsOffIsAskedAgainInTheNextOne() {
        boolean[] over = {false};
        StepBoard board = board(() -> over[0]);
        StepMap.Step far = step(board, 3, 11);
        over[0] = true;
        assertFalse(board.proof.neverLands(far));
        StepBoard next = board(() -> false);
        assertTrue(next.proof.neverLands(step(next, 3, 11)));
    }

    @Test(timeout = 60000)
    public void theQuickCheckOfAJumpEndsWithTheSearchToo() {
        StepBoard board = board();
        StepMap.Step far = step(board, 3, 11);
        assertFalse(board.map.soaks.never(far.from, far.to, board.map.nodes, () -> true));
        assertTrue(board.map.soaks.never(far.from, far.to, board.map.nodes, () -> false));
    }

    private static StepMap.Step step(StepBoard board, int from, int to) {
        return board.step(top(board, from), top(board, to));
    }

    private static StepLand.Node top(StepBoard board, int x) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.region[0] <= x + 0.5 && node.region[1] >= x + 0.5).findFirst().get();
    }

    private static StepBoard board() {
        return board(() -> false);
    }

    private static StepBoard board(BooleanSupplier over) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        for (int x : new int[]{0, 3, 6, 9, 11}) {
            world.set(x, 9, 0, STONE);
        }
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 10.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 10.7, 12.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 10.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, over, Thread::new), (keys, yaws) -> false);
        board.map.joins(top(board, 3), top(board, 11), 14);
        board.map.joined(() -> false);
        board.steps = new StepMap(board.map, goal.region(), board.steps);
        return board;
    }
}
