package de.legoshi.parkourcalc.core.route.far;

import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

final class StepSpread {

    static final class Reach {
        final double[] left;
        final double[] beyond;

        private Reach(int nodes, int steps) {
            left = new double[nodes];
            beyond = new double[steps];
            Arrays.fill(left, StepMap.UNKNOWN);
            Arrays.fill(beyond, StepMap.UNKNOWN);
        }

        double left(StepLand.Node node) {
            return left[node.id];
        }
    }

    private static final class Heap {
        private double[] ticks = new double[1024];
        private int[] at = new int[1024];
        private int size;

        private void add(double tick, int id) {
            if (size == at.length) {
                ticks = Arrays.copyOf(ticks, 2 * size);
                at = Arrays.copyOf(at, 2 * size);
            }
            int i = size++;
            while (i > 0) {
                int up = (i - 1) >> 1;
                if (ticks[up] <= tick) {
                    break;
                }
                ticks[i] = ticks[up];
                at[i] = at[up];
                i = up;
            }
            ticks[i] = tick;
            at[i] = id;
        }

        private void drops() {
            double tick = ticks[--size];
            int id = at[size];
            int i = 0;
            while (2 * i + 1 < size) {
                int down = 2 * i + 1;
                down += down + 1 < size && ticks[down + 1] < ticks[down] ? 1 : 0;
                if (ticks[down] >= tick) {
                    break;
                }
                ticks[i] = ticks[down];
                at[i] = at[down];
                i = down;
            }
            ticks[i] = tick;
            at[i] = id;
        }
    }

    private final List<StepLand.Node> aims;
    private final int[] first;
    private final int[] steps;
    private final int[] from;
    private final int[] least;
    private final StepMap.Step[] all;
    private final boolean[] springs;

    StepSpread(List<StepLand.Node> aims, List<List<StepMap.Step>> back, int count) {
        this.aims = aims;
        first = new int[back.size() + 1];
        steps = new int[count];
        from = new int[count];
        least = new int[count];
        all = new StepMap.Step[count];
        springs = new boolean[back.size()];
        int at = 0;
        for (int node = 0; node < back.size(); node++) {
            first[node] = at;
            for (StepMap.Step step : back.get(node)) {
                steps[at++] = step.id();
                all[step.id()] = step;
                from[step.id()] = step.from.id;
                least[step.id()] = step.ticks;
                springs[step.from.id] = StepBounces.springs(step.from);
                springs[node] = StepBounces.springs(step.to);
            }
        }
        first[back.size()] = at;
    }

    Reach reach(boolean[] still, ToDoubleFunction<StepMap.Step> more, boolean[] wanted, double around) {
        Reach out = new Reach(springs.length, all.length);
        Heap open = new Heap();
        for (StepLand.Node aim : aims) {
            if (still == null || still[aim.id]) {
                out.left[aim.id] = 0.0;
                open.add(0.0, aim.id);
            }
        }
        double most = Double.MAX_VALUE;
        while (open.size > 0 && open.ticks[0] <= most) {
            double tick = open.ticks[0];
            int at = open.at[0];
            open.drops();
            if (at < 0) {
                if (tick <= out.beyond[-1 - at]) {
                    reaches(out, open, -1 - at, tick, still, more);
                }
                continue;
            }
            if (tick > out.left[at] || springs[at]) {
                continue;
            }
            if (wanted != null && wanted[at]) {
                most = Math.min(most, tick + around);
            }
            for (int i = first[at]; i < first[at + 1]; i++) {
                reaches(out, open, steps[i], tick, still, more);
            }
        }
        return out;
    }

    private void reaches(Reach out, Heap open, int id, double after, boolean[] still, ToDoubleFunction<StepMap.Step> more) {
        int node = from[id];
        if (still != null && !still[node] || !springs[node] && after + least[id] >= out.left[node]) {
            return;
        }
        StepMap.Step step = all[id];
        double ticks = after + more.applyAsDouble(step);
        double there = ticks + step.cost(step.from.bounce);
        if (there < out.left[node]) {
            out.left[node] = there;
            open.add(there, node);
        }
        for (int i = springs[node] ? first[node] : first[node + 1]; i < first[node + 1]; i++) {
            StepMap.Step into = all[steps[i]];
            if (still != null && !still[into.from.id] || ticks + step.ticks >= out.beyond[steps[i]] || !step.carried(into.springs())) {
                continue;
            }
            double rest = Math.max(ticks + step.cost(into.springs()), into.after());
            if (rest < out.beyond[steps[i]]) {
                out.beyond[steps[i]] = rest;
                open.add(rest, -1 - steps[i]);
            }
        }
    }
}
