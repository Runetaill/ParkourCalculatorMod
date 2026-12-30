package de.legoshi.parkourcalc.core.route.hop;

import java.util.Arrays;

final class ReachCells {

    private static final long SPREAD = 0x9E3779B97F4A7C15L;

    private final double reach;
    private long[] keys = new long[64];
    private int[][] lists = new int[64][];
    private int used;
    private int size;

    ReachCells(double reach) {
        this.reach = reach;
    }

    void adds(double[] rect) {
        for (int x = (int) Math.floor(rect[0]); x <= (int) Math.floor(rect[1]); x++) {
            for (int z = (int) Math.floor(rect[2]); z <= (int) Math.floor(rect[3]); z++) {
                adds(key(x, z));
            }
        }
        size++;
    }

    private void adds(long key) {
        if (2 * used >= keys.length) {
            grows();
        }
        int slot = slot(key);
        int[] list = lists[slot];
        if (list == null) {
            used++;
            keys[slot] = key;
            list = new int[4];
        } else if (list[0] + 1 == list.length) {
            list = Arrays.copyOf(list, 2 * list.length);
        }
        list[++list[0]] = size;
        lists[slot] = list;
    }

    private void grows() {
        long[] was = keys;
        int[][] held = lists;
        keys = new long[2 * was.length];
        lists = new int[2 * was.length][];
        for (int i = 0; i < was.length; i++) {
            if (held[i] != null) {
                int slot = slot(was[i]);
                keys[slot] = was[i];
                lists[slot] = held[i];
            }
        }
    }

    private int slot(long key) {
        int slot = (int) (key >>> 32) & keys.length - 1;
        while (lists[slot] != null && keys[slot] != key) {
            slot = slot + 1 & keys.length - 1;
        }
        return slot;
    }

    int[] around(double[] rect) {
        int[] out = new int[16];
        int count = 0;
        for (int x = (int) Math.floor(rect[0] - reach); x <= (int) Math.floor(rect[1] + reach); x++) {
            for (int z = (int) Math.floor(rect[2] - reach); z <= (int) Math.floor(rect[3] + reach); z++) {
                int[] list = lists[slot(key(x, z))];
                if (list != null) {
                    out = count + list[0] > out.length ? Arrays.copyOf(out, 2 * (count + list[0])) : out;
                    System.arraycopy(list, 1, out, count, list[0]);
                    count += list[0];
                }
            }
        }
        Arrays.sort(out, 0, count);
        int kept = 0;
        for (int i = 0; i < count; i++) {
            if (kept == 0 || out[i] != out[kept - 1]) {
                out[kept++] = out[i];
            }
        }
        return Arrays.copyOf(out, kept);
    }

    static long key(int x, int z) {
        return ((long) x << 32 | z & 0xFFFFFFFFL) * SPREAD;
    }
}
