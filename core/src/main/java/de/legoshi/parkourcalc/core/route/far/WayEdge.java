package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class WayEdge {

    static final int MOST_LINES = 4;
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
    private final WayShapes shapes;
    private volatile WayShape shape;
    private List<Integer> asked = Collections.emptyList();
    private double far;

    WayEdge(StepLand.Node from, StepLand.Node to, int ticks, WayShapes shapes) {
        this.from = from;
        this.to = to;
        this.ticks = ticks;
        this.shapes = shapes;
        shape = shapes.find(from, to);
    }

    WayShape shape() {
        return shape;
    }

    void learns(WayShape known) {
        shape = shape == WayShape.NONE ? known : shape;
    }

    synchronized WayShape own() {
        if (shape == WayShape.NONE) {
            shape = shapes.of(from, to);
        }
        return shape;
    }

    double real() {
        return shape.real;
    }

    double least() {
        return Math.min(ticks, shape.real);
    }

    boolean isKnown() {
        return shape.real < Double.POSITIVE_INFINITY;
    }

    boolean isUnlikely() {
        WayShape s = shape;
        return s.missed > UNLIKELY && s.guess <= 0;
    }

    boolean isMissed() {
        return shape.missed > 0;
    }

    int known() {
        WayShape s = shape;
        synchronized (s) {
            return s.lines.size() + s.shown.size();
        }
    }

    void shows(List<StepArrival> landings) {
        WayShape s = own();
        synchronized (s) {
            if (s.lines.size() < MOST_LINES) {
                landings.forEach(landing -> s.shown.add(new WayLanding(landing)));
            }
        }
    }

    void takes(int ticks) {
        WayShape s = own();
        synchronized (s) {
            s.real = Math.min(s.real, ticks);
        }
    }

    boolean drops() {
        return from.stands() && to.height < from.height - DROP;
    }

    boolean falls() {
        if (!isKnown() || shape.real <= AROUND * ticks || !drops()) {
            return false;
        }
        WayShape s = own();
        synchronized (s) {
            boolean out = !s.fell;
            s.fell = true;
            return out;
        }
    }

    int guesses() {
        if (!from.stands()) {
            return Integer.MAX_VALUE;
        }
        WayShape s = own();
        synchronized (s) {
            return s.lines.isEmpty() && s.shown.isEmpty() ? s.guesses++ : Integer.MAX_VALUE;
        }
    }

    void guess(int ticks) {
        own().guess = ticks;
    }

    void wastes(double seconds) {
        WayShape s = own();
        synchronized (s) {
            s.wasted += seconds;
        }
    }

    void asks(int tick) {
        asked = asked.isEmpty() ? new ArrayList<Integer>(2) : asked;
        asked.add(tick);
    }

    int asked(int tick) {
        return (int) asked.stream().filter(one -> one <= tick).count();
    }

    int most(int possible) {
        return Math.max(possible, isKnown() ? (int) real() + MORE : Math.max((int) (ticks * 1.5), possible) + LEAST_MORE);
    }

    double cost() {
        WayShape s = shape;
        double real = s.real;
        if (real < Double.POSITIVE_INFINITY) {
            return real;
        }
        int known = s.guess;
        double least = known > 0 ? known + GUESSED : (known < 0 ? UNLANDED : 0.0) + Math.max(ticks * HARDER + UNTRIED, s.floor == 0 ? 0 : s.floor + 1);
        return least + MISSED * s.missed;
    }

    double chance(FastPlayer player, int level) {
        WayShape s = shape;
        double gap = gap(player);
        if (gap <= s.landed) {
            return 1.0;
        }
        return s.failed.entrySet().stream().anyMatch(one -> one.getKey() >= level && one.getValue() <= gap + SAME_GAP) ? HOPELESS : 1.0;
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
            return StepFlight.offSlime((int) Math.max(ticks, isKnown() ? real() : 0.0), 1.0)[0];
        }
        double out = 1.0;
        double kept = GROUND;
        for (int tick = 1; tick < ticks; tick++) {
            out += kept;
            kept *= AIR;
        }
        return out;
    }

    double took() {
        return shape.took;
    }

    double wasted() {
        return shape.wasted;
    }

    void lands(FastPlayer player, double seconds) {
        WayShape s = own();
        double gap = gap(player);
        synchronized (s) {
            s.landed = Math.max(s.landed, gap);
            s.took = s.took == 0.0 ? seconds : LATER * s.took + (1.0 - LATER) * seconds;
        }
    }

    void misses(double seconds) {
        WayShape s = own();
        synchronized (s) {
            s.missed++;
            s.wasted += seconds;
        }
    }

    void misses(FastPlayer player, int level, int proven) {
        WayShape s = own();
        double gap = gap(player);
        synchronized (s) {
            s.failed.merge(level, gap, Math::min);
            s.floor = s.floor == 0 ? proven : Math.min(s.floor, proven);
        }
    }
}
