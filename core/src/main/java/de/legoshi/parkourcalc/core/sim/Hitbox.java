package de.legoshi.parkourcalc.core.sim;

public final class Hitbox {

    public final double minX, minY, minZ, maxX, maxY, maxZ;

    public Hitbox(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.maxX = maxX;
        this.maxY = maxY;
        this.maxZ = maxZ;
    }

    public static Hitbox of(double[] values) {
        if (values == null || values.length < 6) return null;
        return new Hitbox(values[0], values[1], values[2], values[3], values[4], values[5]);
    }

    public double[] values() {
        return new double[] { minX, minY, minZ, maxX, maxY, maxZ };
    }

    public float height() {
        return Math.round((maxY - minY) * 100.0) / 100.0F;
    }

    public boolean standsAt(double x, double y, double z) {
        return (minX + maxX) / 2.0 == x && minY == y && (minZ + maxZ) / 2.0 == z;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof Hitbox && java.util.Arrays.equals(values(), ((Hitbox) other).values());
    }

    @Override
    public int hashCode() {
        return java.util.Arrays.hashCode(values());
    }
}
