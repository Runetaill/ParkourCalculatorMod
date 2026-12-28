package de.legoshi.parkourcalc.core.route.model;

import java.util.Arrays;

final class Room {

    static final int WIDE = 3;
    static final int ABOVE = 3;
    static final int BELOW = 2;
    private static final int SLOWS = BlockKind.WATER | BlockKind.LAVA | BlockKind.WEB | BlockKind.SOUL_SAND;
    private static final int CELLS = WIDE * WIDE * (BELOW + ABOVE + 1);
    private static final long[] ACROSS = spans(WIDE, 1);
    private static final long[] ALONG = spans(WIDE, WIDE);
    private static final long[] UP = tall();
    private static final long[] HULL = hull();
    private static final double[] NONE = new double[0];

    final int x, y, z;
    final boolean plain;
    final double top;
    final long slows;
    final long solids;
    final long climbs;
    final long bounces;
    final double[] boxes;
    final double[] layers;

    private Room(int x, int y, int z, double top, long solids, long slows, long climbs, long bounces, double[] boxes, double[] layers) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.top = top;
        this.plain = (slows | climbs | bounces) == 0L;
        this.slows = slows;
        this.solids = solids;
        this.climbs = climbs;
        this.bounces = bounces;
        this.boxes = boxes;
        this.layers = layers;
    }

    private static long[] hull() {
        long[] out = new long[WIDE * WIDE * (ABOVE + 1)];
        for (int i = 0; i < out.length; i++) {
            for (int cell = BELOW * WIDE * WIDE; cell < CELLS; cell++) {
                if (cell % WIDE <= i % WIDE && cell / WIDE % WIDE <= i / WIDE % WIDE && cell / (WIDE * WIDE) - BELOW <= i / (WIDE * WIDE)) out[i] |= 1L << cell;
            }
        }
        return out;
    }

    static long hull(int alongX, int up, int alongZ) {
        return HULL[(up * WIDE + alongZ) * WIDE + alongX];
    }

    private static long[] tall() {
        int most = ABOVE + 1 + BELOW;
        long layer = (1L << WIDE * WIDE) - 1L;
        long[] out = new long[most * most];
        for (int i = 0; i < out.length; i++) {
            for (int at = i / most; at <= i % most; at++) out[i] |= layer << at * WIDE * WIDE;
        }
        return out;
    }

    private static long[] spans(int most, int step) {
        long[] out = new long[most * most];
        for (int cell = 0; cell < CELLS; cell++) {
            int at = cell / step % most;
            for (int i = 0; i < out.length; i++) {
                if (at >= i / most && at <= i % most) out[i] |= 1L << cell;
            }
        }
        return out;
    }

    boolean holds(double highX, double highY, double highZ) {
        return highX <= x + WIDE && highY <= y + ABOVE + 1 && highZ <= z + WIDE;
    }

    boolean meets(double lowX, double lowY, double lowZ, double highX, double highY, double highZ) {
        double[] b = boxes;
        for (int o = 0; o < b.length; o += 6) {
            long meets = Double.doubleToRawLongBits(b[o] - highX) & Double.doubleToRawLongBits(lowX - b[o + 3])
                    & Double.doubleToRawLongBits(b[o + 1] - highY) & Double.doubleToRawLongBits(lowY - b[o + 4])
                    & Double.doubleToRawLongBits(b[o + 2] - highZ) & Double.doubleToRawLongBits(lowZ - b[o + 5]);
            if (meets < 0L) return true;
        }
        return false;
    }

    boolean climbs(double atX, double atY, double atZ) {
        return climbs != 0L && (climbs & 1L << (((int) (atY - y) + BELOW) * WIDE + (int) (atZ - z)) * WIDE + (int) (atX - x)) != 0L;
    }

    boolean slows(double lowX, double lowY, double lowZ, double highX, double highY, double highZ) {
        if (slows == 0L) return false;
        int fromX = (int) (lowX - x), fromY = (int) (lowY - y + BELOW), fromZ = (int) (lowZ - z);
        int toX = Math.min((int) (highX - x), WIDE - 1), toY = Math.min((int) (highY - y), ABOVE) + BELOW, toZ = Math.min((int) (highZ - z), WIDE - 1);
        return (slows & ACROSS[fromX * WIDE + toX] & ALONG[fromZ * WIDE + toZ] & UP[fromY * (ABOVE + 1 + BELOW) + toY]) != 0L;
    }

    static Room of(FastWorld world, int x, int y, int z) {
        boolean later = world.rules().later;
        int bouncy = later ? BlockKind.SLIME | BlockKind.BED : BlockKind.SLIME;
        int near = world.near(x, y - BELOW - 1, z, x + WIDE - 1, y + ABOVE, z + WIDE - 1);
        long slows = 0L, climbs = 0L, bounces = 0L;
        if ((near & (SLOWS | BlockKind.LADDER | FastWorld.NEAR_HATCH)) != 0) {
            for (int cell = 0; cell < CELLS; cell++) {
                int cx = x + cell % WIDE, cz = z + cell / WIDE % WIDE, cy = y - BELOW + cell / (WIDE * WIDE);
                BlockKind kind = world.at(cx, cy, cz);
                if (kind.has(SLOWS)) slows |= 1L << cell;
                if (kind.has(BlockKind.LADDER) || later && kind.climbsFrom(world.at(cx, cy - 1, cz))) climbs |= 1L << cell;
            }
        }
        if ((near & FastWorld.NEAR_BOXED) == 0) return new Room(x, y, z, Double.NEGATIVE_INFINITY, 0L, slows, climbs, bounces, NONE, NONE);
        long solids = 0L;
        double top = Double.NEGATIVE_INFINITY;
        double[] out = new double[6 * 8];
        int size = 0;
        int low = Math.max(y - BELOW, world.minY());
        for (int column = 0; column < WIDE * WIDE; column++) {
            int cx = x + column % WIDE, cz = z + column / WIDE;
            for (long bits = world.boxedBits(cx, cz, low, y + ABOVE); bits != 0L; bits &= bits - 1L) {
                int cy = low + Long.numberOfTrailingZeros(bits);
                BlockKind kind = world.at(cx, cy, cz);
                if (kind.has(bouncy)) bounces |= 1L << (cy - y + BELOW) * WIDE * WIDE + column;
                double[] b = kind.boxes;
                for (int q = 0; q < kind.boxCount * 6; q += 6) {
                    if (!(cy + b[q + 4] > y)) continue;
                    for (int at = cy - y; (at == cy - y || at < cy - y + b[q + 4]) && at <= ABOVE; at++) {
                        if (at >= 0) solids |= 1L << (at + BELOW) * WIDE * WIDE + column;
                    }
                    if (size == out.length) out = Arrays.copyOf(out, 2 * size);
                    out[size] = cx + b[q];
                    out[size + 1] = cy + b[q + 1];
                    out[size + 2] = cz + b[q + 2];
                    out[size + 3] = cx + b[q + 3];
                    out[size + 4] = cy + b[q + 4];
                    out[size + 5] = cz + b[q + 5];
                    top = Math.max(top, cy + b[q + 4]);
                    size += 6;
                }
            }
        }
        size = joined(out, size, 0, 1, 2);
        size = joined(out, size, 2, 0, 1);
        double[] layers = size == 0 ? NONE : Arrays.copyOf(out, size);
        int high = joined(out, size, 1, 0, 2);
        return new Room(x, y, z, top, solids, slows, climbs, bounces, high == size ? layers : Arrays.copyOf(out, high), layers);
    }

    private static int joined(double[] all, int size, int axis, int a, int b) {
        for (int i = 0; i < size; i += 6) {
            for (int k = i + 6; k < size; ) {
                if (all[i + a] == all[k + a] && all[i + a + 3] == all[k + a + 3] && all[i + b] == all[k + b] && all[i + b + 3] == all[k + b + 3]
                        && all[i + axis] <= all[k + axis + 3] && all[k + axis] <= all[i + axis + 3]) {
                    all[i + axis] = Math.min(all[i + axis], all[k + axis]);
                    all[i + axis + 3] = Math.max(all[i + axis + 3], all[k + axis + 3]);
                    size -= 6;
                    System.arraycopy(all, size, all, k, 6);
                    k = i + 6;
                } else {
                    k += 6;
                }
            }
        }
        return size;
    }
}
