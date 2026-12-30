package de.legoshi.parkourcalc.core.route.far;

final class StepReachNeed {

    private static final double JUMP = 0.42;
    private static final double GRAVITY = 0.08;
    private static final double DRAG = 0.98;
    private static final int MOST_TICKS = 200;
    private static final double ALONG = 0.7;

    private StepReachNeed() {
    }

    static double of(StepMap.Step step) {
        return of(step.edge, step.to);
    }

    static double of(StepLand.Node from, StepLand.Node to) {
        double x = apart(from.region[0], from.region[1], to.region[0], to.region[1]);
        double z = apart(from.region[2], from.region[3], to.region[2], to.region[3]);
        return Math.hypot(x, z) / ticks(to.height - from.height);
    }

    static boolean alongside(StepMap.Step one, StepMap.Step other) {
        double x = one.to.x - one.edge.x;
        double z = one.to.z - one.edge.z;
        double x2 = other.to.x - other.edge.x;
        double z2 = other.to.z - other.edge.z;
        return x * x2 + z * z2 >= ALONG * Math.hypot(x, z) * Math.hypot(x2, z2);
    }

    static int ticks(double up) {
        double height = 0.0;
        double speed = JUMP;
        int ticks = 0;
        while (ticks < MOST_TICKS && (speed > 0.0 || height >= up)) {
            height += speed;
            speed = (speed - GRAVITY) * DRAG;
            ticks++;
        }
        return Math.max(1, ticks);
    }

    private static double apart(double low, double high, double otherLow, double otherHigh) {
        return Math.max(0.0, Math.max(otherLow - high, low - otherHigh));
    }
}
