package de.legoshi.parkourcalc.core.route.hop;

final class HopCast {

    static final int LONGEST = 100;
    private static final double DIAGONAL = Math.sqrt(2.0);
    private static final int SIDES = 2 * HopShade.WAYS;

    private static final class Later {
        private final int[] counts = new int[SIDES];
        private final double[][] places = new double[SIDES][0];
        private final double[][] speeds = new double[SIDES][0];
        private final int[][] steps = new int[SIDES][0];
        private int turn;
    }

    private final HopRunup.Floors floors;
    private final double[][] spans = new double[LONGEST][];
    private final int[] spanned = new int[LONGEST];
    private final Later[] later = new Later[LONGEST];
    private HopShade shade;
    private int turn;

    HopCast(HopRunup.Floors floors) {
        this.floors = floors;
    }

    static double[] sides(double[] box) {
        double[] out = new double[SIDES];
        for (int way = 0; way < HopShade.WAYS; way++) {
            out[2 * way] = HopShade.low(way, box);
            out[2 * way + 1] = HopShade.high(way, box);
        }
        return out;
    }

    private void on(HopShade next) {
        if (shade != next) {
            shade = next;
            turn++;
        }
    }

    boolean reaches(HopShade from, double[] sides, int ticks) {
        on(from);
        double[] span = spans[ticks];
        if (span == null) {
            span = spans[ticks] = new double[SIDES];
        }
        if (spanned[ticks] != turn) {
            spanned[ticks] = turn;
            spans(from, HopGuide.LEAD[ticks], HopGuide.PUSH[ticks], span);
        }
        for (int i = 0; i < SIDES; i += 2) {
            if (span[i] > sides[i + 1] || span[i + 1] < sides[i]) {
                return false;
            }
        }
        return true;
    }

    private static void spans(HopShade from, double lead, double push, double[] out) {
        double[] all = from.corners();
        int half = from.half();
        for (int way = 0, i = 0; way < HopShade.WAYS; way++) {
            double low = Double.POSITIVE_INFINITY;
            double high = Double.NEGATIVE_INFINITY;
            for (int end = from.end(way); i < end; i++) {
                double v = all[i] + lead * all[half + i];
                low = v < low ? v : low;
                high = v > high ? v : high;
            }
            double wide = way < 2 ? push : push * DIAGONAL;
            out[2 * way] = low - wide;
            out[2 * way + 1] = high + wide;
        }
    }

    int runup(HopShade from, int gone, HopEdge edge, int most) {
        on(from);
        Later at = later[gone];
        if (at == null) {
            at = later[gone] = new Later();
        }
        if (at.turn != turn) {
            at.turn = turn;
            java.util.Arrays.fill(at.counts, -1);
        }
        int out = 0;
        for (int way = 0; way < HopShade.WAYS && out < most; way++) {
            int side = edge.side(way, from.least(way), from.most(way));
            if (side < 0) {
                continue;
            }
            HopEdge.Lane lane = edge.lane(side, floors);
            int n = at.counts[side];
            if (n < 0) {
                n = later(at, side, gone);
            }
            out = Math.max(out, lane.runup(n, at.places[side], at.speeds[side], at.steps[side]));
        }
        return out;
    }

    private int later(Later at, int side, int gone) {
        int way = side / 2;
        double scale = (way < 2 ? 1.0 : 1.0 / DIAGONAL) * (side % 2 == 0 ? 1.0 : -1.0);
        double[] all = shade.corners();
        int first = shade.first(way);
        int half = shade.half() + first;
        int count = shade.end(way) - first;
        if (at.places[side].length < count) {
            at.places[side] = new double[count + SIDES];
            at.speeds[side] = new double[count + SIDES];
            at.steps[side] = new int[count + SIDES];
        }
        for (int i = 0; i < count; i++) {
            double speed = all[half + i] * scale;
            at.places[side][i] = all[first + i] * scale + (speed * HopGuide.LEAD[gone] + HopGuide.PUSH[gone]);
            at.speeds[side][i] = speed * HopShade.kept(gone) + HopShade.gained(gone);
            at.steps[side][i] = floors.speed(at.speeds[side][i]);
        }
        at.counts[side] = count;
        return count;
    }
}
