package de.legoshi.parkourcalc.core.route.wild;

import java.util.SplittableRandom;

final class WildClimb {

    private static final int LONGER = 6;
    private static final double WORSE = 0.5;
    private static final double WEB_WORSE = 0.5;
    private static final double WEB_NEARLY_WORSE = 0.1;
    private static final double WEB_COOLS = 0.5;
    private static final double LOST = 0.4;
    private static final double SOON = 0.05;
    private static final double NEARS = 0.05;
    private static final double GAINS = 0.002;

    final WildAim aim;
    final WildTops.Miss miss;
    final WildArrival from;
    final WildWay way = new WildWay();
    final int most;
    private double least;
    private double stepped = NEARS + GAINS;
    private double now;
    private int runs;
    private final double worse;
    private final double cools;

    WildClimb(WildAim aim, WildTops.Miss miss, boolean nearly) {
        boolean web = aim instanceof WildWeb;
        worse = web ? nearly ? WEB_NEARLY_WORSE : WEB_WORSE : WORSE;
        cools = web ? WEB_COOLS : 1.0;
        this.aim = aim;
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
        return isLost() ? 1.0 : runs / (double) aim.tries;
    }

    boolean ends() {
        return runs >= aim.tries || isLost();
    }

    private boolean isLost() {
        return aim instanceof WildBlip && least > LOST && runs >= SOON * aim.tries;
    }

    boolean takes(double off, SplittableRandom random) {
        double worse = this.worse * (1.0 - cools * spent()) * -Math.log(1.0 - random.nextDouble());
        runs++;
        if (off > Math.min(WildTops.NEAR, now * (1.0 + worse))) {
            return false;
        }
        now = off;
        least = Math.min(least, off);
        return true;
    }
}
