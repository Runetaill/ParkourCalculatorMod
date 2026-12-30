package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

final class RowsJoint {

    private static final int SEEN = 201;

    final int[] keys;
    final float[] yaws;
    final FastPlayer end;

    private RowsJoint(int[] keys, float[] yaws, FastPlayer end) {
        this.keys = keys;
        this.yaws = yaws;
        this.end = end;
    }

    static RowsJoint head(Played way, int to) {
        FastPlayer end = way.states[to].copy();
        end.follows = false;
        return new RowsJoint(Arrays.copyOf(way.keys, to), Arrays.copyOf(way.yaws, to), end);
    }

    RowsJoint with(int[] more, float[] turned, FastPlayer last) {
        int[] allKeys = Arrays.copyOf(keys, keys.length + more.length);
        float[] allYaws = Arrays.copyOf(yaws, allKeys.length);
        System.arraycopy(more, 0, allKeys, keys.length, more.length);
        System.arraycopy(turned, 0, allYaws, keys.length, more.length);
        return new RowsJoint(allKeys, allYaws, last);
    }

    RowsJoint onto(FastWorld world, Played way, int from, int to, BooleanSupplier over) {
        if (from >= to) return from == to ? this : null;
        FastWorld[] seen = new FastWorld[Math.min(SEEN, way.keys.length - from + 1)];
        Arrays.fill(seen, world);
        RowsReturn.Result back = RowsReturn.after(seen, end.copy(), way.keys, way.yaws, way.states, from, over);
        if (back.keys == null) return null;
        int[] on = Arrays.copyOfRange(way.keys, from, to);
        float[] turned = FacingTurn.turned(end.yaw, Arrays.copyOfRange(way.yaws, from, to));
        int steered = Math.min(on.length, back.keys.length);
        System.arraycopy(back.keys, 0, on, 0, steered);
        System.arraycopy(back.yaws, 0, turned, 0, steered);
        FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, end.copy(), on, turned);
        FastPlayer last = states[on.length];
        last.follows = false;
        return with(on, turned, last);
    }
}
