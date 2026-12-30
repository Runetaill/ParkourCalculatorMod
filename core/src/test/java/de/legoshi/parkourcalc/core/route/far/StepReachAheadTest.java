package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class StepReachAheadTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double BOUNCE = 0.7486;
    private static final double DOWN = 3.0;

    private static double furthest(StepReach.Grid grid, double turned) {
        FastWorld world = new FastWorld(-12, 0, -12, 12, 40, 12);
        for (int x = -12; x <= 12; x++) {
            for (int z = -12; z <= 12; z++) {
                world.set(x, 9, z, STONE);
            }
        }
        StepWorlds worlds = new StepWorlds(world, null, 0);
        double best = 0.0;
        for (double far = 6.0; far < 6.3; far += 0.01) {
            FastPlayer from = new FastPlayer();
            Movement189.on(world).reset(from, 0.0, 10.0 + DOWN, 0.0, 0.25, BOUNCE, 0.0, -90.0F);
            from.onGround = true;
            double x = far * Math.cos(turned);
            double z = far * Math.sin(turned);
            StepReach reach = new StepReach(worlds, 0, 10.0, false, new double[][]{{x, x + 0.1, z - 0.1, z + 0.1}});
            boolean[] lands = {false};
            reach.lands(from, grid, 1, () -> lands[0], (p, ticks) -> {
                boolean there = p.posX >= x && p.posX <= x + 0.1 && Math.abs(p.posZ - z) <= 0.1;
                lands[0] |= there;
                return there ? 0.0 : StepReach.REFUSED;
            });
            best = lands[0] ? far : best;
        }
        return best;
    }

    @Test
    public void onlyAnglesAheadReachALittleFurther() {
        double fine = furthest(StepReach.FINE, 0.27);
        double ahead = furthest(StepReach.AHEAD_ONLY, 0.27);
        assertTrue(ahead + " against " + fine, ahead > fine);
    }
}
