package de.legoshi.parkourcalc.core.route.hop;

import org.junit.Test;

import java.util.Random;
import java.util.stream.IntStream;

import static org.junit.Assert.assertArrayEquals;

public class ReachCellsTest {

    @Test
    public void everyPlaceNearARectIsNamedOnceInTheOrderItCame() {
        Random random = new Random(7);
        for (double reach : new double[]{0.0, 1.5}) {
            ReachCells cells = new ReachCells(reach);
            double[][] all = new double[400][];
            for (int i = 0; i < all.length; i++) {
                all[i] = rect(random);
                cells.adds(all[i]);
            }
            for (int i = 0; i < 300; i++) {
                double[] at = rect(random);
                int[] near = IntStream.range(0, all.length).filter(k -> shares(all[k], at, reach)).toArray();
                assertArrayEquals(near, cells.around(at));
            }
        }
    }

    private static double[] rect(Random random) {
        double x = random.nextDouble() * 60.0 - 30.0;
        double z = random.nextDouble() * 60.0 - 30.0;
        return new double[]{x, x + random.nextDouble() * 3.0, z, z + random.nextDouble() * 3.0};
    }

    private static boolean shares(double[] kept, double[] at, double reach) {
        return Math.floor(kept[0]) <= Math.floor(at[1] + reach) && Math.floor(kept[1]) >= Math.floor(at[0] - reach)
                && Math.floor(kept[2]) <= Math.floor(at[3] + reach) && Math.floor(kept[3]) >= Math.floor(at[2] - reach);
    }
}
