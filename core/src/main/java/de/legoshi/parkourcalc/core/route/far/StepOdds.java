package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;

final class StepOdds {

    private static final double RISK = 60.0;
    private static final double SURE = 6.0;
    private static final double MOST = 300.0;
    private static final double LEVEL_REACH = 4.3;
    private static final double PER_BLOCK_UP = 0.75;
    private static final double PER_BLOCK_DOWN = 0.35;

    private StepOdds() {
    }

    static double price(StepMap.Step step) {
        double lands = lands(step);
        return Math.min(MOST, Math.max(0.0, RISK * (1.0 - lands) / lands - SURE));
    }

    static double lands(StepMap.Step step) {
        double up = step.to.height - step.from.height;
        double reach = LEVEL_REACH - PER_BLOCK_UP * Math.max(up, 0.0) + PER_BLOCK_DOWN * Math.pow(Math.max(-up, 0.0), 0.8);
        double margin = HopRects.gap(step.from.rects, step.to.rects) - reach;
        double sum = 0.70 - 0.63 * Math.max(-3.0, Math.min(2.0, margin)) + 0.28 * Math.max(0.0, margin + 0.5);
        sum += 0.69 * Math.max(0.0, up - 0.6) - 0.81 * Math.max(0.0, up - 1.3) - 0.10 * Math.max(0.0, -up - 2.0);
        sum -= step.from.slime ? 1.48 : 0.0;
        sum -= step.swims || step.from.swims() || step.to.swims() || step.to.dips() ? 2.23 : 0.0;
        sum -= step.to.swims() ? 1.60 : 0.0;
        sum -= step.from.hangs() ? 0.95 : 0.0;
        sum -= step.to.hangs() ? 0.72 : 0.0;
        sum -= step.doors.isEmpty() ? 0.0 : 0.25;
        return 1.0 / (1.0 + Math.exp(-sum));
    }
}
