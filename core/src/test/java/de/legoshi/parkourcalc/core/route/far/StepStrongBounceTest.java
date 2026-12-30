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

public class StepStrongBounceTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double HIGH_TOP = 4.0;
    private static final double GOAL_TOP = 1.0;
    private static final double WEAK = 0.4;
    private static final double STRONG = 1.1;

    private StepBoard board;
    private StepLand.Node slime;
    private StepMap.Step up;

    @Before
    public void aSlimeWithTheGoalBesideItAndAHighBlock() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        world.set(0, 14, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(5, 0, 0, STONE);
        world.set(3, 3, 3, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 15.0, 0.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 6.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, GOAL_TOP)), GOAL_TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        board = new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        slime = board.map.nodes.stream().filter(StepBounces::springs).findFirst().get();
        up = board.steps.known(slime).stream().filter(step -> step.to.height == HIGH_TOP).findFirst().get();
    }

    @Test
    public void aStrongerBounceIsKeptBecauseTheWeakOneCanNotReachTheHighBlock() {
        assertFalse(up.carried(WEAK));
        assertTrue(up.carried(STRONG));
        assertTrue(board.bouncesFurther(bouncing(STRONG), bouncing(WEAK)));
    }

    @Test
    public void aBounceThatReachesNothingMoreIsNotKept() {
        assertFalse(board.bouncesFurther(bouncing(WEAK + StepMap.STRONGER / 2.0), bouncing(WEAK)));
    }

    private StepArrival bouncing(double speed) {
        FastPlayer player = new FastPlayer();
        player.posX = 3.5;
        player.posY = GOAL_TOP;
        player.posZ = 0.5;
        player.motionY = speed;
        return new StepArrival(board.start, slime, player, new int[10], new float[10]);
    }
}
