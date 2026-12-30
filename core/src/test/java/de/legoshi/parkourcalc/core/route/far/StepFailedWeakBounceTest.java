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
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepFailedWeakBounceTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int GOAL_X = 60;
    private static final double TOP = 1.0;
    private static final double HIGH_TOP = 4.0;
    private static final double WEAK = 0.8;
    private static final double TOO_WEAK = 0.6;
    private static final double FAILED = 10_000.0;

    private StepBoard board;
    private StepMap.Step onSlime;
    private List<StepMap.Step> low;

    @Before
    public void aSlimeWithALowWayAndAHighWayToTheGoal() {
        FastWorld world = new FastWorld(-20, -10, -20, 80, 30, 20);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 0, 0, STONE);
        world.set(3, 3, 3, STONE);
        for (int x = 9; x <= GOAL_X; x += 3) {
            world.set(x, 0, 2, STONE);
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 10.0, 0.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, GOAL_X - 0.3, GOAL_X + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, 1.7, 3.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, TOP)), TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        board = new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        StepLand.Node slime = board.map.nodes.stream().filter(StepBounces::springs).findFirst().get();
        onSlime = board.steps.known(board.start.node).stream().filter(step -> step.to == slime).findFirst().get();
        low = board.steps.known(slime).stream().filter(step -> step.to != slime && step.to.height < HIGH_TOP).collect(Collectors.toList());
        assertTrue(board.steps.known(slime).stream().anyMatch(step -> step.to.height == HIGH_TOP));
        board.scout.next();
    }

    @Test
    public void aWeakBounceIsEnoughWhileTheLowWayIsOpen() {
        assertTrue(board.leastBounce(onSlime) < WEAK);
    }

    @Test
    public void onlyAStrongBounceIsEnoughOnceTheLowWayFailed() {
        low.forEach(step -> step.doubts(FAILED, WEAK));
        board.scout.learns();
        board.scout.next();
        assertTrue(board.leastBounce(onSlime) > WEAK);
    }

    @Test
    public void aSlimeThatEveryFallReachesTooWeaklyPromisesOnlyThatBounce() {
        StepScout.Look look = board.scout.look(onSlime);
        look.lands.add(bouncing(TOO_WEAK));
        onSlime.lands(1);
        assertEquals(onSlime.bounce, onSlime.springs(), 0.0);
        for (int miss = 0; miss < 3; miss++) {
            assertTrue(board.scout.staysWeak(onSlime, look));
        }
        assertEquals(TOO_WEAK, onSlime.springs(), 0.0);
        look.lands.add(bouncing(onSlime.bounce));
        board.scout.strengthens(onSlime, look);
        assertEquals(onSlime.bounce, onSlime.springs(), 0.0);
        assertFalse(board.scout.staysWeak(onSlime, look));
    }

    private StepArrival bouncing(double speed) {
        FastPlayer p = board.start.player.copy();
        p.motionY = speed;
        return new StepArrival(board.start, onSlime.to, p, new int[1], new float[1]);
    }
}
