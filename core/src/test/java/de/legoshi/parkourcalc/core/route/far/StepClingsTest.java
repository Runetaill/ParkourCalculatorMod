package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepClingsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final long LIMIT = 40_000_000_000L;

    @Test
    public void aLadderCaughtAwayFromItsFaceIsHeldUntilThePlayerTouchesIt() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        world.set(0, 0, 0, STONE);
        world.set(1, 0, 0, STONE);
        world.set(-1, 2, 4, STONE);
        world.set(-2, 2, 4, LADDER);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, 0.0F);
        start.onGround = true;
        StepWorlds worlds = new StepWorlds(new RouteEngine.Task(world, null, start, null, 1, () -> 0, () -> false, Thread::new));
        long end = System.nanoTime() + LIMIT;
        boolean[] held = {false};
        BooleanSupplier over = () -> held[0] || System.nanoTime() > end;
        HopSearch search = new HopSearch(new HopScenes(), false, new FastWorld[]{world}, start, HopGoal.ladder(-2, 2, 4), over, (keys, yaws, last) -> {
            held[0] |= worlds.holds(last, 0);
            return held[0];
        });
        search.run(over);
        assertTrue(held[0]);
    }

    @Test
    public void aLadderThePlayerSlipsOffIsNotHeld() {
        assertFalse(holds(0.061, 0.5, -0.45, -0.108, 0.0));
        assertFalse(holds(0.443, 0.999, -0.45, -0.118, -0.167));
    }

    @Test
    public void aLadderThePlayerStaysOnBySneakingIsHeld() {
        assertTrue(holds(0.001, 0.133, -0.0784, -0.001, -0.044));
        assertTrue(holds(0.5, 0.5, -0.0784, 0.0, 0.0));
    }

    private static boolean holds(double x, double z, double motionY, double motionX, double motionZ) {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        for (int y = 2; y < 6; y++) {
            world.set(0, y, 0, LADDER);
        }
        FastPlayer p = new FastPlayer();
        Movement189.on(world).reset(p, x, 2.055, z, motionX, motionY, motionZ, 0.0F);
        return new StepWorlds(world, null, 0).holds(p, 0);
    }
}
