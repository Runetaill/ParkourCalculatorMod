package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RouteShakeTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int TICKS = 24;
    private static final long NANOS = 1_500_000_000L;

    private final int[] keys = new int[TICKS];
    private final float[] yaws = new float[TICKS];
    private int[] calmKeys;
    private float[] calmYaws;

    private RouteSmoother.Task task(double low) {
        FastWorld world = new FastWorld(-10, -4, -10, 10, 10, 20);
        for (int x = -10; x <= 10; x++) {
            for (int z = -10; z <= 20; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        for (int t = 0; t < TICKS; t++) {
            keys[t] = FastMovement.W | FastMovement.SPRINT;
            yaws[t] = t % 2 == 0 ? 25.0F : -25.0F;
        }
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -0.5, 1.5, true, true),
                Constraint.range(Constraint.Field.Z, low, 12.0, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0)), 1.0);
        return new RouteSmoother.Task(world, null, start, goal, 0, null, keys, yaws, NANOS, () -> false);
    }

    @Test
    public void aShakingWayGetsCalmAndStillLands() {
        RouteSmoother.Task task = task(4.0);
        assertTrue(task.lands(keys, yaws));
        new RouteShake(1L).smooth(task, (keys, yaws) -> {
            calmKeys = keys;
            calmYaws = yaws;
            return true;
        });
        assertNotNull(calmKeys);
        assertEquals(TICKS, calmKeys.length);
        assertTrue(task.lands(calmKeys, calmYaws));
        assertTrue(task.worth(calmKeys, calmYaws) < 0.05 * task.worth(keys, yaws));
    }

    @Test
    public void aWayThatMissesIsNotOffered() {
        RouteSmoother.Task task = task(11.9);
        assertFalse(task.lands(keys, yaws));
        new RouteShake(1L).smooth(task, (keys, yaws) -> {
            throw new AssertionError("offered");
        });
    }
}
