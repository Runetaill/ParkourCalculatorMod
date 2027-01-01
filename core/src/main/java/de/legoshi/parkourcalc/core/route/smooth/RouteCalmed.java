package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

public final class RouteCalmed implements RouteCalmer {

    private static final double TICKS = 50.0;
    private static final long QUICK_NANOS = 1_000_000_000L;
    private static final long SHAKE_NANOS = 200_000_000L;
    private static final long LAST_NANOS = 8_000_000_000L;

    private final List<Path> raws = new ArrayList<Path>();
    private volatile int round;

    @Override
    public void calm(RouteEngine.Task asked, Path path, boolean quick, RouteEngine.Found calmer) {
        RouteEngine.Task task = spinning(asked, path);
        if (isInParts(path.keys.length)) {
            if (!quick) new RouteStretches(task, path, calmer, round).calm();
            return;
        }
        if (quick) {
            keep(0, path);
            Path[] now = {path};
            RouteSmoother.Better better = (keys, yaws) -> {
                boolean takes = calmer.take(keys, yaws);
                now[0] = takes ? path.with(keys, yaws) : now[0];
                return takes;
            };
            new RouteCalm().smooth(on(task, path, QUICK_NANOS), better);
            shakes(task, now[0], 0L, better);
            return;
        }
        List<Path> starts = starts(task, path);
        double[] best = {worth(task, path)};
        Path[] calmest = {path};
        RouteSwings swings = new RouteSwings(task.origin().yaw, path);
        RouteSmoother.Better better = (keys, yaws) -> {
            synchronized (best) {
                double worth = worth(task, path.with(keys, yaws));
                Path next = path.with(keys, yaws);
                if (worth >= best[0] || !swings.allows(next) || !calmer.take(keys, yaws)) return false;
                best[0] = worth;
                calmest[0] = next;
                swings.shows(next);
                return true;
            }
        };
        int first = round * task.threads;
        AtomicInteger next = new AtomicInteger();
        Runnable lane = () -> {
            for (int at = next.getAndIncrement(); at < Math.max(starts.size(), task.threads); at = next.getAndIncrement()) {
                Path start = starts.get(at % starts.size());
                new RouteCalm(first + at).smooth(on(task, start, LAST_NANOS), start == path ? null : path, better);
                Path from;
                synchronized (best) {
                    from = calmest[0];
                }
                shakes(task, from, 1L + first + at, better);
                shakes(task, start, 1L + first + at, better);
            }
        };
        List<Thread> beside = new ArrayList<Thread>();
        while (beside.size() + 1 < task.threads) beside.add(task.beside(lane));
        lane.run();
        try {
            for (Thread thread : beside) thread.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static RouteEngine.Task spinning(RouteEngine.Task task, Path path) {
        FastPlayer origin = task.origin();
        if (FacingTurn.spins(origin.yaw, path.yaws).length == 0 || on(task, path, 0L).lands(path.keys, path.yaws)) return task;
        origin.follows = false;
        FastWorld[] worlds = task.worlds == null ? new FastWorld[]{task.world} : task.worlds;
        return task.to(task.goal, worlds, origin, () -> 0, () -> false).on(task.threads);
    }

    public static boolean isInParts(int ticks) {
        return ticks > RouteStretches.LONG;
    }

    static void shakes(RouteEngine.Task task, Path path, long seed, RouteSmoother.Better better) {
        new RouteShake(seed).smooth(on(task, path, SHAKE_NANOS), better);
    }

    public void round(int round) {
        this.round = round;
    }

    public void also(Path path) {
        keep(raws.size(), path);
    }

    private synchronized void keep(int at, Path path) {
        raws.removeIf(way -> way.keys.length != path.keys.length);
        raws.add(Math.min(at, raws.size()), path);
    }

    private synchronized List<Path> starts(RouteEngine.Task task, Path path) {
        List<Path> out = new ArrayList<Path>();
        for (Path way : raws) {
            if (way.keys.length == path.keys.length && on(task, way, 0L).lands(way.keys, way.yaws)) out.add(way);
        }
        return out.isEmpty() ? Collections.singletonList(path) : out;
    }

    public static double worth(RouteEngine.Task task, Path path) {
        return on(task, path, 0L).worth(path.keys, path.yaws);
    }

    static RouteSmoother.Task on(RouteEngine.Task task, Path path, long nanos) {
        int[] keys = path.keys.clone();
        FastPlayer origin = task.origin();
        origin.turnRate = path.turnBefore;
        FastWorld[] worlds = task.worlds;
        ModelReplay.dropIdleJumps(task.world, worlds, origin, keys, path.yaws);
        double[] via = path.middle == null ? null : RouteSmoother.Task.rect(path.middle, origin);
        RouteSmoother.Task out = new RouteSmoother.Task(task.world, worlds, origin, task.goal, path.middleTick, via, keys, path.yaws,
                (long) (nanos * Math.max(1.0, keys.length / TICKS)), task::over);
        if (path.came != null) out = out.from(path.came);
        if (path.behind != null) out = out.ending(path.behind, nanos == 0L ? null : RouteSmoother.Task.rect(path.behind.before, origin));
        if (nanos == 0L) return out;
        return path.views == null ? out : out.keeping(path.views);
    }
}
