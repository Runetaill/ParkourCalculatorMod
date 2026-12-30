package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class JumpProofTest {

    private static final int NODES = 1000;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final BlockKind ICE = BlockKind.of("minecraft:ice", 0, 0.98F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);

    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);

    private final FastWorld world = new FastWorld(-10, -10, -10, 30, 30, 20);

    @Test
    public void aJumpGoesOverFourBlocksAndNotOverSix() {
        floor(-9, 0);
        world.set(5, 0, 0, STONE);
        world.set(7, 0, 0, STONE);
        int ticks = ticks(tops(-9, 0), top(5, 0, 0), 1.0);
        assertTrue("ticks " + ticks, ticks >= 11 && ticks <= 12);
        assertEquals(JumpProof.NEVER, ticks(tops(-9, 0), top(7, 0, 0), 1.0));
    }

    @Test
    public void aJumpEndsOneBlockHigher() {
        floor(-9, 0);
        world.set(3, 1, 0, STONE);
        world.set(3, 2, 2, STONE);
        assertEquals(9, ticks(tops(-9, 0), top(3, 1, 0), 2.0));
        assertEquals(JumpProof.NEVER, ticks(tops(-9, 0), top(3, 2, 2), 3.0));
    }

    @Test
    public void aLandingBesideASlabStepsOntoItInTheSameTick() {
        floor(-9, 0);
        world.set(4, 2, 0, SLAB);
        assertEquals(JumpProof.NEVER, ticks(tops(-9, 0), top(4, 2, 0), 2.5));
        world.set(3, 1, 0, STONE);
        assertEquals(ticks(tops(-9, 0), top(3, 1, 0), 2.0), ticks(tops(-9, 0), top(4, 2, 0), 2.5));
    }

    @Test
    public void aWallInTheWayRulesTheJumpOut() {
        floor(-9, 0);
        world.set(4, 0, 0, STONE);
        assertTrue(ticks(tops(-9, 0), top(4, 0, 0), 1.0) < JumpProof.NEVER);
        for (int y = 0; y < 5; y++) {
            for (int z = -10; z <= 20; z++) {
                world.set(2, y, z, STONE);
            }
        }
        assertEquals(JumpProof.NEVER, ticks(tops(-9, 0), top(4, 0, 0), 1.0));
    }

    @Test
    public void aBlockOnTheWayThatNobodyKnowsLeavesTheJumpOpen() {
        floor(-9, 0);
        world.set(4, 0, 0, STONE);
        world.set(7, 0, 0, STONE);
        assertEquals(JumpProof.NEVER, ticks(tops(-9, 0), top(7, 0, 0), 1.0));
        assertTrue(touches(top(7, 0, 0), Collections.<double[]>emptyList()));
        assertFalse(touches(top(7, 0, 0), Collections.singletonList(top(4, 0, 0)[0])));
        world.set(4, 1, 0, STONE);
        world.set(4, 2, 0, STONE);
        assertFalse(touches(top(7, 0, 0), Collections.<double[]>emptyList()));
    }

    @Test
    public void aFallOntoTheFloorBesideABlockStepsUpOntoIt() {
        floor(-9, 0);
        world.set(7, -1, 0, STONE);
        assertEquals(JumpProof.NEVER, ticks(tops(-9, 0), top(7, -1, 0), 0.0));
        world.set(6, -2, 0, STONE);
        assertEquals(15, ticks(tops(-9, 0), top(7, -1, 0), 0.0));
    }

    @Test
    public void aCobwebInTheWayLeavesTheAnswerOpen() {
        floor(0, 0);
        world.set(5, 0, 0, STONE);
        world.set(2, 1, 0, WEB);
        assertTrue(ticks(top(0, 0, 0), top(5, 0, 0), 1.0) < JumpProof.NEVER);
    }

    @Test
    public void aHigherBlockNeedsAStrongerBounce() {
        world.set(0, 0, 0, SLIME);
        world.set(2, 3, 0, STONE);
        double[][] slime = top(0, 0, 0);
        double least = proof().leastBounce(slime, 1.0, 1.5, top(2, 3, 0), 4.0, false, NODES);
        assertTrue("least " + least, least > 0.65 && least < 0.75);
        assertEquals(JumpProof.NO_BOUNCE, proof().leastBounce(slime, 1.0, 0.6, top(2, 3, 0), 4.0, false, NODES), 0.0);
    }

    @Test
    public void aStoppedProofKeepsTheBouncesItHasRuledOut() {
        world.set(0, 0, 0, SLIME);
        world.set(5, 2, 0, STONE);
        double[][] slime = top(0, 0, 0);
        int[] asked = new int[1];
        double least = proof().until(() -> asked[0]++ < 0).leastBounce(slime, 1.0, 1.5, top(5, 2, 0), 3.0, false, NODES);
        assertTrue("least " + least, least > 0.0 && least < 1.5);
        int all = asked[0];
        int kept = 0;
        for (int stop = 0; stop < all; stop += Math.max(1, all / 20)) {
            int at = stop;
            asked[0] = 0;
            double some = proof().until(() -> asked[0]++ >= at).leastBounce(slime, 1.0, 1.5, top(5, 2, 0), 3.0, false, NODES);
            assertTrue("stopped after " + stop + ": " + some, some <= least);
            kept += some > 0.0 ? 1 : 0;
        }
        assertTrue("kept " + kept + " of " + all, kept > 5);
    }

    @Test
    public void aJumpOffALadderReachesLessFarThanOneFromTheFloor() {
        for (int y = 5; y <= 7; y++) {
            world.set(1, y, 0, STONE);
            world.set(0, y, 0, LADDER);
        }
        world.set(-2, 3, 0, STONE);
        world.set(-7, 3, 0, STONE);
        int near = proof().leastTicks(0, 6, 0, top(-2, 3, 0), 4.0, false, NODES);
        assertTrue("ticks " + near, near > 1 && near < JumpProof.NEVER);
        assertEquals(JumpProof.NEVER, proof().leastTicks(0, 6, 0, top(-7, 3, 0), 4.0, false, NODES));
    }

    @Test
    public void nothingIsKnownWhenTheFloorIsRightBesideTheLadder() {
        world.set(1, 5, 0, STONE);
        world.set(0, 5, 0, LADDER);
        world.set(-1, 4, 0, STONE);
        assertEquals(1, proof().leastTicks(0, 5, 0, top(-1, 4, 0), 5.0, false, NODES));
    }

    @Test
    public void aStrongBounceGoesPastALadder() {
        world.set(0, 0, 0, SLIME);
        for (int y = 1; y <= 6; y++) {
            world.set(1, y, 0, STONE);
            world.set(-1, y, 0, STONE);
            world.set(0, y, 1, STONE);
            world.set(0, y, -1, STONE);
        }
        for (int y = 2; y <= 4; y++) {
            world.set(0, y, 0, LADDER);
        }
        assertTrue(proof().leastBounce(top(0, 0, 0), 1.0, 1.6, top(1, 6, 0), 7.0, false, 3000) <= 1.6);
        assertEquals(JumpProof.NO_BOUNCE, proof().leastBounce(top(0, 0, 0), 1.0, 0.8, top(1, 6, 0), 7.0, false, 3000), 0.0);
    }

    @Test
    public void aBounceInTheWrongDirectionDoesNotReachWhatOneTowardsItDoes() {
        world.set(0, 0, 0, SLIME);
        world.set(5, 3, 0, STONE);
        int towards = proof().leastTicksFrom(bounced(0.3), top(5, 3, 0), 4.0, false, NODES);
        assertTrue("ticks " + towards, towards > 1 && towards < JumpProof.NEVER);
        assertEquals(JumpProof.NEVER, proof().leastTicksFrom(bounced(-0.3), top(5, 3, 0), 4.0, false, NODES));
    }

    @Test
    public void aWideFloorGetsTheAnswerOfItsParts() {
        FastWorld wide = new FastWorld(-2, -10, -2, 60, 20, 60);
        for (int x = 0; x < 48; x++) {
            for (int z = 0; z < 48; z++) {
                wide.set(x, 0, z, STONE);
            }
        }
        JumpProof proof = new JumpProof(new FastPlayer(), wide);
        Random random = new Random(3);
        int never = 0;
        for (int i = 0; i < 40; i++) {
            double[][] goal = top(48 + random.nextInt(9), 0, random.nextInt(48));
            double height = 1.0 + random.nextInt(5) - 3;
            boolean parts = true;
            List<double[]> floor = new ArrayList<double[]>();
            for (int part = 0; part < 64; part++) {
                int at = part;
                double[][] some = IntStream.range(0, 36).mapToObj(k -> top(6 * (at / 8) + k / 6, 0, 6 * (at % 8) + k % 6)[0]).toArray(double[][]::new);
                floor.addAll(Arrays.asList(some));
                parts &= proof.leastTicks(some, 1.0, 0.0, goal, height, false, NODES) == JumpProof.NEVER;
            }
            assertEquals("goal " + Arrays.toString(goal[0]) + " at " + height, parts, proof.leastTicks(floor.toArray(new double[0][]), 1.0, 0.0, goal, height, false, NODES) == JumpProof.NEVER);
            never += parts ? 1 : 0;
        }
        assertTrue("never " + never, never > 5 && never < 35);
    }

    @Test
    public void aStoppedProofEndsAtOnceAndNeverSaysNever() {
        FastWorld world = new FastWorld(-2, -10, -2, 30, 20, 30);
        world.set(0, 0, 0, STONE);
        JumpProof proof = new JumpProof(new FastPlayer(), world);
        double[][] floor = top(0, 0, 0);
        double[][] goal = top(4, 0, 4);
        int[] asked = new int[1];
        assertEquals(JumpProof.NEVER, proof.until(() -> asked[0]++ < 0).leastTicks(floor, 1.0, 0.0, goal, 2.0, false, NODES));
        int all = asked[0];
        assertTrue("asked " + all, all > 20);
        for (int stop = 0; stop < all; stop += Math.max(1, all / 20)) {
            int at = stop;
            asked[0] = 0;
            assertNotEquals("stopped after " + stop, JumpProof.NEVER, proof.until(() -> asked[0]++ >= at).leastTicks(floor, 1.0, 0.0, goal, 2.0, false, NODES));
            assertTrue("asked " + asked[0] + " times, stopped after " + stop, asked[0] <= stop + 4);
        }
    }

    private static FastPlayer bounced(double x) {
        FastPlayer out = new FastPlayer();
        out.posX = 0.5;
        out.posY = 1.0;
        out.posZ = 0.5;
        out.motionX = x;
        out.motionY = 0.9;
        return out;
    }

    @Test
    public void severalThreadsAskOneProofAndGetTheAnswersOfOne() {
        Random dice = new Random(7L);
        for (int i = 0; i < 260; i++) {
            BlockKind kind = i % 9 == 0 ? SLIME : i % 4 == 0 ? SLAB : i % 13 == 0 ? ICE : STONE;
            world.set(dice.nextInt(26) - 8, dice.nextInt(12) - 5, dice.nextInt(26) - 8, kind);
        }
        FastPlayer player = new FastPlayer();
        for (int round = 0; round < 6; round++) {
            ReachPace alone = pace(player);
            ReachPace shared = pace(player);
            List<double[]> asked = IntStream.range(0, 300).mapToObj(i -> new double[]{dice.nextInt(26) - 8, dice.nextInt(12) - 4, dice.nextInt(26) - 8, dice.nextInt(4)}).collect(Collectors.toList());
            List<double[]> expected = asked.stream().map(at -> motion(alone, at)).collect(Collectors.toList());
            List<double[]> got = asked.parallelStream().map(at -> motion(shared, at)).collect(Collectors.toList());
            for (int i = 0; i < asked.size(); i++) {
                assertArrayEquals(expected.get(i), got.get(i), 0.0);
            }
        }
    }

    private ReachPace pace(FastPlayer player) {
        return new ReachPace(new FastWorld[]{world}, player.speed, player.slowness, player.jumpBoost, new double[]{0.5, 12.0, 0.5, 0.2}, JumpProof.EXACT);
    }

    private static double[] motion(ReachPace pace, double[] at) {
        return pace.motion(new double[][]{{at[0] - 0.3, at[0] + 1.3, at[2] - 0.3, at[2] + 1.3}}, at[1], (int) at[3]);
    }

    @Test
    public void onlyTheRulesOfOldVersionsAreKnown() {
        FastWorld later = new FastWorld(-10, -10, -10, 30, 30, 20).play(MovementRules.V1_20_4);
        JumpProof proof = new JumpProof(new FastPlayer(), later);
        assertEquals(1, proof.leastTicks(top(0, 0, 0), 1.0, 0.0, top(20, 0, 0), 1.0, false, NODES));
        assertEquals(0.0, proof.leastBounce(top(0, 0, 0), 1.0, 1.0, top(20, 0, 0), 1.0, false, NODES), 0.0);
    }

    private int ticks(double[][] from, double[][] to, double height) {
        return proof().leastTicks(from, 1.0, 0.0, to, height, false, NODES);
    }

    private JumpProof proof() {
        return new JumpProof(new FastPlayer(), world);
    }

    @Test(timeout = 20000)
    public void aHugeFloorIsLookedAtInNoTimeAndTheLookEndsWhenAsked() {
        int wide = 120;
        FastWorld world = new FastWorld(-10, -10, -10, wide + 10, 20, wide + 10);
        double[][] goal = new double[wide * wide][];
        for (int x = 0; x < wide; x++) {
            for (int z = 0; z < wide; z++) {
                for (int y = 0; y < 4; y++) {
                    world.set(x, y, z, STONE);
                }
                goal[x * wide + z] = STONE.grown(0, x, z);
            }
        }
        world.set(-6, 3, 5, STONE);
        JumpProof proof = new JumpProof(new FastPlayer(), world);
        proof.leastTicks(top(-6, 3, 5), 4.0, 0.0, top(0, 3, 5), 4.0, false, NODES);
        long began = System.nanoTime();
        proof.leastTicks(top(-6, 3, 5), 4.0, 0.0, goal, 4.0, false, NODES);
        long took = System.nanoTime() - began;
        assertTrue("took " + took / 1_000_000L + " ms", took < 5_000_000_000L);
        for (long wait : new long[]{1_000_000L, 5_000_000L, 20_000_000L}) {
            long end = System.nanoTime() + wait;
            assertEquals(1, proof.until(() -> System.nanoTime() > end).leastTicks(top(-6, 3, 5), 4.0, 0.0, goal, 4.0, false, NODES));
            long late = System.nanoTime() - end;
            assertTrue("late by " + late / 1_000_000L + " ms", late < 300_000_000L);
        }
    }

    @Test
    public void waterIsReachedAtItsEdgeAndNotBehindAWall() {
        world.set(0, 0, 0, SLIME);
        world.set(3, 1, 0, WATER);
        FastPlayer up = bounces(0.6);
        assertFalse(misses(up, 3, 1, 0));
        assertTrue(misses(up, 3, 9, 0));
        for (int y = 0; y < 12; y++) {
            for (int z = -10; z < 20; z++) {
                world.set(2, y, z, STONE);
            }
        }
        assertTrue(misses(up, 3, 1, 0));
    }

    @Test
    public void aFallOntoTheFloorBesideWaterMayTouchIt() {
        world.set(0, 0, 0, SLIME);
        for (int x = 1; x < 5; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(5, 0, 0, STONE);
        world.set(5, 1, 0, WATER);
        int touched = 0;
        Random random = new Random(3);
        for (int i = 0; i < 400; i++) {
            FastPlayer from = bounces(0.5 + random.nextDouble() * 0.5);
            Movement189 moves = Movement189.on(world);
            FastPlayer at = from.copy();
            at.yaw = -90.0F + (float) random.nextGaussian() * 5.0F;
            for (int tick = 0; tick < 60; tick++) {
                moves.tick(at, FastMovement.W | FastMovement.SPRINT);
                if (at.posX > 4.7001 && at.posX < 6.2 && Math.abs(at.posZ - 0.5) < 0.79 && at.posY < 1.59) {
                    touched++;
                    assertFalse("tick " + tick + " at " + at.posX, misses(from, 5, 1, 0));
                    break;
                }
                if (at.onGround) {
                    break;
                }
            }
        }
        assertTrue("touched " + touched, touched > 20);
    }

    @Test
    public void aCobwebBesideAWallDoesNotLeadToTheOtherSide() {
        world.set(0, 0, 0, SLIME);
        world.set(1, 2, 0, WEB);
        world.set(3, 1, 0, WATER);
        for (int y = 0; y < 12; y++) {
            for (int z = -10; z < 20; z++) {
                world.set(2, y, z, STONE);
            }
        }
        assertTrue(misses(bounces(0.6), 3, 1, 0));
        world.set(2, 1, 0, WEB);
        world.set(2, 2, 0, WEB);
        assertFalse(misses(bounces(0.6), 3, 1, 0));
    }

    @Test
    public void aFallOutOfACobwebDriftsNoFurtherThanThePlayerCanSteer() {
        world.set(0, 0, 0, STONE);
        world.set(2, 1, 0, WEB);
        world.set(5, -5, 0, STONE);
        world.set(9, -5, 0, STONE);
        assertTrue(ticks(top(0, 0, 0), top(5, -5, 0), -4.0) < JumpProof.NEVER);
        assertEquals(JumpProof.NEVER, ticks(top(0, 0, 0), top(9, -5, 0), -4.0));
    }

    @Test
    public void aPlayerWhoWasCaughtInACobwebLeavesItWithoutSpeed() {
        world.set(0, 0, 0, STONE);
        world.set(3, 1, 0, WEB);
        world.set(6, -1, 0, STONE);
        world.set(7, 0, 0, STONE);
        assertTrue(ticks(top(0, 0, 0), top(6, -1, 0), 0.0) < JumpProof.NEVER);
        assertEquals(JumpProof.NEVER, ticks(top(0, 0, 0), top(7, 0, 0), 1.0));
    }

    @Test
    public void aSecondCobwebIsOnlyEnteredAsHighAsTheFallReachesIt() {
        world.set(0, 0, 0, STONE);
        world.set(2, 1, 0, WEB);
        world.set(8, -5, 0, WEB);
        world.set(9, -5, 0, STONE);
        assertEquals(JumpProof.NEVER, ticks(top(0, 0, 0), top(9, -5, 0), -4.0));
    }

    @Test
    public void aJumpThatIsCutShortByAStepIsNotCountedTooLong() {
        world.set(0, 0, 0, STONE);
        world.set(1, 1, 0, SLAB);
        world.set(2, 1, 0, STONE);
        int ticks = new JumpProof(new FastPlayer(), world).leastTicks(top(0, 0, 0), 1.0, 0.0, top(2, 1, 0), 2.0, false, NODES);
        assertTrue("" + ticks, ticks <= 5);
    }

    private boolean misses(FastPlayer from, int x, int y, int z) {
        return new JumpProof(new FastPlayer(), world).missesWater(from, new double[][]{{x, x + 1.0, z, z + 1.0}}, y, y, 5000);
    }

    private FastPlayer bounces(double up) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, 0.5, 1.0, 0.5, 0.1, up, 0.0, -90.0F);
        out.onGround = true;
        return out;
    }

    private boolean touches(double[][] goal, List<double[]> known) {
        JumpTouch.Places places = new JumpTouch.Places() {
            @Override
            public List<double[]> floors(double[] rect, double height) {
                return known;
            }

            @Override
            public boolean hangs(int x, int y, int z) {
                return false;
            }
        };
        return new JumpProof(JumpProof.EXACT, 0, 0, 0, null, world).mayTouch(tops(-9, 0), 1.0, null, goal, 1.0, false, places, 12, NODES, () -> false);
    }

    private void floor(int first, int last) {
        for (int x = first; x <= last; x++) {
            world.set(x, 0, 0, STONE);
        }
    }

    private static double[][] tops(int first, int last) {
        double[][] out = new double[last - first + 1][];
        for (int x = first; x <= last; x++) {
            out[x - first] = top(x, 0, 0)[0];
        }
        return out;
    }

    private static double[][] top(int x, int y, int z) {
        return new double[][]{STONE.grown(0, x, z)};
    }
}
