package de.legoshi.parkourcalc.core.route.far;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class WayShapes {

    private final Map<List<Object>, WayShape> all = new HashMap<List<Object>, WayShape>();
    private final List<WayShape> order = new ArrayList<WayShape>();
    final KeptLines kept = new KeptLines();

    static Object place(StepLand.Node node) {
        return Arrays.<Object>asList(node.kind, node.height, node.region[0], node.region[1], node.region[2], node.region[3]);
    }

    synchronized WayShape find(StepLand.Node from, StepLand.Node to) {
        return from.aim || to.aim || all.isEmpty() ? WayShape.NONE : all.getOrDefault(Arrays.asList(place(from), place(to)), WayShape.NONE);
    }

    synchronized WayShape of(StepLand.Node from, StepLand.Node to) {
        if (from.aim || to.aim) {
            return new WayShape(null, null);
        }
        return all.computeIfAbsent(Arrays.asList(place(from), place(to)), both -> {
            WayShape out = new WayShape(both.get(0), both.get(1));
            order.add(out);
            return out;
        });
    }

    synchronized List<WayShape> since(int seen) {
        return seen == order.size() ? new ArrayList<WayShape>() : new ArrayList<WayShape>(order.subList(seen, order.size()));
    }
}
