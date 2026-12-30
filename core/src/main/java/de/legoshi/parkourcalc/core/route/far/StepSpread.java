package de.legoshi.parkourcalc.core.route.far;

import java.util.Arrays;
import java.util.List;
import java.util.function.ToDoubleFunction;

final class StepSpread {

    private static final double PROVEN = 10.0;
    static final int NONE = -1;
    private static final int[] NOTHING = new int[0];

    static final class Reach {
        final double[] left;
        private final double[] beyond;
        private final int[] slots;
        private final int[] last;
        private int count;
        private int[] step;
        private int[] before;
        private double[] needs;
        private double[] ticks;
        private int[] next;
        private final int[] via;
        private StepMap.Step[] all;

        private Reach(double[] left, double[] beyond, int[] slots) {
            this.left = left;
            this.beyond = beyond;
            this.slots = slots;
            this.last = null;
            this.via = null;
        }

        Reach(int nodes, int[] slots, int steps) {
            this.slots = slots;
            left = new double[nodes];
            beyond = new double[steps];
            last = new int[steps];
            step = new int[1024];
            before = new int[1024];
            needs = new double[1024];
            ticks = new double[1024];
            next = new int[1024];
            via = new int[nodes];
            Arrays.fill(via, NONE);
            Arrays.fill(left, StepMap.UNKNOWN);
            Arrays.fill(beyond, StepMap.UNKNOWN);
            Arrays.fill(last, -1);
        }

        int adds(int id, double need, double after, int then) {
            if (count == step.length) {
                step = Arrays.copyOf(step, 2 * count);
                before = Arrays.copyOf(before, 2 * count);
                needs = Arrays.copyOf(needs, 2 * count);
                ticks = Arrays.copyOf(ticks, 2 * count);
                next = Arrays.copyOf(next, 2 * count);
            }
            next[count] = then;
            step[count] = id;
            int slot = slots[id];
            needs[count] = need;
            ticks[count] = after;
            int sooner = -1;
            int later = last[slot];
            while (later >= 0 && ticks[later] < after) {
                sooner = later;
                later = before[later];
            }
            while (later >= 0 && needs[later] >= need) {
                later = before[later];
            }
            before[count] = later;
            if (sooner < 0) {
                last[slot] = count;
            } else {
                before[sooner] = count;
            }
            beyond[slot] = Math.min(beyond[slot], after);
            return count++;
        }

        Reach rests() {
            return new Reach(left, beyond, slots);
        }

        double beyond(int id) {
            return slots[id] < 0 ? StepMap.UNKNOWN : beyond[slots[id]];
        }

        double beyond(int id, double speed) {
            int at = at(id, speed);
            return at < 0 ? StepMap.UNKNOWN : ticks[at];
        }

        private int at(int id, double speed) {
            for (int i = slots[id] < 0 ? -1 : last[slots[id]]; i >= 0; i = before[i]) {
                if (needs[i] <= speed) {
                    return i;
                }
            }
            return NONE;
        }

        int then(int id, double speed) {
            int at = at(id, speed);
            if (at >= 0) {
                return next[at];
            }
            for (int i = slots[id] < 0 ? -1 : last[slots[id]]; i >= 0; i = before[i]) {
                at = at < 0 || needs[i] < needs[at] ? i : at;
            }
            return at < 0 ? NONE : next[at];
        }

        int via(int node) {
            return via[node];
        }

        StepMap.Step step(int id) {
            return all[id];
        }

        static int place(int via) {
            return via < NONE ? NONE - 1 - via : NONE;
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
    private final int[] slots;
    private final int slotted;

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
        slots = new int[count];
        Arrays.fill(slots, -1);
        int slot = 0;
        for (int node = 0; node < springs.length; node++) {
            for (int i = first[node]; springs[node] && i < first[node + 1]; i++) {
                slots[steps[i]] = slot++;
            }
        }
        slotted = slot;
    }

    Reach reach(StepPrices prices, boolean[] still, ToDoubleFunction<StepMap.Step> more, boolean[] wanted, double around, int[][] proven) {
        Reach out = new Reach(springs.length, slots, slotted);
        out.all = all;
        Heap open = new Heap();
        for (StepLand.Node aim : aims) {
            if (still == null || still[aim.id]) {
                out.left[aim.id] = aim.off;
                open.add(aim.off, aim.id);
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
                    reaches(out, open, out.step[way], tick, out.needs[way], prices, still, more);
                }
                continue;
            }
            if (tick > out.left[at] || springs[at]) {
                continue;
            }
            for (int start : proven == null || proven[at] == null ? NOTHING : proven[at]) {
                if (tick + PROVEN < out.left[start]) {
                    out.left[start] = tick + PROVEN;
                    out.via[start] = NONE - 1 - at;
                    open.add(tick + PROVEN, start);
                }
            }
            if (wanted != null && wanted[at]) {
                most = Math.min(most, tick + around);
            }
            for (int i = first[at]; i < first[at + 1]; i++) {
                reaches(out, open, steps[i], tick, 0.0, prices, still, more);
            }
        }
        return out;
    }

    private void reaches(Reach out, Heap open, int id, double after, double need, StepPrices prices, boolean[] still, ToDoubleFunction<StepMap.Step> more) {
        int node = from[id];
        if (still != null && !still[node] || !springs[node] && after + least[id] >= out.left[node]) {
            return;
        }
        StepMap.Step step = all[id];
        double ticks = after + more.applyAsDouble(step);
        double there = ticks + prices.cost(step, step.from.bounce);
        if (there < out.left[node]) {
            out.left[node] = there;
            out.via[node] = id;
            open.add(there, node);
        }
        if (!springs[node]) {
            return;
        }
        double least = Math.max(need, prices.weakest(step));
        double unfailed = prices.unfailed(step);
        for (int i = first[node]; i < first[node + 1]; i++) {
            StepMap.Step into = all[steps[i]];
            if (still != null && !still[into.from.id] || !prices.carried(step, into.bounce) || into.bounce < need) {
                continue;
            }
            springs(out, open, into, least, ticks + prices.cost(step, least), step, prices);
            if (unfailed > least && into.bounce >= unfailed) {
                springs(out, open, into, unfailed, ticks + prices.cost(step, unfailed), step, prices);
            }
        }
    }

    private void springs(Reach out, Heap open, StepMap.Step into, double least, double ticks, StepMap.Step step, StepPrices prices) {
        double speeds = prices.springs(into);
        boolean strong = prices.carried(step, speeds) && speeds >= least;
        double rest = Math.max(ticks + (strong ? 0.0 : prices.stronger(into)), prices.after(into));
        double speed = springs[into.from.id] ? prices.bouncing(into, least) : 0.0;
        if (rest < out.beyond(into.id(), speed)) {
            open.add(rest, -1 - out.adds(into.id(), speed, rest, step.id()));
        }
    }
}
