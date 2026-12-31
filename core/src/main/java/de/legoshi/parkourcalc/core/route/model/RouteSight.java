package de.legoshi.parkourcalc.core.route.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.List;

public final class RouteSight {

    public enum Stage { JUMPS, BLOCKS, BUTTONS }

    public static final class Press {
        public double[] way = {};
        public double[] clicks = {};
    }

    private static final double PER_BLOCK = 1000.0;
    private static final double OFF_LINE = 0.03;

    public Stage stage = Stage.JUMPS;
    public double closest = Double.NaN;
    public double[] way = {};
    public int reached;
    public List<double[]> pads = new ArrayList<double[]>();
    public List<double[]> hops = new ArrayList<double[]>();
    public List<double[]> quirks = new ArrayList<double[]>();
    public List<double[]> quirkPads = new ArrayList<double[]>();
    public List<double[]> tried = new ArrayList<double[]>();
    public boolean offMap;
    public double[] stuck;
    public double[] stuckPad;
    public double[] button;
    public List<double[]> opened = new ArrayList<double[]>();
    public double[] clicks = {};
    public List<Press> presses = new ArrayList<Press>();
    public List<double[]> clickedPads = new ArrayList<double[]>();
    public int clicked;
    public int mostClicks;
    public long tries;

    public RouteSight blocks() {
        RouteSight out = new RouteSight();
        out.stage = stage;
        out.way = way;
        out.reached = reached;
        out.pads = pads;
        out.hops = hops;
        out.quirks = quirks;
        out.quirkPads = quirkPads;
        out.tried = tried;
        out.offMap = offMap;
        out.stuck = stuck;
        out.stuckPad = stuckPad;
        return out;
    }

    public static double[] flat(List<double[]> places) {
        double[] out = new double[3 * places.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.round(places.get(i / 3)[i % 3] * PER_BLOCK) / PER_BLOCK;
        }
        return out;
    }

    public static double[] sparse(double[] way) {
        int last = way.length / 3 - 1;
        if (last < 2) return way;
        BitSet kept = new BitSet(last + 1);
        kept.set(0);
        kept.set(last);
        Deque<int[]> open = new ArrayDeque<int[]>();
        open.push(new int[]{0, last});
        while (!open.isEmpty()) {
            int[] part = open.pop();
            int far = -1;
            double most = OFF_LINE * OFF_LINE;
            for (int i = part[0] + 1; i < part[1]; i++) {
                double off = offLineSq(way, 3 * i, 3 * part[0], 3 * part[1]);
                if (off > most) {
                    most = off;
                    far = i;
                }
            }
            if (far < 0) continue;
            kept.set(far);
            open.push(new int[]{part[0], far});
            open.push(new int[]{far, part[1]});
        }
        double[] out = new double[3 * kept.cardinality()];
        int to = 0;
        for (int i = kept.nextSetBit(0); i >= 0; i = kept.nextSetBit(i + 1), to += 3) System.arraycopy(way, 3 * i, out, to, 3);
        return out;
    }

    private static double offLineSq(double[] way, int at, int from, int to) {
        double along = 0.0;
        double length = 0.0;
        for (int axis = 0; axis < 3; axis++) {
            double line = way[to + axis] - way[from + axis];
            along += (way[at + axis] - way[from + axis]) * line;
            length += line * line;
        }
        double share = length == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, along / length));
        double out = 0.0;
        for (int axis = 0; axis < 3; axis++) {
            double off = way[from + axis] + (way[to + axis] - way[from + axis]) * share - way[at + axis];
            out += off * off;
        }
        return out;
    }
}
