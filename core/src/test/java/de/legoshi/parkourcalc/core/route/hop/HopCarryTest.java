package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class HopCarryTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double FAR = 6.7;

    @Test
    public void aFallOntoSlimeCarriesFarEnoughToEverySide() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 40, 30);
        world.set(0, 9, 0, STONE);
        for (int x = -1; x <= 1; x++) {
            world.set(x, 0, 4, SLIME);
        }
        HopGoal slime = HopGoal.stand(-1.3, 2.3, 3.7, 5.3, 1.0).rising(0.5);
        FastPlayer plain = lands(world, slime);
        assertNotNull(plain);
        double x = plain.posX + FAR * plain.motionX;
        double z = plain.posZ + FAR * plain.motionZ;
        for (double[] way : new double[][]{{1.6, 0.0}, {-1.6, 0.0}, {1.2, 0.7}, {-1.2, -0.7}}) {
            double[] pad = {x + way[0], x + way[0], z + way[1], z + way[1]};
            HopCarry carry = new HopCarry(FAR, 0.5, pad, way[0] > 0.0, way[1] >= 0.0);
            assertFalse(carry.holds(plain));
            FastPlayer end = lands(world, slime.carrying(carry));
            assertNotNull("no landing towards " + way[0] + " " + way[1], end);
            assertTrue(carry.holds(end));
        }
    }

    private static FastPlayer lands(FastWorld world, HopGoal goal) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 10.0, 0.5);
        start.onGround = true;
        FastPlayer[] out = new FastPlayer[1];
        long until = System.nanoTime() + 10_000_000_000L;
        HopSearch search = new HopSearch(new FastWorld[]{world}, start, goal, () -> out[0] != null || System.nanoTime() > until, (keys, yaws, end) -> {
            out[0] = out[0] == null ? end.copy() : out[0];
            return true;
        });
        search.run(() -> out[0] != null || System.nanoTime() > until);
        return out[0];
    }
}
