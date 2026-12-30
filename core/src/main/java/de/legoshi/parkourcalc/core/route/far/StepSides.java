package de.legoshi.parkourcalc.core.route.far;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

final class StepSides {

    static final double STUBBORN = 1000.0;
    private static final double MOST_TICKS = 1000.0;
    private static final double ACROSS = 40.0;

    private static final class Way {
        private final StepLand.Node node;
        private final double ticks;
        private final StepMap.Step step;
        private final Way next;

        private Way(StepLand.Node node, double ticks, StepMap.Step step, Way next) {
            this.node = node;
            this.ticks = ticks;
            this.step = step;
            this.next = next;
        }
    }

    private final StepMap steps;
    private final Map<StepLand.Node, Set<StepLand.Node>> used = new HashMap<StepLand.Node, Set<StepLand.Node>>();

    StepSides(StepMap steps) {
        this.steps = steps;
    }

    List<StepMap.Step> way(StepMap.Step stuck, Collection<StepArrival> there, Predicate<StepLand.Node> reached, ToDoubleFunction<StepMap.Step> risks) {
        Set<StepLand.Node> known = used.computeIfAbsent(stuck.from, node -> new HashSet<StepLand.Node>());
        there.stream().filter(at -> at.before != null).forEach(at -> known.add(at.before.node));
        PriorityQueue<Way> open = new PriorityQueue<Way>((a, b) -> Double.compare(a.ticks, b.ticks));
        Set<StepLand.Node> done = new HashSet<StepLand.Node>(Collections.singleton(stuck.from));
        grows(open, new Way(stuck.from, 0.0, null, null), done, step -> known.contains(step.from) ? StepMap.NEVER : risks.applyAsDouble(step) + turned(step, stuck));
        while (!open.isEmpty()) {
            Way way = open.poll();
            if (!done.add(way.node)) {
                continue;
            }
            if (reached.test(way.node)) {
                List<StepMap.Step> out = new ArrayList<StepMap.Step>();
                for (Way at = way; at.step != null; at = at.next) {
                    out.add(at.step);
                }
                return out;
            }
            grows(open, way, done, risks);
        }
        return Collections.emptyList();
    }

    private void grows(PriorityQueue<Way> open, Way way, Set<StepLand.Node> done, ToDoubleFunction<StepMap.Step> more) {
        for (StepMap.Step step : steps.into(way.node)) {
            double ticks = step.beside || done.contains(step.from) ? StepMap.NEVER : way.ticks + step.cost(step.from.bounce) + more.applyAsDouble(step);
            if (ticks < MOST_TICKS) {
                open.add(new Way(step.from, ticks, step, way));
            }
        }
    }

    private static double turned(StepMap.Step into, StepMap.Step stuck) {
        double x = into.to.x - into.from.x;
        double z = into.to.z - into.from.z;
        double onX = stuck.to.x - stuck.from.x;
        double onZ = stuck.to.z - stuck.from.z;
        double long2 = Math.hypot(x, z) * Math.hypot(onX, onZ);
        return ACROSS * (1.0 - (long2 < 1.0e-9 ? 0.0 : (x * onX + z * onZ) / long2));
    }
}
