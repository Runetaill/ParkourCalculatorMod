package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

final class StepWeigh {

    private static final double GRADE = 0.02;
    private static final double LOW_SIDE = 0.2;
    private static final double FAST = 0.3;
    private static final double USUAL = 0.26;
    private static final double SLOW = 0.13;
    private static final double NEAR = 1.0;
    private static final int FEW = 3;
    private static final double HARD = 60.0;
    private static final double UNSEEN = 600.0;
    private static final double DIM = 120.0;
    private static final int GLANCE = -2;
    private static final int SPRAYS = 300;
    private static final int QUICK_ASKS = 16;
    private static final int LONG_ASKS = 12;
    private static final long QUICK_NANOS = 25_000_000L;
    private static final long LONG_NANOS = 60_000_000L;

    private static final long FREE_NANOS = 2_000_000_000L;
    private static final int SHARE = 8;

    static final class Known {
        static final Known NOTHING = new Known(new double[0][]);

        private final double[][] seen;
        private final boolean proven;

        private Known(double[][] seen) {
            this(seen, false);
        }

        private Known(double[][] seen, boolean proven) {
            this.seen = seen;
            this.proven = proven;
        }

        Known proven(double least) {
            return least <= 0.0 ? new Known(seen, true) : new Known(with(Double.NEGATIVE_INFINITY, Math.nextDown(least), StepMap.NEVER).seen, true);
        }

        Known with(double low, double high, double price) {
            double[][] out = Arrays.copyOf(seen, seen.length + 1);
            out[seen.length] = new double[]{low, high, price};
            return new Known(out, proven);
        }

        private boolean has(double speed, int from) {
            return Arrays.stream(seen).anyMatch(one -> speed >= one[0] && speed <= one[1] && (one.length < 4 || one[3] == from));
        }

        private Known off(double speed, int from) {
            return off(speed, from, UNSEEN);
        }

        private Known off(double speed, int from, double price) {
            double[][] out = Arrays.copyOf(seen, seen.length + 1);
            out[seen.length] = new double[]{speed - GRADE, speed + GRADE / 2.0, price, from};
            return new Known(out, proven);
        }

        private Known lands(double speed) {
            return new Known(Arrays.stream(seen).filter(one -> one.length < 4 || speed < one[0] || speed > one[1]).toArray(double[][]::new), proven);
        }

        boolean closes(double speed) {
            for (double[] one : seen) {
                if (one[2] >= StepMap.NEVER && speed >= one[0] && speed <= one[1]) {
                    return true;
                }
            }
            return false;
        }

        double price(double speed) {
            double out = 0.0;
            for (double[] one : seen) {
                out = speed >= one[0] && speed <= one[1] ? Math.max(out, one[2]) : out;
            }
            return out;
        }

        double cheaper(double speed) {
            double price = price(speed);
            double out = Double.POSITIVE_INFINITY;
            for (double[] one : seen) {
                double past = Math.nextUp(one[1]);
                out = past > speed && past < out && price(past) < price ? past : out;
            }
            return out;
        }

        double least() {
            double out = 0.0;
            for (double[] one : seen) {
                out = one[2] >= StepMap.NEVER && one[0] == Double.NEGATIVE_INFINITY ? Math.max(out, Math.nextUp(one[1])) : out;
            }
            return out;
        }
    }

    private final StepBoard board;
    private long spent;
    private final Set<StepMap.Step> weighing = new HashSet<StepMap.Step>();
    private final Map<List<Object>, Known> known = new ConcurrentHashMap<List<Object>, Known>();
    private final Set<List<Object>> sprayed = ConcurrentHashMap.newKeySet();
    private volatile StepWeigh like = this;

    StepWeigh(StepBoard board) {
        this.board = board;
    }

    void shares(StepWeigh other) {
        like = other.like;
    }

    private static List<Object> key(StepMap.Step step) {
        return Arrays.<Object>asList(Arrays.hashCode(step.from.region), step.from.height, Arrays.hashCode(step.to.region), step.to.height, step.to.kind);
    }

    private void recalls(StepMap.Step step) {
        Known was = step.weighed == Known.NOTHING ? like.known.get(key(step)) : null;
        if (was != null) {
            step.weighed = was;
            if (board.scout != null) {
                board.scout.learns();
            }
        }
    }

    boolean weighs() {
        StepMap.Step step = null;
        double speed = 0.0;
        StepLand.Node from = null;
        StepLand.Node before = null;
        StepArrival front;
        synchronized (board) {
            boolean waits = board.scout == null || !board.scout.leads() || spent > FREE_NANOS + board.worked() / SHARE;
            for (StepMap.Step next : waits ? new ArrayList<StepMap.Step>() : board.scout.plan()) {
                double bounce = board.scout.bouncing(next);
                if (step == null && asks(next, bounce, before)) {
                    step = next;
                    speed = bounce;
                    from = before;
                }
                before = next.from;
            }
            if (step == null) {
                return false;
            }
            front = board.front();
        }
        if (sprays(step.from, speed, front)) {
            return true;
        }
        synchronized (board) {
            if (!asks(step, speed, from)) {
                return true;
            }
            weighing.add(step);
        }
        weighs(step, speed, front, from);
        return true;
    }

    private boolean sprays(StepLand.Node slime, double speed, StepArrival front) {
        if (!sprayed.add(Arrays.<Object>asList(slime.id, Math.round(speed / GRADE)))) {
            return false;
        }
        long began = System.nanoTime();
        List<StepMap.Step> steps = new ArrayList<StepMap.Step>();
        synchronized (board) {
            for (StepMap.Step step : board.steps.from(slime)) {
                if (asks(step, speed, null) && step.weakest() <= speed) {
                    steps.add(step);
                }
            }
        }
        List<StepLand.Node> exits = steps.stream().map(step -> step.to).distinct().collect(Collectors.toList());
        StepArrival via = StepScout.springs(board, slime, speed, front.tick);
        Set<StepLand.Node> hit = new StepSpray(board.worlds(front), front.tick, slime, speed).lands(via.player, exits, SPRAYS, board.task::over);
        synchronized (board) {
            spent += System.nanoTime() - began;
            for (StepMap.Step step : steps) {
                if (hit == null) {
                    break;
                }
                boolean lands = hit.contains(step.to);
                step.weighed = lands ? step.weighed.with(speed - GRADE, speed + GRADE, 0.0) : step.weighed.off(speed, GLANCE, DIM);
                if (lands) {
                    like.known.compute(key(step), (k, was) -> (was == null ? Known.NOTHING : was).with(speed - GRADE, speed + GRADE, 0.0));
                }
                if (board.why != null) {
                    board.why.weighed(step, speed, lands ? 9 : -1, System.nanoTime() - began);
                }
            }
            if (board.scout != null) {
                board.scout.learns();
            }
        }
        return true;
    }

    boolean closes(StepMap.Step step, StepArrival via) {
        double speed = via.player.motionY;
        StepLand.Node before = via.before == null ? null : via.before.node;
        boolean asks;
        synchronized (board) {
            asks = asks(step, speed, before);
        }
        if (asks) {
            sprays(step.from, speed, via);
        }
        synchronized (board) {
            asks = asks && asks(step, speed, before) && weighing.add(step);
        }
        if (asks) {
            weighs(step, speed, via, before);
        }
        return step.weighed.closes(speed);
    }

    void misses(StepMap.Step step, StepArrival via) {
        misses(step, via.player.motionY);
    }

    void misses(StepMap.Step step, double speed) {
        synchronized (board) {
            if (step.landed() || step.weighed.price(speed) >= UNSEEN) {
                return;
            }
            step.weighed = step.weighed.with(speed - GRADE, speed + GRADE / 2.0, UNSEEN);
            if (board.scout != null) {
                board.scout.learns();
            }
            if (board.why != null) {
                board.why.weighed(step, speed, 0, 0L);
            }
        }
    }

    boolean unseen(StepMap.Step step, StepArrival via) {
        return step.weighed.price(via.player.motionY) >= UNSEEN;
    }

    private void weighs(StepMap.Step step, double speed, StepArrival front, StepLand.Node before) {
        long began = System.nanoTime();
        if (proves(step, speed)) {
            synchronized (board) {
                weighing.remove(step);
                spent += System.nanoTime() - began;
                if (board.scout != null) {
                    board.scout.learns();
                }
            }
            return;
        }
        StepFall fall = StepFall.onto(before, step.from, board.map.pace);
        boolean off = false;
        int lands = FEW;
        try (RouteTimes.Span span = RouteTimes.span("weighs a planned bounce")) {
            lands = lands(step, speed, front, fall, true);
            off = lands == 0 && fall != null && lands(step, speed, front, null, false) > 0;
        } finally {
            synchronized (board) {
                weighing.remove(step);
                spent += System.nanoTime() - began;
                if (off) {
                    step.weighed = step.weighed.off(speed, before.id);
                } else {
                    double low = lands > 0 || speed > step.weakest() + LOW_SIDE ? speed - GRADE : Double.NEGATIVE_INFINITY;
                    double high = lands > 0 ? speed + GRADE : speed + GRADE / 2.0;
                    double price = lands == 0 ? UNSEEN : lands < FEW ? HARD : 0.0;
                    step.weighed = step.weighed.lands(speed).with(low, high, price);
                    like.known.compute(key(step), (k, was) -> (was == null ? Known.NOTHING : was).with(low, high, price));
                }
                if (lands < FEW && board.scout != null) {
                    board.scout.learns();
                }
                if (board.why != null) {
                    board.why.weighed(step, speed, lands, System.nanoTime() - began);
                }
            }
        }
    }

    private boolean proves(StepMap.Step step, double speed) {
        if (step.weighed.proven || board.proof.waits()) {
            return false;
        }
        double least = board.proof.weakest(step);
        synchronized (board) {
            step.weighed = step.weighed.proven(least);
            return step.weighed.closes(speed);
        }
    }

    private boolean asks(StepMap.Step step, double speed, StepLand.Node before) {
        if (!StepBounces.springs(step.from) || speed <= StepLand.JUMP || step.landed() || step.swims || step.beside || !step.doors.isEmpty() || !step.to.stands() && !step.to.hangs() || weighing.contains(step)) {
            return false;
        }
        recalls(step);
        return !step.weighed.has(speed, before == null ? -1 : before.id);
    }

    private int lands(StepMap.Step step, double speed, StepArrival front, StepFall fall, boolean longer) {
        List<StepWorlds> worlds = new ArrayList<StepWorlds>();
        worlds.add(board.worlds(front));
        if (!board.map.doors.between(step.from, step.to).isEmpty()) {
            worlds.add(new StepWorlds(board.map.doors.moved, null, 0));
        }
        for (boolean quick : longer ? new boolean[]{true, false} : new boolean[]{true}) {
            for (StepWorlds world : worlds) {
                StepArrival via = StepScout.springs(board, step.from, speed, front.tick);
                via.worlds = world;
                int good = board.back.weighs(via, step.to, board.back.goal(board, step), fall, quick ? FAST : StepGoals.gap(step) < NEAR ? SLOW : USUAL, quick ? QUICK_ASKS : LONG_ASKS, quick ? FEW : 1, quick ? QUICK_NANOS : LONG_NANOS);
                if (good > 0) {
                    return good;
                }
            }
        }
        return 0;
    }
}
