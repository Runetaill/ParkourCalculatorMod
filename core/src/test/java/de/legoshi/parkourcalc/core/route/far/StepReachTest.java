package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepReachTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final double[][] PAD = {{4.7, 6.3, -0.3, 1.3}};
    private static final int MOST = 4;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);

    private FastPlayer bounces(double speed) {
        world.set(0, 0, 0, SLIME);
        world.set(5, 0, 0, SLIME);
        for (int y = 4; y < 25; y++) {
            for (int z = -8; z <= 0; z++) {
                world.set(3, y, z, STONE);
            }
        }
        FastPlayer p = new FastPlayer();
        new Movement189(world).setPosition(p, 0.5, 1.0, 0.5);
        p.onGround = true;
        p.sprinting = true;
        p.motionX = speed;
        p.motionY = 1.25;
        return p;
    }

    private List<StepReach.Path> lands(FastPlayer from, StepReach.Grid grid) {
        StepReach reach = new StepReach(new StepWorlds(world, null, 0), 0, 1.0, false, PAD);
        return reach.lands(from, grid, MOST, () -> false, (p, ticks) -> p.posY == 1.0 && p.motionY > 0.5 ? 0.0 : StepReach.REFUSED);
    }

    @Test
    public void aBounceCurvesAroundAWall() {
        FastPlayer from = bounces(0.26);
        List<StepReach.Path> landings = lands(from, StepReach.COARSE);
        assertFalse(landings.isEmpty());
        for (StepReach.Path path : landings) {
            FastPlayer end = ModelReplay.states(new FastWorld[]{world}, 0, from, path.keys, path.yaws)[path.keys.length];
            assertEquals(path.end.posX, end.posX, 0.0);
            assertEquals(path.end.posZ, end.posZ, 0.0);
            assertEquals(1.0, end.posY, 0.0);
        }
    }

    @Test
    public void aBounceThatIsTooSlowShowsNoWay() {
        FastPlayer from = bounces(-0.26);
        assertTrue(lands(from, StepReach.COARSE).isEmpty());
        assertTrue(lands(from, StepReach.FINE).isEmpty());
    }

    @Test
    public void aBounceCatchesALadder() {
        FastPlayer from = bounces(0.2);
        for (int y = 3; y < 7; y++) {
            world.set(2, y, -3, STONE);
            world.set(1, y, -3, LADDER);
        }
        double[][] cell = {{1.0, 2.0, -3.0, -2.0}};
        StepReach.Landing holds = (p, ticks) -> 0.0;
        assertFalse(new StepReach(new StepWorlds(world, null, 0), 0, 4.0, true, cell).lands(from, StepReach.COARSE, MOST, () -> false, holds).isEmpty());
        assertTrue(new StepReach(new StepWorlds(world, null, 0), 0, 4.0, false, cell).lands(from, StepReach.COARSE, MOST, () -> false, holds).isEmpty());
    }
}
