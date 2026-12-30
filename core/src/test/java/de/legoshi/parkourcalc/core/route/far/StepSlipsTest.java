package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepSlipsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final double GOAL_TOP = 6.0;

    private final FastWorld world = new FastWorld(-60, -10, -20, 20, 20, 20);
    private StepBoard board;
    private StepLand.Node rung;

    @Before
    public void aLadderBetweenTheStartAndTheGoal() {
        for (int x = -39; x <= -2; x += 4) {
            world.set(x, 1, 0, STONE);
        }
        world.set(-2, 1, 0, STONE);
        for (int y = 2; y < 6; y++) {
            world.set(1, y, 0, STONE);
            world.set(0, y, 0, LADDER);
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -38.5, 2.0, 0.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 0.7, 2.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, GOAL_TOP)), GOAL_TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        board = new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        rung = board.map.nodes.stream().filter(node -> node.hangs() && node.height == 3.0).findFirst().get();
        board.scout.next();
    }

    @Test
    public void searchDoesNotGoOnFromALadderThePlayerSlipsOff() {
        StepArrival slips = arrives(10, 0.061, -0.45, -0.108);
        assertTrue(board.takes(slips));
        assertTrue(slips.slips);
        assertNotSame(slips, board.front());
    }

    @Test
    public void aLaterLandingThatHoldsIsTakenBesideOneThatSlips() {
        StepArrival slips = arrives(10, 0.061, -0.45, -0.108);
        assertTrue(board.takes(slips));
        StepArrival held = arrives(14, 0.5, -0.0784, 0.0);
        board.offers(held);
        assertFalse(held.slips);
        assertTrue(board.there(rung).contains(held));
        assertSame(held, board.front());
    }

    private StepArrival arrives(int ticks, double x, double motionY, double motionX) {
        FastPlayer p = new FastPlayer();
        Movement189.on(world).reset(p, x, 3.055, 0.5, motionX, motionY, 0.0, 0.0F);
        StepArrival out = new StepArrival(board.start, rung, p, new int[ticks], new float[ticks]);
        out.laid = true;
        return out;
    }
}
