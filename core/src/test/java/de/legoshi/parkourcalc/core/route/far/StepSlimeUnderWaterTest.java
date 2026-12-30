package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import static org.junit.Assert.assertTrue;

public class StepSlimeUnderWaterTest {

    private static final double[] FULL = {0, 0, 0, 1, 1, 1};
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, FULL);
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, FULL);
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);

    private static final double NEXT_STRENGTH = 0.16;

    @Test
    public void aBounceUnderWaterNeedsTheStrengthTheGameNeeds() {
        for (int top = 5; top <= 8; top++) {
            for (boolean wet : new boolean[]{false, true}) {
                double spare = flown(world(top, wet), top) - tooWeak(world(top, wet), top);
                assertTrue("top " + top + " wet " + wet + " spare " + spare, spare > 0.0 && spare < NEXT_STRENGTH);
            }
        }
    }

    @Test
    public void waterTakesStrengthFromTheBounce() {
        assertTrue(tooWeak(world(7, true), 7) > tooWeak(world(7, false), 7) + 0.05);
    }

    private static FastWorld world(int top, boolean wet) {
        FastWorld out = new FastWorld(-20, -10, -20, 30, 60, 20).play(MovementRules.V1_8_9);
        out.set(0, 0, 0, SLIME);
        if (wet) {
            out.set(0, 1, 0, WATER);
        }
        for (int x = 2; x < 5; x++) {
            for (int z = 2; z <= 8; z++) {
                out.set(x, top - 1, z, STONE);
            }
        }
        out.set(-3, 30, 0, STONE);
        return out;
    }

    private static double tooWeak(FastWorld world, int top) {
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, -2.5, 31.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(1.7, top, 1.7), new Vec3dCore(5.3, top, 9.3)), () -> false);
        StepLand.Node slime = land.nodes.stream().filter(node -> node.slime).findFirst().get();
        return slime.hops.values().stream().filter(hop -> hop.to.stands() && hop.to.height == top).findFirst().get().by.weaker;
    }

    private static double flown(FastWorld world, int top) {
        for (double speed = 0.5; speed < 2.0; speed += 0.005) {
            FastPlayer p = new FastPlayer();
            Movement189 movement = Movement189.on(world);
            movement.setPosition(p, 0.5, 1.0, 0.5);
            p.motionY = speed;
            double high = 1.0;
            for (int tick = 0; tick < 40; tick++) {
                movement.tick(p, FastMovement.JUMP);
                high = Math.max(high, p.posY);
            }
            if (high >= top) {
                return speed;
            }
        }
        return Double.POSITIVE_INFINITY;
    }
}
