package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HopAllowedTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 5, 0.6F, new double[]{0, 0, 0, 0.125, 1, 1});
    private static final BlockKind CARPET = BlockKind.of("minecraft:carpet", 0, 0.6F, new double[]{0, 0, 0, 1, 0.0625, 1});
    private static final BlockKind STAIR = BlockKind.of("minecraft:stone_stairs", 1, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1, 0, 0.5, 0, 0.6, 1, 1});
    private static final double NEAR = 0.05;
    private static final long MOST_NANOS = 3_000_000_000L;
    private static final long MOST_GROWN = 1_000L;
    private static final int SPRINT = FastMovement.W | FastMovement.SPRINT;
    private static final int JUMP = SPRINT | FastMovement.JUMP;
    private static final float EAST = -90.0F;
    private static final float WEST = 90.0F;

    @Test
    public void searchesOnManyThreadsShareTheirScenes() throws InterruptedException {
        FastWorld world = world();
        world.set(0, 0, 0, STONE);
        HopScenes scenes = new HopScenes();
        AtomicInteger places = new AtomicInteger();
        List<Throwable> failed = Collections.synchronizedList(new ArrayList<Throwable>());
        List<Thread> crew = new ArrayList<Thread>();
        for (int i = 0; i < 4; i++) {
            Thread one = new Thread(() -> {
                try {
                    for (int k = places.getAndIncrement(); k < 1200; k = places.getAndIncrement()) {
                        FastPlayer start = start(world, 0.5, 0.5);
                        scenes.guide(new FastWorld[]{world}, start, HopGoal.stand(k % 60, k % 60 + 1.0, k / 60 * 2, k / 60 * 2 + 1.0, 1.0), new HashMap<FastWorld, HopScene>(), 1, 0.0);
                    }
                } catch (RuntimeException e) {
                    failed.add(e);
                }
            });
            one.start();
            crew.add(one);
        }
        for (Thread one : crew) one.join();
        assertEquals(Collections.emptyList(), failed);
    }

    @Test
    public void aFastPlayerRunsOverTheGapBetweenTwoBlocks() {
        FastWorld world = world();
        world.set(0, 0, 0, STONE);
        world.set(2, 0, 0, STONE);
        FastPlayer start = start(world, 1.0, 0.5);
        start.motionX = 0.4;
        finds(world, start, EAST, SPRINT, SPRINT);
    }

    @Test
    public void aJumpFromTheGroundInsideALadderReachesTheBlockBesideIt() {
        FastWorld world = world();
        world.set(0, 0, 0, STONE);
        world.set(2, 1, 0, STONE);
        for (int y = 1; y < 6; y++) {
            world.set(-1, y, 0, STONE);
            world.set(0, y, 0, LADDER);
        }
        finds(world, start(world, 0.9, 0.5), EAST, JUMP, SPRINT, SPRINT, SPRINT, SPRINT, SPRINT, SPRINT, SPRINT, SPRINT);
    }

    @Test
    public void aJumpStoppedAtTheHeadStepsOntoTheCarpet() {
        FastWorld world = world();
        for (int x = -6; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int x = -6; x < 0; x++) {
            world.set(x, 1, 0, CARPET);
            world.set(x, 3, 0, STONE);
        }
        finds(world, start(world, 0.35, 0.5), WEST, JUMP, SPRINT, SPRINT, SPRINT);
    }

    @Test
    public void aSprintJumpGoesUpTwoHalfStepsAtOnce() {
        FastWorld world = world();
        for (int x = -6; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int x = -6; x < 0; x++) {
            world.set(x, 1, 0, STAIR);
        }
        FastPlayer start = start(world, 0.95, 0.5);
        start.motionX = -0.4;
        finds(world, start, WEST, JUMP, SPRINT);
    }

    @Test
    public void aRunUpUsesTheJumpInFrontOfALowerCeilingEarly() {
        FastWorld world = world();
        for (int x = -2; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(0, 3, 0, STONE);
        world.set(5, 1, 0, STONE);
        long[] found = {0L};
        HopSearch[] search = {null};
        search[0] = new HopSearch(new HopScenes(), true, new FastWorld[]{world}, start(world, -0.9, 0.5), HopGoal.stand(4.7, 6.3, -0.3, 1.3, 2.0), () -> false, (keys, yaws, end) -> {
            found[0] = search[0].grown;
            return true;
        });
        long until = System.nanoTime() + 4 * MOST_NANOS;
        search[0].run(() -> found[0] > 0L || System.nanoTime() > until);
        assertTrue("found after " + found[0], found[0] > 0L && found[0] < MOST_GROWN);
    }

    private static FastWorld world() {
        return new FastWorld(-20, -10, -20, 40, 40, 40);
    }

    private static FastPlayer start(FastWorld world, double x, double z) {
        FastPlayer out = new FastPlayer();
        new Movement189(world).setPosition(out, x, 1.0, z);
        out.onGround = true;
        out.motionY = -0.0784000015258789;
        out.follows = false;
        return out;
    }

    private static void finds(FastWorld world, FastPlayer start, float yaw, int... keys) {
        FastPlayer end = start.copy();
        end.yaw = yaw;
        for (int key : keys) {
            Movement189.on(world).tick(end, key);
        }
        int[] ticks = {Integer.MAX_VALUE};
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, new NearGoal(end.posX, end.posY, end.posZ, NEAR), 1, () -> 0, () -> ticks[0] <= keys.length || System.nanoTime() > until, Thread::new);
        new RouteHops().search(task, (played, yaws) -> {
            ticks[0] = Math.min(ticks[0], played.length);
            return true;
        });
        assertTrue("the end at " + end.posX + " " + end.posY + " " + end.posZ + " takes " + ticks[0] + " ticks", ticks[0] <= keys.length);
    }
}
