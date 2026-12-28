package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.route.model.WayOut;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

public final class RouteSteps implements RouteEngine {

    private static final long KEPT_MEGABYTES = 150L;
    private static final long WORKER_MEGABYTES = 116L;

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
                boolean lands = run(board);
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

    public static boolean pressed(Task task, StepPresser presser, List<ButtonHint> hints, float pitch, boolean goesOn, Runnable begins, RoutePresser.Found found) {
        StepDoors doors = StepDoors.in(task.world, hints);
        if (doors.all.isEmpty() || WayOut.caught(task.origin())) {
            return false;
        }
        StepLand map = new StepLand(task.world, task.worlds, task.origin(), task.goal.region(), StepScope.FIRST, doors, task::over);
        if (task.over()) {
            return false;
        }
        StepBoard board = new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, workers(task));
        if (!StepScout.far(board.steps, map)) {
            return false;
        }
        board.presses = new StepPresses(board, presser, pitch, goesOn, found);
        begins.run();
        task.tries.blocks(new StepSight(board));
        try {
            run(board);
        } finally {
            task.tries.blocks(null);
        }
        return true;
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
        StepLand map = new StepLand(task.world, task.worlds, out == null ? task.origin() : out.player, task.goal.region(), scope, task::over);
        return task.over() || than != null && !map.leadsFurtherThan(than) ? null : new StepBoard(task, found, map, out, StepSearch.MOST_LEVELS, workers(task));
    }

    private static int workers(Task task) {
        long room = (Runtime.getRuntime().maxMemory() >> 20) - KEPT_MEGABYTES;
        return (int) Math.max(1L, Math.min(task.threads, room / WORKER_MEGABYTES));
    }

    static boolean run(StepBoard board) {
        work(new Crew(board), board.workers);
        return board.best() < Integer.MAX_VALUE;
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
            for (StepBoard.Job job = board.next(); job != null; job = board.next()) {
                try {
                    kicks.searchSoaked();
                    work(job);
                } finally {
                    board.done(job);
                }
            }
        }

        private void work(StepBoard.Job job) {
            if (job.window != null) {
                board.windows.search(steps, job.window);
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
            if (!job.drifts()) {
                if (job.walks && walks.walks(job.from, job.step)) {
                    board.walked(job);
                    return;
                }
                if (job.runs() && steps.crosses(job.from, job.step, job.level())) {
                    return;
                }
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
