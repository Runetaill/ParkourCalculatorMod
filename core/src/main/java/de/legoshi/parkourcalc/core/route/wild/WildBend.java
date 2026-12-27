package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

final class WildBend {

    private static final double DEGREE = Math.PI / 180.0;
    private static final double SLOWEST = 1.0e-7;

    final double[] placeX;
    final double[] placeZ;
    final double[] speedX;
    final double[] speedZ;
    private final double cut;

    WildBend(int most, Movement189 movement) {
        placeX = new double[most];
        placeZ = new double[most];
        speedX = new double[most];
        speedZ = new double[most];
        cut = movement.rules().speedCut;
    }

    void follows(FastPlayer[] at, int end) {
        double onX = 0.0;
        double onZ = 0.0;
        double openX = 1.0;
        double openZ = 1.0;
        double lastX = 1.0;
        double lastZ = 1.0;
        for (int i = end - 1; i >= 0; i--) {
            FastPlayer from = at[i];
            FastPlayer to = at[i + 1];
            double x = to.posX - from.posX;
            double z = to.posZ - from.posZ;
            boolean freeX = to.motionX != 0.0 && Math.abs(x) > SLOWEST;
            boolean freeZ = to.motionZ != 0.0 && Math.abs(z) > SLOWEST;
            double keptX = !freeX || i + 1 < end && Math.abs(to.motionX) < cut ? 0.0 : to.motionX / x;
            double keptZ = !freeZ || i + 1 < end && Math.abs(to.motionZ) < cut ? 0.0 : to.motionZ / z;
            double nextX = openX;
            double nextZ = openZ;
            openX = freeX ? openX : 0.0;
            openZ = freeZ ? openZ : 0.0;
            onX = freeX ? nextX + keptX * onX : 0.0;
            onZ = freeZ ? nextZ + keptZ * onZ : 0.0;
            lastX *= keptX;
            lastZ *= keptZ;
            double pushX = freeX ? x - speed(from.motionX) : 0.0;
            double pushZ = freeZ ? z - speed(from.motionZ) : 0.0;
            if (freeX != freeZ) {
                double yaw = to.yaw * DEGREE;
                double sin = Math.sin(yaw);
                double cos = Math.cos(yaw);
                double headX = to.moveStrafe * cos - to.moveForward * sin;
                double headZ = to.moveForward * cos + to.moveStrafe * sin;
                if (freeX) {
                    pushZ = Math.abs(headX) < 0.1 ? 0.0 : pushX * headZ / headX;
                } else {
                    pushX = Math.abs(headZ) < 0.1 ? 0.0 : pushZ * headX / headZ;
                }
            }
            placeX[i] = -pushZ * DEGREE * onX;
            placeZ[i] = pushX * DEGREE * onZ;
            speedX[i] = -pushZ * DEGREE * lastX;
            speedZ[i] = pushX * DEGREE * lastZ;
        }
    }

    private double speed(double motion) {
        return Math.abs(motion) < cut ? 0.0 : motion;
    }
}
