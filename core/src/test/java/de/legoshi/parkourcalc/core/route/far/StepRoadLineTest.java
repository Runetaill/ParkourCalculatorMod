package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepRoadLineTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind POST = BlockKind.of("minecraft:cobblestone_wall", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1, 0.625});
    private static final BlockKind LEDGE = BlockKind.of("minecraft:stone", 1, 0.6F, new double[]{0.54, 0, 0, 1, 1, 1});
    private static final int ROUNDS = 10;
    private static final AABB GOAL = new AABB(new Vec3dCore(8.8, 2.0, 0.2), new Vec3dCore(8.9, 2.0, 0.8));

    private final FastWorld world = new FastWorld(-10, -10, -10, 30, 20, 10);

    @Test
    public void aJumpThatNeedsSpeedLandsTogetherWithTheJumpBeforeIt() {
        for (int x = -4; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(4, 0, 0, POST);
        world.set(8, 1, 0, LEDGE);
        FastPlayer player = stands();
        StepLand land = new StepLand(world, null, player, GOAL, StepScope.FIRST, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        StepMap steps = new StepMap(land, GOAL);
        StepMap.Step step = land.nodes.stream().filter(node -> node.x > 5.0).flatMap(node -> steps.into(node).stream()).filter(one -> !one.beside && one.from.x > 3.0 && one.from.x < 5.0).findFirst().get();
        StepGround ground = new StepGround(land, true);
        List<StepMap.Step> line = StepRoadLeaps.lines(steps, step, Collections.<StepMap.Step>emptyList()).get(0);
        assertEquals(2, line.size());
        StepArrival at = lands(line, StepPark.rests(world, ground, line.get(0).from, player));
        assertNotNull(at);
        assertTrue(at.player.onGround);
        assertEquals(2.0, at.player.posY, 0.0);
        assertTrue(at.player.posX > 8.0);
        FastPlayer post = StepPark.rests(world, ground, step.from, player);
        assertNotNull(post);
        assertNull(lands(Collections.singletonList(step), post));
    }

    private StepArrival lands(List<StepMap.Step> line, FastPlayer rest) {
        StepArrival out = null;
        for (int i = 0; i < ROUNDS && out == null; i++) {
            out = new StepRoadLine(HopScenes.narrow(), world, line, () -> false).lands(new StepArrival(line.get(0).from, rest));
        }
        return out;
    }

    private FastPlayer stands() {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).setPosition(out, 0.5, 1.0, 0.5);
        out.onGround = true;
        out.motionY = -0.0784000015258789;
        out.sprinting = true;
        out.jumpMovementFactor = 0.026F;
        return out;
    }
}
