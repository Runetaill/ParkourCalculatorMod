package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class PressSpots {

    private static final double GRID = 0.05;

    private final Map<List<Object>, Map<Long, Boolean>> seen = new ConcurrentHashMap<List<Object>, Map<Long, Boolean>>();

    boolean anyIn(FastWorld world, int[] button, FastPlayer as, double[] box, double y) {
        double[] xs = {Math.max(box[0], Math.min(box[1], button[0] + 0.5)), box[0], box[1]};
        double[] zs = {Math.max(box[2], Math.min(box[3], button[2] + 0.5)), box[2], box[3]};
        if (!ButtonRay.near(xs[0], y, zs[0], button, GRID)) {
            return false;
        }
        Map<Long, Boolean> level = seen.computeIfAbsent(Arrays.<Object>asList(world, button[0], button[1], button[2], as.sneaking, (float) y), k -> new ConcurrentHashMap<Long, Boolean>());
        for (int i = 0; i < 9; i++) {
            long x = Math.round(xs[i / 3] / GRID);
            long z = Math.round(zs[i % 3] / GRID);
            Long spot = x << 32 ^ z & 0xFFFFFFFFL;
            Boolean known = level.get(spot);
            if (known == null) {
                known = sees(world, button, as, x * GRID, y, z * GRID);
                level.put(spot, known);
            }
            if (known) {
                return true;
            }
        }
        return false;
    }

    private static boolean sees(FastWorld world, int[] button, FastPlayer as, double x, double y, double z) {
        FastPlayer at = as.copy();
        Movement189.on(world).setPosition(at, x, y, z);
        return PressLook.isSeen(world, at, button);
    }
}
