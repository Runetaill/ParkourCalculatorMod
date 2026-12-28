package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.wild.WildArrival;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildRuns;
import de.legoshi.parkourcalc.core.route.wild.WildSearch;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

final class StepWild implements WildSearch.Route {

    private static final long NANOS = 10_000_000L;
    private static final int MOST_GIVEN = 24;
    private static final int MOST_JOINS = 12;
    private static final boolean CARD = Boolean.getBoolean("pkc.route.cardSearch");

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
    }

    private void begins() {
        synchronized (board) {
            if (search == null) {
                ground = new StepGround(board.map, true);
                search = new WildSearch(board.worlds.from(0), board.task.origin(), board.task.goal, board.map.scope.room, this, board::best, board.task::over);
                board.arrivals().forEach(this::starts);
                ends(board.last());
                WildCard card = CARD ? WildCard.of(board.worlds.from(0)[0].rules()) : null;
                if (card != null) card.searches(search);
            }
        }
    }

    void starts(StepArrival next) {
        if (search != null && next.wild == null) {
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
            if (board.steps.left(node) >= StepMap.NEVER && start.node != node && joins < MOST_JOINS) {
                joins++;
                board.joins(start.node, node, keys.length);
                ground = new StepGround(board.map, true);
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
