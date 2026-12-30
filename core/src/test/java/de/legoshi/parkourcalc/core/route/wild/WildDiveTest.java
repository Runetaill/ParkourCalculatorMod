package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class WildDiveTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long LONGEST_NANOS = 20_000_000_000L;
    private static final int MOST = 90;

    @Test
    public void aDeepFallBouncesUpToTheGoal() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 40, 30);
        world.set(0, 12, 0, STONE);
        world.set(-5, 5, 10, STONE);
        for (int x = -7; x <= 2; x++) {
            for (int z = 2; z <= 7; z++) {
                world.set(x, 0, z, SLIME);
            }
        }
        lands(world, on(-5, 10, 6.0));
    }

    @Test
    public void aPlainJumpOntoTheNextBlockLandsToo() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 40, 30);
        world.set(0, 12, 0, STONE);
        world.set(1, 12, 3, STONE);
        lands(world, on(1, 3, 13.0));
    }

    private static RouteGoal on(int x, int z, double height) {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true), Constraint.range(Constraint.Field.Z, z - 0.3, z + 1.3, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, height)), height);
    }

    private static void lands(FastWorld world, RouteGoal goal) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 13.0, 0.5);
        start.onGround = true;
        FastWorld[] worlds = {world};
        int[][] keys = new int[1][];
        float[][] yaws = new float[1][];
        long until = System.nanoTime() + LONGEST_NANOS;
        new WildDive(worlds, start, goal, () -> MOST).run(() -> keys[0] != null || System.nanoTime() > until, (k, y) -> {
            keys[0] = k;
            yaws[0] = y;
            return true;
        });
        assertNotNull(keys[0]);
        assertEquals(keys[0].length, yaws[0].length);
        assertTrue(keys[0].length < MOST);
        assertTrue(GoalReach.of(goal).reached(ModelReplay.states(worlds, 0, start, keys[0], yaws[0])[keys[0].length]));
    }
}
