package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RowsUnspunTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int TICKS = 101;
    private static final double HALF = 0.3;
    private static final double ROOM = 1.0e-5;

    @Test
    public void aWayWithoutItsSpinStillStandsOnTheLastBitOfAnEdge() {
        int[] keys = new int[TICKS];
        float[] yaws = new float[TICKS];
        Arrays.fill(keys, FastMovement.W | FastMovement.SPRINT);
        for (int i = 0; i < TICKS; i++) yaws[i] = (i < 10 ? -1125.0f : -45.0f) + 30.0f * (float) StrictMath.sin(i / 9.0);
        double reached = ways(floor(60), 0.5, keys, yaws)[TICKS - 1].posZ - HALF;
        int edge = (int) Math.ceil(reached);
        FastWorld world = floor(edge);
        double start = 0.5 + edge - ROOM - reached;

        FastPlayer from = from(world, start);
        float[] laid = RowsUnspun.laid(from, keys, yaws, new FastWorld[]{world});
        assertEquals(1, FacingTurn.spins(from.yaw, yaws).length);
        assertEquals(0, FacingTurn.spins(from.yaw, laid).length);
        assertTrue(ways(world, start, keys, yaws)[TICKS].onGround);
        assertFalse(ways(world, start, keys, FacingTurn.followed(from.yaw, yaws))[TICKS].onGround);
        assertTrue(ways(world, start, keys, laid)[TICKS].onGround);
    }

    private static FastPlayer[] ways(FastWorld world, double start, int[] keys, float[] yaws) {
        return ModelReplay.states(new FastWorld[]{world}, 0, from(world, start), keys, yaws);
    }

    private static FastPlayer from(FastWorld world, double start) {
        FastPlayer from = RouteAsk.State.stands(new Vec3dCore(0.5, 1.0, start), -1120.0f).player(world, new InputRow());
        from.follows = false;
        return from;
    }

    private static FastWorld floor(int edge) {
        FastWorld world = new FastWorld(-10, 0, -10, 70, 10, 70);
        for (int x = -10; x <= 70; x++) {
            for (int z = -10; z < edge; z++) world.set(x, 0, z, STONE);
        }
        return world;
    }
}
