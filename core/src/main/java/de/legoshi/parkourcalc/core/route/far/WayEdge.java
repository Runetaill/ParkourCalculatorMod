package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class WayEdge {

    private static final double HARDER = 1.3;
    private static final double UNTRIED = 2.0;
    private static final double MISSED = 0.5;
    private static final double GUESSED = 1.0;
    private static final double UNLANDED = 6.0;
    private static final double HOPELESS = 0.15;
    private static final double SAME_GAP = 0.01;
    private static final double LATER = 0.7;
    private static final double GROUND = 0.546;
    private static final double AIR = 0.91;
    private static final int MORE = 6;
    private static final int LEAST_MORE = 8;
    private static final int UNLIKELY = 10;
    private static final double DROP = 1.5;
    private static final double AROUND = 1.5;

    final StepLand.Node from;
    final StepLand.Node to;
    final int ticks;
    final List<HopLine> lines = new ArrayList<HopLine>();
    final List<StepArrival> shown = new ArrayList<StepArrival>();
    volatile int guess;
    double real = Double.POSITIVE_INFINITY;
    double took;
    double wasted;
    private final Map<Integer, Double> failed = new HashMap<Integer, Double>();
    private final List<Integer> asked = new ArrayList<Integer>();
    private int missed;
    private int guesses;
    private boolean fell;
    private int floor;
    private double far;
    private double landed;

    WayEdge(StepLand.Node from, StepLand.Node to, int ticks) {
        this.from = from;
        this.to = to;
        this.ticks = ticks;
    }

    boolean isKnown() {
        return real < Double.POSITIVE_INFINITY;
    }

    boolean isUnlikely() {
        return missed > UNLIKELY && guess <= 0;
    }

    boolean isMissed() {
        return missed > 0;
    }

    boolean drops() {
        return from.stands() && to.height < from.height - DROP;
    }

    synchronized boolean falls() {
        boolean out = !fell && real > AROUND * ticks && isKnown() && drops();
        fell |= out;
        return out;
    }

    synchronized int guesses() {
        return lines.isEmpty() && shown.isEmpty() && from.stands() ? guesses++ : Integer.MAX_VALUE;
    }

    synchronized void wastes(double seconds) {
        wasted += seconds;
    }

    void asks(int tick) {
        asked.add(tick);
    }

    int asked(int tick) {
        return (int) asked.stream().filter(one -> one <= tick).count();
    }

    int most(int possible) {
        return Math.max(possible, isKnown() ? (int) real + MORE : Math.max((int) (ticks * 1.5), possible) + LEAST_MORE);
    }

    double cost() {
        if (isKnown()) {
            return real;
        }
        int known = guess;
        double least = known > 0 ? known + GUESSED : (known < 0 ? UNLANDED : 0.0) + Math.max(ticks * HARDER + UNTRIED, floor == 0 ? 0 : floor + 1);
        return least + MISSED * missed;
    }

    double chance(FastPlayer player, int level) {
        double gap = gap(player);
        if (gap <= landed) {
            return 1.0;
        }
        return failed.entrySet().stream().anyMatch(one -> one.getKey() >= level && one.getValue() <= gap + SAME_GAP) ? HOPELESS : 1.0;
    }

    double gap(FastPlayer p) {
        double[] off = off(p);
        return Math.hypot(off[0], off[1]);
    }

    double[] off(FastPlayer p) {
        far = far == 0.0 ? far() : far;
        double[] pad = to.region;
        double x = p.posX + far * p.motionX;
        double z = p.posZ + far * p.motionZ;
        return new double[]{Math.max(0.0, pad[0] - x) - Math.max(0.0, x - pad[1]), Math.max(0.0, pad[2] - z) - Math.max(0.0, z - pad[3])};
    }

    private double far() {
        if (from.slime) {
            return StepFlight.offSlime((int) Math.max(ticks, isKnown() ? real : 0.0), 1.0)[0];
        }
        double out = 1.0;
        double kept = GROUND;
        for (int tick = 1; tick < ticks; tick++) {
            out += kept;
            kept *= AIR;
        }
        return out;
    }

    void lands(FastPlayer player, double seconds) {
        landed = Math.max(landed, gap(player));
        took = took == 0.0 ? seconds : LATER * took + (1.0 - LATER) * seconds;
    }

    void misses(double seconds) {
        missed++;
        wasted += seconds;
    }

    void misses(FastPlayer player, int level, int proven) {
        failed.merge(level, gap(player), Math::min);
        floor = floor == 0 ? proven : Math.min(floor, proven);
    }
}
