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

public class StepFloatsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final double GOAL_TOP = 7.0;

    private final FastWorld world = new FastWorld(-20, -30, -20, 60, 20, 20);
    private StepBoard board;
    private StepLand.Node pool;

    @Before
    public void hangingWaterBetweenTheStartAndTheGoal() {
        for (int x = 3; x <= 43; x += 4) {
            world.set(x, 3, -4, STONE);
        }
        world.set(0, 5, 0, WATER);
        world.set(0, 6, 0, WATER);
        world.set(0, 5, 1, STONE);
        world.set(0, 6, 1, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 43.5, 4.0, -3.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -0.3, 1.3, true, true),
                Constraint.range(Constraint.Field.Z, 0.7, 2.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, GOAL_TOP)), GOAL_TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        board = new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        pool = board.map.nodes.stream().filter(node -> node.dips()).findFirst().get();
        board.scout.next();
    }

    @Test
    public void waterThePlayerFallsThroughIsNoWayUp() {
        StepArrival falls = arrives(10, 4.481, 0.098, -0.26, -0.219);
        assertTrue(board.takes(falls));
        assertTrue(falls.slips);
        assertNotSame(falls, board.front());
    }

    @Test
    public void aLaterLandingThatFloatsIsTakenBesideOneThatFallsThrough() {
        StepArrival falls = arrives(10, 4.481, 0.098, -0.26, -0.219);
        assertTrue(board.takes(falls));
        StepArrival floats = arrives(14, 4.329, 0.063, -0.173, -0.11);
        board.offers(floats);
        assertFalse(floats.slips);
        assertTrue(board.there(pool).contains(floats));
        assertSame(floats, board.front());
    }

    private StepArrival arrives(int ticks, double y, double z, double motionY, double motionZ) {
        FastPlayer p = new FastPlayer();
        Movement189.on(world).reset(p, 1.249, y, z, -0.026, motionY, motionZ, 0.0F);
        StepArrival out = new StepArrival(board.start, pool, p, new int[ticks], new float[ticks]);
        out.laid = true;
        return out;
    }
}
