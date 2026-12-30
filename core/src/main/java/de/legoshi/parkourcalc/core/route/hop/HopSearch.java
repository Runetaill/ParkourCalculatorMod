package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;

public final class HopSearch {

    private static final int TIGHT = 6;
    private static final int TWINS = 2;
    private static final int MOST_TWINS = 4;
    private static final int WIDE_TWINS = 12;
    private static final int WAITS = 2;
    private static final int DIVES = 4;
    private static final int ODDITY = 8;
    private static final int PLAIN = 2;
    private static final int PLAIN_FROM = 1000;
    private static final int TIE_DIVES = 16;
    private static final int MOST_DOUBT = 12;
    private static final int LONG = 6000;
    private static final int PARTS = 4;
    private static final int HARD = 800;
    private static final double EDGY = 4.0 / 3.0;
    private static final long RECENT = 4000;
    private static final int EARLY = 150;
    private static final int LATER = 4;
    private static final long WAIT_NANOS = 100_000L;
    private static final long IDLE_NANOS = 2_000_000L;

    private static final int LANDS_BLAME = 2;
    private static final int ENDS_BLAME = 6;
    private static final int CLICK_BLAME = 12;
    private static final long QUICK = 50;
    private static final long ENOUGH = 400;
    private static final int SOON = 3;
    private static final long JOIN_NANOS = 80_000_000L;
    private static final int ASKS = 2;
    private static final int LOOSE = 4;
    private static final int ANCHORS = 2;
    private static final double WEAKER = 0.02;
    private static final double SLOWER = 0.08;
    private static final int SPAN = 4;
    private static final int BURST = 8;
    private static final double SHARE = 2.0;
    private static final double PRIOR = 20.0;
    static final int MOST = 100;
    private static final long CROWDED = Math.min(300_000L, Runtime.getRuntime().maxMemory() / 8_000L);
    private static final int COUNTED = 64;
    private static final int STRIKES = 2;
    private static final double LINGERS = 16.0;
    private static final double HUNG = 16.0;
    private static final int STUCK = 2;
    private static final int ENTERS = 8;
    private static final int AGAIN = 2;
    private static final int MOST_ENDS = 16;
    private static final int AFRESH = 3;
    private static final int CLINGS = 30;

    private static final class Lane {
        private double weight;
        private final PriorityQueue<HopNode> open = new PriorityQueue<HopNode>(Comparator.comparingInt((HopNode node) -> node.score + node.late).thenComparingInt(node -> -node.tick));
        private int place;
        private double spent;
    }

    private final class Lanes {
        private final Map<List<Object>, Lane> all = new HashMap<List<Object>, Lane>();
        private final boolean bySince;
        private Lane lane;
        private int burst;

        private Lanes(boolean bySince) {
            this.bySince = bySince;
        }

        private void clear() {
            all.values().forEach(one -> one.open.clear());
            lane = null;
        }

        private Lane of(HopNode node) {
            int place = node.home.place();
            boolean hung = node.hung();
            nearest.merge(place, node.home.far, Math::min);
            Lane out = all.computeIfAbsent(Arrays.<Object>asList(place, hung, node.tick / SPAN, HopTimes.moved(node.times), bySince ? doors.since(node.times) : null), key -> new Lane());
            out.spent = out.spent == 0.0 ? PRIOR * Math.pow(SHARE, luck.nextGaussian()) : out.spent;
            out.weight = hung ? HUNG : 1.0;
            out.place = place;
            return out;
        }

        private HopNode fair() {
            while (true) {
                if (lane == null || burst-- <= 0 || lane.open.isEmpty()) {
                    int[] ranked = nearest.values().stream().mapToInt(far -> far).distinct().sorted().toArray();
                    lane = all.values().stream().filter(one -> !one.open.isEmpty())
                            .min(Comparator.comparingDouble(one -> one.weight * one.spent * Math.pow(SHARE, Arrays.binarySearch(ranked, nearest.get(one.place)) + (one.open.peek().score - least) / LINGERS))).orElse(null);
                    burst = BURST;
                }
                if (lane == null) {
                    return null;
                }
                HopNode node = lane.open.poll();
                if (!node.taken && node.score < limit && !node.isShut()) {
                    return node;
                }
            }
        }
    }

    public interface Found {
        boolean at(int[] keys, float[] yaws, FastPlayer end);
    }

    public interface Keys {
        boolean take(int[] keys, float[] yaws);
    }

    public interface Timed {
        boolean take(int[] keys, float[] yaws, Way way);
    }

    public final class Way {
        private final HopNode end;
        private int stuck;
        private long solves;

        private Way(HopNode end) {
            this.end = end;
        }

        public List<HopTimes.Click> clicks() {
            return doors.clicks(end);
        }

        public List<Integer> plan() {
            return doors.plan(end);
        }

        public void stuck(int tick) {
            stuck = Math.max(stuck, Math.min(tick, end.tick));
        }

        private boolean still(HopNode land, HopNode.Anchor by) {
            HopPath path = new HopPath(start, goal, () -> stopped.getAsBoolean());
            path.cap = QUICK;
            boolean out = by.keys.length >= land.tick || path.joins(land, by.keys.length, land.tick, by, new FastPlayer[0], true, (k, y, to) -> { });
            solves += path.solves;
            return out || stopped.getAsBoolean();
        }

        public void joins(int tick, FastPlayer from, FastPlayer[] old, int[] keys, float[] yaws, long most, Keys taken) {
            boolean[] done = {false};
            int last = Math.min(end.tick - tick, old.length - 1);
            for (int next = SOON, at = keys.length; at < last && !done[0] && !stopped.getAsBoolean() && System.nanoTime() < most; next += next / 2) {
                at = Math.min(keys.length + next, last);
                long until = Math.min(most, System.nanoTime() + JOIN_NANOS);
                HopPath path = new HopPath(from, goal, () -> stopped.getAsBoolean() || System.nanoTime() > until);
                FastPlayer[] rejoined = at < last ? new FastPlayer[]{old[at], old[at - 1]} : new FastPlayer[0];
                path.joins(end, tick + keys.length, tick + at, new HopNode.Anchor(from, keys, yaws), rejoined, (k, y, to) -> done[0] |= taken.take(k, y));
                solves += path.solves;
            }
        }
    }

    public static final class Seen {
        public final double[][] places;
        public final List<HopTimes.Click> clicks;

        private Seen(double[][] places, List<HopTimes.Click> clicks) {
            this.places = places;
            this.clicks = clicks;
        }
    }

    interface Closer {
        double at(HopNode end, double miss, double[][][] spots, double[] weight);
    }

    private final HopTimes doors;
    private FastPlayer[] way;
    private int[] losses;
    private HopTail tail;
    private HopSides before;
    private int joint;
    private int free;
    private int aim;
    private boolean same;
    private volatile double slack;
    private Closer closer;
    private HopRest rest;
    private HopRest.Taken rejoins;
    private Timed timed;
    private final FastWorld[] worlds;
    private final Map<FastWorld, HopScene> scenes = new IdentityHashMap<FastWorld, HopScene>();
    private final HopTree tree;
    private final HopScenes known;
    private final FastPlayer start;
    private final HopGoal goal;
    private final HopGuide rough;
    private final HopGuide strict;
    private volatile HopGuide guide;
    private volatile HopGuide order;
    private HopLeap.Effort effort;
    private Hand first;
    private volatile IntSupplier hands;
    private Found found;
    private volatile BooleanSupplier stopped;
    private volatile RouteEngine.Tries tries = RouteEngine.Tries.NONE;
    private volatile LongAdder tried;
    private volatile HopNode nearestTried;
    private final Map<Integer, double[]> stood = new ConcurrentHashMap<Integer, double[]>();
    private volatile boolean over;
    private volatile boolean spent;
    private boolean sharpens;
    private int due;
    private long began;
    private long searched;
    private int least;
    private boolean empty;
    private volatile boolean wide;
    private long widened;
    private final PriorityQueue<HopNode> finished = new PriorityQueue<HopNode>(Comparator.comparingInt(HopNode::rank));
    private long worked;
    private long finishing;
    private final Set<HopNode> busy = new HashSet<HopNode>();
    @SuppressWarnings("unchecked")
    private final PriorityQueue<HopNode>[] near = new PriorityQueue[MOST + 1];
    private final List<Lanes> lanes = new ArrayList<Lanes>();
    private final Map<Integer, Integer> nearest = new HashMap<Integer, Integer>();
    private int most;
    private int level;
    private int turn;
    private final boolean whole;
    private boolean learning;
    private final Map<Object, List<HopNode>> states = new HashMap<Object, List<HopNode>>();
    private final List<HopNode> twins = new ArrayList<HopNode>();
    private HopTrail trail;
    private HopQueue open;
    private HopQueue learned;
    private HopQueue plain;
    private volatile int limit = MOST;
    private volatile int longest = MOST;
    private int ties;
    private int rounds;
    private final List<HopNode> proven = new ArrayList<HopNode>();
    private final Map<List<Object>, Integer> strikes = new HashMap<List<Object>, Integer>();
    private final Map<List<Integer>, Integer> placed = new HashMap<List<Integer>, Integer>();
    private final Set<List<Integer>> placing = new HashSet<List<Integer>>();
    private final Random luck = new Random(0L);
    private final HopCrowd.Member crowd = HopCrowd.member();
    private volatile int size;
    public long grown;
    public long checked;
    public long closed;
    public long ends;

    public HopSearch(FastWorld[] worlds, FastPlayer start, HopGoal goal, BooleanSupplier stopped, Found found) {
        this(new HopScenes(), true, worlds, start, goal);
        this.stopped = stopped;
        this.found = found;
    }

    public HopSearch(HopScenes known, boolean whole, FastWorld[] worlds, FastPlayer start, HopGoal goal, BooleanSupplier stopped, Found found) {
        this(known, whole, worlds, start, goal, MOST, null, stopped, found);
    }

    HopSearch(HopScenes known, boolean whole, FastWorld[] worlds, FastPlayer start, HopGoal goal, int within, double[] reach, BooleanSupplier stopped, Found found) {
        this(known, whole, null, worlds, start, goal, within > 0 ? Math.min(MOST, within) : MOST, reach);
        this.stopped = stopped;
        this.found = found;
    }

    public HopSearch(FastWorld[] worlds, FastPlayer start, HopGoal goal) {
        this(new HopScenes(), true, worlds, start, goal);
    }

    public HopSearch(HopScenes known, HopTimes doors, FastPlayer start, HopGoal goal, Timed timed) {
        this(known, false, doors, doors.worlds, start, goal, MOST, null);
        this.timed = timed;
    }

    private HopSearch(HopScenes known, boolean whole, FastWorld[] worlds, FastPlayer start, HopGoal goal) {
        this(known, whole, null, worlds, start, goal, MOST, null);
    }

    private HopSearch(HopScenes known, boolean whole, HopTimes doors, FastWorld[] worlds, FastPlayer start, HopGoal goal, int within, double[] reach) {
        this.whole = whole;
        this.doors = doors;
        lanes.add(new Lanes(false));
        if (doors != null && doors.bySince) {
            lanes.add(new Lanes(true));
        }
        this.worlds = doors == null ? ModelReplay.until(worlds, within) : worlds;
        this.known = known;
        this.start = start;
        this.goal = goal;
        this.tree = new HopTree(goal, start);
        HopGuide best = null;
        int width = 1;
        for (int times = 1; times <= (doors == null || doors.isFar() ? known.widest : 1) && (best == null || best.aims() && best.left(tree.root(scene(0))) >= HopGuide.NEVER); times *= 2) {
            scenes.clear();
            best = known.guide(this.worlds, start, goal, scenes, times, HopRunup.PAST, within, reach);
            width = times;
        }
        this.rough = best;
        this.strict = known.guide(this.worlds, start, goal, scenes, width, 0.0, within, reach);
        this.wide = doors == null && (!whole || isEdgy());
        this.guide = wide ? rough : strict;
        this.order = strict;
        if (doors != null) {
            doors.scenes = scenes;
            doors.origin = start;
            waits(width, within, reach);
        }
        this.learning = doors != null;
        this.due = learning ? Integer.MAX_VALUE : EARLY;
        begin();
    }

    private boolean holds(HopScene scene) {
        return scene.pads.stream().anyMatch(pad -> goal.level(pad.height) && Arrays.stream(pad.rects()).anyMatch(rect -> rect[0] <= goal.box[1] && rect[1] >= goal.box[0] && rect[2] <= goal.box[3] && rect[3] >= goal.box[2]));
    }

    private void waits(int width, int within, double[] reach) {
        for (int i = 0; i < doors.start.length; i++) {
            int bit = 1 << i;
            FastWorld[] shut = IntStream.range(0, worlds.length).filter(mask -> (mask & bit) == 0).mapToObj(mask -> worlds[mask]).toArray(FastWorld[]::new);
            boolean holds = IntStream.range(0, worlds.length).filter(mask -> (mask & bit) != 0).mapToObj(mask -> scenes.get(worlds[mask])).anyMatch(this::holds);
            if (doors.ticks(i) > 0 && !holds) {
                HopGuide still = known.guide(shut, start, goal, scenes, width, 0.0, within, reach);
                doors.waitsFor(i, still.left(tree.root(scenes.get(worlds[0]))) >= HopGuide.NEVER);
                return;
            }
        }
    }

    void before(HopTail tail, int free, int joint, boolean same, int sooner, double slack, Closer closer) {
        this.tail = tail;
        this.free = free;
        this.joint = joint;
        this.same = same;
        this.slack = slack;
        this.closer = closer;
        aim = joint - sooner;
        limit = aim + 1;
        begin();
    }

    void follows(HopRest rest, HopRest.Taken rejoins) {
        this.rest = rest;
        this.rejoins = rejoins;
    }

    void tells(RouteEngine.Tries tries) {
        this.tries = tries;
    }

    public void counts(LongAdder tried) {
        this.tried = tried;
    }

    public Seen seen() {
        HopNode node = nearestTried;
        nearestTried = null;
        double[][] places = node == null ? null : HopPath.looking(start, goal, node).get();
        return places == null ? null : new Seen(places, doors == null ? Collections.<HopTimes.Click>emptyList() : doors.clicks(node));
    }

    public Collection<double[]> stood() {
        return stood.values();
    }

    private void stands(HopNode node) {
        if (tried != null && node.pad != null && !stood.containsKey(node.pad.id) && !doors.clicks(node).isEmpty()) {
            double[] r = HopRects.hull(node.pad.rects());
            stood.put(node.pad.id, new double[]{r[0], r[1], r[2], r[3], node.y});
        }
    }

    synchronized void knows(FastPlayer[] way) {
        this.way = way;
        learns();
    }

    private void learns() {
        if (way == null) {
            return;
        }
        HopScene scene = scene(0);
        int[] real = new int[way.length];
        Arrays.fill(real, HopGuide.NEVER);
        HopNode node = null;
        for (int tick = 0; tick < way.length; tick++) {
            int left = way.length - 1 - tick;
            HopNode seen = new HopTree(goal, way[tick]).root(scene);
            seen.scene = scene;
            node = seen.after(node);
            real[Math.min(left, guide.left(node))] = left;
        }
        losses = new int[way.length];
        for (int far = 1; far < real.length; far++) {
            losses[far] = Math.max(losses[far - 1], real[far] == HopGuide.NEVER ? 0 : real[far] - far);
        }
    }

    private void begin(HopLeap.Effort next) {
        long now = System.nanoTime();
        long until = whole ? Long.MAX_VALUE : now + searched + now - began;
        boolean orders = !whole && next == HopLeap.Effort.QUICK;
        HopGuide sharp = (orders || !wide ? strict : rough).exact(scenes.values(), start, tree.root(scene(0)), next, limit, () -> stopped.getAsBoolean() || System.nanoTime() > until);
        synchronized (this) {
            effort = next;
            due = System.nanoTime() > until ? due * LATER : Integer.MAX_VALUE;
            learning = whole && next == HopLeap.Effort.QUICK && limit == longest;
            order = orders ? sharp : order;
            guide = orders ? new HopGuide(rough) : sharp;
            sharpens = false;
            begin();
        }
    }

    private void begin() {
        trail = new HopTrail();
        open = new HopQueue(node -> node.rank());
        learned = new HopQueue(node -> node.rank() + trail.late(node));
        plain = new HopQueue(node -> node.rank() + ODDITY * node.odd);
        states.clear();
        twins.clear();
        size = 0;
        finished.clear();
        lanes.forEach(Lanes::clear);
        nearest.clear();
        strikes.clear();
        proven.clear();
        Arrays.fill(near, null);
        HopNode root = tail == null ? tree.root(scene(0)) : tail.root(scene(0), start, free);
        before = root == null || tail == null ? null : root.sides;
        if (root == null) {
            return;
        }
        root.times = doors == null ? null : doors.start;
        root.far = root.ends ? 0 : guide.left(root);
        learns();
        least = root.far;
        put(root);
    }

    private HopScene scene(int tick) {
        return scenes.get(worlds[doors == null ? Math.min(tick, worlds.length - 1) : HopTimes.moved(doors.start)]);
    }

    public boolean isOff() {
        HopNode root = tree.root(scene(0));
        return root != null && strict.aims() && strict.left(root) >= HopGuide.NEVER;
    }

    boolean isCrowded() {
        return crowd.isTooLarge(size);
    }

    public int size() {
        return size;
    }

    public int shorterThan() {
        return limit;
    }

    public synchronized void shorterThan(int ticks) {
        limit = Math.min(limit, ticks);
    }

    public synchronized void within(int ticks) {
        longest = Math.min(longest, ticks);
        shorterThan(ticks);
    }

    synchronized void takesTies(int most) {
        ties = most;
    }

    private int mostTwins() {
        return wide ? WIDE_TWINS : MOST_TWINS;
    }

    private int bar() {
        return ties > 0 && limit < MOST ? limit + 1 : limit;
    }

    public synchronized int firstPossibleTick() {
        return possible(open.first());
    }

    public synchronized int provenTicks() {
        return possible(open.least());
    }

    private int possible(int waiting) {
        return Math.min(limit, sharpens ? least : Stream.concat(busy.stream(), finished.stream()).mapToInt(node -> node.score).reduce(waiting, Math::min));
    }

    private void put(HopNode node) {
        int sum = node.tick + node.far;
        if (node.before != null && !node.ends) {
            sum = Math.max(sum, node.before.score);
        }
        if (tail != null && sum < bar()) {
            sum = Math.max(sum, Math.min(aim, limit - 1));
        }
        if (sum >= bar()) {
            return;
        }
        node.score = sum;
        node.home = node.home();
        node.loss = losses == null || node.ends ? 0 : losses[Math.max(0, Math.min(losses.length - 1, sum - node.tick))];
        int same = node.ends ? 0 : same(node);
        if (same >= mostTwins()) {
            if (wide) {
                twins.add(node);
                size++;
            }
            return;
        }
        node.late += doors != null && node.caught ? STUCK : node.caught && node.before != null && !node.before.caught ? ENTERS : 0;
        node.late += same >= TWINS ? (same - TWINS + 1) * WAITS : 0;
        line(node);
    }

    private void line(HopNode node) {
        empty = false;
        size++;
        open.push(node);
        if (wide) {
            plain.push(node);
        }
        if (learning) {
            learned.push(node);
        }
        if (doors != null) {
            lanes.forEach(all -> all.of(node).open.add(node));
            return;
        }
        int at = Math.min(MOST, node.far + node.doubt);
        if (near[at] == null) {
            near[at] = new PriorityQueue<HopNode>(Comparator.comparingInt((HopNode other) -> other.rank()).thenComparingInt(other -> -other.tick));
        }
        near[at].add(node);
        most = Math.max(most, at);
    }

    private int same(HopNode node) {
        List<HopNode> known = states.computeIfAbsent(node.state(), key -> new ArrayList<HopNode>());
        boolean loose = doors != null || scenes.size() > 1 || node.before != null && !node.before.scene.water.pools.isEmpty();
        int most = mostTwins();
        int same = 0;
        for (int i = 0, size = known.size(); i < size && same < most; i++) {
            HopNode twin = known.get(i);
            same += twin.home.tick <= node.home.tick && (loose ? node.shade.spans(twin.shade) : node.shade.inside(twin.shade)) && (doors == null || doors.covers(twin.times, node.times)) && !twin.isShut() ? 1 : 0;
        }
        if (same < most) {
            known.add(node);
        }
        return same;
    }

    private HopNode next() {
        boolean owes = checked >= HARD && 2 * finishing > worked;
        HopNode first = owes ? null : rested();
        for (HopNode node = first == null ? queued() : null; node != null; node = queued()) {
            if (!node.rests && !(node.ends && owes)) {
                return node;
            }
            if (!node.rests) {
                node.rests = true;
                finished.add(node);
            }
        }
        return first == null ? rested() : first;
    }

    private HopNode rested() {
        HopNode node = finished.poll();
        while (node != null && node.score >= bar()) {
            node = finished.poll();
        }
        if (node != null) {
            node.rests = false;
        }
        return node;
    }

    private HopNode queued() {
        turn++;
        HopNode node = doors != null && turn % 4 != 0 ? lanes.get(turn / BURST % lanes.size()).fair() : turn % DIVES == 1 ? dive(turn % TIE_DIVES == 1 ? bar() : limit) : null;
        if (node == null && wide && turn > PLAIN_FROM && turn % DIVES >= DIVES - PLAIN) {
            node = plain.poll(bar());
        }
        if (node == null && learning) {
            node = learned.poll(bar());
        }
        return node == null ? open.poll(bar()) : node;
    }

    private static boolean lands(HopNode node) {
        return node.ground && node.place() == node.home.place() && (node.home == node || !node.before.ground);
    }

    private List<HopNode> anchored(HopNode node) {
        return states.computeIfAbsent(Arrays.<Object>asList(node.home.place(), HopTimes.moved(node.times)), key -> new ArrayList<HopNode>());
    }

    private boolean outdone(HopNode node) {
        List<HopNode> known = anchored(node);
        return node.anchor != null && known.stream().anyMatch(other -> other.tick == node.tick && !other.isShut() && other.anchor.isLike(node.anchor) && doors.covers(other.times, node.times))
                || known.stream().filter(other -> !other.isShut() && other.tick <= node.tick && other.vy > node.vy - WEAKER && node.shade.slowerThan(other.shade, SLOWER) && doors.covers(other.times, node.times)).count() >= ANCHORS + rounds;
    }

    private static void blames(HopNode node, int by) {
        node.before.home.tight += by;
    }

    private HopNode dive(int bar) {
        for (int tries = 0; tries <= most; tries++) {
            level = level <= 0 ? most : level - 1;
            while (near[level] != null && !near[level].isEmpty()) {
                HopNode node = near[level].poll();
                if (!node.taken && node.score < bar && !node.isShut()) {
                    return node;
                }
            }
        }
        return null;
    }

    public boolean run(BooleanSupplier stopped, IntSupplier hands, int most, Function<Runnable, Thread> crew, Keys taken) {
        found = (keys, yaws, end) -> taken.take(keys, yaws);
        return run(stopped, hands, most, crew);
    }

    public boolean run(BooleanSupplier stopped, IntSupplier hands, int most, Function<Runnable, Thread> crew) {
        List<Thread> others = new ArrayList<Thread>();
        begin(stopped);
        began = System.nanoTime();
        this.known.times(doors == null ? 0 : 1);
        crowd.runs(true);
        this.hands = hands;
        first = first == null ? new Hand(() -> doors == null || this.hands.getAsInt() > 0) : first;
        for (int i = 1; i < most; i++) {
            int before = i;
            others.add(crew.apply(new Hand(() -> hands.getAsInt() > before)));
        }
        try {
            first.run();
        } finally {
            over = true;
            others.forEach(HopSearch::join);
            this.known.times(doors == null ? 0 : -1);
            crowd.runs(false);
            searched += System.nanoTime() - began;
        }
        return spent;
    }

    public boolean run(BooleanSupplier stopped, Keys taken) {
        return run(stopped, () -> 1, 1, null, taken);
    }

    public boolean run(BooleanSupplier stopped) {
        return run(stopped, () -> 1, 1, null);
    }

    private void begin(BooleanSupplier ends) {
        Thread main = Thread.currentThread();
        over = false;
        stopped = () -> over || Thread.currentThread() == main && ends.getAsBoolean();
    }

    private static void join(Thread thread) {
        try {
            thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean isEdgy() {
        HopNode root = tree.root(scene(0));
        return root != null && EDGY * rough.left(root) <= strict.left(root);
    }

    private synchronized HopLeap.Effort due() {
        HopLeap.Effort next = null;
        if (!sharpens && !whole && checked >= due) {
            next = HopLeap.Effort.QUICK;
        } else if (!sharpens && whole && effort == null && checked - widened >= HARD && limit == longest) {
            next = HopLeap.Effort.QUICK;
        } else if (!sharpens && whole && effort != HopLeap.Effort.SURE && checked - widened >= HARD && (limit < longest || empty && busy.isEmpty() || checked - widened >= LONG)) {
            next = HopLeap.Effort.SURE;
        }
        sharpens |= next != null;
        return next;
    }

    private synchronized HopNode take() {
        for (HopNode node = next(); node != null; node = next()) {
            if (node.isShut()) {
                continue;
            }
            int held = node.tight();
            if (held > node.held) {
                node.late += held - node.held;
                node.held = held;
                line(node);
                continue;
            }
            node.taken = true;
            busy.add(node);
            return node;
        }
        empty = true;
        if (busy.isEmpty() && !sharpens && (!whole || effort != HopLeap.Effort.QUICK)) {
            if (!twins.isEmpty()) {
                size -= twins.size();
                twins.forEach(this::line);
                twins.clear();
                return take();
            }
            if (!wide) {
                wide = true;
                widened = checked;
                effort = null;
                guide = rough;
                begin();
                return take();
            }
            spent = true;
            over = true;
        }
        return null;
    }

    private synchronized void again(HopNode node) {
        node.taken = false;
        line(node);
    }

    private synchronized void put(HopNode node, List<HopNode> next, HopNode rest, HopGuide by) {
        if (by != guide) {
            return;
        }
        if (learning && node.later == null) {
            trail.reached(node);
            trail.tried(node);
        }
        grown++;
        next.forEach(this::put);
        if (rest != null) {
            line(rest);
        }
        if (doors != null) {
            node.shade.rests();
            next.forEach(child -> child.shade.rests());
        }
        if (doors != null && (size > this.known.room(CROWDED) || grown % COUNTED == 0 && isCrowded())) {
            List<HopNode> kept = proven.stream().filter(one -> rounds % AFRESH != AFRESH - 1 && !one.isShut()).collect(Collectors.toList());
            Map<List<Object>, Integer> known = new HashMap<List<Object>, Integer>(strikes);
            doors.forgives();
            begin();
            rounds++;
            strikes.putAll(known);
            proven.addAll(kept);
            for (HopNode one : kept) {
                one.late += AGAIN;
                anchored(one).add(one);
                line(one);
            }
            isCrowded();
        }
    }

    private boolean takes(HopNode node, int[] keys, float[] yaws) {
        Way way = new Way(node);
        boolean out = timed.take(keys, yaws, way);
        boolean vain = !out && !stopped.getAsBoolean() && doors.learns(node, way.stuck, keys, yaws, way::still);
        synchronized (this) {
            lanes.forEach(all -> all.of(node).spent += way.solves);
            if (!out && !vain) {
                node.line()[way.stuck].home.tight += ENDS_BLAME;
                strikes(node, way.stuck);
                doors.blames(node, way.stuck, CLICK_BLAME);
                placed.merge(doors.plan(node), 1, Integer::sum);
            }
        }
        return out;
    }

    private synchronized boolean begins(HopNode node, List<Integer> plan) {
        int due = ENDS_BLAME * placed.getOrDefault(plan, 0);
        if (node.asked >= due && placing.add(plan)) {
            return true;
        }
        node.late += Math.max(1, due - node.asked);
        node.asked = Math.max(due, node.asked);
        again(node);
        return false;
    }

    private void strikes(HopNode node, int stuck) {
        for (HopTimes.Click click : doors.clicks(node)) {
            if (click.last >= stuck) {
                HopNode from = anchor(node, click.last);
                HopNode to = node;
                for (HopNode at = node; at != from; at = at.before) {
                    to = at.anchor != null ? at : to;
                }
                to.shut |= strikes.merge(Arrays.<Object>asList(click.which, click.first, click.last, from, to), 1, Integer::sum) >= STRIKES;
                return;
            }
        }
    }

    private static HopNode anchor(HopNode node, int tick) {
        HopNode at = node;
        while (at != null && (at.tick > tick || at.anchor == null)) {
            at = at.before;
        }
        return at;
    }

    private boolean lands(HopNode node, int[] keys, float[] yaws, FastPlayer end) {
        boolean tie = ties > 0 && keys.length == limit;
        if (keys.length >= limit && !tie || !(timed == null ? found.at(keys, yaws, end) : takes(node, keys, yaws)) && !tie) {
            return false;
        }
        synchronized (this) {
            ties -= tie ? 1 : 0;
            shorterThan(keys.length);
            learning = false;
        }
        return true;
    }

    private final class Hand implements Runnable {

        private final HopPath path = new HopPath(tail == null ? start : tail.start, goal, () -> stopped.getAsBoolean());
        private final HopPath ahead = tail == null ? null : new HopPath(tail.start, tail.goal, () -> stopped.getAsBoolean());
        private final BooleanSupplier wanted;
        private HopGuide known;
        private HopGuide mine;
        private HopGuide orders;

        private Hand(BooleanSupplier wanted) {
            this.wanted = wanted;
        }

        @Override
        public void run() {
            while (!stopped.getAsBoolean()) {
                boolean works = wanted.getAsBoolean();
                HopLeap.Effort next = works ? due() : null;
                HopNode node = works && next == null ? take() : null;
                if (next != null) {
                    begin(next);
                } else if (node == null) {
                    LockSupport.parkNanos(works ? WAIT_NANOS : IDLE_NANOS);
                } else {
                    long before = path.solves;
                    try {
                        visit(node);
                    } finally {
                        synchronized (HopSearch.this) {
                            worked += path.solves - before;
                            if (doors != null) {
                                lanes.forEach(all -> all.of(node).spent += 3 + path.solves - before);
                            }
                            finishing += node.ends ? path.solves - before : 0;
                            if (worked > RECENT) {
                                worked /= 2;
                                finishing /= 2;
                            }
                            busy.remove(node);
                        }
                    }
                }
            }
        }

        private void visit(HopNode node) {
            if (doors != null && doors.isVain(node)) {
                synchronized (HopSearch.this) {
                    node.shut = true;
                }
                return;
            }
            if (node.ends && doors != null) {
                List<Integer> plan = doors.plan(node);
                if (begins(node, plan)) {
                    try {
                        ends(node);
                    } finally {
                        synchronized (HopSearch.this) {
                            placing.remove(plan);
                        }
                    }
                }
                return;
            }
            if (node.ends) {
                ends(node);
                return;
            }
            if (node.fresh) {
                synchronized (HopSearch.this) {
                    if (doors != null && lands(node) && outdone(node)) {
                        node.shut = true;
                        return;
                    }
                }
                if (tail != null) {
                    path.eases(slack);
                    path.rough = true;
                    path.base = before;
                }
                boolean opens = path.opens(node, null);
                boolean exact = opens && doors != null && lands(node);
                if (exact) {
                    HopNode[] sure = {null};
                    path.cap = QUICK << 2 * node.asked;
                    path.anchors = true;
                    node.vague = false;
                    opens = path.opens(node, true, (keys, yaws, end) -> sure[0] = proven(node, keys, yaws, end));
                    path.anchors = false;
                    path.cap = Long.MAX_VALUE;
                    if (opens) {
                        synchronized (HopSearch.this) {
                            checked++;
                            node.fresh = node.vague && node.asked < ASKS;
                            node.asked++;
                            node.vague = false;
                            node.late += sure[0] == null ? TIGHT : LOOSE;
                            if (sure[0] == null) {
                                blames(node, LANDS_BLAME);
                            }
                            if (sure[0] != null && !outdone(sure[0])) {
                                anchored(node).add(sure[0]);
                                proven.add(sure[0]);
                                line(sure[0]);
                                stands(node);
                            }
                            again(node);
                        }
                        return;
                    }
                }
                if (!opens && stopped.getAsBoolean()) {
                    again(node);
                    return;
                }
                HopNode culprit = opens ? null : culprit(node, exact);
                synchronized (HopSearch.this) {
                    checked++;
                    closed += opens ? 0 : 1;
                    node.shut |= !opens;
                    if (!opens) {
                        culprit.shut |= !stopped.getAsBoolean();
                        return;
                    }
                }
            }
            if (node.later == null) {
                tells(node);
            }
            HopGuide by = guide;
            if (by != known) {
                known = by;
                mine = new HopGuide(by);
                orders = by == order || whole ? mine : new HopGuide(order);
            }
            List<HopNode> next = new ArrayList<HopNode>();
            HopNode rest = null;
            if (node.later != null) {
                brood(false, next).grow(node);
            } else if (doors == null) {
                HopBrood brood = brood(true, next);
                tree.grow(node, scene(node.tick), brood);
                rest = brood.rest(node);
            } else {
                doors.grow(node, (as, scene) -> tree.grow(as, scene, brood(false, next)));
            }
            put(node, next, rest, by);
        }

        private HopNode proven(HopNode node, int[] keys, float[] yaws, FastPlayer end) {
            HopNode out = node.copy(new HopShade(end.posX, end.posZ, end.motionX, end.motionZ));
            out.anchor = new HopNode.Anchor(end.copy(), keys, yaws);
            out.home = out;
            out.far = node.far;
            out.score = node.score;
            out.sides = path.kept();
            out.fresh = false;
            return out;
        }

        private HopBrood brood(boolean defers, List<HopNode> next) {
            return new HopBrood(defers, to -> {
                if (same && !tail.touches(to, free, joint)) {
                    return;
                }
                int most = Math.max(0, bar() - to.tick);
                to.far = to.ends ? 0 : mine.left(to, most);
                to.doubt = to.ends || orders == mine || to.far >= most ? 0 : Math.max(0, Math.min(MOST_DOUBT, orders.left(to) - to.far));
                next.add(to);
            });
        }

        private void tells(HopNode node) {
            LongAdder count = tried;
            if (count != null) {
                count.increment();
                HopNode best = nearestTried;
                nearestTried = best == null || node.far <= best.far ? node : best;
            }
            double least = tries.least();
            if (least <= 0.0) {
                return;
            }
            double[] box = node.shade.box();
            double[] aim = tries.aim();
            double far = tries.left(Math.max(box[0], Math.min(box[1], aim[0])), node.y, Math.max(box[2], Math.min(box[3], aim[1])));
            if (far < least) {
                tries.near(far, HopPath.looking(tail == null ? start : tail.start, goal, node));
            }
        }

        private void joins(HopNode node) {
            HopNode full = tail.after(node, joint);
            double least = slack;
            long mark = full == null ? 0L : HopTail.mark(full);
            if (full == null || tail.misses(mark, least)) {
                return;
            }
            ahead.eases(least);
            ahead.base = tail.around(free, joint, node.tick);
            if (!ahead.opens(full, null) || ahead.margin < -least) {
                if (!stopped.getAsBoolean()) {
                    tail.missed(mark, least);
                }
                return;
            }
            synchronized (HopSearch.this) {
                ends++;
                if (-ahead.margin < slack) {
                    slack = closer.at(full, -ahead.margin, ahead.spots(), ahead.weight());
                }
            }
        }

        private void ends(HopNode node) {
            if (tail != null) {
                joins(node);
                return;
            }
            boolean[] landed = {false};
            boolean owed = node.owed && rest != null;
            boolean passes = owed || path.opens(node, null);
            HopNode tight = !owed && passes && whole ? stiff(node) : null;
            path.cap = doors == null ? Long.MAX_VALUE : ENOUGH;
            boolean[] refused = {owed};
            boolean opens = owed || passes && (tight != null || path.opens(node, (keys, yaws, end) -> {
                node.sides = path.kept();
                landed[0] |= lands(node, keys, yaws, end);
                refused[0] = !landed[0];
            }));
            path.cap = Long.MAX_VALUE;
            if (refused[0] && rest != null && node.tick < limit && rest.joins(node, start, stopped, rejoins)) {
                landed[0] = true;
                shorterThan(node.tick);
            }
            if (refused[0] && rest != null && !landed[0] && stopped.getAsBoolean()) {
                node.owed = true;
                again(node);
                return;
            }
            if (opens && !landed[0] && goal.climbs && !goal.swims && node.holds) {
                landed[0] = clings(node);
            }
            tight = doors == null && tight == null && passes && !landed[0] && node.tick < limit && !stopped.getAsBoolean() ? culprit(node, true) : tight;
            if (!opens && stopped.getAsBoolean()) {
                again(node);
                return;
            }
            HopNode culprit = opens ? null : culprit(node, false);
            synchronized (HopSearch.this) {
                ends++;
                if (doors != null && !landed[0]) {
                    blames(node, ENDS_BLAME);
                    HopNode root = node.root();
                    if (root != null && strikes.merge(Collections.<Object>singletonList(root), 1, Integer::sum) >= MOST_ENDS) {
                        root.shut = true;
                    }
                } else if (tight != null) {
                    tight.tight += TIGHT;
                }
                if (culprit != null) {
                    culprit.shut |= !stopped.getAsBoolean();
                }
            }
        }

        private boolean clings(HopNode caught) {
            boolean[] landed = {false};
            HopNode[] hangs = {caught};
            for (int i = 0; i < CLINGS && hangs[0] != null && hangs[0].tick + 1 < limit && !landed[0] && !stopped.getAsBoolean(); i++) {
                HopNode from = hangs[0];
                hangs[0] = null;
                List<HopNode> touches = new ArrayList<HopNode>();
                tree.grow(from, scene(from.tick), to -> {
                    hangs[0] = to.kind == HopNode.Kind.HANG && !to.ends ? to : hangs[0];
                    if (to.kind == HopNode.Kind.CLIMB && to.ends) {
                        touches.add(to);
                    }
                });
                for (HopNode touch : touches) {
                    if (!landed[0]) {
                        path.opens(touch, (keys, yaws, end) -> landed[0] |= lands(touch, keys, yaws, end));
                    }
                }
                hangs[0] = hangs[0] != null && path.opens(hangs[0], null) ? hangs[0] : null;
            }
            return landed[0];
        }

        private HopNode stiff(HopNode node) {
            for (HopNode at = node.before; at != null; at = at.before) {
                if (at.tight > 0) {
                    return at;
                }
            }
            HopNode[] line = node.line();
            for (int part = 1; part < PARTS; part++) {
                HopNode at = line[node.tick * part / PARTS];
                if (path.isBlamed(at, true) && !stopped.getAsBoolean()) {
                    return culprit(at, true);
                }
            }
            return null;
        }

        private HopNode culprit(HopNode node, boolean exact) {
            HopNode[] line = node.line();
            int last = node.tick;
            int fine = last - 1;
            while (fine > 0 && (exact || line[fine].sides == null && !line[fine].vague)) {
                fine--;
            }
            while (last - fine > 1) {
                int middle = (fine + last) / 2;
                if (!path.isBlamed(line[middle], exact)) {
                    fine = middle;
                } else {
                    last = middle;
                }
            }
            return line[last];
        }
    }
}
