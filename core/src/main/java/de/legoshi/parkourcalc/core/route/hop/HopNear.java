package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

public final class HopNear {

    private static final double[] SLACKS = {0.002, 0.02, 0.15};
    private static final double AROUND = 1.5;
    private static final double SEED_NANOS = 2.5e7;
    private static final double SEED_TICKS = 16.0;
    private static final double STEP_NANOS = 3.0e8;
    private static final double STEP_TICKS = 28.0;
    private static final double OTHERS = 2.3;
    private static final double LOOSER = 0.7;
    private static final double LONGER = 4.0;
    private static final double MOST_NANOS = 1.0e10;
    private static final double MOST_COST = 6.0e10;
    private static final double FIRST_NANOS = 1.0e8;
    private static final double BARE = 0.05;
    private static final double INSIDE = 0.3;
    private static final double[] SHARES = {3.0, 1.0, 1.0};
    private static final double FELT = 0.01;
    private static final double CLOSER = 0.95;
    private static final double CLOSE = 0.9;
    private static final double SAFER = 1.0e-3;
    private static final double LEAST = 2.0e-4;
    private static final double ROUGHLY = 1.0e-3;
    private static final double TIGHTER = 0.7;
    private static final double REFUSED = 3.0e-3;
    private static final double DUE = 1.0e-5;
    private static final double WAITS = 4.0;
    private static final double FARTHEST = 0.3;
    private static final double BESIDE = 0.01;
    private static final double SHIFTED = 4.0;
    private static final int PAIRS = 30;
    private static final int LOOPS = 60;
    private static final double CARRIES = 5.0;
    private static final int LANDED = 3;
    private static final int WIDTH = 12;
    private static final int FEW = 6;
    private static final int MOST_LINES = 2500;
    private static final long MOST_SOLVES = 20L;
    private static final long MORE_SOLVES = 40L;
    private static final int LONGEST = 64;
    private static final int TRIES = 4;
    private static final long EXACT_NANOS = 800_000_000L;
    private static final int GONE = 99;
    private static final long MOST_CLIMBS = Runtime.getRuntime().maxMemory() / 1_000_000L;

    private static final class Way {
        private final HopTail tail;
        private final HopNode[] line;
        private final double miss;
        private final double[][][] spots;
        private final double[] weight;

        private Way(HopTail tail, double miss, double[][][] spots, double[] weight) {
            this.tail = tail;
            this.line = tail.end().line();
            this.miss = miss;
            this.spots = spots;
            this.weight = weight;
        }
    }

    private static final class Climb {
        private final Way way;
        private final double[] used;
        private final Map<List<Object>, Integer> tried = new HashMap<List<Object>, Integer>();
        private double cost;
        private boolean shifted;
        private double failed = Double.POSITIVE_INFINITY;

        private Climb(Way way, double[] used) {
            this.way = way;
            this.used = used;
        }

        private double rank() {
            return Math.sqrt(Math.max(way.miss, 0.0) + (failed < Double.POSITIVE_INFINITY ? REFUSED : ROUGHLY)) * (1.0 + WAITS * (cost + used[0]));
        }
    }

    private static final class Window {
        private final int from;
        private final int to;
        private final boolean same;
        private final double slack;
        private final double nanos;
        private final double cost;

        private Window(int from, int to, boolean same, double slack, double nanos, double cost) {
            this.from = from;
            this.to = to;
            this.same = same;
            this.slack = slack;
            this.nanos = nanos;
            this.cost = cost;
        }

        private List<Object> name() {
            return Arrays.<Object>asList(from, to, same, slack);
        }
    }

    private final FastWorld world;
    private final HopScenes scenes;
    private final Way old;
    private final List<Window> windows = new ArrayList<Window>();
    private final Set<Object> done = new HashSet<Object>();
    private final List<Climb> fresh = new ArrayList<Climb>();
    private final List<Climb> climbs = new ArrayList<Climb>();
    private final Map<Object, Double> refused = new HashMap<Object, Double>();
    private int next;
    private final double[] spent = new double[3];
    private volatile boolean won;
    private volatile int parts = 1;
    private final HopTail loose;
    private final HopLines lines;
    private final List<int[]> cuts;
    private int cut;

    public HopNear(HopScenes scenes, FastWorld world, HopTail tail, FastPlayer[] states) {
        this.scenes = scenes;
        this.world = world;
        double[][][] spots = new double[2][2][states.length];
        for (int i = 0; i < states.length; i++) {
            spots[0][0][i] = states[i].posX;
            spots[0][1][i] = states[i].posZ;
            spots[1][0][i] = states[i].motionX;
            spots[1][1][i] = states[i].motionZ;
        }
        old = new Way(tail, 0.0, spots, null);
        loose = tail.eased(FARTHEST);
        cuts = cuts(old);
        lines = loose == null ? null : new HopLines(loose, spots[0], -1, WIDTH);
        scenes.covers(world, states);
        List<Integer> joints = joints(old);
        for (int from : joints) {
            for (int to : joints) {
                int size = to - from;
                for (int kind = 0; kind < 2 && size > 1 && size <= LONGEST; kind++) {
                    double scale = Math.pow(size * (kind == 0 ? 1.0 : OTHERS) / SEED_TICKS, 2.0);
                    for (int tries = 0; tries < TRIES; tries++) {
                        double nanos = SEED_NANOS * scale * Math.pow(LONGER, tries);
                        for (int i = 0; i < SLACKS.length; i++) {
                            windows.add(new Window(from, to, kind == 0, SLACKS[i], Math.min(nanos, MOST_NANOS), nanos * (1.0 + LOOSER * i)));
                        }
                    }
                }
            }
        }
        windows.sort(Comparator.comparingDouble(window -> window.cost));
    }

    public void sharesWith(int parts) {
        this.parts = parts;
    }

    public boolean isWon() {
        return won;
    }

    public boolean next(BooleanSupplier over, HopSearch.Keys taken) {
        Window window = null;
        Climb climb = null;
        HopNode less = less();
        if (less != null) {
            drops(less, () -> won || over.getAsBoolean(), taken);
            return true;
        }
        int lane = -1;
        synchronized (this) {
            while (next < windows.size() && done.contains(windows.get(next).name())) {
                next++;
            }
            boolean[] open = {next < windows.size(), !fresh.isEmpty(), !climbs.isEmpty()};
            for (int i = 0; i < open.length; i++) {
                lane = open[i] && (lane < 0 || spent[i] / SHARES[i] < spent[lane] / SHARES[lane]) ? i : lane;
            }
            window = lane == 0 ? windows.get(next++) : null;
            climb = lane == 1 ? first(fresh) : lane == 2 ? first(climbs) : null;
        }
        if (lane < 0) {
            return false;
        }
        BooleanSupplier ends = () -> won || over.getAsBoolean();
        long since = System.nanoTime();
        if (window != null) {
            starts(window, ends);
        } else if (climbs(climb, ends, taken)) {
            won = true;
        }
        synchronized (this) {
            spent[lane] += System.nanoTime() - since;
            if (climb != null) {
                climb.used[0] += (System.nanoTime() - since) / 1.0e9;
            }
        }
        return true;
    }

    public boolean isDue() {
        return !won && lines != null && lines.isQuick() && lines.isReady();
    }

    public boolean changes(BooleanSupplier until, HopSearch.Keys taken) {
        BooleanSupplier over = () -> won || until.getAsBoolean();
        if (!isDue()) {
            return false;
        }
        HopLines.Line line = lines.next(over);
        if (line != null && line.at.miss < DUE && isLanded(new Climb(new Way(line.tail, line.at.miss, line.at.spots, line.at.weight), new double[1]), over, taken)) {
            won = true;
        }
        return true;
    }

    private static Climb first(List<Climb> open) {
        Climb out = Collections.min(open, Comparator.comparingDouble(Climb::rank));
        open.remove(out);
        return out;
    }

    private void starts(Window window, BooleanSupplier over) {
        boolean[] spent = {false};
        Way way = search(old, window, 1, spent, over);
        synchronized (this) {
            if (way != null || spent[0]) {
                done.add(window.name());
            }
            if (way != null) {
                enters(new Climb(way, new double[1]));
            }
        }
    }

    private synchronized void enters(Climb climb) {
        if (isNew(climb)) {
            keeps(fresh, climb);
        }
    }

    private synchronized boolean isNew(Climb climb) {
        return done.add(HopTail.mark(climb.way.tail.end()));
    }

    private synchronized void keeps(List<Climb> open, Climb climb) {
        open.add(climb);
        long most = Math.max(1L, HeapFloor.room(MOST_CLIMBS) / (2L * parts));
        while (open.size() > most) {
            open.remove(Collections.max(open, Comparator.comparingDouble(Climb::rank)));
        }
    }

    private boolean climbs(Climb climb, BooleanSupplier over, HopSearch.Keys taken) {
        Way way = climb.way;
        if (isLanded(climb, over, taken)) {
            return true;
        }
        Window window = best(climb);
        if (!climb.shifted && (window == null || window.cost / 1.0e9 > SHIFTED)) {
            climb.shifted = true;
            climb.cost = SHIFTED;
            List<Way> next = shifts(way, over);
            next.forEach(one -> enters(new Climb(one, climb.used)));
            keeps(climbs, climb);
            return false;
        }
        climb.cost = Double.POSITIVE_INFINITY;
        if (window == null) {
            return false;
        }
        climb.tried.merge(window.name(), 1, Integer::sum);
        climb.cost = window.cost / 1.0e9;
        boolean[] spent = {false};
        Way next = search(way, window, 0, spent, over);
        if (spent[0]) {
            climb.tried.put(window.name(), GONE);
        }
        keeps(climbs, climb);
        Climb closer = next == null ? null : new Climb(next, climb.used);
        if (closer != null && isLanded(closer, over, taken)) {
            return true;
        }
        if (closer != null) {
            enters(closer);
        }
        return false;
    }

    private boolean isLanded(Climb climb, BooleanSupplier over, HopSearch.Keys taken) {
        Way way = climb.way;
        if (way.miss >= DUE || way.miss > climb.failed - SAFER) {
            return false;
        }
        climb.failed = way.miss;
        List<Way> shorter = shorter(way, over);
        for (int i = shorter.size() - 1; i >= Math.max(0, shorter.size() - LANDED); i--) {
            if (lands(shorter.get(i), over, taken)) {
                return true;
            }
        }
        return lands(way, over, taken);
    }

    private static List<int[]> cuts(Way way) {
        List<int[]> out = new ArrayList<int[]>();
        List<int[]> loops = new ArrayList<int[]>();
        Map<int[], Double> apart = new HashMap<int[], Double>();
        int n = way.line.length - 1;
        for (int i = 0; i < n; i++) {
            for (int j = i + 1; j < n; j++) {
                if (!HopTail.isLevel(way.line[i], way.line[j])) {
                    continue;
                }
                int[] cut = {i, j};
                if (j == i + 1) {
                    out.add(cut);
                    continue;
                }
                double[] off = new double[2];
                for (int kind = 0; kind < 2; kind++) {
                    double x = way.spots[kind][0][i] - way.spots[kind][0][j];
                    double z = way.spots[kind][1][i] - way.spots[kind][1][j];
                    off[kind] = Math.sqrt(x * x + z * z);
                }
                loops.add(cut);
                apart.put(cut, (off[0] + CARRIES * off[1]) / (j - i));
            }
        }
        loops.sort(Comparator.comparingDouble(apart::get));
        out.addAll(loops.subList(0, Math.min(LOOPS, loops.size())));
        return out;
    }

    private synchronized HopNode less() {
        HopNode out = null;
        while (out == null && loose != null && cut < cuts.size()) {
            int[] next = cuts.get(cut++);
            out = loose.after(loose.end().line()[next[0]], next[1]);
        }
        return out;
    }

    private List<Way> shorter(Way way, BooleanSupplier over) {
        List<Way> out = new ArrayList<Way>();
        HopTail tail = way.tail.eased(FARTHEST);
        int n = way.line.length;
        for (int i = 1; tail != null && i < n - 1 && !over.getAsBoolean(); ) {
            Way next = measure(old.tail, tail.after(tail.end().line()[i - 1], i), FARTHEST, 0L, over);
            if (next == null || next.miss >= DUE) {
                i++;
                continue;
            }
            out.add(next);
            tail = next.tail.eased(FARTHEST);
            n = next.line.length;
        }
        return out;
    }

    private void drops(HopNode less, BooleanSupplier over, HopSearch.Keys taken) {
        Way way = measure(old.tail, less, FARTHEST, MORE_SOLVES, over);
        Climb climb = way == null ? null : new Climb(way, new double[1]);
        if (climb == null || !isNew(climb)) {
            return;
        }
        if (way.miss < DUE && climbs(climb, over, taken)) {
            won = true;
        } else if (way.miss >= DUE) {
            synchronized (this) {
                keeps(fresh, climb);
            }
        }
    }

    private List<Way> shifts(Way way, BooleanSupplier over) {
        HopTail tail = way.tail.eased(way.miss + FARTHEST);
        if (tail == null) {
            return Collections.<Way>emptyList();
        }
        HopLines lines = new HopLines(tail, way.spots[0], 0, FEW);
        return lines.isQuick() ? changed(way, lines.closest(MOST_LINES, over)) : swapped(way, tail, over);
    }

    private static List<Way> changed(Way way, List<HopLines.Line> lines) {
        return lines.stream().filter(line -> line.at.miss < way.miss).map(line -> new Way(line.tail, line.at.miss, line.at.spots, line.at.weight)).collect(Collectors.toList());
    }

    private List<Way> swapped(Way way, HopTail tail, BooleanSupplier over) {
        HopTree tree = new HopTree(way.tail.goal, way.tail.start);
        int n = way.line.length;
        double[] drop = new double[n];
        double[] add = new double[n];
        for (int i = 0; i < n && !over.getAsBoolean(); i++) {
            Way less = measure(way.tail, less(tail, i), way.miss + FARTHEST, 0L, over);
            Way more = measure(way.tail, more(tree, tail, i), way.miss, 0L, over);
            drop[i] = less == null ? Double.NaN : less.miss - way.miss;
            add[i] = more == null ? Double.NaN : more.miss - way.miss;
        }
        List<double[]> pairs = new ArrayList<double[]>();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double sum = drop[i] + add[j];
                if (sum == sum && i != j) {
                    pairs.add(new double[]{sum, i, j});
                }
            }
        }
        pairs.sort(Comparator.comparingDouble(pair -> pair[0]));
        List<Way> out = new ArrayList<Way>();
        for (int k = 0; k < Math.min(PAIRS, pairs.size()) && !over.getAsBoolean(); k++) {
            int i = (int) pairs.get(k)[1];
            int j = (int) pairs.get(k)[2];
            Way both = measure(way.tail, more(tree, tail.like(less(tail, i)), j > i ? j - 1 : j), way.miss + BESIDE, MORE_SOLVES, over);
            if (both != null) {
                out.add(both);
            }
        }
        return out;
    }

    private static HopNode less(HopTail tail, int i) {
        HopNode[] line = tail.end().line();
        return i < 1 || i >= line.length - 1 || !line[i].ground || !line[i - 1].ground || i > 1 && line[i - 2].ground || line[i].kind != HopNode.Kind.LAND || line[i].y != line[i - 1].y ? null : tail.after(line[i - 1], i);
    }

    static HopNode more(HopTree tree, HopTail tail, int i) {
        HopNode[] line = tail.end().line();
        if (i >= line.length - 1 || !line[i].ground || line[i].pad == null || i > 0 && line[i - 1].ground) {
            return null;
        }
        HopNode[] out = {null};
        HopNode from = line[i];
        tree.grow(from, from.scene, child -> {
            if (child.kind == HopNode.Kind.LAND && child.ground && child.y == from.y && child.pad == from.pad && !child.hits) {
                child.home = child.home();
                out[0] = child;
            }
        });
        return out[0] == null ? null : tail.after(out[0], i);
    }

    private Way measure(HopTail tail, HopNode end, double slack, long more, BooleanSupplier over) {
        if (end == null) {
            return null;
        }
        Object mark = HopTail.mark(end);
        synchronized (this) {
            if (more > 0L && done.contains(mark) || refused.getOrDefault(mark, -1.0) >= slack) {
                return null;
            }
        }
        HopPath path = new HopPath(tail.start, tail.goal, over);
        path.cap = MOST_SOLVES;
        HopPath.Closest out = path.closest(end, slack, TIGHTER, more);
        if (out == null && !over.getAsBoolean()) {
            synchronized (this) {
                refused.merge(mark, slack, Math::max);
            }
        }
        return out == null ? null : new Way(tail.like(end), out.miss, out.spots, out.weight);
    }

    private Window best(Climb climb) {
        Way way = climb.way;
        int n = way.line.length;
        double[] sum = new double[n + 1];
        int last = 0;
        for (int i = 0; i < n; i++) {
            sum[i + 1] = sum[i] + way.weight[i];
            last = way.weight[i] > FELT ? i : last;
        }
        double slack = way.miss > 0.0 ? Math.min(way.miss * CLOSER, way.miss - LEAST) : way.miss - SAFER;
        Window out = null;
        List<Integer> joints = joints(way);
        for (int from : joints) {
            for (int to : joints) {
                for (int kind = 0; kind < 2 && to - from > 1 && from < last; kind++) {
                    int tries = climb.tried.getOrDefault(new Window(from, to, kind == 0, slack, 0.0, 0.0).name(), 0);
                    if (tries >= GONE) {
                        continue;
                    }
                    double nanos = Math.min(FIRST_NANOS, STEP_NANOS * Math.pow((to - from) * (kind == 0 ? 1.0 : OTHERS) / STEP_TICKS, 2.0)) * Math.pow(LONGER, tries);
                    double inside = (sum[to + 1] - sum[from]) / sum[n];
                    double behind = (sum[n] - sum[to + 1]) / sum[n];
                    double cost = nanos / (BARE + INSIDE * inside + behind);
                    if (cost < (out == null ? MOST_COST : out.cost)) {
                        out = new Window(from, to, kind == 0, slack, Math.min(nanos, MOST_NANOS), cost);
                    }
                }
            }
        }
        return out;
    }

    private boolean lands(Way way, BooleanSupplier over, HopSearch.Keys taken) {
        long until = System.nanoTime() + EXACT_NANOS;
        boolean[] out = {false};
        new HopPath(way.tail.start, way.tail.goal, () -> over.getAsBoolean() || System.nanoTime() > until).opens(way.tail.end(), (keys, yaws, end) -> out[0] = out[0] || taken.take(keys, yaws));
        return out[0];
    }

    private Way search(Way way, Window window, int sooner, boolean[] spent, BooleanSupplier over) {
        HopTail tail = way.tail.eased(window.slack);
        if (tail == null) {
            spent[0] = true;
            return null;
        }
        HopNode end = way.line[window.to];
        double x = way.spots[0][0][window.to];
        double z = way.spots[0][1][window.to];
        HopGoal goal = window.to == way.line.length - 1 ? way.tail.goal : HopGoal.stand(x - AROUND, x + AROUND, z - AROUND, z + AROUND, end.y);
        long until = System.nanoTime() + (long) window.nanos;
        double[] reach = null;
        for (int i = window.from; i <= window.to; i++) {
            reach = HopRects.reach(reach, way.spots[0][0][i], way.line[i].y, way.spots[0][1][i]);
        }
        HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, player(way, window.from), goal, HopSearch.MOST, reach, null, null);
        Way[] out = {null};
        search.before(tail, window.from, window.to, window.same, sooner, window.slack, (full, miss, spots, weight) -> {
            out[0] = new Way(way.tail.like(full), miss, spots, weight);
            return miss > 0.0 ? miss * CLOSE : miss - SAFER;
        });
        spent[0] = search.run(() -> System.nanoTime() > until || out[0] != null && out[0].miss < 0.0 || over.getAsBoolean());
        return out[0];
    }

    private static FastPlayer player(Way way, int at) {
        FastPlayer out = way.tail.start.copy();
        HopNode node = way.line[at];
        out.follows = false;
        double[] spot = {way.spots[0][0][at], way.spots[0][1][at]};
        for (double[] rect : node.scene.body(node.y)) {
            int side = -1;
            double least = Double.POSITIVE_INFINITY;
            for (int i = 0; i < 4; i++) {
                double deep = i % 2 == 0 ? spot[i / 2] - rect[i] : rect[i] - spot[i / 2];
                side = deep < least ? i : side;
                least = Math.min(least, deep);
            }
            if (least > 0.0) {
                spot[side / 2] = rect[side];
            }
        }
        out.posX = spot[0];
        out.posY = node.y;
        out.posZ = spot[1];
        out.motionX = way.spots[1][0][at];
        out.motionY = node.vy;
        out.motionZ = way.spots[1][1][at];
        out.onGround = node.ground;
        return out;
    }

    private List<Integer> joints(Way way) {
        HopNode[] line = way.line;
        int last = old.tail.isPinned() ? line.length - 1 : line.length;
        List<Integer> out = new ArrayList<Integer>();
        out.add(0);
        for (int i = 1; i < last; i++) {
            if (i == line.length - 1 || line[i].ground && !line[i - 1].ground && line[i].rung == null && line[i].flow == null) {
                out.add(i);
            }
        }
        return out;
    }
}
