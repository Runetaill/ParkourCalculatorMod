package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HopChainTest {

    private static final long MOST_NANOS = 30_000_000_000L;
    private static final double REST = -0.0784000015258789;
    private static final double OVER = 0.3;
    private static final int SOON = 2;
    private static final int RUN = 65;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind CHEST = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 0.875, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);
    private static final BlockKind TRAPDOOR = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 0.1875});
    private static final BlockKind PANE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0.4375, 0.5, 1, 0.5625});
    private static final BlockKind HALF_PANE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.5, 0, 0.4375, 1, 1, 0.5625});
    private static final BlockKind OPEN_TRAPDOOR = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 0.1875, 1, 1});
    private static final BlockKind EAST_TRAPDOOR = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1});
    private static final BlockKind SOUL_SAND = BlockKind.of("minecraft:soul_sand", 0, 0.6F, new double[]{0, 0, 0, 1, 0.875, 1});
    private static final BlockKind VINE = BlockKind.of("minecraft:vine", 4, 0.6F, new double[0]);
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind UPPER_SLAB = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0.5, 0, 1, 1, 1});
    private static final BlockKind NORTH_LADDER = BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-10, -10, -10, 40, 30, 10);
    private final long until = System.nanoTime() + MOST_NANOS;
    private final BooleanSupplier over = () -> System.nanoTime() > until;

    @Test
    public void theRunUpForAFarJumpComesFromTheJumpsBeforeIt() {
        block(0, 0, 0, STONE);
        block(4, 0, 0, STONE);
        block(8, 0, 1, STONE);
        block(16, -5, 0, STONE);
        assertFalse("the last jump works from a stand", lands(on(8, 0, 1), top(8, 0, 1), top(16, -5, 0)));
        assertTrue(lands(on(0, 0, 0), top(0, 0, 0), top(4, 0, 0), top(8, 0, 1), top(16, -5, 0)));
    }

    @Test
    public void aChainStaysWithinTheTicksItMayTake() {
        block(0, 0, 0, STONE);
        block(4, 0, 0, STONE);
        block(8, 0, 1, STONE);
        block(16, -5, 0, STONE);
        int[] most = {60};
        boolean[] landed = {false};
        HopChain.lands(new HopScenes(), world, on(0, 0, 0), Arrays.asList(top(0, 0, 0), top(4, 0, 0), top(8, 0, 1), top(16, -5, 0)), over, (keys, yaws, end) -> {
            assertTrue(keys.length + " ticks instead of " + most[0], keys.length <= most[0]);
            landed[0] = true;
            most[0] = keys.length - 1;
            return false;
        }, 1, () -> most[0]);
        assertTrue(landed[0]);
        assertFalse("the time ran out", over.getAsBoolean());
    }

    @Test
    public void runningToTheNextPlaceOnTheSameFloorIsAnArrival() {
        for (int x = 0; x < 3; x++) {
            block(x, 0, 0, STONE);
        }
        block(5, 0, 0, STONE);
        FastPlayer from = on(0, 0, 0);
        from.motionX = 0.15;
        from.sprinting = true;
        int[] least = {99};
        HopChain.lands(new HopScenes(), world, from, Arrays.asList(top(0, 0, 0), top(2, 0, 0), top(5, 0, 0)), over, (keys, yaws, end) -> {
            least[0] = Math.min(least[0], keys.length);
            return false;
        }, 1, () -> least[0] - 1);
        assertTrue("it took " + least[0] + " ticks", least[0] <= 17);
    }

    @Test
    public void aJumpThatNeedsOneMoreTickOnTheGroundIsNotDropped() {
        block(0, 0, 0, STONE);
        block(2, 0, 2, STONE);
        block(5, 1, 4, STONE);
        block(7, 1, 6, STONE);
        for (double speed = 0.0; speed < 0.25; speed += 0.1) {
            int ticks = least(speed, top(0, 0, 0), top(2, 0, 2), top(5, 1, 4), top(7, 1, 6));
            assertTrue(ticks + " ticks from speed " + speed, ticks <= 26);
        }
    }

    @Test
    public void aSpareTickGoesToTheFloorWhereItHelpsMost() {
        block(0, 0, 0, STONE);
        block(4, 0, 1, STONE);
        block(8, 0, 3, SLAB);
        block(10, 0, 5, STONE);
        int ticks = least(0.0, top(0, 0, 0), top(4, 0, 1), HopGoal.stand(8 - OVER, 9.0 + OVER, 3 - OVER, 4.0 + OVER, 0.5), top(10, 0, 5));
        assertTrue(ticks + " ticks", ticks <= 33);
    }

    @Test
    public void theRunUpBeforeTheFirstJumpIsAsLongAsItHasToBe() {
        block(0, 0, 0, STONE);
        block(2, 0, 0, STONE);
        block(5, 1, -1, STONE);
        block(8, 2, 1, STONE);
        int ticks = least(0.0, top(0, 0, 0), top(2, 0, 0), top(5, 1, -1), top(8, 2, 1));
        assertTrue(ticks + " ticks", ticks <= 26);
    }

    @Test
    public void aLandingThatNeedsASlowSidewaysSpeedToStopIsPlayedThatWay() {
        block(0, 0, 0, STONE);
        block(4, 1, -1, STONE);
        block(7, 1, -2, STONE);
        block(10, 0, -1, SLAB);
        block(12, 0, 0, STONE);
        block(16, 1, 1, SLAB);
        int ticks = least(0.1, top(0, 0, 0), top(4, 1, -1), top(7, 1, -2), HopGoal.stand(10 - OVER, 11.0 + OVER, -1 - OVER, OVER, 0.5), top(12, 0, 0), HopGoal.stand(16 - OVER, 17.0 + OVER, 1 - OVER, 2.0 + OVER, 1.5));
        assertTrue(ticks + " ticks", ticks <= 49);
    }

    @Test
    public void blocksFarFromTheChainCostItNothing() {
        block(0, 0, 0, STONE);
        block(4, 0, 0, STONE);
        block(8, 0, 1, STONE);
        block(16, -5, 0, STONE);
        int alone = steps(new HopScenes());
        for (int x = -9; x < 30; x++) {
            for (int z = -9; z < 10; z++) {
                if (x == -9 || x == 29 || z == -9 || z == 9) {
                    block(x, 0, z, CHEST);
                    block(x, -5, z, CHEST);
                }
            }
        }
        HopScenes covered = new HopScenes();
        covered.covers(world, new FastPlayer[]{on(0, 0, 0), on(16, -5, 0)});
        int[] low = {0, 0, 0};
        int[] high = {1, 1, 1};
        while (covered.around(world, low, high, on(0, 0, 0)) != covered.around(world, low, high, on(0, 0, 0))) {
            LockSupport.parkNanos(1_000_000L);
        }
        assertEquals(alone, steps(covered));
    }

    private int steps(HopScenes scenes) {
        int[] asked = {0};
        boolean[] landed = {false};
        HopChain.lands(scenes, world, on(0, 0, 0), Arrays.asList(top(0, 0, 0), top(4, 0, 0), top(8, 0, 1), top(16, -5, 0)), () -> {
            asked[0]++;
            return over.getAsBoolean();
        }, (keys, yaws, end) -> landed[0] = true);
        assertTrue(landed[0]);
        return asked[0];
    }

    @Test
    public void aFallOntoSlimeBouncesUpToALadder() {
        block(0, 12, 0, STONE);
        block(4, 0, 0, SLIME);
        block(8, 6, 0, LADDER);
        block(8, 7, 0, LADDER);
        block(9, 6, 0, STONE);
        block(9, 7, 0, STONE);
        assertTrue(lands(on(0, 12, 0), top(0, 12, 0), top(4, 0, 0), HopGoal.ladder(8, 6, 0)));
    }

    @Test
    public void waterBesideTheSlimeDoesNotStopTheBounce() {
        block(0, 12, 0, STONE);
        block(4, 0, 0, SLIME);
        for (int x = 2; x < 7; x++) {
            block(x, 0, 1, WATER);
            block(x, 0, -1, WATER);
        }
        block(8, 5, 0, STONE);
        assertTrue(lands(on(0, 12, 0), top(0, 12, 0), top(4, 0, 0), top(8, 5, 0)));
    }

    @Test
    public void aKickOffTheWallLeadsOutOfThePoolAndOn() {
        for (int x = 0; x < 3; x++) {
            block(x, 0, 0, WATER);
            block(x, 1, 0, WATER);
        }
        block(3, 0, 0, STONE);
        block(3, 1, 0, STONE);
        block(7, 1, 0, STONE);
        FastPlayer in = new FastPlayer();
        Movement189.on(world).setPosition(in, 1.5, 0.9, 0.5);
        in.inWater = true;
        assertTrue(lands(in, HopGoal.dip(-OVER, 3.0 + OVER, -OVER, 1.0 + OVER, 0, 1), top(3, 1, 0), top(7, 1, 0)));
    }

    @Test
    public void aBlockUnderACobwebIsReachedBySinkingThroughIt() {
        block(0, 0, 0, STONE);
        block(3, 0, 0, STONE);
        for (int at = 0; at < 9; at++) {
            block(2 + at / 3, 1, at % 3 - 1, WEB);
        }
        assertTrue(lands(on(0, 0, 0), top(0, 0, 0), top(3, 0, 0)));
    }

    @Test
    public void aLadderIsClimbedRungByRungOntoTheBlockAbove() {
        for (int y = 0; y < 3; y++) {
            block(3, y, 0, LADDER);
            block(4, y, 0, STONE);
        }
        assertTrue(lands(hanging(3.4, 0.1), HopGoal.ladder(3, 0, 0), HopGoal.ladder(3, 1, 0), HopGoal.ladder(3, 2, 0), top(4, 2, 0)));
        assertTrue("from the top rung", lands(hanging(3.4, 2.1), HopGoal.ladder(3, 2, 0), top(4, 2, 0)));
    }

    @Test
    public void aLadderBehindACornerIsHeldUntilThePlayerIsBackAtItsWall() {
        block(2, 0, 1, CHEST);
        for (int y = 0; y < 5; y++) {
            block(1, y, 0, STONE);
            block(2, y, 0, STONE);
            block(2, y, 2, STONE);
        }
        block(0, 2, 0, LADDER);
        HopGoal chest = HopGoal.stand(2.0 - OVER, 3.0 + OVER, 1.0, 2.0, 0.875);
        assertTrue(lands(on(2, 0, 1, 0.875), chest, HopGoal.ladder(0, 2, 0), HopGoal.stand(0.875 - OVER, 1.0, -OVER, 1.0 + OVER, 3.0)));
    }

    @Test
    public void aLadderIsLeftForTheBlockBelow() {
        block(0, 0, 0, STONE);
        block(1, 2, 0, LADDER);
        block(2, 2, 0, STONE);
        assertTrue(lands(hanging(1.4, 2.1), HopGoal.ladder(1, 2, 0), top(0, 0, 0)));
    }

    @Test
    public void theBlockBesideTheGoalDoesNotHideIt() {
        block(0, 0, 0, STONE);
        block(3, 1, 0, STONE);
        block(3, 1, 1, STONE);
        assertTrue(lands(on(0, 0, 0), top(0, 0, 0), top(3, 1, 0)));
        assertTrue(lands(on(0, 0, 0), top(0, 0, 0), top(3, 1, 1)));
    }

    @Test
    public void cobwebsAroundTheRunUpDoNotHideTheFarJump() {
        for (int x = 0; x < 4; x++) {
            block(x, 0, 0, STONE);
        }
        for (int x = -2; x < 9; x++) {
            for (int y = -6; y < 3; y += 2) {
                block(x, y, x % 2 == 0 ? 2 : -2, WEB);
            }
        }
        block(8, -1, 0, STONE);
        assertTrue(lands(on(0, 0, 0), top(0, 0, 0), top(8, -1, 0)));
    }

    @Test
    public void aLadderBetweenWallsIsClimbedUntilThePlayerStandsOnIt() {
        block(-1, 0, 0, UPPER_SLAB);
        block(-1, 1, 0, STONE);
        block(-1, 2, 0, SLAB);
        block(0, 0, 0, LADDER);
        block(1, -1, 0, STONE);
        block(1, 0, 0, STONE);
        block(1, 1, 0, STONE);
        block(1, 2, 0, SLAB);
        FastPlayer from = hanging(0.3, 0.249);
        from.motionY = 0.1176;
        from.motionZ = -0.15;
        Movement189.on(world).setPosition(from, 0.3, 0.249, 0.94);
        assertTrue(lands(from, HopGoal.ladder(0, 0, 0), HopGoal.stand(0.875 - OVER, 1.0, -OVER, 1.0 + OVER, 1.0)));
    }

    @Test
    public void aPaneAtTheHeadHelpsUpTheLadderToTheNextOne() {
        for (int z = -1; z < 4; z++) {
            for (int y = -1; y < 4; y++) {
                block(1, y, z, STONE);
            }
        }
        for (int z = 0; z < 3; z += 2) {
            block(0, 0, z, LADDER);
            block(0, 1, z, LADDER);
            block(0, 2, z, HALF_PANE);
        }
        FastPlayer from = hanging(0.2, 0.285);
        Movement189.on(world).setPosition(from, 0.19999998, 0.285, 0.443);
        from.motionZ = 0.104;
        from.sprinting = true;
        from.jumpMovementFactor = 0.026F;
        assertTrue(lands(from, HopGoal.ladder(0, 0, 0), HopGoal.ladder(0, 0, 2)));
    }

    @Test
    public void aJumpBesideACobwebStartsWhereThePlayerIsFreeOfIt() {
        block(1, 0, 5, STONE);
        block(0, 0, 5, HALF_PANE);
        block(1, 1, 5, WEB);
        block(1, 3, 5, STONE);
        block(-1, 1, 0, SLAB);
        block(0, 2, 0, STONE);
        FastPlayer from = on(1, 0, 5);
        Movement189.on(world).setPosition(from, 0.623, 1.0, 5.204);
        from.motionX = 0.0586;
        from.motionZ = -0.0971;
        assertTrue(lands(from, top(1, 0, 5), HopGoal.stand(-1.0 - OVER, OVER, -OVER, 1.0 + OVER, 1.5)));
    }

    @Test
    public void aWallThatStopsThePlayerInTheAirHelpsAroundTheCorner() {
        for (int x = 0; x < 10; x++) {
            for (int y = 0; y < 5; y++) {
                block(x, y, -2, STONE);
            }
            for (int z = -1; z < 2 && (x == 0 || x > 3); z++) {
                block(x, 0, z, STONE);
                block(x, 4, z, STONE);
            }
        }
        for (int y = 1; y < 4; y++) {
            block(0, y, -1, STONE);
            block(0, y, 1, STONE);
        }
        block(0, 3, 0, STONE);
        block(0, 2, 0, TRAPDOOR);
        block(2, 2, 0, STONE);
        block(1, 2, 1, PANE);
        FastPlayer from = on(9, 0, 0);
        Movement189.on(world).setPosition(from, 9.116, 1.0, -0.073);
        from.motionX = -0.1815;
        assertTrue(lands(from, HopGoal.stand(6.4, 10.0, -1.0, 2.0, 1.0), HopGoal.stand(-0.6, 1.6, 0.1875, 1.0, 1.0)));
    }

    @Test
    public void aVineBehindACornerIsGrabbedAsLateAsTheJumpNeeds() {
        floor(0, "..##.", "####.", "##...", "##...", "####.", "..##.");
        floor(1, "..##.", "##...", ".....", ".....", "##...", "..##.");
        floor(2, "..##.", "##...", ".....", ".....", "##...", "..##.");
        floor(3, "..##.", "####.", "##...", "##...", "####.", "..##.");
        floor(4, "..##.", "..##.", "..##.", "..##.", "..##.", ".....");
        block(4, 0, 1, OPEN_TRAPDOOR);
        block(3, 1, 6, VINE);
        block(3, 2, 6, VINE);
        FastPlayer from = on(4, 0, 1);
        Movement189.on(world).setPosition(from, 4.3751, 1.0, 1.8961);
        from.motionX = -0.101;
        from.motionZ = 0.1492;
        from.sprinting = true;
        assertTrue(lands(SOON, from, HopGoal.stand(0.0, 4.7875, 0.4, 3.6, 1.0), HopGoal.ladder(3, 1, 6)));
    }

    @Test
    public void aWallThatBringsTheMissDownIsBrushedFirst() {
        for (int y = 2; y < 11; y++) {
            floor(y, "#.#.#.#", ".#.#.#.", "#.#.#.#", ".......", ".######", ".######", ".######");
        }
        block(0, 9, 6, SLAB);
        block(4, 1, 3, SLIME);
        FastPlayer from = on(0, 9, 6, 0.5);
        Movement189.on(world).setPosition(from, 0.0178, 9.5, 5.6087);
        from.motionX = -0.0293;
        from.motionZ = -0.2551;
        from.sprinting = true;
        boolean[] direct = {false};
        HopChain.lands(new HopScenes(), world, from, Arrays.asList(HopGoal.stand(-OVER, 1.0 + OVER, 6.0 - OVER, 7.0 + OVER, 9.5), top(4, 1, 3)), over, (keys, yaws, end) -> {
            direct[0] = keys.length <= 22;
            return true;
        });
        assertTrue("it took the detour", direct[0]);
    }

    @Test
    public void aPlaceOutOfReachEndsTheSearch() {
        block(0, 0, 0, STONE);
        block(4, 6, 0, STONE);
        assertFalse(lands(on(0, 0, 0), top(0, 0, 0), top(4, 6, 0)));
        assertFalse("the time ran out", over.getAsBoolean());
    }

    @Test
    public void aFallIntoALadderIsNotLostBehindShorterWaysIntoIt() {
        floor(0, "............", "........#...", "............", "............", "....##......", "...#..#.....", "...#..##....", "..##..##....", "..##..##....");
        for (int y = 1; y < 3; y++) {
            floor(y, "....######..", "....######..", "............", "............", "....##......", "...#..#.....", "..##..##....", "..##..##....", "..##..##....");
        }
        for (int y = 3; y < 6; y++) {
            floor(y, "...###......", "...#.#...#..", "............", "............", "....##......", "...#..#.....", "...#..###...", "..##..##....", "..##..##....");
        }
        block(2, 0, 5, STONE);
        block(4, 1, 3, NORTH_LADDER);
        block(8, 1, 2, VINE);
        block(8, 2, 2, VINE);
        FastPlayer from = on(2, 0, 5);
        Movement189.on(world).setPosition(from, 2.3627, 1.0, 5.1312);
        from.motionX = 0.1479;
        from.motionZ = -0.1196;
        assertTrue(lands(1, from, top(2, 0, 5), HopGoal.stand(4.0 - OVER, 5.0 + OVER, 3.875 - OVER, 4.0 + OVER, 2.0), HopGoal.ladder(8, 1, 2)));
    }

    @Test
    public void theVeryEdgeOfSoulSandKeepsTheSpeedForTheNextJump() {
        block(2, 1, 3, SOUL_SAND);
        block(2, 2, 3, WEB);
        for (int y = 1; y < 4; y++) {
            block(2, y, 4, STONE);
            block(2, y, 5, STONE);
        }
        block(1, 1, 7, STONE);
        block(1, 2, 7, STONE);
        block(0, 1, 7, HALF_PANE);
        block(0, 2, 7, EAST_TRAPDOOR);
        FastPlayer from = new FastPlayer();
        Movement189.on(world).setPosition(from, 1.70003, 1.875, 3.64721);
        from.onGround = true;
        from.sprinting = true;
        from.motionY = REST;
        from.motionX = -5.9e-5;
        from.motionZ = 0.28151;
        HopGoal pane = HopGoal.stand(0.5 - OVER, 0.8125 - OVER, 7.4375 - OVER, 7.5625 + OVER, 2.0);
        assertTrue(lands(1, from, HopGoal.stand(2.0 - OVER, 3.0 + OVER, 3.0 - OVER, 4.0 - OVER, 1.875), pane));
    }

    @Test
    public void ticksMoveFromOneFloorToAnother() {
        block(0, 0, 0, STONE);
        block(2, 0, 1, SLAB);
        block(5, 0, 2, SLAB);
        block(7, 0, 4, STONE);
        block(9, 0, 6, SLAB);
        block(11, 0, 8, STONE);
        int ticks = least(0.0, top(0, 0, 0), half(2, 0, 1), half(5, 0, 2), top(7, 0, 4), half(9, 0, 6), top(11, 0, 8));
        assertTrue(ticks + " ticks", ticks <= 40);
    }

    @Test
    public void theCornerOfASlabIsSteppedOver() {
        block(0, 0, 0, STONE);
        block(1, 1, 0, SLAB);
        FastPlayer from = on(0, 0, 0);
        Movement189.on(world).setPosition(from, 0.6, 1.0, 1.27);
        from.motionX = 0.15;
        from.sprinting = true;
        from.follows = false;
        FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, from, new int[]{RUN, RUN, RUN}, new float[]{-70.0F, -130.0F, -130.0F});
        assertTrue("the corner is not cut", states[1].posX > 1.0 - OVER && states[1].posZ > 1.0 + OVER && states[1].posY == 1.0);
        assertEquals(1.5, states[3].posY, 0.0);
        HopGoal far = HopGoal.stand(states[3].posX - 0.02, 2.0 + OVER, -OVER, 1.0 + OVER, 1.5);
        HopTail line = HopTail.of(new HopScenes(), world, states, far, over);
        assertTrue("stuck at " + line.stuck(), line.works());
        assertTrue(new HopPath(line.start, line.goal, over).opens(line.end(), (keys, yaws, end) -> { }));
    }

    @Test
    public void theTopOfAFenceBesideAPoleIsSteppedOver() {
        block(0, 0, 1, STONE);
        block(0, 0, 0, BlockKind.of("minecraft:fence", 1, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 1}));
        for (int y = 1; y < 4; y++) {
            block(0, y, 0, BlockKind.of("minecraft:fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 0.725}));
        }
        FastPlayer[] states = flown(-0.1554, 1.1041, 0.8971, new double[]{0.212, -0.4475, 0.1584}, -43.4F, -43.6F);
        assertTrue("not over the fence", states[2].posX > 0.375 - OVER && states[1].posZ < 1.0 + OVER && states[2].posZ > 1.0 + OVER && states[2].posY == 1.0 && !states[2].collidedHorizontally);
        rebuilt(states);
    }

    @Test
    public void aJumpAlongALadderWallIsSlowedThere() {
        for (int x = 0; x < 8; x++) {
            block(x, 0, 0, STONE);
            for (int y = 0; y < 3; y++) {
                block(x, y, 1, STONE);
            }
        }
        for (int y = 1; y < 3; y++) {
            block(2, y, 0, NORTH_LADDER);
            block(3, y, 0, NORTH_LADDER);
        }
        FastPlayer from = on(0, 0, 0);
        Movement189.on(world).setPosition(from, 0.5, 1.0, 0.446);
        from.motionX = 0.179;
        from.sprinting = true;
        from.follows = false;
        from.speed = 4;
        float[] yaws = {-79.0F, -79.0F, -79.0F, -78.0F, -56.0F, 10.0F, 6.0F, 6.0F, 6.0F, 6.0F, -88.0F, -88.0F, -88.0F, -88.0F, -88.0F, -88.0F, 40.0F, 40.0F, 30.0F, 5.0F};
        int[] keys = new int[yaws.length];
        Arrays.fill(keys, RUN);
        keys[2] = RUN | FastMovement.JUMP;
        FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, from, keys, yaws);
        assertTrue("not on the wall", states[yaws.length].onGround && states[yaws.length].posY == 3.0);
        rebuilt(states);
    }

    private FastPlayer[] flown(double x, double y, double z, double[] speed, float... yaws) {
        FastPlayer from = new FastPlayer();
        Movement189.on(world).setPosition(from, x, y, z);
        from.motionX = speed[0];
        from.motionY = speed[1];
        from.motionZ = speed[2];
        from.sprinting = true;
        from.follows = false;
        int[] keys = new int[yaws.length];
        Arrays.fill(keys, RUN);
        return ModelReplay.states(new FastWorld[]{world}, 0, from, keys, yaws);
    }

    private void rebuilt(FastPlayer[] states) {
        FastPlayer end = states[states.length - 1];
        HopGoal there = HopGoal.stand(end.posX - 0.02, end.posX + 0.02, end.posZ - 0.02, end.posZ + 0.02, end.posY);
        HopTail line = HopTail.of(new HopScenes(), world, states, there, over);
        assertTrue("stuck at " + line.stuck(), line.works());
        assertTrue(new HopPath(line.start, line.goal, over).opens(line.end(), (keys, yaws, last) -> { }));
    }

    private void floor(int y, String... rows) {
        for (int z = 0; z < rows.length; z++) {
            for (int x = 0; x < rows[z].length(); x++) {
                if (rows[z].charAt(x) == '#') {
                    block(x, y, z, STONE);
                }
            }
        }
    }

    private void block(int x, int y, int z, BlockKind kind) {
        world.set(x, y, z, kind);
    }

    private FastPlayer on(int x, int y, int z) {
        return on(x, y, z, 1.0);
    }

    private FastPlayer on(int x, int y, int z, double high) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).setPosition(out, x + 0.5, y + high, z + 0.5);
        out.onGround = true;
        out.motionY = REST;
        return out;
    }

    private FastPlayer hanging(double x, double y) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).setPosition(out, x, y, 0.5);
        out.motionY = REST;
        return out;
    }

    private static HopGoal top(int x, int y, int z) {
        return HopGoal.stand(x - OVER, x + 1.0 + OVER, z - OVER, z + 1.0 + OVER, y + 1.0);
    }

    private static HopGoal half(int x, int y, int z) {
        return HopGoal.stand(x - OVER, x + 1.0 + OVER, z - OVER, z + 1.0 + OVER, y + 0.5);
    }

    private int least(double speed, HopGoal... places) {
        FastPlayer from = on(0, 0, 0);
        from.motionX = speed;
        from.sprinting = speed > 0.0;
        int[] least = {99};
        for (int known = 100; least[0] < known; ) {
            known = least[0];
            HopChain.lands(new HopScenes(), world, from.copy(), Arrays.asList(places), over, (keys, yaws, end) -> {
                least[0] = Math.min(least[0], keys.length);
                return false;
            }, 1, () -> least[0] - 1);
        }
        assertFalse("the time ran out", over.getAsBoolean());
        return least[0];
    }

    private boolean lands(FastPlayer from, HopGoal... places) {
        return lands(HopChain.ROUNDS, from, places);
    }

    private boolean lands(int rounds, FastPlayer from, HopGoal... places) {
        boolean[] out = {false};
        HopChain.lands(new HopScenes(), world, from, Arrays.asList(places), over, (keys, yaws, end) -> {
            FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, from.copy(), keys, yaws);
            out[0] = places[places.length - 1].reached(states[states.length - 1], world);
            return true;
        }, rounds);
        return out[0];
    }
}
