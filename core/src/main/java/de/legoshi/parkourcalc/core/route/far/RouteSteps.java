package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.route.model.WayOut;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

public final class RouteSteps implements RouteEngine {

    private static final long KEPT_MEGABYTES = 150L;
    private static final long WORKER_MEGABYTES = 116L;
    private static final long WAIT_NANOS = 5_000_000L;

    private final BooleanSupplier onlyAhead;

    public RouteSteps() {
        this(() -> false);
    }

    public RouteSteps(BooleanSupplier onlyAhead) {
        this.onlyAhead = onlyAhead;
    }

    @Override
    public boolean search(Task task, Found found) {
        StepWider wider = new StepWider(task, found);
        boolean shows = task.tries.least() > 0.0;
        try {
            for (StepBoard board = wider.next(null); board != null; board = wider.next(board)) {
                if (shows) {
                    task.tries.blocks(new StepSight(board));
                }
                Thread looks = task.beside(wider::looks);
                boolean lands = runs(board);
                wider.ends(looks);
                if (lands) {
                    return true;
                }
            }
            return false;
        } finally {
            task.tries.blocks(null);
        }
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
        long room = (Runtime.getRuntime().maxMemory() >> 20) - KEPT_MEGABYTES;
        int workers = (int) Math.max(1L, Math.min(task.threads, room / WORKER_MEGABYTES));
        WayOut out = WayOut.caught(task.origin()) ? WayOut.nearest(task) : null;
        StepLand map = new StepLand(task.world, task.worlds, out == null ? task.origin() : out.player, task.goal.region(), scope, task::over);
        return task.over() || than != null && !map.leadsFurtherThan(than) ? null : new StepBoard(task, found, map, out, StepSearch.MOST_LEVELS, workers);
    }

    static boolean run(StepBoard board) {
        return run(new Crew(board));
    }

    private boolean runs(StepBoard board) {
        Crew crew = new Crew(board);
        if (board.throwsAhead) {
            crew.ahead = new StepAhead(board);
            crew.ahead.run(onlyAhead);
        }
        while (onlyAhead.getAsBoolean() && !board.task.over()) {
            LockSupport.parkNanos(WAIT_NANOS);
        }
        return run(crew);
    }

    private static boolean run(Crew crew) {
        work(crew, crew.board.workers);
        return crew.board.best() < Integer.MAX_VALUE;
    }

    private static void work(Crew crew, int hands) {
        List<Thread> beside = new ArrayList<Thread>();
        for (int i = 1; i < hands; i++) {
            beside.add(crew.board.task.beside(crew::work));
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

        private Crew(StepBoard board) {
            this.board = board;
            this.steps = new StepSearch(board);
            this.runs = new StepRuns(board);
            this.webs = new StepWebs(board);
            this.walks = new StepWalks(board);
            this.swims = new StepSwims(board);
            this.kicks = new StepKicks(board);
        }

        private void work() {
            for (StepBoard.Job job = next(); job != null; job = next()) {
                try {
                    kicks.searchSoaked();
                    work(job);
                } finally {
                    board.done(job);
                    if (ahead != null) {
                        ahead.searched(StepClock.nanos() - job.began);
                    }
                }
            }
        }

        private StepBoard.Job next() {
            if (ahead != null) {
                ahead.run(() -> false);
            }
            return board.next();
        }

        private void work(StepBoard.Job job) {
            if (job.window != null) {
                board.windows.search(steps, job.window);
                return;
            }
            if (job.wild()) {
                board.wild.search();
                return;
            }
            if (!job.drifts()) {
                kicks.search(job.from);
                runs.search(job.from);
                walks.search(job.from);
                swims.search(job.from);
                steps.search(job.from, job.step);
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
