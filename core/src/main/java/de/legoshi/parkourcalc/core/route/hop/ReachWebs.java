package de.legoshi.parkourcalc.core.route.hop;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

final class ReachWebs {

    private static final double CELL = 0.125;
    private static final double BESIDE = 0.7;
    private static final double TINY = 1.0e-6;
    private static final int MOST = 4000000;

    private final double left;
    private final double back;
    private final int wide;
    private final int deep;
    private final double[] heights;
    private final boolean[][] leads;

    ReachWebs(double[] region, List<double[]> solid, double[][] ends, double low, double high, double top) {
        left = region[0];
        back = region[2];
        wide = (int) Math.ceil((region[1] - region[0]) / CELL);
        deep = (int) Math.ceil((region[3] - region[2]) / CELL);
        TreeSet<Double> all = new TreeSet<Double>();
        all.add(low);
        all.add(top);
        for (double[] box : solid) {
            for (int side = 4; side < 6; side++) {
                if (box[side] > low && box[side] < top) {
                    all.add(box[side]);
                }
            }
        }
        List<Double> kept = new ArrayList<Double>();
        for (double height : all) {
            if (kept.isEmpty() || height > kept.get(kept.size() - 1) + TINY) {
                kept.add(height);
            }
        }
        heights = kept.stream().mapToDouble(height -> height).toArray();
        long cells = (long) wide * deep * heights.length;
        leads = cells > MOST ? null : new boolean[Math.max(0, heights.length - 1)][];
        int[] open = leads == null ? null : new int[wide * deep];
        for (int layer = 0; leads != null && layer < leads.length; layer++) {
            leads[layer] = layer(solid, ends, layer, heights[layer] <= high + TINY, open);
        }
    }

    private boolean[] layer(List<double[]> solid, double[][] ends, int layer, boolean arrives, int[] open) {
        double at = (heights[layer] + heights[layer + 1]) / 2.0;
        boolean[] closed = new boolean[wide * deep];
        for (double[] box : solid) {
            if (box[4] < at && box[5] > at) {
                int x1 = (int) Math.floor((box[1] - left) / CELL);
                int z0 = Math.max(0, (int) Math.ceil((box[2] - back) / CELL));
                int z1 = Math.min(deep, (int) Math.floor((box[3] - back) / CELL));
                for (int x = Math.max(0, (int) Math.ceil((box[0] - left) / CELL)); x < Math.min(wide, x1); x++) {
                    for (int z = z0; z < z1; z++) {
                        closed[x * deep + z] = true;
                    }
                }
            }
        }
        boolean[] out = new boolean[wide * deep];
        int count = 0;
        for (int x = 0; x < wide; x++) {
            for (int z = 0; z < deep; z++) {
                boolean seed = x == 0 || z == 0 || x == wide - 1 || z == deep - 1 || layer > 0 && leads[layer - 1][x * deep + z];
                for (int i = 0; i < ends.length && arrives && !seed; i++) {
                    seed = left + (x + 1) * CELL > ends[i][0] - BESIDE && left + x * CELL < ends[i][1] + BESIDE
                            && back + (z + 1) * CELL > ends[i][2] - BESIDE && back + z * CELL < ends[i][3] + BESIDE;
                }
                if (seed && !closed[x * deep + z]) {
                    out[x * deep + z] = true;
                    open[count++] = x * deep + z;
                }
            }
        }
        while (count > 0) {
            int cell = open[--count];
            for (int x = Math.max(0, cell / deep - 1); x <= Math.min(wide - 1, cell / deep + 1); x++) {
                for (int z = Math.max(0, cell % deep - 1); z <= Math.min(deep - 1, cell % deep + 1); z++) {
                    int next = x * deep + z;
                    if (!closed[next] && !out[next]) {
                        out[next] = true;
                        open[count++] = next;
                    }
                }
            }
        }
        return out;
    }

    boolean leads(double[] rect, double low, double high) {
        if (leads == null || high > heights[heights.length - 1]) {
            return true;
        }
        int x0 = (int) Math.floor((rect[0] - left) / CELL);
        int x1 = (int) Math.floor((rect[1] - left) / CELL);
        int z0 = (int) Math.floor((rect[2] - back) / CELL);
        int z1 = (int) Math.floor((rect[3] - back) / CELL);
        if (x0 < 0 || z0 < 0 || x1 >= wide || z1 >= deep) {
            return true;
        }
        for (int layer = 0; layer < leads.length; layer++) {
            if (heights[layer + 1] >= low && heights[layer] <= high) {
                for (int x = x0; x <= x1; x++) {
                    for (int z = z0; z <= z1; z++) {
                        if (leads[layer][x * deep + z]) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }
}
