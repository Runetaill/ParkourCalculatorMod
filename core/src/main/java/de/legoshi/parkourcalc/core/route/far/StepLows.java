package de.legoshi.parkourcalc.core.route.far;

import java.util.Arrays;
import java.util.List;

final class StepLows {

    private static final double SPARE = 0.001;

    private final int deep;
    private final int words;
    private final double[] lows;

    StepLows(StepBlocks blocks, List<StepLand.Node> nodes) {
        this.words = blocks.grid.words;
        this.deep = (blocks.grid.rows + 63) / 64;
        this.lows = new double[words * deep];
        Arrays.fill(lows, Double.POSITIVE_INFINITY);
        for (StepLand.Node node : nodes) {
            if (node.stands()) {
                node.cells.lowers(this, node.height);
            } else if (node.hangs()) {
                new StepPatch(blocks.grid).add(node.rects[0], false).lowers(this, node.height);
            }
        }
        blocks.pools.forEach((y, all) -> all.forEach(at -> new StepPatch(blocks.grid).add(StepBlocks.around(at[0], at[2]), false).lowers(this, y - StepBlocks.SOAKED)));
    }

    void lowers(int top, int bottom, int left, int right, double height) {
        for (int word = left; word <= right; word++) {
            for (int part = top >> 6; part <= bottom >> 6; part++) {
                lows[word * deep + part] = Math.min(lows[word * deep + part], height - SPARE);
            }
        }
    }

    double under(StepPatch cells, double y, double vy, double speed, int ticks, boolean wet) {
        double out = cells.lowest(this, cellsIn(ticks, speed));
        int falls = 0;
        double at = y;
        for (double down = vy; (at >= out || down > 0.0 || wet) && falls < ticks; down = StepFlight.falling(down)) {
            at += down;
            falls++;
        }
        return falls < ticks ? Math.max(out, cells.lowest(this, cellsIn(falls + 1, speed))) : out;
    }

    private static int cellsIn(int ticks, double speed) {
        return (int) Math.ceil(ticks * speed / StepPatch.SIZE) + 2;
    }

    double lowest(int top, int bottom, int left, int right) {
        double out = Double.POSITIVE_INFINITY;
        for (int word = Math.max(0, left); word <= Math.min(words - 1, right); word++) {
            for (int part = Math.max(0, top >> 6); part <= Math.min(deep - 1, bottom >> 6); part++) {
                out = Math.min(out, lows[word * deep + part]);
            }
        }
        return out;
    }
}
