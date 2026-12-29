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
import static org.junit.Assert.assertTrue;

public class StepRefusesTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double GOAL_TOP = 3.0;
    private static final double WEAK = 0.6;
    private static final double MIDDLE = 0.8;
    private static final double STRONG = 1.0;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
    private StepMap.Step up;

    @Before
    public void aBlockUnderALowRoofBesideASlime() {
        world.set(0, 14, 0, STONE);
        world.set(3, 0, 0, SLIME);
        for (int x = 5; x <= 8; x++) {
            for (int z = -3; z <= 3; z++) {
                world.set(x, 5, z, STONE);
            }
        }
        world.set(6, 2, 0, STONE);
    }

    private StepBoard board() {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 15.0, 0.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 5.7, 7.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, GOAL_TOP)), GOAL_TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        StepBoard board = new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        up = board.map.nodes.stream().filter(StepBounces::springs).flatMap(slime -> board.steps.known(slime).stream()).filter(step -> step.to.height == GOAL_TOP).findFirst().get();
        return board;
    }

    @Test
    public void onlyTheBounceThatHitsTheRoofIsRefused() {
        StepBoard board = board();
        assertTrue(up.carried(MIDDLE));
        assertTrue(board.leaps.refuses(board.start, up, MIDDLE));
        assertFalse(up.carried(MIDDLE));
        assertFalse(board.leaps.refuses(board.start, up, WEAK));
        assertTrue(up.carried(WEAK));
        assertFalse(board.leaps.refuses(board.start, up, STRONG));
        assertTrue(up.carried(STRONG));
    }

    @Test
    public void aLargerMapKeepsWhatWasRefused() {
        StepBoard old = board();
        assertTrue(old.leaps.refuses(old.start, up, MIDDLE));
        StepBoard next = board();
        next.takesOver(old);
        assertFalse(up.carried(MIDDLE));
        assertTrue(up.carried(STRONG));
    }
}
