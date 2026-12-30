package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepMendTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind TRAPDOOR = BlockKind.of("minecraft:iron_trapdoor", 6, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1});
    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;
    private static final int RUN_UP = 9;
    private static final int BUMP_RUN = 8;
    private static final float ASIDE = -65.0F;
    private static final double REST = -0.0784000015258789;
    private static final double SURFACE = 2.0 - StepBlocks.WET;
    private static final long MOST_NANOS = 20_000_000_000L;

    @Test
    public void aJumpThatMissesTheWaterIsRepairedUntilTheWallKicksIt() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 20, 20);
        for (int x = -2; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int x = 3; x <= 5; x++) {
            for (int y = -1; y <= 5; y++) {
                world.set(x, y, -1, STONE);
            }
        }
        world.set(3, 1, 0, WATER);
        FastPlayer start = new FastPlayer();
        Movement189 movement = Movement189.on(world);
        movement.setPosition(start, -1.5, 1.0, 0.5);
        start.onGround = true;
        start.motionY = REST;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(9.0, 1.0, 0.0), new Vec3dCore(10.0, 1.0, 1.0)), () -> false);
        StepLand.Node pool = land.pool(new int[]{3, 1, 0});

        int[] keys = new int[60];
        float[] yaws = new float[60];
        FastPlayer p = start.copy();
        int ticks = 0;
        for (boolean soaks = false; !soaks; ) {
            soaks = !p.onGround && p.motionY < 0.0 && p.posY < SURFACE;
            keys[ticks] = ticks == RUN_UP ? RUNS | FastMovement.JUMP : RUNS;
            yaws[ticks] = ticks < RUN_UP ? -90.0F : ASIDE;
            p.yaw = yaws[ticks];
            movement.tick(p, keys[ticks++]);
        }
        assertFalse(StepTrial.boost(pool).holds(p));

        FastPlayer[] last = new FastPlayer[1];
        long until = System.nanoTime() + MOST_NANOS;
        boolean lands = new StepMend(world).lands(start, Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), new int[0], pool, StepTrial.boost(pool), () -> System.nanoTime() > until, (pressed, turned, cuts) -> {
            last[0] = start.copy();
            for (int t = 0; t < pressed.length; t++) {
                last[0].yaw = turned[t];
                Movement189.on(world).tick(last[0], pressed[t]);
            }
            return true;
        });
        assertTrue(lands);
        assertTrue(StepTrial.boost(pool).holds(last[0]));
    }

    @Test
    public void aJumpFromWaterToWaterIsRepairedWhereItGoesUnderATrapdoor() {
        assertTrue(crosses(1.316, 0.237, 0.0F));
    }

    @Test
    public void aJumpThatLeavesTheEndOfAWallInItsFirstTickIsRepaired() {
        assertTrue(crosses(1.2, 0.237, -60.0F));
    }

    @Test
    public void aJumpThatBumpsItsHeadIsRepairedAsIfItDidNot() {
        FastWorld world = new FastWorld(-20, -20, -20, 20, 20, 20);
        for (int x = -2; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(1, 4, 0, STONE);
        world.set(4, 0, 1, STONE);
        FastPlayer start = new FastPlayer();
        Movement189 movement = Movement189.on(world);
        movement.setPosition(start, -1.5, 1.0, 0.5);
        start.onGround = true;
        start.motionY = REST;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(4.0, 1.0, 1.0), new Vec3dCore(5.0, 1.0, 2.0)), () -> false);
        StepLand.Node pad = land.nodes.stream().filter(node -> node.stands() && node.region[1] > 5.0).findFirst().get();
        HopGoal goal = StepTrial.on(new StepGround(land, true).goal(pad), pad);

        int[] keys = new int[40];
        float[] yaws = new float[40];
        FastPlayer p = start.copy();
        int ticks = 0;
        boolean bumps = false;
        for (boolean falls = false; !falls; falls = ticks > BUMP_RUN && p.motionY < 0.0 && p.posY <= 1.0) {
            keys[ticks] = ticks == BUMP_RUN ? RUNS | FastMovement.JUMP : RUNS;
            yaws[ticks] = -90.0F;
            p.yaw = yaws[ticks];
            movement.tick(p, keys[ticks++]);
            bumps |= Math.abs(p.posY - 2.2) < 1.0e-6;
        }
        assertTrue(bumps);
        assertFalse(goal.holds(p));

        FastPlayer[] last = new FastPlayer[1];
        long until = System.nanoTime() + MOST_NANOS;
        assertTrue(new StepMend(world).lands(start, Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), new int[0], pad, goal, () -> System.nanoTime() > until, (pressed, turned, cuts) -> {
            last[0] = start.copy();
            for (int t = 0; t < pressed.length; t++) {
                last[0].yaw = turned[t];
                movement.tick(last[0], pressed[t]);
            }
            return true;
        }));
        assertTrue(goal.holds(last[0]));
    }

    private static boolean crosses(double z, double speed, float first) {
        FastWorld world = new FastWorld(-20, -20, -20, 20, 20, 20);
        world.set(0, 0, 0, WATER);
        world.set(0, 0, 4, WATER);
        world.set(0, 1, 4, TRAPDOOR);
        for (int y = -2; y <= 2; y++) {
            world.set(1, y, 0, STONE);
            world.set(1, y, 4, STONE);
        }
        FastPlayer start = new FastPlayer();
        Movement189 movement = Movement189.on(world);
        movement.setPosition(start, 1.0 - MovementRules.HALF_WIDTH, 0.167, z);
        start.motionY = 0.3F;
        start.motionZ = speed;
        start.collidedHorizontally = true;
        start.sprinting = true;
        start.jumpMovementFactor = 0.026F;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(0.0, -9.0, 9.0), new Vec3dCore(1.0, -9.0, 10.0)), () -> false);
        StepLand.Node pool = land.pool(new int[]{0, 0, 4});
        int[] keys = new int[14];
        float[] yaws = new float[14];
        Arrays.fill(keys, RUNS);
        yaws[0] = first;
        FastPlayer[] last = new FastPlayer[1];
        long until = System.nanoTime() + MOST_NANOS;
        for (int ticks = 9; ticks <= keys.length && last[0] == null; ticks++) {
            new StepMend(world).lands(start, Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), new int[0], pool, StepTrial.boost(pool), () -> System.nanoTime() > until, (pressed, turned, cuts) -> {
                FastPlayer p = start.copy();
                for (int t = 0; t < pressed.length; t++) {
                    p.yaw = turned[t];
                    movement.tick(p, pressed[t]);
                }
                last[0] = p;
                return true;
            });
        }
        return last[0] != null && StepTrial.boost(pool).holds(last[0]);
    }
}
