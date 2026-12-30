package de.legoshi.parkourcalc.core.route.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CopyOnWriteArrayList;

public final class RouteTimes {

    private static final double NANOS = 1.0e9;
    private static final long NOTED_NANOS = 100_000_000L;
    private static final int MOST_NOTED = 2000;
    private static final Span NOTHING = new Span(null, null);
    private static final Map<String, Sum> SUMS = new HashMap<String, Sum>();
    private static final List<Lane> ALL = new CopyOnWriteArrayList<Lane>();
    private static final ThreadLocal<Lane> LANES = ThreadLocal.withInitial(Lane::new);

    private RouteTimes() {
    }

    private static final class Sum {
        private long own;
        private long whole;
        private long calls;
        private long longest;
    }

    private static final class Lane {
        private final Deque<Span> open = new ArrayDeque<Span>();
        private final StringBuilder parts = new StringBuilder();
        private volatile Span now;

        private Lane() {
            ALL.add(this);
        }

        private void notes(Span span, long own) {
            if (own >= NOTED_NANOS && parts.length() < MOST_NOTED) {
                parts.append(String.format(Locale.ROOT, ", %.1f s %s", own / NANOS, span.name));
            }
        }
    }

    public static final class Span implements AutoCloseable {
        private final Lane lane;
        private final String name;
        private final long began;
        private long inside;

        private Span(Lane lane, String name) {
            this.lane = lane;
            this.name = name;
            this.began = lane == null ? 0L : System.nanoTime();
        }

        @Override
        public void close() {
            if (lane == null) {
                return;
            }
            long took = System.nanoTime() - began;
            lane.open.pop();
            Span outer = lane.open.peek();
            lane.now = outer;
            if (outer != null) {
                outer.inside += took;
                lane.notes(this, took - inside);
            }
            synchronized (SUMS) {
                Sum sum = SUMS.computeIfAbsent(name, k -> new Sum());
                sum.own += took - inside;
                sum.whole += took;
                sum.calls++;
                sum.longest = Math.max(sum.longest, took);
            }
        }
    }

    public static Span span(String name) {
        if (!RouteWhy.on()) {
            return NOTHING;
        }
        Lane lane = LANES.get();
        if (lane.open.isEmpty()) {
            lane.parts.setLength(0);
        }
        Span out = new Span(lane, name);
        lane.open.push(out);
        lane.now = out;
        return out;
    }

    public static String parts() {
        return LANES.get().parts.toString();
    }

    public static void runs() {
        long now = System.nanoTime();
        Map<String, double[]> open = new TreeMap<String, double[]>();
        for (Lane lane : ALL) {
            Span span = lane.now;
            if (span != null) {
                double[] sum = open.computeIfAbsent(span.name, k -> new double[2]);
                sum[0]++;
                sum[1] = Math.max(sum[1], (now - span.began) / NANOS);
            }
        }
        open.forEach((name, sum) -> RouteWhy.says("  %.0f THREADS in %s, longest for %.1f s", sum[0], name, sum[1]));
    }

    public static void says(String when) {
        if (!RouteWhy.on()) {
            return;
        }
        List<Map.Entry<String, Sum>> rows;
        synchronized (SUMS) {
            rows = new ArrayList<Map.Entry<String, Sum>>(SUMS.entrySet());
            rows.sort((a, b) -> Long.compare(b.getValue().own, a.getValue().own));
            double all = Math.max(1.0, rows.stream().mapToLong(row -> row.getValue().own).sum());
            RouteWhy.says("TIMES %s, %.1f thread seconds", when, all / NANOS);
            for (Map.Entry<String, Sum> row : rows) {
                Sum sum = row.getValue();
                RouteWhy.says("  %5.1f %% %8.2f s own %8.2f s with inner parts %8d calls %7.1f ms longest  %s", 100.0 * sum.own / all, sum.own / NANOS, sum.whole / NANOS, sum.calls, sum.longest / 1.0e6, row.getKey());
            }
        }
    }
}
