package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PressKnownTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind HATCH = BlockKind.of("minecraft:trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1});
    private static final int[] AT = {1, 4, 1};
    private static final int TICKS = 101;
    private static final int CLICK = 1;
    private static final int OTHERS = 40;
    private static final double HALF = 0.3;
    private static final double ROOM = 1.0e-5;

    private final int[] keys = new int[TICKS];
    private final float[] yaws = new float[TICKS];

    @Test
    public void aLongWayWithAClickAndABigTurnIsPlayedAsItIsAndCanBeJoinedAgain() {
        Arrays.fill(keys, FastMovement.W | FastMovement.SPRINT);
        for (int i = 0; i < TICKS; i++) yaws[i] = (i < 10 ? -1125.0f : -45.0f) + 30.0f * (float) StrictMath.sin(i / 9.0);
        FastWorld open = floor(60);
        double reached = states(open, 0.5)[TICKS - 1].posZ - HALF;
        int edge = (int) Math.ceil(reached);
        FastWorld world = floor(edge);
        double start = 0.5 + edge - ROOM - reached;
        FastPlayer[] states = states(world, start);
        FastPlayer end = states[TICKS];
        assertTrue(end.onGround);

        double[] pitches = new double[TICKS];
        pitches[CLICK] = ButtonRay.pitch(world, states[CLICK], AT, yaws[CLICK], yaws[CLICK]);
        assertTrue(ButtonRay.hits(world, states[CLICK], yaws[CLICK], pitches[CLICK], AT));
        RoutePresser.Known known = new RoutePresser.Known(keys, yaws, pitches, new int[]{CLICK});
        FastWorld[] plain = new FastWorld[TICKS + 1];
        Arrays.fill(plain, world);
        assertNull(pressed(plain, from(world, start).following(), end, known));
        RoutePresser.Pressed way = pressed(plain, from(world, start), end, known);
        assertNotNull(way);
        assertArrayEquals(new int[]{CLICK}, way.clicks);
        assertEquals(1, way.blocks.size());
        assertNotNull(way.worlds.moved(from(world, start), plain, way.keys, way.yaws, way.clicks));
    }

    private static RoutePresser.Pressed pressed(FastWorld[] plain, FastPlayer from, FastPlayer end, RoutePresser.Known known) {
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, end.posX - HALF, end.posX + HALF, true, true),
                Constraint.range(Constraint.Field.Z, end.posZ - HALF, end.posZ + HALF, true, true)), end.posY);
        RouteEngine.Task task = new RouteEngine.Task(plain[0], plain, from, goal, 1, () -> TICKS, () -> false, Thread::new);
        return new PressSearch(1, Collections.emptyList()).pressed(task, 0.0f, false, known);
    }

    private FastPlayer[] states(FastWorld world, double start) {
        return ModelReplay.states(new FastWorld[]{world}, 0, from(world, start), keys, yaws);
    }

    private static FastPlayer from(FastWorld world, double start) {
        FastPlayer from = new FastPlayer();
        Movement189.on(world).setPosition(from, 0.5, 1.0, start);
        from.onGround = true;
        from.yaw = -1120.0f;
        return from;
    }

    private static FastWorld floor(int edge) {
        FastWorld world = new FastWorld(-10, 0, -10, 70, 10, 70);
        for (int x = -10; x <= 70; x++) {
            for (int z = -10; z < edge; z++) world.set(x, 0, z, STONE);
        }
        world.set(AT[0], AT[1], AT[2], HATCH);
        for (int i = 0; i < OTHERS; i++) world.set(20 + i, AT[1], 5, HATCH);
        return world;
    }
}
