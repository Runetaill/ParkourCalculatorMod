package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowsWebTest {

    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);
    private static final int RUN = FastMovement.W | FastMovement.SPRINT;
    private static final int ROOM = 1000;
    private static final int BEHIND = 25;
    private static final int LEAST = 100;
    private static final double SAME = 1.0e-3;

    @Test
    public void aCobwebIsEnteredWhereTheWayThroughItIsShort() {
        FastWorld world = ArrayWorldAccess.floor(60);
        for (int z = -2; z <= 6; z++) world.set(6, 0, z, WEB);
        FastWorld[] worlds = {world};
        FastPlayer start = standing(world);
        Played way = slanted(world, start);
        int[] size = {way.keys.length};
        new RowsWeb(worlds, () -> false, (keys, yaws) -> {
            assertTrue(keys.length < size[0]);
            Played next = new Played(keys, yaws, start, worlds);
            assertEquals(way.end().posX, next.end().posX, SAME);
            assertEquals(way.end().posZ, next.end().posZ, SAME);
            assertEquals(way.end().onGround, next.end().onGround);
            size[0] = keys.length;
            return true;
        }).enters(way);
        assertTrue(way.keys.length + " ticks are now " + size[0], size[0] <= way.keys.length - LEAST);
    }

    private static Played slanted(FastWorld world, FastPlayer start) {
        int[] keys = new int[ROOM];
        float[] yaws = new float[ROOM];
        FastPlayer p = start.copy();
        Movement189 movement = Movement189.on(world);
        boolean caught = false;
        int behind = 0;
        int n = 0;
        while (behind < BEHIND && n < ROOM) {
            caught |= p.inWeb;
            behind += caught && !p.inWeb ? 1 : 0;
            float yaw = p.inWeb ? (float) Math.toDegrees(Math.atan2(4.5 - p.posZ, 7.4 - p.posX)) - 90.0F : -90.0F;
            keys[n] = RUN;
            yaws[n] = FacingTurn.follow(p.yaw, yaw);
            p.yaw = yaws[n];
            movement.tick(p, keys[n++]);
        }
        return new Played(Arrays.copyOf(keys, n), Arrays.copyOf(yaws, n), start, world);
    }

    private static FastPlayer standing(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
    }
}
