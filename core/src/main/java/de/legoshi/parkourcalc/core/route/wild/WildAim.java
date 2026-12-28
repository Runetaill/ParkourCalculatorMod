package de.legoshi.parkourcalc.core.route.wild;

abstract class WildAim extends WildTops.Top {

    final int tries;
    double spent;
    int lost;

    WildAim(double height, double[] rect, int tries) {
        super(height, rect, false);
        this.tries = tries;
    }

    boolean isTired() {
        return false;
    }

    abstract boolean same(WildAim other);

    abstract WildTops.Top onto(WildTops tops);
}
