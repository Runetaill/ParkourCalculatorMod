package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.WayOut;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Predicate;

public final class RouteSteps implements RouteEngine {
    private static final double MAP_MEMORY = 0.7;
    private static final long KEPT_MEGABYTES = 150L;
    private static final long WORKER_MEGABYTES = 116L;
    private static final long WAIT_NANOS = 5_000_000L;
    private static final double LONG_WAY = 600.0;
    private static final double WHOLE_WAY = 1700.0;
    private static final double FAR_TICKS = 60.0;
    private static final double NEARER = 5.0;
    private static final double APART = 48.0;
    private static final long LOOK_NANOS = 500_000_000L;
    private static final long STANDS_NANOS = 10_000_000_000L;
    private static final int STAYING = 4;
    private static final int MOST_SKIPPED = 1000;
    private static final int MOST_TOLD = 5;
    private static final long ALL_NANOS = 15_000_000_000L;
    private static final long HALF_NANOS = 25_000_000_000L;

    private final BooleanSupplier onlyAhead;
    private final BooleanSupplier over;
    private final KnownWays ways;
    private volatile boolean leads;
    private volatile boolean lost;
    private BooleanSupplier elsewhere = () -> false;

    public RouteSteps() {
        this(() -> false, () -> true);
    }

    public RouteSteps(BooleanSupplier onlyAhead, BooleanSupplier over) {
        this(onlyAhead, over, null);
    }

    public RouteSteps(BooleanSupplier onlyAhead, BooleanSupplier over, KnownWays ways) {
        this.onlyAhead = onlyAhead;
        this.over = over;
        this.ways = ways;
    }

    public RouteSteps leavesWidest(BooleanSupplier builds) {
        elsewhere = builds;
        return this;
    }

    @Override
    public boolean search(Task task, Found found) {
        StepWider wider = new StepWider(task, (now, scope, than) -> board(now, found, scope, than));
        wider.leavesWidest(elsewhere);
        return wider.begins() && search(task, wider, task.tries.least() > 0.0, ways, this::runs);
    }

    public static void throwsAhead(Task task, Found found) {
        StepBoard board = board(task, found);
        if (board != null && board.throwsAhead && board.map.leads()) {
            new StepAhead(board, task::over).starts(() -> true);
        }
    }

    private static boolean search(Task task, StepWider wider, boolean shows, KnownWays ways, Predicate<StepBoard> runs) {
        try {
            boolean pieced = false;
            do {
                if (!pieced && isLong(wider.now())) {
                    pieced = true;
                    boolean whole = wider.now().steps.plain(wider.now().map.start) >= WHOLE_WAY;
                    StepBoard widest = whole ? wider.now() : wider.widest();
                    widest.road = !whole && widest.workers < 2 ? null : new StepRoad(widest, ways, whole);
                }
                StepBoard board = wider.now();
                if (shows) {
                    task.tries.blocks(new StepSight(board));
                }
                Thread looks = task.beside(wider::looks);
                if (board.why != null) {
                    board.why.begins();
                }
                StepKnown known = StepKnown.starts(ways, board);
                boolean lands;
                try {
                    lands = runs.test(board);
                } finally {
                    if (known != null) {
                        known.keeps(board);
                    }
                }
                if (board.why != null) {
                    board.why.ends();
                }
                wider.ends(looks);
                if (lands) {
                    return true;
                }
            } while (wider.goesOn());
            return false;
        } finally {
            task.tries.blocks(null);
        }
    }

    public static void practises(Task task) {
        StepLand map = landed(task, StepScope.FIRST.wider(), StepDoors.in(task.world, new ArrayList<ButtonHint>()));
        if (!task.over()) {
            new StepMap(map, task.goal.region());
        }
    }

    private static boolean isLong(StepBoard board) {
        return board != null && !WayOut.caught(board.task.origin()) && isStill(board.task) && board.map.leads() && board.steps.plain(board.map.start) >= LONG_WAY;
    }

    private static boolean isStill(Task task) {
        return task.worlds == null || Arrays.stream(task.worlds).allMatch(world -> world == task.world);
    }

    public static Doors doors(Task task, StepPresser presser, List<ButtonHint> hints, float pitch, boolean goesOn, KnownWays ways, Runnable nowhere, RoutePresser.Found found) {
        StepDoors doors = StepDoors.in(task.world, hints);
        if (doors.all.isEmpty() || WayOut.caught(task.origin())) {
            return null;
        }
        StepWider wider = new StepWider(task, (now, scope, than) -> {
            StepLand map = than == null ? widened(now, scope, doors, nowhere) : land(now, scope, doors);
            if (now.over() || map == null || than != null && !map.leadsFurtherThan(than)) {
                return null;
            }
            StepBoard board = new StepBoard(now, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, workers(now));
            board.presses = new StepPresses(board, presser, pitch, goesOn, found);
            return board;
        });
        return !wider.begins() || !StepScout.far(wider.now().steps, wider.now().map) ? null : new Doors(task, wider, ways);
    }

    static StepLand widened(Task task, StepScope first, StepDoors doors, Runnable nowhere) {
        List<StepScope> scopes = new ArrayList<StepScope>();
        for (StepScope scope = first; scope != null; scope = scope.wider(false)) {
            scopes.add(scope);
        }
        StepLand[] made = new StepLand[scopes.size()];
        AtomicInteger leads = new AtomicInteger(Integer.MAX_VALUE);
        IntConsumer makes = i -> {
            made[i] = land(task.until(() -> leads.get() < i), scopes.get(i), doors);
            if (made[i] != null && made[i].leads()) {
                leads.accumulateAndGet(i, Math::min);
            }
        };
        Thread[] beside = new Thread[made.length];
        for (int i = 1; isApart(task) && i < made.length; i++) {
            int own = i;
            beside[i] = scopes.get(i).everywhere() ? null : task.beside(() -> makes.accept(own));
        }
        StepLand out = null;
        for (int i = 0; i < made.length && !task.over(); i++) {
            if (scopes.get(i).everywhere()) {
                nowhere.run();
            }
            if (beside[i] == null) {
                makes.accept(i);
            } else {
                new StepCrew(task).waits(Collections.singletonList(beside[i]));
            }
            out = made[i] == null ? out : made[i];
            made[i] = null;
            if (out != null && out.leads()) {
                break;
            }
        }
        return out;
    }

    private static boolean isApart(Task task) {
        FastPlayer origin = task.origin();
        AABB to = GoalArea.closed(task.goal.region(), origin);
        return Far.of(Far.of(to.min.x - origin.posX, to.min.z - origin.posZ), to.min.y - origin.posY) >= APART;
    }

    public static final class Doors {
        public final double left;
        private final Task task;
        private final StepWider wider;
        private final KnownWays ways;

        private Doors(Task task, StepWider wider, KnownWays ways) {
            this.left = wider.now().steps.left(wider.now().map.start);
            this.task = task;
            this.wider = wider;
            this.ways = ways;
        }

        public void run() {
            RouteSteps.search(task, wider, true, ways, board -> RouteSteps.run(crew(board, task::over, () -> false)));
        }
    }

    private static StepLand land(Task task, StepScope scope, StepDoors doors) {
        try (RouteTimes.Span span = RouteTimes.span("builds the map with doors")) {
            return landed(task, scope, doors);
        }
    }

    private static StepLand landed(Task task, StepScope scope, StepDoors doors) {
        return landed(task, task.origin(), scope, doors);
    }

    private static StepLand landed(Task task, FastPlayer origin, StepScope scope, StepDoors doors) {
        HeapFloor heap = scope.everywhere() ? new HeapFloor() : null;
        AtomicBoolean full = new AtomicBoolean();
        StepLand map = new StepLand(task.world, task.worlds, origin, task.goal.region(), scope, doors, new StepCrew(task), () -> {
            if (heap != null && heap.share() > MAP_MEMORY) {
                full.set(true);
            }
            return full.get() || task.over();
        });
        return full.get() ? null : map;
    }

    public static Paused paused(Task task, BooleanSupplier rests, Found found) {
        return new Paused(board(task, found), rests);
    }

    public static final class Paused {
        public final boolean leads;
        private final Crew crew;
        private final StepSight sight;

        private Paused(StepBoard board, BooleanSupplier rests) {
            if (board != null) {
                board.rests = rests;
                board.spreads = false;
            }
            crew = board == null ? null : new Crew(board);
            leads = board != null && board.map.leads();
            sight = board == null ? null : new StepSight(board);
        }

        public void run(int hands) {
            if (crew != null) {
                work(crew, Math.min(hands, crew.board.workers));
            }
        }

        public RouteSight seen() {
            RouteSight out = new RouteSight();
            if (sight != null) {
                sight.accept(out);
            }
            return out;
        }
    }

    static StepBoard board(Task task, Found found) {
        return board(task, found, StepScope.FIRST, null);
    }

    static StepBoard board(Task task, Found found, StepScope scope, StepLand than) {
        WayOut out = WayOut.caught(task.origin()) ? WayOut.nearest(task) : null;
        StepLand map = landed(task, out == null ? task.origin() : out.player, scope, StepDoors.NOTHING);
        return map == null || task.over() || than != null && !map.leadsFurtherThan(than) ? null : new StepBoard(task, found, map, out, StepSearch.MOST_LEVELS, workers(task));
    }

    private static int workers(Task task) {
        long room = (Runtime.getRuntime().maxMemory() >> 20) - KEPT_MEGABYTES;
        return (int) Math.max(1L, Math.min(task.threads, room / WORKER_MEGABYTES));
    }

    static boolean run(StepBoard board) {
        return run(new Crew(board));
    }

    static void runs(StepBoard board, BooleanSupplier over) {
        run(crew(board, over, () -> false));
    }

    public boolean leads() {
        return leads;
    }

    public boolean isLost() {
        return lost;
    }

    private boolean runs(StepBoard board) {
        leads = board.map.leads();
        lost = !leads;
        Crew crew = crew(board, over, onlyAhead);
        while (onlyAhead.getAsBoolean() && !board.task.over()) {
            LockSupport.parkNanos(WAIT_NANOS);
        }
        boolean lands = run(crew);
        if (lands && crew.ahead != null) {
            crew.ahead.shortens();
        }
        return lands;
    }

    private static Crew crew(StepBoard board, BooleanSupplier over, BooleanSupplier alone) {
        Crew crew = new Crew(board);
        if (board.throwsAhead) {
            crew.ahead = new StepAhead(board, over);
            crew.ahead.starts(alone);
        }
        return crew;
    }

    private static boolean run(Crew crew) {
        try {
            work(crew, crew.board.workers);
        } finally {
            crew.board.leaves();
        }
        return crew.board.best() < Integer.MAX_VALUE;
    }

    private static void work(Crew crew, int hands) {
        List<Thread> beside = new ArrayList<Thread>();
        StepRoad road = crew.board.road;
        for (int i = 1; i < hands; i++) {
            boolean helps = i % 2 == 1;
            StepRoad own = i % STAYING == 0 ? staying(road) : road;
            beside.add(crew.board.task.beside(() -> work(crew, own, helps)));
        }
        work(crew, staying(road), false);
        for (Thread thread : beside) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        if (road != null) {
            road.ends();
        }
    }

    private static StepRoad staying(StepRoad road) {
        return road != null && road.isWhole() ? road : null;
    }

    private static void work(Crew crew, StepRoad road, boolean helps) {
        boolean whole = road != null && road.isWhole();
        for (boolean pieces = whole; road != null && !road.over(); pieces = true) {
            if (pieces) {
                road.helps(helps == whole);
            }
            long since = System.nanoTime();
            if (!road.over() && !crew.work(() -> crew.stands(since, helps ? STANDS_NANOS : whole ? ALL_NANOS : HALF_NANOS, StepRoad.scale(crew.board.task)))) {
                return;
            }
        }
        crew.work(() -> false);
    }

    private static final class Crew {
        private final StepBoard board;
        private final StepSearch steps;
        private final StepFresh fresh;
        private final StepRuns runs;
        private final StepWebs webs;
        private final StepWalks walks;
        private final StepSwims swims;
        private final StepKicks kicks;
        private StepAhead ahead;
        private final StepProbe probe;
        private final boolean far;
        private final AtomicInteger skipped = new AtomicInteger();
        private int hands;
        private double nearest = Double.POSITIVE_INFINITY;
        private long nearedAt = System.nanoTime();
        private long lookedAt;

        private Crew(StepBoard board) {
            this.board = board;
            this.steps = new StepSearch(board);
            this.runs = new StepRuns(board);
            this.webs = new StepWebs(board);
            this.walks = new StepWalks(board);
            this.fresh = new StepFresh(board);
            this.swims = new StepSwims(board);
            this.kicks = new StepKicks(board);
            this.probe = new StepProbe(board);
            this.far = board.map.leads() && board.steps.plain(board.map.start) >= FAR_TICKS;
        }

        private boolean checks(int hand) {
            return far && hand % 2 == 1 && board.best() == Integer.MAX_VALUE && !board.task.over() && board.checks() && probe.checks();
        }

        private synchronized boolean stands(long since, long most, double scale) {
            long now = System.nanoTime();
            if (now - lookedAt > LOOK_NANOS) {
                lookedAt = now;
                double left = board.nearest();
                if (left < nearest - NEARER) {
                    nearest = left;
                    nearedAt = now;
                }
            }
            return now - Math.max(since, nearedAt) > most * scale;
        }

        private boolean work(BooleanSupplier stops) {
            int hand;
            synchronized (this) {
                hand = hands++;
            }
            for (StepBoard.Job job = next(); job != null; job = next()) {
                long began = System.nanoTime();
                try (RouteTimes.Span span = RouteTimes.span(job.name())) {
                    try (RouteTimes.Span soaked = RouteTimes.span("kicks from every new place in water")) {
                        kicks.searchSoaked();
                    }
                    work(job);
                } catch (RuntimeException e) {
                    skips(e);
                } finally {
                    board.done(job);
                    if (board.why != null) {
                        board.why.worked(job, System.nanoTime() - began);
                    }
                    if (ahead != null) {
                        ahead.searched(StepClock.nanos() - job.began);
                    }
                }
                while (!stops.getAsBoolean() && !board.opensNext() && weighs(hand)) {
                }
                if (stops.getAsBoolean()) {
                    return true;
                }
            }
            return false;
        }

        private boolean weighs(int hand) {
            try {
                return hand % 2 == 1 && board.best() == Integer.MAX_VALUE && !board.task.over() && board.weigh.weighs() || checks(hand);
            } catch (RuntimeException e) {
                skips(e);
                return false;
            }
        }

        private void skips(RuntimeException e) {
            int now = skipped.incrementAndGet();
            if (e instanceof CancellationException || now > MOST_SKIPPED) {
                throw e;
            }
            if (now <= MOST_TOLD) {
                System.out.println("[PKC-ROUTE] one try failed, the search goes on without it");
                e.printStackTrace();
            }
        }

        private StepBoard.Job next() {
            if (ahead != null) {
                ahead.run(() -> false);
            }
            try (RouteTimes.Span span = RouteTimes.span("waits for work or picks it")) {
                return board.next();
            }
        }

        private void work(StepBoard.Job job) {
            if (job.window != null) {
                board.windows.search(steps, job.window);
                return;
            }
            if (job.asks) {
                board.proof.asks();
                return;
            }
            if (job.leaves) {
                board.proof.leaves();
                return;
            }
            if (job.proves != null) {
                if (job.by != null) {
                    steps.fans(job.by, job.proves, job.round);
                } else {
                    board.direct.proves(job.proves);
                }
                return;
            }
            if (job.ahead != null) {
                board.scout.search(steps, job.ahead);
                return;
            }
            if (job.wild()) {
                board.wild.search();
                return;
            }
            if (job.first()) {
                steps.first(job.from, job.step);
                return;
            }
            if (job.fresh()) {
                fresh.search(steps, job.from, job.step);
                return;
            }
            if (!job.drifts()) {
                if (job.walks != null && walks.walks(job.from, job.step, job.walks)) {
                    board.walked(job);
                    return;
                }
                if (job.runs() && steps.crosses(job.from, job.step, job.level())) {
                    return;
                }
                if (board.direct.refuses(job.from, job.step, job.level())) {
                    steps.search(job.from, job.step);
                    return;
                }
                boolean first = job.level() == 0 && job.from.player.onGround && !board.worlds(job.from).wet(job.from);
                if (first) {
                    steps.search(job.from, job.step);
                    if (board.lands(job.from, job.step) && !board.fans(job.from.node)) {
                        return;
                    }
                }
                try (RouteTimes.Span span = RouteTimes.span("kicks out of water before a step")) {
                    kicks.search(job.from);
                }
                long began = StepClock.nanos();
                try (RouteTimes.Span span = RouteTimes.span("runs before a step")) {
                    runs.search(job.from, job.step);
                }
                board.fanned(job.from.node, StepClock.nanos() - began);
                try (RouteTimes.Span span = RouteTimes.span("walks before a step")) {
                    walks.search(job.from);
                }
                if (!first) {
                    try (RouteTimes.Span span = RouteTimes.span("swims before a step")) {
                        swims.search(job.from);
                    }
                }
                if (!first) {
                    steps.search(job.from, job.step);
                }
                return;
            }
            if (job.glide != null) {
                steps.glidesOut(job.from, job.glide, job.round);
                return;
            }
            try {
                webs.search(job.from);
            } finally {
                board.drifted(job.from);
            }
        }
    }
}
