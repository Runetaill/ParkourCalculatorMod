package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.DoubleStream;

final class StepSoak {

    private static final double EDGE = 1.0e-7;
    private static final double RIM = 1.0e-3;
    private static final double PRESS = 0.2;
    private static final double UNDER = 1.0 - StepBlocks.TALL;

    private final List<StepWalls.Box> walls;
    private final double[] pool;
    private final double lowest;
    private final double below;
    private final double[][] above;
    private final double[][] under;
    final double enters;

    StepSoak(List<StepWalls.Box> walls, int x, int y, int z) {
        this.walls = walls;
        double beside = MovementRules.HALF_WIDTH - RIM;
        pool = new double[]{x - beside, x + 1.0 + beside, z - beside, z + 1.0 + beside};
        lowest = y - StepBlocks.SOAKED + RIM;
        below = y + UNDER;
        double surface = y + 1.0 - StepBlocks.WET;
        enters = DoubleStream.concat(DoubleStream.of(surface), walls.stream().mapToDouble(box -> box.low - StepBlocks.TALL))
                .filter(feet -> feet <= surface && feet > lowest && !free(feet).isEmpty()).max().orElse(surface);
        above = presses(enters);
        under = presses(below);
    }

    boolean soaks(double feet) {
        return feet < enters && feet > lowest;
    }

    double[][] spots(double feet) {
        return feet > below || under.length == 0 ? above : under;
    }

    private List<StepWalls.Box> body(double feet) {
        return walls.stream().filter(box -> box.stands(feet + EDGE, feet + StepBlocks.TALL - EDGE)).collect(Collectors.toList());
    }

    private List<double[]> free(double feet) {
        List<double[]> out = Collections.singletonList(pool);
        for (StepWalls.Box box : body(feet)) {
            out = HopRects.without(out, box.rect);
        }
        return out.stream().filter(StepSoak::isWide).collect(Collectors.toList());
    }

    private double[][] presses(double feet) {
        List<double[]> free = free(feet);
        List<double[]> out = new ArrayList<double[]>();
        for (StepWalls.Box box : body(feet)) {
            for (int side = 0; side < 4; side++) {
                double[] strip = box.rect.clone();
                strip[side] += side % 2 == 0 ? -PRESS : PRESS;
                strip[side ^ 1] = box.rect[side];
                free.stream().map(rect -> HopRects.meet(rect, strip)).filter(rect -> rect != null && isWide(rect)).forEach(out::add);
            }
        }
        return (out.isEmpty() ? free : out).toArray(new double[0][]);
    }

    private static boolean isWide(double[] rect) {
        return rect[1] - rect[0] > RIM && rect[3] - rect[2] > RIM;
    }
}
