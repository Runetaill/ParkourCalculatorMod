package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.concurrent.RunGroup;
import de.legoshi.parkourcalc.core.route.RouteAsk.Progress;
import de.legoshi.parkourcalc.core.route.RouteAsk.Route;
import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.button.PressLeg;
import de.legoshi.parkourcalc.core.route.button.PressSearch;
import de.legoshi.parkourcalc.core.route.far.RouteSteps;
import de.legoshi.parkourcalc.core.route.far.StepShorten;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.known.KnownClick;
import de.legoshi.parkourcalc.core.route.known.KnownLeg;
import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.HeldViews;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.PistonMove;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Path;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;
import de.legoshi.parkourcalc.core.route.smooth.RouteCalmed;
import de.legoshi.parkourcalc.core.route.smooth.RouteSwings;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.io.IOException;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class RouteJob {

    static final String FULL = "Route search failed: Ran out of memory";
    private static final int FAR_TICKS = 90;
    private static final int WHOLE_TICKS = 60;
    private static final int EXPLORE_SHARE = 4;
    private static final double USUAL_AREA = 40_000.0;
    static final double LONG_TICKS = 250.0;
    private static final long WIDEST_NANOS = 120_000_000_000L;
    private static final int SHARING_THREADS = 3;
    private static final long MOST_ALONE_NANOS = 30_000_000_000L;
    private static final double APART = 48.0;
    private static final long LATE_NANOS = 10_000_000_000L;
    private static final long TURN_NANOS = 1_000_000_000L;
    private static final int TURNS = 8;
    private static final long ALONE_NANOS = Runtime.getRuntime().availableProcessors() < 8 ? 2_000_000_000L : 500_000_000L;
    private static final long BUDGET_NANOS = 120_000_000_000L;
    private static final int SMOOTH_SHARE = 4;
    private static final int SMOOTH_ROUNDS = 4;
    private static final int LONG_SMOOTH_ROUNDS = 12;
    private static final long LATE_CALM_NANOS = 2_000_000_000L;
    private static final long LATE_ROW_NANOS = 60_000_000L;
    private static final long FIRST_VIEW_MILLIS = 300L;
    private static final long VIEW_MILLIS = 500L;
    private static final long SHORTEN_NANOS = 15_000_000_000L;
    private static final long SHORTEN_ROW_NANOS = 1_000_000_000L;
    private static final long SHORTEN_QUIET_NANOS = 5_000_000_000L;
    private static final long SHORTEN_MOST_QUIET_NANOS = 8_000_000_000L;
    private static final long SHORTEN_ENDS_NANOS = 20_000_000_000L;
    private static final long LONG_QUIET_NANOS = 10_000_000_000L;
    private static final long LONG_MOST_QUIET_NANOS = 40_000_000_000L;
    private static final long QUIET_NANOS = 6_000_000_000L;
    private static final long GAINS_COME_NANOS = 300_000_000L;
    private static final long CALM_ENDS_NANOS = 25_000_000_000L;
    private static final long LONG_CALM_ENDS_NANOS = 45_000_000_000L;
    private static final long STOP_MILLIS = 400L;
    private static final long LOOK_MILLIS = 10L;
    private static final int PRESS_SHARE = 2;
    private static final int CALMERS = 3;
    private static final long CUT_NANOS = 200_000_000L;
    private static final long JOINT_NANOS = 6_000_000_000L;
    private static final int JOINT_TICKS = 120;
    private static final int ROUGH_TICKS = 3;
    private static final double ROUGH = 30.0;
    private static final double WORTH_IT = 0.8;
    private static final double ROUGH_ROUTE = 1.0;
    private static final double CALM_ROUTE = 0.05;
    private static final double NOTICED = 0.01;
    private static final double NOTICED_TICKS = 80.0;
    private static final int IDLE_ROUNDS = 2;
    private static final int LONG_IDLE_ROUNDS = 4;
    private static final int AHEAD_SHARE = 4;
    private static final long AHEAD_NANOS = 1_500_000_000L;
    private static final long MAPS_NANOS = 3_000_000_000L;

    interface Told {
        void route(Route route);

        void progress(Progress progress);

        void sight(RouteSight sight);
    }

    static final class Worlds {
        RouteWorld search;
        RouteWorld now;
        RouteWorld later;
    }

    private final RouteAsk ask;
    private final PressSearch presser;
    private final Told told;
    private final RunGroup group = new RunGroup("pkc-route-run");
    private final ConstraintGoal goal;
    private final FastWorld[] worlds;
    private final FastWorld[] later;
    private final FastPlayer origin;
    private final float turnBefore;
    private final int[] spins;
    private final RouteCalmed calmer = new RouteCalmed();
    private final RowsBack back;
    private final RowsClicks clicks;
    private volatile RowsCut cut;
    private volatile KnownWays ways;
    private final long began = System.nanoTime();
    private volatile long firstAt;
    private final RouteViewer viewer;
    private final Object looking = new Object();
    private final Object calming = new Object();
    private final Progress progress = new Progress();
    private Path path;
    private Path raw;
    private volatile int ticks;
    private volatile int hands;
    private volatile BooleanSupplier lost = () -> false;
    private int quickFor;
    private volatile int calmings;
    private RouteSwings swings;
    private volatile long gainedAt;
    private long searchedUntil;
    private volatile RowsBack.Fit fit;
    private volatile boolean pressed;
    private volatile RoutePresser.Pressed newest;
    private volatile boolean pressEnds;
    private volatile boolean roams;
    private volatile boolean maps;
    private volatile boolean mapsFirst;
    private volatile boolean nowhere;
    private volatile long lostAt;
    private volatile long roamsAfter = Long.MAX_VALUE;
    private volatile boolean late;
    private volatile boolean mapped;
    private volatile boolean beyondPresses;
    private volatile RoutePresser.Pressed walked;
    private volatile int stops;
    private volatile boolean full;
    private volatile boolean hurries;
    private volatile Played current;

    RouteJob(RouteAsk ask, Worlds seen, Told told) {
        this.ask = ask;
        this.told = told;
        goal = ask.goal();
        presser = new PressSearch(ask.threads - 1, ask.hints);
        worlds = ModelReplay.until(RowsClicks.isIn(ask) ? PistonMove.moving(seen.search.timeline(), ask.blocks, ask.first) : PistonMove.launched(seen.search.timeline(), ask.blocks, ask.first), Math.min(RouteAsk.MOST_TICKS - 1, Math.max(ask.most, ask.old.size()) + 1));
        origin = ask.start.player(worlds[0], ask.template).following();
        viewer = new RouteViewer(goal.region(), origin, worlds[0]);
        if (!views()) viewer.ends();
        InputRow last = ask.before.isEmpty() ? null : ask.before.get(ask.before.size() - 1);
        turnBefore = last == null || last.isYawLocked() || last.getYaw() == null ? 0.0F : last.getYaw();
        spins = ask.shortens || ask.smooths || isKnownWithClicks() ? FacingTurn.spins(origin.yaw, RouteRows.play(ask.old, origin, worlds).yaws) : new int[0];
        later = seen.later == null ? null : PistonMove.launched(seen.later.timeline(), ask.blocksLater, ask.next());
        clicks = RowsClicks.of(ask, origin, worlds);
        back = later == null ? null : new RowsBack(ask, goal, origin, PistonMove.launched(seen.now.timeline(), ask.blocksNow, ask.next()), clicks);
    }

    private long mostNanos() {
        return ask.shortens ? Math.min(ask.budget, patience(ask.old.size())) : ask.budget;
    }

    private long patience(int size) {
        long rows = Math.max(SHORTEN_NANOS, size * SHORTEN_ROW_NANOS);
        return ask.budget <= BUDGET_NANOS ? rows : (long) (rows * ((double) ask.budget / BUDGET_NANOS));
    }

    private boolean spent() {
        long now = System.nanoTime() - began;
        return now > (ticks == 0 ? mostNanos() : walked != null && pressed ? ask.budget : ask.budget - Math.min(ask.budget / SMOOTH_SHARE, calmNanos(ticks)));
    }

    private boolean calmed(int size) {
        long now = System.nanoTime();
        if (ask.smooths) return now - began > ask.budget;
        return searchedUntil != 0L && calmed(searchedUntil, size, LATE_CALM_NANOS);
    }

    private boolean calmed(long since, int size, long least) {
        return System.nanoTime() - since > Math.min(calmNanos(size), Math.max(least, began + ask.budget - since));
    }

    private static long calmNanos(int ticks) {
        return ticks > FAR_TICKS ? LONG_CALM_ENDS_NANOS : CALM_ENDS_NANOS;
    }

    void hurry() {
        hurries = true;
    }

    void stop() {
        if (++stops > 1) {
            group.halt();
            return;
        }
        RunGroup own = group;
        Thread ends = new Thread(() -> {
            try {
                Thread.sleep(STOP_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            own.halt();
        }, "pkc-route-stop");
        ends.setDaemon(true);
        ends.start();
    }

    void forget() {
        stops = 2;
        group.halt();
    }

    void run() {
        RouteWhy.begins("SEARCH from row %d, %d threads, %.0f s, clicks allowed %b", ask.first, ask.threads, ask.budget / 1.0e9, ask.presses);
        ways = ask.ways == null || ask.smooths ? null : KnownWays.open(Paths.get(ask.ways), worlds[0], origin);
        tell(false);
        Thread smoother = group.thread("pkc-route-calm", this::smooth);
        smoother.start();
        group.thread("pkc-route-memory", this::watch).start();
        if (views()) group.thread("pkc-route-view", this::view).start();
        if (!ask.presses && !ask.shortens && !ask.smooths) group.thread("pkc-route-switches", this::switches).start();
        if (!ask.smooths && clicks == null) group.thread("pkc-route-swap", this::swap).start();
        try {
            if (ask.smooths) given();
            else search();
        } catch (InterruptedException | CancellationException stopped) {
            stops = Math.max(1, stops);
        } catch (Throwable t) {
            t.printStackTrace();
            full = t instanceof OutOfMemoryError;
            if (!full) progress.failure = "Route search failed: " + t;
            else if (ticks == 0) progress.failure = FULL;
        }
        synchronized (this) {
            searchedUntil = System.nanoTime();
            progress.searched = stops == 0 && progress.failure == null;
            RouteWhy.says("SEARCH OVER with %d ticks because %s", ticks, progress.failure != null ? progress.failure : stops > 0 ? "it was stopped" : full ? "the memory is full" : spent() ? "its time was spent" : "nothing was left to try");
            told.progress(progress);
            RouteTimes.says("of the whole search");
            notifyAll();
        }
        if (ways != null) keeps();
        try {
            smoother.join();
            boolean calms = smoothsFully() && ticks > 0 && !pressed && stops < 2 && !group.halted();
            Path joint = calms && System.nanoTime() - began < ask.budget ? beside(() -> joint(path)) : null;
            Offer last = joint == null ? null : offer(joint);
            if (last != null) shows(last);
            progress.rough = ticks > 0 && !pressed && fit == null && path == raw && RouteCalmed.worth(task(path), path) > ROUGH_ROUTE * ticks;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            e.printStackTrace();
        } finally {
            if (views()) sees();
            RouteTimes.says("at the end");
            System.out.println(summary());
            progress.over = true;
            tell(false);
            group.halt();
        }
    }

    private void switches() {
        FastWorld world = worlds[0];
        int[] low = {world.minX(), world.minY(), world.minZ()};
        int[] high = {world.maxX(), world.maxY(), world.maxZ()};
        progress.leavesSwitches = !PressedBlocks.findAll(world, low, high).isEmpty();
    }

    private String summary() {
        String kind = ask.smooths ? "Smooth" : ask.shortens || ask.alone ? "Improve" : "Search";
        String found = ticks == 0 ? "no route" : String.format(Locale.ROOT, "%d ticks, the first after %.1f s", ticks, (firstAt - began) / 1.0e9);
        return String.format(Locale.ROOT, "[PKC-ROUTE] %s from tick %d, %d old ticks, clicks %s, %d threads, %d MB, over after %.1f s: %s", kind, ask.first + 1, ask.old.size(),
                ask.presses ? "allowed" : "none", ask.threads, Runtime.getRuntime().maxMemory() >> 20, (System.nanoTime() - began) / 1.0e9, found);
    }

    private void keeps() {
        Path way = clicks != null || pressed ? null : raw;
        Played played = way == null ? null : played(way);
        if (played != null) ways.whole(origin, played.keys, played.yaws, Collections.<KnownClick>emptyList(), played.end());
        RoutePresser.Pressed found = clicks == null && pressed ? newest : null;
        if (found != null) {
            FastWorld[] seen = found.worlds.on(RouteWorld.stretched(worlds, RouteAsk.MOST_TICKS), 0);
            FastPlayer[] states = ModelReplay.states(seen, 0, origin, found.keys, found.yaws);
            ways.whole(origin, found.keys, found.yaws, Arrays.stream(found.clicks).mapToObj(click -> KnownClick.looks(click, found.pitches[click])).collect(Collectors.toList()), states[states.length - 1]);
        }
        Thread keeper = new Thread(() -> {
            try {
                ways.write();
            } catch (IOException | RuntimeException e) {
                e.printStackTrace();
            }
        }, "pkc-route-keep");
        keeper.setPriority(Thread.MIN_PRIORITY);
        keeper.start();
    }

    private boolean recalls() {
        if (ways == null || clicks != null || isKnownWithClicks()) return false;
        for (KnownLeg leg : ways.wholes(origin)) {
            if (!over() && (leg.clicks.isEmpty() ? lands(leg.keys, leg.yaws) : ask.presses && presses(leg))) {
                RouteWhy.says("KNOWN route of %d ticks from an earlier press", leg.keys.length);
                break;
            }
        }
        return ticks > LONG_TICKS;
    }

    private boolean presses(KnownLeg leg) {
        FastWorld[] plain = RouteWorld.stretched(worlds, RouteAsk.MOST_TICKS);
        double[] pitches = new double[leg.keys.length];
        leg.clicks.forEach(click -> pitches[click.tick] = click.pitch());
        RoutePresser.Known known = new RoutePresser.Known(leg.keys, leg.yaws, pitches, leg.clicks.stream().mapToInt(click -> click.tick).toArray());
        RoutePresser.Pressed found = presser.pressed(pressing(1, plain, this::over), ask.pitch, back != null, known);
        if (found == null || !lands(found, plain)) return false;
        walks(found);
        return true;
    }

    private void watch() {
        if (!fills()) return;
        if (ticks > 0) {
            RouteWhy.says("MEMORY IS FULL, the search ends with %d ticks", ticks);
            full = true;
            if (!fills()) return;
        }
        RouteWhy.says("OUT OF MEMORY");
        progress.failure = FULL;
        stops = Math.max(1, stops);
        group.halt();
    }

    private static boolean fills() {
        HeapFloor heap = new HeapFloor();
        while (!heap.isFull()) {
            try {
                Thread.sleep(LOOK_MILLIS);
            } catch (InterruptedException e) {
                return false;
            }
            RouteWhy.looks();
        }
        return true;
    }

    private boolean views() {
        return !ask.shortens && !ask.smooths;
    }

    private void view() {
        try {
            Thread.sleep(FIRST_VIEW_MILLIS);
            while (ticks == 0) {
                sees();
                Thread.sleep(VIEW_MILLIS);
            }
        } catch (InterruptedException over) {
            Thread.currentThread().interrupt();
        }
    }

    private void sees() {
        synchronized (looking) {
            try {
                if (ticks == 0) shows(viewer.looks(roams ? null : presser));
            } catch (CancellationException stopped) {
                return;
            } catch (RuntimeException e) {
                e.printStackTrace();
            }
        }
    }

    private synchronized void shows(RouteSight sight) {
        if (ticks == 0) told.sight(sight);
    }

    private interface Work<T> {
        T get();
    }

    private <T> T beside(Work<T> work) throws InterruptedException {
        List<T> out = Collections.synchronizedList(new ArrayList<T>());
        Thread t = group.thread("pkc-route-calm", () -> out.add(work.get()));
        t.start();
        t.join();
        return out.isEmpty() ? null : out.get(0);
    }

    private synchronized void tell(boolean smoothing) {
        progress.smoothing = smoothing;
        told.progress(progress);
    }

    private boolean stopped() {
        return stops > 0;
    }

    private boolean over() {
        return stops > 0 || full || pressEnds || hurries && ticks > 0 || spent();
    }

    private int bound() {
        int most = ask.most < RouteAsk.MOST_TICKS ? ask.most + 1 : 0;
        return ticks > 0 ? ticks : most;
    }

    private RouteEngine.Task task(int threads, BooleanSupplier over) {
        return new RouteEngine.Task(worlds[0], worlds.length == 1 ? null : worlds, origin, goal, threads, this::bound, over,
                work -> group.thread("pkc-route-hunt", work)).tells(viewer);
    }

    private synchronized void given() {
        if (clicks != null && clicks.lost() != null) {
            progress.failure = "Route search failed: " + clicks.lost();
            return;
        }
        Played old = RouteRows.play(ask.old, origin, worlds);
        Path way = laid(old.keys, old.yaws, clicks == null ? null : clicks.views);
        List<InputRow> rows = rows(way);
        Offer offer = rows == null ? null : offer(rows, worlds, UnaryOperator.identity());
        if (offer == null) return;
        offer.takes();
        path = raw = way;
        swings = new RouteSwings(origin.yaw, way);
        gains(way.keys.length);
    }

    private void search() throws InterruptedException {
        if (recalls()) {
            if (pressed) shorten(walked);
            else shorten(best(), this::over);
            return;
        }
        boolean apart = isApart();
        AtomicReference<RouteSteps.Doors> near = new AtomicReference<RouteSteps.Doors>();
        maps = true;
        mapsFirst = apart;
        Thread mapper = apart ? task(1, this::over).beside(() -> maps(near)) : null;
        RouteSteps.Doors doors = apart ? mapped(mapper, near, mapsAlone()) : null;
        mapsFirst = false;
        boolean gone = doors != null && doors.left >= LONG_TICKS;
        if (gone) {
            roams = true;
            RouteWhy.says("LONG WAY over doors, %.0f ticks left on the map, all threads", doors.left);
            doors.run();
            doors = null;
            if (walked != null && !over()) shorten(walked);
            if (ticks > 0 || over()) return;
            roams = false;
        }
        RouteWhy.says("NEAR SEARCH, all kinds of search side by side, goal apart %b", apart);
        Thread parts = null;
        if (isKnownWithClicks()) {
            FastWorld[] plain = RouteWorld.stretched(worlds, RouteAsk.MOST_TICKS);
            RoutePresser.Pressed known = presser.pressed(pressing(1, free(), plain, this::over), ask.pitch, back != null, known());
            if (known != null && (ask.old.size() > LONG_TICKS || spins.length > 0)) {
                walks(known);
                shorten(known);
                if (ticks > 0 || over()) return;
            } else if (known != null) parts = task(1, this::over).beside(() -> shorten(known, partsThreads(), presser::hears));
        } else if (ask.presses && !ask.shortens) parts = task(1, this::over).beside(this::shortensPressed);
        int taken = parts == null ? 0 : partsThreads();
        mapper = apart ? mapper : task(1, this::over).beside(() -> maps(near));
        Thread press = ask.presses ? task(1, this::over).beside(() -> press(taken)) : null;
        if (ask.known != null) {
            Played known = RouteRows.play(ask.known, origin, worlds);
            if (goal.reached(known.probe(known.keys.length, worlds[0]))) lands(known.keys, known.yaws);
        }
        Thread given = ask.shortens ? task(1, this::over).beside(() -> shorten(ask.old)) : null;
        BooleanSupplier ends = () -> over() || settled();
        boolean ahead = given == null && !isKnownWithClicks();
        hands = isKnownWithClicks() ? 1 : ahead ? Math.max(1, ask.threads - ask.threads / AHEAD_SHARE) : ask.threads;
        RouteHops hops = new RouteHops(this::hands);
        boolean far = ask.shortens && ask.old.size() > WHOLE_TICKS;
        Thread first = far ? given : task(1, ends).beside(() -> {
            hops.search(task(ask.threads, ends).until(() -> isLongWay() || ticks == 0 && hops.firstPossibleTick() >= FAR_TICKS), this::lands);
            hops.forgets();
        });
        BooleanSupplier alone = () -> first.isAlive() && ticks == 0 && System.nanoTime() - began < ALONE_NANOS;
        BooleanSupplier late = () -> ends.getAsBoolean() || ticks == 0 && System.nanoTime() - began > AHEAD_NANOS;
        Thread steps = ahead ? task(1, ends).beside(ask.presses ? () -> RouteSteps.throwsAhead(task(ask.threads, late).until(() -> ticks > 0), this::lands) : () -> steps(ends, alone)) : null;
        doors = doors == null ? mapped(mapper, near, apart ? 0L : mapsAlone()) : doors;
        if (mapper.isAlive() && (steps == null || ask.presses) && ticks == 0 && !far && !over() && !isKnownWithClicks()) {
            hands = 1;
            steps(() -> ends.getAsBoolean() || near.get() != null, () -> false);
        }
        mapper.join();
        nowhere = false;
        doors = doors == null ? near.getAndSet(null) : doors;
        roams |= apart && doors != null && doors.left >= LONG_TICKS;
        while (doors == null && alone.getAsBoolean()) first.join(LOOK_MILLIS);
        hands = 1;
        if (steps != null && !ask.presses) steps.join();
        if (given != null) given.join();
        roamsAfter = doors == null ? Long.MAX_VALUE : LATE_NANOS;
        if (ticks == 0 && doors != null && !over()) {
            doors.run();
            doors = null;
            mapped = true;
            if (walked != null && (roams || ticks > LONG_TICKS)) {
                roams = true;
                if (!over()) shorten(walked);
                return;
            }
        } else if ((steps == null || ask.presses) && ticks == 0 && !far && !over() && !isKnownWithClicks()) steps(ends, () -> false);
        hands = ticks <= WHOLE_TICKS ? Math.max(1, ask.threads / 2) : 1;
        for (int known = 0; given == null && !pressed && ticks != known && !ends.getAsBoolean(); ) {
            Path from = best();
            known = from.keys.length;
            if (known > LONG_TICKS) shorten(from, ends);
            if (known > WHOLE_TICKS) {
                if (!ends.getAsBoolean()) shorten(rows(best()));
                break;
            }
            new StepShorten().shorten(task(Math.max(1, ask.threads - hands), ends), seeds -> seeds.take(from.keys, from.yaws), this::lands);
        }
        first.join();
        if (steps != null) steps.join();
        if (press != null) press.join();
        if (parts != null) parts.join();
    }

    private boolean isApart() {
        AABB to = GoalArea.closed(goal.region(), origin);
        return Far.of(Far.of(to.min.x - origin.posX, to.min.z - origin.posZ), to.min.y - origin.posY) >= APART;
    }

    private long mapsAlone() {
        double wide = (worlds[0].maxX() - worlds[0].minX() + 1.0) * (worlds[0].maxZ() - worlds[0].minZ() + 1.0);
        return (long) (Math.min(MOST_ALONE_NANOS, WIDEST_NANOS / ask.threads) * Math.max(1.0, wide / USUAL_AREA));
    }

    private boolean roams() {
        if (!roams && ticks == 0 && System.nanoTime() - began > roamsAfter) {
            late = true;
            roams = true;
        }
        return roams;
    }

    private boolean stopsPressing() {
        return roams() && !(late && walked == null);
    }

    private RouteSteps.Doors mapped(Thread mapper, AtomicReference<RouteSteps.Doors> near, long alone) throws InterruptedException {
        while (mapper.isAlive() && !nowhere) {
            mapper.join(LOOK_MILLIS);
            nowhere = lostAt != 0L && System.nanoTime() - lostAt > alone;
        }
        RouteSteps.Doors doors = near.getAndSet(null);
        nowhere &= doors == null;
        return doors;
    }

    private void maps(AtomicReference<RouteSteps.Doors> near) {
        try {
            RouteSteps.Doors doors = doors();
            roams = doors != null && doors.left >= LONG_TICKS;
            beyondPresses = doors != null && doors.left >= PressSearch.MOST_TICKS;
            near.set(doors);
        } finally {
            maps = false;
        }
    }

    private boolean isLongWay() {
        return roams && !late && ticks == 0;
    }

    private boolean sharesWithWidest() {
        return nowhere || maps && lostAt != 0L && ask.threads >= SHARING_THREADS && !isApart();
    }

    private boolean waitsForMap() {
        return maps && !sharesWithWidest() && ticks == 0 && (mapsFirst || System.nanoTime() - began > MAPS_NANOS);
    }

    private boolean pressesNow() {
        return late && (mapped || ticks > 0 || presser.hasClimbed() && !beyondPresses || (System.nanoTime() - began) / TURN_NANOS % TURNS == 0);
    }

    private boolean pressRests() {
        return waitsForMap() || late && !pressesNow() || restsFromPressing();
    }

    private boolean restsFromPressing() {
        return ticks == 0 && isLate() && lost.getAsBoolean() && !presser.hasClimbed() && (System.nanoTime() - began) / TURN_NANOS % 2 == 1;
    }

    private boolean pressIsOver() {
        try {
            while (pressRests() && !over()) {
                Thread.sleep(LOOK_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return true;
        }
        return over() || stopsPressing() || !pressed && settled();
    }

    private boolean isLate() {
        return System.nanoTime() - began > LATE_NANOS;
    }

    private RouteSteps.Doors doors() {
        if (!ask.presses || ask.shortens || ask.known != null || isKnownWithClicks()) return null;
        FastWorld[] plain = RouteWorld.stretched(worlds, RouteAsk.MOST_TICKS);
        RouteEngine.Task task = task(ask.threads, this::over).with(() -> sharesWithWidest() ? Math.max(1, ask.threads - Math.max(1, ask.threads / (nowhere ? EXPLORE_SHARE : 2))) : waitsForMap() || roams() && !pressesNow() ? ask.threads : presser.needsAll() && !isLate() ? 1 : (ask.threads + 1) / PRESS_SHARE).until(() -> ticks > 0);
        return RouteSteps.doors(task, new PressLeg(new HopScenes()), ask.hints, ask.pitch, back != null, ways, () -> lostAt = System.nanoTime(), found -> {
            boolean taken = takes(found, plain);
            if (taken && (found.clicks.length > 0 || found.keys.length > LONG_TICKS)) walks(found);
            return taken;
        });
    }

    private boolean takes(RoutePresser.Pressed found, FastWorld[] plain) {
        return found.clicks.length == 0 ? lands(found.keys, found.yaws) : lands(found, plain);
    }

    private synchronized void walks(RoutePresser.Pressed found) {
        walked = walked == null || found.keys.length < walked.keys.length ? found : walked;
    }

    private void shortensPressed() {
        try {
            while (newest == null && !over()) Thread.sleep(LOOK_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        }
        if (!over() && !roams) shorten(newest, partsThreads(), presser::hears);
    }

    private int partsThreads() {
        return Math.max(1, ask.threads / 2);
    }

    private void shorten(RoutePresser.Pressed way) {
        if (way.clicks.length == 0) shorten(laid(way.keys, way.yaws, null), this::over);
        else shorten(way, ask.threads, found -> {
        });
    }

    private void shorten(RoutePresser.Pressed way, int threads, Consumer<RoutePresser.Pressed> tells) {
        FastWorld[] plain = RouteWorld.stretched(worlds, RouteAsk.MOST_TICKS);
        RouteEngine.Task task = pressing(threads, plain, this::over);
        RoutePresser.Pressed[] now = {way};
        new RowsParts(whole(way, plain), goal, ask.hints, (keys, yaws, clicks) -> {
            RoutePresser.Pressed next = now[0].worlds.moved(free(), plain, keys, spins.length == 0 ? yaws : FacingTurn.followed(origin.yaw, yaws, spins, ask.old.size()), clicks);
            if (next == null || !takes(next, plain)) return null;
            now[0] = next;
            tells.accept(next);
            return whole(next, plain);
        }, () -> {
            RoutePresser.Pressed other = newest;
            if (other == null || other.keys.length >= now[0].keys.length) return null;
            now[0] = other;
            return whole(other, plain);
        }).shorten(task);
    }

    private FastPlayer free() {
        FastPlayer from = origin.copy();
        from.follows = spins.length == 0;
        return from;
    }

    private void shorten(Path way, BooleanSupplier over) {
        FastWorld[] plain = RouteWorld.stretched(worlds, way.keys.length + 1);
        RowsParts.Whole whole = whole(way, plain);
        if (whole == null) return;
        int[] size = {way.keys.length};
        new RowsParts(whole, goal, ask.hints, (keys, yaws, clicks) -> {
            if (!lands(keys, yaws)) return null;
            size[0] = keys.length;
            return whole(laid(keys, yaws, null), plain);
        }, () -> {
            Path best = best();
            if (best.keys.length >= size[0]) return null;
            size[0] = best.keys.length;
            return whole(best, plain);
        }).shorten(task(ask.threads, over));
    }

    private RowsParts.Whole whole(Path way, FastWorld[] plain) {
        List<InputRow> rows = rows(way);
        return rows == null ? null : new RowsParts.Whole(rows, origin, new int[0], plain);
    }

    private RowsParts.Whole whole(RoutePresser.Pressed way, FastWorld[] plain) {
        FastWorld[] seen = way.worlds.on(plain, 0);
        return new RowsParts.Whole(rows(way, seen), origin, way.clicks, seen);
    }

    private List<InputRow> rows(RoutePresser.Pressed way, FastWorld[] seen) {
        List<InputRow> rows = rows(new Path(way.keys, way.yaws, turnBefore, 0, null), seen, origin);
        for (int i = 0; i < way.pitches.length; i++) {
            if (way.pitches[i] == null) continue;
            rows.get(i).setPitchLocked(true);
            rows.get(i).setPitch(way.pitches[i]);
        }
        for (int click : way.clicks) rows.get(click).setKeyActive(InputRow.Key.RIGHT_CLICK, true);
        return rows;
    }

    private void steps(BooleanSupplier ends, BooleanSupplier alone) {
        RouteSteps blocks = new RouteSteps(alone, ends, ways).leavesWidest(() -> nowhere);
        lost = blocks::isLost;
        blocks.search(task(ask.threads, ends).with(() -> presser.needsAll() && !blocks.leads() && !isLate() ? 1 : nowhere && maps ? Math.min(ask.threads, Math.max(2, ask.threads / EXPLORE_SHARE)) : ask.threads).until(() -> ticks > 0), this::lands);
    }

    private int hands() {
        return presser.needsAll() || waitsForMap() ? 1 : hands;
    }

    private void shorten(List<InputRow> rows) {
        RowsCut parts = new RowsCut(rows, back == null ? Collections.<InputRow>emptyList() : back.behind(), origin, worlds, back == null ? worlds : later);
        Played old = RouteRows.play(rows, origin, worlds);
        cut = parts;
        long patience = Math.max(SHORTEN_ENDS_NANOS, patience(rows.size()));
        BooleanSupplier over = () -> over() || parts.isThrough() || parts.settled() && quiet(SHORTEN_QUIET_NANOS, 2L, SHORTEN_MOST_QUIET_NANOS) || quiet(patience, 0L, Long.MAX_VALUE);
        Thread cuts = task(1, over).beside(() -> {
            for (Played way = old; way != null && cuts(way, over); way = now(old)) {
            }
        });
        parts.spans(() -> now(old), task(ask.threads, over), this::lands, () -> {
            Played[] way = new Played[1];
            new StepShorten().shorten(task(1, over), seeds -> {
                Played now = now(old);
                way[0] = now == null ? old : now;
                return seeds.take(way[0].keys, way[0].yaws);
            }, (keys, yaws) -> {
                Path fresh = laid(keys, yaws, null);
                Played next = played(fresh);
                if (next == null || !lands(keys, yaws) && !parts.carries(next, way[0], () -> now(old), this::lands)) return false;
                way[0] = next;
                return true;
            });
        });
        try {
            cuts.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private boolean cuts(Played way, BooleanSupplier over) {
        return cut.cut(way, ticks > 0 ? ticks : ask.old.size(), over, (keys, yaws) -> lands(keys, yaws, false));
    }

    private Played now(Played old) {
        Played now = current;
        return pressed ? null : now == null ? old : now;
    }

    private boolean isKnownWithClicks() {
        return ask.presses && ask.most < ask.old.size();
    }

    private void press(int taken) {
        FastWorld[] plain = RouteWorld.stretched(worlds, RouteAsk.MOST_TICKS);
        int threads = isKnownWithClicks() ? Math.max(1, ask.threads - 1 - taken) : (ask.threads + 1) / PRESS_SHARE;
        RouteEngine.Task task = pressing(threads, plain, this::pressIsOver).resting(this::pressRests);
        progress.nothingToPress = !presser.search(task, ask.pitch, back != null, ask.most < ask.old.size() ? known() : null, found -> found.clicks.length == 0 ? lands(found.keys, found.yaws) : lands(found, plain));
        if (isLongWay()) presser.forgetsAll();
        long found = System.nanoTime();
        presser.calm(pressing(threads, plain, () -> stops > 0 || calmed(found, ticks, Math.max(LATE_CALM_NANOS, ticks * LATE_ROW_NANOS))));
        pressEnds = pressed && !stopsPressing();
    }

    private RouteEngine.Task pressing(int threads, FastWorld[] plain, BooleanSupplier over) {
        return pressing(threads, origin, plain, over);
    }

    private RouteEngine.Task pressing(int threads, FastPlayer from, FastWorld[] plain, BooleanSupplier over) {
        return new RouteEngine.Task(plain[0], plain, from, goal, threads, this::bound, over, work -> group.thread("pkc-route-press", work));
    }

    private RoutePresser.Known known() {
        Played old = RouteRows.play(ask.old, origin, worlds);
        double[] pitches = RouteRows.pitches(ask.pitch, ask.old);
        int[] clicks = IntStream.range(0, pitches.length).filter(i -> ask.old.get(i).isKeyActive(InputRow.Key.RIGHT_CLICK)).toArray();
        return new RoutePresser.Known(old.keys, old.yaws, pitches, clicks);
    }

    private boolean isBeaten(RoutePresser.Pressed found) {
        int size = found.keys.length;
        return size > ask.most || ticks > 0 && (pressed ? size > ticks : size >= ticks);
    }

    private boolean lands(RoutePresser.Pressed found, FastWorld[] plain) {
        int size = found.keys.length;
        if (isBeaten(found)) return false;
        FastWorld[] seen = found.worlds.on(plain, 0);
        RouteEngine.Task task = new RouteEngine.Task(seen[0], seen, origin, goal, 1, () -> 0, this::stopped, Thread::new);
        Path way = new Path(found.keys, found.yaws, turnBefore, 0, null);
        List<InputRow> rows = rows(found, seen);
        if (played(rows, way, seen, task.origin()) == null) {
            FastPlayer[] states = RouteRows.play(rows, task.origin(), seen).states;
            FastPlayer[] planned = ModelReplay.states(seen, 0, task.origin(), found.keys, found.yaws);
            int parted = 0;
            while (parted < size && Math.abs(states[parted].posX - planned[parted].posX) + Math.abs(states[parted].posZ - planned[parted].posZ) < 1.0e-3) parted++;
            RouteWhy.says("ROWS of a way with %d ticks end beside the goal at %s %s %s, on ground %b, part from the way at tick %d, %s %s %s and %s %s %s", size, states[size].posX, states[size].posY, states[size].posZ, states[size].onGround, parted,
                    states[parted].posX, states[parted].posY, states[parted].posZ, planned[parted].posX, planned[parted].posY, planned[parted].posZ);
            return false;
        }
        Offer offer = offer(rows, seen, after -> found.worlds.on(after, size));
        if (offer == null) return false;
        offer.route.clicks = found.clicks;
        for (BlockOverride b : found.blocks) {
            offer.route.blocks.add(b.withTicks(b.startTick + ask.first, b.endTick == BlockOverride.NO_END ? b.endTick : b.endTick + ask.first));
        }
        synchronized (this) {
            if (isBeaten(found) || offer.isOutdone()) return false;
            pressed = true;
            newest = found;
            gains(size);
            shows(offer);
        }
        return true;
    }

    private boolean lands(int[] keys, float[] yaws) {
        return lands(keys, yaws, true);
    }

    private boolean lands(int[] keys, float[] yaws, boolean joins) {
        if (keys.length > ask.most || ticks > 0 && keys.length > ticks) return false;
        Path fresh = laid(keys, yaws, null);
        if (keys.length == ticks) {
            calmer.also(fresh);
            return false;
        }
        Offer offer = offer(fresh);
        if (offer == null) {
            if (cut != null && joins) joins(fresh);
            return false;
        }
        synchronized (this) {
            if (searchedUntil != 0L || ticks > 0 && keys.length >= ticks || offer.isOutdone()) return false;
            path = raw = fresh;
            current = offer.played;
            pressed = false;
            gains(keys.length);
            shows(offer);
        }
        return true;
    }

    private void swap() {
        Set<Long> known = new HashSet<Long>();
        for (Path tried = null; ; ) {
            Path now;
            synchronized (this) {
                while (searchedUntil == 0L && stops == 0 && (ticks == 0 || pressed || raw == tried)) {
                    try {
                        wait(LOOK_MILLIS);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                now = raw;
            }
            if (searchedUntil != 0L || stops > 0) return;
            Played way = now(null);
            int[] size = {now.keys.length};
            BooleanSupplier ends = () -> over() || searchedUntil != 0L || ticks < size[0];
            RouteEngine.Found taker = (keys, yaws) -> {
                boolean taken = swapped(keys, yaws);
                if (taken) size[0] = keys.length;
                return taken;
            };
            if (way != null) new RowsSwap(worlds, goal, known, ends, taker).swap(way);
            way = now(null);
            if (way != null && way.keys.length == size[0]) new RowsWeb(worlds, ends, taker).enters(way);
            tried = now;
        }
    }

    private boolean swapped(int[] keys, float[] yaws) {
        return searchedUntil == 0L && lands(keys, yaws);
    }

    private void joins(Path refused) {
        Played way = played(refused);
        if (way == null) return;
        long until = System.nanoTime() + CUT_NANOS;
        cuts(way, () -> over() || System.nanoTime() > until);
    }

    private synchronized Path best() {
        return path;
    }

    private void gains(int size) {
        viewer.ends();
        gainedAt = System.nanoTime();
        firstAt = ticks == 0 ? gainedAt : firstAt;
        ticks = size;
        notifyAll();
    }

    private long quietNanos() {
        return System.nanoTime() - gainedAt;
    }

    private boolean settled() {
        return quiet(LONG_QUIET_NANOS, 1L, LONG_MOST_QUIET_NANOS);
    }

    private boolean quiet(long least, long share, long most) {
        return ticks > 0 && quietNanos() > Math.min(most, least + share * (gainedAt - began));
    }

    private final class Offer {
        private final Route route;
        private final RowsBack.Fit joined;
        private Played played;

        private Offer(Route route, RowsBack.Fit joined) {
            this.route = route;
            this.joined = joined;
        }

        private boolean isOutdone() {
            return back != null && joined == null && fit != null && ticks > 0;
        }

        private void takes() {
            fit = joined;
        }
    }

    private synchronized void shows(Offer offer) {
        offer.takes();
        told.route(offer.route);
    }

    private Offer offer(Path way) {
        FastWorld[] seen = worlds(way);
        FastPlayer from = task(way).origin();
        List<InputRow> rows = rows(way, seen, from);
        Played played = played(rows, way, seen, from);
        if (played == null) return null;
        Offer offer = way.middleTick > 0 ? new Offer(new Route(), fit) : offer(rows, worlds, UnaryOperator.identity());
        if (offer == null) return null;
        if (way.middleTick > 0) offer.route.rows = rows;
        offer.route.lead = way.middleTick;
        offer.played = played;
        return offer;
    }

    private RouteEngine.Task task(Path way) {
        return way.middleTick > 0 ? jointTask() : task(1, this::stopped);
    }

    private FastWorld[] worlds(Path way) {
        FastWorld[] seen = task(way).worlds;
        return seen == null ? worlds : seen;
    }

    Path laid(int[] keys, float[] yaws, HeldViews views) {
        Path way = new Path(keys, FacingTurn.followed(origin.yaw, yaws), turnBefore, 0, null, views, null);
        if (played(way) != null) return way;
        Path spun = spins.length == 0 ? way : way.with(keys, FacingTurn.followed(origin.yaw, yaws, spins, ask.old.size()));
        float[] flat = RowsUnspun.laid(origin, keys, spins.length == 0 ? yaws : spun.yaws, worlds, goal);
        return flat == null || played(way.with(keys, flat)) == null ? spun : way.with(keys, flat);
    }

    private List<InputRow> rows(Path way, FastWorld[] seen, FastPlayer from) {
        List<InputRow> rows = new ArrayList<InputRow>(way.keys.length);
        float facing = from.yaw;
        float[] yaws = FacingTurn.followed(facing, way.yaws, spins, ask.old.size());
        for (int i = 0; i < way.keys.length; i++) {
            float turn = FacingTurn.by(facing, yaws[i]);
            facing += turn;
            InputRow row = RouteRows.blankLike(ask.template);
            RouteRows.press(row, way.keys[i]);
            if (turn != 0.0F) row.setYaw(turn);
            rows.add(row);
        }
        return rows;
    }

    private Played played(List<InputRow> rows, Path way, FastWorld[] seen, FastPlayer from) {
        Played played = RouteRows.play(rows, from, seen);
        return goal.reached(played.probe(rows.size(), seen[0])) && (clicks == null || clicks.aims(rows, played) || path == null) ? played : null;
    }

    private List<InputRow> rows(Path way) {
        FastWorld[] seen = worlds(way);
        FastPlayer from = task(way).origin();
        List<InputRow> rows = rows(way, seen, from);
        return played(rows, way, seen, from) == null ? null : rows;
    }

    private Played played(Path way) {
        return played(rows(way, worlds, origin), way, worlds, origin);
    }

    private Offer offer(List<InputRow> plain, FastWorld[] before, UnaryOperator<FastWorld[]> changes) {
        Route route = new Route();
        route.rows = plain;
        if (back == null) return new Offer(route, null);
        Played played = RouteRows.play(plain, origin, before);
        boolean shorter = plain.size() < ticks;
        boolean improves = ask.most < ask.old.size();
        RowsBack.Fit now = back.fit(plain, played, before, changes.apply(later), improves || ask.smooths || fit != null && shorter, this::stopped);
        if (now == null && (ask.smooths || fit != null && ticks > 0)) return null;
        if (improves && now == null && !back.lands(played, changes.apply(later))) {
            synchronized (this) {
                progress.missed = progress.missed == 0 ? plain.size() : Math.min(progress.missed, plain.size());
            }
            return null;
        }
        if (now == null) route.after = back.turned(played);
        return new Offer(fitted(route, now), now);
    }

    private Route fitted(Route route, RowsBack.Fit fit) {
        if (fit != null) {
            route.rows = fit.route;
            route.after = fit.after;
            route.back = fit.ticks();
        }
        InputRow next = route.after.get(0);
        double pitch = RouteRows.pitchAfter(ask.pitch, ask.old) - RouteRows.pitchAfter(ask.pitch, route.rows);
        if (pitch != 0.0 && !next.isPitchLocked()) next.setPitch((float) ((next.getPitch() == null ? 0.0 : next.getPitch()) + pitch));
        return route;
    }

    private boolean smoothsFully() {
        return !ask.alone || hurries;
    }

    private void smooth() {
        int fullFor = 0;
        int round = 0;
        int idle = 0;
        while (true) {
            Path now;
            boolean quick;
            synchronized (this) {
                while (true) {
                    quick = quickFor != ticks;
                    boolean closing = searchedUntil != 0L || stops > 0;
                    if (ticks > 0 && !pressed && (quick || smoothsFully() && fullFor != ticks && stops == 0)) {
                        long wait = quick ? quickFor > 0 && ticks > FAR_TICKS ? GAINS_COME_NANOS : 0L : QUIET_NANOS;
                        if (closing || quietNanos() >= wait) break;
                    } else if (closing) {
                        return;
                    }
                    try {
                        wait(LOOK_MILLIS);
                    } catch (InterruptedException e) {
                        return;
                    }
                }
                now = path;
                quickFor = ticks;
                calmer.round(round);
                if (!quick) fullFor = ticks;
            }
            int before = calmings;
            calm(now, quick);
            if (quick || !ask.smooths) continue;
            idle = calmings > before ? 0 : idle + 1;
            boolean inParts = RouteCalmed.isInParts(ticks);
            boolean gaveUp = ++round >= (inParts ? LONG_SMOOTH_ROUNDS : SMOOTH_ROUNDS) || idle >= (inParts ? LONG_IDLE_ROUNDS : IDLE_ROUNDS);
            if (!gaveUp && RouteCalmed.worth(task(now), now) > CALM_ROUTE * ticks) fullFor = 0;
        }
    }

    private void calm(Path from, boolean quick) {
        int size = from.keys.length;
        tell(true);
        BooleanSupplier over = () -> stops > 0 || ticks != size || calmed(size);
        try {
            RowsBack.Fit joined = fit;
            int threads = quick ? 1 : ask.smooths ? ask.threads : Math.min(CALMERS, ask.threads);
            if (joined == null) calmer.calm(task(threads, over), from, quick, (keys, yaws) -> calms(size, from.with(keys, yaws)));
            else back.calm(joined, task(threads, over), turnBefore, later, (task, way, found) -> calmer.calm(task, way, quick, found), next -> calms(size, next));
        } catch (CancellationException stopped) {
            throw stopped;
        } catch (RuntimeException e) {
            e.printStackTrace();
        } finally {
            tell(false);
        }
    }

    static double noticed(double before, int ticks) {
        return before * (1.0 - NOTICED * Math.min(1.0, NOTICED_TICKS / ticks));
    }

    static boolean isCalmer(double worth, double before, int ticks, boolean first) {
        return worth < (first ? noticed(before, ticks) : before);
    }

    private boolean calms(int size, Path calm) {
        synchronized (calming) {
            boolean worse = ask.smooths && !isCalmer(RouteCalmed.worth(task(best()), calm), RouteCalmed.worth(task(best()), best()), size, calmings == 0);
            boolean rougher = ask.smooths && !swings.allows(calm);
            if (ticks != size || pressed || worse || rougher) return false;
            Offer offer = offer(calm);
            if (offer == null) return false;
            synchronized (this) {
                if (ticks != size || pressed || offer.isOutdone()) return false;
                path = calm;
                calmings++;
                if (ask.smooths) swings.shows(calm);
                shows(offer);
            }
            return true;
        }
    }

    private synchronized boolean calms(int size, RowsBack.Fit next) {
        if (ticks != size || pressed) return false;
        fit = next;
        calmings++;
        told.route(fitted(new Route(), next));
        return true;
    }

    private RouteEngine.Task jointTask() {
        FastWorld[] all = new FastWorld[ask.lead + worlds.length];
        for (int i = 0; i < all.length; i++) all[i] = worlds[Math.max(0, i - ask.lead)];
        long until = System.nanoTime() + JOINT_NANOS;
        return new RouteEngine.Task(worlds[0], worlds.length == 1 ? null : all, ask.leadStart.player(worlds[0], ask.template).following(), goal, 1, () -> 0,
                () -> stopped() || System.nanoTime() > until, work -> group.thread("pkc-route-calm", work));
    }

    private Path joint(Path way) {
        if (ask.lead == 0 || clicks != null || ask.lead + way.keys.length > JOINT_TICKS) return null;
        boolean rough = false;
        for (int i = 0; i < Math.min(ROUGH_TICKS, way.yaws.length); i++) {
            rough |= Math.abs(way.yaws[i] - (i == 0 ? origin.yaw : way.yaws[i - 1])) > ROUGH;
        }
        if (!rough) return null;
        List<InputRow> rows = RouteRows.copies(ask.before.subList(ask.before.size() - ask.lead, ask.before.size()));
        List<InputRow> own = rows(way);
        if (own == null) return null;
        rows.addAll(own);
        RouteEngine.Task task = jointTask();
        ConstraintGoal between = new ConstraintGoal(ask.between);
        FastWorld[] seen = task.worlds == null ? worlds : task.worlds;
        Played old = RouteRows.play(rows, task.origin(), seen);
        Path from = new Path(old.keys, old.yaws, 0.0F, ask.lead, between.region());
        Path[] best = {null};
        calmer.calm(task, from, false, (keys, yaws) -> {
            Path tried = from.with(keys, yaws);
            List<InputRow> made = rows(tried);
            if (made == null || !between.reached(RouteRows.play(made, task.origin(), seen).probe(ask.lead, worlds[0]))) return false;
            best[0] = tried;
            return true;
        });
        return best[0] != null && RouteCalmed.worth(task, best[0]) <= WORTH_IT * RouteCalmed.worth(task, from) ? best[0] : null;
    }
}
