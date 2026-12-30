package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

final class StepCorners {

    private static final long NANOS = 250_000_000L;
    private static final int LONGER = 4;
    private static final int SPRUNG = 2;
    private static final int RESTING = 3;
    private static final int MOST_RESTING = 60;
    private static final int ANEW = 8;
    private static final int ANY_BOUNCE = 3;
    private static final double LEAST_BOUNCE = 0.5;
    private static final double MOVES = 0.1;
    private static final int[] BACKS = {0, 0, 1};

    private final StepBoard board;
    private final Map<List<Object>, List<StepCorner>> resting = new LinkedHashMap<List<Object>, List<StepCorner>>(16, 0.75F, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<List<Object>, List<StepCorner>> eldest) {
            return size() > MOST_RESTING;
        }
    };

    StepCorners(StepBoard board) {
        this.board = board;
    }

    static boolean asks(StepArrival via, StepMap.Step step) {
        return (rests(via) || climbs(via, step) || via.springs() && via.node.stands() && via.before != null && rests(via.before)) && (step.to.hangs() && !step.to.aim || step.to.stands()) && step.doors.isEmpty() && !step.beside;
    }

    private static boolean climbs(StepArrival via, StepMap.Step step) {
        return via.node.hangs() && !via.slips && step.to.stands();
    }

    boolean landsLine(StepArrival from, List<StepMap.Step> run, long nanos, BooleanSupplier over) {
        StepMap.Step last = run.get(run.size() - 1);
        if (!asks(from, last)) {
            return false;
        }
        StepClock end = StepClock.after(nanos);
        List<StepLand.Node> between = run.stream().skip(1).map(step -> step.from).collect(Collectors.toList());
        List<StepArrival> found = new ArrayList<StepArrival>();
        double springs = StepBounces.springs(last.to) ? LEAST_BOUNCE * last.bounce : Double.NEGATIVE_INFINITY;
        new StepCorner(board, from, between, last.to, Collections.singleton(last.to), moves(from) ? StepCorner.AS_IT_IS : 0, springs, ThreadLocalRandom.current().nextLong()).lands(() -> end.over() || over.getAsBoolean(), 1, found);
        return !found.isEmpty();
    }

    private static boolean moves(StepArrival at) {
        return Math.hypot(at.player.motionX, at.player.motionZ) > MOVES;
    }

    private static boolean rests(StepArrival at) {
        return (at.node.stands() || at.node.kind == StepLand.Kind.START) && !at.node.slime && at.player.onGround && !at.springs();
    }

    StepArrival lands(StepArrival via, StepMap.Step step, int level) {
        double springs = springs(via, step);
        StepArrival from = via;
        List<StepLand.Node> between = new ArrayList<StepLand.Node>();
        for (int back = via.node.hangs() ? 0 : via.springs() ? 1 : BACKS[ThreadLocalRandom.current().nextInt(BACKS.length)]; back > 0 && from.before != null && rests(from.before); back--) {
            between.add(0, from.node);
            from = from.before;
        }
        List<Object> key = new ArrayList<Object>(between);
        key.add(from.node);
        key.add(step.to);
        key.add(from.clicks.size());
        key.add(springs);
        StepCorner rested = resumed(key);
        ThreadLocalRandom luck = ThreadLocalRandom.current();
        StepCorner corner = rested != null ? rested : new StepCorner(board, from, between, step.to, Collections.singleton(step.to), luck.nextInt(StepStroll.MOST_SPOTS), springs, luck.nextLong());
        StepClock end = StepClock.after(NANOS << Math.min(LONGER, via.springs() ? level + SPRUNG : level));
        List<StepArrival> found = new ArrayList<StepArrival>();
        corner.lands(() -> end.over() || board.task.over(), 1, found);
        if (found.isEmpty()) {
            rests(key, corner);
            return null;
        }
        StepArrival one = found.get(0);
        if (step.to.aim && !StepWorlds.on(one.player, board.task.goal)) {
            return null;
        }
        return between.isEmpty() ? one : legs(one, between);
    }

    private double springs(StepArrival via, StepMap.Step step) {
        StepLand.Node then = !step.to.slime || ThreadLocalRandom.current().nextInt(ANY_BOUNCE) == 0 ? null : board.after(step.to, via.tick + step.ticks);
        StepMap.Step next = then == null ? null : board.step(step.to, then);
        double least = StepBounces.springs(step.to) ? LEAST_BOUNCE * step.bounce : Double.NEGATIVE_INFINITY;
        return next == null ? least : Math.max(least, next.weakest());
    }

    private StepCorner resumed(List<Object> key) {
        synchronized (resting) {
            List<StepCorner> known = resting.get(key);
            if (known == null || known.isEmpty() || known.size() < RESTING && ThreadLocalRandom.current().nextInt(ANEW) == 0) {
                return null;
            }
            StepCorner best = Collections.min(known, Comparator.comparingDouble(StepCorner::nearest));
            known.remove(best);
            return best;
        }
    }

    private void rests(List<Object> key, StepCorner corner) {
        synchronized (resting) {
            List<StepCorner> known = resting.computeIfAbsent(key, at -> new ArrayList<StepCorner>());
            known.add(corner);
            if (known.size() > RESTING) {
                known.remove(Collections.max(known, Comparator.comparingDouble(StepCorner::nearest)));
            }
        }
    }

    private StepArrival legs(StepArrival landing, List<StepLand.Node> between) {
        StepArrival start = landing.before;
        StepWorlds worlds = board.worlds(start);
        Movement189 movement = Movement189.on(worlds.at(start.tick));
        FastPlayer p = start.player.copy();
        StepArrival last = start;
        int since = 0;
        int place = 0;
        int length = landing.keys.length;
        for (int i = 0; i < length; i++) {
            worlds.tick(movement, p, start.tick + i, landing.keys[i], landing.yaws[i]);
            for (int k = place; k < between.size() && i + 1 < length; k++) {
                if (StepTrial.on(board.ground.goal(between.get(k)), between.get(k)).reached(p, worlds.at(start.tick + i))) {
                    last = new StepArrival(last, between.get(k), p.copy(), Arrays.copyOfRange(landing.keys, since, i + 1), Arrays.copyOfRange(landing.yaws, since, i + 1));
                    since = i + 1;
                    place = k + 1;
                    break;
                }
            }
        }
        return new StepArrival(last, landing.node, p, Arrays.copyOfRange(landing.keys, since, length), Arrays.copyOfRange(landing.yaws, since, length));
    }
}
