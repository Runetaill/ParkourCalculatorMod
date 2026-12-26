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
}
