package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import java.util.Arrays;
import java.util.SplittableRandom;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;

public class StepEditTest {

    private static final int LONGEST = 40;

    @Test
    public void changesAlwaysLeaveAPlayableFlight() {
        StepEdit edit = new StepEdit(new SplittableRandom(1L), LONGEST);
        for (int ticks = 1; ticks <= LONGEST + 10; ticks++) {
            int[] keys = new int[ticks];
            float[] yaws = new float[ticks];
            Arrays.fill(keys, 1);
            Arrays.fill(yaws, 170.0F);
            for (int i = 0; i < 500; i++) {
                edit.of(keys, yaws);
                assertTrue(edit.ticks >= 1 && edit.ticks <= LONGEST);
                for (int t = 0; t < edit.ticks; t++) {
                    assertTrue(Math.abs(edit.yaws[t]) < 1000.0F);
                }
            }
            int[] same = new int[ticks];
            Arrays.fill(same, 1);
            assertArrayEquals(same, keys);
        }
    }
}
