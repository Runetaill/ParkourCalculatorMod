package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;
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
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 3, 0.6F, new double[]{0, 0, 0, 1, 1, 0.125});
    private static final BlockKind PANE = BlockKind.of("minecraft:glass_pane", 0, 0.6F, new double[]{0, 0, 0.4375, 1, 1, 0.5625});
    private static final AABB RIM = new AABB(new Vec3dCore(4.2, 2.0, 0.0), new Vec3dCore(4.8, 2.0, 0.4));
    private static final int ROUNDS = 10;
    private static final int MANY_ROUNDS = 40;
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
        assertNull(lands(Collections.singletonList(step), post, ROUNDS));
    }

    @Test
    public void aLadderIsCaughtWhereTheClimbGoesOn() {
        for (int x = -6; x <= 1; x++) {
            world.set(x, 0, -3, STONE);
        }
        world.set(4, 1, 0, LADDER);
        world.set(4, 1, -1, STONE);
        world.set(4, 2, -1, PANE);
        FastPlayer player = stands();
        Movement189.on(world).setPosition(player, 0.5, 1.0, -2.5);
        StepLand land = new StepLand(world, null, player, RIM, StepScope.FIRST, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        StepMap steps = new StepMap(land, RIM);
        StepMap.Step climb = land.nodes.stream().filter(StepLand.Node::stands).flatMap(node -> steps.into(node).stream()).filter(one -> !one.beside && one.from.hangs() && one.to.height == 2.0).findFirst().get();
        StepMap.Step caught = steps.into(climb.from).stream().filter(one -> one.from.stands() && one.from.height == 1.0).findFirst().get();
        StepArrival at = lands(Arrays.asList(caught, climb), StepPark.rests(world, new StepGround(land, true), caught.from, player));
        assertNotNull(at);
        assertTrue(at.player.onGround);
        assertEquals(2.0, at.player.posY, 0.0);
    }

    @Test
    public void aLineOntoALadderEndsWhereThePlayerCanStay() {
        world.set(4, 1, 0, LADDER);
        world.set(4, 1, -1, STONE);
        world.set(4, 2, -1, PANE);
        for (int x = -6; x <= 1; x++) {
            world.set(x, 0, -3, STONE);
        }
        FastPlayer player = stands();
        Movement189.on(world).setPosition(player, 0.5, 1.0, -2.5);
        StepLand land = new StepLand(world, null, player, RIM, StepScope.FIRST, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        StepMap steps = new StepMap(land, RIM);
        StepMap.Step caught = land.nodes.stream().filter(StepLand.Node::hangs).flatMap(node -> steps.into(node).stream()).filter(one -> one.from.stands() && one.from.height == 1.0).findFirst().get();
        int landed = 0;
        for (double x = -4.5; x < 1.2; x += 0.45) {
            Movement189.on(world).setPosition(player, x, 1.0, -2.2);
            StepArrival at = lands(Collections.singletonList(caught), player);
            landed += at == null ? 0 : 1;
            assertTrue(at == null || StepWorlds.holds(new FastWorld[]{world}, at.player));
        }
        assertTrue(landed > 6);
    }

    private StepArrival lands(List<StepMap.Step> line, FastPlayer rest) {
        return lands(line, rest, MANY_ROUNDS);
    }

    private StepArrival lands(List<StepMap.Step> line, FastPlayer rest, int rounds) {
        StepArrival out = null;
        for (int i = 0; i < rounds && out == null; i++) {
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
