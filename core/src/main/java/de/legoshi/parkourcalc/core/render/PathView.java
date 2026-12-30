package de.legoshi.parkourcalc.core.render;

public final class PathView {

    private final double[][] planes = new double[6][];

    public PathView(float[] projection, float[] modelView) {
        double[][] eye = new double[4][];
        for (int row = 0; row < 4; row++) {
            eye[row] = new double[]{modelView[row], modelView[4 + row], modelView[8 + row], modelView[12 + row]};
        }
        double[][] clip = new double[4][4];
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 4; col++) {
                for (int k = 0; k < 4; k++) clip[row][col] += projection[4 * k + row] * eye[k][col];
            }
        }
        for (int axis = 0; axis < 3; axis++) {
            planes[2 * axis] = combined(clip[3], clip[axis], 1.0);
            planes[2 * axis + 1] = combined(clip[3], clip[axis], -1.0);
        }
    }

    private static double[] combined(double[] w, double[] axis, double sign) {
        double[] plane = new double[4];
        for (int i = 0; i < 4; i++) plane[i] = w[i] + sign * axis[i];
        return plane;
    }

    public boolean sees(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        for (double[] p : planes) {
            double farthest = p[0] * (p[0] > 0 ? maxX : minX) + p[1] * (p[1] > 0 ? maxY : minY) + p[2] * (p[2] > 0 ? maxZ : minZ) + p[3];
            if (farthest < 0) return false;
        }
        return true;
    }
}
