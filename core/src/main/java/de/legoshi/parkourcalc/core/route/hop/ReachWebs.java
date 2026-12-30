package de.legoshi.parkourcalc.core.route.hop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;
import java.util.TreeSet;

final class ReachWebs {

    private static final double CELL = 0.125;
    private static final double BESIDE = 0.7;
    private static final double TINY = 1.0e-6;
    private static final int MOST = 4000000;
    private static final int STRAIGHT = 12;
    private static final int ASLANT = 16;
    private static final short AWAY = Short.MAX_VALUE;
    private static final double BENDS = 1.0541;
    private static final double CORNERS = 1.0;

    private final double left;
    private final double back;
    private final int wide;
    private final int deep;
    private final double[] heights;
    private final short[][] ways;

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
        ways = cells > MOST ? null : new short[Math.max(0, heights.length - 1)][];
        for (int layer = 0; ways != null && layer < ways.length; layer++) {
            ways[layer] = layer(solid, ends, layer, heights[layer] <= high + TINY);
        }
    }

    private short[] layer(List<double[]> solid, double[][] ends, int layer, boolean arrives) {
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
        short[] out = new short[wide * deep];
        Arrays.fill(out, AWAY);
        List<ArrayDeque<Integer>> open = new ArrayList<ArrayDeque<Integer>>();
        for (int i = 0; i < ASLANT + 1; i++) {
            open.add(new ArrayDeque<Integer>());
        }
        TreeMap<Integer, List<Integer>> later = new TreeMap<Integer, List<Integer>>();
        for (int x = 0; x < wide; x++) {
            for (int z = 0; z < deep; z++) {
                int cell = x * deep + z;
                boolean seed = x == 0 || z == 0 || x == wide - 1 || z == deep - 1;
                for (int i = 0; i < ends.length && arrives && !seed; i++) {
                    seed = left + (x + 1) * CELL > ends[i][0] - BESIDE && left + x * CELL < ends[i][1] + BESIDE
                            && back + (z + 1) * CELL > ends[i][2] - BESIDE && back + z * CELL < ends[i][3] + BESIDE;
                }
                int way = seed ? 0 : layer > 0 ? ways[layer - 1][cell] : AWAY;
                if (way < AWAY && !closed[cell]) {
                    out[cell] = (short) way;
                    later.computeIfAbsent(way, k -> new ArrayList<Integer>()).add(cell);
                }
            }
        }
        int waits = 0;
        for (int way = later.isEmpty() ? AWAY : later.firstKey(); way < AWAY && (waits > 0 || !later.isEmpty()); way++) {
            ArrayDeque<Integer> now = open.get(way % open.size());
            if (!later.isEmpty() && later.firstKey() == way) {
                List<Integer> more = later.pollFirstEntry().getValue();
                now.addAll(more);
                waits += more.size();
            }
            while (!now.isEmpty()) {
                int cell = now.poll();
                waits--;
                if (out[cell] == way) {
                    waits += spreads(cell, way, closed, out, open);
                }
            }
        }
        return out;
    }

    private int spreads(int cell, int way, boolean[] closed, short[] out, List<ArrayDeque<Integer>> open) {
        int added = 0;
        int atX = cell / deep;
        int atZ = cell % deep;
        for (int x = Math.max(0, atX - 1); x <= Math.min(wide - 1, atX + 1); x++) {
            for (int z = Math.max(0, atZ - 1); z <= Math.min(deep - 1, atZ + 1); z++) {
                int next = x * deep + z;
                int then = way + (x == atX || z == atZ ? STRAIGHT : ASLANT);
                if (!closed[next] && then < out[next]) {
                    out[next] = (short) then;
                    open.get(then % open.size()).add(next);
                    added++;
                }
            }
        }
        return added;
    }

    boolean leads(double[] rect, double low, double high) {
        return way(rect, low, high) < Double.POSITIVE_INFINITY;
    }

    double way(double[] rect, double low, double high) {
        if (ways == null || high > heights[heights.length - 1]) {
            return 0.0;
        }
        int x0 = (int) Math.floor((rect[0] - left) / CELL);
        int x1 = (int) Math.floor((rect[1] - left) / CELL);
        int z0 = (int) Math.floor((rect[2] - back) / CELL);
        int z1 = (int) Math.floor((rect[3] - back) / CELL);
        if (x0 < 0 || z0 < 0 || x1 >= wide || z1 >= deep) {
            return 0.0;
        }
        int least = AWAY;
        for (int layer = 0; layer < ways.length; layer++) {
            if (heights[layer + 1] >= low && heights[layer] <= high) {
                for (int x = x0; x <= x1; x++) {
                    for (int z = z0; z <= z1; z++) {
                        least = Math.min(least, ways[layer][x * deep + z]);
                    }
                }
            }
        }
        return least == AWAY ? Double.POSITIVE_INFINITY : Math.max(0.0, least * CELL / STRAIGHT / BENDS - CORNERS);
    }
}
