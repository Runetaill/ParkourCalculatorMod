package de.legoshi.parkourcalc.core.route.far;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class WayShape {

    static final WayShape NONE = new WayShape(null, null);

    final List<WayLanding> lines = new ArrayList<WayLanding>(1);
    final Set<String> texts = new HashSet<String>(2);
    final List<WayLanding> shown = new ArrayList<WayLanding>(1);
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
