package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopLine;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class WayShape {

    static final WayShape NONE = new WayShape(null, null);

    final List<HopLine> lines = new ArrayList<HopLine>(1);
    final List<StepArrival> shown = new ArrayList<StepArrival>(1);
    final Map<Integer, Double> failed = new ConcurrentHashMap<Integer, Double>(2);
    final Object from;
    final Object to;
    volatile int guess;
    volatile double real = Double.POSITIVE_INFINITY;
    volatile double took;
    volatile double wasted;
    volatile double landed;
    volatile int missed;
    volatile int floor;
    int guesses;
    boolean fell;

    WayShape(Object from, Object to) {
        this.from = from;
        this.to = to;
    }
}
