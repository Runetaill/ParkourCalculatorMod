package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepSoakTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind TRAPDOOR = BlockKind.of("minecraft:iron_trapdoor", 6, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1});
    private static final double SURFACE = 1.0 - StepBlocks.WET;
    private static final double SAME = 1.0e-6;

    @Test
    public void aSpotAtTheSurfaceIsBesideTheTrapdoorAndOneBelowIsAtTheWall() {
        StepLand.Node pool = pool(TRAPDOOR);
        assertEquals(SURFACE, pool.soak.enters, SAME);
        double beside = 0.8125 - MovementRules.HALF_WIDTH;
        assertTrue(Arrays.stream(pool.spots(SURFACE)).allMatch(rect -> rect[1] <= beside + SAME));
        assertTrue(Arrays.stream(pool.spots(-0.9)).anyMatch(rect -> Math.abs(rect[1] - (1.0 - MovementRules.HALF_WIDTH)) < SAME));
    }

    @Test
    public void waterUnderABlockIsEnteredBelowTheBlock() {
        StepLand.Node pool = pool(STONE);
        assertEquals(1.0 - StepBlocks.TALL, pool.soak.enters, SAME);
        assertTrue(pool.soak.soaks(-0.9));
    }

    @Test
    public void openWaterWithoutAWallIsEnteredAnywhere() {
        double[][] spots = pool(null).spots(SURFACE);
        assertEquals(1, spots.length);
        assertEquals(1.0 + 2.0 * MovementRules.HALF_WIDTH, spots[0][1] - spots[0][0], 0.01);
    }

    private static StepLand.Node pool(BlockKind above) {
        FastWorld world = new FastWorld(-20, -20, -20, 20, 20, 20);
        world.set(-6, 0, 0, STONE);
        world.set(0, 0, 0, WATER);
        if (above != null) {
            world.set(0, 1, 0, above);
            for (int y = -2; y <= 2; y++) {
                world.set(1, y, 0, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, -5.5, 1.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(6.0, 0.0, 0.0), new Vec3dCore(7.0, 0.0, 1.0)), () -> false);
        return land.pool(new int[]{0, 0, 0});
    }
}
