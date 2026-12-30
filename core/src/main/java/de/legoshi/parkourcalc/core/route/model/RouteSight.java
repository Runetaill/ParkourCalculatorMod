package de.legoshi.parkourcalc.core.route.model;

import java.util.ArrayList;
import java.util.List;

public final class RouteSight {

    public enum Stage { JUMPS, BLOCKS, BUTTONS }

    public static final class Press {
        public double[] way = {};
        public double[] clicks = {};
    }

    private static final double PER_BLOCK = 1000.0;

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
    public int stuckTries;
    public double stuckShort = Double.NaN;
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
        out.stuckTries = stuckTries;
        out.stuckShort = stuckShort;
        return out;
    }

    public static double[] flat(List<double[]> places) {
        double[] out = new double[3 * places.size()];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.round(places.get(i / 3)[i % 3] * PER_BLOCK) / PER_BLOCK;
        }
        return out;
    }
}
