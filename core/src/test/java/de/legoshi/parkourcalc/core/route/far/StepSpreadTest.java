package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;

public class StepSpreadTest {
    @Test
    public void theTicksLeftBehindABounceAreTheFewestItsSpeedAllows() {
        Random random = new Random(7L);
        for (int round = 0; round < 200; round++) {
            StepSpread.Reach reach = new StepSpread.Reach(1, new int[]{0}, 1);
            List<double[]> known = new ArrayList<>();
            for (int i = 0; i < 40; i++) {
                double need = random.nextInt(12) / 10.0;
                double after = random.nextInt(30);
                reach.adds(0, need, after, -1);
                known.add(new double[]{need, after});
                for (int speed = -1; speed < 13; speed++) {
                    assertEquals(fewest(known, speed / 10.0), reach.beyond(0, speed / 10.0), 0.0);
                }
            }
        }
    }

    private static double fewest(List<double[]> known, double speed) {
        double out = StepMap.UNKNOWN;
        for (double[] each : known) {
            out = each[0] <= speed ? Math.min(out, each[1]) : out;
        }
        return out;
    }
}
