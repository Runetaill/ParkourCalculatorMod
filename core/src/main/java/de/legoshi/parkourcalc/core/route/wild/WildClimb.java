package de.legoshi.parkourcalc.core.route.wild;

import java.util.SplittableRandom;

final class WildClimb {

    private static final int MOST = 400000;
    private static final int LONGER = 6;
    private static final double WORSE = 0.25;
    private static final double NEARS = 0.05;
    private static final double GAINS = 0.002;

    final WildBlip blip;
    final WildTops.Miss miss;
    final WildArrival from;
    final WildWay way = new WildWay();
    final int most;
    private double least;
    private double stepped = NEARS + GAINS;
    private double now;
    private int runs;

    WildClimb(WildBlip blip, WildTops.Miss miss) {
        this.blip = blip;
        this.miss = miss;
        from = miss.from;
        way.adds(miss.keys, miss.yaws, miss.keys.length);
        most = Math.min(WildWay.MOST, way.size + LONGER);
        now = least = miss.off;
    }

    double now() {
        return now;
    }

    boolean nears() {
        return now < NEARS && now < stepped - GAINS;
    }

    void steps(double off) {
        stepped = now = off;
        least = Math.min(least, off);
    }

    double off() {
        return least;
    }

    double spent() {
        return runs / (double) MOST;
    }

    boolean ends() {
        return runs >= MOST;
    }

    boolean takes(double off, SplittableRandom random) {
        double worse = WORSE * (1.0 - spent()) * -Math.log(1.0 - random.nextDouble());
        runs++;
        if (off > Math.min(WildTops.NEAR, now * (1.0 + worse))) {
            return false;
        }
        now = off;
        least = Math.min(least, off);
        return true;
    }
}
