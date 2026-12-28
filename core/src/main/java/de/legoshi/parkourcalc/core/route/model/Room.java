package de.legoshi.parkourcalc.core.route.model;

import java.util.Arrays;

final class Room {

    static final int WIDE = 3;
    static final int ABOVE = 3;
    static final int BELOW = 2;
    private static final int SLOWS = BlockKind.WATER | BlockKind.LAVA | BlockKind.WEB | BlockKind.SOUL_SAND;
    private static final int LAYER = WIDE * WIDE;
    private static final long[] FLAT = flat();
    private static final long[] HIGH = high();
    private static final Room OPEN = new Room(0L, 0L, 0L, new double[0]);

    final long slows;
    final long climbs;
    final long bounces;
    final double[] boxes;

    private Room(long slows, long climbs, long bounces, double[] boxes) {
        this.slows = slows;
        this.climbs = climbs;
        this.bounces = bounces;
        this.boxes = boxes;
    }

    private static long[] flat() {
        long[] out = new long[LAYER];
        for (int i = 0; i < LAYER; i++) {
            for (int z = 0; z <= i / WIDE; z++) {
                for (int x = 0; x <= i % WIDE; x++) out[i] |= 1L << z * WIDE + x;
            }
        }
        return out;
    }

    private static long[] high() {
        long[] out = new long[ABOVE + 1];
        for (int i = 0; i < out.length; i++) {
            for (int y = 0; y <= i; y++) out[i] |= 1L << (y + BELOW) * LAYER;
        }
        return out;
    }

    static long bit(int x, int y, int z) {
        return 1L << ((y + BELOW) * WIDE + z) * WIDE + x;
    }

    boolean slows(int wideX, int high, int wideZ) {
        return (slows & FLAT[Math.min(wideZ, WIDE - 1) * WIDE + Math.min(wideX, WIDE - 1)] * HIGH[Math.min(high, ABOVE)]) != 0L;
    }

    static Room of(FastWorld world, int x, int y, int z) {
        boolean later = world.rules().later;
        int bouncy = later ? BlockKind.SLIME | BlockKind.BED : BlockKind.SLIME;
        long slows = 0L, climbs = 0L, bounces = 0L;
        double[] out = new double[6 * 8];
        int size = 0;
        for (int cy = y - BELOW; cy <= y + ABOVE; cy++) {
            for (int cz = z; cz < z + WIDE; cz++) {
                for (int cx = x; cx < x + WIDE; cx++) {
                    BlockKind kind = world.at(cx, cy, cz);
                    long bit = bit(cx - x, cy - y, cz - z);
                    if (kind.has(SLOWS)) slows |= bit;
                    if (kind.has(bouncy)) bounces |= bit;
                    if (kind.has(BlockKind.LADDER) || later && kind.climbsFrom(world.at(cx, cy - 1, cz))) climbs |= bit;
                    double[] b = kind.boxes;
                    for (int q = 0; q < kind.boxCount * 6; q += 6) {
                        if (!(cy + b[q + 4] > y)) continue;
                        if (size == out.length) out = Arrays.copyOf(out, 2 * size);
                        out[size] = cx + b[q];
                        out[size + 1] = cy + b[q + 1];
                        out[size + 2] = cz + b[q + 2];
                        out[size + 3] = cx + b[q + 3];
                        out[size + 4] = cy + b[q + 4];
                        out[size + 5] = cz + b[q + 5];
                        size += 6;
                    }
                }
            }
        }
        if (size == 0 && (slows | climbs | bounces) == 0L) return OPEN;
        for (int axis = 0; axis < 3; axis++) {
            size = joined(out, size, axis, (axis + 1) % 3, (axis + 2) % 3);
        }
        return new Room(slows, climbs, bounces, Arrays.copyOf(out, size));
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
