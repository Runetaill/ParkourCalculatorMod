package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RowsMeetTest {

    private static final int TICKS = 7;
    private static final int WIDE = 4;
    private static final double UNDER = 6.0e-7;

    private final double[][] moves = new double[TICKS * WIDE + 1][];
    private final double[] miss = new double[4];

    @Test
    public void findsTheClosestFourMoves() {
        Random random = new Random(5);
        int found = 0;
        for (int k = 0; k < 150; k++) {
            RowsMeet meet = begin(random, 6.0e-6);
            int[] parts = meet.search(miss, 0, UNDER, false);
            double least = least(new double[4], 0, 4);
            if (least >= UNDER) {
                assertNull(parts);
                continue;
            }
            assertNotNull(parts);
            assertEquals(least, off(sum(meet, parts)), 1.0e-15);
            found++;
        }
        assertTrue("found " + found, found > 10);
    }

    @Test
    public void aFifthMoveLandsMore() {
        Random random = new Random(6);
        int four = 0;
        int five = 0;
        for (int k = 0; k < 150; k++) {
            if (begin(random, 2.0e-5).search(miss, 0, UNDER, false) != null) four++;
            RowsMeet meet = again();
            int[] parts = meet.search(miss, 0, UNDER, true);
            if (parts == null) continue;
            five++;
            assertTrue(off(sum(meet, parts)) < UNDER);
        }
        assertTrue(four + " and " + five, five > 2 * four);
    }

    private RowsMeet begin(Random random, double size) {
        for (int i = 1; i < moves.length; i++) {
            moves[i] = new double[4];
            for (int j = 0; j < 4; j++) moves[i][j] = size * (2.0 * random.nextDouble() - 1.0);
        }
        for (int j = 0; j < 4; j++) miss[j] = size * (2.0 * random.nextDouble() - 1.0);
        return again();
    }

    private RowsMeet again() {
        RowsMeet meet = RowsMeet.own();
        meet.begin(moves.length - 1, 0);
        for (int i = 1; i < moves.length; i++) assertEquals(i, meet.add((i - 1) / WIDE, moves[i]));
        return meet;
    }

    private double least(double[] at, int tick, int more) {
        double best = off(at);
        if (more == 0) return best;
        for (int t = tick; t < TICKS; t++) {
            for (int i = 1 + t * WIDE; i <= (t + 1) * WIDE; i++) {
                double[] next = at.clone();
                for (int j = 0; j < 4; j++) next[j] += moves[i][j];
                best = Math.min(best, least(next, t + 1, more - 1));
            }
        }
        return best;
    }

    private double[] sum(RowsMeet meet, int[] parts) {
        double[] at = new double[4];
        boolean[] used = new boolean[TICKS];
        for (int part : parts) {
            if (part == 0) continue;
            assertTrue(!used[meet.tick(part)]);
            used[meet.tick(part)] = true;
            for (int j = 0; j < 4; j++) at[j] += moves[part][j];
        }
        return at;
    }

    private double off(double[] at) {
        double most = 0.0;
        for (int j = 0; j < 4; j++) most = Math.max(most, (j < 2 ? 1.0 : 0.5) * Math.abs(miss[j] - at[j]));
        return most;
    }
}
