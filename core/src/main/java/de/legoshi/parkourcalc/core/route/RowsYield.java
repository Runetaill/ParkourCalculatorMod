package de.legoshi.parkourcalc.core.route;

final class RowsYield {

    private static final double TICKS = 2.0;
    private static final double NANOS = 7.0e8;
    private static final double LASTS_NANOS = 2.0e10;

    private double ticks;
    private double nanos;
    private volatile double rate = TICKS / NANOS;

    synchronized void adds(int saved, long spent) {
        double kept = Math.exp(-spent / LASTS_NANOS);
        ticks = ticks * kept + saved;
        nanos = nanos * kept + spent;
        rate = (ticks + TICKS) / (nanos + NANOS);
    }

    double over(RowsYield other, double most) {
        return Math.max(1.0, Math.min(most, rate / other.rate));
    }
}
