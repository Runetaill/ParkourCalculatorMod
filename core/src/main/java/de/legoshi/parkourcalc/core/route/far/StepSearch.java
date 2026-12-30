package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopCarry;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.lang.ref.SoftReference;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

final class StepSearch implements HeapFloor.Eased {

    private static final long RUN_UP_NANOS = 2_000_000_000L;
    private static final class Level {
        private final int back;
        private final long nanos;

        private Level(int back, double seconds) {
            this.back = back;
            this.nanos = (long) (seconds * 1.0e9);
        }
    }

    private static final Level[] LEVELS = {new Level(0, 0.06), new Level(0, 0.5), new Level(1, 0.8), new Level(0, 1.0), new Level(2, 1.5), new Level(1, 2.0), new Level(0, 4.0),
            new Level(2, 6.0), new Level(0, 12.0), new Level(1, 20.0), new Level(0, 30.0), new Level(2, 60.0)};
    static final int QUICK = 2;
    private static final int SLOW_LEVEL = 1;
    private static final long FIRST_NANOS = 8_000_000L;
    private static final long FAN_NANOS = 30_000_000L;
    private static final long[] GLIDES = {100_000_000L, 300_000_000L, 1_500_000_000L};
    private static final long BACK_NANOS = 400_000_000L;
    private static final long FASTER_NANOS = 1_500_000_000L;
    static final int MOST_LEVELS = LEVELS.length;
    private static final int LONGEST = 90;
    private static final int CARRIES = 3;
    private static final int TOGETHER = 2;
    private static final double SPRINGS = 0.6;
    private static final int AIMED = 3;
    private static final int RUN_UPS = 3;
    private static final double PACE = 0.05;
    private static final double DEEPER = 0.15;
    private static final int ANEW = 2;
    private static final double VAINLY = 50.0;
    private static final long ANEW_NANOS = 300_000_000L;
    private static final long ANEW_LONG_NANOS = 1_000_000_000L;
    private static final int WHOLE = 3;
    private static final int WHOLE_ASKS = 2;
    private static final long WHOLE_NANOS = 1_250_000_000L;
    private static final long KICK_NANOS = 2_000_000_000L;
    private static final int PLUNGES = 4;
    private static final int SWAYS = 4;
    private static final int SWAYED = 80;
    private static final int SWAY_ASKS = 6;
    private static final long SWAY_NANOS = 60_000_000L;
    private static final long SWAY_LONG_NANOS = 1_200_000_000L;
    private static final int SOAKS = -11;
    private static final int MOST_SOAKS = 3;
    private static final long SOAK_NANOS = 500_000_000L;
    private static final int ALONG = -1;
    private static final double INTO_FLOOR = 1.0e-3;
    private static final long THROWN_NANOS = 2_500_000_000L;
    private static final int STRONGLY = ALONG - 1;
    private static final int ONWARD = -7;
    private static final int THROWN = -11;
    private static final int CLIMB = -2;
    private static final int OVER = -8;
    private static final int PAST = -9;
    private static final int MOST_BACK = 2;
    private static final int MOST_OVER = 40;
    private static final int CLIMBS = 4;
    private static final double UNDER = 2.0;
    private static final double RUNG = 0.6;
    private static final long RUNG_NANOS = 200_000_000L;
    private static final long LOWER_RUNG_NANOS = 300_000_000L;
    private static final int LONGER = 2;
    private static final long RUNG_LOOK_NANOS = 100_000_000L;
    private static final double GRABBED = 0.15;
    private static final double CHAINED = 0.3;
    private static final int MOST_RUNG_TICKS = 60;
    private static final long CLIMB_NANOS = 300_000_000L;

    private final StepBoard board;
    private final StepClings clings;
    private final Map<List<Object>, SoftReference<StepTrial>> rests = new LinkedHashMap<List<Object>, SoftReference<StepTrial>>();
    private final Map<Integer, Long> took = new HashMap<Integer, Long>();
    private final Set<List<Object>> before = new HashSet<List<Object>>();
    private final Map<List<Integer>, Integer> wholes = new HashMap<List<Integer>, Integer>();

    StepSearch(StepBoard board) {
        this.board = board;
        this.clings = new StepClings(board);
        HeapFloor.eases(this);
    }

    @Override
    public void eases() {
        synchronized (board) {
            rests.clear();
        }
    }

    void search(StepArrival via, StepMap.Step step) {
        long began = StepClock.nanos();
        long since = System.nanoTime();
        int slot = board.slot(step);
        int level;
        synchronized (board) {
            level = via.notes().levels.getOrDefault(slot, 0);
        }
        if (level >= QUICK && level < MOST_LEVELS) {
            synchronized (board) {
                level = step.deeper(level);
            }
        }
        int next = level + 1;
        try {
            next = !step.doors.isEmpty() ? presses(via, step, level) : level >= StepBoard.FIRST_PART ? part(via, step, level) : hops(via, step, level);
            if (level < StepBoard.FIRST_PART && via.before != null && StepBounces.springs(via.node) && unreached(step)) {
                board.relands(via, step);
            }
        } finally {
            synchronized (board) {
                via.notes().busy.remove(slot);
                via.notes().levels.put(slot, next);
                step.spends(StepClock.nanos() - began);
                if (board.why != null) {
                    board.why.tried(step, !board.there(step.to).isEmpty() && step.landed(), Double.MAX_VALUE, System.nanoTime() - since, RouteWhy.note(), String.format(Locale.ROOT, " depth %d from %s out of %s, strongest there %.2f up of %.2f", level, StepWhy.state(via), via.before == null ? "start" : String.format(Locale.ROOT, "%.1f %.0f", via.before.node.x, via.before.node.height), board.there(step.to).stream().mapToDouble(at -> at.player.motionY).max().orElse(Double.NaN), step.bounce));
                }
                board.notifyAll();
            }
            board.steps.respread();
        }
    }

    void first(StepArrival via, StepMap.Step step) {
        int slot = board.slot(step);
        boolean lands = false;
        try {
            List<StepArrival> quick = board.leaps.lands(via, step, StepBounces.springs(step.to) ? StepScout.STRONG * step.bounce : Double.NEGATIVE_INFINITY, FIRST_NANOS);
            if (!quick.isEmpty()) {
                lands = true;
                told(via, step, quick.get(0).keys.length, 0, 0);
                takes(via, step, quick.get(0));
            }
        } finally {
            synchronized (board) {
                via.notes().busy.remove(slot);
                if (lands) {
                    via.notes().levels.put(slot, board.ends(step) ? 1 : StepBoard.FIRST_PART);
                }
                board.notifyAll();
            }
            if (lands) {
                board.steps.respread();
            }
        }
    }

    private int presses(StepArrival via, StepMap.Step step, int level) {
        StepArrival next = board.presses.lands(this, via, via, step, level);
        next = next == null && unreached(step) ? pressesOver(via, step, level) : next;
        told(via, step, next == null ? 0 : next.keys.length, 0, Math.min(level, MOST_LEVELS - 1));
        if (next != null) {
            between(via, next);
            takes(next.before, step, next);
        }
        return next != null || level + 1 >= StepPresses.ROUNDS ? StepBoard.DONE : level + 1;
    }

    void fans(StepArrival via, StepMap.Step step, int round) {
        List<StepArrival> quick = board.leaps.lands(via, step, Double.NEGATIVE_INFINITY, FAN_NANOS);
        if (!quick.isEmpty()) {
            told(via, step, quick.get(0).keys.length, 0, 0);
            takes(via, step, quick.get(0));
            return;
        }
        StepArrival landing = board.direct.fans(via, step, round);
        if (landing != null) {
            told(via, step, landing.keys.length, 0, 0);
            takes(via, step, landing);
        }
    }

    private StepArrival pressesOver(StepArrival via, StepMap.Step step, int level) {
        StepArrival from = via.before == null || StepBounces.springs(via.node) ? null : placeBefore(via);
        boolean asks = from != null && via.tick - from.tick <= MOST_OVER && from.notes().vainBefore.add(Arrays.asList(OVER, step.to.id, via.node.id, level));
        return asks ? board.presses.landsOver(from, step, level) : null;
    }

    private boolean pressesPast(StepArrival via, StepMap.Step step, int level) {
        StepArrival landing = unreached(step) ? past(via, step, level) : null;
        if (landing == null) {
            return false;
        }
        told(via, step, Math.max(1, landing.tick - via.tick), 0, 0);
        between(via, landing);
        return board.takes(landing);
    }

    boolean onTheRun(StepArrival from, List<StepLand.Node> over, StepMap.Step step, HopGoal goal, long nanos, List<StepArrival> landings) {
        if (!step.from.stands() || !StepLeaps.asks(step)) {
            return false;
        }
        long began = StepClock.nanos();
        List<StepArrival> out = board.back.chained(from, over, step.to, goal, HopChain.ROUNDS, nanos);
        if (board.why != null) {
            board.why.helped("both jumps from " + StepWhy.state(from) + (over.size() > 1 ? " over " + StepWhy.where(over.get(0)) : ""), 0, step, StepClock.nanos() - began, out.size(), false);
        }
        if (out.isEmpty()) {
            return false;
        }
        StepArrival landing = out.get(out.size() - 1);
        landing.asks(landing.before, step);
        landings.add(landing);
        return true;
    }

    StepArrival past(StepArrival via, StepMap.Step step, int level) {
        int round = level > 0 ? 1 : 0;
        if (board.presses == null || StepBounces.springs(via.node) || !step.to.stands() && !step.to.hangs()) {
            return null;
        }
        List<StepArrival> froms = new ArrayList<StepArrival>();
        for (StepArrival from = via; from != null && froms.size() <= MOST_BACK && via.tick - from.tick <= MOST_OVER; from = from.before == null ? null : placeBefore(from)) {
            froms.add(step.rushed && froms.size() == 1 ? 0 : froms.size(), from);
        }
        for (StepArrival from : froms) {
            for (int turn = 0; turn <= StepPresses.MOST_PAST && !board.task.over(); turn++) {
                boolean asks = from.notes().vainBefore.add(Arrays.asList(PAST, step.to.id, via.node.id, turn, round));
                StepArrival landing = asks ? board.presses.landsPast(from, via, step, turn, round) : null;
                if (landing != null) {
                    landing.asks(landing.before, step);
                    return landing;
                }
            }
        }
        return null;
    }

    private boolean direct(StepArrival via, StepMap.Step step, int level, long began) {
        StepArrival landing = unreached(step) ? board.direct.lands(via, step, StepClock.nanos() - began) : null;
        if (landing != null) {
            told(via, step, landing.keys.length, 0, level);
            takes(via, step, landing);
        }
        return landing != null;
    }

    private int hops(StepArrival via, StepMap.Step step, int level) {
        int next = flies(via, step, level);
        StepArrival landing = unreached(step) ? soaks(via, step, level) : null;
        if (landing != null) {
            told(via, step, Math.max(1, landing.tick - via.tick), 0, level);
            between(via, landing);
            takes(landing.before, step, landing);
            return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
        }
        return pressesOnward(via, step, level) ? board.ends(step) ? level + 1 : StepBoard.FIRST_PART : next;
    }

    private boolean runsUp(StepArrival via, StepMap.Step step, int level) {
        boolean asks = board.presses != null && unreached(step) && !step.beside && step.from.stands() && step.from.part != step.to.part && via.player.onGround;
        StepArrival landing = asks ? board.presses.runsUp(via, step) : null;
        if (landing != null) {
            told(via, step, landing.keys.length, 0, level);
            takes(via, step, landing);
        }
        return landing != null;
    }

    StepArrival soaks(StepArrival via, StepMap.Step step, int level) {
        if (!via.node.swims() && !via.node.dips() || via.before == null || level > MOST_SOAKS || !step.doors.isEmpty()) {
            return null;
        }
        List<StepLand.Node> over = new ArrayList<StepLand.Node>();
        StepArrival at = via;
        for (int back = 1; back <= ANEW && at.before != null && via.tick - at.before.tick <= MOST_OVER && !board.task.over(); back++, at = at.before) {
            over.add(0, at.node);
            List<StepArrival> flown = at.before.notes().vainBefore.add(Arrays.asList(SOAKS, pool(step.to), pool(via.node), level)) ? board.back.chained(at.before, over, step.to, board.back.goal(board, step), HopChain.ROUNDS, back * back * SOAK_NANOS << level) : new ArrayList<StepArrival>();
            if (!flown.isEmpty()) {
                StepArrival landing = flown.get(flown.size() - 1);
                landing.asks(landing.before, step);
                return landing;
            }
        }
        return null;
    }

    private static int pool(StepLand.Node node) {
        return node.swims() || node.dips() ? Arrays.asList((int) Math.floor(node.x), (int) Math.floor(node.height), (int) Math.floor(node.z)).hashCode() : node.id;
    }

    private int flies(StepArrival via, StepMap.Step step, int level) {
        boolean tooFar = StepGoals.outOfReach(step, via.player, board.map.pace);
        boolean closed = via.before != null && board.weigh.closes(step, via);
        tooFar = tooFar || !closed && level == 0 && via.before != null && board.proof.misses(via, step);
        long began = StepClock.nanos();
        if (!closed && direct(via, step, level, began)) {
            return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
        }
        if (step.never()) {
            told(via, step, 0, 0, level);
            return StepBoard.DONE;
        }
        boolean refused = board.direct.refuses(via, step, level);
        if ((refused || level > 0) && runsUp(via, step, level)) {
            return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
        }
        if (refused) {
            if (level == SLOW_LEVEL && unreached(step) && board.direct.slow(via, step) && backs(via, step, level)) {
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
            told(via, step, 0, 0, level);
            return level + 1;
        }
        int hard = board.scout != null && via.before != null && StepBounces.springs(via.node) && StepLeaps.asks(step) && unreached(step) ? 1 : 0;
        if (level < hard && (closed || tooFar || StepGoals.tooSlow(step, via.player, board.map.pace))) {
            told(via, step, 0, 0, level);
            return level + 1;
        }
        if (!closed && level < QUICK && via.before != null && StepBounces.springs(via.node) && StepGoals.tooSlow(step, via.player, board.map.pace)) {
            List<StepArrival> again = new ArrayList<StepArrival>();
            if (via.notes().vain.add(step.to.id) && landsAnew(via, step, again)) {
                told(via, step, 0, 0, level);
                again.forEach(landing -> takes(landing.before, step, landing));
                return StepBoard.DONE;
            }
            if (!tooFar) {
                told(via, step, 0, 0, level);
                return level + 1;
            }
        }
        if (closed || tooFar) {
            List<StepArrival> anew = new ArrayList<StepArrival>();
            if (StepBounces.springs(via.node) && unreached(step) && landsAnew(via, step, anew)) {
                told(via, step, anew.get(0).tick - via.tick, 0, level);
                anew.forEach(landing -> takes(landing.before, step, landing));
                return StepBoard.DONE;
            }
            told(via, step, 0, 0, level);
            board.wantsParts(via, StepGoals.easiest(board.steps, step, via.player.motionY, board.map.pace));
            return StepBoard.DONE;
        }
        if (level > 0 && level < QUICK && slows(via.node) && unreached(step) && (step.to.stands() || step.to.hangs())) {
            List<StepArrival> thrown = new ArrayList<StepArrival>();
            throwsAnew(via, step, level, thrown);
            if (keeps(step, thrown)) {
                told(via, step, thrown.get(0).tick - via.tick, 0, level);
                takes(thrown.get(0).before, step, thrown.get(0));
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
        }
        StepArrival glided = glides(via, step);
        if (glided != null) {
            told(via, step, glided.keys.length, 0, level);
            takes(via, step, glided);
            return StepBoard.FIRST_PART;
        }
        if (level <= hard && board.scout != null && StepLeaps.asks(step)) {
            StepMap.Step onward = board.scout.onward(step, via);
            double springs = StepBounces.springs(step.to) ? StepScout.STRONG * StepScout.bounces(step, via.player.motionY) : Double.NEGATIVE_INFINITY;
            List<StepArrival> quick = onward == null ? new ArrayList<StepArrival>() : board.leaps.solves(via, step, onward, StepScout.PAIR_NANOS);
            List<StepArrival> strong = new ArrayList<StepArrival>();
            if (quick.isEmpty() && onward != null && strongly(via, step, onward, strong)) {
                told(via, step, strong.get(0).tick - via.tick, 0, level);
                strong.forEach(landing -> takes(landing.before, step, landing));
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
            if (quick.isEmpty()) {
                quick = board.leaps.solves(via, step, springs, StepScout.LEAP_NANOS);
            }
            if (!quick.isEmpty()) {
                told(via, step, quick.get(0).keys.length, 0, level);
                for (StepArrival landing : StepBounces.springs(step.from) ? quick : quick.subList(0, 1)) {
                    takes(via, step, landing);
                }
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
            if (level < hard) {
                told(via, step, 0, 0, level);
                return level + 1;
            }
            double closest = board.leaps.closest();
            double chased = bouncesQuick(via, step, null, Double.NEGATIVE_INFINITY, StepScout.PAIR, StepScout.PAIR_NANOS << (StepBounces.springs(via.node) ? StepScout.LEAP_LEVELS : 0), quick);
            if (!quick.isEmpty()) {
                StepArrival landing = quick.get(0);
                told(via, step, landing.keys.length, 0, level);
                between(via, landing);
                takes(landing.before, step, landing);
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
            List<StepArrival> sprung = new ArrayList<StepArrival>();
            if (sprung(via, step, sprung)) {
                told(via, step, sprung.get(0).tick - via.tick, 0, level);
                sprung.forEach(landing -> takes(landing.before, step, landing));
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
            List<StepArrival> paired = new ArrayList<StepArrival>();
            if (!StepBounces.springs(via.node) && unreached(step) && landsAnew(via, step, paired)) {
                told(via, step, paired.get(0).tick - via.tick, 0, level);
                takes(paired.get(0).before, step, paired.get(0));
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
            boolean off = (StepBounces.springs(via.node) ? Math.min(closest, chased) : closest) > StepScout.OFF;
            if ((off || step.rushed) && pressesPast(via, step, level)) {
                return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
            }
            if (off) {
                if (StepBounces.springs(via.node) && !via.notes().vain.contains(step.to.id) && StepCorners.asks(via, step) && unreached(step) && corners(via, step, level)) {
                    return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
                }
                told(via, step, 0, 0, level);
                if (!via.notes().vain.contains(step.to.id)) {
                    return level + 1;
                }
                List<StepArrival> again = new ArrayList<StepArrival>();
                if (landsAnew(via, step, again)) {
                    again.forEach(landing -> takes(landing.before, step, landing));
                }
                return StepBoard.DONE;
            }
        }
        StepArrival rung = isUnheld(step) ? rung(via, step, level) : null;
        if (rung != null) {
            told(via, step, rung.node == step.to ? rung.keys.length : 0, 0, level);
            if (rung.node != step.to) {
                told(via, board.step(via.node, rung.node), rung.keys.length, 0, level);
            }
            board.takes(rung);
            return level + 1;
        }
        List<StepArrival> kicked = new ArrayList<StepArrival>();
        if (level > 0 && via.node.boosts() && unreached(step) && landsAnew(via, step, kicked)) {
            told(via, step, kicked.get(0).tick - via.tick, 0, level);
            takes(kicked.get(0).before, step, kicked.get(0));
            return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
        }
        if (level >= QUICK - 1 && StepCorners.asks(via, step) && unreached(step) && corners(via, step, level)) {
            return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
        }
        if (level >= QUICK && unreached(step) && backs(via, step, level)) {
            return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
        }
        StepArrival from = back(via, step, level);
        if (from == null) {
            return level + 1;
        }
        int lead = via.tick - from.tick;
        List<Object> place = Arrays.<Object>asList(System.identityHashCode(from), board.slot(step));
        StepTrial trial = level < QUICK ? bouncesOnce(via, step, level) : null;
        if (trial == null) {
            synchronized (board) {
                SoftReference<StepTrial> rested = rests.remove(place);
                trial = rested == null ? null : rested.get();
            }
            trial = trial == null ? hops(from, step) : trial;
            via.notes().possible.putIfAbsent(board.slot(step), trial.possible() - lead);
            trial.run(budget(step, level), Integer.MAX_VALUE);
        }
        if (trial.paused()) {
            rests(place, trial);
        }
        via.notes().expected.merge(board.slot(step), trial.possible() - lead, (known, now) -> via.node.swims() || via.node.dips() ? Math.max(known, now) : now);
        boolean lands = trial.lands();
        told(via, step, trial.lands() ? trial.ticks() - lead : 0, trial.possible() - lead, level);
        takes(via, trial);
        trial.landings.forEach(board::goesOn);
        trial.landings.clear();
        if (trial.paused() && board.task.over()) {
            return level;
        }
        if (StepBounces.springs(via.node) && level < QUICK && fallsShort(via, step, trial, lead) && !together(via, step) && trial.lands()) {
            board.wantsParts(via, StepGoals.easiest(board.steps, step, via.player.motionY, board.map.pace));
        }
        if (trial.landsBest()) {
            return board.ends(step) ? StepBoard.DONE : StepBoard.FIRST_PART;
        }
        if (direct(via, step, level, began) || !lands && pressesPast(via, step, level)) {
            return board.ends(step) ? level + 1 : StepBoard.FIRST_PART;
        }
        if (via.before == null && !lands && !trial.paused() && !StepBounces.springs(via.node)) {
            return StepBoard.DONE;
        }
        if (level == QUICK - 1 || level < QUICK && (falls(via, step, trial.possible() - lead) || via.node.slime && StepGoals.bouncesTwice(step, via.player.motionY, trial.possible() - lead))) {
            board.wantsParts(via, StepGoals.easiest(board.steps, step, via.player.motionY, board.map.pace));
            if (board.latest(step.to) < Integer.MAX_VALUE && board.soonest(via, step) == Integer.MAX_VALUE) {
                board.owes(via, step);
            }
        }
        return level + 1;
    }

    private boolean pressesOnward(StepArrival via, StepMap.Step step, int level) {
        boolean asks = board.presses != null && via.before != null && !via.clicks.isEmpty() && via.node.stands() && !via.node.slime && (step.to.stands() || step.to.hangs());
        if (!asks || !unreached(step) || !via.before.notes().vainBefore.add(Arrays.asList(ONWARD, step.to.id, via.node.id))) {
            return false;
        }
        StepArrival landing = board.presses.landsOnward(via, step);
        if (landing == null) {
            return false;
        }
        told(via, step, Math.max(1, landing.tick - via.tick), 0, level);
        landing.asks(landing.before, step);
        return board.takes(landing);
    }

    StepArrival glides(StepArrival via, StepMap.Step step) {
        if (!StepGlide.asks(via, step.to, board.worlds(via))) {
            return null;
        }
        int round = via.notes().glided.merge(step.to.id, 1, Integer::sum) - 1;
        StepArrival landing = round < GLIDES.length ? new StepGlide(board.worlds(via), via, step.to, round).lands(GLIDES[round]) : null;
        boolean soft = landing != null && StepBounces.springs(step.to) && landing.player.motionY < StepScout.SPRINGS * StepScout.bounces(step, via.player.motionY);
        return soft ? null : landing;
    }

    boolean sprung(StepArrival from, StepMap.Step step, List<StepArrival> landings) {
        if (!StepBounces.springs(from.node) || !unreached(step) || board.weigh.unseen(step, from)) {
            return false;
        }
        landings.addAll(bouncesWhole(from, step));
        if (landings.isEmpty()) {
            landings.addAll(board.back.sprung(from, step.to, board.back.goal(step.to)).landings);
        }
        if (landings.isEmpty() && board.back.unmet(from, step.to)) {
            board.weigh.misses(step, from);
        }
        return keeps(step, landings);
    }

    boolean strongly(StepArrival from, StepMap.Step step, StepMap.Step onward, List<StepArrival> landings) {
        if (!StepBounces.springs(from.node) || !step.to.stands() || !StepLeaps.asks(step) || onward.weakest() <= StepLand.JUMP) {
            return false;
        }
        earlier(from, step.to, board.back.goal(step.to).rising(onward.weakest()), Arrays.asList(STRONGLY, step.to.id, onward.to.id), landings);
        return keeps(step, landings);
    }

    private void earlier(StepArrival from, StepLand.Node to, HopGoal goal, List<Integer> asked, List<StepArrival> landings) {
        List<StepLand.Node> over = new ArrayList<StepLand.Node>();
        List<Integer> places = new ArrayList<Integer>(asked);
        List<StepArrival> starts = new ArrayList<StepArrival>();
        List<Integer> cut = new ArrayList<Integer>();
        StepArrival at = from;
        for (int back = 1; back <= ANEW && at.before != null && landings.isEmpty(); back++, at = at.before) {
            over.add(0, at.node);
            places.add(at.node.id);
            starts.add(at.before);
            if (at.before.notes().vainBefore.add(new ArrayList<Integer>(places))) {
                StepClock until = StepClock.after(ANEW_NANOS);
                landings.addAll(board.back.chained(at.before, over, to, goal, HopChain.ROUNDS, ANEW_NANOS));
                if (until.over()) {
                    cut.add(back);
                }
            }
        }
        for (int i = 0; i < cut.size() && landings.isEmpty() && StepBounces.springs(from.node); i++) {
            int back = cut.get(i);
            landings.addAll(board.back.chained(starts.get(back - 1), over.subList(over.size() - back, over.size()), to, goal, HopChain.ROUNDS, ANEW_LONG_NANOS));
        }
    }

    private boolean slows(StepLand.Node node) {
        return node.stands() && board.task.world.at((int) Math.floor(node.x), (int) Math.floor(node.height - INTO_FLOOR), (int) Math.floor(node.z)).has(BlockKind.SOUL_SAND);
    }

    private void throwsAnew(StepArrival from, StepMap.Step step, int round, List<StepArrival> landings) {
        List<StepLand.Node> way = new ArrayList<StepLand.Node>(Arrays.asList(from.node, step.to));
        StepArrival at = from.before;
        for (int back = 0; back < ANEW && at != null && landings.isEmpty() && !board.task.over(); back++, at = at.before) {
            StepLand.Node floor = floor(at);
            if (floor == null || !StepBeam.asks(floor, way.get(0)) || way.get(0).part == floor.part) {
                return;
            }
            way.add(0, floor);
            if (at.notes().vainBefore.add(Arrays.asList(THROWN, back, step.to.id, from.node.id, round))) {
                long began = StepClock.nanos();
                StepClock ends = StepClock.after(THROWN_NANOS);
                StepBeam beam = new StepBeam(board.worlds(at).at(at.tick), () -> ends.over() || board.task.over());
                beam.flies(at, way, StepBeam.THROWS + round);
                RouteWhy.says("THROWS over %d jumps from %s to %s reach %d in %.2f s", way.size() - 1, StepRoad.at(floor), StepRoad.at(step.to), beam.levels.size(), (StepClock.nanos() - began) / 1.0e9);
                if (beam.levels.size() == way.size() - 1) {
                    landings.addAll(beam.levels.get(way.size() - 2).subList(0, 1));
                }
            }
        }
    }

    private StepLand.Node floor(StepArrival at) {
        return at.node.kind != StepLand.Kind.START ? at.node : at.player.onGround ? board.ground.under(at.player, board.worlds(at).at(at.tick)) : null;
    }

    private List<StepArrival> bouncesWhole(StepArrival from, StepMap.Step step) {
        List<StepLand.Node> over = new ArrayList<StepLand.Node>();
        List<Integer> places = new ArrayList<Integer>(Collections.singletonList(step.to.id));
        StepArrival at = from;
        while (at != null && StepBounces.springs(at.node) && over.size() < WHOLE) {
            over.add(0, at.node);
            places.add(at.node.id);
            at = at.before;
        }
        if (over.isEmpty() || at == null || !at.node.stands() || StepBounces.springs(at.node) || !step.to.stands() && !step.to.hangs()) {
            return Collections.<StepArrival>emptyList();
        }
        places.add(at.node.id);
        synchronized (board) {
            if (wholes.merge(places, 1, Integer::sum) > WHOLE_ASKS) {
                return Collections.<StepArrival>emptyList();
            }
        }
        return board.back.chained(at, over, step.to, board.back.goal(step.to), HopChain.ROUNDS, WHOLE_NANOS * over.size());
    }

    boolean landsAnew(StepArrival from, StepMap.Step step, List<StepArrival> landings) {
        try (RouteTimes.Span span = RouteTimes.span("lands on the takeoff anew")) {
            return anew(from, step, landings);
        }
    }

    private boolean anew(StepArrival from, StepMap.Step step, List<StepArrival> landings) {
        boolean springs = StepBounces.springs(from.node);
        if (from.node.boosts()) {
            return kicksAnew(from, step, landings);
        }
        if (!springs && !from.node.stands() || !step.to.stands() && !step.to.hangs()) {
            return false;
        }
        StepArrival both = springs && StepCorners.asks(from, step) && !StepGoals.tooFar(step, from.player.motionY, board.map.pace) ? board.corners.lands(from, step, 0) : null;
        if (both != null && both.node == step.to) {
            landings.add(both);
            return keeps(step, landings);
        }
        boolean swaysFirst = springs && !board.weigh.unseen(step, from) && board.swayed.containsKey(swayed(step));
        if (swaysFirst) {
            sways(from, step, landings);
        }
        if (landings.isEmpty()) {
            earlier(from, step.to, board.back.goal(step.to), Arrays.asList(ALONG, step.to.id), landings);
        }
        if (landings.isEmpty() && slows(from.node)) {
            throwsAnew(from, step, 0, landings);
        }
        springs &= !board.weigh.unseen(step, from);
        if (landings.isEmpty() && springs) {
            landings.addAll(bouncesWhole(from, step));
        }
        if (landings.isEmpty() && springs && !swaysFirst) {
            sways(from, step, landings);
        }
        if (landings.isEmpty() && springs) {
            landings.addAll(board.back.around(from, step.to, board.back.goal(step.to)));
        }
        if (landings.isEmpty() && springs) {
            landings.addAll(board.back.sprung(from, step.to, board.back.goal(step.to)).landings);
        }
        if (landings.isEmpty() && springs && board.back.barren(from, step.to)) {
            step.refutes(from.player.motionY);
        }
        if (landings.isEmpty() && springs && board.back.unmet(from, step.to)) {
            board.weigh.misses(step, from);
        }
        return keeps(step, landings);
    }

    boolean stronger(StepArrival from, StepMap.Step step, boolean refused) {
        if (!StepBounces.springs(from.node) || from.before == null) {
            return false;
        }
        Map<StepMap.Step, Double> better = new HashMap<StepMap.Step, Double>();
        synchronized (board) {
            double least = refused ? StepMap.NEVER : step.cost() + board.steps.left(step.to);
            for (StepMap.Step other : board.steps.from(from.node)) {
                boolean open = !other.beside && other.doors.isEmpty() && other.to != from.node && (other.to.stands() || other.to.hangs());
                double left = other.cost() + board.steps.left(other.to);
                if (open && !other.carried(from.player.motionY) && board.there(other.to).isEmpty() && left < least) {
                    better.put(other, left);
                }
            }
        }
        better.replaceAll((other, left) -> left + VAINLY * board.back.vain(from, other.to));
        StepMap.Step best = better.entrySet().stream().sorted(Map.Entry.comparingByValue()).map(Map.Entry::getKey).filter(other -> board.back.offers(from, other.to, other.weakest())).findFirst().orElse(null);
        if (best == null) {
            return false;
        }
        StepBack.Answer answer;
        try (RouteTimes.Span span = RouteTimes.span("asks for a stronger bounce")) {
            answer = board.back.sprung(from, best.to, board.back.goal(best.to), best.weakest());
        }
        for (StepArrival landing : answer.lands() ? answer.landings : answer.reached) {
            StepMap.Step into = board.step(landing.before.node, landing.node);
            landing.asks(landing.before, into == null ? best : into);
            landing.further = landing.node != best.to;
            board.takes(landing);
        }
        return answer.lands();
    }

    private boolean keeps(StepMap.Step step, List<StepArrival> landings) {
        if (landings.isEmpty()) {
            return false;
        }
        for (StepArrival landing : landings) {
            StepMap.Step into = landing.node == step.to ? null : board.step(landing.before.node, landing.node);
            landing.asks(landing.before, into == null ? step : into);
            landing.further = landing.node != step.to;
            if (landing.further && !landing.guessed) {
                board.takes(landing);
            }
        }
        landings.subList(0, landings.size() - 1).clear();
        return true;
    }

    boolean corners(StepArrival via, StepMap.Step step, int level) {
        if (step.to.aim && step.landed()) {
            return false;
        }
        StepArrival landing = board.corners.lands(via, step, level);
        if (landing == null) {
            return false;
        }
        boolean wanted = landing.node == step.to;
        for (StepArrival leg = landing; leg.before != null && !isBefore(leg, via); leg = leg.before) {
            StepMap.Step into = leg == landing && wanted ? step : board.step(leg.before.node, leg.node);
            leg.asks(leg.before, into == null ? step : into);
            leg.further = leg != landing || !wanted;
        }
        if (wanted) {
            told(via, step, Math.max(1, landing.tick - via.tick), 0, level);
        }
        between(via, landing);
        return board.takes(landing) && wanted;
    }

    private static List<Double> swayed(StepMap.Step step) {
        return Arrays.asList(step.from.x, step.from.height, step.from.z, step.to.x, step.to.height, step.to.z);
    }

    private boolean hasRungBelow(StepMap.Step step) {
        synchronized (board) {
            return board.steps.known(step.from).stream().anyMatch(other -> other.to.hangs() && !other.beside && Math.abs(other.to.x - step.to.x) < RUNG && Math.abs(other.to.z - step.to.z) < RUNG && other.to.height < step.to.height && other.to.height >= step.to.height - UNDER);
        }
    }

    boolean sways(StepArrival from, StepMap.Step step, List<StepArrival> landings) {
        if (step.to.stands() && hasRungBelow(step)) {
            return false;
        }
        int asked = board.swayed.merge(swayed(step), 1, Integer::sum) - 1;
        long nanos = asked == 0 ? SWAY_NANOS : SWAY_LONG_NANOS;
        StepArrival at = asked < SWAY_ASKS ? from.before : null;
        for (int back = 1; back <= SWAYS && at != null && from.tick - at.tick <= SWAYED && landings.isEmpty(); back++, at = at.before) {
            landings.addAll(new StepSway(board, from, back, step.to, asked).lands(back == 1 ? nanos : nanos / 2));
        }
        return keeps(step, landings);
    }

    private boolean kicksAnew(StepArrival from, StepMap.Step step, List<StepArrival> landings) {
        if (!StepPlunge.asks(from.node, step.to)) {
            return false;
        }
        StepArrival at = from;
        while (at.before != null && !at.before.node.stands()) {
            at = at.before;
        }
        for (int back = 1; back <= ANEW && at.before != null && at.before.node.stands() && landings.isEmpty(); back++, at = at.before) {
            StepLand.Node ledge = back > 1 ? at.node : null;
            int round = 0;
            while (round < PLUNGES && !at.before.notes().vainBefore.add(Arrays.asList(ALONG, step.to.id, from.node.id, back > 1 ? ledge.id : ALONG, round))) {
                round++;
            }
            if (round < (back > 1 ? PLUNGES : 1)) {
                landings.addAll(new StepPlunge(board, at.before, ledge, from.node, step.to, round).lands(KICK_NANOS));
            }
        }
        return keeps(step, landings);
    }

    private boolean unreached(StepMap.Step step) {
        synchronized (board) {
            return board.there(step.to).isEmpty();
        }
    }

    StepArrival rung(StepArrival via, StepMap.Step step, int level) {
        if (!step.to.hangs() || !via.node.stands() || StepBounces.springs(via.node) || step.beside || step.swims || !step.doors.isEmpty()) {
            return null;
        }
        List<StepMap.Step> rungs;
        synchronized (board) {
            rungs = board.steps.from(via.node).stream().filter(other -> other == step || isUnder(other, step)).filter(other -> isUnheld(other) && (other == step || other.look == null || other.look.lands.isEmpty()))
                    .sorted(Comparator.comparingDouble(other -> -other.to.height)).collect(Collectors.toList());
        }
        for (StepMap.Step rung : rungs) {
            StepArrival landing = grabbed(via, rung, StepClock.after(RUNG_LOOK_NANOS));
            landing = landing == null ? chained(via, rung, StepClock.after(RUNG_LOOK_NANOS)) : landing;
            if (landing != null) {
                return landing;
            }
        }
        for (StepMap.Step rung : rungs) {
            long nanos = (rung == step ? RUNG_NANOS : LOWER_RUNG_NANOS) << Math.min(LONGER, level);
            StepArrival landing = rung == step ? null : grabbed(via, rung, StepClock.after(nanos));
            landing = landing == null ? chained(via, rung, StepClock.after(nanos)) : landing;
            if (landing != null) {
                return landing;
            }
        }
        return null;
    }

    private boolean isUnheld(StepMap.Step step) {
        synchronized (board) {
            return board.there(step.to).stream().allMatch(at -> at.slips);
        }
    }

    private static boolean isUnder(StepMap.Step other, StepMap.Step step) {
        return other.to.hangs() && !other.beside && !other.swims && other.doors.isEmpty() && other.to.x == step.to.x && other.to.z == step.to.z && other.to.height < step.to.height && other.to.height >= step.to.height - UNDER;
    }

    private StepArrival grabbed(StepArrival via, StepMap.Step rung, StepClock clock) {
        FastWorld[] worlds = board.worlds(via).from(via.tick);
        StepArrival[] out = {null};
        BooleanSupplier ends = () -> out[0] != null || clock.over() || board.task.over();
        HopSearch search = new HopSearch(board.scenes, true, worlds, via.player.copy(), board.back.goal(rung.to).inside(GRABBED), ends, (keys, yaws, end) -> held(via, rung, worlds, keys, yaws, out));
        search.within(MOST_RUNG_TICKS);
        search.run(ends);
        return out[0];
    }

    private StepArrival chained(StepArrival via, StepMap.Step rung, StepClock clock) {
        FastWorld[] worlds = board.worlds(via).from(via.tick);
        StepArrival[] out = {null};
        BooleanSupplier ends = () -> out[0] != null || clock.over() || board.task.over();
        HopChain.lands(board.scenes, worlds[0], via.player.copy(), Arrays.asList(board.back.goal(via.node), board.back.goal(rung.to).inside(CHAINED)), ends, (keys, yaws, end) -> held(via, rung, worlds, keys, yaws, out), HopChain.ROUNDS);
        return out[0];
    }

    private boolean held(StepArrival via, StepMap.Step rung, FastWorld[] worlds, int[] keys, float[] yaws, StepArrival[] out) {
        StepArrival landing = new StepArrival(via, rung.to, ModelReplay.states(worlds, 0, via.player.copy(), keys, yaws)[keys.length], keys, yaws);
        landing.asks(via, rung);
        out[0] = board.worlds(landing).holds(landing.player, landing.tick) ? landing : null;
        return out[0] != null;
    }

    private StepArrival climbs(StepArrival via, StepMap.Step step) {
        if (!via.node.stands() || !StepLeaps.asks(step) || step.to.height - via.node.height > board.map.apex) {
            return null;
        }
        List<StepMap.Step> stairs;
        synchronized (board) {
            stairs = board.steps.into(via.node).stream().filter(stair -> StepLeaps.stair(stair, step)).collect(Collectors.toList());
        }
        for (int i = 0; i < CLIMBS; i++) {
            for (StepMap.Step stair : stairs) {
                for (StepArrival from : StepBack.starts(board, board.map.start, stair.from, via)) {
                    synchronized (board) {
                        if (!before.add(Arrays.<Object>asList(System.identityHashCode(from), board.slot(step), CLIMB, i, via.guessed))) {
                            continue;
                        }
                    }
                    List<StepArrival> out = board.leaps.climbs(from, stair, step, CLIMB_NANOS);
                    return out.isEmpty() ? null : out.get(0);
                }
            }
        }
        return null;
    }

    private boolean backs(StepArrival via, StepMap.Step step, int level) {
        StepArrival climbed = climbs(via, step);
        if (climbed != null) {
            told(via, step, Math.max(1, climbed.tick - via.tick), 0, level);
            return takes(climbed.before, step, climbed);
        }
        StepBack.Answer got = answers(via, step, BACK_NANOS);
        if (got == null) {
            return false;
        }
        StepArrival landing = got.landings.get(got.landings.size() - 1);
        told(via, step, Math.max(1, landing.tick - via.tick), 0, level);
        got.landings.subList(0, got.landings.size() - 1).forEach(board::takes);
        return takes(landing.before, step, landing);
    }

    boolean backs(StepArrival via, StepMap.Step step, long nanos, List<StepArrival> landings) {
        StepArrival climbed = climbs(via, step);
        if (climbed != null) {
            climbed.asks(climbed.before, step);
            landings.add(climbed);
            return true;
        }
        StepBack.Answer got = answers(via, step, nanos);
        if (got != null) {
            landings.add(got.landings.get(got.landings.size() - 1));
        }
        return got != null;
    }

    private StepBack.Answer answers(StepArrival via, StepMap.Step step, long nanos) {
        if (!StepBack.asks(via, step.to)) {
            return null;
        }
        StepBack.Answer got = board.back.follows(board, via, step, nanos);
        if (!got.lands()) {
            return null;
        }
        StepArrival landing = got.landings.get(got.landings.size() - 1);
        for (StepArrival leg : got.landings) {
            StepMap.Step into = leg == landing ? step : board.step(leg.before.node, leg.node);
            leg.asks(leg.before, into == null ? step : into);
            leg.further = leg != landing;
        }
        return got;
    }

    private StepTrial bouncesOnce(StepArrival via, StepMap.Step step, int level) {
        if (!via.node.slime || !StepGoals.reaches(step, via.player.motionY, board.map.pace)) {
            return null;
        }
        StepTrial trial = hops(via, step);
        trial.run(budget(step, level), most(via, via, step));
        return trial.lands() ? trial : null;
    }

    private boolean fallsShort(StepArrival via, StepMap.Step step, StepTrial trial, int lead) {
        return StepGoals.reaches(step, via.player.motionY, board.map.pace) && (!trial.lands() || StepGoals.bouncesTwice(step, via.player.motionY, trial.ticks() - lead));
    }

    private boolean together(StepArrival via, StepMap.Step step) {
        StepArrival from = via;
        for (int i = 0; i < TOGETHER && StepBounces.springs(from.node); i++) {
            synchronized (board) {
                from = placeBefore(from);
                if (from == null || most(from, via, step) > LONGEST || !before.add(Arrays.<Object>asList(System.identityHashCode(from), board.slot(step), via.tick - from.tick))) {
                    return false;
                }
            }
            StepTrial trial = new StepTrial(board, from, step, wanted(step));
            trial.run(budget(step, 1), most(from, via, step));
            if (trial.lands()) {
                trial.landings.forEach(landing -> landing.further = true);
                takes(via, trial);
                trial.landings.forEach(board::goesOn);
                return true;
            }
        }
        return false;
    }

    private static int most(StepArrival from, StepArrival via, StepMap.Step step) {
        return via.tick - from.tick + StepGoals.flies(step, via.player.motionY) + StepGoals.LANDING;
    }

    private static boolean falls(StepArrival via, StepMap.Step step, int possible) {
        int flies = via.node.slime ? step.flies(via.player.motionY) : 0;
        return flies > 0 && possible > flies;
    }

    private StepTrial hops(StepArrival from, StepMap.Step step) {
        return hops(from, step, goal(step), Double.NEGATIVE_INFINITY);
    }

    private StepTrial hops(StepArrival from, StepMap.Step step, RouteGoal goal, double rising) {
        if (step.to.dips()) {
            HopGoal dip = StepTrial.dip(goal, step.to);
            return new StepTrial(board, from, step, dip.inside(DEEPER), dip);
        }
        return step.to.swims() ? boost(from, step, onward(step, from.tick)) : new StepTrial(board, from, step, step.to.stands() ? StepTrial.on(goal, step.to).rising(rising) : StepTrial.holding(step.to));
    }

    private HopGoal wanted(StepMap.Step step) {
        return step.to.hangs() ? StepTrial.holding(step.to) : StepTrial.on(goal(step), step.to);
    }

    private StepTrial boost(StepArrival from, StepMap.Step step, int side) {
        HopGoal goal = StepTrial.boost(step.to);
        double least = StepFlight.kicks(step.to, board.after(step.to, from.tick + step.ticks));
        HopGoal out = goal.leaving(side);
        return least > step.to.height + 1.0 - MovementRules.HEIGHT ? new StepTrial(board, from, step, out.above(least, PACE), out.above(least, 0.0)) : new StepTrial(board, from, step, out, goal);
    }

    private int onward(StepMap.Step step, int tick) {
        StepLand.Node next = board.after(step.to, tick + step.ticks);
        double[] way = next == null ? new double[2] : new double[]{next.x - step.to.x, next.z - step.to.z};
        return Arrays.stream(step.to.sides).boxed().max(Comparator.comparingDouble(side -> way[side / 2] * (side % 2 == 0 ? -1.0 : 1.0))).get();
    }

    int tries(StepArrival from, StepMap.Step step, RouteGoal goal, int most, long nanos, double springs, List<StepArrival> landings) {
        StepTrial trial = hops(from, step, goal, board.ends(step) ? Double.NEGATIVE_INFINITY : springs);
        trial.run(nanos, most);
        trial.landings.forEach(arrival -> arrival.asks(from, step));
        landings.addAll(trial.landings);
        return trial.proven();
    }

    boolean crosses(StepArrival via, StepMap.Step step, int level) {
        if (level == 0 || level >= MOST_LEVELS || !step.doors.isEmpty() || !StepBounces.springs(via.node) || via.before == null) {
            return false;
        }
        List<StepArrival> landings = new ArrayList<StepArrival>();
        int next = level + 1;
        try {
            bounces(via, step, budget(step, QUICK), (level - 1) % StepGoals.MOST_PARTS, landings);
            for (StepArrival landing : landings) {
                if (landing.before != via && landing.before != via.before) {
                    landing.before.asks(via.before, board.step(via.before.node, via.node));
                    landing.before.further = true;
                    board.takes(landing.before);
                }
                told(via, step, landing.keys.length, 0, level);
                takes(landing.before, step, landing);
                next = StepBoard.FIRST_PART;
            }
        } finally {
            synchronized (board) {
                via.notes().busy.remove(board.slot(step));
                via.notes().levels.put(board.slot(step), next);
                board.notifyAll();
            }
            board.steps.respread();
        }
        return true;
    }

    private void between(StepArrival via, StepArrival landing) {
        Deque<StepArrival> between = new ArrayDeque<StepArrival>();
        for (StepArrival leg = landing.before; leg != null && leg.before != null && !isBefore(leg, via); leg = leg.before) {
            between.push(leg);
        }
        between.forEach(board::takes);
    }

    private static boolean isBefore(StepArrival at, StepArrival via) {
        for (StepArrival before = via; before != null; before = before.before) {
            if (before == at) {
                return true;
            }
        }
        return false;
    }

    double bouncesQuick(StepArrival landed, StepMap.Step step, StepMap.Step onward, double springs, int most, long nanos, List<StepArrival> landings) {
        Deque<StepMap.Step> steps = new ArrayDeque<StepMap.Step>();
        steps.push(step);
        double closest = Double.MAX_VALUE;
        for (StepArrival at = landed; steps.size() < most && at.before != null && StepLeaps.asks(steps.peek()); at = at.before) {
            StepMap.Step kick = at.node.dips() && steps.size() > 1 && steps.peek().to.dip == at.node ? board.step(at.before.node, steps.peek().to) : null;
            StepMap.Step into = kick != null ? kick : board.step(at.before.node, at.node);
            if (into == null || !StepLeaps.asks(into)) {
                break;
            }
            if (kick != null) {
                steps.pop();
            }
            steps.push(into);
            List<StepArrival> quick = board.leaps.together(at.before, new ArrayList<StepMap.Step>(steps), onward, springs, step.from.boosts() ? Math.max(nanos, Math.min(RUN_UP_NANOS, nanos << 2 * (steps.size() - 2))) : nanos);
            closest = Math.min(closest, board.leaps.closest());
            if (!quick.isEmpty()) {
                StepArrival landing = quick.get(0);
                Iterator<StepMap.Step> back = steps.descendingIterator();
                for (StepArrival leg = landing; leg != at.before; leg = leg.before) {
                    leg.asks(leg.before, back.next());
                    leg.further = leg != landing;
                }
                landings.add(landing);
                return 0.0;
            }
        }
        return closest;
    }

    boolean bounces(StepArrival landed, StepMap.Step step, long nanos, int part, List<StepArrival> landings) {
        StepMap.Step into = landed.before == null ? null : board.step(landed.before.node, landed.node);
        if (into == null) {
            return false;
        }
        double rising = SPRINGS * into.bounce;
        HopCarry carry = StepGoals.carry(step, StepTrial.pad(goal(step), step.to), Collections.singletonList(landed.player), board.map.pace, part);
        if (carry != null) {
            StepTrial trial = new StepTrial(board, landed.before, into, StepTrial.on(goal(into), into.to).rising(rising).carrying(carry));
            trial.run(nanos / CARRIES, Integer.MAX_VALUE);
            StepClock until = StepClock.after(nanos);
            for (int i = 0; i < trial.landings.size() && landings.isEmpty() && !until.over(); i++) {
                tries(trial.landings.get(i), step, goal(step), Integer.MAX_VALUE, nanos / CARRIES, Double.NEGATIVE_INFINITY, landings);
            }
        }
        return !landings.isEmpty() || together(landed, step, nanos / CARRIES, landings);
    }

    boolean faster(StepArrival landed, StepMap.Step step, long nanos, List<StepArrival> landings) {
        StepMap.Step into = landed.before == null ? null : board.step(landed.before.node, landed.node);
        if (into == null || !StepGoals.tooSlow(step, landed.player, board.map.pace)) {
            return false;
        }
        StepTrial trial = null;
        List<Object> place = null;
        for (int part = 0; part < StepGoals.MOST_PARTS && trial == null; part++) {
            place = Arrays.<Object>asList(System.identityHashCode(landed.before), board.slot(into), board.slot(step), part);
            boolean begun;
            synchronized (board) {
                SoftReference<StepTrial> rested = rests.remove(place);
                trial = rested == null ? null : rested.get();
                begun = !before.add(place);
            }
            HopCarry carry = trial != null || begun ? null : StepGoals.carry(step, StepTrial.pad(goal(step), step.to), Collections.singletonList(landed.player), board.map.pace, part);
            trial = carry == null ? trial : new StepTrial(board, landed.before, into, StepTrial.on(goal(into), into.to).rising(SPRINGS * into.bounce).carrying(carry));
        }
        if (trial == null) {
            return false;
        }
        trial.run(Math.max(nanos, FASTER_NANOS), Integer.MAX_VALUE);
        StepClock until = StepClock.after(nanos);
        for (int i = 0; i < trial.landings.size() && landings.isEmpty() && !until.over(); i++) {
            tries(trial.landings.get(i), step, goal(step), Integer.MAX_VALUE, nanos / CARRIES, Double.NEGATIVE_INFINITY, landings);
        }
        trial.landings.clear();
        if (landings.isEmpty() && trial.paused()) {
            rests(place, trial);
        }
        return true;
    }

    boolean together(StepArrival landed, StepMap.Step step, long nanos, List<StepArrival> landings) {
        if (landed.before == null || !step.to.stands() && !step.to.hangs()) {
            return false;
        }
        StepTrial trial = new StepTrial(board, landed.before, step, wanted(step));
        trial.run(nanos, LONGEST);
        landings.addAll(trial.landings);
        return true;
    }

    private void takes(StepArrival via, StepTrial trial) {
        if (trial.lands()) {
            synchronized (board) {
                took.merge(trial.step.to.group, trial.worked(), Math::min);
            }
        }
        for (StepArrival arrival : trial.landings) {
            takes(via, trial.step, arrival);
            if (trial.step.to.hangs()) {
                clings.search(arrival);
            }
        }
    }

    RouteGoal goal(StepMap.Step step) {
        return !step.to.stands() && !step.to.dips() ? null : board.ends(step) ? board.task.goal : board.ground.goal(step.to);
    }

    private int part(StepArrival via, StepMap.Step step, int level) {
        int part = level - StepBoard.FIRST_PART - (step.bounce > 0.0 ? 1 : 0);
        if (part < 0 && via.node.slime) {
            return leadsOn(via, step) ? part(via, step, level + 1) : level + 1;
        }
        List<FastPlayer> landed = board.landed(via, step);
        RouteGoal goal = part < 0 ? goal(step) : step.to.stands() || step.to.dips() ? StepGoals.further(step.to, board.after(step.to, via.tick + step.ticks), landed, part) : null;
        double strongest = part < 0 ? step.bounce : step.to.slime ? landed.stream().mapToDouble(p -> p.motionY).max().orElse(Double.NEGATIVE_INFINITY) : Double.NEGATIVE_INFINITY;
        StepMap.Step missed = via.missed(step.to);
        if (part >= 0 && leadsOn(via, step)) {
            boolean aims = via.notes().aimed.getOrDefault(board.slot(missed), 0) < StepAims.MOST;
            if (aims && (!via.node.slime || via.notes().aimed.containsKey(board.slot(missed)))) {
                aims(via, step, missed, strongest - StepWindows.SOFTER);
                return level;
            }
            HopCarry carry = null;
            for (; carry == null && part < StepGoals.MOST_PARTS; part++) {
                carry = StepGoals.carry(missed, StepTrial.pad(goal(missed), missed.to), landed, board.map.pace, part);
            }
            if (carry != null) {
                StepTrial trial = new StepTrial(board, via, step, StepTrial.on(goal(step), step.to).rising(strongest - StepWindows.SOFTER).carrying(carry));
                further(via, trial, budget(step, QUICK) / CARRIES, false);
                if (trial.lands() || board.task.over()) {
                    return StepBoard.FIRST_PART + 1 + part;
                }
            }
            board.needsParts(via, step);
            if (aims && via.missed(step.to) == missed) {
                aims(via, step, missed, strongest - StepWindows.SOFTER);
                return level;
            }
            return via.missed(step.to) == missed ? StepBoard.DONE : StepBoard.FIRST_PART + 1;
        }
        StepTrial trial = step.to.swims() ? boost(via, step, step.to.sides[part]) : hops(via, step, goal, strongest - StepWindows.SOFTER);
        further(via, trial, budget(step, part < 0 ? QUICK : 1), false);
        RouteGoal back = part >= 0 && part < RUN_UPS && step.to.stands() ? StepGoals.runUp(step.to, board.after(step.to, via.tick + step.ticks), board.landed(via, step)) : null;
        if (back != null) {
            further(via, hops(via, step, back, strongest - StepWindows.SOFTER), budget(step, 1), true);
        }
        return step.to.hangs() ? StepBoard.DONE : level + 1;
    }

    private static boolean leadsOn(StepArrival via, StepMap.Step step) {
        StepArrival.Missed missed = via.notes().missed.get(step.to);
        return step.to.slime && missed != null && missed.reaches;
    }

    private void aims(StepArrival via, StepMap.Step step, StepMap.Step missed, double rising) {
        double[] box = StepAims.box(board, missed, wanted(missed), board.landings(via, step));
        via.notes().aimed.merge(board.slot(missed), box == null ? StepAims.MOST : 1, Integer::sum);
        if (box == null) {
            return;
        }
        List<Object> place = Arrays.<Object>asList(System.identityHashCode(via), board.slot(step), box[0], box[1], box[2], box[3]);
        StepTrial trial;
        synchronized (board) {
            SoftReference<StepTrial> rested = rests.remove(place);
            trial = rested == null ? null : rested.get();
        }
        trial = trial == null ? new StepTrial(board, via, step, HopGoal.stand(box[0], box[1], box[2], box[3], step.to.height).rising(rising)) : trial;
        further(via, trial, budget(step, AIMED), false);
        if (trial.paused()) {
            rests(place, trial);
        }
    }

    private void further(StepArrival via, StepTrial trial, long nanos, boolean runsUp) {
        trial.run(nanos, Integer.MAX_VALUE);
        trial.landings.forEach(landing -> {
            landing.further = true;
            landing.runsUp = runsUp;
        });
        takes(via, trial);
        trial.landings.forEach(board::triesAgain);
        trial.landings.clear();
    }

    private void rests(List<Object> place, StepTrial trial) {
        int most = board.room.rests();
        synchronized (board) {
            rests.put(place, new SoftReference<StepTrial>(trial));
            for (Iterator<SoftReference<StepTrial>> oldest = rests.values().iterator(); rests.size() > most; ) {
                oldest.next();
                oldest.remove();
            }
        }
    }

    private StepArrival back(StepArrival via, StepMap.Step step, int level) {
        int back = LEVELS[level].back;
        if (back == 0) {
            return via;
        }
        synchronized (board) {
            StepArrival from = placeBefore(via);
            for (int i = 1; i < back && from != null; i++) {
                StepArrival earlier = placeBefore(from);
                from = earlier != null && via.tick - earlier.tick + step.cost() <= LONGEST ? earlier : from;
            }
            boolean fits = from != null && (from.node != board.map.start || from.before == null) && via.tick - from.tick + step.cost() <= LONGEST && from.node != step.to;
            return fits && before.add(Arrays.<Object>asList(System.identityHashCode(from), board.slot(step), level, board.renewed())) ? from : null;
        }
    }

    private static StepArrival placeBefore(StepArrival at) {
        StepArrival out = at.before;
        while (out != null && out.before != null && out.node.part == at.node.part) {
            out = out.before;
        }
        return out;
    }

    private long budget(StepMap.Step step, int level) {
        synchronized (board) {
            return Math.max(LEVELS[level].nanos << board.renewed(), took.getOrDefault(step.to.group, 0L) * 3L / 2L);
        }
    }

    private void told(StepArrival via, StepMap.Step step, int ticks, int possible, int level) {
        synchronized (board) {
            if (via.node.slime && StepGoals.flies(step, via.player.motionY) > 0) {
                step.bounces(ticks > 0 && !StepGoals.bouncesTwice(step, via.player.motionY, ticks));
            }
            if (ticks > 0) {
                step.lands(ticks);
            } else {
                step.misses(possible, level, via.player.motionY);
                if (board.scout != null) {
                    board.scout.misses(via, step);
                }
            }
        }
    }

    private boolean takes(StepArrival via, StepMap.Step step, StepArrival arrival) {
        arrival.asks(via, step);
        return board.takes(arrival);
    }
}
