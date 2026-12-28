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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepLeapsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long LIMIT = 20_000_000_000L;
    private static final long NANOS = 30_000_000L;

    @Test
    public void aJumpTooFarFromStandingLandsWithAHopOnItsOwnBlockFirst() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        world.set(0, 0, 0, STONE);
        world.set(3, 1, 4, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, 0.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 2.7, 4.3, true, true),
                Constraint.range(Constraint.Field.Z, 3.7, 5.3, true, true)), 2.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        StepBoard board = new StepBoard(task, (keys, yaws) -> false, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        StepMap.Step step = board.steps.known(board.start.node).get(0);
        List<StepArrival> landings = new ArrayList<StepArrival>();
        long end = System.nanoTime() + LIMIT;
        while (landings.isEmpty() && System.nanoTime() < end) {
            landings = board.leaps.solves(board.start, step, Double.NEGATIVE_INFINITY, NANOS);
        }
        assertFalse(landings.isEmpty());
        StepArrival landing = landings.get(0);
        FastPlayer last = new StepWorlds(task).plays(board.start, landing.keys, landing.yaws);
        assertTrue(last.onGround);
        assertEquals(2.0, last.posY, 0.0);
        assertEquals(landing.player.posX, last.posX, 0.0);
        assertEquals(landing.player.posZ, last.posZ, 0.0);
    }
}
