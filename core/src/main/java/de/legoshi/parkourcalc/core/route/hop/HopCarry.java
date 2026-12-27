package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

public final class HopCarry {

    private static final double EDGE = 1.0e-9;
    private static final int TURNS = 7;

    final double far;
    final double[][] sides;

    public HopCarry(double far, double wide, double[] pad, boolean west, boolean north) {
        this.far = far;
        this.sides = new double[TURNS][];
        for (int turn = 0; turn < TURNS; turn++) {
            double angle = 0.5 * Math.PI * turn / (TURNS - 1);
            double x = turn == TURNS - 1 ? 0.0 : west ? -Math.cos(angle) : Math.cos(angle);
            double z = turn == 0 ? 0.0 : north ? -Math.sin(angle) : Math.sin(angle);
            sides[turn] = new double[]{x, z, x * pad[west ? 0 : 1] + z * pad[north ? 2 : 3] + wide};
        }
    }

    boolean holds(FastPlayer p) {
        for (double[] side : sides) {
            if (side[0] * (p.posX + far * p.motionX) + side[1] * (p.posZ + far * p.motionZ) > side[2] + EDGE) {
                return false;
            }
        }
        return true;
    }

    HopShade on(HopShade shade) {
        double[] flat = sides[0];
        double[] deep = sides[TURNS - 1];
        double[] slant = sides[TURNS / 2];
        double both = slant[2] / Math.abs(slant[0]);
        HopShade out = heading(shade, 0, flat[0], flat[2]);
        out = out == null ? null : heading(out, 1, deep[1], deep[2]);
        return out == null ? null : heading(out, slant[0] > 0.0 == slant[1] > 0.0 ? 2 : 3, slant[0], both);
    }

    private HopShade heading(HopShade shade, int way, double sign, double limit) {
        return shade.heading(way, far, sign > 0.0 ? Double.NEGATIVE_INFINITY : -limit, sign > 0.0 ? limit : Double.POSITIVE_INFINITY);
    }
}
