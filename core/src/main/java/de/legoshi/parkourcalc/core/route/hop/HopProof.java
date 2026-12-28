package de.legoshi.parkourcalc.core.route.hop;

import java.util.Arrays;

final class HopProof {

    private static final double NONE = Double.POSITIVE_INFINITY;

    int home;
    double push = NONE;
    int count;
    int[] side = new int[8];
    int[] tick = new int[8];
    double[] limit = new double[8];
    boolean open;
    double least;

    HopProof(double least) {
        this.least = least;
    }

    void add(int s, int t, double least) {
        for (int k = 0; k < count; k++) {
            if (side[k] == s && tick[k] == t) {
                limit[k] = Math.max(limit[k], least);
                return;
            }
        }
        if (count == side.length) {
            side = Arrays.copyOf(side, 2 * count);
            tick = Arrays.copyOf(tick, 2 * count);
            limit = Arrays.copyOf(limit, 2 * count);
        }
        side[count] = s;
        tick[count] = t;
        limit[count++] = least;
    }

    void needs(int h, double p) {
        if (h > home) {
            home = h;
            push = p;
        } else if (h == home) {
            push = Math.min(push, p);
        }
    }

    boolean holds(double[] room, int n) {
        for (int k = 0; k < count; k++) {
            if (room[side[k] * n + tick[k]] < limit[k]) {
                return false;
            }
        }
        return true;
    }

    boolean allows(HopNode next) {
        return next.push <= push && next.side < 0 && next.flow == null;
    }
}
