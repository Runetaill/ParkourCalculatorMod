package de.legoshi.parkourcalc.core.route.far;

import java.lang.reflect.Array;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.ToDoubleFunction;

final class StepVoyagePlan {

    static final int NEVER = 1 << 28;
    private static final int REFUSED = 3000;
    private static final int CLICKED = 1 << 20;
    private static final int[] DOUBTED = {0, 3_000, 9_000, 15_000};
    private static final int PAIR = 800;
    private static final int HOPES = 200_000;
    private static final int HOPED = 12;
    private static final int PER_MISS = 40;
    private static final int PER_MISS_FROM = 40;
    private static final int MOST_MISSED = 300;
    private static final int MISSED_LANDED = 48;
    private static final int MISSED = 480;
    private static final int PER_TIRED = 40;
    private static final int MOST_TIRED = 2000;
    private static final double AWAKE = 3.0;
    private static final double LEAST_MISS = 0.1;
    private static final double SECOND = 1.0e9;
    private static final double GRADE = 0.05;
    private static final int GRADES = 60;
    private static final double INSIDE = 1.0e-6;
    private static final double OUTWORN = 12.0;
    private static final double SOON = 1.5;
    private static final int ROUNDS = 60;
    private static final double[] WIDTHS = {1.02, 1.4, 3.0};
    private static final int[] LOOKS = {600, 10_000, Integer.MAX_VALUE};
    private static final int ANY = -1;
    private static final int ALL = -2;

    private static final class Left {
        private final int[] plain;
        private final Map<Long, Integer> special = new HashMap<Long, Integer>();
        private final boolean[] marked;
        private int version;
        private int dropped;
        private long built;
        private long took;

        private Left(int size) {
            plain = new int[size];
            marked = new boolean[size];
            Arrays.fill(plain, NEVER);
        }
    }

    private static final class Spot {
        private final int ticks;
        private final StepLand.Node node;
        private final int before;
        private final int grade;

        private Spot(int ticks, StepLand.Node node, int before, int grade) {
            this.ticks = ticks;
            this.node = node;
            this.before = before;
            this.grade = grade;
        }
    }

    private static final class Into {
        private final StepMap.Step step;
        private final int slot;

        private Into(StepMap.Step step, int slot) {
            this.step = step;
            this.slot = slot;
        }
    }

    private static final class Way {
        private StepLand.Node node;
        private double speed;
        private int ticks;
        private long whole;
        private Way by;
        private StepMap.Step step;
    }

    private static final class Seen {
        private long[] keys = new long[1024];
        private int size;

        private boolean add(long key) {
            if (size * 2 > keys.length) {
                long[] old = keys;
                keys = new long[old.length * 4];
                size = 0;
                for (long one : old) {
                    if (one != 0L) {
                        puts(one);
                    }
                }
            }
            return puts(key + 1L);
        }

        private boolean puts(long key) {
            int at = (int) (key * 0x9E3779B97F4A7C15L >>> 40) & keys.length - 1;
            while (keys[at] != 0L) {
                if (keys[at] == key) {
                    return false;
                }
                at = at + 1 & keys.length - 1;
            }
            keys[at] = key;
            size++;
            return true;
        }
    }

    private final StepLand.Node[] nodes;
    private final StepMap.Step[][] steps;
    private final ToDoubleFunction<StepMap.Step> beside;
    private final int[][] prices;
    private final List<Into>[] into;
    private final Map<Integer, Set<Integer>> edges = new HashMap<Integer, Set<Integer>>();
    private final Map<Long, Double> misses = new ConcurrentHashMap<Long, Double>();
    private final Map<Long, Double> missesFrom = new ConcurrentHashMap<Long, Double>();
    private final Map<Long, Double> tired = new ConcurrentHashMap<Long, Double>();
    private final Map<Long, Boolean> judged = new ConcurrentHashMap<Long, Boolean>();
    private final Set<Long> landed = ConcurrentHashMap.newKeySet();
    private final Set<Integer> marked = ConcurrentHashMap.newKeySet();
    private final AtomicInteger version = new AtomicInteger();
    private volatile Left left;
    private final AtomicInteger dropped = new AtomicInteger();
    private final Map<Long, Integer> doubted = new ConcurrentHashMap<Long, Integer>();
    private final Map<Long, Integer> paired = new ConcurrentHashMap<Long, Integer>();
    private final Map<Long, Integer> times = new ConcurrentHashMap<Long, Integer>();
    private final AtomicInteger noes = new AtomicInteger();
    private final AtomicInteger hoped = new AtomicInteger();
    private final Map<Integer, List<Integer>> parts = new HashMap<Integer, List<Integer>>();

    StepVoyagePlan(StepBoard board) {
        this(board, step -> 0.0);
    }

    StepVoyagePlan(StepBoard board, ToDoubleFunction<StepMap.Step> beside) {
        this.beside = beside;
        Set<StepLand.Node> all = new LinkedHashSet<StepLand.Node>(board.map.nodes);
        all.add(board.start.node);
        int size = 1 + all.stream().mapToInt(node -> node.id).max().orElse(0);
        nodes = new StepLand.Node[size];
        steps = new StepMap.Step[size][];
        prices = new int[size][];
        into = lists(size);
        for (StepLand.Node node : all) {
            nodes[node.id] = node;
            parts.computeIfAbsent(node.part, k -> new ArrayList<Integer>()).add(node.id);
            List<StepMap.Step> out = new ArrayList<StepMap.Step>();
            for (StepMap.Step step : board.steps.from(node)) {
                if (!step.beside && step.to != node) {
                    into[step.to.id].add(new Into(step, out.size()));
                    out.add(step);
                    edges.computeIfAbsent(step.edge.id, k -> new LinkedHashSet<Integer>()).add(node.id);
                }
            }
            steps[node.id] = out.toArray(new StepMap.Step[0]);
        }
        dropsWeak();
        all.forEach(node -> prices(node.id));
    }

    @SuppressWarnings("unchecked")
    private static List<Into>[] lists(int size) {
        List<Into>[] out = (List<Into>[]) Array.newInstance(List.class, size);
        Arrays.setAll(out, k -> new ArrayList<Into>());
        return out;
    }

    private void dropsWeak() {
        double[] most = new double[nodes.length];
        for (StepLand.Node node : nodes) {
            if (node != null && node.bounce > 0.0) {
                most[node.id] = -1.0;
            }
        }
        boolean again = true;
        for (int round = 0; round < ROUNDS && again; round++) {
            again = false;
            for (StepLand.Node node : nodes) {
                if (node == null || node.bounce <= 0.0) {
                    continue;
                }
                for (Into one : into[node.id]) {
                    StepMap.Step step = one.step;
                    double speed = lands(step, Math.max(0.0, most[step.from.id]));
                    if (!weak(step, most) && speed > most[node.id] + INSIDE) {
                        most[node.id] = speed;
                        again = true;
                    }
                }
            }
        }
        for (List<Into> all : into) {
            all.removeIf(one -> weak(one.step, most));
        }
    }

    private static boolean weak(StepMap.Step step, double[] most) {
        return springs(step.from) && (most[step.from.id] < 0.0 || !step.carried(most[step.from.id]));
    }

    private static boolean springs(StepLand.Node node) {
        return node.bounce > 0.0 && !node.aim;
    }

    private static double lands(StepMap.Step step, double speed) {
        return step.to.bounce <= 0.0 ? 0.0 : step.from.bounce <= 0.0 || step.springs.isEmpty() ? step.bounce : Math.min(step.bounce, StepBounces.strength(speed, step.to.height - step.from.height));
    }

    private static long key(int from, int to) {
        return (long) from << 32 | to;
    }

    private static long key(int before, int from, int to) {
        return (long) (before + 1) << 42 | (long) from << 21 | to;
    }

    private static int to(StepMap.Step step) {
        return step.doors.isEmpty() ? step.to.id : step.to.id | CLICKED;
    }

    static long asked(StepMap.Step step) {
        return (step.doors.isEmpty() && !step.swims ? 0L : 1L << 62) | key(step.edge.id, step.to.id);
    }

    Boolean judged(StepMap.Step step) {
        return judged.get(asked(step));
    }

    void judges(StepMap.Step step, boolean lands) {
        judged.put(asked(step), lands);
        boolean cheaper = doubted.remove(asked(step)) != null && lands;
        if (!lands || cheaper) {
            reprices(step);
        }
        if (cheaper) {
            drops();
        }
    }

    int doubts(StepMap.Step step) {
        return doubted.getOrDefault(asked(step), 0);
    }

    void raises(StepMap.Step step) {
        noes.incrementAndGet();
        doubted.merge(asked(step), 1, Integer::sum);
        reprices(step);
    }

    Integer paired(StepMap.Step first, StepMap.Step next) {
        return paired.get(key(first.from.id, next.from.id, to(next)));
    }

    void pairs(StepMap.Step first, StepMap.Step next, boolean lands) {
        long key = key(first.from.id, next.from.id, to(next));
        Integer had = paired.get(key);
        paired.put(key, lands ? 0 : 1 + (had == null ? 0 : had));
        if (!lands) {
            noes.incrementAndGet();
            marked.add(next.from.id);
        }
        if (!lands || had != null) {
            version.incrementAndGet();
        }
        if (lands && had != null && had > 0) {
            drops();
        }
    }

    boolean wantsHope() {
        int had = hoped.get();
        int now = noes.get();
        return now - had >= HOPED && hoped.compareAndSet(had, now);
    }

    static long paired(int before, StepMap.Step step) {
        return key(before, step.from.id, to(step));
    }

    StepMap.Step step(StepLand.Node from, StepLand.Node to) {
        return Arrays.stream(steps[from.id]).filter(step -> step.to == to && step.doors.isEmpty()).findFirst().orElse(null);
    }

    int times(StepMap.Step step) {
        return times.getOrDefault(key(step.from.id, to(step)), 0);
    }

    void lands(StepArrival at) {
        boolean clicked = !at.clicks.isEmpty();
        long key = key(at.before.node.id, clicked ? at.node.id | CLICKED : at.node.id);
        landed.add(key);
        if (tired.remove(key) != null) {
            prices(at.before.node.id);
        }
        for (StepMap.Step step : steps[at.before.node.id]) {
            if (step.to == at.node && step.doors.isEmpty() != clicked) {
                proves(step);
            }
        }
    }

    void lands(int from, int to) {
        for (int node : parts.getOrDefault(from, Collections.<Integer>emptyList())) {
            for (StepMap.Step step : steps[node]) {
                if (step.to.part == to && step.doors.isEmpty()) {
                    proves(step);
                }
            }
        }
    }

    void reprices(int from, int to) {
        for (int node : parts.getOrDefault(from, Collections.<Integer>emptyList())) {
            if (Arrays.stream(steps[node]).anyMatch(step -> step.to.part == to)) {
                prices(node);
            }
        }
        version.incrementAndGet();
    }

    private void proves(StepMap.Step step) {
        if (doubts(step) > 0 || Boolean.FALSE.equals(judged(step))) {
            doubted.putIfAbsent(asked(step), 1);
            judges(step, true);
        } else {
            judged.put(asked(step), true);
        }
    }

    private void drops() {
        dropped.incrementAndGet();
    }

    int dropped() {
        return dropped.get();
    }

    void misses(int before, StepMap.Step step, long nanos) {
        long key = key(step.from.id, to(step));
        double seconds = Math.max(LEAST_MISS, nanos / SECOND);
        times.merge(key, 1, Integer::sum);
        double missed = misses.merge(key, seconds, Double::sum);
        missesFrom.merge(key(before, step.from.id, to(step)), seconds, Double::sum);
        marked.add(step.from.id);
        if (!landed.contains(key)) {
            tired.put(key, missed);
        }
        reprices(step);
    }

    private void reprices(StepMap.Step step) {
        prices(step.from.id);
        edges.get(step.edge.id).forEach(this::prices);
        version.incrementAndGet();
    }

    private void prices(int node) {
        prices[node] = Arrays.stream(steps[node]).mapToInt(this::price).toArray();
    }

    private int price(StepMap.Step step) {
        double soaked = step.soaked() + (Boolean.TRUE.equals(judged(step)) ? 0.0 : beside.applyAsDouble(step));
        return step.ticks + (int) Math.min(REFUSED, soaked) + own(step);
    }

    int own(StepMap.Step step) {
        long key = key(step.from.id, to(step));
        double worn = tired.getOrDefault(key, 0.0) - AWAKE;
        int refused = Boolean.FALSE.equals(judged(step)) ? REFUSED : DOUBTED[Math.min(DOUBTED.length - 1, doubts(step))];
        double missed = Math.min(landed.contains(key) ? MISSED_LANDED : MISSED, PER_MISS * misses.getOrDefault(key, 0.0));
        return (int) (missed + (worn > 0.0 ? Math.min(MOST_TIRED, PER_TIRED * worn) : 0.0)) + refused;
    }

    private int after(int before, StepMap.Step step) {
        if (!marked.contains(step.from.id)) {
            return 0;
        }
        long key = key(before, step.from.id, to(step));
        double missed = missesFrom.getOrDefault(key, 0.0);
        return (int) Math.min(MOST_MISSED, PER_MISS_FROM * missed * missed) + PAIR * paired.getOrDefault(key, 0);
    }

    int version() {
        return version.get();
    }

    int cost(StepArrival at, List<StepMap.Step> way) {
        int out = 0;
        int before = before(at);
        for (StepMap.Step step : way) {
            out += price(step) + after(before, step);
            before = step.from.id;
        }
        return out;
    }

    String dear(StepArrival at, List<StepMap.Step> way) {
        StringBuilder out = new StringBuilder();
        int before = before(at);
        for (StepMap.Step step : way) {
            if (price(step) + after(before, step) - step.ticks >= 100) {
                out.append(String.format(java.util.Locale.ROOT, " | %s > %s +%d own %d beside %.0f from %d%s", StepRoad.at(step.from), StepRoad.at(step.to), price(step) - step.ticks, own(step), beside.applyAsDouble(step), after(before, step), landed.contains(key(step.from.id, to(step))) ? " landed" : ""));
            }
            before = step.from.id;
        }
        return out.toString();
    }

    private static int before(StepArrival at) {
        return at.before == null ? ANY : at.before.node.id;
    }

    int left(StepArrival at) {
        return left(left(), at.node, before(at), at.player.motionY);
    }

    private int left(Left known, StepLand.Node node, int before, double speed) {
        boolean slime = node.bounce > 0.0;
        if (node.aim) {
            return 0;
        }
        return !slime && !known.marked[node.id] ? known.plain[node.id] : known.special.getOrDefault(state(node.id, known.marked[node.id] ? before : ANY, slime ? grade(speed) : 0), NEVER);
    }

    private static int grade(double speed) {
        return (int) Math.max(0.0, Math.min(GRADES - 1.0, Math.floor(speed / GRADE)));
    }

    private static long state(int node, int before, int grade) {
        return (long) node << 34 | (long) (before + 1) << 8 | grade;
    }

    private boolean fresh(Left known, double worn) {
        return known != null && (known.dropped == dropped.get() && (known.version == version.get() || System.nanoTime() - known.built < worn * known.took));
    }

    private Left left() {
        Left known = left;
        return fresh(known, OUTWORN) ? known : builds(OUTWORN);
    }

    private synchronized Left builds(double worn) {
        if (fresh(left, worn)) {
            return left;
        }
        long began = System.nanoTime();
        Left out = new Left(nodes.length);
        out.version = version.get();
        out.dropped = dropped.get();
        marked.forEach(id -> out.marked[id] = true);
        PriorityQueue<Spot> open = new PriorityQueue<Spot>(1024, (a, b) -> Integer.compare(a.ticks, b.ticks));
        for (StepLand.Node node : nodes) {
            if (node != null && node.aim) {
                out.plain[node.id] = 0;
                open.add(new Spot(0, node, ALL, ANY));
            }
        }
        Map<Integer, int[]> befores = new HashMap<Integer, int[]>();
        while (!open.isEmpty()) {
            spreads(out, open, open.poll(), befores);
        }
        out.built = System.nanoTime();
        out.took = out.built - began;
        left = out;
        return out;
    }

    private void spreads(Left out, PriorityQueue<Spot> open, Spot at, Map<Integer, int[]> befores) {
        boolean plain = at.before == ALL && at.grade == ANY;
        int known = plain ? out.plain[at.node.id] : out.special.getOrDefault(state(at.node.id, at.before == ALL ? ANY : at.before, Math.max(0, at.grade)), NEVER);
        if (at.ticks > known) {
            return;
        }
        for (Into one : into[at.node.id]) {
            StepMap.Step step = one.step;
            StepLand.Node node = step.from;
            if (at.before != ALL && at.before != node.id || node.aim) {
                continue;
            }
            int ticks = at.ticks + prices[node.id][one.slot];
            boolean slime = node.bounce > 0.0;
            for (int grade = 0; grade < (slime ? GRADES : 1); grade++) {
                double speed = slime ? (grade + 1) * GRADE - INSIDE : 0.0;
                if (slime && !step.carried(speed) || at.grade >= 0 && grade(lands(step, speed)) != at.grade) {
                    continue;
                }
                if (!out.marked[node.id]) {
                    puts(out, open, ticks, node, ALL, slime ? grade : ANY);
                    continue;
                }
                for (int before : befores.computeIfAbsent(node.id, this::befores)) {
                    puts(out, open, ticks + after(before, step), node, before, slime ? grade : ANY);
                }
            }
        }
    }

    private static void puts(Left out, PriorityQueue<Spot> open, int ticks, StepLand.Node node, int before, int grade) {
        if (before == ALL && grade == ANY) {
            if (ticks < out.plain[node.id]) {
                out.plain[node.id] = ticks;
                open.add(new Spot(ticks, node, before, grade));
            }
            return;
        }
        long state = state(node.id, before == ALL ? ANY : before, Math.max(0, grade));
        if (ticks < out.special.getOrDefault(state, NEVER)) {
            out.special.put(state, ticks);
            open.add(new Spot(ticks, node, before, grade));
        }
    }

    private int[] befores(int node) {
        Set<Integer> out = new TreeSet<Integer>(Collections.singleton(ANY));
        into[node].forEach(one -> out.add(one.step.from.id));
        return out.stream().mapToInt(id -> id).toArray();
    }

    List<StepMap.Step> way(StepArrival at) {
        List<StepMap.Step> out = null;
        for (int look = 0; look < WIDTHS.length && out == null; look++) {
            out = way(at, left(), WIDTHS[look], LOOKS[look]);
            if (out == null && look == 0 && !fresh(left, SOON)) {
                out = way(at, builds(SOON), WIDTHS[look], LOOKS[look]);
            }
        }
        return out == null || out.isEmpty() ? null : out;
    }

    List<StepMap.Step> hopes(StepArrival at) {
        PriorityQueue<Way> open = new PriorityQueue<Way>(256, (a, b) -> Long.compare(a.whole, b.whole));
        Seen seen = new Seen();
        Way first = new Way();
        first.node = at.node;
        first.speed = at.player.motionY;
        open.add(first);
        for (int looks = 0; !open.isEmpty() && looks < HOPES; looks++) {
            Way next = open.poll();
            if (next.node.aim && next.by != null) {
                return way(next);
            }
            int before = next.by == null ? before(at) : next.by.node.id;
            boolean mark = marked.contains(next.node.id);
            long grade = next.node.bounce > 0.0 ? Math.round(next.speed / GRADE * 2.5) & 0xFFL : 0L;
            if (!seen.add(((long) next.node.id << 8 | grade) << 22 | (mark ? before + 1 : 0))) {
                continue;
            }
            for (StepMap.Step step : steps[next.node.id]) {
                if (springs(next.node) && !step.carried(next.speed)) {
                    continue;
                }
                Way to = new Way();
                to.node = step.to;
                to.speed = lands(step, next.speed);
                boolean freed = mark && paired.getOrDefault(key(before, step.from.id, to(step)), 0) == 1;
                to.ticks = next.ticks + price(step) - (doubts(step) == 1 ? DOUBTED[1] : 0) + (mark ? after(before, step) : 0) - (freed ? PAIR : 0);
                to.whole = to.ticks;
                to.by = next;
                to.step = step;
                open.add(to);
            }
        }
        return Collections.emptyList();
    }

    private List<StepMap.Step> way(StepArrival at, Left known, double width, int most) {
        PriorityQueue<Way> open = new PriorityQueue<Way>(256, (a, b) -> Long.compare(a.whole, b.whole));
        Seen seen = new Seen();
        Way first = new Way();
        first.node = at.node;
        first.speed = at.player.motionY;
        open.add(first);
        for (int looks = 0; !open.isEmpty(); looks++) {
            if (looks > most) {
                return null;
            }
            Way next = open.poll();
            if (next.node.aim && next.by != null) {
                return way(next);
            }
            int before = next.by == null ? before(at) : next.by.node.id;
            boolean mark = marked.contains(next.node.id);
            long grade = next.node.bounce > 0.0 ? Math.round(next.speed / GRADE * 2.5) & 0xFFL : 0L;
            if (seen.add(((long) next.node.id << 8 | grade) << 22 | (mark ? before + 1 : 0))) {
                goesOn(open, next, before, mark, known, width);
            }
        }
        return Collections.emptyList();
    }

    private static List<StepMap.Step> way(Way last) {
        LinkedList<StepMap.Step> out = new LinkedList<StepMap.Step>();
        for (Way at = last; at.by != null; at = at.by) {
            out.addFirst(at.step);
        }
        return new ArrayList<StepMap.Step>(out);
    }

    private void goesOn(PriorityQueue<Way> open, Way from, int before, boolean mark, Left known, double width) {
        StepMap.Step[] out = steps[from.node.id];
        int[] price = prices[from.node.id];
        for (int i = 0; i < out.length; i++) {
            StepMap.Step step = out[i];
            if (springs(from.node) && !step.carried(from.speed)) {
                continue;
            }
            double speed = lands(step, from.speed);
            int left = left(known, step.to, from.node.id, speed);
            if (left >= NEVER) {
                continue;
            }
            Way next = new Way();
            next.node = step.to;
            next.speed = speed;
            next.ticks = from.ticks + price[i] + (mark ? after(before, step) : 0);
            next.whole = next.ticks + (long) (width * left);
            next.by = from;
            next.step = step;
            open.add(next);
        }
    }
}
