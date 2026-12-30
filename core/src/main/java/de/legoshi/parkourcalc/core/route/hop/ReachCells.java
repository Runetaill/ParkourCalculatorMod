package de.legoshi.parkourcalc.core.route.hop;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

final class ReachCells {

    private static final long SPREAD = 0x9E3779B97F4A7C15L;

    private final double reach;
    private final Map<Long, List<Integer>> cells = new HashMap<Long, List<Integer>>();
    private int size;

    ReachCells(double reach) {
        this.reach = reach;
    }

    void adds(double[] rect) {
        for (int x = (int) Math.floor(rect[0]); x <= (int) Math.floor(rect[1]); x++) {
            for (int z = (int) Math.floor(rect[2]); z <= (int) Math.floor(rect[3]); z++) {
                cells.computeIfAbsent(key(x, z), k -> new ArrayList<Integer>()).add(size);
            }
        }
        size++;
    }

    TreeSet<Integer> around(double[] rect) {
        TreeSet<Integer> out = new TreeSet<Integer>();
        for (int x = (int) Math.floor(rect[0] - reach); x <= (int) Math.floor(rect[1] + reach); x++) {
            for (int z = (int) Math.floor(rect[2] - reach); z <= (int) Math.floor(rect[3] + reach); z++) {
                out.addAll(cells.getOrDefault(key(x, z), new ArrayList<Integer>()));
            }
        }
        return out;
    }

    static long key(int x, int z) {
        return ((long) x << 32 | z & 0xFFFFFFFFL) * SPREAD;
    }
}
