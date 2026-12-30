package de.legoshi.parkourcalc.core.route.model;

import java.util.Arrays;

public final class RowsJoined {

    public final int[] keys;
    public final float[] yaws;

    private RowsJoined(int[] keys, float[] yaws) {
        this.keys = keys;
        this.yaws = yaws;
    }

    public static RowsJoined after(int[] keys, float[] yaws, int[] nextKeys, float[] nextYaws) {
        return within(keys, yaws, keys.length, keys.length, nextKeys, nextYaws, null);
    }

    public static RowsJoined within(int[] keys, float[] yaws, int from, int to, int[] newKeys, float[] newYaws, RowsReturn.Result back) {
        int past = from + newKeys.length;
        int rest = keys.length - to;
        int[] allKeys = Arrays.copyOf(keys, past + rest);
        float[] allYaws = Arrays.copyOf(yaws, past + rest);
        System.arraycopy(newKeys, 0, allKeys, from, newKeys.length);
        System.arraycopy(newYaws, 0, allYaws, from, newKeys.length);
        System.arraycopy(keys, to, allKeys, past, rest);
        System.arraycopy(yaws, to, allYaws, past, rest);
        if (back != null) {
            System.arraycopy(back.yaws, 0, allYaws, past, Math.min(back.ticks, rest));
        }
        return new RowsJoined(allKeys, allYaws);
    }
}
