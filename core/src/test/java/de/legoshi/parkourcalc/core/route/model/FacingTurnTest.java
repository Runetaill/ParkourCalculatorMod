package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FacingTurnTest {

    @Test
    public void theLeastTurnIsTheRemainderBitForBit() {
        double[] edges = {0.0, -0.0, 180.0, -180.0, 360.0, -360.0, 540.0, -540.0, 720.0, Math.nextUp(180.0), Math.nextDown(540.0), Double.NaN};
        for (double turn : edges) {
            assertEquals(Double.doubleToLongBits(Math.IEEEremainder(turn, 360.0)), Double.doubleToLongBits(FacingTurn.least(turn)));
        }
        Random random = new Random(5L);
        for (int i = 0; i < 300_000; i++) {
            double turn = (random.nextDouble() - 0.5) * (i % 2 == 0 ? 1300.0 : 5000.0);
            assertEquals(Double.doubleToLongBits(Math.IEEEremainder(turn, 360.0)), Double.doubleToLongBits(FacingTurn.least(turn)));
        }
    }

    @Test
    public void aTurnGoesTheShortWayAndEndsOnTheSameDirection() {
        Random random = new Random(3L);
        for (int i = 0; i < 200_000; i++) {
            float facing = (random.nextFloat() - 0.5f) * 2000f;
            float target = (random.nextFloat() - 0.5f) * 1000f;
            float turn = FacingTurn.to(facing, target);
            float got = facing + turn;
            assertTrue(facing + " to " + target + " turns " + turn, Math.abs(turn) <= 180.02f);
            assertEquals(0.0, Math.IEEEremainder((double) got - target, 360.0), 3.0 * FacingTurn.CELL);
        }
    }

    @Test
    public void aTurnWithoutAWrapPushesExactlyLikeTheTarget() {
        Random random = new Random(5L);
        for (int i = 0; i < 200_000; i++) {
            float facing = (random.nextFloat() - 0.5f) * 360f;
            float target = Math.max(-180f, Math.min(180f, facing + (random.nextFloat() - 0.5f) * 300f));
            assertTrue(facing + " to " + target, Math.abs(target - facing) > 180f || FacingTurn.pushesAlike(facing + FacingTurn.to(facing, target), target));
        }
    }

    @Test
    public void aTurnAcrossTheBackPushesLikeTheTargetExceptOnACellEdge() {
        assertTrue(FacingTurn.pushesAlike(-129.33992f + FacingTurn.to(-129.33992f, 229.303513f), 229.303513f));
        Random random = new Random(9L);
        int edges = 0;
        for (int i = 0; i < 100_000; i++) {
            float facing = 91f + random.nextFloat() * 88f;
            float target = -91f - random.nextFloat() * 88f;
            edges += FacingTurn.pushesAlike(facing + FacingTurn.to(facing, target), target) ? 0 : 1;
            edges += FacingTurn.pushesAlike(target + FacingTurn.to(target, facing), facing) ? 0 : 1;
        }
        assertTrue(edges + " of 200000 miss the cell", edges < 1000);
    }

    @Test
    public void unwoundFacingsTurnTheShortWayToTheSameDirections() {
        float[] yaws = {30f, 729.3f, 701.37f, -171.2f, -160.3f, -900.4f, -889.7f};
        float[] out = FacingTurn.unwound(10f, yaws);
        float before = 10f;
        for (int i = 0; i < yaws.length; i++) {
            assertTrue(before + " to " + out[i], Math.abs(out[i] - before) <= 180.02f);
            assertEquals(out[i] + " like " + yaws[i], 0.0, Math.IEEEremainder((double) out[i] - yaws[i], 360.0), 3.0 * FacingTurn.CELL);
            before = out[i];
        }
        assertEquals(30f, out[0], 0f);
        float[] near = {-20f, 90f, 200f, 210f};
        assertArrayEquals(near, FacingTurn.unwound(10f, near), 0f);
    }

    @Test
    public void aSpinOfTheOldRowsStaysWhereItWas() {
        float[] old = {-1125f, -1127f, -47.4f, -45.3f, -44f};
        int[] spins = FacingTurn.spins(-1120f, old);
        assertArrayEquals(new int[]{2}, spins);
        assertArrayEquals(old, FacingTurn.followed(-1120f, old, spins, 5), 0f);
        float[] shorter = Arrays.copyOfRange(old, 1, 5);
        assertArrayEquals(shorter, FacingTurn.followed(-1120f, shorter, spins, 5), 0f);
    }

    @Test
    public void noSpinIsAddedToThoseOfTheOldRows() {
        float[] twice = {-1127f, -47.4f, -1127f, -1125f, -1124f};
        assertEquals(1, FacingTurn.spins(-1120f, FacingTurn.followed(-1120f, twice, new int[]{1}, 5)).length);
        assertArrayEquals(FacingTurn.followed(-1120f, twice), FacingTurn.followed(-1120f, twice, new int[0], 5), 0f);
    }

    @Test
    public void aWholeTurnKeepsItsSpinAndPushesLikeTheTargetExceptOnACellEdge() {
        assertEquals(1117f, FacingTurn.whole(-1074.7256f, 42.26727f), 0.01f);
        Random random = new Random(3L);
        int edges = 0;
        for (int i = 0; i < 100_000; i++) {
            float facing = random.nextFloat() * -1500f - 300f;
            float target = random.nextFloat() * 90f;
            edges += FacingTurn.pushesAlike(facing + FacingTurn.whole(facing, target), target) ? 0 : 1;
        }
        assertTrue(edges + " of 100000 miss the cell", edges < 500);
    }

    @Test
    public void rowsAWholeTurnFurtherStillPushTheSameWay() {
        float[] rows = {-6570.0f, -6570.0f};
        for (int turns = -20; turns <= 20; turns++) {
            float before = -6500.0f + 360.0f * turns;
            assertTrue("turns " + turns, FacingTurn.pushesAlike(FacingTurn.turned(before, rows[0]), rows[0]));
            for (float yaw : FacingTurn.turned(before, rows)) assertTrue("turns " + turns, FacingTurn.pushesAlike(yaw, rows[0]));
            for (float yaw : FacingTurn.turned(before, rows, new int[0], rows.length)) assertTrue("turns " + turns, FacingTurn.pushesAlike(yaw, rows[0]));
        }
    }
}
