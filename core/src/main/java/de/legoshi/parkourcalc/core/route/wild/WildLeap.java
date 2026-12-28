package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

final class WildLeap extends WildAim {

    private static final int TRIES = 20000;
    private static final double MOST = 2.0;

    private final WildTops.Top top;

    WildLeap(WildTops.Top top) {
        super(top.height, top.rect, TRIES);
        this.top = top;
    }

    @Override
    boolean same(WildAim other) {
        return other instanceof WildLeap && ((WildLeap) other).top == top;
    }

    @Override
    WildTops.Top onto(WildTops tops) {
        return top.reached ? null : top;
    }

    @Override
    boolean isTired() {
        return spent > MOST;
    }

    @Override
    double misses(double[] at, double[] off, double x, double z, FastPlayer p, FastPlayer free) {
        return top.misses(at, off, x, z, p, free);
    }

    @Override
    boolean holds(FastPlayer p) {
        return top.holds(p);
    }
}
