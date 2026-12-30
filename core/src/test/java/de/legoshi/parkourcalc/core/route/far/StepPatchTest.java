package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import java.util.Random;
import java.util.function.BiFunction;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepPatchTest {

    private static final double WIDE = 40.0;

    private final Random random = new Random(7L);
    private final StepPatch.Grid grid = new StepPatch.Grid(0.0, WIDE, 0.0, WIDE, 0.0);

    @Test
    public void aPackedPatchAnswersLikeTheWholeOne() {
        for (int i = 0; i < 300; i++) {
            StepPatch whole = patch(1 + random.nextInt(3));
            StepPatch packed = whole.packed();
            StepPatch other = patch(1 + random.nextInt(4));
            double[] rect = rect();
            assertEquals(whole.meets(rect), packed.meets(rect));
            assertEquals(whole.meets(other), packed.meets(other));
            assertEquals(other.meets(whole), other.meets(packed));
            assertEquals(whole.meets(other), packed.meets(other.packed()));
            same(whole, packed.copy());
            same(change(other, whole, StepPatch::add), change(other, packed, StepPatch::add));
            same(change(other, whole, StepPatch::keep), change(other, packed, StepPatch::keep));
            same(change(other, whole, StepPatch::drop), change(other, packed, StepPatch::drop));
        }
    }

    @Test
    public void anEmptyPatchStaysEmptyWhenPacked() {
        StepPatch packed = new StepPatch(grid).packed();
        assertFalse(packed.meets(patch(3)));
        same(new StepPatch(grid), change(patch(3), packed, StepPatch::keep));
    }

    @Test
    public void aPatchInAReusedArrayIsTheSameAsInAFreshOne() {
        for (int i = 0; i < 200; i++) {
            long seed = random.nextLong();
            StepPatch fresh = grown(seed);
            for (int k = 0; k < 40; k++) {
                StepPatch full = patch(4).around();
                full.widen(true, null);
                full.ends();
            }
            StepPatch reused = grown(seed);
            same(fresh, reused);
            reused.ends();
            assertTrue(reused.empty());
            reused.add(new double[]{1.0, 2.0, 1.0, 2.0}, false);
            same(new StepPatch(grid).add(new double[]{1.0, 2.0, 1.0, 2.0}, false), reused);
        }
    }

    private StepPatch grown(long seed) {
        random.setSeed(seed);
        StepPatch out = patch(2);
        for (int i = 0; i < 6; i++) {
            out.widen(i % 2 == 0, null);
            StepPatch met = out.copy().keep(patch(3)).both(patch(3));
            out.add(patch(1)).drop(met);
        }
        return out.packed();
    }

    private static StepPatch change(StepPatch from, StepPatch by, BiFunction<StepPatch, StepPatch, StepPatch> how) {
        return how.apply(from.copy(), by);
    }

    private void same(StepPatch one, StepPatch other) {
        for (double x = StepPatch.SIZE / 2.0; x < WIDE; x += 4.0 * StepPatch.SIZE) {
            for (double z = StepPatch.SIZE / 2.0; z < WIDE; z += StepPatch.SIZE) {
                double[] cell = {x, x, z, z};
                assertEquals(one.meets(cell), other.meets(cell));
            }
        }
    }

    private StepPatch patch(int rects) {
        StepPatch out = new StepPatch(grid);
        for (int i = 0; i < rects; i++) {
            out.add(rect(), false);
        }
        return out;
    }

    private double[] rect() {
        double x = random.nextDouble() * (WIDE - 6.0);
        double z = random.nextDouble() * (WIDE - 6.0);
        return new double[]{x, x + 6.0 * random.nextDouble(), z, z + 6.0 * random.nextDouble()};
    }
}
