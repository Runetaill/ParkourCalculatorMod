package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.wild.WildArrival;
import de.legoshi.parkourcalc.core.route.wild.WildRuns;
import de.legoshi.parkourcalc.core.route.wild.WildSearch;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

final class StepWild implements WildSearch.Route {

    private static final long NANOS = 10_000_000L;
    private static final int MOST_GIVEN = 24;
    private static final int MOST_JOINS = 12;
    private static final int RESTS = 20;

    private static final class Given {
        private volatile int count;
        private volatile int soonest = Integer.MAX_VALUE;

        private boolean enough(int tick) {
            return count >= MOST_GIVEN && tick >= soonest;
        }
    }

    private final StepBoard board;
    private final Map<StepLand.Node, Given> given = new ConcurrentHashMap<StepLand.Node, Given>();
    private final ThreadLocal<WildRuns> runs;
    private final AtomicInteger seeds = new AtomicInteger();
    private volatile WildSearch search;
    private volatile StepGround ground;
    private final List<StepArrival> found = new CopyOnWriteArrayList<StepArrival>();
    private volatile long again = System.nanoTime();
    private int joins;

    StepWild(StepBoard board) {
        this.board = board;
        this.runs = ThreadLocal.withInitial(() -> new WildRuns(search, seeds.incrementAndGet()));
    }

    void search() {
        if (search == null) {
            begins();
        }
        runs.get().run(NANOS);
        joins();
    }

    private void joins() {
        if (found.isEmpty() || System.nanoTime() - again < 0L) {
            return;
        }
        synchronized (board) {
            long began = System.nanoTime();
            List<StepArrival> all = new ArrayList<StepArrival>(found);
            found.clear();
            joins(new ArrayList<StepArrival>(all));
            all.forEach(board::takes);
            again = System.nanoTime() + RESTS * (System.nanoTime() - began);
        }
    }

    private void joins(List<StepArrival> all) {
        board.joins(all);
        ground = new StepGround(board.map, true);
    }

    void leaves() {
        runs.remove();
    }

    private void begins() {
        synchronized (board) {
            if (search == null) {
                ground = new StepGround(board.map, true);
                search = new WildSearch(board.worlds.from(0), board.task.origin(), board.task.goal, board.map.scope.room, this, board::best, board.task::over);
                board.arrivals().forEach(this::starts);
                ends(board.last());
            }
        }
    }

    void starts(StepArrival next) {
        if (search != null && next.wild == null && next.worlds == null) {
            next.wild = search.starts(next.before == null ? null : next.before.wild, next.player, next.tick, next.keys, next.yaws, next, left(next.node));
        }
    }

    void ends(StepArrival last) {
        if (search != null && last != null && last.before != null && last.before.wild != null) {
            search.ends(search.joins(last.before.wild, last.player, last.keys, last.yaws));
        }
    }

    private double left(StepLand.Node node) {
        double left = board.steps.left(node);
        return left < StepMap.NEVER ? left : -1.0;
    }

    @Override
    public double left(FastPlayer p) {
        StepLand.Node node = ground.under(p, board.worlds.at(0));
        return node == null ? -1.0 : left(node);
    }

    @Override
    public boolean lost() {
        return board.map.isOpen();
    }

    @Override
    public void takes(WildArrival next, boolean ends) {
        StepLand.Node node = ends ? null : ground.under(next.player, board.worlds.at(next.tick - 1));
        if (!ends && node == null) {
            return;
        }
        Given known = ends ? null : given.computeIfAbsent(node, k -> new Given());
        if (!ends && known.enough(next.tick)) {
            return;
        }
        WildArrival from = next.before;
        int ticks = next.keys.length;
        for (; from.known == null; from = from.before) {
            ticks += from.keys.length;
        }
        int[] keys = new int[ticks];
        float[] yaws = new float[ticks];
        for (WildArrival at = next; at != from; at = at.before) {
            ticks -= at.keys.length;
            System.arraycopy(at.keys, 0, keys, ticks, at.keys.length);
            System.arraycopy(at.yaws, 0, yaws, ticks, at.yaws.length);
        }
        StepArrival start = (StepArrival) from.known;
        if (ends) {
            board.ends(start, keys, yaws);
            return;
        }
        if (node == start.node && start.near(next.player)) {
            return;
        }
        synchronized (board) {
            if (known.enough(next.tick)) {
                return;
            }
            if (board.map.isOpen()) {
                if (board.map.beyond(node)) {
                    known.count++;
                    known.soonest = Math.min(known.soonest, next.tick);
                    StepArrival arrival = new StepArrival(start, node, next.player, keys, yaws);
                    arrival.wild = next;
                    next.known = arrival;
                    found.add(arrival);
                    joins();
                    return;
                }
            } else if (board.steps.left(node) >= StepMap.NEVER && start.node != node && joins < MOST_JOINS) {
                joins++;
                joins(new ArrayList<StepArrival>(Collections.singletonList(new StepArrival(start, node, next.player, keys, yaws))));
            }
            StepArrival arrival = new StepArrival(start, node, next.player, keys, yaws);
            arrival.wild = next;
            if (board.takes(arrival)) {
                next.known = arrival;
                known.count++;
                known.soonest = Math.min(known.soonest, next.tick);
            }
        }
    }
}
