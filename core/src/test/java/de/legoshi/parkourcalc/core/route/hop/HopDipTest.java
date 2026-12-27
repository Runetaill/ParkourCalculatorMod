package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class HopDipTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LOW = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0.9, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);

    @Test(timeout = 5000)
    public void aPlayerHeldByACobwebUnderALowCeilingIsJudgedInTheEnd() {
        FastWorld world = new FastWorld(-5, -2, -5, 5, 6, 5);
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                world.set(x, 0, z, STONE);
                world.set(x, 1, z, z > 0 ? STONE : x > 0 ? WEB : WATER);
                world.set(x, 2, z, LOW);
            }
        }
        FastPlayer player = new FastPlayer();
        Movement189.on(world).setPosition(player, 0.9, 1.0, 0.5);
        player.motionY = -0.1;
        assertTrue(HopGoal.dip(0.8, 1.0, 0.0, 1.4, 1, 1).soaks(player, world));
    }
}
