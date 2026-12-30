package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;
import de.legoshi.parkourcalc.core.route.model.WayOut;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

public final class RouteSteps implements RouteEngine {
    private static final long KEPT_MEGABYTES = 150L;
    private static final long WORKER_MEGABYTES = 116L;
    private static final long WAIT_NANOS = 5_000_000L;
    private static final double LONG_WAY = 600.0;
    private static final double WHOLE_WAY = 1800.0;
    private static final double FAR_TICKS = 60.0;
    private static final double NEARER = 5.0;
    private static final long LOOK_NANOS = 500_000_000L;
    private static final long STANDS_NANOS = 10_000_000_000L;

    private final BooleanSupplier onlyAhead;
    private final BooleanSupplier over;
    private final KnownWays ways;
    private volatile boolean leads;
    private volatile boolean lost;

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

    @Override
    public boolean search(Task task, Found found) {
        StepWider wider = new StepWider(task, (now, scope, than) -> board(now, found, scope, than));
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
                    StepBoard widest = wider.widest();
                    if (widest.steps.left(widest.map.start) < WHOLE_WAY) {
                        widest.road = widest.workers < 2 ? null : new StepRoad(widest, ways, widest.workers / 2);
                    } else if (new StepRoad(widest, ways).run()) {
                        return true;
                    }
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
        return board != null && !WayOut.caught(board.task.origin()) && isStill(board.task) && board.map.leads() && board.steps.left(board.map.start) >= LONG_WAY;
    }

    private static boolean isStill(Task task) {
        return task.worlds == null || Arrays.stream(task.worlds).allMatch(world -> world == task.world);
    }

    public static Doors doors(Task task, StepPresser presser, List<ButtonHint> hints, float pitch, boolean goesOn, KnownWays ways, RoutePresser.Found found) {
        StepDoors doors = StepDoors.in(task.world, hints);
        if (doors.all.isEmpty() || WayOut.caught(task.origin())) {
            return null;
        }
        StepWider wider = new StepWider(task, (now, scope, than) -> {
            if (than != null && !than.goesFarther(now.world, now.origin(), scope)) {
                return null;
            }
            StepLand map = land(now, scope, doors);
            for (StepScope next = scope.wider(); than == null && next != null && !map.leads() && !now.over(); next = next.wider()) {
                map = map.goesFarther(now.world, now.origin(), next) ? land(now, next, doors) : map;
            }
            if (now.over() || than != null && !map.leadsFurtherThan(than)) {
                return null;
            }
            StepBoard board = new StepBoard(now, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, workers(now));
            board.presses = new StepPresses(board, presser, pitch, goesOn, found);
            return board;
        });
        return !wider.begins() || !StepScout.far(wider.now().steps, wider.now().map) ? null : new Doors(task, wider, ways);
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
            StepLand out = landed(task, scope, doors);
            RouteWhy.says("MAP with doors, room %d, %d places, leads %b", scope.room, out.nodes.size(), out.leads());
            return out;
        }
    }

    private static StepLand landed(Task task, StepScope scope, StepDoors doors) {
        return new StepLand(task.world, task.worlds, task.origin(), task.goal.region(), scope, doors, new StepCrew(task), task::over);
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
        StepLand map = new StepLand(task.world, task.worlds, out == null ? task.origin() : out.player, task.goal.region(), scope, StepDoors.NOTHING, new StepCrew(task), task::over);
        return task.over() || than != null && !map.leadsFurtherThan(than) ? null : new StepBoard(task, found, map, out, StepSearch.MOST_LEVELS, workers(task));
    }

    private static int workers(Task task) {
        long room = (Runtime.getRuntime().maxMemory() >> 20) - KEPT_MEGABYTES;
        return (int) Math.max(1L, Math.min(task.threads, room / WORKER_MEGABYTES));
    }

    static boolean run(StepBoard board) {
        return run(new Crew(board));
    }

    static final class Shared {
        private final Crew crew;
        private int inside;
        private boolean shut;

        Shared(StepBoard board) {
            crew = new Crew(board);
        }

        void run() {
            try {
                crew.work();
            } finally {
                crew.board.leaves();
                shuts();
            }
        }

        private synchronized void shuts() {
            shut = true;
            boolean stopped = false;
            while (inside > 0) {
                try {
                    wait();
                } catch (InterruptedException e) {
                    stopped = true;
                }
            }
            if (stopped) {
                Thread.currentThread().interrupt();
            }
        }

        synchronized int inside() {
            return inside;
        }

        boolean helps(int most) {
            synchronized (this) {
                if (shut || inside >= most) {
                    return false;
                }
                inside++;
            }
            try {
                crew.work();
            } finally {
                crew.board.leaves();
                synchronized (this) {
                    inside--;
                    notifyAll();
                }
            }
            return true;
        }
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
            boolean helps = road != null && i % 2 == 1;
            beside.add(crew.board.task.beside(() -> {
                if (helps) {
                    crew.work(crew::stands);
                    road.helps();
                }
                crew.work();
            }));
        }
        crew.work();
        for (Thread thread : beside) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
    }

    private static final class Crew {
        private final StepBoard board;
        private final StepSearch steps;
        private final StepRuns runs;
        private final StepWebs webs;
        private final StepWalks walks;
        private final StepSwims swims;
        private final StepKicks kicks;
        private StepAhead ahead;
        private final StepProbe probe;
        private final boolean far;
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
            this.swims = new StepSwims(board);
            this.kicks = new StepKicks(board);
            this.probe = new StepProbe(board);
            this.far = board.map.leads() && board.steps.plain(board.map.start) >= FAR_TICKS;
        }

        private boolean checks(int hand) {
            return far && hand % 2 == 1 && board.best() == Integer.MAX_VALUE && !board.task.over() && probe.checks();
        }

        private synchronized boolean stands() {
            long now = System.nanoTime();
            if (now - lookedAt > LOOK_NANOS) {
                lookedAt = now;
                double left = board.nearest();
                if (left < nearest - NEARER) {
                    nearest = left;
                    nearedAt = now;
                }
            }
            return now - nearedAt > STANDS_NANOS;
        }

        private void work() {
            work(() -> false);
        }

        private void work(BooleanSupplier stops) {
            int hand;
            synchronized (this) {
                hand = hands++;
            }
            for (StepBoard.Job job = next(); job != null; job = stops.getAsBoolean() ? null : next()) {
                long began = System.nanoTime();
                try (RouteTimes.Span span = RouteTimes.span(job.name())) {
                    try (RouteTimes.Span soaked = RouteTimes.span("kicks from every new place in water")) {
                        kicks.searchSoaked();
                    }
                    work(job);
                } finally {
                    board.done(job);
                    if (board.why != null) {
                        board.why.worked(job, System.nanoTime() - began);
                    }
                    if (ahead != null) {
                        ahead.searched(StepClock.nanos() - job.began);
                    }
                }
                while (!board.opensNext() && (hand % 2 == 1 && board.best() == Integer.MAX_VALUE && !board.task.over() && board.weigh.weighs() || checks(hand))) {
                }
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
            if (job.proves != null) {
                board.direct.proves(job.proves);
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
            if (!job.drifts()) {
                if (job.walks != null && walks.walks(job.from, job.step, job.walks)) {
                    board.walked(job);
                    return;
                }
                if (job.runs() && steps.crosses(job.from, job.step, job.level())) {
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
                try (RouteTimes.Span span = RouteTimes.span("swims before a step")) {
                    swims.search(job.from);
                }
                if (!first) {
                    steps.search(job.from, job.step);
                }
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
