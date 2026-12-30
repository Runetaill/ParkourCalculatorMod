package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.Arrays;

final class WildPlace {

    private static final int SIDES = 16;
    private static final double STILL = 0.03;
    private static final double FAST = 0.13;
    private static final double COASTS = 7.0;
    private static final double GAINS = 0.002;
    private static final double ASLANT = Math.sqrt(2.0) - 1.0;
    private static final double[] X = new double[SIDES];
    private static final double[] Z = new double[SIDES];

    static {
        for (int i = 0; i < SIDES; i++) {
            X[i] = Math.cos(i * 2.0 * Math.PI / SIDES);
            Z[i] = Math.sin(i * 2.0 * Math.PI / SIDES);
        }
    }

    int tries;
    private final WildArrival[] soonest = new WildArrival[17];
    private final WildArrival[] furthest = new WildArrival[SIDES];
    private final double[] reached = new double[SIDES];

    WildPlace() {
        Arrays.fill(reached, Double.NEGATIVE_INFINITY);
    }

    static int floor(double at) {
        int down = (int) at;
        return at < down ? down - 1 : down;
    }

    static long of(FastPlayer p) {
        long height = floor(p.posY * 16.0 + 0.5) + 0x8000L;
        long kind = p.onGround ? 1L : p.inWater ? 2L : 3L;
        return (floor(p.posX) & 0xFFFFFL) << 42 | (floor(p.posZ) & 0xFFFFFL) << 22 | (height & 0xFFFFFL) << 2 | kind;
    }

    boolean wants(FastPlayer p, int tick) {
        WildArrival same = soonest[way(p)];
        if (same == null || same.tick > tick) {
            return true;
        }
        for (int i = 0; p.onGround && i < SIDES; i++) {
            if (reached[i] < reach(p, i) - GAINS) {
                return true;
            }
        }
        return false;
    }

    void put(WildArrival next) {
        FastPlayer p = next.player;
        next.place = this;
        int way = way(p);
        WildArrival[] old = new WildArrival[SIDES + 1];
        if (soonest[way] == null || soonest[way].tick > next.tick) {
            old[SIDES] = soonest[way];
            soonest[way] = next;
        }
        for (int i = 0; p.onGround && i < SIDES; i++) {
            double reach = reach(p, i);
            if (reached[i] < reach - GAINS) {
                old[i] = furthest[i];
                furthest[i] = next;
                reached[i] = reach;
            }
        }
        for (WildArrival one : old) {
            if (one != null && !holds(soonest, one) && !holds(furthest, one)) {
                one.dropped = true;
            }
        }
    }

    private static boolean holds(WildArrival[] all, WildArrival one) {
        for (WildArrival kept : all) {
            if (kept == one) {
                return true;
            }
        }
        return false;
    }

    private static double reach(FastPlayer p, int side) {
        return (p.posX + COASTS * p.motionX) * X[side] + (p.posZ + COASTS * p.motionZ) * Z[side];
    }

    private static int way(FastPlayer p) {
        double speed = p.motionX * p.motionX + p.motionZ * p.motionZ;
        return speed < STILL * STILL ? 0 : 1 + side(p.motionX, p.motionZ) + (speed > FAST * FAST ? 8 : 0);
    }

    private static int side(double x, double z) {
        if (Math.abs(z) < ASLANT * Math.abs(x)) {
            return x > 0.0 ? 4 : 0;
        }
        if (Math.abs(x) < ASLANT * Math.abs(z)) {
            return z > 0.0 ? 6 : 2;
        }
        return z > 0.0 ? x > 0.0 ? 5 : 7 : x > 0.0 ? 3 : 1;
    }
}
