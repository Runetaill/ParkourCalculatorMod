package de.legoshi.parkourcalc.core.route.hop;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

final class LineFree {

    static final double[] SPEEDS = {Double.POSITIVE_INFINITY, 0.16, 0.02};
    private static final double ACROSS = 200.0;

    private LineFree() {
    }

    static HopTail tail(List<LinePlans.Leg> legs) {
        return tail(legs, Double.POSITIVE_INFINITY);
    }

    static HopTail tail(List<LinePlans.Leg> legs, double most) {
        LinePlans.Leg first = legs.get(0);
        HopNode[] line = first.tail.end().line();
        HopNode root = line[0];
        HopNode start = new HopNode(null, HopNode.Kind.START, root.y, root.vy, root.ground, root.pad, root.rung, root.shade);
        start.scene = root.scene;
        start.home = start;
        double fastest = Math.min(most, LineLegs.fastest(first.tail.start));
        HopNode placed = pseudo(start, root, ACROSS, 0.0);
        HopNode joint = pseudo(placed, root, fastest, 1.0);
        joint.into = root.pad == null ? null : Arrays.stream(root.pad.rects()).map(r -> new double[]{r[0] - fastest, r[1] + fastest, r[2] - fastest, r[3] + fastest}).toArray(double[][]::new);
        HopNode end = first.tail.after(joint, 0);
        if (end == null) {
            return null;
        }
        HopTail out = new HopTail(first.tail.start, end.line(), first.tail.goal, new HashMap<Long, Double>());
        for (int i = 1; i < legs.size() && out != null; i++) {
            out = out.then(legs.get(i).tail);
        }
        return out;
    }

    private static HopNode pseudo(HopNode before, HopNode root, double push, double drag) {
        HopNode out = new HopNode(before, HopNode.Kind.FLY, root.y, root.vy, root.ground, root.pad, root.rung, root.shade);
        out.scene = root.scene;
        out.push = push;
        out.drag = drag;
        out.hits = root.hits;
        out.slow = root.slow;
        out.caught = root.caught;
        out.home = out;
        return out;
    }

    static LineDesk.Fit fits(LineDesk desk, HopTail tail, double slack, int steps) {
        return fits(desk, tail, null, slack, steps);
    }

    static LineDesk.Fit fits(LineDesk desk, HopTail tail, LineDesk.Fit from, double slack, int steps) {
        LineShape shape = LineShape.bare(tail);
        if (shape == null) {
            return null;
        }
        for (int k = 1; k <= 2; k++) {
            shape.walls[k] = new double[0][];
            shape.kinds[k] = new int[0];
            shape.steps[k] = false;
        }
        return desk.fit(shape, new int[shape.count.length], from, null, slack, steps);
    }
}
