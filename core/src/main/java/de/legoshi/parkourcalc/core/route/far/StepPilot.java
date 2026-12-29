package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.lang.ref.SoftReference;
import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.function.Predicate;

final class StepPilot {

    private static final double TICKS_PER_SECOND = Double.parseDouble(System.getProperty("rate", "500"));
    private static final double AGAIN = 1.5;
    private static final long DOUBTS = (long) (1.0e9 * Double.parseDouble(System.getProperty("doubts", "0.3")));
    static final boolean PROBES = !"0".equals(System.getProperty("probes"));
    private static final double FAILS = Double.parseDouble(System.getProperty("fails", "400"));
    private static final double BLIPS = PROBES ? 0.0 : Double.parseDouble(System.getProperty("blips", "400"));
    private static final double FIRST = 5.0;
    private static final double OWN = 0.5;
    private static final double SHORT = Double.parseDouble(System.getProperty("short", "0.2"));
    private static final double INTO = Double.parseDouble(System.getProperty("into", "0.5"));
    private static final double WEBS = 0.15;
    private static final double AGAIN_WEBS = 100.0;
    private static final int MOST_DRIFTS = 3;
    private static final double FRESH = 0.25;
    private static final double LAKE = 5.0;
    private static final double DOORS = 100.0;
    private static final double BUSY = 40.0;
    private static final int MOST_JOBS = 1000;
    private static final int LONGER = 8;
    private static final long QUICK_NANOS = 8_000_000L;
    private static final long EXACT_NANOS = 30_000_000L;
    private static final long HANG_NANOS = 120_000_000L;
    private static final long BACK_NANOS = 200_000_000L;
    private static final long LINE_NANOS = 400_000_000L;
    private static final long WEB_NANOS = 200_000_000L;
    private static final int OTHER_WAYS = 3;
    private static final int LINES = 6;
    private static final double DIVES = Double.parseDouble(System.getProperty("dives", "0.2"));
    private static final int DIVE_ASKS = 8;
    private static final int DIVE_FROM = 8;
    private static final int MOST_STUCK = 8;
    private static final long CRAWL_NANOS = 60_000_000L;
    private static final long PLAN_NANOS = 200_000_000L;
    private static final double SHARE = 8.0;
    private static final int MOST_RESTED = 32;
    private static final int MOST_FOCUSED = 200_000;
    private static final int MOST_KEPT = 50_000;
    private static final long MOST_NODES = Runtime.getRuntime().maxMemory() / 24_000L;
    private static final int MOST_BACK = 4;
    private static final int MOST_THROWN = 2;
    private static final double GRADE = Double.parseDouble(System.getProperty("grade", "0.004"));
    private static final double SAME = 3.0;
    private static final boolean ANEW = Boolean.parseBoolean(System.getProperty("anew", "true"));
    private static final double STUCK = Double.parseDouble(System.getProperty("stuck", "300"));
    private static final long ENTERED_NANOS = (long) (Double.parseDouble(System.getProperty("entered", "0.5")) * 1.0e9);
    private static final double FAR_WALK = 8.0;
    private static final int NEARER = 6;
    private static final int MOST_PICKS = 6;
    private static final int MOST_STROLLS = 4;
    private static final double LEAST_STROLL = 15.0;
    private static final double MOST_STROLL = 45.0;
    private static final int MOST_FOCUS = 6;
    private static final long CORNER_NANOS = 120_000_000L;
    private static final int RESTING = 3;
    private static final int MOST_RESTING = 60;
    private static final int ANEW_CORNERS = 8;
    private static final double INTO_MOST = 6.0e8;
    private static final long GLIDE_NANOS = 100_000_000L;
    private static final String[] ROUND = {"quick", "exact", "corner", "swift", "crawl", "chain", "quick", "corner", "focus", "more", "pair", "line", "back", "quick", "corner", "swift", "crawl", "focus", "exact", "corner", "chain", "more", "line", "back", "kicks", "swims", "runs"};

    private static final String[][] KINDS = {{"quick", "exact", "corner", "quick", "crawl", "exact", "corner", "chain", "kicks", "swims", "runs"}, {"swift", "more"}, {"line"}, {"focus"}, {"pair"}, {"back"}};
    private static final double[] SHARES = Arrays.stream(System.getProperty("shares", "1,0.2,1.5,0.5,1.5,0.2").split(",")).mapToDouble(Double::parseDouble).toArray();
    private static final long PASSED_NANOS = 2_000_000L;
    private static final boolean SHARED = !"0".equals(System.getProperty("shared"));
    private static final int ALIKE = Integer.getInteger("alike", 2);
    private static final List<String> WORN = Arrays.asList("quick", "exact", "corner", "crawl", "chain");
    private static final String[] FRESHER = {"swift", "more", "line"};

    private static final double[] WATCH = Arrays.stream(System.getProperty("watch", "0,0").split(",")).mapToDouble(Double::parseDouble).toArray();

    static final class Tool {
        int asked;
        int landed;
        int kept;
        long nanos;
    }

    static final class Edge {
        private int lines;
        private int presses;
        private volatile int lineLevel;
        private final Set<StepArrival> starts = java.util.Collections.newSetFromMap(new java.util.concurrent.ConcurrentHashMap<StepArrival, Boolean>());
        final StepMap.Step step;
        int turns;
        int busy;
        final long[] shares = new long[SHARES.length];
        final int[] rounds = new int[SHARES.length];
        final long[] around;
        final long[] into;
        long nanos;
        boolean landed;
        boolean entered;
        double strongest = -1.0;
        boolean stronger;
        private final Map<List<?>, Integer> used = new HashMap<List<?>, Integer>();
        private final List<Line> kept = new ArrayList<Line>();

        private Edge(StepMap.Step step, long[] around, long[] into) {
            this.step = step;
            this.around = around;
            this.into = into;
        }

        private void springs(double vy) {
            if (strongest >= 0.0 && vy > strongest + GRADE) {
                nanos = 0L;
                stronger = true;
            }
        }

        private void shares(String tool, long took) {
            for (int i = 0; i < KINDS.length; i++) {
                if (Arrays.asList(KINDS[i]).contains(tool)) {
                    shares[i] += took;
                    return;
                }
            }
        }

        private void spends(long took, boolean reached) {
            nanos += took;
            around[0] += took;
            into[0] += reached ? 0L : took;
        }

        double price(boolean reached) {
            return StepPilot.price(step, OWN * nanos + (1.0 - OWN) * around[0] + (reached ? 0.0 : INTO * Math.min(into[0], INTO_MOST + 2.0 * nanos)));
        }
    }

    private final class Job {
        private final Edge edge;
        private final double rest;

        private Job(Edge edge, double rest) {
            this.edge = edge;
            this.rest = rest;
        }

        private double score() {
            return price(edge) + BUSY * edge.busy + rest;
        }
    }

    private static final class Ask {
        private String tool;
        private Edge edge;
        private StepArrival from;
        private StepMap.Step step;
        private int level;
        private int part;
        private boolean dives;
        private StepLand.Node next;
        private Focus focus;
    }

    private static final class Focus {
        private final StepTrial trial;
        private int asked;

        private Focus(StepTrial trial) {
            this.trial = trial;
        }
    }

    final StepBoard board;
    private volatile java.util.function.ToDoubleFunction<StepMap.Step> priced;
    StepProbe probe;
    final Map<Integer, Double> dear = new java.util.concurrent.ConcurrentHashMap<Integer, Double>();
    final Map<Integer, List<StepArrival>> pools = new HashMap<Integer, List<StepArrival>>();
    final Map<List<Object>, Edge> edges = new HashMap<List<Object>, Edge>();
    final Map<String, Tool> tools = new HashMap<String, Tool>();
    private final Predicate<StepMap.Step> allowed;
    private final Map<List<Object>, Integer> tried = new HashMap<List<Object>, Integer>();
    private final Map<List<Object>, SoftReference<StepTrial>> rested = new LinkedHashMap<List<Object>, SoftReference<StepTrial>>();
    private final Set<List<Object>> dead = new HashSet<List<Object>>();
    private final Map<List<Object>, List<StepMap.Step>> picks = new HashMap<List<Object>, List<StepMap.Step>>();
    private final Map<StepLand.Node, Object> areas;
    private final Map<Object, long[]> inward = new HashMap<Object, long[]>();
    private final Map<List<Object>, long[]> spent = new HashMap<List<Object>, long[]>();
    private final Map<List<Object>, List<StepCorner>> corners = new LinkedHashMap<List<Object>, List<StepCorner>>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<List<Object>, List<StepCorner>> eldest) {
            return size() > MOST_RESTING;
        }
    };
    private final Map<Edge, SoftReference<Focus>> focuses = new LinkedHashMap<Edge, SoftReference<Focus>>();
    private final List<StepArrival> webbed = new ArrayList<StepArrival>();
    private final Map<Integer, Integer> stuck = new HashMap<Integer, Integer>();
    private final List<StepArrival> caught = new ArrayList<StepArrival>();
    private final Map<Integer, Integer> drifted = new HashMap<Integer, Integer>();
    private final Random luck;
    private List<Job> jobs = Collections.emptyList();
    StepSpread.Reach reach;
    private boolean planning;
    private boolean changed = true;
    private long allNanos;
    private long freshNanos;
    private long webNanos;
    private long diveNanos;
    private int diving = -1;
    private int diveMisses;
    private final Map<Integer, Integer> dived = new HashMap<Integer, Integer>();
    private Map<Integer, Map<List<Object>, StepMap.Step>> incoming = Collections.emptyMap();
    private long plannedAt;
    private long plannedTook;
    private int seen;
    int plans;
    double planned;
    double nearest = Double.MAX_VALUE;

    StepPilot(StepBoard board, Predicate<StepMap.Step> allowed, long seed) {
        this.board = board;
        this.allowed = allowed;
        this.luck = new Random(seed);
        this.areas = areas(board.map.nodes);
        this.probe = new StepProbe(board, this::goal);
        reads();
    }

    void clears() {
        synchronized (board) {
            pools.clear();
        }
    }

    void puts(StepArrival at) {
        synchronized (board) {
            pools.computeIfAbsent(at.node.part, k -> new ArrayList<StepArrival>()).add(at);
            if (at.player.inWeb && at.player.onGround) {
                caught.add(at);
            }
            changed = true;
        }
    }

    private boolean reads() {
        boolean fresh = false;
        List<StepArrival> all = board.arrivals();
        for (; seen < all.size(); seen++) {
            StepArrival at = all.get(seen);
            if (slips(at)) {
                continue;
            }
            List<StepArrival> pool = pools.computeIfAbsent(at.node.part, k -> new ArrayList<StepArrival>());
            fresh |= pool.isEmpty();
            pool.add(at);
            if (at.player.inWeb && at.player.onGround && stuck.merge(at.node.part, 1, Integer::sum) <= MOST_STUCK) {
                caught.add(at);
            }
            if (StepBounces.springs(at.node)) {
                board.steps.known(at.node).stream().filter(step -> !step.beside).map(step -> edges.get(key(step))).filter(Objects::nonNull).forEach(edge -> edge.springs(at.player.motionY));
            }
            if (StepWebs.near(at, board.worlds(at))) {
                webbed.add(at);
            }
            if (at.before != null) {
                for (StepMap.Step step : board.steps.known(at.before.node)) {
                    if (step.to.part == at.node.part && !step.beside && (step.to == at.node || !strolls(step))) {
                        Edge edge = edge(step);
                        if (ANEW && !edge.entered && pool.size() > 1 && !at.node.slime) {
                            entered(at.node.part);
                        }
                        edge.entered = true;
                        edge.landed = true;
                    }
                }
            }
        }
        changed |= fresh;
        return fresh;
    }

    private void entered(int part) {
        for (Edge edge : edges.values()) {
            if (edge.step.from.part == part && !edge.landed) {
                edge.nanos = Math.min(edge.nanos, ENTERED_NANOS);
                edge.around[0] = Math.min(edge.around[0], ENTERED_NANOS);
                edge.into[0] = Math.min(edge.into[0], ENTERED_NANOS);
            }
        }
    }

    private Edge edge(StepMap.Step step) {
        return edges.computeIfAbsent(key(step), k -> new Edge(step, spent.computeIfAbsent(around(step), all -> new long[1]), area(step.from).equals(area(step.to)) ? new long[1] : inward.computeIfAbsent(area(step.to), all -> new long[1])));
    }

    static List<Object> key(StepMap.Step step) {
        return strolls(step) ? Arrays.<Object>asList(step.from.part, step.to) : Arrays.<Object>asList(step.from.part, step.to.part, step.doors);
    }

    private static boolean strolls(StepMap.Step step) {
        return step.from.part == step.to.part && step.from != step.to && !step.to.aim;
    }

    private void strolls(List<StepArrival> pool, StepSpread.Reach now, Map<List<Object>, Double> rests, Map<List<Object>, StepMap.Step> steps) {
        StepLand.Node first = pool.get(0).node;
        if (!first.stands() || first.slime) {
            return;
        }
        Map<StepLand.Node, Double> ticks = new IdentityHashMap<StepLand.Node, Double>();
        Map<StepLand.Node, StepLand.Node> origin = new IdentityHashMap<StepLand.Node, StepLand.Node>();
        PriorityQueue<Map.Entry<Double, StepLand.Node>> open = new PriorityQueue<Map.Entry<Double, StepLand.Node>>(Comparator.comparingDouble(Map.Entry::getKey));
        for (StepArrival at : pool) {
            if (ticks.put(at.node, 0.0) == null) {
                origin.put(at.node, at.node);
                open.add(new AbstractMap.SimpleEntry<Double, StepLand.Node>(0.0, at.node));
            }
        }
        List<StepMap.Step> all = new ArrayList<StepMap.Step>();
        while (!open.isEmpty()) {
            Map.Entry<Double, StepLand.Node> next = open.poll();
            StepLand.Node at = next.getValue();
            if (next.getKey() > ticks.get(at)) {
                continue;
            }
            if (next.getKey() > LEAST_STROLL) {
                all.add(board.steps.within(origin.get(at), at, next.getKey()));
            }
            for (StepLand.Hop hop : at.hops.values()) {
                double there = next.getKey() + hop.ticks;
                if (there < MOST_STROLL && hop.to.part == first.part && hop.to.stands() && hop.doors.isEmpty() && there < ticks.getOrDefault(hop.to, StepMap.NEVER)) {
                    ticks.put(hop.to, there);
                    origin.put(hop.to, origin.get(at));
                    open.add(new AbstractMap.SimpleEntry<Double, StepLand.Node>(there, hop.to));
                }
            }
        }
        all.sort(Comparator.comparingDouble(step -> step.ticks + now.left(step.to)));
        for (StepMap.Step step : all.subList(0, Math.min(MOST_STROLLS, all.size()))) {
            double rest = step.ticks + now.left(step.to);
            if (rest < StepMap.NEVER) {
                rests.put(key(step), rest);
                steps.put(key(step), step);
            }
        }
    }

    private List<Object> around(StepMap.Step step) {
        return Arrays.<Object>asList(area(step.from), area(step.to), step.doors);
    }

    private Object area(StepLand.Node node) {
        Object area = areas.get(node);
        return area != null ? area : node.part;
    }

    private static Map<StepLand.Node, Object> areas(List<StepLand.Node> nodes) {
        Map<List<Integer>, StepLand.Node> wet = new HashMap<List<Integer>, StepLand.Node>();
        Map<StepLand.Node, Object> out = new IdentityHashMap<StepLand.Node, Object>();
        for (StepLand.Node node : nodes) {
            if (node.dips() || node.swims()) {
                wet.put(cell(node, 0, 0, 0), node);
            } else if (node.hangs()) {
                out.put(node, Arrays.<Object>asList(StepLand.Kind.HANG, node.group));
            }
        }
        for (StepLand.Node first : wet.values()) {
            if (out.containsKey(first)) {
                continue;
            }
            List<StepLand.Node> open = new ArrayList<StepLand.Node>(Collections.singletonList(first));
            for (int i = 0; i < open.size(); i++) {
                StepLand.Node at = open.get(i);
                for (int side = 0; side < 27; side++) {
                    StepLand.Node next = wet.get(cell(at, side % 3 - 1, side / 3 % 3 - 1, side / 9 - 1));
                    if (next != null && Math.abs(next.x - first.x) < LAKE && Math.abs(next.z - first.z) < LAKE && out.putIfAbsent(next, first) == null) {
                        open.add(next);
                    }
                }
            }
        }
        return out;
    }

    private static List<Integer> cell(StepLand.Node node, int x, int y, int z) {
        return Arrays.asList((int) Math.floor(node.x) + x, (int) Math.floor(node.height) + y, (int) Math.floor(node.z) + z);
    }

    private static double price(StepMap.Step step, double nanos) {
        return FIRST + (step.doors.isEmpty() ? 0.0 : DOORS) + (step.blips ? BLIPS : 0.0) + AGAIN * TICKS_PER_SECOND * nanos / 1.0e9;
    }

    private double price(Edge edge) {
        return edge.price(pools.containsKey(edge.step.to.part)) + dear(edge.step);
    }

    private double dear(StepMap.Step step) {
        return step.from.part == step.to.part ? 0.0 : dear.getOrDefault(step.to.part, 0.0) + (PROBES && probe.fails(step) ? FAILS : 0.0);
    }

    String worst(int most) {
        synchronized (board) {
            return edges.values().stream().filter(edge -> !edge.landed).sorted(Comparator.comparingLong((Edge edge) -> -edge.nanos)).limit(most).map(edge -> String.format("%s %.1f %.2f %.1f > %s %.1f %.2f %.1f %.1f s %d turns", edge.step.from.kind, edge.step.from.x, edge.step.from.height, edge.step.from.z, edge.step.to.kind, edge.step.to.x, edge.step.to.height, edge.step.to.z, edge.nanos / 1.0e9, edge.turns)).collect(java.util.stream.Collectors.joining(" | "));
        }
    }

    void dears(int part, double more) {
        synchronized (board) {
            dear.merge(part, more, Double::sum);
            changed = true;
        }
    }

    private double price(Map<List<Object>, Double> prices, Map<List<Object>, Long> shared, StepMap.Step step) {
        if (!allowed.test(step)) {
            return StepMap.NEVER;
        }
        Double known = prices.get(key(step));
        return known != null ? known : price(step, (1.0 - OWN) * shared.getOrDefault(around(step), 0L) + (area(step.from).equals(area(step.to)) ? 0.0 : INTO * Math.min(INTO_MOST, shared.getOrDefault(Collections.singletonList(area(step.to)), 0L)))) + dear(step);
    }

    private double onward(StepMap.Step into, double bounce, double had, StepSpread.Reach now, Map<List<Object>, Double> prices, Map<List<Object>, Long> shared, Map<List<Object>, Double> strongest) {
        double out = StepMap.UNKNOWN;
        for (StepMap.Step step : board.steps.from(into.to)) {
            if (step.beside || !allowed.test(step) || step.to.part == step.from.part && !step.to.aim || !bounces(step, bounce)) {
                continue;
            }
            boolean weaker = strongest.getOrDefault(key(step), -1.0) <= bounce - GRADE;
            if (had > 0.0 && bounces(step, had) && (!weaker || strongest.getOrDefault(key(step), -1.0) < 0.0 || prices.getOrDefault(key(step), 0.0) == 0.0)) {
                continue;
            }
            double left = StepBounces.springs(step.to) ? now.beyond(Math.max(0, step.id()), bounce) : step.to.aim ? 0.0 : now.left(step.to);
            out = Math.min(out, step.ticks + left + (weaker ? price(step, 0.0) + dear(step) : price(prices, shared, step)));
        }
        return out;
    }

    private double anew(StepMap.Step into, Map<Integer, List<StepArrival>> there, StepSpread.Reach now, Map<List<Object>, Double> prices, Map<List<Object>, Long> shared, Map<Integer, Double> entries) {
        double out = StepMap.UNKNOWN;
        if (!ANEW || prices.getOrDefault(key(into), 1.0) == 0.0) {
            return out;
        }
        for (StepMap.Step step : board.steps.from(into.to)) {
            if (!step.beside && step.to.part != step.from.part && !there.containsKey(step.to.part) && allowed.test(step)) {
                double stuck = price(prices, shared, step);
                if (stuck >= STUCK) {
                    out = Math.min(out, step.ticks + (step.to.aim ? 0.0 : now.left(step.to)) + Math.min(stuck, entries.getOrDefault(into.to.part, 0.0)));
                }
            }
        }
        return out;
    }

    void plans() {
        long began = System.nanoTime();
        Map<List<Object>, Double> prices = new HashMap<List<Object>, Double>();
        Map<List<Object>, Long> shared = new HashMap<List<Object>, Long>();
        Map<List<Object>, Double> strongest = new HashMap<List<Object>, Double>();
        Map<Integer, List<StepArrival>> there = new HashMap<Integer, List<StepArrival>>();
        Map<List<Object>, StepMap.Step> asked = new HashMap<List<Object>, StepMap.Step>();
        synchronized (board) {
            changed = false;
            spent.forEach((key, nanos) -> shared.put(key, nanos[0]));
            inward.forEach((area, nanos) -> shared.put(Collections.singletonList(area), nanos[0]));
            edges.values().stream().filter(edge -> edge.step.from.slime).forEach(edge -> strongest.put(key(edge.step), edge.strongest));
            edges.forEach((key, edge) -> prices.put(key, edge.landed ? 0.0 : price(edge)));
            edges.forEach((key, edge) -> {
                if (!edge.landed && edge.turns > 0) {
                    asked.put(key, edge.step);
                }
            });
            pools.forEach((part, pool) -> there.put(part, new ArrayList<StepArrival>(pool)));
        }
        StepSpread.Reach now = board.steps.reach(step -> price(prices, shared, step), new StepSpread.Stronger() {
            @Override
            public double needs(StepMap.Step step) {
                Double tried = strongest.get(key(step));
                return tried == null ? 0.0 : tried + GRADE;
            }

            @Override
            public double more(StepMap.Step step) {
                return allowed.test(step) ? price(step, 0.0) + dear(step) : StepMap.NEVER;
            }
        });
        priced = step -> price(prices, shared, step);
        Map<Integer, Double> entries = new HashMap<Integer, Double>();
        asked.forEach((key, step) -> entries.merge(step.to.part, prices.get(key) - FIRST, Double::sum));
        Map<List<Object>, Double> rests = new HashMap<List<Object>, Double>();
        Map<List<Object>, StepMap.Step> steps = new HashMap<List<Object>, StepMap.Step>();
        Map<Integer, Map<List<Object>, StepMap.Step>> inward = new HashMap<Integer, Map<List<Object>, StepMap.Step>>();
        for (List<StepArrival> pool : there.values()) {
            strolls(pool, now, rests, steps);
            Map<StepLand.Node, Set<Long>> looked = new IdentityHashMap<StepLand.Node, Set<Long>>();
            for (StepArrival at : pool) {
                double vy = at.player.motionY;
                boolean springs = StepBounces.springs(at.node);
                if (!looked.computeIfAbsent(at.node, k -> new HashSet<Long>()).add(springs ? Math.round(vy / GRADE) : 0L)) {
                    continue;
                }
                for (StepMap.Step step : board.steps.from(at.node)) {
                    if (step.beside || step.to.part == step.from.part && !step.to.aim || !allowed.test(step) || springs && !bounces(step, vy)) {
                        continue;
                    }
                    if (there.containsKey(step.to.part)) {
                        inward.computeIfAbsent(step.to.part, k -> new HashMap<List<Object>, StepMap.Step>()).merge(key(step), step, (old, now2) -> now2.ticks < old.ticks ? now2 : old);
                    }
                    double cost = step.cost(vy) + dear.getOrDefault(step.from.part, 0.0);
                    double rest = cost;
                    if (StepBounces.springs(step.to)) {
                        double bounce = bounce(step, vy);
                        double most = there.getOrDefault(step.to.part, Collections.<StepArrival>emptyList()).stream().mapToDouble(one -> one.player.motionY).max().orElse(-1.0);
                        if (step.id() < 0 || most > 0.0 && bounce < most + GRADE) {
                            continue;
                        }
                        rest += onward(step, bounce, most, now, prices, shared, strongest);
                    } else if (!step.to.aim) {
                        rest += there.containsKey(step.to.part) ? anew(step, there, now, prices, shared, entries) : now.left(step.to);
                    }
                    if (rest < StepMap.NEVER && rest < rests.getOrDefault(key(step), StepMap.UNKNOWN)) {
                        rests.put(key(step), rest);
                        steps.put(key(step), step);
                    }
                }
            }
        }
        List<Job> found = new ArrayList<Job>();
        if (System.getProperty("rests") != null) {
            for (List<StepArrival> pool : there.values()) for (StepArrival at : pool) if (Math.hypot(at.node.x - WATCH[0], at.node.z - WATCH[1]) < 0.7) for (StepMap.Step step : board.steps.from(at.node)) if (step.to.slime && !step.beside) System.out.printf("Z %.1f %.2f %.1f > %.1f %.2f %.1f bounce %.3f most %.3f doors %d allowed %s cost %.0f onward %.0f onmost %.0f%n", at.node.x, at.node.height, at.node.z, step.to.x, step.to.height, step.to.z, step.bounce, most(step.to.part), step.doors.size(), allowed.test(step), step.cost(at.player.motionY), onward(step, bounce(step, at.player.motionY), most(step.to.part), now, prices, shared, strongest), onward(step, most(step.to.part), -1.0, now, prices, shared, strongest));
            rests.entrySet().stream().filter(e -> Math.hypot(steps.get(e.getKey()).from.x - WATCH[0], steps.get(e.getKey()).from.z - WATCH[1]) < 0.7).sorted(Comparator.comparingDouble(Map.Entry::getValue)).forEach(e -> System.out.printf("R %s %.1f %.1f %.1f rest %.0f price %.0f%n", steps.get(e.getKey()).to.kind, steps.get(e.getKey()).to.x, steps.get(e.getKey()).to.height, steps.get(e.getKey()).to.z, e.getValue(), prices.getOrDefault(e.getKey(), -1.0)));
        }
        synchronized (board) {
            rests.forEach((key, rest) -> found.add(new Job(edge(steps.get(key)), rest)));
            found.sort(Comparator.comparingDouble(Job::score));
            if (System.getProperty("seek") != null) {
                double[] v = Arrays.stream(System.getProperty("seek").split(",")).mapToDouble(Double::parseDouble).toArray();
                for (int i = 0; i < found.size(); i++) {
                    StepMap.Step step = found.get(i).edge.step;
                    if (Math.hypot(step.to.x - v[0], step.to.z - v[2]) < 0.7 && Math.abs(step.to.height - v[1]) < 0.3) {
                        int at = i;
                        System.out.printf("SEEK rank %d of %d fresh rank %d of %d rest %.0f price %.0f turns %d from %.1f %.1f %.1f%n", i, found.size(), found.stream().filter(job -> job.edge.turns == 0 && job.rest < found.get(at).rest).count(), found.stream().filter(job -> job.edge.turns == 0).count(), found.get(i).rest, price(found.get(i).edge), found.get(i).edge.turns, step.from.x, step.from.height, step.from.z);
                    }
                }
            }
            jobs = new ArrayList<Job>(found.subList(0, Math.min(MOST_JOBS, found.size())));
            nearest = jobs.stream().mapToDouble(job -> job.rest).min().orElse(StepMap.UNKNOWN);
            reach = now;
            incoming = inward;
            plans++;
            plannedAt = System.nanoTime();
            plannedTook = plannedAt - began;
            planned += plannedTook / 1.0e9;
            planning = false;
        }
    }

    private boolean bounces(StepMap.Step step, double vy) {
        return step.springs.size() == 1 ? StepGoals.flies(step, vy) > 0 && !StepGoals.tooFar(step, vy, board.map.pace) : step.carried(vy);
    }

    private static double bounce(StepMap.Step step, double vy) {
        double rise = step.to.height - step.from.height;
        return StepBounces.springs(step.from) && step.springs.size() == 1 ? StepBounces.strength(Math.max(vy, StepLand.JUMP), rise) : step.bounce;
    }

    boolean run(StepSearch steps, StepWebs webs, StepRuns runs, StepSwims swims, StepKicks kicks, StepClings clings) {
        boolean plan;
        Ask ask = null;
        synchronized (board) {
            reads();
            long since = System.nanoTime() - plannedAt;
            plan = !planning && (reach == null || changed && since > SHARE * plannedTook || since > Math.max(PLAN_NANOS, 2 * SHARE * plannedTook));
            planning |= plan;
            ask = plan ? null : ask();
        }
        if (plan) {
            plans();
            return true;
        }
        if (ask == null) {
            return false;
        }
        long began = System.nanoTime();
        int before = board.arrivals().size();
        boolean was = ask.edge != null && ask.edge.landed;
        try {
            if (PROBES && ask.edge != null && ask.edge.step != null && !ask.edge.landed && ask.edge.nanos > DOUBTS && probe.asks(ask.edge.step)) {
                changed |= !probe.lands(ask.edge.step);
            } else {
                runs(ask, steps, webs, runs, swims, kicks, clings);
            }
        } finally {
            synchronized (board) {
                boolean fresh = reads();
                long took = System.nanoTime() - began;
                if (took > 4e9) System.out.printf("SLOWASK %s l%d %.1f s %s > %s%n", ask.tool, ask.level, took / 1e9, ask.from == null ? "" : ask.from.node.kind + " " + ask.from.node.x + " " + ask.from.node.height + " " + ask.from.node.z, ask.step == null ? "" : ask.step.to.kind + " " + ask.step.to.x + " " + ask.step.to.height + " " + ask.step.to.z);
                if (ask.edge != null) {
                    ask.edge.busy--;
                    ask.edge.shares(ask.tool, took);
                    ask.edge.spends(took, pools.containsKey(ask.edge.step.to.part));
                } else {
                    webNanos += took;
                }
                allNanos += took;
                if (ask.dives) {
                    diveNanos += took;
                    dived(ask.edge, !was);
                }
                freshNanos += ask.part == 0 ? took : 0L;
                Tool tool = tools.computeIfAbsent(ask.tool, k -> new Tool());
                tool.asked++;
                tool.kept += board.arrivals().size() - before;
                if (System.getProperty("watch") != null && ask.edge != null && Math.hypot(ask.edge.step.from.x - WATCH[0], ask.edge.step.from.z - WATCH[1]) < 0.7) {
                    System.out.printf("W %s l%d %s %.1f %.1f > %.1f %.1f from (%.2f %.2f v %.3f %.3f vy %.3f) kept %d %.2f s%n", ask.tool, ask.level, ask.step.to.kind, ask.step.from.x, ask.step.from.z, ask.step.to.x, ask.step.to.z, ask.from.player.posX, ask.from.player.posZ, ask.from.player.motionX, ask.from.player.motionZ, ask.from.player.motionY, board.arrivals().size() - before, took / 1e9);
                }
                tool.nanos += took;
                tool.landed += ask.edge != null && !was && ask.edge.landed ? 1 : 0;
            }
        }
        return true;
    }

    private Ask drifts() {
        if (!caught.isEmpty()) {
            Ask out = new Ask();
            out.tool = "leaves";
            out.from = caught.remove(0);
            out.part = 1;
            return out;
        }
        if (reach == null) {
            return null;
        }
        StepArrival best = webbed.stream().filter(at -> at.drifts <= MOST_DRIFTS && webNanos + (WEB_NANOS << 2 * at.drifts) <= WEBS * allNanos).min(Comparator.comparingDouble(at -> reach.left(at.node) + AGAIN_WEBS * (at.drifts + drifted.getOrDefault(at.node.part, 0)))).orElse(null);
        if (best == null || reach.left(best.node) >= StepMap.NEVER) {
            return null;
        }
        drifted.merge(best.node.part, 1, Integer::sum);
        Ask out = new Ask();
        out.tool = "webs";
        out.from = best;
        out.part = 1;
        return out;
    }

    private Ask ask() {
        Ask drift = drifts();
        if (drift != null) {
            return drift;
        }
        Ask dive = dive();
        if (dive != null) {
            return dive;
        }
        List<Job> open = new ArrayList<Job>(jobs);
        open.removeIf(job -> job.edge.landed && !StepBounces.springs(job.edge.step.to));
        open.sort(Comparator.comparingDouble(Job::score));
        if (freshNanos < FRESH * allNanos) {
            open.stream().filter(job -> job.edge.turns == 0).min(Comparator.comparingDouble(job -> job.rest)).ifPresent(job -> open.add(0, job));
        }
        for (Job job : open) {
            for (int i = 0; i < ROUND.length; i++) {
                Ask ask = ask(job.edge);
                if (ask != null) {
                    job.edge.busy++;
                    return ask;
                }
            }
        }
        return null;
    }

    private void dived(Edge edge, boolean first) {
        if (first && edge.landed) {
            diving = edge.step.to.part;
            diveMisses = 0;
        } else {
            diveMisses++;
        }
    }

    private Ask dive() {
        if (reach == null || diveNanos >= DIVES * allNanos) {
            return null;
        }
        if (diving < 0 || diveMisses >= DIVE_ASKS) {
            List<Integer> parts = new ArrayList<Integer>(pools.keySet());
            Collections.shuffle(parts, luck);
            diving = parts.stream().min(Comparator.comparingInt(part -> dived.getOrDefault(part, 0))).orElse(-1);
            dived.merge(diving, 1, Integer::sum);
            diveMisses = 0;
        }
        List<StepArrival> pool = pools.getOrDefault(diving, Collections.<StepArrival>emptyList());
        Edge best = null;
        double least = StepMap.NEVER;
        for (StepArrival at : pool.subList(Math.max(0, pool.size() - DIVE_FROM), pool.size())) {
            double vy = at.player.motionY;
            for (StepMap.Step step : board.steps.from(at.node)) {
                if (step.beside || step.to.part == step.from.part && !step.to.aim || pools.containsKey(step.to.part) || !allowed.test(step) || StepBounces.springs(at.node) && !bounces(step, vy)) {
                    continue;
                }
                double rest = step.cost(vy) + (step.to.aim ? 0.0 : reach.left(step.to));
                if (rest >= least) {
                    continue;
                }
                Edge edge = edge(step);
                double score = rest + price(edge) + BUSY * edge.busy;
                if (score < least) {
                    least = score;
                    best = edge;
                }
            }
        }
        for (int i = 0; best != null && i < ROUND.length; i++) {
            Ask ask = ask(best);
            if (ask != null) {
                best.busy++;
                ask.dives = true;
                return ask;
            }
        }
        diving = -1;
        return null;
    }

    private Ask ask(Edge edge) {
        int turn = edge.turns++;
        Ask out = new Ask();
        out.edge = edge;
        out.tool = edge.stronger || turn < ROUND.length && turn % LINES == 1 && StepBounces.springs(edge.step.from) ? "line" : ROUND[turn % ROUND.length];
        edge.stronger = false;
        int kind = -1;
        if (SHARED && turn >= ROUND.length && !strolls(edge.step)) {
            kind = 0;
            for (int i = 1; i < SHARES.length; i++) {
                kind = edge.shares[i] / SHARES[i] < edge.shares[kind] / SHARES[kind] ? i : kind;
            }
            edge.shares[kind] += PASSED_NANOS;
            out.tool = KINDS[kind][edge.rounds[kind]++ % KINDS[kind].length];
        }
        out.level = Math.min(LONGER, turn / ROUND.length);
        out.part = turn;
        if (!edge.step.doors.isEmpty() && !strolls(edge.step) && edge.presses++ % 4 != 3) {
            out.tool = "press";
            out.from = least(edge.step, edge, out.tool);
            if (out.from == null) {
                return null;
            }
            out.step = pick(out.from, steps(out.from, edge.step, true), out.tool, edge);
            out.level = tried.get(Arrays.<Object>asList(System.identityHashCode(out.from), out.tool, edge)) - 1;
            return out;
        }
        if (strolls(edge.step)) {
            out.tool = "walk";
            out.step = edge.step;
            out.from = pools.get(edge.step.from.part).stream().filter(one -> one.node == edge.step.from).min(Comparator.comparingInt(one -> tried.getOrDefault(Arrays.<Object>asList(System.identityHashCode(one), out.tool, edge), 0))).get();
            out.level = Math.min(LONGER, turn);
            tried.merge(Arrays.<Object>asList(System.identityHashCode(out.from), out.tool, edge), 1, Integer::sum);
            return out;
        }
        if (out.tool.equals("focus")) {
            SoftReference<Focus> paused = focuses.remove(edge);
            out.focus = paused == null ? null : paused.get();
            if (out.focus == null) {
                return null;
            }
            out.from = out.focus.trial.from;
            out.step = out.focus.trial.step;
            return out;
        }
        StepArrival best = least(edge.step, edge, out.tool);
        if (best != null && ALIKE > 0 && out.level > 0 && WORN.contains(out.tool) && tried.get(Arrays.<Object>asList(System.identityHashCode(best), out.tool, edge)) > ALIKE) {
            out.tool = FRESHER[luck.nextInt(FRESHER.length)];
            best = least(edge.step, edge, out.tool);
        }
        if (best == null) {
            return null;
        }
        out.from = best;
        edge.strongest = Math.max(edge.strongest, best.player.motionY);
        boolean open = out.tool.equals("exact") || out.tool.equals("quick");
        out.step = pick(best, steps(best, edge.step, open), out.tool, edge);
        if ((out.tool.equals("quick") || out.tool.equals("exact") || out.tool.equals("chain")) && luck.nextInt(3) > 0) {
            StepMap.Step walk = walk(best.node, out.step);
            if (walk != null) {
                out.tool = "walk";
                out.step = walk;
                return out;
            }
        }
        switch (out.tool) {
            case "kicks":
            case "swims":
                return board.worlds(best).wet(best) && first(best, out.tool) ? out : null;
            case "runs":
                return (board.worlds(best).wet(best) || best.node.hangs()) && first(best, out.tool) ? out : null;
            case "more":
            case "swift":
            case "pair":
                return again(out, best) ? out : null;
            case "crawl":
                return out.step.doors.isEmpty() && StepCrawl.asks(best, out.step.to, board.worlds(best)) ? out : null;
            case "corner":
                return best.node.stands() && best.node.part != out.step.to.part && out.step.to.stands() && out.step.doors.isEmpty() ? out : null;
            case "chain":
                return best.before == null || !out.step.doors.isEmpty() ? null : out;
            case "back":
                return best.before != null && out.step.doors.isEmpty() ? out : null;
            case "line":
                return best.node.swims() || best.node.dips() || !out.step.doors.isEmpty() || !(out.step.to.stands() || out.step.to.hangs()) ? null : out;
            default:
                return out;
        }
    }

    private StepMap.Step pick(StepArrival from, List<StepMap.Step> all, String tool, Edge edge) {
        int asked = tried.getOrDefault(Arrays.<Object>asList(System.identityHashCode(from), tool, edge), 1) - 1;
        return all.get(asked % Math.min(MOST_PICKS, all.size()));
    }

    private StepMap.Step walk(StepLand.Node from, StepMap.Step step) {
        if (step.edge == from || !from.stands() || !step.edge.stands() || step.edge.part != from.part) {
            return null;
        }
        Map<StepLand.Node, Double> ticks = new IdentityHashMap<StepLand.Node, Double>();
        Map<StepLand.Node, StepLand.Node> before = new IdentityHashMap<StepLand.Node, StepLand.Node>();
        PriorityQueue<Map.Entry<Double, StepLand.Node>> open = new PriorityQueue<Map.Entry<Double, StepLand.Node>>(Comparator.comparingDouble(Map.Entry::getKey));
        ticks.put(from, 0.0);
        open.add(new AbstractMap.SimpleEntry<Double, StepLand.Node>(0.0, from));
        while (!open.isEmpty()) {
            Map.Entry<Double, StepLand.Node> next = open.poll();
            StepLand.Node at = next.getValue();
            if (at == step.edge) {
                break;
            }
            if (next.getKey() > ticks.get(at)) {
                continue;
            }
            for (StepLand.Hop hop : at.hops.values()) {
                double there = next.getKey() + hop.ticks;
                if (hop.to.part == from.part && hop.to.stands() && hop.doors.isEmpty() && there < ticks.getOrDefault(hop.to, StepMap.NEVER)) {
                    ticks.put(hop.to, there);
                    before.put(hop.to, at);
                    open.add(new AbstractMap.SimpleEntry<Double, StepLand.Node>(there, hop.to));
                }
            }
        }
        if (ticks.getOrDefault(step.edge, 0.0) < FAR_WALK) {
            return null;
        }
        List<StepLand.Node> way = new ArrayList<StepLand.Node>();
        for (StepLand.Node at = step.edge; at != from; at = before.get(at)) {
            if (way.isEmpty() || ticks.get(at) >= FAR_WALK) {
                way.add(at);
            }
        }
        StepLand.Node to = way.get(luck.nextInt(way.size()));
        return board.steps.within(from, to, ticks.get(to));
    }

    private boolean again(Ask out, StepArrival best) {
        int back = luck.nextInt(Math.min(MOST_BACK, out.level + 1));
        StepArrival at = best;
        StepLand.Node next = out.edge.step.to;
        for (int i = 0; i < back && at.before != null && at.before.before != null; i++) {
            next = at.node;
            at = at.before;
        }
        if (at.before == null) {
            return false;
        }
        StepMap.Step into = into(at);
        if (into == null || luck.nextInt(OTHER_WAYS) == 0) {
            into = other(at.node.part, into);
        }
        if (into == null || out.tool.equals("pair") && (!into.doors.isEmpty() || !out.edge.step.doors.isEmpty())) {
            return false;
        }
        StepArrival from = least(into, out.edge, out.tool + back);
        if (from == null) {
            return false;
        }
        out.from = from;
        out.next = next;
        List<StepMap.Step> all = steps(from, into, false);
        out.step = out.tool.equals("pair") ? step(at.node, next) : all.isEmpty() ? null : all.get(0);
        return out.step != null;
    }

    private StepMap.Step step(StepLand.Node from, StepLand.Node to) {
        StepMap.Step out = null;
        for (StepMap.Step step : board.steps.from(from)) {
            if (!step.beside && step.to.part == to.part && step.doors.isEmpty() && (out == null || step.to == to && (out.to != to || step.ticks < out.ticks))) {
                out = step;
            }
        }
        return out;
    }

    private boolean first(StepArrival from, String tool) {
        return tried.getOrDefault(Arrays.<Object>asList(System.identityHashCode(from), tool), 0) == 0 && tried.put(Arrays.<Object>asList(System.identityHashCode(from), tool), 1) == null;
    }

    private StepArrival least(StepMap.Step want, Edge edge, String tool) {
        List<StepArrival> pool = pools.getOrDefault(want.from.part, Collections.<StepArrival>emptyList());
        if (pool.isEmpty()) {
            return null;
        }
        boolean open = tool.equals("exact") || tool.equals("quick");
        StepArrival best = null;
        int least = Integer.MAX_VALUE;
        int off = luck.nextInt(pool.size());
        boolean springs = StepBounces.springs(want.from);
        double most = springs ? pool.stream().mapToDouble(one -> one.player.motionY).max().getAsDouble() : 0.0;
        boolean runs = want.from.stands() && !springs && !want.to.swims() && SHORT > 0.0;
        double[] short0 = new double[runs ? pool.size() : 0];
        double fewest = Double.MAX_VALUE;
        for (int i = 0; i < short0.length; i++) {
            StepArrival one = pool.get(i);
            List<StepMap.Step> onward = one.player.onGround ? steps(one, want, false) : Collections.<StepMap.Step>emptyList();
            short0[i] = onward.isEmpty() ? Double.MAX_VALUE : Math.max(0.0, StepGoals.lacks(onward.get(0), one.player, board.map.pace));
            fewest = Math.min(fewest, short0[i]);
        }
        for (int i = 0; i < pool.size(); i++) {
            int at = luck.nextInt(3) == 0 ? (i + off) % pool.size() : i;
            StepArrival one = pool.get(at);
            int asked = tried.getOrDefault(Arrays.<Object>asList(System.identityHashCode(one), tool, edge), 0);
            List<StepMap.Step> onward = steps(one, want, open);
            if (onward.isEmpty()) {
                continue;
            }
            asked += Math.max(0, onward.get(0).ticks - want.ticks) / NEARER;
            asked += runs && short0[at] < Double.MAX_VALUE ? (int) Math.ceil((short0[at] - fewest) / SHORT) : 0;
            asked += springs ? (int) ((most - one.player.motionY) / StepMap.STRONGER) : 0;
            if (asked < least) {
                least = asked;
                best = one;
            }
        }
        if (best != null) {
            tried.merge(Arrays.<Object>asList(System.identityHashCode(best), tool, edge), 1, Integer::sum);
        }
        return best;
    }

    private List<StepMap.Step> steps(StepArrival from, StepMap.Step like, boolean open) {
        List<StepMap.Step> all = picks.computeIfAbsent(Arrays.<Object>asList(from.node.id, key(like)), k -> {
            List<StepMap.Step> out = new ArrayList<StepMap.Step>();
            for (StepMap.Step step : board.steps.from(from.node)) {
                if (!step.beside && (step.to == like.to || step.to.part == like.to.part && step.to != from.node) && step.doors.equals(like.doors)) {
                    out.add(step);
                }
            }
            out.sort(Comparator.comparingInt((StepMap.Step step) -> step.ticks).thenComparingDouble(StepGoals::gap));
            return out;
        });
        boolean springs = StepBounces.springs(from.node);
        if (!springs && !open) {
            return all;
        }
        List<StepMap.Step> out = new ArrayList<StepMap.Step>(all);
        out.removeIf(step -> springs && !bounces(step, from.player.motionY) || open && dead.contains(Arrays.<Object>asList(System.identityHashCode(from), step)));
        return out;
    }

    private StepMap.Step other(int part, StepMap.Step known) {
        List<StepMap.Step> all = new ArrayList<StepMap.Step>(incoming.getOrDefault(part, Collections.<List<Object>, StepMap.Step>emptyMap()).values());
        all.removeIf(step -> step.from.part == part || !allowed.test(step));
        return all.isEmpty() ? known : all.get(luck.nextInt(all.size()));
    }

    private StepMap.Step into(StepArrival at) {
        StepMap.Step out = null;
        for (StepMap.Step step : board.steps.from(at.before.node)) {
            if (!step.beside && step.to.part == at.node.part && step.to != at.before.node && (out == null || step.to == at.node && out.to != at.node || step.to == out.to && step.ticks < out.ticks)) {
                out = step;
            }
        }
        return out;
    }

    private void runs(Ask ask, StepSearch steps, StepWebs webs, StepRuns runs, StepSwims swims, StepKicks kicks, StepClings clings) {
        List<StepArrival> landings = new ArrayList<StepArrival>();
        StepMap.Step step = ask.step;
        StepArrival from = ask.from;
        if (ask.tool.equals("webs")) {
            webs(from, webs);
            return;
        }
        if (ask.tool.equals("leaves")) {
            for (StepArrival at : StepCrawl.leaves(board, from)) {
                at.further = true;
                board.takes(at);
            }
            return;
        }
        if (ask.tool.equals("walk") && step.from.part == step.to.part && step.to.stands()) {
            new StepStroll(board, from, step.to, luck(Integer.MAX_VALUE)).lands(landings);
            if (!landings.isEmpty()) {
                lands(ask, step, landings, clings);
                return;
            }
        }
        if (ask.part % 3 == 0 && step.to.stands() && step.doors.isEmpty() && from.node.part != step.to.part && StepGlide.asks(from, step.to, board.worlds(from))) {
            glides(from, step.to, GLIDE_NANOS << Math.min(4, ask.level), landings);
            if (!landings.isEmpty()) {
                System.out.printf("GLIDED %.1f %.2f %.1f > %.1f %.2f %.1f tick %d + %d%n", step.from.x, step.from.height, step.from.z, step.to.x, step.to.height, step.to.z, from.tick, landings.get(0).keys.length);
                lands(ask, step, landings, clings);
                return;
            }
        }
        double wanted = !StepBounces.springs(step.to) ? Double.NEGATIVE_INFINITY : (ask.level > 2 ? 0.6 : StepScout.STRONG) * bounce(step, from.player.motionY);
        if (StepBounces.springs(step.to) && step == ask.edge.step && ask.part % 2 == 0) {
            double most = most(step.to.part) + GRADE;
            wanted = most <= bounce(step, from.player.motionY) ? Math.max(wanted, most) : wanted;
        }
        double springs = wanted;
        long quick = QUICK_NANOS << ask.level;
        if (ask.part % 3 == 1 && (step.to.stands() || step.to.hangs()) && step.doors.isEmpty() && from.player.onGround && from.node.part != step.to.part) {
            corner(ask, luck(from.springs() ? 2 : MOST_THROWN + 1), springs, landings);
            if (!landings.isEmpty()) {
                lands(ask, step, landings, clings);
                return;
            }
        }
        StepLand.Node next = ask.next;
        switch (ask.tool) {
            case "focus":
                focus(ask, landings);
                break;
            case "line":
                line(ask, landings);
                break;
            case "crawl":
                new StepCrawl(board, from, step, goal(step.to), luck(Integer.MAX_VALUE)).lands(StepClock.after(CRAWL_NANOS << Math.min(3, ask.level)), landings);
                break;
            case "corner":
                corner(ask, luck(MOST_THROWN + 1), springs, landings);
                break;
            case "back":
                steps.backs(from, step, BACK_NANOS << Math.min(2, ask.level), landings);
                break;
            case "kicks":
                kicks.search(from);
                break;
            case "swims":
                swims.search(from);
                break;
            case "runs":
                runs.search(from, step);
                break;
            default:
                if (!step.doors.isEmpty() && !step.to.hangs() && board.worlds(from).changes(from.tick)) {
                    exact(Arrays.<Object>asList(System.identityHashCode(from), step), () -> steps.trial(from, step), EXACT_NANOS << Math.min(MOST_FOCUS, ask.level + 1), landings);
                }
                if (!step.doors.isEmpty() && landings.isEmpty()) {
                    int rounds = Math.max(StepPresses.QUICK, board.presses.rounds(from, step));
                    StepArrival landing = board.presses.lands(steps, from, from, step, ask.level % rounds, ask.level / rounds, 250_000_000L << Math.min(4, ask.level / rounds), next, next == null ? 0.0 : pace(step, next, ask));
                    if (landing != null) {
                        landings.add(landing);
                    }
                } else if (!step.doors.isEmpty()) {
                    break;
                } else if (ask.tool.equals("quick") || (ask.tool.equals("more") || ask.tool.equals("walk")) && ask.level % 2 == 0) {
                    if (StepLeaps.asks(step)) {
                        landings.addAll(ask.level % 2 == 1 ? board.leaps.hops(from, step, springs, quick) : board.leaps.solves(from, step, springs, quick));
                    }
                } else if (ask.tool.equals("swift")) {
                    swift(from, step, next, ask, springs, quick, landings);
                } else if (ask.tool.equals("chain")) {
                    steps.bouncesQuick(from, step, null, springs, StepLeap.MOST_LEGS, quick, landings);
                } else if (ask.tool.equals("more")) {
                    if (step.to.hangs()) {
                        int part = ask.level % 3 == 2 ? luck(4) : 4 + luck(3);
                        exact(Arrays.<Object>asList(System.identityHashCode(from), step, part), () -> new StepTrial(board, from, step, part < 4 ? StepTrial.holding(step.to).corner(part) : StepTrial.holding(step.to).inside(0.1 * (part - 3))), HANG_NANOS << Math.min(3, ask.level), landings);
                        for (StepArrival landing : landings) {
                            takes(landing, step, clings);
                        }
                        return;
                    }
                    List<FastPlayer> landed = landed(step.to.part);
                    RouteGoal goal = !step.to.stands() ? steps.goal(step) : ask.level % 4 == 3 ? StepGoals.runUp(step.to, next, landed) : StepGoals.further(step.to, next, landed, luck(StepGoals.MOST_PARTS + 1));
                    steps.tries(from, step, goal == null ? steps.goal(step) : goal, Integer.MAX_VALUE, EXACT_NANOS << Math.min(MOST_FOCUS, ask.level), springs, landings);
                } else {
                    exact(ask, steps, springs, landings);
                }
        }
        lands(ask, step, landings, clings);
    }

    private boolean slips(StepArrival at) {
        return at.node.hangs() && !board.worlds(at).holds(at.player, at.tick);
    }

    private void glides(StepArrival from, StepLand.Node to, long nanos, List<StepArrival> landings) {
        StepArrival landing = new StepGlide(board.worlds(from), from, to, luck(Integer.MAX_VALUE)).lands(nanos);
        if (landing != null) {
            landings.add(landing);
        }
    }

    private void lands(Ask ask, StepMap.Step step, List<StepArrival> landings, StepClings clings) {
        for (StepArrival landing : landings) {
            if (System.getProperty("watch") != null && Math.hypot(ask.edge.step.from.x - WATCH[0], ask.edge.step.from.z - WATCH[1]) < 0.7) System.out.printf("  LANDED %s %.2f %.2f %.2f v %.3f %.3f %.3f ticks %d%n", ask.tool, landing.player.posX, landing.player.posY, landing.player.posZ, landing.player.motionX, landing.player.motionY, landing.player.motionZ, landing.keys.length);
            boolean kept = takes(landing, step, clings);
            if (!kept && System.getProperty("refused") != null) System.out.printf("REFUSED %s %s %.1f %.2f %.1f > %s %.1f %.2f %.1f laid %b%n", ask.tool, step.from.kind, step.from.x, step.from.height, step.from.z, landing.node.kind, landing.node.x, landing.node.height, landing.node.z, landing.laid);
            if (kept && landing.node.part == ask.edge.step.to.part && !slips(landing)) {
                synchronized (board) {
                    changed |= strolls(ask.edge.step);
                    if (!ask.edge.landed && ask.edge.nanos > 1_000_000_000L) System.out.printf("HARD %s after %.1f s of %s turns %d blips %b %.1f %.2f %.1f > %.1f %.2f %.1f%n", ask.tool, ask.edge.nanos / 1e9, Arrays.toString(Arrays.stream(ask.edge.shares).mapToDouble(n -> Math.round(n / 1e8) / 10.0).toArray()), ask.edge.turns, ask.edge.step.blips, ask.edge.step.from.x, ask.edge.step.from.height, ask.edge.step.from.z, ask.edge.step.to.x, ask.edge.step.to.height, ask.edge.step.to.z);
                    ask.edge.landed = true;
                }
            }
        }
    }

    private void webs(StepArrival from, StepWebs webs) {
        int had = board.arrivals().size();
        webs.search(from, WEB_NANOS << 2 * from.drifts);
        if (System.getProperty("watch") != null) {
            List<StepArrival> now = board.arrivals();
            Set<String> seen = new java.util.TreeSet<String>();
            for (StepArrival one : now.subList(had, now.size())) {
                if (one.before == from) {
                    seen.add(String.format("%s %.1f %.2f %.1f t%d rest %.0f", one.node.kind, one.node.x, one.node.height, one.node.z, one.keys.length, board.steps.left(one.node)));
                }
            }
            System.out.println("WEB from " + from.node.x + " " + from.node.height + " " + from.node.z + ": " + seen);
        }
        synchronized (board) {
            from.drifts++;
        }
    }

    private double most(int part) {
        synchronized (board) {
            return pools.getOrDefault(part, Collections.<StepArrival>emptyList()).stream().mapToDouble(at -> at.player.motionY).max().orElse(-1.0);
        }
    }

    private static boolean onto(StepMap.Step step, StepLand.Node to) {
        return !step.beside && step.to.part == to.part && step.doors.isEmpty();
    }

    private StepCorner resumed(List<Object> key, double springs) {
        synchronized (corners) {
            List<StepCorner> resting = corners.get(key);
            if (resting == null || resting.size() < RESTING || luck(ANEW_CORNERS) == 0) {
                return null;
            }
            StepCorner best = luck(2) == 0 ? resting.get(luck(resting.size())) : Collections.min(resting, Comparator.comparingDouble(StepCorner::nearest));
            resting.remove(best);
            return best.springs() < springs ? null : best;
        }
    }

    private void rests(List<Object> key, StepCorner corner) {
        synchronized (corners) {
            List<StepCorner> resting = corners.computeIfAbsent(key, at -> new ArrayList<StepCorner>());
            resting.add(corner);
            if (resting.size() > RESTING) {
                resting.remove(Collections.max(resting, Comparator.comparingDouble(StepCorner::nearest)));
            }
        }
    }

    private void corner(Ask ask, int most, double springs, List<StepArrival> landings) {
        Set<StepLand.Node> targets = new LinkedHashSet<StepLand.Node>();
        targets.add(ask.step.to);
        board.steps.from(ask.from.node).stream().filter(one -> onto(one, ask.step.to)).forEach(one -> targets.add(one.to));
        StepArrival from = ask.from;
        List<StepLand.Node> between = new ArrayList<StepLand.Node>();
        for (int back = most; back > 0 && from.before != null && from.before.node.stands() && from.before.player.onGround && from.node.stands(); back--) {
            between.add(0, from.node);
            from = from.before;
        }
        List<Object> key = new ArrayList<Object>(between);
        key.add(from.node);
        key.add(ask.step.to);
        key.add(from.clicks.size());
        StepCorner resting = resumed(key, springs);
        StepCorner corner = resting != null ? resting : new StepCorner(board, from, between, ask.step.to, targets, luck(StepStroll.MOST_SPOTS), springs, luck(Integer.MAX_VALUE));
        long end = System.nanoTime() + (CORNER_NANOS << Math.min(4, ask.level));
        List<StepArrival> found = new ArrayList<StepArrival>();
        corner.lands(() -> System.nanoTime() > end || board.task.over(), 2, found);
        if (found.isEmpty()) {
            rests(key, corner);
        }
        for (StepArrival one : found) {
            landings.add(between.isEmpty() ? one : legs(one.before, one.node, between, one.keys, one.yaws));
        }
    }

    private static final int[] BACKS = {1, 1, 2, 1, 3, 0};
    private static final int MOST_LINES = Integer.getInteger("lines", 48);
    private static final long MOST_LINE_NANOS = 1_000_000_000L;
    private final java.util.ArrayDeque<Line> lines = new java.util.ArrayDeque<Line>();

    private static final class Line {
        private final StepArrival start;
        private final List<StepLand.Node> between;
        private final StepLand.Node to;
        private final HopChain.Search search;
        private long nanos;
        private Edge edge;

        private Line(StepArrival start, List<StepLand.Node> between, StepLand.Node to, HopChain.Search search) {
            this.start = start;
            this.between = between;
            this.to = to;
            this.search = search;
        }
    }

    private Line kept(Edge edge) {
        synchronized (lines) {
            Line best = edge.kept.stream().filter(one -> one.nanos < limit(one, edge.lineLevel)).max(Comparator.comparingLong(one -> one.nanos)).orElse(null);
            edge.kept.remove(best);
            lines.remove(best);
            return best;
        }
    }

    private static long limit(Line line, int level) {
        return (1 + line.between.size()) * MOST_LINE_NANOS << level;
    }

    private void keeps(Edge edge, Line line) {
        Map<Edge, Double> scores = new HashMap<Edge, Double>();
        synchronized (board) {
            jobs.forEach(job -> scores.merge(job.edge, job.score(), Math::min));
        }
        synchronized (lines) {
            line.edge = edge;
            edge.kept.add(line);
            lines.addLast(line);
            if (lines.size() > MOST_LINES) {
                Line worst = lines.stream().max(Comparator.comparingDouble(one -> one.edge.landed ? StepMap.NEVER : scores.getOrDefault(one.edge, StepMap.UNKNOWN))).get();
                lines.remove(worst);
                worst.edge.kept.remove(worst);
            }
        }
    }

    private Line next(Ask ask) {
        for (int i = 0; i < 2; i++) {
            Line kept = kept(ask.edge);
            Line line = kept == null ? begins(ask) : kept;
            if (line != null) {
                return line;
            }
            ask.edge.lineLevel++;
        }
        return kept(ask.edge);
    }

    private void line(Ask ask, List<StepArrival> landings) {
        Line line = next(ask);
        if (line == null) {
            return;
        }
        boolean kept = line.nanos > 0L;
        long began = System.nanoTime();
        long end = began + (LINE_NANOS << Math.min(3, ask.level));
        HopGoal goal = goal(line.to);
        int[] tries = {0};
        line.search.lands(() -> System.nanoTime() > end || board.task.over(), (keys, yaws, last) -> {
            tries[0]++;
            FastPlayer landed = board.worlds(line.start).plays(line.start, keys, yaws);
            boolean on = goal.reached(landed, board.worlds(line.start).at(line.start.tick + keys.length - 1));
            if (on) {
                landings.add(legs(line.start, line.to, line.between, keys, yaws));
            }
            return on;
        });
        line.nanos += System.nanoTime() - began;
        if (!line.search.isDone()) {
            keeps(ask.edge, line);
        }
        if (System.getProperty("watch") != null && Math.hypot(ask.edge.step.from.x - WATCH[0], ask.edge.step.from.z - WATCH[1]) < 0.7) {
            StringBuilder via = new StringBuilder();
            for (StepLand.Node n : line.between) via.append(String.format("%s %.1f %.2f %.1f, ", n.kind, n.x, n.height, n.z));
            System.out.printf("LINE kept %b start %s %.1f %.2f %.1f (%.2f %.2f v %.3f %.3f) via %s to %.1f %.2f %.1f tries %d landings %d %.2f of %.2f s%n", kept, line.start.node.kind, line.start.node.x, line.start.node.height, line.start.node.z, line.start.player.posX, line.start.player.posZ, line.start.player.motionX, line.start.player.motionZ, via, ask.step.to.x, ask.step.to.height, ask.step.to.z, tries[0], landings.size(), (System.nanoTime() - began) / 1e9, line.nanos / 1e9);
        }
    }

    private List<StepArrival> entry(Edge edge, int back) {
        synchronized (board) {
            Map<List<StepLand.Node>, List<List<StepArrival>>> all = new LinkedHashMap<List<StepLand.Node>, List<List<StepArrival>>>();
            for (StepArrival last : pools.getOrDefault(edge.step.from.part, Collections.<StepArrival>emptyList())) {
                List<StepArrival> hops = new ArrayList<StepArrival>();
                List<StepLand.Node> nodes = new ArrayList<StepLand.Node>();
                StepArrival at = last;
                while (at != null && hops.size() <= back) {
                    if (hops.isEmpty() || hops.get(0).node.part != at.node.part) {
                        hops.add(0, at);
                        nodes.add(0, at.node);
                    }
                    at = at.before;
                }
                if (hops.size() == back + 1 && nodes.stream().noneMatch(node -> node.swims() || node.dips())) {
                    all.computeIfAbsent(nodes, k -> new ArrayList<List<StepArrival>>()).add(hops);
                }
            }
            List<StepLand.Node> best = all.keySet().stream().min(Comparator.comparingInt(nodes -> edge.used.getOrDefault(nodes, 0))).orElse(null);
            if (best == null || edge.used.getOrDefault(best, 0) > edge.lineLevel) {
                return null;
            }
            edge.used.merge(best, 1, Integer::sum);
            List<StepArrival> out = all.get(best).stream().min(Comparator.comparingInt(hops -> edge.used.getOrDefault(Collections.singletonList(hops.get(0)), 0))).get();
            edge.used.merge(Collections.singletonList(out.get(0)), 1, Integer::sum);
            return out;
        }
    }

    void labs(double[] from, double[] to, double secs) {
        long until = System.nanoTime() + (long) (secs * 1.0e9);
        Edge edge;
        synchronized (board) {
            StepMap.Step step = pools.keySet().stream().flatMap(part -> pools.get(part).stream()).flatMap(at -> board.steps.from(at.node).stream()).filter(one -> !one.beside && Math.abs(one.from.x - from[0]) + Math.abs(one.from.height - from[1]) + Math.abs(one.from.z - from[2]) < 0.4 && Math.abs(one.to.x - to[0]) + Math.abs(one.to.height - to[1]) + Math.abs(one.to.z - to[2]) < 0.4).findFirst().get();
            edge = edge(step);
            edge.kept.clear();
            edge.used.clear();
            edge.lineLevel = 0;
            edge.lines = 0;
        }
        List<StepArrival> landings = new ArrayList<StepArrival>();
        while (System.nanoTime() < until && landings.isEmpty()) {
            Ask ask = new Ask();
            ask.edge = edge;
            ask.step = edge.step;
            ask.tool = "line";
            line(ask, landings);
        }
        System.out.printf("LABS %d landings, %.1f s left, level %d, entries %d%n", landings.size(), (until - System.nanoTime()) / 1.0e9, edge.lineLevel, edge.used.size());
        System.out.println(edge.used.entrySet().stream().filter(e -> e.getKey().get(0) instanceof StepLand.Node).map(e -> e.getKey().stream().map(n -> String.format("%.1f %.1f %.1f", ((StepLand.Node) n).x, ((StepLand.Node) n).height, ((StepLand.Node) n).z)).collect(java.util.stream.Collectors.joining(" > "))).collect(java.util.stream.Collectors.joining("; ")));
    }

    private Line begins(Ask ask) {
        for (int i = 0; i < BACKS.length; i++) {
            Line line = begins(ask, BACKS[ask.edge.lines++ % BACKS.length]);
            if (line != null) {
                return line;
            }
        }
        return null;
    }

    private Line begins(Ask ask, int back) {
        List<StepArrival> hops = entry(ask.edge, back);
        if (hops == null) {
            return null;
        }
        StepArrival from = hops.get(0);
        StepArrival strolled = null;
        List<StepLand.Node> between = new ArrayList<StepLand.Node>();
        List<HopGoal> places = new ArrayList<HopGoal>();
        places.add(goal(from.node));
        for (StepArrival hop : hops.subList(1, hops.size())) {
            between.add(hop.node);
            places.add(goal(hop.node));
        }
        places.add(goal(ask.step.to));
        if (from.node.stands() && !from.node.slime && places.size() > 1 && !ask.edge.starts.add(from)) {
            StepLand.Node next = between.isEmpty() ? ask.step.to : between.get(0);
            List<Map.Entry<StepLand.Node, double[]>> spots = StepStroll.spots(from.node, Collections.singleton(next));
            if (spots.size() > 1) {
                Map.Entry<StepLand.Node, double[]> spot = spots.get(luck(spots.size()));
                List<StepArrival> there = new ArrayList<StepArrival>();
                new StepStroll(board, from, spot.getKey(), spot.getValue(), luck(Integer.MAX_VALUE)).lands(there, 1);
                if (!there.isEmpty()) {
                    strolled = there.get(0);
                }
            }
        }
        StepArrival start = strolled == null ? from : strolled;
        from = start;
        return new Line(start, between, ask.step.to, new HopChain.Search(board.scenes, board.worlds(from).at(from.tick), from.player.copy(), places));
    }

    private StepArrival legs(StepArrival start, StepLand.Node to, List<StepLand.Node> between, int[] keys, float[] yaws) {
        StepWorlds worlds = board.worlds(start);
        Movement189 movement = Movement189.on(worlds.at(start.tick));
        FastPlayer p = start.player.copy();
        StepArrival last = start;
        int since = 0;
        int place = 0;
        for (int i = 0; i < keys.length; i++) {
            worlds.tick(movement, p, start.tick + i, keys[i], yaws[i]);
            for (int k = place; k < between.size() && i + 1 < keys.length; k++) {
                if (goal(between.get(k)).reached(p, worlds.at(start.tick + i))) {
                    last = new StepArrival(last, between.get(k), p.copy(), Arrays.copyOfRange(keys, since, i + 1), Arrays.copyOfRange(yaws, since, i + 1));
                    since = i + 1;
                    place = k + 1;
                    break;
                }
            }
        }
        return new StepArrival(last, to, p, Arrays.copyOfRange(keys, since, keys.length), Arrays.copyOfRange(yaws, since, yaws.length));
    }

    HopGoal goal(StepLand.Node to) {
        RouteGoal goal = to.aim ? board.task.goal : board.ground.goal(to);
        return to.hangs() ? StepTrial.holding(to) : StepTrial.on(goal, to);
    }

    private List<FastPlayer> landed(int part) {
        List<FastPlayer> out = new ArrayList<FastPlayer>();
        synchronized (board) {
            for (StepArrival one : pools.getOrDefault(part, Collections.<StepArrival>emptyList())) {
                out.add(one.player);
            }
        }
        return out;
    }

    private double pace(StepMap.Step step, StepLand.Node next, Ask ask) {
        double x = next.x - step.to.x;
        double z = next.z - step.to.z;
        double far = Math.max(1.0e-9, Math.hypot(x, z));
        double known = 0.0;
        for (FastPlayer one : landed(step.to.part)) {
            known = Math.max(known, (one.motionX * x + one.motionZ * z) / far);
        }
        return Math.min(0.28, ask.part % 3 == 0 ? 0.28 * luck(100) / 100.0 : known + 0.02 * (1 + luck(3)));
    }

    private void swift(StepArrival from, StepMap.Step step, StepLand.Node next, Ask ask, double springs, long quick, List<StepArrival> landings) {
        double pace = pace(step, next, ask);
        if (StepLeaps.asks(step)) {
            landings.addAll(board.leaps.swift(from, step, next, pace, springs, quick));
        }
    }

    private void exact(Ask ask, StepSearch steps, double springs, List<StepArrival> landings) {
        boolean alone;
        synchronized (board) {
            alone = ask.tool.equals("exact") && !focuses.containsKey(ask.edge);
        }
        if (alone) {
            Focus focus = new Focus(steps.trial(ask.from, ask.step, springs));
            focus.trial.run(EXACT_NANOS << Math.min(MOST_FOCUS, ask.level), Integer.MAX_VALUE);
            rests(ask, focus, landings);
        } else if (exact(Arrays.<Object>asList(System.identityHashCode(ask.from), ask.step, springs), () -> steps.trial(ask.from, ask.step, springs), EXACT_NANOS << Math.min(MOST_FOCUS, ask.level), landings) && ask.tool.equals("exact")) {
            dies(ask, landings);
        }
    }

    private void focus(Ask ask, List<StepArrival> landings) {
        ask.focus.trial.run(EXACT_NANOS << Math.min(MOST_FOCUS, 2 * ++ask.focus.asked), Integer.MAX_VALUE);
        rests(ask, ask.focus, landings);
    }

    private void rests(Ask ask, Focus focus, List<StepArrival> landings) {
        landings.addAll(focus.trial.landings);
        focus.trial.landings.clear();
        if (System.getProperty("sizes") != null && focus.trial.size() > 20000) System.out.println("FSIZE " + focus.trial.size());
        if (focus.trial.exhausted()) {
            dies(ask, landings);
        } else if (focus.trial.paused() && focus.trial.size() < MOST_FOCUSED) {
            int most = board.room.rests();
            synchronized (board) {
                focuses.putIfAbsent(ask.edge, new SoftReference<Focus>(focus));
                keeps(focuses, most, one -> one.trial.size());
            }
        }
    }

    private void dies(Ask ask, List<StepArrival> landings) {
        if (landings.isEmpty() && !StepBounces.springs(ask.step.to)) {
            synchronized (board) {
                dead.add(Arrays.<Object>asList(System.identityHashCode(ask.from), ask.step));
            }
        }
    }

    private boolean exact(List<Object> key, Supplier<StepTrial> makes, long nanos, List<StepArrival> landings) {
        StepTrial trial;
        synchronized (board) {
            SoftReference<StepTrial> paused = rested.remove(key);
            trial = paused == null ? null : paused.get();
        }
        trial = trial == null ? makes.get() : trial;
        trial.run(nanos, Integer.MAX_VALUE);
        landings.addAll(trial.landings);
        trial.landings.clear();
        if (System.getProperty("sizes") != null && trial.size() > 20000) System.out.println("SIZE " + trial.size());
        if (trial.paused() && trial.size() < MOST_KEPT) {
            int most = board.room.rests();
            synchronized (board) {
                rested.put(key, new SoftReference<StepTrial>(trial));
                keeps(rested, most, StepTrial::size);
            }
        }
        return trial.exhausted();
    }

    private static <K, V> void keeps(Map<K, SoftReference<V>> paused, int most, ToIntFunction<V> size) {
        long nodes = 0L;
        for (SoftReference<V> one : paused.values()) {
            V kept = one.get();
            nodes += kept == null ? 0 : size.applyAsInt(kept);
        }
        for (Iterator<SoftReference<V>> oldest = paused.values().iterator(); paused.size() > most || nodes > HeapFloor.room(MOST_NODES) && paused.size() > 1; ) {
            V kept = oldest.next().get();
            nodes -= kept == null ? 0 : size.applyAsInt(kept);
            oldest.remove();
        }
    }

    private int luck(int most) {
        synchronized (luck) {
            return luck.nextInt(most);
        }
    }

    private boolean takes(StepArrival landing, StepMap.Step step, StepClings clings) {
        List<StepArrival> all = new ArrayList<StepArrival>();
        synchronized (board) {
            Set<StepArrival> known = Collections.newSetFromMap(new IdentityHashMap<StepArrival, Boolean>());
            known.addAll(board.arrivals());
            for (StepArrival at = landing; at.before != null && !known.contains(at); at = at.before) {
                all.add(at);
            }
        }
        Collections.reverse(all);
        boolean kept = false;
        for (StepArrival at : all) {
            at.further = true;
            kept = board.takes(at);
        }
        if (step.to.hangs()) {
            clings.search(landing);
        }
        return kept;
    }

    String books(java.util.function.IntPredicate route, int most) {
        StringBuilder out = new StringBuilder();
        synchronized (board) {
            double all = allNanos / 1e9;
            double on = 0, onMissed = 0, off = 0, offMissed = 0;
            for (Edge e : edges.values()) {
                boolean in = route.test(e.step.from.part) && route.test(e.step.to.part);
                if (in) on += e.nanos / 1e9; else off += e.nanos / 1e9;
                if (!e.landed && in) onMissed += e.nanos / 1e9;
                if (!e.landed && !in) offMissed += e.nanos / 1e9;
            }
            out.append(String.format("BOOKS all %.1f plans %d %.1f s web %.1f on route %.1f (missed %.1f) off %.1f (missed %.1f) edges %d landed %d%n", all, plans, planned, webNanos / 1e9, on, onMissed, off, offMissed, edges.values().stream().filter(e -> e.turns > 0).count(), edges.values().stream().filter(e -> e.landed).count()));
            tools.forEach((k, t) -> out.append(String.format("  %s %d/%d %.1fs", k, t.landed, t.asked, t.nanos / 1e9)));
            out.append("\n");
            edges.values().stream().sorted(Comparator.comparingLong(e -> -e.nanos)).limit(most).forEach(e -> out.append(String.format("   %.2f s turns %d landed %b %s %s %.1f %.1f %.1f > %s %.1f %.1f %.1f%n", e.nanos / 1e9, e.turns, e.landed, route.test(e.step.from.part) && route.test(e.step.to.part) ? "ON" : "off", e.step.from.kind, e.step.from.x, e.step.from.height, e.step.from.z, e.step.to.kind, e.step.to.x, e.step.to.height, e.step.to.z)));
        }
        return out.toString();
    }

    List<Map.Entry<Double, StepMap.Step>> line(StepLand.Node from) {
        List<Map.Entry<Double, StepMap.Step>> out = new ArrayList<Map.Entry<Double, StepMap.Step>>();
        StepSpread.Reach now = reach;
        double vy = StepLand.JUMP;
        double ticks = 0.0;
        StepMap.Step into = null;
        Set<List<Object>> seen = new HashSet<List<Object>>();
        for (StepLand.Node at = from; !at.aim && seen.add(Arrays.<Object>asList(at.id, StepBounces.springs(at) ? Math.round(vy / GRADE) : 0L)); at = into.to) {
            StepMap.Step best = next(at, vy, now, into);
            if (best == null) {
                return out;
            }
            ticks += best.cost(vy);
            into = best;
            vy = StepBounces.springs(best.to) ? bounce(best, vy) : StepLand.JUMP;
            out.add(new AbstractMap.SimpleEntry<Double, StepMap.Step>(ticks, best));
        }
        return out;
    }

    private StepMap.Step next(StepLand.Node at, double vy, StepSpread.Reach now, StepMap.Step into) {
        StepMap.Step best = null;
        double least = StepMap.NEVER;
        for (StepMap.Step step : board.steps.from(at)) {
            if (step.beside) {
                continue;
            }
            boolean weak = StepBounces.springs(at) && !bounces(step, vy);
            double had = weak ? step.weakest() : vy;
            double left = step.to.aim ? 0.0 : StepBounces.springs(step.to) ? now.beyond(Math.max(0, step.id()), had) : now.left(step.to);
            double all = step.cost(had) + (weak && into != null ? into.stronger() : 0.0) + priced.applyAsDouble(step) + left;
            if (all < least) {
                least = all;
                best = step;
            }
        }
        return best;
    }

    String top(int most) {
        StringBuilder out = new StringBuilder();
        synchronized (board) {
            List<Job> open = new ArrayList<Job>(jobs);
            open.removeIf(job -> job.edge.landed);
            open.sort(Comparator.comparingDouble(Job::score));
            if (System.getProperty("height") != null) {
                double high = Double.parseDouble(System.getProperty("height"));
                System.out.println("jobs " + jobs.size() + " open " + open.size() + " rank of first there " + open.indexOf(open.stream().filter(job -> job.edge.step.from.height == high).findFirst().orElse(null)));
                open.removeIf(job -> job.edge.step.from.height != high);
            }
            for (Job job : open.subList(0, Math.min(most, open.size()))) {
                StepMap.Step step = job.edge.step;
                out.append(String.format("      %s %.1f %.2f %.1f > %s %.1f %.2f %.1f  %d t doors %d blips %b pool %d turns %d %.2f s rest %.0f price %.0f%n", step.from.kind, step.from.x, step.from.height, step.from.z, step.to.kind, step.to.x, step.to.height, step.to.z, step.ticks, step.doors.size(), step.blips, pools.getOrDefault(step.from.part, Collections.<StepArrival>emptyList()).size(), job.edge.turns, job.edge.nanos / 1e9, job.rest, price(job.edge)));
            }
        }
        return out.toString();
    }
}
