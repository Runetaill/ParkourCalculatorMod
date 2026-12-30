package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BinaryOperator;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepRoad {

    private static final long TELLS = 5_000_000_000L;
    private static final int MOST_LEADS = 24;
    private static final int MOST_BACK = 2;
    private static final int MOST_AGAINS = 3;
    private static final int CHAINED = 1;
    private static final int MOST_IN_LINE = 2;
    private static final double IN_LINE = 0.7;
    private static final int MOST_BOUNCES = 4;
    private static final int MOST_BEHIND = 8;
    private static final double RUN_UP = 6.0;
    private static final double STEPS_AROUND = 3.0;
    private static final int MOST_UNBROKEN = 4;
    private static final double STRETCH = 150.0;
    private static final double AHEAD = 25.0;
    private static final double FAILED = 60.0;
    private static final double NO = 3000.0;
    private static final double MOST = 20000.0;
    private static final double UNKNOWN = 600.0;
    private static final double LEAST_RISK = 4.0;
    private static final double CHEERED = 0.3;
    private static final int UNSURE = 8;
    private static final double MAYBE = 100.0;
    private static final double LIKE_MISSED = 500.0;
    private static final double BY_TAKEOFF = 150.0;
    private static final double NEAR_BY = 1.6;
    private static final double LOWEST_RUNG = 4.0;
    private static final double WARY = 3000.0;
    private static final int FEW = 3;
    private static final long ASKS = 4_000_000_000L;
    private static final long ASKED = 5L;
    private static final double DEAR = 40.0;
    private static final double TRIED = 40.0;
    private static final double PER_SECOND = 8.0;
    private static final double BETTER = 3.0;
    private static final double PER_FAILURE = 3.0;
    private static final double MOST_FAILURES = 8.0;
    private static final double DOUBLES = 0.75e9;
    private static final double NOTABLE = 1.3;
    private static final double DEAREST = 3000.0;
    private static final double FAR_JUMP = 0.2;
    private static final double BESIDE = 5.0;
    private static final int CLICKED = 1 << 30;
    private static final double MOVING = 0.05;
    private static final int MOST_TURNED = 2;
    private static final int FEW_DOUBTS = 1;
    private static final int MOST_ISLES = 40;
    private static final int MOST_OTHERS = 6;
    private static final int MOST_SAID = 6;
    private static final int MOST_REFUSED = 3;
    private static final int MOST_UNREACHED = 3;
    private static final double SAME_ENTRY = 8.0;
    private static final double FARTHEST_BEHIND = 24.0;
    private static final int MOST_JOINS = 3;
    private static final int FROM_REST = 3;
    private static final int VAIN = 8;
    private static final long TIMES = 20_000_000_000L;
    private static final int MOST_VAIN = 4;
    private static final int MOST_CORNERS = 6;
    private static final double[] SHUNNED = {60.0, 150.0, 300.0, 300.0, 600.0};
    private static final int ASKS_AROUND = 2;
    private static final int MOST_OTHER_SIDES = 6;
    private static final int MOST_AROUND = 16;
    private static final double ROOT = 100.0;
    private static final double MEASURED = 4.0;
    private static final double LEAST_GAP = 20.0;
    private static final long LEAST_SPENT = 1_000_000_000L;
    private static final long WAIT_NANOS = 30_000_000L;
    private static final long HEARS_NANOS = 250_000_000L;
    private static final int MOST_BESIDE = 4;
    private static final int ON_PLAN = 3;
    private static final int ALL = 4;
    private static final int MOST_BROKEN = 50;
    private static final long STILL = 15_000_000_000L;
    private static final long STANDS = 60_000_000_000L;
    private static final long PATIENCE = 240_000_000_000L;
    private static final int OTHER_PARTS = 4;
    static final double SAME = 1.0e-3;
    private static final double SAME_BOUNCE = 0.02;
    private static final long PER_STRIKE = 8_000_000_000L;
    private static final long NOTED_NANOS = 500_000_000L;
    private static final double SHORT = 60.0;
    private static final int MOST_IDLE = 4;
    private static final int MARKS = 16;
    private static final double SAME_STRENGTH = 0.02;
    private static final long LEARNS = 1_000_000_000L;
    private static final double FLYING = Double.parseDouble(System.getProperty("fly", "0.25"));
    private static final double FLYING_STILL = Double.parseDouble(System.getProperty("flystill", "0.5"));
    private static final double STANDS_STILL = 3.0e9;
    private static final double TURN = 2.0e9;
    private static final double OTHERS = Double.parseDouble(System.getProperty("others", "1.0"));
    private static final int[] STARTS_BACK = {0, 1, 0, 2};
    private static final double LONG_WAY = 3000.0;
    private static final double PER_TICK = 0.15e9;
    private static final long FORGIVES = Long.getLong("forgives", 200L) * 1_000_000_000L;
    private static final double HEADWAY = 20.0;

    static final class Start {
        FastPlayer player;
        final StepLand.Node node;
        final boolean moves;
        Isle isle;
        Place before;
        StepPark.Stop stop;
        List<StepPresser.Click> running = Collections.emptyList();
        boolean renewed;
        private boolean lost;
        private StepVoyage voyage;
        private FastPlayer flies;
        private List<StepPresser.Click> flew;

        Start(FastPlayer player, StepLand.Node node, boolean moves) {
            this.player = player;
            this.node = node;
            this.moves = moves;
        }
    }

    static final class Place {
        final Start from;
        StepArrival at;
        final List<StepArrival> others = new ArrayList<StepArrival>();
        Start start;
        double left;
        int fails;
        boolean busy;
        private boolean rests;
        private boolean stopped;
        private int turned;

        Place(Start from, StepArrival at, double left) {
            this.from = from;
            this.at = at;
            this.left = left;
        }
    }

    static final class Isle {
        final Map<Integer, Place> places = new LinkedHashMap<Integer, Place>();
        final List<Start> starts = new ArrayList<Start>();
        Place end;
        private Isle into;
        private int misses;
        private int refused;
        private int unreached;
        private int busy;
        private long spent;
        private double flown;
        private int aloft;
        private double gained;
        private int leads = -1;
        private int turns;

        private double least() {
            return places.values().stream().mapToDouble(place -> place.left).min().orElse(StepMap.NEVER);
        }

        int misses() {
            return misses;
        }

        private Isle now() {
            return into == null ? this : into.now();
        }
    }

    static final class Job {
        final Place from;
        final List<StepLand.Node> line = new ArrayList<StepLand.Node>();
        private final Set<Long> tries = new HashSet<Long>();
        private Isle isle;
        StepLand.Node to;
        long free;
        List<StepLand.Node> chain = Collections.emptyList();
        int chained;
        boolean refused;
        boolean clicks;
        boolean runsUp;
        private StepMap.Step again;

        private Job(Place from) {
            this.from = from;
            line.add(from.at.node);
        }
    }

    private static final class Again {
        private final Place from;
        private final StepMap.Step stuck;
        private final List<StepLand.Node> chain;

        private Again(Place from, StepMap.Step stuck, List<StepLand.Node> chain) {
            this.from = from;
            this.stuck = stuck;
            this.chain = chain;
        }
    }

    private static final class Join {
        private final Place place;
        private final Isle isle;
        private final List<StepArrival> all = new ArrayList<StepArrival>();
        private List<StepPresser.Click> running;
        private Start start;
        private FastPlayer spot;
        private StepArrival first;
        private StepArrival at;
        private Place onto;
        private StepPark.Stop stop;
        private boolean fresh;

        private Join(Place place, Isle isle) {
            this.place = place;
            this.isle = isle;
        }
    }

    private enum Costs { KNOWN, OTHERS, WARY }

    private static final class Plan {
        private final StepSpread.Reach reach;
        private final Costs costs;
        private final int asked;

        private Plan(StepSpread.Reach reach, Costs costs, int asked) {
            this.reach = reach;
            this.costs = costs;
            this.asked = asked;
        }
    }

    final StepBoard first;
    final RouteEngine.Task task;
    final StepGround ground;
    private final StepAsks asks;
    final StepRoadLeaps leaps;
    private final Map<Long, Start> askers = new HashMap<Long, Start>();
    private final Map<Long, Boolean> ruled = new ConcurrentHashMap<Long, Boolean>();
    private final long[] times = new long[5];
    private long timed;
    private final boolean whole;
    private volatile int hands;
    private StepMap steps;
    private final List<Isle> isles = new ArrayList<Isle>();
    final Isle real = new Isle();
    private final Map<Long, Double> dear = new ConcurrentHashMap<Long, Double>();
    private final Map<Long, double[]> spent = new HashMap<Long, double[]>();
    private final Map<Integer, Integer> targets = new HashMap<Integer, Integer>();
    private final Map<Long, Integer> tried = new ConcurrentHashMap<Long, Integer>();
    private final boolean[] marked = new boolean[1 << MARKS];
    private final Set<Integer> shut = new HashSet<Integer>();
    private final Map<Long, int[]> missed = new ConcurrentHashMap<Long, int[]>();
    private final Set<Long> landed = ConcurrentHashMap.newKeySet();
    private final Set<Long> cheered = ConcurrentHashMap.newKeySet();
    private final Set<Long> unrested = new HashSet<Long>();
    private final Queue<StepMap.Step> unsure = new ConcurrentLinkedQueue<StepMap.Step>();
    private final Set<Long> needsSpeed = ConcurrentHashMap.newKeySet();
    private final Set<Long> sure = ConcurrentHashMap.newKeySet();
    private final Set<Long> untouched = ConcurrentHashMap.newKeySet();
    private final Set<Integer> looked = new HashSet<Integer>();
    private final Queue<StepMap.Step> around = new ConcurrentLinkedQueue<StepMap.Step>();
    private final Map<Integer, Long> stood = new HashMap<Integer, Long>();
    private final Map<Long, Double> weak = new ConcurrentHashMap<Long, Double>();
    private final Map<Integer, double[]> idles = new HashMap<Integer, double[]>();
    private final Map<Long, Double> sprang = new ConcurrentHashMap<Long, Double>();
    private final Map<Long, Double> falls = new ConcurrentHashMap<Long, Double>();
    private final Set<Long> denied = new HashSet<Long>();
    private final Set<Integer> judged = new HashSet<Integer>();
    private final Queue<StepMap.Step> leaving = new ConcurrentLinkedQueue<StepMap.Step>();
    private final Set<Long> doubtful = new HashSet<Long>();
    private final Set<Isle> planned = new HashSet<Isle>();
    private final Deque<StepLand.Node> exits = new ArrayDeque<StepLand.Node>();
    private final Set<Integer> exited = new HashSet<Integer>();
    private final Map<Integer, Integer> vain = new HashMap<Integer, Integer>();
    private volatile List<Long> ahead = new ArrayList<Long>();
    private final Map<Integer, Set<Integer>> takeoffs = new HashMap<Integer, Set<Integer>>();
    private final Map<Integer, Double> rooted = new ConcurrentHashMap<Integer, Double>();
    private final Deque<Again> agains = new ArrayDeque<Again>();
    private final Map<Long, Again> alone = new LinkedHashMap<Long, Again>();
    private final Map<Long, Integer> agained = new HashMap<Long, Integer>();
    private final Map<Long, Integer> chained = new HashMap<Long, Integer>();
    private final Deque<Join> joins = new ArrayDeque<Join>();
    private final Set<Long> vainParks = ConcurrentHashMap.newKeySet();
    private volatile Plan known;
    private volatile Plan lineKnown;
    private Place lineFrom;
    private List<StepMap.Step> nextLine;
    private Plan plan;
    private boolean stale = true;
    private int plans;
    private int changes;
    private int rested = -1;
    private volatile int priced;
    private int asking;
    private volatile long gained = System.nanoTime();
    private volatile boolean done;
    volatile RuntimeException failure;
    private long told;
    private long handed;
    private final StepRoadKept kept;
    private int recalled;
    private boolean taken;
    private final List<Isle> aside = new ArrayList<Isle>();
    private long checked;
    private long opened;
    private int turns;
    private int warned = -1;
    private volatile boolean begun;
    private final AtomicBoolean hearing = new AtomicBoolean();
    private long listened;
    private int heard;
    private int unbroken;
    private final Object flight = new Object();
    private volatile StepVoyagePlan flights;
    private long aloft;
    private int learnt;
    private long learning;
    private long replanned;
    private double flownTo = StepMap.NEVER;
    private final Map<Long, Double> said = new ConcurrentHashMap<Long, Double>();
    private double closest = StepMap.NEVER;
    private long worked;
    private long forgives = FORGIVES;
    private final Set<Long> forgiven = new HashSet<Long>();
    private final Set<Long> gaveUp = new HashSet<Long>();
    private final Map<Integer, Set<Long>> doubted = new HashMap<Integer, Set<Long>>();
    private final Set<Long> shadowed = new HashSet<Long>();
    private final Set<Long> easy = new HashSet<Long>();
    private final Map<Long, Integer> strikes = new HashMap<Long, Integer>();
    private final Map<Long, Long> leapt = new HashMap<Long, Long>();

    StepRoad(StepBoard first, KnownWays ways, boolean whole) {
        this.first = first;
        this.task = first.task;
        this.whole = whole;
        this.steps = first.steps;
        this.ground = new StepGround(first.map, true);
        this.asks = new StepAsks(task.world, task.origin(), this::over).with(this::neverLands).turning((from, run, nanos) -> first.corners.landsLine(from, run, nanos, this::over)).into(steps::into);
        this.leaps = new StepRoadLeaps(ground, task.world, task.origin(), this::over).with(this::isOwn);
        Start start = new Start(task.origin(), first.map.start, false);
        start.isle = real;
        real.starts.add(start);
        isles.add(real);
        Place place = new Place(start, new StepArrival(start.node, start.player), 0.0);
        place.start = start;
        real.places.put(start.node.part, place);
        this.kept = ways == null ? null : new StepRoadKept(this, ways);
    }

    boolean over() {
        return failure != null || done || first.best() < Integer.MAX_VALUE || task.over() || begun && System.nanoTime() - gained > PATIENCE * scale(task);
    }

    static double scale(RouteEngine.Task task) {
        return Math.min(1.0, MEASURED / Math.max(1, task.hands()));
    }

    static long key(StepMap.Step step) {
        return step.doors.isEmpty() ? key(step.from.part, step.to.part) : key(step.from.part ^ CLICKED, step.to.part);
    }

    private static long twin(long key) {
        return key ^ (long) CLICKED << 32;
    }

    static long key(int from, int to) {
        return (long) from << 32 ^ to & 0xFFFFFFFFL;
    }

    private final AtomicInteger crashes = new AtomicInteger();

    private final class Wings {
        private final StepSearch search = new StepSearch(first);
        private final StepVoyageAsks judge = new StepVoyageAsks(first, search, StepRoad.this::over);
        private long looked = StepClock.nanos();
        private double allowed;
        private long flown;
        private Isle over;

        private boolean flies() {
            long now = StepClock.nanos();
            allowed += (now - looked) * (System.nanoTime() - gained > STILL ? FLYING_STILL : FLYING);
            looked = now;
            return flown <= allowed && fliesOn();
        }

        private boolean fliesOn() {
            replans();
            Start start = airs(this);
            if (start == null) {
                return false;
            }
            long since = StepClock.nanos();
            try {
                return voyage(start).flies(search, judge);
            } catch (RuntimeException broken) {
                breaks(broken);
                return true;
            } finally {
                long spent = StepClock.nanos() - since;
                flew(this, start, Math.max(WAIT_NANOS, spent));
                flown += spent;
            }
        }
    }

    private void replans() {
        int[][] proven;
        int asked;
        synchronized (this) {
            if (known == null || !stale || System.nanoTime() - replanned < LEARNS) {
                return;
            }
            replanned = System.nanoTime();
            proven = proven();
            stale = false;
            changes++;
            asked = ++plans;
        }
        Plan now = plans(Costs.KNOWN, proven, asked);
        synchronized (this) {
            if (now.asked > known.asked) {
                renews(now);
            }
        }
    }

    private synchronized void flew(Wings wings, Start start, long nanos) {
        StepVoyagePlan own = flights;
        if (own != null && own.version() != learnt && System.nanoTime() - learning > LEARNS) {
            learnt = own.version();
            learning = System.nanoTime();
            stale = true;
        }
        start.isle.flown += nanos;
        wings.over.aloft--;
        aloft += start.isle == real ? 0L : nanos;
    }

    private double besides(StepMap.Step step) {
        return step.doors.isEmpty() && !landed.contains(key(step)) ? dear.getOrDefault(key(step), 0.0) : 0.0;
    }

    private StepVoyage voyage(Start start) {
        synchronized (flight) {
            if (flights == null) {
                flights = new StepVoyagePlan(first, this::besides);
            }
            FastPlayer player = start.player;
            if (start.voyage == null || start.flies != player || start.flew != start.running) {
                boolean origin = start == real.starts.get(0);
                start.flies = player;
                start.flew = start.running;
                StepArrival begins = origin ? first.start : new StepArrival(start.node, player);
                if (!start.running.isEmpty()) {
                    begins.worlds = StepRoadPiece.running(first.worlds.at(0), start);
                }
                start.voyage = new StepVoyage(first, flights, begins, this::over, at -> flown(start, at));
            }
            flying(start).forEach(start.voyage::meets);
            return start.voyage;
        }
    }

    private synchronized List<StepArrival> flying(Start start) {
        return start.isle.places.values().stream().filter(place -> place.from == start && place.at.before != null && place.left < StepMap.NEVER)
                .sorted(Comparator.comparingDouble(place -> place.left)).limit(MOST_LEADS).map(place -> place.at).collect(Collectors.toList());
    }

    private void airlines() {
        if (!RouteWhy.on()) {
            return;
        }
        List<Isle> on = ahead();
        StringBuilder out = new StringBuilder();
        for (Isle isle : on) {
            Start start = isle.starts.get(0);
            out.append(String.format(Locale.ROOT, " | %s %.0f > %.0f in %.0f s%s", at(start.node), left(start.node, start.player), isle.least(), isle.flown / 1.0e9, isle.end != null ? " ends" : handsOver(isle) ? " hands over" : ""));
        }
        says("ROAD flights%s", out);
        Place lead = plan == null ? null : front(real, true);
        if (lead == null) {
            return;
        }
        List<StepMap.Step> open = line(lead, null);
        StringBuilder gaps = new StringBuilder();
        int bare = 0;
        for (StepMap.Step step : open) {
            boolean known = landed.contains(key(step));
            bare += step.ticks;
            gaps.append(String.format(Locale.ROOT, " | %s > %s %d+%.0f%s", at(step.from), at(step.to), step.ticks, price(step, Costs.KNOWN), known ? " landed" : ""));
        }
        says("ROAD open %d hops, %d bare ticks, %s%s", open.size(), bare, !open.isEmpty() && open.get(open.size() - 1).to.aim ? "to the goal" : "broken off", gaps);
    }

    private List<Isle> ahead() {
        List<Isle> on = new ArrayList<Isle>(Collections.singletonList(real));
        Place lead = plan == null ? null : front(real, true);
        if (lead == null) {
            return on;
        }
        List<StepMap.Step> line = line(lead, on);
        boolean leads = on.get(on.size() - 1).end != null || !line.isEmpty() && line.get(line.size() - 1).to.aim;
        if (!leads) {
            isles.stream().filter(isle -> !on.contains(isle)).forEach(on::add);
        }
        return on;
    }

    private synchronized Start airs(Wings wings) {
        List<Isle> on = ahead();
        Start out = null;
        double least = Double.POSITIVE_INFINITY;
        double others = on.stream().filter(isle -> isle != real).mapToDouble(isle -> isle.flown + isle.aloft * TURN).sum();
        for (Isle isle : on) {
            Place front = isle.end != null || isle != real && handsOver(isle) ? null : front(isle, true);
            Start start = front == null ? isle == real ? real.starts.get(0) : null : front.from;
            if (start == null) {
                continue;
            }
            double spent = isle.flown + isle.aloft * TURN;
            if (isle == real && spent * OTHERS <= others) {
                out = start;
                break;
            }
            if (spent < least) {
                least = spent;
                out = start;
            }
        }
        if (out == null) {
            return null;
        }
        out = before(out);
        wings.over = out.isle;
        wings.over.aloft++;
        return out;
    }

    private Start before(Start start) {
        Isle isle = start.isle;
        Place front = front(isle, true);
        int leads = front == null ? -1 : front.at.node.part;
        if (leads != isle.leads) {
            isle.leads = leads;
            isle.gained = isle.flown;
        }
        Start out = start;
        int back = isle.flown - isle.gained < STANDS_STILL ? 0 : STARTS_BACK[isle.turns++ % STARTS_BACK.length];
        for (; back > 0 && out.before != null; back--) {
            out = out.before.from;
        }
        return out;
    }

    private void flown(Start start, StepArrival at) {
        double left = worth(at);
        if (left >= StepMap.NEVER) {
            return;
        }
        synchronized (this) {
            StepArrival whole = StepRoadPiece.whole(start, at, at.node);
            if (at.node.aim) {
                ends(start, whole);
                return;
            }
            lands(start, whole);
            if (landed.add(key(at.before.node.part, at.node.part)) && dear.getOrDefault(key(at.before.node.part, at.node.part), 0.0) > 0.0) {
                stale = true;
            }
            if (start.isle == real && left < flownTo - BETTER) {
                flownTo = left;
                gained = System.nanoTime();
            }
        }
    }

    boolean isWhole() {
        return whole;
    }

    void helps(boolean leaves) {
        guards(() -> worksOn(leaves));
    }

    private void breaks(RuntimeException broken) {
        if (crashes.incrementAndGet() > MOST_BROKEN) {
            throw broken;
        }
        StackTraceElement[] at = broken.getStackTrace();
        says("FLIGHT FAILS and is flown again, %s at %s", broken, Arrays.asList(at).subList(0, Math.min(at.length, MOST_SAID)));
    }

    void flies(BooleanSupplier leaves) {
        guards(() -> {
            begun();
            first.lends(1);
            try {
                Wings wings = new Wings();
                while (!over() && !leaves.getAsBoolean()) {
                    if (!wings.fliesOn()) {
                        LockSupport.parkNanos(WAIT_NANOS);
                    }
                }
            } finally {
                first.lends(-1);
            }
        });
    }

    private synchronized void begun() {
        if (!begun && (whole || !over())) {
            gained = System.nanoTime();
            begun = true;
            begins();
            stale = true;
            renews();
        }
    }

    private void guards(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException broken) {
            failure = broken;
            StackTraceElement[] at = broken.getStackTrace();
            says("ROAD FAILS, the ordinary search goes on alone, %s at %s", broken, Arrays.asList(at).subList(0, Math.min(at.length, MOST_SAID)));
        }
    }

    private void worksOn(boolean leaves) {
        long since = System.nanoTime();
        synchronized (this) {
            hands++;
            begun();
        }
        first.lends(1);
        try {
            works(() -> leaves && System.nanoTime() - Math.max(since, gained) > STANDS * scale(task));
        } finally {
            first.lends(-1);
        }
        synchronized (this) {
            hands--;
            if (!over() && handed < gained) {
                handed = System.nanoTime();
                says("ROAD stands, %d threads left, the front goes to the ordinary search", hands);
                tells();
            }
        }
    }

    synchronized void shows(Consumer<Place> to) {
        real.places.values().forEach(to);
    }

    private void tells() {
        new StepRoadEnd(first).tells(real.places.values());
    }

    private void begins() {
        steps = first.steps;
        says("ROAD begins, %d threads, %d places on the map, %.0f ticks left", hands, first.map.nodes.size(), steps.plain(first.map.start));
        if (kept != null) {
            recalls();
        }
        gained = System.nanoTime();
    }

    synchronized void ends() {
        if (!begun) {
            return;
        }
        if (kept != null && failure == null) {
            guards(this::keeps);
        }
        if (first.why != null) {
            real.places.values().forEach(place -> first.why.reaches(place.at.node));
        }
        if (!taken) {
            guards(this::tells);
        }
        says("ROAD ends, taken %b", taken);
    }

    private synchronized void recalls() {
        renews();
        kept.begins(asks);
        recalled = isles.size();
        joinsKept(real);
        joinsKept(null);
        stale = true;
        renews();
        joinsOn(real);
        finishes();
        gained = System.nanoTime();
        says("ROAD knows %d places to stand from earlier presses, %d parts left, real %.0f of %.0f", recalled - 1, isles.size(), real.least(), steps.plain(first.map.start));
    }

    private synchronized void keeps() {
        kept.keeps(isles, dear);
        says("ROAD keeps %d parts", isles.size());
    }

    Start realStart() {
        return real.starts.get(0);
    }

    void knows(long key, double price) {
        if (price >= StepDirect.CLOSED) {
            said.merge(key, price, Math::max);
        }
        costs(key, price, Math::max);
    }

    private void costs(long key, double price, BinaryOperator<Double> both) {
        marks(key);
        double before = dear.getOrDefault(key, 0.0);
        double after = dear.merge(key, price, both);
        StepVoyagePlan known = flights;
        if (known != null && after != before) {
            known.reprices((int) (key >> 32), (int) key);
        }
    }

    private void marks(long key) {
        marked[mark(key)] = true;
    }

    private static int mark(long key) {
        return (int) (key * 0x9E3779B97F4A7C15L >>> 64 - MARKS);
    }

    Start recalls(FastPlayer player, StepLand.Node node) {
        Start out = new Start(player.copy(), node, false);
        begins(new Isle(), out);
        return out;
    }

    void recalls(Start from, StepArrival at, boolean ends) {
        Place place = new Place(from, at, ends ? 0.0 : left(at.node, at.player));
        Isle isle = from.isle;
        if (ends) {
            isle.end = isle.end == null || at.tick < isle.end.at.tick ? place : isle.end;
            return;
        }
        stale = true;
        Place known = isle.places.get(at.node.part);
        if (known == null || known.start == null && known.at.tick > at.tick) {
            isle.places.put(at.node.part, place);
        } else if (known.from == from && at.node.stands() && !at.node.slime && known.others.size() < MOST_OTHERS) {
            known.others.add(at);
        }
    }

    private void joinsKept(Isle into) {
        for (boolean any = true; any; ) {
            any = false;
            for (Isle isle : new ArrayList<Isle>(isles)) {
                Start start = isle.starts.get(0);
                Place before = isle == real || !isles.contains(isle) ? null : kept.onto(start, into);
                if (before != null) {
                    joins(before.from.isle, isle, start, before, null, null);
                    any = true;
                }
            }
        }
    }

    private void joinsOn(Isle isle) {
        isle.places.values().forEach(place -> joinsAt(place, isle));
    }

    private void joinsAt(Place place, Isle own) {
        isles.stream().filter(isle -> isle != real && isle != own && isle.starts.get(0).node.part == place.at.node.part).forEach(isle -> joins.add(new Join(place, isle)));
    }

    boolean hasIsle(StepLand.Node node) {
        return isle(node.part) != null;
    }

    private boolean handsOver(Isle isle) {
        Place best = isle.places.values().stream().min(Comparator.comparingDouble(place -> place.left)).orElse(null);
        Isle other = best == null ? null : isle(best.at.node.part);
        return other != null && other != isle;
    }

    static String at(StepLand.Node node) {
        return String.format(Locale.ROOT, "%.1f %.2f %.1f", node.x, node.height, node.z);
    }

    static void says(String format, Object... args) {
        if (RouteWhy.on()) {
            RouteWhy.says(format, args);
        }
    }

    private void works(BooleanSupplier leaves) {
        Wings wings = new Wings();
        while (!over() && !leaves.getAsBoolean()) {
            Join join = joined();
            if (join != null) {
                long since = System.nanoTime();
                parks(join);
                parked(join);
                spends(2, since);
                continue;
            }
            if (wings.flies()) {
                continue;
            }
            StepMap.Step leaving = leaving();
            if (leaving != null) {
                long since = System.nanoTime();
                rulesOut(leaving);
                spends(0, since);
                continue;
            }
            StepMap.Step rested = unsure.poll();
            if (rested != null) {
                long since = System.nanoTime();
                if (!isLanded(key(rested)) && asks.needsRunUp(rested) && !isLanded(key(rested))) {
                    runsUp(rested);
                }
                spends(0, since);
                continue;
            }
            List<StepMap.Step> asked = asked();
            if (asked != null) {
                long since = System.nanoTime();
                List<StepMap.Step> judged = asked;
                StepAsks.Answer answer = checks(asked);
                List<StepMap.Step> open = answer == StepAsks.Answer.YES || answer == StepAsks.Answer.NO ? asked : asked.stream().map(first.proof::open).collect(Collectors.toList());
                if (open.contains(null)) {
                    judged = Collections.singletonList(asked.get(open.indexOf(null)));
                    answer = StepAsks.Answer.NEVER;
                } else if (!open.equals(asked)) {
                    judged = open;
                    answer = checks(open);
                }
                for (StepMap.Step other : answer == StepAsks.Answer.NO && judged.size() == 1 ? first.proof.others(judged.get(0), OTHER_PARTS) : new ArrayList<StepMap.Step>()) {
                    if (answer == StepAsks.Answer.NO) {
                        judged = Collections.singletonList(other);
                        answer = checks(judged);
                    }
                }
                StepMap.Step beside = judged.size() > 1 || answer == StepAsks.Answer.YES || answer == StepAsks.Answer.NEVER ? null : first.proof.besides(judged.get(0)).limit(MOST_CORNERS).filter(step -> !over() && asks.landsBeside(step)).findFirst().orElse(null);
                answers(beside == null ? judged : Collections.singletonList(beside), beside == null ? answer : StepAsks.Answer.YES, since);
                spends(0, since);
                continue;
            }
            StepMap.Step leap = steps == null ? null : leaps.next(hands, step -> isLanded(key(step)), ahead);
            long began = System.nanoTime();
            long busy = StepClock.nanos();
            if (leap != null) {
                if (!landed.contains(key(leap)) && asks.isNever(leap)) {
                    leaps.drops();
                    closes(leap, NO);
                } else {
                    leaps(leap);
                }
                says("ROAD turn %s > %s took %.1f s", at(leap.from), at(leap.to), (System.nanoTime() - began) / 1.0e9);
                StepWhy.asked(leap, landed.contains(key(leap)), System.nanoTime() - began);
                first.proof.works(StepClock.nanos() - busy);
                spends(1, began);
                continue;
            }
            hears();
            Job job = picks();
            spends(2, began);
            began = System.nanoTime();
            if (job == null) {
                LockSupport.parkNanos(WAIT_NANOS);
                spends(3, began);
                continue;
            }
            try {
                works(job);
            } finally {
                ends(job, System.nanoTime() - began);
                first.proof.works(StepClock.nanos() - busy);
                spends(4, began);
            }
        }
    }

    private StepAsks.Answer checks(List<StepMap.Step> asked) {
        StepAsks.Answer known = kept == null ? null : kept.checked(asked);
        if (known != null) {
            return known;
        }
        StepAsks.Answer out = asks.lands(asked);
        if (kept != null && !over()) {
            kept.checks(asked, out);
        }
        return out;
    }

    private List<StepMap.Step> nextLine(Place front) {
        if (lineFrom != front || lineKnown != known) {
            nextLine = line(front, null);
            lineFrom = front;
            lineKnown = known;
        }
        return nextLine;
    }

    private synchronized void runsUp(StepMap.Step step) {
        if (doubtful.add(key(step))) {
            leaps.lands(step);
            says("ROAD lands %s > %s only with a run-up", at(step.from), at(step.to));
        }
    }

    private boolean isLanded(long hop) {
        return landed.contains(hop);
    }

    synchronized void strikes(StepMap.Step leap, long nanos) {
        long before = leapt.getOrDefault(key(leap), 0L);
        leapt.put(key(leap), before + nanos);
        if (before / PER_STRIKE < (before + nanos) / PER_STRIKE && !landed.contains(key(leap)) && !needsSpeed.contains(key(leap))) {
            closes(leap, StepOdds.missed(leap, strikes.merge(key(leap), 1, Integer::sum)));
        }
    }

    private void leaps(StepMap.Step leap) {
        Set<Integer> from = new HashSet<Integer>();
        long since = StepClock.nanos();
        boolean lands = leaps.leaps(steps, leap, this::reaches, (node, rest, at) -> {
            from.add(node.part);
            if (node.part != leap.from.part && leaps.passes(rest, at, leap.from.part)) {
                needsSpeed.add(key(leap));
            }
            if (node.part == leap.from.part && at.node.part == leap.to.part) {
                trusts(leap);
            }
            leapt(node, rest, at);
        });
        if (from.isEmpty() && StepClock.nanos() - since > NOTED_NANOS) {
            says("ROAD tries %s > %s for %.1f s, no landing yet", at(leap.from), at(leap.to), (StepClock.nanos() - since) / 1.0e9);
            strikes(leap, StepClock.nanos() - since);
        }
        if (from.contains(leap.from.part)) {
            learns(Collections.singleton(key(leap)));
            leavesToSolved(leap);
        }
        if (!lands) {
            givesUp(leap);
            closes(leap, NO);
            closesBeside(leap);
            asksLowerRung(leap);
        } else if (!from.isEmpty() && !from.contains(leap.from.part)) {
            if (needsSpeed.contains(key(leap))) {
                dear.computeIfPresent(key(leap), (key, price) -> Math.min(price, UNKNOWN));
            }
            closes(leap, UNKNOWN);
            closesBeside(leap, from);
        } else if (!from.isEmpty()) {
            opens(leap);
        } else if (!over() && leaps.soughtInVain(leap)) {
            givesUp(leap);
            distrusts(leap);
            closes(leap, UNKNOWN);
        }
    }

    synchronized void givesUp(StepMap.Step leap) {
        gaveUp.add(key(leap));
    }

    private synchronized void opens(StepMap.Step leap) {
        landed.add(key(leap));
        if (dear.remove(key(leap)) != null) {
            says("ROAD prices %s > %s no more", at(leap.from), at(leap.to));
            priced++;
            stale = true;
        }
    }

    private synchronized void leavesToSolved(StepMap.Step leap) {
        int count = 0;
        for (StepMap.Step other : steps.into(leap.to)) {
            boolean near = Math.hypot(other.from.x - leap.from.x, other.from.z - leap.from.z) <= NEAR_BY && Math.abs(other.from.height - leap.from.height) <= LOWEST_RUNG;
            if (near && other.from.part != leap.from.part && !landed.contains(key(other)) && steps.from(other.from).stream().anyMatch(step -> step.to.part == leap.from.part)) {
                costs(key(other), MAYBE, Math::max);
                count++;
            }
        }
        if (count > 0) {
            says("ROAD leaves %d jumps onto %s to %s, solved from there", count, at(leap.to), at(leap.from));
        }
    }

    private synchronized void asksLowerRung(StepMap.Step leap) {
        if (!leap.to.hangs()) {
            return;
        }
        steps.from(leap.from).stream().filter(step -> step.to.hangs() && step.to.x == leap.to.x && step.to.z == leap.to.z && step.to.height < leap.to.height && step.to.height > leap.to.height - LOWEST_RUNG && !landed.contains(key(step)))
                .max(Comparator.comparingDouble(step -> step.to.height)).ifPresent(step -> {
            says("ROAD asks the lower rung %s from %s", at(step.to), at(step.from));
            leaps.asks(step, Collections.singletonList(step));
        });
    }

    private synchronized void closesBeside(StepMap.Step leap, Set<Integer> lands) {
        int count = 0;
        for (StepLand.Node from : steps.nodes()) {
            if (from.part == leap.from.part || lands.contains(from.part) || from.part == leap.to.part || Math.hypot(from.x - leap.from.x, from.z - leap.from.z) > BESIDE || Math.abs(from.height - leap.from.height) > BESIDE) {
                continue;
            }
            for (StepMap.Step step : steps.from(from)) {
                if (step.to.part == leap.to.part && !step.from.slime && step.doors.isEmpty() && !landed.contains(key(step)) && dear.getOrDefault(key(step), 0.0) < UNKNOWN) {
                    costs(key(step), UNKNOWN, Math::max);
                    count++;
                }
            }
        }
        if (count > 0) {
            says("ROAD prices %d jumps onto %s from beside %s", count, at(leap.to), at(leap.from));
        }
    }

    private synchronized void distrusts(StepMap.Step hop) {
        sure.remove(key(hop));
    }

    private synchronized void trusts(StepMap.Step hop) {
        sure.add(key(hop));
        stale |= dear.remove(key(hop)) != null;
    }

    synchronized void closes(StepMap.Step leap, double price) {
        if (landed.contains(key(leap)) || (price > UNKNOWN ? needsSpeed : sure).contains(key(leap))) {
            return;
        }
        costs(key(leap), price, Math::max);
        if (price >= NO) {
            pricesHarder(leap);
        }
        misses(leap);
        priced++;
        stale = true;
    }

    private void pricesHarder(StepMap.Step missed) {
        double need = StepReachNeed.of(missed);
        if (need < FAR_JUMP) {
            return;
        }
        int count = 0;
        for (StepMap.Step step : steps.from(missed.from)) {
            boolean harder = !step.from.slime && step.from.part != step.to.part && step.doors.isEmpty() && StepReachNeed.of(step) >= need && StepReachNeed.alongside(missed, step);
            if (harder && !landed.contains(key(step)) && dear.getOrDefault(key(step), 0.0) < UNKNOWN) {
                costs(key(step), UNKNOWN, Math::max);
                count++;
            }
        }
        if (count > 0) {
            says("ROAD prices %d harder jumps from %s, need %.2f", count, at(missed.from), need);
        }
    }

    private void misses(StepMap.Step step) {
        if (step.to.aim || step.to.slime || landed.contains(key(step)) || isles.stream().anyMatch(isle -> isle.places.containsKey(step.to.part) && isle.starts.get(0).node.part != step.to.part)) {
            return;
        }
        Set<Integer> from = takeoffs.computeIfAbsent(step.to.part, part -> new HashSet<Integer>());
        if (from.add(step.from.part) && from.size() > 1) {
            double price = Math.min(UNKNOWN, BY_TAKEOFF * from.size());
            rooted.merge(step.to.part, price, Math::max);
            says("ROAD never lands on %s from %d places, %.0f ticks dearer", at(step.to), from.size(), price);
            stale = true;
            looksAround(step.to);
        }
    }

    private synchronized void closesBeside(StepMap.Step leap) {
        if (landed.contains(key(leap)) || leap.from.slime || leap.to.hangs() || leap.to.aim) {
            return;
        }
        for (StepMap.Step out : steps.from(leap.from)) {
            if (!isBeside(out.to, leap.to)) {
                continue;
            }
            for (StepMap.Step in : steps.into(out.to)) {
                if (isBeside(in.from, leap.from) && in.doors.isEmpty() && !in.beside && !landed.contains(key(in)) && !landed.contains(key(leap))) {
                    costs(key(in), LIKE_MISSED, Math::max);
                }
            }
        }
    }

    static boolean isBeside(StepLand.Node one, StepLand.Node other) {
        return !one.hangs() && !one.slime && Math.abs(one.height - other.height) <= NEAR_BY && Math.hypot(one.x - other.x, one.z - other.z) <= NEAR_BY;
    }

    private boolean neverLands(StepMap.Step step) {
        Boolean known = ruled.get(key(step));
        if (known != null) {
            return known;
        }
        boolean never = first.map.soaks.never(step.from, step.to, first.map.nodes, this::over);
        if (!over()) {
            ruled.put(key(step), never);
        }
        return never;
    }

    private synchronized boolean isOwn(StepMap.Step step, int part) {
        Start asker = askers.get(key(step));
        return real.places.containsKey(part) || asker != null && asker.isle.places.containsKey(part);
    }

    private synchronized boolean reaches(int part) {
        return isles.stream().anyMatch(isle -> isle.places.containsKey(part));
    }

    private void leapt(StepLand.Node from, FastPlayer rest, StepArrival at) {
        StepVoyagePlan known = flights;
        if (known != null) {
            known.lands(from.part, at.node.part);
        }
        Start start = begun(from, rest, false);
        if (start.player.posX == rest.posX && start.player.posY == rest.posY && start.player.posZ == rest.posZ) {
            lands(start, at);
            return;
        }
        StepPark.Stop walk = StepPark.onto(new StepWorlds(task), new StepArrival(start.node, start.player), rest);
        StepArrival walked = walk == null ? null : leaps.flown(start.node, start.player, at.node, StepPark.both(walk.keys, at.allKeys()), StepPark.both(walk.yaws, at.allYaws()));
        says("ROAD walks on %s to %.3f %.3f before the jump, %s", at(from), rest.posX, rest.posZ, walked == null ? "misses" : "lands");
        if (walked != null) {
            lands(start, walked);
        } else {
            lands(begun(from, rest, true), at);
        }
    }

    private synchronized Start begun(StepLand.Node from, FastPlayer rest, boolean fresh) {
        Isle isle = fresh ? null : isle(from.part);
        Start start = isle == null ? new Start(rest, from, false) : isle.starts.get(0);
        if (isle == null) {
            begins(new Isle(), start);
            isles.stream().filter(one -> one != start.isle && one.places.containsKey(from.part)).collect(Collectors.toList()).forEach(one -> joinsAt(one.places.get(from.part), one));
        }
        stale = true;
        return start;
    }

    private synchronized void spends(int kind, long since) {
        times[kind] += System.nanoTime() - since;
        worked += kind == 3 ? 0L : System.nanoTime() - since;
        forgives();
        if (System.nanoTime() - timed > TIMES) {
            timed = System.nanoTime();
            airlines();
            says("ROAD time %.0f s checks, %.0f s leaps, %.0f s plans, %.0f s idle, %.0f s pieces, flights %.0f s from the start, %.0f s from other parts", times[0] / 1.0e9, times[1] / 1.0e9, times[2] / 1.0e9, times[3] / 1.0e9, times[4] / 1.0e9, real.flown / 1.0e9, aloft / 1.0e9);
        }
    }

    private void forgives() {
        double left = real.places.values().stream().mapToDouble(place -> steps.plain(place.at.node)).min().orElse(StepMap.NEVER);
        if (left < closest - HEADWAY) {
            closest = left;
            worked = 0L;
            forgives = patience();
        }
        if (worked < forgives || over()) {
            return;
        }
        says("ROAD forgives at most %d prices after %.0f s without headway, %.0f ticks left, %d parts", dear.size() - said.size(), worked / 1.0e9, closest, isles.size());
        worked = 0L;
        forgives += patience() / 2;
        forgets();
    }

    private long patience() {
        return Math.max(FORGIVES, (long) (Math.max(0.0, steps.plain(first.map.start) - LONG_WAY) * PER_TICK));
    }

    void forgets() {
        dear.replaceAll((key, price) -> gaveUp.remove(key) || !forgiven.add(key) && price >= NO ? price : Math.max(said.getOrDefault(key, 0.0), price / 2.0));
        spent.clear();
        rooted.replaceAll((part, price) -> price / 2.0);
        strikes.clear();
        leapt.clear();
        shut.clear();
        agained.clear();
        chained.clear();
        for (Isle isle : isles) {
            isle.misses = 0;
            isle.places.values().forEach(place -> place.fails = 0);
        }
        leaps.forgets();
        priced++;
        stale = true;
    }

    void works(Job job) {
        if (job.chain.isEmpty() && (job.line.isEmpty() || isIdle(job))) {
            LockSupport.parkNanos(WAIT_NANOS);
            return;
        }
        Start start = starts(job.from);
        StepRoadPiece piece = new StepRoadPiece(this, job, start);
        piece.run();
        takes(job, start, piece);
    }

    private synchronized boolean isIdle(Job job) {
        double[] idle = idles.get(job.to.part);
        boolean out = !job.to.aim && idle != null && idle[0] >= MOST_IDLE && Math.abs(idle[1] - job.isle.now().least()) < BETTER;
        job.from.fails += out ? 1 : 0;
        return out;
    }

    private synchronized void idles(Job job, Isle isle) {
        double least = isle.least();
        double[] idle = idles.computeIfAbsent(job.to.part, k -> new double[]{0.0, least});
        idle[0] = Math.abs(idle[1] - least) < BETTER ? idle[0] + 1.0 : 1.0;
        idle[1] = least;
        if (idle[0] == MOST_IDLE) {
            says("ROAD goes to %s no more, chain %d, line %s", at(job.to), job.chain.size(), job.line.stream().map(StepRoad::at).collect(Collectors.joining(" > ")));
        }
    }

    private Start starts(Place place) {
        Start known = place.start;
        if (known != null && (!place.rests || place.stopped || !goesOn(known))) {
            return known;
        }
        StepLand.Node node = place.at.node;
        StepPark.Stop stop = node.stands() && !node.slime && (place.rests || !isMoving(place)) ? StepPark.stops(new StepWorlds(task).clicked(0, place.at.tick + StepRoadPiece.LATER, clicks(place)), place.at) : null;
        StepLand.Node under = stop == null ? null : ground.under(stop.player, task.world);
        Start out = stop == null ? new Start(place.at.player.copy(), node, true) : new Start(stop.player, under == null ? node : under, false);
        out.before = place;
        out.stop = stop;
        out.running = running(place, stop == null ? 0 : stop.keys.length);
        synchronized (this) {
            out.isle = place.from.isle;
            out.lost = place.from.lost;
            out.isle.starts.add(out);
            place.start = out;
            place.stopped = place.rests;
        }
        return out;
    }

    private static boolean turns(Place place, Start missed, StepMap.Step stuck) {
        Isle isle = place.from.isle;
        if (place.others.isEmpty() || place.turned >= MOST_TURNED || isle.starts.stream().anyMatch(start -> start != missed && start.before == place) || isle.places.values().stream().anyMatch(one -> one.from == missed)) {
            return false;
        }
        StepArrival other = Collections.max(place.others, Comparator.comparingDouble(at -> towards(at.player, stuck.to)));
        place.others.remove(other);
        place.at = other;
        place.start = null;
        place.turned++;
        missed.lost = true;
        isle.starts.remove(missed);
        says("ROAD goes on from another arrival at %s, moving %.3f %.3f", at(other.node), other.player.motionX, other.player.motionZ);
        return true;
    }

    private static double towards(FastPlayer player, StepLand.Node to) {
        double x = to.x - player.posX;
        double z = to.z - player.posZ;
        return (player.motionX * x + player.motionZ * z) / Math.max(0.1, Math.hypot(x, z));
    }

    private static boolean isMoving(Place place) {
        FastPlayer player = place.at.player;
        return place.at.tick > 0 && Math.hypot(player.motionX, player.motionZ) > MOVING;
    }

    private static boolean goesOn(Start start) {
        return start.moves && start.node.stands() && !start.node.slime;
    }

    static List<StepPresser.Click> clicks(Place place) {
        List<StepPresser.Click> out = new ArrayList<StepPresser.Click>(place.from.running);
        out.addAll(place.at.clicks);
        return out;
    }

    static List<StepPresser.Click> running(Place place, int ticks) {
        return running(clicks(place), place.at.tick + ticks);
    }

    static List<StepPresser.Click> running(List<StepPresser.Click> clicks, int now) {
        return clicks.stream().filter(click -> click.blocks.stays() || click.blocks.staysOpen() || click.tick + click.blocks.busy() + StepPark.AFTER > now)
                .map(click -> new StepPresser.Click(click.blocks, click.tick - now)).collect(Collectors.toList());
    }

    private StepMap.Step leaving() {
        if (first.proof.rests()) {
            return null;
        }
        StepMap.Step next = leaving.poll();
        if (next != null) {
            return next;
        }
        synchronized (this) {
            Place front = known == null ? null : front(real, true);
            if (front == null || !judged.add(front.at.node.part)) {
                return null;
            }
            Set<Integer> places = new HashSet<Integer>();
            first.map.nodes.stream().filter(node -> node.part == front.at.node.part).flatMap(node -> steps.known(node).stream())
                    .filter(step -> !isLanded(key(step)) && left(step, StepLand.JUMP, known) < StepMap.NEVER)
                    .sorted(Comparator.comparingDouble(step -> left(step, StepLand.JUMP, known)))
                    .filter(step -> places.contains(step.to.id) || places.size() < StepProof.MOST_LEAVING && places.add(step.to.id)).forEach(leaving::add);
        }
        return leaving.poll();
    }

    private void rulesOut(StepMap.Step step) {
        if (isLanded(key(step)) || !first.proof.leavesAll(step)) {
            return;
        }
        synchronized (this) {
            costs(key(step), NO, Math::max);
            denied.add(key(step));
            stale = true;
        }
    }

    private synchronized List<StepMap.Step> asked() {
        opened = opened == 0L ? System.nanoTime() : opened;
        if (known == null || hands > FEW && real.busy == 0 || asking >= Math.max(1, hands / 2)) {
            return null;
        }
        Place front = front(real, true);
        boolean spent = checked > ASKS + (System.nanoTime() - opened) / ASKED * hands;
        List<StepMap.Step> out = front == null ? null : spent ? asks.soon(nextLine(front)) : asks.next(nextLine(front));
        out = out == null ? sideOf() : out;
        out = out == null && !spent ? exit() : out;
        asking += out == null ? 0 : 1;
        return out;
    }

    private List<StepMap.Step> sideOf() {
        for (StepMap.Step step = around.poll(); step != null; step = around.poll()) {
            List<StepMap.Step> out = asks.one(step);
            if (out != null) {
                return out;
            }
        }
        return null;
    }

    private List<StepMap.Step> exit() {
        for (StepLand.Node from = exits.peek(); from != null; from = exits.peek()) {
            List<StepMap.Step> all = new ArrayList<StepMap.Step>(steps.from(from));
            all.removeIf(step -> step.beside || dear.getOrDefault(key(step), 0.0) >= UNKNOWN || left(step, StepLand.JUMP, known) >= StepMap.NEVER);
            all.sort(Comparator.comparingDouble(step -> left(step, StepLand.JUMP, known)));
            for (StepMap.Step step : all) {
                List<StepMap.Step> out = asks.one(step);
                if (out != null) {
                    return out;
                }
            }
            exits.poll();
        }
        return null;
    }

    synchronized void answers(List<StepMap.Step> asked, StepAsks.Answer answer, long since) {
        asking--;
        checked += System.nanoTime() - since;
        answer = answer == StepAsks.Answer.YES && asked.size() == 1 && !StepRoadLeaps.isPlain(asked.get(0)) && asks.neededSpeed(asked.get(0)) ? StepAsks.Answer.MAYBE : answer;
        says("ROAD says %s to %s > %s, %d jumps, %.2f s", answer.name().toLowerCase(), at(asked.get(0).from), at(asked.get(asked.size() - 1).to), asked.size(), (System.nanoTime() - since) / 1.0e9);
        if (answer == StepAsks.Answer.YES) {
            stale |= cheered.add(key(asked.get(asked.size() - 1)));
            said.remove(key(asked.get(asked.size() - 1)), MAYBE);
        }
        if (answer == StepAsks.Answer.YES && (clears(asked.get(asked.size() - 1)) || dear.remove(key(asked.get(asked.size() - 1)), LIKE_MISSED))) {
            stale = true;
        }
        if (answer == StepAsks.Answer.YES && asked.size() == 1) {
            sure.add(key(asked.get(0)));
            StepVoyagePlan known = flights;
            if (known != null) {
                known.lands(asked.get(0).from.part, asked.get(0).to.part);
            }
        }
        if (answer == StepAsks.Answer.YES && asked.size() == 1 && asks.isOpen(asked)) {
            leaps.lands(asked.get(0));
        }
        boolean open = answer == StepAsks.Answer.MAYBE || answer == StepAsks.Answer.UNKNOWN;
        if (answer != StepAsks.Answer.YES && !(open && asked.size() == 1 && sure.contains(key(asked.get(0))))) {
            StepMap.Step last = asked.get(asked.size() - 1);
            long key = key(landed.contains(key(last)) ? asked.get(0) : last);
            answer = answer != StepAsks.Answer.NEVER && first.presses != null && !first.map.doors.runUps(last.from, task.world).isEmpty() ? StepAsks.Answer.MAYBE : answer;
            if (answer == StepAsks.Answer.NEVER || answer == StepAsks.Answer.NO) {
                untouched.remove(key);
            }
            double price = answer == StepAsks.Answer.NEVER || answer == StepAsks.Answer.NO ? NO : answer == StepAsks.Answer.MAYBE ? MAYBE : UNKNOWN;
            said.merge(key, price, Math::max);
            costs(key, price, Math::max);
            if (answer != StepAsks.Answer.MAYBE && answer != StepAsks.Answer.UNKNOWN && asked.size() == 1) {
                misses(last);
            }
            if (answer == StepAsks.Answer.NEVER) {
                denied.add(key);
            }
            if (answer == StepAsks.Answer.NEVER && !landed.contains(twin(key))) {
                costs(twin(key), NO, Math::max);
            }
            if (answer != StepAsks.Answer.NEVER && asked.size() == 1) {
                doubtful.add(key);
            }
            if (answer != StepAsks.Answer.NO && asked.size() == 1) {
                doubts(last);
            }
            priced++;
            stale = true;
        }
    }

    private boolean clears(StepMap.Step step) {
        Set<Long> all = doubted.get(step.from.part);
        easy.add(key(step));
        boolean out = dear.remove(key(step), MAYBE) || shadowed.remove(key(step)) && dear.getOrDefault(key(step), NO) <= UNKNOWN && dear.remove(key(step)) != null || all != null && all.contains(key(step)) && dear.getOrDefault(key(step), NO) <= UNKNOWN && dear.remove(key(step)) != null;
        if (all != null) {
            all.remove(key(step));
        }
        return out;
    }

    private void doubts(StepMap.Step step) {
        Set<Long> all = doubted.computeIfAbsent(step.from.part, k -> new HashSet<Long>());
        all.add(key(step));
        double price = Math.min(UNKNOWN, MAYBE * Math.max(1, all.size() - FEW_DOUBTS));
        all.forEach(key -> costs(key, price, Math::max));
        if (all.size() > FEW_DOUBTS) {
            shadows(step, price);
        }
    }

    private void shadows(StepMap.Step doubted, double price) {
        int count = 0;
        for (StepMap.Step step : steps.from(doubted.from)) {
            long key = key(step);
            boolean open = !step.beside && step.doors.isEmpty() && step.from.part != step.to.part && !landed.contains(key) && !needsSpeed.contains(key) && !easy.contains(key);
            if (open && dear.getOrDefault(key, 0.0) < price) {
                costs(key, price, Math::max);
                shadowed.add(key);
                count++;
            }
        }
        if (exited.add(doubted.from.part)) {
            exits.add(doubted.from);
        }
        if (count > 0) {
            says("ROAD doubts %d more jumps from %s, %.0f ticks", count, at(doubted.from), price);
        }
    }

    private Job picks() {
        int[][] proven;
        int asked;
        int seen;
        synchronized (this) {
            if (known == null) {
                renews();
            }
            seen = changes;
            if (!stale && rested == seen) {
                return null;
            }
            proven = stale ? proven() : null;
            stale = false;
            asked = ++plans;
        }
        Plan now = proven == null ? null : plans(Costs.KNOWN, proven, asked);
        boolean picks;
        boolean warns;
        synchronized (this) {
            if (now != null && now.asked > known.asked) {
                renews(now);
            }
            if (done) {
                return null;
            }
            picks = !tried.isEmpty() && isles.stream().anyMatch(isle -> front(isle, false) != null);
            warns = warns();
            proven = picks || warns ? proven() : null;
        }
        Plan beside = picks ? plans(Costs.OTHERS, proven, asked) : null;
        Plan wary = warns ? plans(Costs.WARY, proven, asked) : null;
        synchronized (this) {
            Job out = done ? null : picks(beside, wary);
            rested = out == null ? seen : -1;
            return out;
        }
    }

    private boolean warns() {
        if (warned == priced) {
            return false;
        }
        Place lead = front(real, true);
        if (lead != null && line(lead, null).stream().anyMatch(this::refuses)) {
            return true;
        }
        warned = priced;
        aside.clear();
        return false;
    }

    private Job picks(Plan beside, Plan wary) {
        Job again = again();
        if (again != null) {
            return again;
        }
        Place lead = front(real, true);
        List<Isle> on = new ArrayList<Isle>();
        if (lead != null) {
            places(line(lead, null));
            List<StepMap.Step> line = line(lead, on).stream().filter(step -> !landed.contains(key(step))).collect(Collectors.toList());
            ahead = line.stream().map(StepRoad::key).collect(Collectors.toList());
            line.stream().limit(UNSURE).filter(step -> cheered.contains(key(step)) && unrested.add(key(step))).forEach(unsure::add);
            line.stream().filter(step -> doubtful.remove(key(step))).forEach(step -> {
                says("ROAD asks the doubtful %s > %s before a piece is there", at(step.from), at(step.to));
                leaps.asks(step, line);
            });
            if (wary != null) {
                asides(wary);
            }
            drops(on);
        }
        Place front = leads(real);
        if (front != null && real.busy == 0 && (hands > FEW || turns++ % 2 == 0)) {
            return job(front, beside);
        }
        List<Isle> open = isles.stream().filter(isle -> isle != real && isle.end == null && isle.busy == 0 && !handsOver(isle))
                .sorted(Comparator.comparing((Isle isle) -> !on.contains(isle)).thenComparing(isle -> !aside.contains(isle)).thenComparing(isle -> effort(isle, on.contains(isle) ? on : aside))).collect(Collectors.toList());
        boolean whole = on.stream().anyMatch(isle -> isle.end != null);
        planned.clear();
        planned.addAll(on);
        planned.add(real);
        if (front != null && open.stream().noneMatch(on::contains) && (whole || real.busy < 2)) {
            return job(front, beside);
        }
        int share = hands <= FEW ? 0 : Math.min(MOST_BESIDE, hands * ON_PLAN / ALL / planned.size());
        boolean shares = true;
        Place later = null;
        for (Isle isle : open) {
            if (shares && !planned.contains(isle)) {
                shares = false;
                Job job = beside(planned.stream().filter(shared -> shared.end == null && shared.busy > 0 && shared.busy < share && !handsOver(shared)), beside);
                if (job != null) {
                    return job;
                }
            }
            Place place = leads(isle);
            if (place != null && targets.containsKey(target(place).to.part)) {
                later = later == null ? place : later;
            } else if (place != null) {
                return job(place, beside);
            }
        }
        later = later == null ? front : later;
        return later == null ? beside(beside) : job(later, beside);
    }

    private Job beside(Plan beside) {
        if (hands <= FEW) {
            return null;
        }
        return beside(isles.stream().filter(isle -> isle.end == null && isle.busy > 0 && isle.busy < MOST_BESIDE && !handsOver(isle)), beside);
    }

    private Job beside(Stream<Isle> shared, Plan beside) {
        for (Isle isle : shared.sorted(Comparator.comparing((Isle isle) -> !planned.contains(isle)).thenComparing(isle -> isle.busy)).collect(Collectors.toList())) {
            Place place = front(isle, false);
            if (place != null) {
                return job(place, beside);
            }
        }
        return null;
    }

    private double effort(Isle isle, List<Isle> on) {
        int at = on.indexOf(isle);
        double next = at < 0 || at + 1 >= on.size() ? 0.0 : left(on.get(at + 1).starts.get(0).node, null);
        return (isle.spent + LEAST_SPENT) * Math.max(LEAST_GAP, isle.least() - next);
    }

    private void drops(List<Isle> on) {
        int before = isles.size();
        isles.removeIf(isle -> isle != real && isle.busy == 0 && isle.end == null && isle.places.size() <= 1 && !on.contains(isle) && !aside.contains(isle) && joins.stream().noneMatch(join -> join.isle == isle));
        if (isles.size() < before) {
            stale = true;
            says("ROAD drops %d parts off the plan, %d parts", before - isles.size(), isles.size());
        }
    }

    private void asides(Plan wary) {
        warned = priced;
        aside.clear();
        plan = wary;
        Place lead = real.places.values().stream().min(Comparator.comparingDouble(place -> left(place.at.node, place.at.player))).get();
        places(line(lead, null));
        line(lead, aside);
        says("ROAD goes around over %d parts, %d parts", aside.size(), isles.size());
        plan = known;
        stale = true;
    }

    private boolean works(StepMap.Step step) {
        return landed.contains(key(step)) || sure.contains(key(step));
    }

    private boolean refuses(StepMap.Step step) {
        return dear.getOrDefault(key(step), 0.0) >= UNKNOWN && !works(step);
    }

    private boolean denies(StepMap.Step step) {
        return denied.contains(key(step)) && !landed.contains(key(step));
    }

    Place leads(Isle isle) {
        Place front = front(isle, false);
        if (front == null || !returns(front)) {
            return front;
        }
        return isle.places.values().stream().filter(place -> !place.busy && place.left < StepMap.NEVER)
                .sorted(Comparator.comparingDouble(place -> place.left + FAILED * place.fails)).limit(MOST_LEADS).filter(place -> !returns(place)).findFirst().orElseGet(() -> isle.busy > 0 ? null : saysBack(front));
    }

    private Place saysBack(Place front) {
        says("ROAD leads only back from %s, %d places, %.0f left, line %s", at(front.at.node), front.from.isle.places.size(), front.left, line(front, null).stream().limit(8).map(step -> at(step.to) + (front.from.isle.places.containsKey(step.to.part) ? " known" : "") + (isle(step.to.part) == front.from.isle ? " own" : isle(step.to.part) != null ? " part" : "")).collect(Collectors.joining(" > ")));
        return front.from.isle != real && front.fails >= MOST_BACK ? null : front;
    }

    private boolean returns(Place from) {
        Isle own = from.from.isle;
        double ticks = 0.0;
        for (StepMap.Step step : line(from, null)) {
            ticks += step.ticks;
            if (knows(own, from, step.to)) {
                return true;
            }
            if (step.to.aim || stops(own, step.to, ticks)) {
                return false;
            }
        }
        return false;
    }

    private static boolean knows(Isle own, Place from, StepLand.Node node) {
        Place known = own.places.get(node.part);
        return known != null && (known == from || known.at.node.stands() && !known.at.node.slime);
    }

    private boolean stops(Isle own, StepLand.Node node, double ticks) {
        Isle isle = isle(node.part);
        return isle != null && isle != own && (ticks > AHEAD || goesOn(isle));
    }

    Job again() {
        for (int i = agains.size(); i > 0; i--) {
            Again next = agains.poll();
            Place from = next.from;
            if (next.chain.isEmpty() ? !from.from.isle.places.containsValue(from) : !from.from.isle.starts.contains(from.from)) {
                continue;
            }
            if (from.busy) {
                agains.add(next);
                continue;
            }
            Job out = new Job(from);
            out.free = key(next.stuck);
            out.again = next.stuck;
            out.clicks = !next.stuck.doors.isEmpty();
            out.chain = next.chain;
            out.chained = Math.max(0, chained.getOrDefault(key(next.stuck), 0) - 1);
            out.line.add(next.stuck.from);
            out.line.add(next.stuck.to);
            out.to = next.stuck.to;
            double ticks = next.stuck.ticks;
            Place beyond = new Place(from.from, new StepArrival(next.stuck.to, from.at.player), 0.0);
            for (StepMap.Step step : out.to.stands() && !out.to.slime || out.to.aim ? Collections.<StepMap.Step>emptyList() : line(beyond, null)) {
                if (step.from != out.to) {
                    break;
                }
                ticks += step.ticks;
                out.line.add(step.to);
                out.to = step.to;
                if (step.to.aim || step.to.stands() && !step.to.slime || ticks > STRETCH) {
                    break;
                }
            }
            if (next.chain.isEmpty() && passes(out)) {
                continue;
            }
            says("ROAD asks %s > %s again from %s", at(next.stuck.from), at(next.stuck.to), at(from.at.node));
            return begins(out);
        }
        return null;
    }

    private void asksAgain(Place from, StepMap.Step stuck) {
        if (leaps.waits(stuck) || from.at.node.stands() && !from.at.node.slime && stuck.from.part != from.at.node.part) {
            return;
        }
        int asked = agained.getOrDefault(key(stuck), 0);
        Place behind = asked < MOST_AGAINS ? asked == MOST_AGAINS - 1 ? runsUp(from, stuck) : behind(from, stuck, asked + 1) : null;
        if (behind != null) {
            agained.put(key(stuck), asked + 1);
            agains.add(new Again(behind, stuck, Collections.<StepLand.Node>emptyList()));
        } else if (asked == 0) {
            alone.put(key(stuck), new Again(from, stuck, Collections.<StepLand.Node>emptyList()));
        }
    }

    private boolean chainsBounces(Place from, List<StepMap.Step> plan, StepMap.Step stuck) {
        int asked = chained.getOrDefault(key(stuck), 0);
        if (asked >= MOST_AGAINS || stuck.to.aim || !stuck.doors.isEmpty()) {
            return false;
        }
        LinkedList<Place> before = new LinkedList<Place>();
        if (from.at.node.slime) {
            before.addAll(contacts(from, MOST_BOUNCES + asked));
            while (!before.isEmpty() && before.stream().skip(1).anyMatch(place -> !place.at.node.slime)) {
                before.removeFirst();
            }
            if (before.isEmpty() || before.getFirst().at.node.slime) {
                return false;
            }
        }
        before.add(from);
        List<StepLand.Node> chain = before.stream().map(place -> place.at.node).collect(Collectors.toList());
        for (StepMap.Step step : plan) {
            if (step.from.part != step.to.part) {
                chain.add(step.to);
            }
            if (key(step) == key(stuck)) {
                break;
            }
        }
        if (chain.size() > MOST_BOUNCES + 2 || !before.getFirst().at.node.stands() || chain.subList(before.size(), chain.size() - 1).stream().anyMatch(node -> !node.slime)) {
            return false;
        }
        chained.put(key(stuck), asked + 1);
        agains.add(new Again(before.getFirst(), stuck, chain));
        return true;
    }

    private boolean chains(Place from, StepMap.Step stuck) {
        Place at = stuck.from.part == from.at.node.part ? from : from.from.isle.places.get(stuck.from.part);
        int asked = chained.getOrDefault(key(stuck), 0);
        if (at == null || asked >= MOST_AGAINS || stuck.from.slime || stuck.to.aim || landed.contains(key(stuck))) {
            return false;
        }
        if (!stuck.doors.isEmpty()) {
            return presses(at, stuck, asked);
        }
        List<Place> before = asked == MOST_AGAINS - 1 ? runUp(at, stuck) : contacts(at, asked + CHAINED);
        while (!before.isEmpty() && before.get(0).at.node.slime) {
            before.remove(0);
        }
        List<Place> behind = asked == 0 ? behindTakeoff(at, before.isEmpty() ? at : before.get(0), stuck) : Collections.<Place>emptyList();
        if (before.isEmpty() && behind.isEmpty()) {
            return false;
        }
        chained.put(key(stuck), asked + 1);
        behind.forEach(place -> agains.add(new Again(place, stuck, Arrays.asList(stuck.from, stuck.to))));
        if (before.isEmpty()) {
            return true;
        }
        List<StepLand.Node> chain = before.stream().skip(1).map(place -> place.at.node).collect(Collectors.toList());
        chain.addAll(Arrays.asList(stuck.from, stuck.to));
        agains.add(new Again(before.get(0), stuck, chain));
        return true;
    }

    private boolean presses(Place at, StepMap.Step stuck, int asked) {
        List<Place> before = asked == 0 && at.at.node.stands() ? Collections.singletonList(at) : contacts(at, asked);
        if (before.isEmpty() || before.get(0).at.node.slime) {
            return false;
        }
        chained.put(key(stuck), asked + 1);
        agains.add(new Again(before.get(0), stuck, Arrays.asList(stuck.from, stuck.to)));
        return true;
    }

    private List<Place> behindTakeoff(Place at, Place asked, StepMap.Step stuck) {
        List<Place> out = new ArrayList<Place>();
        for (Place place : at.from.isle.places.values()) {
            StepLand.Node node = place.at.node;
            if (node.stands() && !node.slime && !node.moved() && node.part != asked.at.node.part && node.part != stuck.from.part && node.part != stuck.to.part && away(place, stuck) <= RUN_UP && inLine(node, stuck) >= IN_LINE
                    && steps.from(node).stream().anyMatch(step -> step.to.part == stuck.from.part && !step.beside && step.doors.isEmpty())) {
                out.add(place);
            }
        }
        out.sort(Comparator.comparingDouble(place -> -inLine(place.at.node, stuck)));
        List<Place> nearest = out.subList(0, Math.min(MOST_IN_LINE, out.size()));
        if (!nearest.isEmpty()) {
            says("ROAD asks %s > %s from %d places behind the takeoff, first %s", at(stuck.from), at(stuck.to), nearest.size(), at(nearest.get(0).at.node));
        }
        return nearest;
    }

    private static double inLine(StepLand.Node node, StepMap.Step stuck) {
        double x = stuck.from.x - node.x;
        double z = stuck.from.z - node.z;
        double onX = stuck.to.x - stuck.from.x;
        double onZ = stuck.to.z - stuck.from.z;
        double size = Math.hypot(x, z) * Math.hypot(onX, onZ);
        return size == 0.0 ? 0.0 : (x * onX + z * onZ) / size;
    }

    private List<Place> runUp(Place at, StepMap.Step stuck) {
        List<Place> all = contacts(at, MOST_BEHIND);
        int first = all.size() - 1;
        while (first > 0 && away(all.get(first), stuck) < RUN_UP) {
            first--;
        }
        List<Place> out = new ArrayList<Place>();
        for (int i = Math.max(0, first); i < all.size(); i++) {
            if (i == first || away(all.get(i), stuck) > STEPS_AROUND) {
                out.add(all.get(i));
            }
        }
        return out;
    }

    private static double away(Place place, StepMap.Step stuck) {
        return Math.hypot(place.at.node.x - stuck.from.x, place.at.node.z - stuck.from.z);
    }

    private List<Place> contacts(Place from, int most) {
        LinkedList<Place> out = new LinkedList<Place>();
        for (Place leg = from; leg != null && out.size() < most; leg = leg.from.before) {
            if (!leg.at.clicks.isEmpty()) {
                break;
            }
            StepArrival at = leg.at;
            StepWorlds worlds = new StepWorlds(task).clicked(0, at.tick + StepRoadPiece.LATER, clicks(leg));
            FastPlayer[] states = ModelReplay.states(worlds.from(0), 0, leg.from.player.copy(), at.keys, at.yaws);
            LinkedList<Place> own = new LinkedList<Place>();
            for (int i = 1; i < states.length; i++) {
                StepLand.Node node = states[i].onGround ? ground.under(states[i], worlds.at(i)) : null;
                if (node == null || !node.stands() || node.part == from.at.node.part || node.part == (own.isEmpty() ? leg.from.node.part : own.getLast().at.node.part)) {
                    continue;
                }
                StepArrival contact = new StepArrival(new StepArrival(leg.from.node, leg.from.player), node, states[i].copy(), Arrays.copyOf(at.keys, i), Arrays.copyOf(at.yaws, i));
                own.add(new Place(leg.from, contact, left(node, states[i])));
            }
            while (!own.isEmpty() && out.size() < most) {
                Place last = own.removeLast();
                if (out.isEmpty() || out.getFirst().at.node.part != last.at.node.part) {
                    out.addFirst(last);
                }
            }
        }
        return out;
    }

    private static Place runsUp(Place from, StepMap.Step stuck) {
        Place next = before(from);
        for (int i = 0; i < MOST_BEHIND && next != null && apart(next.at.node, stuck.from) <= FARTHEST_BEHIND; i++) {
            if (away(next, stuck) >= RUN_UP) {
                return next;
            }
            next = before(next);
        }
        return behind(from, stuck, MOST_AGAINS);
    }

    private static Place behind(Place from, StepMap.Step stuck, int back) {
        Place out = null;
        Place next = from;
        for (int i = 0; i < MOST_BEHIND && back > 0 && next != null; i++) {
            next = before(next);
            if (next != null && apart(next.at.node, stuck.from) > FARTHEST_BEHIND) {
                return out;
            }
            if (next != null && next.at.node.part != stuck.from.part) {
                out = next;
                back--;
            }
        }
        return out;
    }

    private void asksJoined(Isle into) {
        for (Again again : new ArrayList<Again>(alone.values())) {
            Place now = again.from.from.isle == into ? into.places.get(again.from.at.node.part) : null;
            if (now != null && !landed.contains(key(again.stuck)) && behind(now, again.stuck, 1) != null) {
                alone.remove(key(again.stuck));
                asksAgain(now, again.stuck);
            }
        }
    }

    private static Place before(Place from) {
        Place before = null;
        for (Place place : from.from.isle.places.values()) {
            StepArrival at = place.at;
            boolean on = place.from == from.from && at.node.stands() && !at.node.slime && at.tick < from.at.tick && (before == null || at.tick > before.at.tick);
            for (int i = 0; on && i < at.tick; i++) {
                on = at.keys[i] == from.at.keys[i] && at.yaws[i] == from.at.yaws[i];
            }
            before = on ? place : before;
        }
        return before != null ? before : from.from.isle.places.values().stream().filter(place -> place != from && place.start == from.from).findFirst().orElse(from.from.before);
    }

    private static Place front(Isle isle, boolean busyToo) {
        return isle.places.values().stream().filter(place -> place.left < StepMap.NEVER && (busyToo || !place.busy))
                .min(Comparator.comparingDouble(place -> place.left + FAILED * place.fails)).orElse(null);
    }

    private Job job(Place from, Plan beside) {
        if (beside == null || from.from.isle.busy == 0) {
            return begins(from);
        }
        plan = beside;
        Place best = from.from.isle.places.values().stream().filter(place -> !place.busy && place.left < StepMap.NEVER)
                .sorted(Comparator.comparingDouble(place -> left(place.at.node, place.at.player) + FAILED * place.fails)).limit(MOST_LEADS).filter(place -> !returns(place)).findFirst().orElse(null);
        if (best == null) {
            plan = known;
            says("ROAD finds only ways back beside %s", at(from.at.node));
            return begins(from);
        }
        Job out = begins(best);
        plan = known;
        return out;
    }

    private Job begins(Place from) {
        Job out = target(from);
        for (int i = 0; i < MOST_OTHERS && targets.containsKey(out.to.part); i++) {
            from.busy = true;
            Place next = leads(from.from.isle);
            from.busy = false;
            if (next == null || next == from) {
                break;
            }
            from = next;
            out = target(from);
        }
        return begins(out);
    }

    private Job begins(Job out) {
        targets.merge(out.to.part, 1, Integer::sum);
        out.from.busy = true;
        out.isle = out.from.from.isle;
        out.isle.busy++;
        out.tries.forEach(key -> {
            marks(key);
            tried.merge(key, 1, Integer::sum);
        });
        return out;
    }

    private boolean runsUp(StepLand.Node from, StepLand.Node to) {
        return first.presses != null && from.stands() && from.part != to.part && !first.map.doors.runUps(from, task.world).isEmpty();
    }

    Job target(Place from) {
        Job out = new Job(from);
        for (StepMap.Step step : towards(from)) {
            out.line.add(step.to);
            out.clicks |= !step.doors.isEmpty();
            out.runsUp |= runsUp(step.from, step.to);
            if (step.from.part != step.to.part && !landed.contains(key(step))) {
                out.tries.add(key(step));
                out.refused |= denies(step);
            }
            out.to = step.to;
        }
        if (out.to == null) {
            out.to = from.at.node;
            from.fails++;
        }
        return out;
    }

    private List<StepMap.Step> towards(Place from) {
        Isle own = from.from.isle;
        List<StepMap.Step> out = new ArrayList<StepMap.Step>();
        double ticks = 0.0;
        int gains = 0;
        for (StepMap.Step step : line(from, null)) {
            if (!out.isEmpty() && step.from != out.get(out.size() - 1).to) {
                break;
            }
            ticks += step.ticks;
            out.add(step);
            Place there = own.places.get(step.to.part);
            boolean known = step.to.part == from.at.node.part || there != null && !(step.to.slime && there.at.player.motionY < bounce(step) - SAME_BOUNCE);
            gains = known && !step.to.aim ? gains : out.size();
            if (step.to.aim || stops(own, step.to, ticks) || ticks >= STRETCH && step.to.stands() && !step.to.slime && !known) {
                break;
            }
        }
        return new ArrayList<StepMap.Step>(out.subList(0, gains));
    }

    private static boolean goesOn(Isle isle) {
        return isle.end != null || !isle.places.isEmpty() && isle.places.values().stream().min(Comparator.comparingDouble(place -> place.left)).get().at.node.part != isle.starts.get(0).node.part;
    }

    private synchronized void ends(Job job, long took) {
        changes++;
        job.from.busy = false;
        targets.merge(job.to.part, -1, Integer::sum);
        targets.remove(job.to.part, 0);
        job.tries.forEach(key -> tried.computeIfPresent(key, (same, count) -> count > 1 ? count - 1 : null));
        Isle isle = job.isle.now();
        isle.busy--;
        isle.spent += took;
    }

    private void places(List<StepMap.Step> line) {
        double ticks = 0.0;
        for (StepMap.Step step : line) {
            ticks += step.ticks;
            if (isle(step.to.part) != null) {
                ticks = 0.0;
                continue;
            }
            if (isles.size() - recalled > MOST_ISLES || ticks < STRETCH || !step.to.stands() || step.to.slime || step.to.moved() || left(step.to, null) < STRETCH / 2.0 || isles.stream().anyMatch(isle -> isle.places.containsKey(step.to.part)) || shut.contains(step.to.part)) {
                continue;
            }
            FastPlayer rest = StepPark.rests(task.world, ground, step.to, task.origin());
            if (rest != null) {
                ticks = 0.0;
                begins(new Isle(), new Start(rest, step.to, false));
            }
        }
    }

    private void begins(Isle isle, Start start) {
        start.isle = isle;
        isle.starts.add(start);
        Place place = new Place(start, new StepArrival(start.node, start.player), left(start.node, null));
        place.start = start;
        isle.places.put(start.node.part, place);
        isles.add(isle);
    }

    private Isle isle(int part) {
        for (Isle isle : isles) {
            if (isle != real && !isle.places.isEmpty() && isle.starts.get(0).node.part == part) {
                return isle;
            }
        }
        return null;
    }

    void renews() {
        if (!stale) {
            return;
        }
        stale = false;
        renews(plans(Costs.KNOWN, proven(), ++plans));
    }

    private Plan plans(Costs costs, int[][] proven, int asked) {
        return new Plan(steps.untried(step -> price(step, costs), proven), costs, asked);
    }

    private void renews(Plan now) {
        known = now;
        plan = now;
        for (Isle isle : isles) {
            isle.places.values().forEach(place -> place.left = left(place.at.node, place.at.player));
        }
    }

    private double price(StepMap.Step step, Costs costs) {
        long key = key(step);
        double root = (rooted.isEmpty() || step.from.part == step.to.part || untouched.contains(key) ? 0.0 : rooted.getOrDefault(step.to.part, 0.0)) + risk(step, key);
        StepVoyagePlan own = flights;
        root += own == null || step.from.part == step.to.part ? 0.0 : own.own(step);
        if (!marked[mark(key)]) {
            return root;
        }
        double price = root + dear.getOrDefault(key, 0.0) + falls.getOrDefault(key, 0.0);
        return price + (costs == Costs.OTHERS ? TRIED * tried.getOrDefault(key, 0) : 0.0) + (costs == Costs.WARY && price >= UNKNOWN && !landed.contains(key) ? WARY : 0.0);
    }

    private double risk(StepMap.Step step, long key) {
        double risk = step.risk();
        return risk < LEAST_RISK || landed.contains(key) ? 0.0 : cheered.contains(key) ? risk * CHEERED : risk;
    }

    private int[][] proven() {
        Map<Integer, Set<Integer>> known = new HashMap<Integer, Set<Integer>>();
        for (Isle isle : isles) {
            int start = isle.starts.get(0).node.id;
            if (isle == real) {
                continue;
            }
            isle.places.values().forEach(place -> known.computeIfAbsent(place.at.node.id, k -> new HashSet<Integer>()).add(start));
            if (isle.end != null) {
                first.map.aims.forEach(aim -> known.computeIfAbsent(aim.id, k -> new HashSet<Integer>()).add(start));
            }
        }
        int[][] out = new int[first.map.nodes.size()][];
        known.forEach((node, starts) -> out[node] = starts.stream().mapToInt(i -> i).toArray());
        return out;
    }

    private double left(StepLand.Node node, FastPlayer player) {
        return left(node, player, plan);
    }

    private double left(StepLand.Node node, FastPlayer player, Plan plan) {
        if (node.aim) {
            return 0.0;
        }
        if (player == null || !StepBounces.springs(node)) {
            return plan.reach.left(node);
        }
        double speed = Math.max(StepLand.JUMP, player.motionY);
        double least = StepMap.NEVER;
        for (StepMap.Step step : steps.from(node)) {
            least = Math.min(least, left(step, speed, plan));
        }
        return least;
    }

    private boolean isWeak(StepMap.Step step, double speed) {
        return !weak.isEmpty() && StepBounces.springs(step.from) && speed <= weak.getOrDefault(key(step), 0.0) + SAME_BOUNCE;
    }

    private double left(StepMap.Step step, double speed, Plan plan) {
        if (step.beside || StepBounces.springs(step.from) && !StepPrices.UNTRIED.carried(step, speed)) {
            return StepMap.NEVER;
        }
        double after = step.to.aim ? 0.0 : steps.ends(step, plan.reach, speed);
        after = StepBounces.springs(step.to) && step.id() >= 0 ? Math.min(after, FAILED + plan.reach.beyond(step.id())) : after;
        return StepPrices.UNTRIED.cost(step, speed) + price(step, plan.costs) + (isWeak(step, speed) ? NO : 0.0) + after;
    }

    List<StepMap.Step> line(Place from, List<Isle> on) {
        List<StepMap.Step> out = new ArrayList<StepMap.Step>();
        Set<Long> seen = new HashSet<Long>();
        StepSpread.Reach reach = plan.reach;
        StepLand.Node at = from.at.node;
        double speed = speed(from);
        StepMap.Step into = null;
        StepMap.Step onto = null;
        double promised = 0.0;
        while (!at.aim && seen.add(state(at, speed))) {
            Isle isle = out.isEmpty() ? null : isle(at.part);
            if (isle != null) {
                if (on != null) {
                    on.add(isle);
                }
                if (isle.end != null) {
                    return out;
                }
            }
            int via = !StepBounces.springs(at) ? reach.via(at.id) : into == null ? StepSpread.NONE : reach.then(into.id(), speed);
            int place = StepSpread.Reach.place(via);
            boolean own = place != StepSpread.NONE && out.isEmpty() && from.from.isle.places.containsKey(first.map.nodes.get(place).part);
            if (place != StepSpread.NONE && !own) {
                Place there = isle == null ? null : isle.places.values().stream().filter(known -> known.at.node.id == place).findFirst().orElse(null);
                at = first.map.nodes.get(place);
                speed = there == null ? StepLand.JUMP : speed(there);
                into = null;
                continue;
            }
            into = via == StepSpread.NONE || own ? best(at, speed) : reach.step(via);
            if (onto != null && StepBounces.springs(at)) {
                promises(onto, at, speed, promised);
            }
            if (into == null) {
                return out;
            }
            onto = !StepBounces.springs(into.to) || into.id() < 0 ? null : !StepBounces.springs(at) ? into : onto;
            promised = steps.ends(into, reach, speed);
            speed = after(into, speed);
            at = into.to;
            out.add(into);
        }
        return out;
    }

    private StepMap.Step best(StepLand.Node at, double speed) {
        StepMap.Step out = null;
        double least = StepMap.NEVER;
        for (StepMap.Step step : steps.from(at)) {
            double left = left(step, speed, plan);
            if (left < least) {
                least = left;
                out = step;
            }
        }
        return out;
    }

    private static double speed(Place place) {
        return StepBounces.springs(place.at.node) ? Math.max(StepLand.JUMP, place.at.player.motionY) : StepLand.JUMP;
    }

    private double after(StepMap.Step step, double speed) {
        if (!StepBounces.springs(step.to)) {
            return StepLand.JUMP;
        }
        return StepBounces.springs(step.from) ? StepBounces.strength(speed, step.to.height - step.from.height) : bounce(step);
    }

    private static long state(StepLand.Node node, double speed) {
        return StepBounces.springs(node) ? node.id | Math.round(speed / SAME_STRENGTH) + 1L << 32 : node.id;
    }

    private double bounce(StepMap.Step onto) {
        return Math.min(onto.bounce, sprang.getOrDefault(key(onto), StepMap.NEVER));
    }

    private void sprang(StepArrival at) {
        long key = at.before == null || at.before.node == null ? 0L : key(at.before.node.part, at.node.part);
        if (key == 0L || !StepBounces.springs(at.node) || StepBounces.springs(at.before.node)) {
            return;
        }
        sprang.merge(key, at.player.motionY, Math::max);
        says("ROAD bounces %s > %s with %.2f up, at most %.2f", at(at.before.node), at(at.node), at.player.motionY, sprang.get(key));
        stale = true;
    }

    private void promises(StepMap.Step onto, StepLand.Node slime, double speed, double promised) {
        double least = steps.from(slime).stream().mapToDouble(step -> left(step, speed, plan)).min().orElse(StepMap.NEVER);
        double more = Math.min(NO, least - promised);
        if (more <= SHORT || more <= falls.getOrDefault(key(onto), 0.0) + 1.0) {
            return;
        }
        falls.put(key(onto), more);
        marks(key(onto));
        priced++;
        stale = true;
        says("ROAD bounces short after %s > %s, at %s with %.2f up %.0f left, planned %.0f", at(onto.from), at(onto.to), at(slime), speed, least, promised);
    }

    synchronized double least(Start start) {
        return start.isle.least();
    }

    synchronized Set<Integer> places(Start start) {
        return new HashSet<Integer>(start.isle.places.keySet());
    }

    synchronized Place best(Start start) {
        return front(start.isle, true);
    }

    synchronized long stood(Job job) {
        return job.line.stream().mapToLong(node -> stood.getOrDefault(node.part, 0L)).max().orElse(0L);
    }

    private static boolean gains(Isle isle, StepRoadPiece piece) {
        return piece.best == null || piece.reached.stream().filter(part -> !piece.known.contains(part)).map(isle.places::get)
                .anyMatch(place -> place != null && place.left < piece.best.left - BETTER);
    }

    double worth(StepArrival at) {
        return left(at.node, at.player, known);
    }

    StepArrival plays(Start from, StepArrival at) {
        FastPlayer player;
        List<StepPresser.Click> running;
        synchronized (this) {
            player = from.player;
            running = from.running;
        }
        StepArrival real = StepRoadSeams.plays(task, new Place(from, at, 0.0), at, player, running);
        if (real == null) {
            says("ROAD refuses a landing on %s from %s, %d keys, %d clicks and %d that run, it does not play in the whole world", at(at.node), at(from.node), at.keys.length, at.clicks.size(), running.size());
        }
        return real;
    }

    synchronized void lands(Start from, StepArrival at) {
        Place place = new Place(from, at, left(at.node, at.player));
        if (from.lost || from.renewed && !replays(place)) {
            return;
        }
        changes++;
        Isle isle = from.isle;
        Place known = isle.places.get(at.node.part);
        boolean further = known != null && known.at.node.id != at.node.id && at.node.stands() && place.left < known.left + (known.fails > 0 ? 1.0 : -1.0);
        if (known == null || at.node.slime && place.left < known.left - 1.0 || further) {
            if (further) {
                says("ROAD goes on from %s instead of %s on the same floor, %.0f instead of %.0f left", at(at.node), at(known.at.node), place.left, known.left);
            }
            isle.places.put(at.node.part, place);
            stale |= known == null && isle != real;
            takeoffs.remove(at.node.part);
            vain.remove(at.node.part);
            stale |= rooted.remove(at.node.part) != null;
        } else if (known.from == from && at.node.stands() && !at.node.slime && known.others.size() < MOST_OTHERS) {
            known.others.add(place.at);
        }
        joinsAt(known != null && known.from == from ? known : place, isle);
    }

    void hears() {
        if (!hearing.compareAndSet(false, true)) {
            return;
        }
        try {
            synchronized (this) {
                if (known == null) {
                    renews();
                }
            }
            if (System.nanoTime() - listened > HEARS_NANOS) {
                List<StepArrival> all = first.arrivals();
                takesOver(all.subList(heard > all.size() ? 0 : heard, all.size()));
                heard = all.size();
                listened = System.nanoTime();
            }
        } finally {
            hearing.set(false);
        }
    }

    private void takesOver(List<StepArrival> reached) {
        List<StepArrival> all = new ArrayList<StepArrival>();
        for (StepArrival at : reached) {
            StepLand.Node node = at.before == null || at.tick == 0 || at.guessed || at.slips ? null : ground.under(at.player, first.worlds(at).at(at.tick));
            if (node != null && left(node, at.player, known) < StepMap.NEVER) {
                all.add(StepRoadPiece.whole(realStart(), at, node));
            }
        }
        synchronized (this) {
            double before = real.least();
            all.forEach(at -> lands(realStart(), at));
            if (real.least() < before - BETTER) {
                gained = System.nanoTime();
                stale = true;
                says("ROAD takes over %d landings of the ordinary search, real %.0f > %.0f", all.size(), before, real.least());
            }
            if (real.end != null) {
                finishes();
            }
        }
    }

    synchronized boolean passes(Job job) {
        Isle isle = job.from.from.isle.now();
        Place there = isle.places.get(job.to.part);
        if (!job.chain.isEmpty() && there != null && there.from != job.from.start) {
            return true;
        }
        return job.to.aim ? isle.end != null : there != null && there.from != job.from.start && there.left < job.from.left;
    }

    int priced() {
        return priced;
    }

    Map<Long, Double> prices() {
        return new HashMap<Long, Double>(dear);
    }

    synchronized void learns(Map<Long, double[]> costs, Set<Long> lands, Start start) {
        int skip = (start.moves || start.node == first.map.start) && !StepBounces.springs(start.node) ? 0 : start.node.part;
        costs.forEach((key, cost) -> {
            if (skip != 0 && ((int) (key >> 32) == skip || (int) (twin(key) >> 32) == skip)) {
                return;
            }
            double[] all = spent.computeIfAbsent(key, k -> new double[2]);
            all[0] += cost[0];
            all[1] += cost[1];
            double price = Math.min(DEAREST, PER_FAILURE * Math.min(MOST_FAILURES, all[1]) + PER_FAILURE * (Math.pow(2.0, all[0] / DOUBLES) - 1.0));
            price = needsSpeed.contains(key) ? Math.min(UNKNOWN, price) : price;
            double old = dear.getOrDefault(key, 0.0);
            if (price > PER_FAILURE && price > old) {
                costs(key, price, (before, now) -> now);
                stale = true;
                priced += price > old * NOTABLE + PER_FAILURE ? 1 : 0;
            }
        });
        learns(lands);
    }

    private synchronized void learns(Set<Long> lands) {
        landed.addAll(lands);
        StepVoyagePlan known = flights;
        lands.forEach(key -> {
            if (known != null) {
                known.lands((int) (key >> 32), (int) (long) key);
            }
            landed.add(twin(key));
            if (dear.getOrDefault(key, 0.0) > 100.0) {
                says("ROAD hop %d > %d landed, was %.0f", key >> 32, key & 0xFFFFFFFFL, dear.get(key));
            }
            spent.remove(key);
            said.remove(key);
            stale |= dear.remove(key) != null;
        });
    }

    void misses(Map<Long, int[]> all) {
        all.forEach((key, missed) -> this.missed.merge(key, missed, StepRoad::adds));
    }

    static int[] adds(int[] a, int[] b) {
        int[] out = new int[Math.max(a.length, b.length)];
        for (int i = 0; i < out.length; i++) {
            out[i] = (i < a.length ? a[i] : 0) + (i < b.length ? b[i] : 0);
        }
        return out;
    }

    boolean deepens(List<StepLand.Node> nodes, StepMap steps) {
        boolean out = false;
        for (StepLand.Node to : missed.isEmpty() ? Collections.<StepLand.Node>emptyList() : nodes) {
            for (StepMap.Step step : steps.into(to)) {
                int[] before = step.beside || !step.doors.isEmpty() ? null : missed.get(key(step));
                if (before != null && !landed.contains(key(step))) {
                    step.deepens(before);
                    out |= step.deep() > 0;
                }
            }
        }
        return out;
    }

    private void ends(Start start, StepArrival at) {
        Place end = new Place(start, at, 0.0);
        Isle isle = start.isle.now();
        if (!start.lost && isle.end == null && (!start.renewed || replays(end))) {
            isle.end = end;
            stale = true;
            finishes();
        }
    }

    private synchronized void takes(Job job, Start start, StepRoadPiece piece) {
        Place from = job.from;
        Isle isle = start.isle.now();
        if (piece.end != null && job.to.aim && !start.lost) {
            Place end = new Place(start, piece.end, 0.0);
            isle.end = !start.renewed || replays(end) ? end : isle.end;
            stale = true;
        }
        boolean gains = isle.end != null && piece.end != null && job.to.aim || gains(isle, piece);
        gained = gains ? System.nanoTime() : gained;
        says("ROAD piece %s > %s %s, %s, %s plan, after %.1f s, %.1f flown, left %.0f > %.0f, %d parts, real %.0f", at(from.at.node), at(job.to), piece.end != null ? "lands" : "misses", piece.ending(), planned.contains(isle) ? "on" : aside.contains(isle) ? "beside" : "off", piece.took() / 1.0e9, piece.flown / 1.0e9, piece.least, isle.least(), isles.size(), real.least());
        dears();
        if (piece.isLetGo()) {
            from.fails += piece.reached.isEmpty() ? 1 : 0;
            finishes();
            return;
        }
        isle.misses = gains ? 0 : piece.end == null ? isle.misses + 1 : isle.misses;
        if (piece.end != null && !gains) {
            from.fails++;
            sprang(piece.end);
            idles(job, isle);
            Place there = isle.places.get(job.to.part);
            says("ROAD gains nothing at %s, known %b, %.0f left, worth %.0f, start lost %b, renewed %b, slime %b, part of its own %b", at(job.to), there != null, there == null ? 0.0 : there.left, worth(piece.end), start.lost, start.renewed, job.to.slime, isle(job.to.part) != null);
            if (there != null) {
                joinsAt(there, isle);
            }
        }
        if (piece.end == null && !gains && !job.to.aim && piece.searched() && !over()) {
            unreached(job.to);
        }
        if (piece.end == null && !gains && job.chain.isEmpty()) {
            if (!goesOn(start) || from.rests) {
                roots(job, piece);
            }
            fails(from, start, piece);
        } else if (piece.end == null && !gains && !over()) {
            closes(job.again, Math.min(UNKNOWN, dear.getOrDefault(key(job.again), 0.0) + BY_TAKEOFF));
        } else if (piece.end != null) {
            vain.remove(job.to.part);
            stale |= rooted.remove(job.to.part) != null;
        }
        finishes();
    }

    private void unreached(StepLand.Node node) {
        Isle isle = isles.stream().filter(one -> one != real && one.starts.get(0).node.part == node.part).findFirst().orElse(null);
        if (isle == null || ++isle.unreached < MOST_UNREACHED) {
            return;
        }
        isle.unreached = 0;
        int parts = scatters(isle);
        if (parts > 0) {
            says("ROAD never reaches %s, %d places behind it are entered as %d parts of their own", at(node), isle.places.size(), parts);
        }
    }

    int scatters(Isle isle) {
        Start root = isle.starts.get(0);
        List<Start> later = isle.starts.stream().filter(start -> !start.moves && apart(start.node, root.node) > SAME_ENTRY && start.running.stream().allMatch(click -> click.blocks.stays() || click.blocks.staysOpen())).collect(Collectors.toList());
        if (later.isEmpty()) {
            return 0;
        }
        int before = isles.size();
        List<Start> starts = new ArrayList<Start>(isle.starts);
        List<Place> places = new ArrayList<Place>(isle.places.values());
        starts.forEach(start -> start.lost = true);
        isles.remove(isle);
        for (Start start : later) {
            if (start.lost) {
                splits(start, starts, places, isle.end);
            }
        }
        starts.stream().filter(start -> start.lost && start.before != null && start.before.start == start).forEach(start -> start.before.start = null);
        stale = true;
        return isles.size() - before + 1;
    }

    private void finishes() {
        if (taken || real.end == null) {
            return;
        }
        StepRoadEnd end = new StepRoadEnd(first);
        taken = end.lands(real.end);
        done = taken;
        if (!taken) {
            Place broken = end.broken(real.end);
            done = broken == null && ++unbroken >= MOST_UNBROKEN;
            says("ROAD is refused, breaks at %s", broken == null ? "no place" : at(broken.at.node) + " tick " + end.tick(broken));
            renews(real, real.starts.get(0), broken == null ? real.end : broken);
            real.end = null;
            stale = true;
        }
    }

    private void dears() {
        Place front = front(real, true);
        if (!RouteWhy.on() || front == null || System.nanoTime() - told < TELLS) {
            return;
        }
        told = System.nanoTime();
        List<StepMap.Step> line = line(front, null);
        String out = line.stream().filter(step -> price(step, Costs.KNOWN) >= DEAR).limit(6)
                .map(step -> String.format(Locale.ROOT, "%s > %s +%.0f", at(step.from), at(step.to), price(step, Costs.KNOWN))).collect(Collectors.joining(" | "));
        says("ROAD front %s, %d fails, %.0f left, %d jumps, dear: %s", at(front.at.node), front.fails, front.left, line.size(), out);
    }

    private void roots(Job job, StepRoadPiece piece) {
        if (job.to.aim || !piece.searched() || over()) {
            return;
        }
        StepMap.Step stuck = stuck(job.from, line(job.from, null), piece);
        if (isle(job.to.part) == null) {
            shuns(stuck == null ? job.to : stuck.to);
            return;
        }
        if (stuck == null || stuck.to.part != job.to.part) {
            return;
        }
        int misses = vain.merge(job.to.part, 1, Integer::sum);
        if (misses == ASKS_AROUND) {
            looksAround(job.to);
        }
        if (misses >= MOST_VAIN) {
            rooted.put(job.to.part, Math.min(DEAREST, ROOT * (1 << Math.min(8, misses - MOST_VAIN))));
            says("ROAD misses the place %s %d times, %.0f ticks dearer", at(job.to), misses, rooted.get(job.to.part));
            priced++;
            stale = true;
        }
    }

    private void shuns(StepLand.Node to) {
        if (to.aim || isles.stream().anyMatch(isle -> isle.places.containsKey(to.part))) {
            return;
        }
        int misses = vain.merge(to.part, 1, Integer::sum);
        rooted.merge(to.part, SHUNNED[Math.min(misses, SHUNNED.length) - 1], Math::max);
        says("ROAD misses the new place %s %d times, %.0f ticks dearer", at(to), misses, rooted.get(to.part));
        priced++;
        stale = true;
        if (misses == ASKS_AROUND) {
            asksOthers(to);
        }
    }

    private void looksAround(StepLand.Node to) {
        if (!looked.add(to.part)) {
            return;
        }
        Set<Integer> from = new HashSet<Integer>();
        List<StepMap.Step> all = steps.into(to).stream().filter(step -> !step.beside && step.doors.isEmpty() && step.from.part != to.part && left(step.from, null) > left(to, null) && !sure.contains(key(step)) && !landed.contains(key(step)) && dear.getOrDefault(key(step), 0.0) < NO)
                .sorted(Comparator.comparing((StepMap.Step step) -> !reaches(step.from.part)).thenComparingDouble(step -> step.ticks)).filter(step -> from.add(step.from.part)).limit(MOST_AROUND).collect(Collectors.toList());
        around.addAll(all);
        all.forEach(step -> untouched.add(key(step)));
        says("ROAD looks around %s, %d more sides", at(to), all.size());
    }

    private void asksOthers(StepLand.Node to) {
        Set<Integer> from = new HashSet<Integer>();
        steps.into(to).stream().filter(step -> step.from.part != to.part && !step.from.slime && !tried.containsKey(key(step)) && !landed.contains(key(step)) && dear.getOrDefault(key(step), 0.0) < NO)
                .sorted(Comparator.comparing((StepMap.Step step) -> !reaches(step.from.part)).thenComparingDouble(step -> step.ticks)).filter(step -> from.add(step.from.part)).limit(MOST_OTHER_SIDES).forEach(step -> {
            says("ROAD asks %s from its other side %s", at(to), at(step.from));
            leaps.asks(step, Collections.singletonList(step));
        });
    }

    private static StepMap.Step stuck(Place from, List<StepMap.Step> plan, StepRoadPiece piece) {
        for (StepMap.Step step : plan) {
            boolean begun = step.from.part == from.at.node.part || piece.reached.contains(step.from.part);
            if (step.from.part != step.to.part && begun && !piece.reached.contains(step.to.part)) {
                return step;
            }
        }
        return null;
    }

    synchronized void stands(Job job, StepRoadPiece piece) {
        StepMap.Step stuck = over() ? null : stuck(job.from, line(job.from, null), piece);
        if (stuck != null && !landed.contains(key(stuck))) {
            leaps.lands(stuck);
        }
    }

    boolean bouncesTooWeakly(StepArrival at, StepMap.Step stuck) {
        double up = at.player.motionY;
        if (stuck.from.part != at.node.part || !StepBounces.springs(stuck.from) || isWeak(stuck, up)) {
            return false;
        }
        weak.put(key(stuck), up);
        stale = true;
        says("ROAD bounces too weakly at %s > %s with %.2f up", at(stuck.from), at(stuck.to), up);
        return true;
    }

    private void fails(Place from, Start root, StepRoadPiece piece) {
        from.fails++;
        if (!piece.searched() && from.fails <= MOST_AGAINS) {
            says("ROAD has no way on a piece's map from %s", at(from.at.node));
            return;
        }
        Isle isle = from.from.isle;
        if (piece.isVain() && isle != real && isle.places.size() == 1 && isles.contains(isle)) {
            shut.add(from.at.node.part);
            isles.remove(isle);
            isle.starts.forEach(start -> start.lost = true);
            stale = true;
            says("ROAD gives up the place %s, no jump leaves it from standstill, %d parts", at(from.at.node), isles.size());
            return;
        }
        List<StepMap.Step> plan = line(from, null);
        StepMap.Step stuck = stuck(from, plan, piece);
        if (stuck == null) {
            return;
        }
        stood.merge(stuck.from.part, piece.took(), Long::sum);
        askers.put(key(stuck), root);
        leaps.asks(stuck, plan);
        if (goesOn(root) && !from.rests) {
            stale = true;
            if (!turns(from, root, stuck)) {
                from.rests = true;
                says("ROAD stops first at %s, %s > %s misses in motion after %.1f s", at(from.at.node), at(stuck.from), at(stuck.to), piece.took() / 1.0e9);
            }
        }
        from.fails += piece.isVain() ? VAIN : 0;
        if (stuck.from.slime && chainsBounces(from, plan, stuck) || chains(from, stuck) && (stuck.from.swims() || stuck.from.dips())) {
            return;
        }
        if (from.from.isle == real && !stuck.from.slime && !stuck.from.aim && exited.add(stuck.from.part)) {
            exits.add(stuck.from);
        }
        untouched.remove(key(stuck));
        if (!stuck.to.aim && !sure.contains(key(stuck))) {
            looksAround(stuck.to);
        }
        if (piece.tried(stuck) && bouncesTooWeakly(from.at, stuck)) {
            asksAgain(from, stuck);
            return;
        }
        double old = dear.getOrDefault(key(stuck), 0.0);
        boolean rested = old < NO && !root.moves && root.node != first.map.start && stuck.from.part == from.at.node.part;
        if (rested && from.fails < FROM_REST) {
            from.fails++;
            asksAgain(from, stuck);
            return;
        }
        if (piece.isVain()) {
            asksAgain(from, stuck);
            return;
        }
        double more = Math.max(DEAR, PER_SECOND * piece.took() / 1.0e9);
        if (stuck.doors.isEmpty() && !stuck.from.slime && !landed.contains(key(stuck)) && !needsSpeed.contains(key(stuck))) {
            doubts(stuck);
        }
        says("ROAD stuck at %s > %s, %.0f ticks dearer, was %.0f", at(stuck.from), at(stuck.to), more, old);
        if (!denies(stuck)) {
            asksAgain(from, stuck);
        }
        double odds = StepOdds.missed(stuck, strikes.merge(key(stuck), 1, Integer::sum));
        costs(key(stuck), works(stuck) || needsSpeed.contains(key(stuck)) ? Math.max(old, Math.min(UNKNOWN, old + more)) : Math.max(refuses(stuck) && old >= NO ? NO : Math.max(old, odds), Math.min(MOST, old + Math.min(DEAREST, old) + more)), (before, now) -> now);
        pricesColumn(stuck, more);
        misses(stuck);
        priced++;
        stale = true;
    }

    private void pricesColumn(StepMap.Step stuck, double more) {
        for (StepMap.Step step : stuck.to.hangs() && !landed.contains(key(stuck)) ? steps.from(stuck.from) : new ArrayList<StepMap.Step>()) {
            if (sharesColumn(step.to, stuck.to) && !landed.contains(key(step))) {
                costs(key(step), Math.min(UNKNOWN, dear.getOrDefault(key(step), 0.0) + more), Math::max);
            }
        }
    }

    private static boolean sharesColumn(StepLand.Node rung, StepLand.Node of) {
        return rung.hangs() && rung.part != of.part && Math.floor(rung.x) == Math.floor(of.x) && Math.floor(rung.z) == Math.floor(of.z);
    }

    private synchronized Join joined() {
        while (!joins.isEmpty()) {
            Join join = joins.poll();
            Isle isle = join.isle;
            Isle into = join.place.from.isle.now();
            if (!isles.contains(isle) || !isles.contains(into) || into == isle || join.place.from.lost) {
                continue;
            }
            Start start = isle.starts.get(0);
            Place known = kept == null ? null : kept.onto(start, into);
            if (known != null) {
                joins(into, isle, start, known, null, null);
                finishes();
                continue;
            }
            join.start = start;
            join.spot = start.player;
            join.first = join.place.at;
            join.all.clear();
            join.all.add(join.place.at);
            join.all.addAll(join.place.others);
            join.running = new ArrayList<StepPresser.Click>(join.place.from.running);
            return join;
        }
        return null;
    }

    private void parks(Join join) {
        join.stop = null;
        join.fresh = false;
        for (StepArrival at : join.all) {
            long key = parking(at.player, join.spot);
            if (vainParks.contains(key) || over()) {
                continue;
            }
            join.fresh = true;
            List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>(join.running);
            clicks.addAll(at.clicks);
            join.stop = StepPark.onto(new StepWorlds(task).clicked(0, at.tick + StepRoadPiece.LATER, clicks), at, join.spot);
            if (join.stop != null) {
                join.at = at;
                return;
            }
            vainParks.add(key);
        }
    }

    private static long parking(FastPlayer from, FastPlayer spot) {
        long out = 0L;
        for (double at : new double[]{from.posX, from.posY, from.posZ, from.motionX, from.motionY, from.motionZ, spot.posX, spot.posY, spot.posZ}) {
            out = out * 1_000_003L + Double.doubleToLongBits(at);
        }
        return out;
    }

    private void parked(Join join) {
        for (int i = 0; i < MOST_JOINS; i++) {
            StepRoadSeams seams = seams(join);
            if (seams == null) {
                return;
            }
            seams.mender = leaps::mends;
            seams.renews(join.start, null);
            if (joins(join, seams)) {
                return;
            }
        }
        synchronized (this) {
            StepRoadSeams seams = seams(join);
            if (seams != null) {
                seams.renews(join.start, null);
                joins(join, seams);
            }
        }
    }

    private boolean waits(Join join) {
        Isle isle = join.isle;
        Isle into = join.place.from.isle.now();
        if (over() || !isles.contains(isle) || !isles.contains(into) || into == isle || join.place.from.lost) {
            return false;
        }
        Start start = isle.starts.get(0);
        if (start != join.start || start.player != join.spot || join.place.at != join.first) {
            joins.add(join);
            return false;
        }
        return true;
    }

    private synchronized boolean joins(Join join, StepRoadSeams seams) {
        if (!waits(join)) {
            return true;
        }
        if (!seams.fits(places(join.isle, join.start), join.isle.starts)) {
            return false;
        }
        joins(join.place.from.isle.now(), join.isle, join.start, join.onto, join.stop, seams);
        finishes();
        return true;
    }

    private synchronized StepRoadSeams seams(Join join) {
        if (!waits(join)) {
            return null;
        }
        Isle isle = join.isle;
        Isle into = join.place.from.isle.now();
        Start start = join.start;
        if (join.stop != null) {
            join.onto = join.at == join.first ? join.place : new Place(join.place.from, join.at, join.place.left);
            StepRoadSeams out = new StepRoadSeams(task, places(isle, start), isle.starts, isle.end);
            out.joins(start, join.onto, join.stop, running(join.onto, join.stop.keys.length));
            return out;
        }
        says("ROAD refuses a join at %s, asked before %b", at(start.node), !join.fresh);
        refuses(isle, join.place, !join.fresh);
        return null;
    }

    synchronized void refuses(Isle isle, Place place, boolean known) {
        Isle into = place.from.isle.now();
        if (known || ++isle.refused >= MOST_REFUSED) {
            advances(isle);
        } else if (into.places.size() > 1) {
            into.places.remove(place.at.node.part, place);
        }
    }

    private void joins(Isle into, Isle isle, Start start, Place place, StepPark.Stop stop, StepRoadSeams seams) {
        start.before = place;
        start.stop = stop;
        start.running = running(place, stop == null ? 0 : stop.keys.length);
        start.renewed = true;
        if (seams != null) {
            renews(isle, start, seams);
        } else if (stop != null || !start.running.isEmpty()) {
            renews(isle, start, (Place) null);
        }
        gained = isle.places.size() > 1 ? System.nanoTime() : gained;
        for (Start one : isle.starts) {
            one.isle = into;
            into.starts.add(one);
        }
        isle.places.forEach(into.places::putIfAbsent);
        joinsOn(into);
        into.end = into.end == null ? isle.end : into.end;
        into.busy += isle.busy;
        isle.into = into;
        isles.remove(isle);
        says("ROAD joins at %s, %d clicks still run, %d parts left", at(start.node), start.running.size(), isles.size());
        asksJoined(into);
        stale = true;
    }

    private static Set<Place> places(Isle isle, Start root) {
        Set<Place> all = new LinkedHashSet<Place>(isle.places.values());
        isle.starts.stream().filter(start -> start != root && start.before != null).forEach(start -> all.add(start.before));
        if (isle.end != null) {
            all.add(isle.end);
        }
        return all;
    }

    private void renews(Isle isle, Start root, Place wrong) {
        StepRoadSeams seams = new StepRoadSeams(task, places(isle, root), isle.starts, isle.end);
        seams.renews(root, wrong);
        renews(isle, root, seams);
    }

    private void renews(Isle isle, Start root, StepRoadSeams seams) {
        seams.applies();
        int before = isle.places.size();
        Place end = isle.end;
        List<Start> lost = isle.starts.stream().filter(start -> !seams.begun.contains(start)).collect(Collectors.toList());
        List<Place> broken = isle.places.values().stream().filter(place -> !seams.held.contains(place)).collect(Collectors.toList());
        isle.end = end != null && seams.held.contains(end) ? end : null;
        isle.places.values().removeAll(broken);
        isle.starts.removeAll(lost);
        lost.forEach(start -> start.lost = true);
        for (Start start : lost) {
            if (start.lost && !start.moves && start.running.stream().allMatch(click -> click.blocks.stays() || click.blocks.staysOpen())) {
                splits(start, lost, broken, end);
            }
        }
        isle.places.values().stream().filter(place -> lost.contains(place.start)).forEach(place -> place.start = null);
        says("ROAD behind %s %d of %d places hold, %d clicks still run, %d seams stopped anew, %d starts lost, end kept %b of %b, %.2f s", at(root.node), isle.places.size(), before, root.running.size(), seams.anew, lost.stream().filter(start -> start.lost).count(), isle.end != null, end != null, seams.took / 1.0e9);
    }

    private void splits(Start root, List<Start> starts, List<Place> places, Place end) {
        if (isle(root.node.part) != null) {
            return;
        }
        List<Start> own = starts.stream().filter(start -> start != root && after(start, root)).collect(Collectors.toList());
        List<Place> behind = places.stream().filter(place -> after(place.from, root)).collect(Collectors.toList());
        root.before = null;
        root.stop = null;
        root.lost = false;
        Isle out = new Isle();
        begins(out, root);
        for (Start start : own) {
            start.lost = false;
            start.isle = out;
            out.starts.add(start);
        }
        behind.forEach(place -> out.places.putIfAbsent(place.at.node.part, place));
        out.end = end != null && after(end.from, root) ? end : null;
    }

    private boolean replays(Place place) {
        StepArrival at = StepRoadSeams.plays(task, place, place.at, place.from.player, place.from.running);
        if (at == null) {
            return false;
        }
        place.at = at;
        place.others.clear();
        return true;
    }

    static boolean near(FastPlayer a, FastPlayer b, double most) {
        return a.onGround == b.onGround && Math.abs(a.posX - b.posX) < most && Math.abs(a.posY - b.posY) < most && Math.abs(a.posZ - b.posZ) < most
                && Math.abs(a.motionX - b.motionX) < most && Math.abs(a.motionY - b.motionY) < most && Math.abs(a.motionZ - b.motionZ) < most;
    }

    private static Start next(Isle isle) {
        Start old = isle.starts.get(0);
        Start best = null;
        long most = 0L;
        for (Start start : isle.starts) {
            boolean fits = start != old && !start.moves && start.running.isEmpty();
            long behind = fits ? isle.places.values().stream().filter(place -> after(place.from, start)).count() : 0L;
            if (behind > most) {
                most = behind;
                best = start;
            }
        }
        return best;
    }

    private static double apart(StepLand.Node a, StepLand.Node b) {
        return Math.hypot(Math.hypot(a.x - b.x, a.z - b.z), a.height - b.height);
    }

    private void advances(Isle isle) {
        Start next = next(isle);
        if (next != null) {
            advances(isle, next);
            return;
        }
        stale = true;
        isles.remove(isle);
        isle.starts.forEach(start -> start.lost = true);
    }

    private void advances(Isle isle, Start next) {
        isle.refused = 0;
        stale = true;
        isle.places.values().removeIf(place -> !after(place.from, next));
        isle.starts.stream().filter(start -> !after(start, next)).forEach(start -> start.lost = true);
        isle.starts.removeIf(start -> start == next || start.lost);
        isle.starts.add(0, next);
        next.before = null;
        next.stop = null;
        isle.end = isle.end != null && after(isle.end.from, next) ? isle.end : null;
        Place place = new Place(next, new StepArrival(next.node, next.player), left(next.node, null));
        place.start = next;
        isle.places.put(next.node.part, place);
    }

    private static boolean after(Start start, Start root) {
        for (Start at = start; at != null; at = at.before == null ? null : at.before.from) {
            if (at == root) {
                return true;
            }
        }
        return false;
    }
}
