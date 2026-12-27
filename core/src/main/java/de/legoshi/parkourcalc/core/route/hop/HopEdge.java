package de.legoshi.parkourcalc.core.route.hop;

final class HopEdge {

    private static final double DIAGONAL = Math.sqrt(2.0);

    static final class Lane {
        private final double low;
        private final double edge;
        private final double back;
        private final double dark;
        private final HopRunup open;
        private final byte[] ticks;
        private final HopRunup dim;
        private final byte[] dips;

        private Lane(double back, double last, double low, double lead, double push, double dark, int hop, HopRunup.Floors floors) {
            this.low = low;
            this.back = back;
            this.dark = dark;
            this.edge = Math.min(last, low);
            double need = low - edge - push;
            this.open = floors.on(edge - back, 0);
            this.ticks = open.ticks(lead, need);
            this.dim = dark < back ? null : floors.on(edge - back, hop);
            this.dips = dim == null ? null : dim.ticks(lead, need);
        }

        int runup(int count, double[] places, double[] speeds, int[] steps) {
            int out = HopRunup.NEVER;
            for (int i = 0; i < count; i++) {
                double q = places[i];
                if (q >= low) {
                    return 0;
                }
                out = Math.min(out, open.at(ticks, q - edge, steps[i]));
                if (dim != null) {
                    double from = Math.min(q, dark);
                    int walks = (int) ((q - from) / HopRunup.FASTEST);
                    if (walks < out) {
                        out = Math.min(out, walks + dim.at(dips, from - edge, walks > 0 ? HopRunup.FASTEST : speeds[i]));
                    }
                }
            }
            return out;
        }
    }

    private final double[] floor;
    private final double[] edge;
    private final double[] dip;
    private final int hop;
    private final double[] to;
    private final double lead;
    private final double push;
    private final double[] lows = new double[HopShade.WAYS];
    private final double[] highs = new double[HopShade.WAYS];
    private final Lane[] lanes = new Lane[2 * HopShade.WAYS];

    HopEdge(double[] floor, double[] edge, double[] to, double lead, double push, double[] dip, int hop) {
        this.floor = floor;
        this.edge = edge;
        this.dip = dip;
        this.hop = hop;
        this.to = to;
        this.lead = lead;
        this.push = push;
        for (int way = 0; way < HopShade.WAYS; way++) {
            lows[way] = HopShade.low(way, to) * scale(way);
            highs[way] = HopShade.high(way, to) * scale(way);
        }
    }

    private static double scale(int way) {
        return way < 2 ? 1.0 : 1.0 / DIAGONAL;
    }

    int side(int way, double least, double most) {
        double scale = scale(way);
        return most * scale < lows[way] ? 2 * way : least * scale > highs[way] ? 2 * way + 1 : -1;
    }

    Lane lane(int side, HopRunup.Floors floors) {
        Lane out = lanes[side];
        if (out == null) {
            int way = side / 2;
            double scale = scale(way);
            out = side % 2 == 0
                    ? new Lane(HopShade.low(way, floor) * scale, HopShade.high(way, edge) * scale, lows[way], lead, push, dip == null ? Double.NEGATIVE_INFINITY : HopShade.high(way, dip) * scale, hop, floors)
                    : new Lane(-HopShade.high(way, floor) * scale, -(HopShade.low(way, edge) * scale), -highs[way], lead, push, dip == null ? Double.NEGATIVE_INFINITY : -HopShade.low(way, dip) * scale, hop, floors);
            lanes[side] = out;
        }
        return out;
    }
}
