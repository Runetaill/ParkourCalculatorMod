package de.legoshi.parkourcalc.core.route.model;

public final class Far {

    private static final double CLIMBS = 6.0;
    private static final double FALLS = 1.0;

    private Far() {
    }

    public static double of(double x, double z) {
        return Math.sqrt(x * x + z * z);
    }

    public static double climbs(double up, double down) {
        return CLIMBS * Math.max(0.0, up) + FALLS * Math.max(0.0, down);
    }
}
