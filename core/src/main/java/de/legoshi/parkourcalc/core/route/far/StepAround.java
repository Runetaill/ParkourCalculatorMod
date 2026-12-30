package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import java.util.Arrays;
import java.util.PriorityQueue;

final class StepAround {
    private static final double CELL = 0.125;
    private static final double RISE = 0.25;
    private static final double WIDE = 3.5;
    private static final int MOST_LEVELS = 12;
    private static final double BENDS = 0.25;

    private final double x0;
    private final double z0;
    private final double y;
    private final int wide;
    private final int deep;
    private final float[][] left;

    StepAround(FastWorld world, double[][] rects, double y, double top, boolean climb) {
        double[] hull = HopRects.hull(rects);
        this.y = y;
        x0 = hull[0] - WIDE;
        z0 = hull[2] - WIDE;
        wide = (int) Math.ceil((hull[1] - hull[0] + 2.0 * WIDE) / CELL);
        deep = (int) Math.ceil((hull[3] - hull[2] + 2.0 * WIDE) / CELL);
        left = new float[Math.max(1, Math.min(MOST_LEVELS, (int) Math.ceil((top - y) / RISE)))][wide * deep];
        for (float[] level : left) {
            Arrays.fill(level, Float.POSITIVE_INFINITY);
        }
        for (int bx = (int) Math.floor(x0) - 1; bx <= Math.floor(x0 + wide * CELL) + 1; bx++) {
            for (int bz = (int) Math.floor(z0) - 1; bz <= Math.floor(z0 + deep * CELL) + 1; bz++) {
                for (int by = (int) Math.floor(y) - 1; by <= Math.floor(y + left.length * RISE + 1.8); by++) {
                    BlockKind kind = world.at(bx, by, bz);
                    for (int i = 0; i < kind.boxCount; i++) {
                        blocks(kind.boxes, i * 6, bx, by, bz);
                    }
                }
            }
        }
        for (int h = 0; h < left.length; h++) {
            level(h, rects, climb);
        }
    }

    private double feet(int h) {
        return y + 0.01 + h * RISE;
    }

    private void blocks(double[] box, int at, int bx, int by, int bz) {
        for (int h = 0; h < left.length; h++) {
            if (feet(h) >= by + box[at + 4] || feet(h) + 1.8 <= by + box[at + 1]) {
                continue;
            }
            for (int i = Math.max(0, cell(bx + box[at] - 0.3 - x0)); i < wide && x0 + (i + 0.5) * CELL < bx + box[at + 3] + 0.3; i++) {
                for (int j = Math.max(0, cell(bz + box[at + 2] - 0.3 - z0)); j < deep && z0 + (j + 0.5) * CELL < bz + box[at + 5] + 0.3; j++) {
                    left[h][j * wide + i] = -1.0F;
                }
            }
        }
    }

    private static int cell(double off) {
        return (int) Math.ceil(off / CELL - 0.5);
    }

    private void level(int h, double[][] rects, boolean climb) {
        float[] level = left[h];
        PriorityQueue<float[]> open = new PriorityQueue<float[]>((a, b) -> Float.compare(a[0], b[0]));
        for (int at = 0; at < level.length; at++) {
            if (level[at] < 0.0F) {
                continue;
            }
            double px = x0 + (at % wide + 0.5) * CELL;
            double pz = z0 + (at / wide + 0.5) * CELL;
            boolean in = false;
            for (double[] rect : rects) {
                in |= px >= rect[0] - CELL / 2.0 && px <= rect[1] + CELL / 2.0 && pz >= rect[2] - CELL / 2.0 && pz <= rect[3] + CELL / 2.0;
            }
            float has = in && (h == 0 || climb && h < 4) ? 0.0F : h > 0 && left[h - 1][at] >= 0.0F ? left[h - 1][at] : Float.POSITIVE_INFINITY;
            level[at] = has;
            if (has < Float.POSITIVE_INFINITY) {
                open.add(new float[]{has, at});
            }
        }
        while (!open.isEmpty()) {
            float[] next = open.poll();
            int at = (int) next[1];
            if (next[0] > level[at]) {
                continue;
            }
            for (int d = 0; d < 9; d++) {
                int i = at % wide + d % 3 - 1;
                int j = at / wide + d / 3 - 1;
                if (d == 4 || i < 0 || j < 0 || i >= wide || j >= deep) {
                    continue;
                }
                float cost = next[0] + (float) (d % 2 == 1 ? CELL : CELL * Math.sqrt(2.0));
                if (cost < level[j * wide + i]) {
                    level[j * wide + i] = cost;
                    open.add(new float[]{cost, j * wide + i});
                }
            }
        }
    }

    double left(FastPlayer p, double straight) {
        int h = Math.max(0, Math.min(left.length - 1, (int) Math.floor((p.minY - y) / RISE)));
        int i = (int) Math.floor((p.posX - x0) / CELL);
        int j = (int) Math.floor((p.posZ - z0) / CELL);
        if (i < 1 || j < 1 || i >= wide - 1 || j >= deep - 1) {
            return straight;
        }
        double least = Double.POSITIVE_INFINITY;
        for (int d = 0; d < 9; d++) {
            float at = left[h][(j + d / 3 - 1) * wide + i + d % 3 - 1];
            if (at >= 0.0F) {
                least = Math.min(least, at + (d == 4 ? 0.0 : CELL));
            }
        }
        return least > 2.0 * WIDE + straight ? straight + 2.0 * WIDE : least < straight + BENDS ? straight : least;
    }
}
