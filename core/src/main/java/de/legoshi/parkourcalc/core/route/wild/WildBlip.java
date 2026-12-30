package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

final class WildBlip extends WildAim {

    private static final double SAME = 1.0e-6;
    private static final int TRIES = 100000;
    private static final double INSIDE = 2.0e-5;

    final WildTops.Top floor;
    final double stand;
    final double[] past;

    WildBlip(WildTops.Top floor, double stand, double[] on, double[] past) {
        super(floor.height, on, TRIES);
        this.floor = floor;
        this.stand = stand;
        this.past = past;
    }

    @Override
    boolean same(WildAim aim) {
        if (!(aim instanceof WildBlip)) {
            return false;
        }
        WildBlip other = (WildBlip) aim;
        return floor == other.floor && Math.abs(stand - other.stand) < SAME && meets(rect, other.rect) && meets(past, other.past);
    }

    @Override
    WildTops.Top onto(WildTops tops) {
        return tops.lifted(floor, floor.height, stand);
    }

    private static boolean meets(double[] a, double[] b) {
        return Math.min(a[1], b[1]) > Math.max(a[0], b[0]) && Math.min(a[3], b[3]) > Math.max(a[2], b[2]);
    }

    @Override
    boolean crossed(double y, FastPlayer p) {
        return Math.abs(y - stand) < SAME && (p.onGround || p.posY <= height);
    }

    @Override
    boolean holds(FastPlayer p) {
        return p.onGround && Math.abs(p.posY - stand) < SAME && p.posX >= past[0] && p.posX <= past[1] && p.posZ >= past[2] && p.posZ <= past[3];
    }

    @Override
    double misses(double[] at, double[] off, double x, double z, FastPlayer p, FastPlayer free) {
        at[0] = x;
        at[1] = z;
        at[2] = free.posX;
        at[3] = free.posZ;
        double sum = 0.0;
        for (int i = 0; i < WildTops.AXES; i++) {
            double[] in = i < 2 ? rect : past;
            off[i] = outside(at[i], in[i % 2 * 2], in[i % 2 * 2 + 1]);
            sum += off[i] * off[i];
        }
        return Math.sqrt(sum);
    }

    double low(int axis) {
        return (axis < 2 ? rect : past)[axis % 2 * 2] + INSIDE;
    }

    double high(int axis) {
        return (axis < 2 ? rect : past)[axis % 2 * 2 + 1] - INSIDE;
    }

    private double least(double from, double to, int side) {
        return Math.max(rect[side] - from, past[side] - to) + INSIDE;
    }

    private double most(double from, double to, int side) {
        return Math.min(rect[side + 1] - from, past[side + 1] - to) - INSIDE;
    }

    private double lacks(double from, double to, int side) {
        return least(from, to, side) - most(from, to, side);
    }

    double shift(double from, double to, int side) {
        double least = least(from, to, side);
        double most = most(from, to, side);
        return least > most ? (least + most) / 2.0 : Math.max(least, Math.min(most, 0.0));
    }

    double faster(double from, double to, int side) {
        double slow = lacks(from, to, side);
        return slow <= 0.0 ? 0.0 : past[side] - to > rect[side] - from ? slow : -slow;
    }
}
