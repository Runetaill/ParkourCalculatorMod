package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepSkipsTest {

    private static final int LEG = 10;
    private static final double[][] CORNERS = {{0.5, LEG + 0.5}, {4.5, LEG + 0.5}, {4.5, 0.5}};
    private static final long LOOK_NANOS = 20_000_000L;
    private static final long MOST_NANOS = 20_000_000_000L;

    private FastWorld world;
    private FastWorld[] worlds;
    private int saved;
    private String fault;

    private void course(int back) {
        world = new FastWorld(-6, -4, -6, 12, 10, LEG + 6);
        BlockKind stone = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
        for (int z = 0; z <= LEG; z++) {
            world.set(0, 0, z, stone);
        }
        for (int z = back; z <= LEG; z++) {
            world.set(4, 0, z, stone);
        }
        for (int x = 1; x < 4; x++) {
            world.set(x, 0, LEG, stone);
        }
        worlds = new FastWorld[]{world};
    }

    private StepWays.Way longWay(double[][] corners) {
        FastSimulator sim = new FastSimulator(new Movement189(world));
        sim.setStartPosition(new Vec3dCore(0.5, 1.0, 0.5));
        sim.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        sim.setStartYaw(0.0F);
        sim.resetToStart();
        sim.player().onGround = true;
        FastPlayer start = sim.player().copy();
        int[] keys = new int[0];
        float[] yaws = new float[0];
        FastPlayer now = start;
        for (double[] corner : corners) {
            while (Math.hypot(corner[0] - now.posX, corner[1] - now.posZ) > 0.3) {
                keys = Arrays.copyOf(keys, keys.length + 1);
                yaws = Arrays.copyOf(yaws, yaws.length + 1);
                keys[keys.length - 1] = FastMovement.W;
                yaws[yaws.length - 1] = (float) Math.toDegrees(Math.atan2(now.posX - corner[0], corner[1] - now.posZ));
                now = ModelReplay.states(worlds, 0, start.copy(), keys, yaws)[keys.length];
                assertTrue(now.onGround);
            }
        }
        return new StepWays.Way(keys, yaws, ModelReplay.states(worlds, 0, start.copy(), keys, yaws));
    }

    private boolean joins(StepWays.Way route, int from, int to, int[] keys, float[] yaws) {
        FastPlayer end = ModelReplay.states(worlds, 0, route.states[from].copy(), keys, yaws)[keys.length];
        if (Math.hypot(end.posX - route.states[to].posX, end.posZ - route.states[to].posZ) > 0.6 || !end.isLevelWith(route.states[to])) {
            fault = "ends elsewhere";
        }
        saved = Math.max(saved, to - from - keys.length);
        return true;
    }

    private void works(StepSkips skips) {
        long end = System.nanoTime() + MOST_NANOS;
        while (saved == 0 && !skips.isThrough() && System.nanoTime() < end) {
            skips.work(() -> System.nanoTime() > end);
        }
    }

    @Test
    public void aJumpAcrossSavesTheWayRound() {
        course(0);
        StepWays.Way way = longWay(CORNERS);
        works(new StepSkips(worlds, () -> way, this::joins, LOOK_NANOS));
        assertNull(fault, fault);
        assertTrue("saved " + saved + " of " + way.ticks(), saved > way.ticks() / 4);
    }

    @Test
    public void aWayThatTakesNoneOfThemIsThrough() {
        course(0);
        StepWays.Way way = longWay(CORNERS);
        StepSkips skips = new StepSkips(worlds, () -> way, (route, from, to, keys, yaws) -> false, LOOK_NANOS);
        works(skips);
        assertTrue(skips.isThrough());
        assertFalse(skips.work(() -> false));
    }

    @Test
    public void aNewRouteIsAskedAgain() {
        course(0);
        StepWays.Way[] way = {longWay(CORNERS)};
        StepSkips skips = new StepSkips(worlds, () -> way[0], (route, from, to, keys, yaws) -> false, LOOK_NANOS);
        works(skips);
        way[0] = longWay(CORNERS);
        assertFalse(skips.isThrough());
        assertTrue(skips.work(() -> false));
    }
}
