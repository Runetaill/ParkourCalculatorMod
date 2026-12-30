package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;

final class StepOdds {

    private static final double RISK = 60.0;
    private static final double SURE = 6.0;
    private static final double MOST = 300.0;
    private static final double MOST_THROUGH_WATER = 1500.0;
    private static final double FAR_THROUGH_WATER = 5.0;
    private static final double MOST_MISSED = 1200.0;
    private static final double[] MISSED = {1.0, 6.0, 8.0, 16.0, 28.0};
    private static final double LEVEL_REACH = 4.3;
    private static final double PER_BLOCK_UP = 0.75;
    private static final double PER_BLOCK_DOWN = 0.35;
    private static final double THROUGH_WATER = 2.65;
    private static final double PER_BLOCK_THROUGH_WATER = 0.46;
    private static final double INTO_WATER = 2.11;

    private static final double[] DRY_AFTER_A_MISS = {0.17, 0.21, 0.15, 0.08, 0.04};
    private static final double[] HANGING_AFTER_A_MISS = {0.15, 0.27, 0.08, 0.05, 0.04};
    private static final double[] WET_AFTER_A_MISS = {0.04, 0.08, 0.09, 0.04, 0.04};

    private StepOdds() {
    }

    static double price(StepMap.Step step) {
        double lands = lands(step);
        boolean far = step.swims && !step.from.slime && HopRects.gap(step.from.rects, step.to.rects) >= FAR_THROUGH_WATER;
        return Math.min(far ? MOST_THROUGH_WATER : MOST, Math.max(0.0, RISK * (1.0 - lands) / lands - SURE));
    }

    static double missed(StepMap.Step step, int times) {
        double lands = step.legs.isEmpty() ? lands(step) : RISK / (RISK + SURE + step.risk());
        return Math.min(MOST_MISSED, RISK * (1.0 - lands) / lands * MISSED[Math.min(times, MISSED.length - 1)]);
    }

    static double tried(StepMap.Step step) {
        double[] later = step.from.swims() || step.to.swims() ? WET_AFTER_A_MISS : step.from.hangs() || step.to.hangs() ? HANGING_AFTER_A_MISS : DRY_AFTER_A_MISS;
        double lands = Math.min(lands(step), later[(int) Math.max(0.0, Math.min(later.length - 1, Math.floor(margin(step)) + 3.0))]);
        return Math.min(MOST_MISSED, RISK * (1.0 - lands) / lands);
    }

    private static double margin(StepMap.Step step) {
        double up = step.to.height - step.from.height;
        double reach = LEVEL_REACH - PER_BLOCK_UP * Math.max(up, 0.0) + PER_BLOCK_DOWN * Math.pow(Math.max(-up, 0.0), 0.8);
        return HopRects.gap(step.from.rects, step.to.rects) - reach;
    }

    static double lands(StepMap.Step step) {
        double up = step.to.height - step.from.height;
        double gap = HopRects.gap(step.from.rects, step.to.rects);
        double margin = margin(step);
        double sum = 0.70 - 0.63 * Math.max(-3.0, Math.min(2.0, margin)) + 0.28 * Math.max(0.0, margin + 0.5);
        sum += 0.69 * Math.max(0.0, up - 0.6) - 0.81 * Math.max(0.0, up - 1.3) - 0.10 * Math.max(0.0, -up - 2.0);
        sum -= step.from.slime ? 1.48 : 0.0;
        sum -= step.from.swims() ? 2.23 : 0.0;
        sum -= step.to.swims() ? 1.60 : 0.0;
        sum -= step.swims ? THROUGH_WATER + PER_BLOCK_THROUGH_WATER * gap - (step.to.swims() || step.to.dips() ? INTO_WATER : 0.0) : 0.0;
        sum -= step.from.hangs() ? 0.95 : 0.0;
        sum -= step.to.hangs() ? 0.72 : 0.0;
        sum -= step.doors.isEmpty() ? 0.0 : 0.25;
        return 1.0 / (1.0 + Math.exp(-sum));
    }
}
