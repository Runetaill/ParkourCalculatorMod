package de.legoshi.parkourcalc.core.route.far;

import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

final class StepSpread {

    static final class Reach {
        final double[] left;
        final double[] beyond;
        private final int[] last;
        private int count;
        private int[] step = new int[1024];
        private int[] before = new int[1024];
        private double[] needs = new double[1024];
        private double[] ticks = new double[1024];

        private Reach(int nodes, int steps) {
            left = new double[nodes];
            beyond = new double[steps];
            last = new int[steps];
            Arrays.fill(left, StepMap.UNKNOWN);
            Arrays.fill(beyond, StepMap.UNKNOWN);
            Arrays.fill(last, -1);
        }

        private int adds(int id, double need, double after) {
            if (count == step.length) {
                step = Arrays.copyOf(step, 2 * count);
                before = Arrays.copyOf(before, 2 * count);
                needs = Arrays.copyOf(needs, 2 * count);
                ticks = Arrays.copyOf(ticks, 2 * count);
            }
            step[count] = id;
            before[count] = last[id];
            needs[count] = need;
            ticks[count] = after;
            last[id] = count;
            beyond[id] = Math.min(beyond[id], after);
            return count++;
        }

        double beyond(int id, double speed) {
            double out = StepMap.UNKNOWN;
            for (int i = last[id]; i >= 0; i = before[i]) {
                out = needs[i] <= speed ? Math.min(out, ticks[i]) : out;
            }
            return out;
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

    interface Stronger {
        double needs(StepMap.Step step);

        double more(StepMap.Step step);
    }

    Reach reach(boolean[] still, ToDoubleFunction<StepMap.Step> more, boolean[] wanted, double around) {
        return reach(still, more, null, wanted, around);
    }

    Reach reach(boolean[] still, ToDoubleFunction<StepMap.Step> more, Stronger stronger, boolean[] wanted, double around) {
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
                int way = -1 - at;
                if (tick <= out.beyond(out.step[way], out.needs[way])) {
                    reaches(out, open, out.step[way], tick, out.needs[way], still, more, stronger);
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
                reaches(out, open, steps[i], tick, 0.0, still, more, stronger);
            }
        }
        return out;
    }

    private void reaches(Reach out, Heap open, int id, double after, double need, boolean[] still, ToDoubleFunction<StepMap.Step> more, Stronger stronger) {
        int node = from[id];
        if (still != null && !still[node] || !springs[node] && after + least[id] >= out.left[node]) {
            return;
        }
        StepMap.Step step = all[id];
        reaches(out, open, step, after + more.applyAsDouble(step), need, still);
        double needs = springs[node] && stronger != null ? stronger.needs(step) : 0.0;
        if (needs > 0.0) {
            reaches(out, open, step, after + stronger.more(step), Math.max(need, needs), still);
        }
    }

    private void reaches(Reach out, Heap open, StepMap.Step step, double ticks, double need, boolean[] still) {
        int node = step.from.id;
        double there = ticks + step.cost(step.from.bounce);
        if (there < out.left[node]) {
            out.left[node] = there;
            open.add(there, node);
        }
        if (!springs[node]) {
            return;
        }
        double least = Math.max(need, step.weakest());
        double unfailed = step.unfailed();
        for (int i = first[node]; i < first[node + 1]; i++) {
            StepMap.Step into = all[steps[i]];
            if (still != null && !still[into.from.id] || !step.carried(into.bounce) || into.bounce < need) {
                continue;
            }
            springs(out, open, into, least, ticks + step.cost(least), step);
            if (unfailed > least && into.bounce >= unfailed) {
                springs(out, open, into, unfailed, ticks + step.cost(unfailed), step);
            }
        }
    }

    private void springs(Reach out, Heap open, StepMap.Step into, double least, double ticks, StepMap.Step step) {
        boolean strong = step.carried(into.springs()) && into.springs() >= least;
        double rest = Math.max(ticks + (strong ? 0.0 : into.stronger()), into.after());
        double speed = springs[into.from.id] ? into.bouncing(least) : 0.0;
        if (rest < out.beyond(into.id(), speed)) {
            open.add(rest, -1 - out.adds(into.id(), speed, rest));
        }
    }
}
