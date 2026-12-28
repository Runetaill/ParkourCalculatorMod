package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

public final class HopCarry {

    private static final double EDGE = 1.0e-9;
    private static final int TURNS = 7;

    final double[][] sides;

    public HopCarry(double far, double wide, double[] pad, boolean west, boolean north) {
        this.sides = new double[TURNS][];
        for (int turn = 0; turn < TURNS; turn++) {
            double[] way = way(turn, west, north);
            sides[turn] = new double[]{way[0], way[1], way[0] * pad[west ? 0 : 1] + way[1] * pad[north ? 2 : 3] + wide, far};
        }
    }

    private HopCarry(double[][] sides) {
        this.sides = sides;
    }

    public static HopCarry around(double[] fars, double[][] takeoffs, boolean west, boolean north, double spare) {
        double[][] sides = new double[fars.length * TURNS][];
        for (int i = 0; i < sides.length; i++) {
            double far = fars[i / TURNS];
            double[] way = way(i % TURNS, west, north);
            double rim = Double.NEGATIVE_INFINITY;
            for (double[] takeoff : takeoffs) {
                rim = Math.max(rim, way[0] * (takeoff[0] + far * takeoff[2]) + way[1] * (takeoff[1] + far * takeoff[3]));
            }
            sides[i] = new double[]{way[0], way[1], rim + spare * (1.0 + far), far};
        }
        return new HopCarry(sides);
    }

    private static double[] way(int turn, boolean west, boolean north) {
        double angle = 0.5 * Math.PI * turn / (TURNS - 1);
        double x = turn == TURNS - 1 ? 0.0 : west ? -Math.cos(angle) : Math.cos(angle);
        double z = turn == 0 ? 0.0 : north ? -Math.sin(angle) : Math.sin(angle);
        return new double[]{x, z};
    }

    public boolean holds(FastPlayer p) {
        for (double[] side : sides) {
            if (side[0] * (p.posX + side[3] * p.motionX) + side[1] * (p.posZ + side[3] * p.motionZ) > side[2] + EDGE) {
                return false;
            }
        }
        return true;
    }

    HopShade on(HopShade shade) {
        HopShade out = shade;
        for (int group = 0; out != null && group < sides.length; group += TURNS) {
            double[] flat = sides[group];
            double[] deep = sides[group + TURNS - 1];
            double[] slant = sides[group + TURNS / 2];
            double both = slant[2] / Math.abs(slant[0]);
            out = heading(out, 0, flat[0], flat[2], flat[3]);
            out = out == null ? null : heading(out, 1, deep[1], deep[2], flat[3]);
            out = out == null ? null : heading(out, slant[0] > 0.0 == slant[1] > 0.0 ? 2 : 3, slant[0], both, flat[3]);
        }
        return out;
    }

    private static HopShade heading(HopShade shade, int way, double sign, double limit, double far) {
        return shade.heading(way, far, sign > 0.0 ? Double.NEGATIVE_INFINITY : -limit, sign > 0.0 ? limit : Double.POSITIVE_INFINITY);
    }
}
