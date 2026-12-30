package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;

public class StepBeamTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 30, 20);

    @Test
    public void aLandingOnSlimeIsThrownUntilTheBounceReachesTheNextSlime() {
        world.set(5, 14, -3, SLAB);
        world.set(0, 0, 0, SLIME);
        world.set(2, -1, 9, SLIME);
        world.set(2, -1, 15, STONE);
        FastPlayer start = start(5.5, 14.5, -2.5);
        AABB goal = new AABB(new Vec3dCore(2.0, 0.0, 15.0), new Vec3dCore(3.0, 1.0, 16.0));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepLand.Node from = at(land, 5.5, 14.5);
        for (double x = 5.1; x < 6.0; x += 0.1) {
            StepBeam beam = new StepBeam(world, () -> false);
            beam.flies(new StepArrival(from, start(x, 14.5, -2.5)), Arrays.asList(from, at(land, 0.5, 1.0), at(land, 2.5, 0.0)), StepBeam.THROWS);
            assertEquals("from " + x, 2, beam.levels.size());
            assertEquals(0.0, beam.weak(), 0.0);
        }
    }

    @Test
    public void aBounceThatFallsWellShortOfTheNextSlimeNamesItsStrength() {
        world.set(5, 6, -5, STONE);
        world.set(0, 0, 0, SLIME);
        world.set(2, -1, 9, SLIME);
        world.set(2, -1, 15, STONE);
        FastPlayer start = start(5.5, 7.0, -4.5);
        AABB goal = new AABB(new Vec3dCore(2.0, 0.0, 15.0), new Vec3dCore(3.0, 1.0, 16.0));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepLand.Node from = at(land, 5.5, 7.0);
        StepBeam beam = new StepBeam(world, () -> false);
        beam.flies(new StepArrival(from, start), Arrays.asList(from, at(land, 0.5, 1.0), at(land, 2.5, 0.0)), StepBeam.THROWS);
        assertEquals(1, beam.levels.size());
        assertEquals(0.87, beam.weak(), 0.01);
    }

    private FastPlayer start(double x, double y, double z) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).setPosition(out, x, y, z);
        out.motionY = -0.0784000015258789;
        out.onGround = true;
        return out;
    }

    private static StepLand.Node at(StepLand land, double x, double height) {
        return land.nodes.stream().filter(node -> node != land.start && node.stands() && !node.aim && node.height == height && Math.abs(node.x - x) < 0.5).findFirst().orElseThrow(AssertionError::new);
    }
}
