package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.hop.JumpTouch;

import java.util.ArrayList;
import java.util.List;

final class StepPlaces implements JumpTouch.Places {

    private static final double SAME = 1.0e-6;

    private final StepLand map;

    StepPlaces(StepLand map) {
        this.map = map;
    }

    @Override
    public List<double[]> floors(double[] rect, double height) {
        List<double[]> out = new ArrayList<double[]>();
        for (StepLand.Node node : map.standing(height - SAME, height + SAME)) {
            for (double[] floor : node.rects) {
                if (node.stands() && HopRects.touch(floor, rect)) {
                    out.add(floor);
                }
            }
        }
        return out;
    }

    @Override
    public boolean hangs(int x, int y, int z) {
        return map.hanging(y).stream().anyMatch(node -> Math.floor((node.rects[0][0] + node.rects[0][1]) / 2.0) == x && Math.floor((node.rects[0][2] + node.rects[0][3]) / 2.0) == z);
    }
}
