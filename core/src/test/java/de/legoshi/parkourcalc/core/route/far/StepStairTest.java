package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepStairTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind FENCE = BlockKind.of("minecraft:nether_brick_fence", 0, 0.6F, new double[]{0.375, 0, 0, 0.625, 1.5, 0.625});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final long TRY_NANOS = 300_000_000L;
    private static final int TRIES = 30;

    @Test
    public void aJumpThatNeedsARunningJumpUpAHalfStepIsSolvedFromTheLowerStep() {
        FastWorld world = new FastWorld(-40, -20, -40, 40, 40, 40);
        world.set(0, 0, 1, FENCE);
        world.set(0, 1, 0, STONE);
        world.set(-5, 2, -1, SLAB);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.5, 1.4, 0.0, -0.0784000015258789, 0.0, 90.0F);
        start.onGround = true;
        start.following();
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -5.3, -3.7, true, true), Constraint.range(Constraint.Field.Z, -1.3, 0.3, true, true)), 2.5);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
        StepLand.Node lower = standing(board, 1.5);
        StepLand.Node block = standing(board, 2.0);
        StepMap.Step stair = board.steps.from(lower).stream().filter(step -> step.to == block).findFirst().get();
        StepMap.Step jump = board.steps.from(block).stream().filter(step -> step.to.height == 2.5).findFirst().get();
        assertTrue(StepLeaps.stair(stair, jump));
        List<StepArrival> landings = new ArrayList<StepArrival>();
        for (int i = 0; i < TRIES && landings.isEmpty(); i++) {
            landings = board.leaps.climbs(board.start, stair, jump, TRY_NANOS);
        }
        assertFalse(landings.isEmpty());
        StepArrival landing = landings.get(0);
        FastPlayer end = ModelReplay.states(new FastWorld[]{world}, 0, start.copy(), landing.keys, landing.yaws)[landing.keys.length];
        assertTrue(end.onGround);
        assertTrue(GoalReach.of(goal).reached(end));
    }

    private static StepLand.Node standing(StepBoard board, double height) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.height == height).findFirst().get();
    }
}
