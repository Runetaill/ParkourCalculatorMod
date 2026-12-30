package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

public class PressWayTest {

    private static final int TICKS = 120;
    private static final int LESS = 45;
    private static final int NEAR = 0;
    private static final int FAR = 3;

    private static FastWorld room() {
        FastWorld world = new FastWorld(-6, -4, -6, 10, 10, 10);
        for (int x = -4; x < 6; x++) {
            for (int z = -4; z < 8; z++) world.set(x, 0, z, full());
        }
        for (int z : new int[]{NEAR, FAR}) {
            world.set(4, 2, z, full());
            world.set(4, 3, z, full());
            world.set(3, 2, z, BlockKind.of("minecraft:wooden_button", 2, 0.6F, new double[0]));
            world.set(3, 3, z, BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        }
        return world;
    }

    private static BlockKind full() {
        return BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    }

    private static float facing(int z) {
        return (float) Math.toDegrees(Math.atan2(-3.4, z + 0.5 - 2.0));
    }

    @Test
    public void aWayWithOneClickLessKeepsTheButtonsOfTheOthers() {
        FastWorld world = room();
        FastPlayer p = new FastPlayer();
        Movement189.on(world).setPosition(p, 0.5, 1.0, 2.0);
        p.motionY = Vec3dCore.GROUND_REST_VELOCITY.y;
        p.onGround = true;
        FastWorld[] plain = new FastWorld[2 * TICKS];
        Arrays.fill(plain, world);
        List<PressedBlocks> buttons = PressedBlocks.findSwitches(world, new int[]{0, 0, NEAR}, new int[]{5, 5, FAR});
        assertEquals(2, buttons.size());
        PressedBlocks near = buttons.stream().filter(one -> one.button[2] == NEAR).findFirst().get();
        PressedBlocks far = buttons.stream().filter(one -> one.button[2] == FAR).findFirst().get();
        float[] yaws = new float[TICKS];
        Arrays.fill(yaws, facing(NEAR));
        Arrays.fill(yaws, 60, TICKS, facing(FAR));
        PressWay way = new PressWay(p, plain);
        way = way.press(near, 5, new int[6], Arrays.copyOfRange(yaws, 0, 6));
        way = way.press(near, 44, new int[45], Arrays.copyOfRange(yaws, 6, 51));
        way = way.press(far, 19, new int[20], Arrays.copyOfRange(yaws, 51, 71));
        way = way.walk(new int[TICKS - 71], Arrays.copyOfRange(yaws, 71, TICKS));
        RoutePresser.Pressed old = way.pressed(0.0F, false);
        assertArrayEquals(new int[]{5, 50, 70}, old.clicks);
        float[] fewer = new float[TICKS - LESS];
        System.arraycopy(yaws, LESS, fewer, 0, fewer.length);
        RoutePresser.Pressed next = old.worlds.moved(p, plain, new int[fewer.length], fewer, new int[]{5, 25});
        assertNotNull(next);
        assertArrayEquals(new int[]{5, 25}, next.clicks);
        FastWorld[] seen = next.worlds.on(plain, 0);
        assertEquals(2, seen[24].at(3, 3, FAR).meta);
        assertEquals(6, seen[27].at(3, 3, FAR).meta);
        assertEquals(6, seen[8].at(3, 3, NEAR).meta);
        assertNull(old.worlds.moved(p, plain, new int[fewer.length], fewer, new int[]{5, 6, 25, 30}));
    }
}
