package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class LineShape {

    static final double NONE = 1.0e30;
    private static final double FAR = 1.0e8;
    static final double STILL = 0.005;

    final int size;
    final int[] landing;
    final int[] count;
    final int[] fewer;
    final double[] push;
    final double[] drag;
    final double[][] flow;
    final double[][] pin;
    final double[][] toward;
    final double[] shore;
    final int[] along;
    final double[] over;
    final double[] into;
    final double[][][] overs;
    final double[][][] intos;
    final double[][][] walls;
    final int[][] kinds;
    final boolean[] steps;
    final boolean[] climbs;
    final double[] speed;

    private LineShape(int size, int[] landing, int[] count, FastPlayer start, boolean caught) {
        this.size = size;
        this.landing = landing;
        this.count = count;
        this.fewer = new int[count.length];
        push = new double[size];
        drag = new double[size];
        flow = new double[2][size];
        pin = new double[][]{new double[size], new double[size]};
        toward = new double[2][size];
        shore = new double[2 * size];
        along = new int[size];
        over = new double[4 * size];
        into = new double[4 * size];
        overs = new double[size][][];
        intos = new double[size][][];
        walls = new double[size][][];
        kinds = new int[size][];
        steps = new boolean[size];
        climbs = new boolean[size];
        double keeps = caught ? HopTree.WEB : 1.0;
        speed = new double[]{Math.abs(start.motionX) < STILL ? 0.0 : start.motionX * keeps, Math.abs(start.motionZ) < STILL ? 0.0 : start.motionZ * keeps};
    }

    private static HopNode[] longer(HopTree tree, HopTail tail, List<Integer> landings, int extra, int[] added) {
        HopTail out = tail;
        for (int at = landings.size() - 1; at >= 0; at--) {
            HopNode all = extra > 1 ? HopLines.more(tree, out, landings.get(at), extra) : null;
            if (all != null) {
                out = out.like(all);
                added[at] = extra;
                continue;
            }
            HopNode more = extra > 0 ? HopLines.more(tree, out, landings.get(at)) : null;
            while (more != null) {
                out = out.like(more);
                added[at]++;
                more = added[at] < extra ? HopLines.more(tree, out, landings.get(at)) : null;
            }
        }
        return out.end().line();
    }

    static LineShape bare(HopTail tail) {
        HopNode[] line = tail.end().line();
        int[] landing = new int[line.length];
        Arrays.fill(landing, -1);
        LineShape out = new LineShape(line.length, landing, new int[0], tail.start, line[0].caught);
        for (int k = 0; k < out.size; k++) {
            if (!out.sets(k, line[k], line[k], new double[]{tail.start.posX, tail.start.posZ})) {
                return null;
            }
        }
        return out;
    }

    static LineShape of(HopTail tail, List<Integer> landings, int extra) {
        HopNode[] line = tail.end().line();
        HopTree tree = new HopTree(tail.goal, tail.start);
        List<HopNode> nodes = new ArrayList<HopNode>();
        List<Integer> of = new ArrayList<Integer>();
        List<HopNode> reach = new ArrayList<HopNode>();
        int[] added = new int[landings.size()];
        HopNode[] longest = longer(tree, tail, landings, extra, added);
        int past = 0;
        int[] count = new int[landings.size()];
        for (int i = 0; i < line.length; i++) {
            nodes.add(line[i]);
            reach.add(longest[i + past]);
            of.add(-1);
            int at = landings.indexOf(i);
            if (at < 0) {
                continue;
            }
            HopNode run = null;
            while (i + 2 < line.length && line[i].repeats(line[i + 1])) {
                run = line[++i];
                    count[at]++;
            }
            if (run == null) {
                HopNode more = HopLines.more(tree, tail, landings.get(at));
                run = more == null ? null : more.line()[landings.get(at) + 1];
            }
            if (run != null) {
                nodes.add(run);
                of.add(at);
                past += added[at];
                HopNode far = longest[Math.min(i + past, longest.length - 1)];
                reach.add(extra == 0 || far.before == null ? run : far);
            }
        }
        LineShape out = new LineShape(nodes.size(), of.stream().mapToInt(at -> at).toArray(), count, tail.start, line[0].caught);
        for (int k = 0; k < out.size; k++) {
            if (!out.sets(k, nodes.get(k), reach.get(k), new double[]{tail.start.posX, tail.start.posZ})) {
                return null;
            }
        }
        for (int at = 0; at < count.length; at++) {
            HopTail shorter = tail;
            while (shorter != null && out.fewer[at] < count[at]) {
                HopNode less = HopLines.less(shorter, landings.get(at));
                shorter = less == null ? null : shorter.like(less);
                out.fewer[at] += less == null ? 0 : 1;
            }
        }
        return out;
    }

    private boolean sets(int k, HopNode node, HopNode reach, double[] from) {
        pin[0][k] = pin[1][k] = Double.NaN;
        shore[2 * k] = -NONE;
        shore[2 * k + 1] = NONE;
        hull(over, k, null, from);
        hull(into, k, null, from);
        if (k == 0) {
            return true;
        }
        if (node.carry != null) {
            return false;
        }
        climbs[k] = node.clamps;
        push[k] = node.push;
        drag[k] = node.drag * (node.caught ? HopTree.WEB : 1.0);
        for (int axis = 0; axis < 2 && node.flow != null; axis++) {
            flow[axis][k] = node.flow[2 * axis];
        }
        if (node.side >= 0) {
            pin[node.side / 2][k] = node.wall - from[node.side / 2];
            toward[node.side / 2][k] = node.side % 2 == 0 ? -1.0 : 1.0;
            along[k] = 1 - node.side / 2;
        }
        for (int side = 0; side < 2 && node.shore != null; side++) {
            shore[2 * k + side] = Double.isInfinite(node.shore[side]) ? shore[2 * k + side] : node.shore[side] - from[along[k]];
        }
        hull(over, k, node.over, from);
        hull(into, k, node.into, from);
        overs[k] = moved(node.over, from);
        intos[k] = moved(node.into, from);
        HopWalls all = HopWalls.of(reach.before, reach);
        walls[k] = moved(all.rects, from);
        kinds[k] = all.kinds;
        steps[k] = node.before.steps(node);
        return true;
    }

    private static double[][] moved(double[][] rects, double[] from) {
        return rects == null ? null : Arrays.stream(rects).map(r -> new double[]{r[0] - from[0], r[1] - from[0], r[2] - from[1], r[3] - from[1]}).toArray(double[][]::new);
    }

    private static void hull(double[] out, int k, double[][] rects, double[] from) {
        double[] hull = rects == null ? null : HopRects.hull(rects);
        for (int side = 0; side < 4; side++) {
            out[4 * k + side] = hull == null || Math.abs(hull[side]) > FAR ? side % 2 == 0 ? -NONE : NONE : hull[side] - from[side / 2];
        }
    }

    int ticks(int[] shift) {
        int out = -1;
        for (int at = 0; at < shift.length; at++) {
            if (-shift[at] > fewer[at]) {
                return -1;
            }
        }
        for (int k = 0; k < size; k++) {
            out += landing[k] < 0 ? 1 : count[landing[k]] + shift[landing[k]];
        }
        return out;
    }

    int[] nodes(int[] shift, int ticks) {
        int[] out = new int[ticks + 1];
        for (int k = 0, i = 0; k < size; k++) {
            for (int runs = landing[k] < 0 ? 1 : count[landing[k]] + shift[landing[k]]; runs > 0; runs--) {
                out[i++] = k;
            }
        }
        return out;
    }
}
