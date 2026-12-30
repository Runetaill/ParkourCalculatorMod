package de.legoshi.parkourcalc.core.route.far;

import java.util.Arrays;

final class StepHeights {

    private static final int PARTS = 64;

    private final double[] all;
    private final double low;
    private final int[] from;

    StepHeights(double[] sorted) {
        this.all = sorted;
        this.low = sorted.length == 0 ? 0.0 : Math.floor(sorted[0]);
        this.from = new int[sorted.length == 0 ? 0 : (int) ((sorted[sorted.length - 1] - low) * PARTS) + 1];
        for (int part = 0, i = 0; part < from.length; part++) {
            while (sorted[i] < low + (double) part / PARTS) {
                i++;
            }
            from[part] = i;
        }
    }

    int count() {
        return all.length;
    }

    double[] between(int from, int to) {
        return Arrays.copyOfRange(all, from, to);
    }

    int first(double least, boolean same) {
        double part = (least - low) * PARTS;
        int out = part < 0.0 || all.length == 0 ? 0 : part >= from.length ? all.length : from[(int) part];
        while (out > 0 && isPast(out - 1, least, same)) {
            out--;
        }
        while (out < all.length && !isPast(out, least, same)) {
            out++;
        }
        return out;
    }

    private boolean isPast(int i, double least, boolean same) {
        return all[i] > least || same && all[i] == least;
    }
}
