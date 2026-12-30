package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class StepPresses {

    static final int SLOT = -10;
    static final int ROUNDS = 6;
    private static final int MOST = 90;
    private static final long FIRST_NANOS = 1_000_000_000L;
    private static final long LONGER_NANOS = 3_000_000_000L;
    private static final int QUICK = 2;
    private static final int PATIENT = 4;
    static final int MOST_PAST = 2;
    private static final long PAST_NANOS = 600_000_000L;
    private static final int MOST_LONGER = 3;
    private static final int RUNS = 3;
    private static final int RUN_PATIENCE = 20;
    private static final int CLIMBS = 4;
    private static final int FLIGHTS = 600_000;
    private static final long CLIMB_NANOS = 300_000_000L;
    private static final int MOST_CLOSE = 3;
    private static final double CLOSE = 0.3;
    private static final long MORE_NANOS = 8_000_000_000L;
    private static final int RUN_TICKS = 24;

    private final Map<Long, Integer> runs = new ConcurrentHashMap<Long, Integer>();
    private final Map<Long, Integer> close;
    private final Set<Long> through = ConcurrentHashMap.newKeySet();
    private final StepBoard board;
    private final StepPresser presser;
    private final RoutePresser.Found found;
    private final float pitch;
    private final boolean goesOn;

    StepPresses(StepBoard board, StepPresser presser, float pitch, boolean goesOn, RoutePresser.Found found) {
        this(board, presser, pitch, goesOn, found, new ConcurrentHashMap<Long, Integer>());
    }

    private StepPresses(StepBoard board, StepPresser presser, float pitch, boolean goesOn, RoutePresser.Found found, Map<Long, Integer> close) {
        this.board = board;
        this.presser = presser;
        this.pitch = pitch;
        this.goesOn = goesOn;
        this.found = found;
        this.close = close;
    }

    StepPresses on(StepBoard board, RoutePresser.Found found) {
        return new StepPresses(board, presser, pitch, goesOn, found, close);
    }

    boolean onlyMissesTheClick(StepMap.Step step) {
        return through.contains(StepRoad.key(step));
    }

    int rounds(StepArrival via, StepMap.Step step) {
        return board.map.doors.asks(step.from, step.to, step.doors, board.worlds(via).at(via.tick)).size();
    }

    StepArrival lands(StepSearch steps, StepArrival via, StepArrival running, StepMap.Step step, int level) {
        return lands(steps, via, running, step, level, level, Long.MAX_VALUE);
    }

    StepArrival lands(StepSearch steps, StepArrival via, StepArrival running, StepMap.Step step, int level, int longer, long most) {
        StepWorlds worlds = board.worlds(via);
        List<List<List<PressedBlocks>>> asks = board.map.doors.asks(step.from, step.to, step.doors, worlds.at(via.tick));
        if (level >= Math.max(QUICK, asks.size())) {
            return null;
        }
        List<List<PressedBlocks>> doors = asks.get(level % asks.size());
        StepArrival at = via;
        StepPresser.Guide guide = null;
        if (!doors.isEmpty()) {
            Opened opened = new Opened(via, doors);
            StepArrival through = opened.lands(steps, via, running, step, Math.min(MOST_LONGER, longer));
            StepArrival known = through == null ? null : opened.real(through.before);
            if (known != null) {
                at = known;
                guide = new StepPresser.Guide(through.keys, through.yaws);
            }
        }
        boolean first = level < asks.size();
        return pressed(at, step, doors, guide, first ? 1 : PATIENT, Math.min(most, first ? FIRST_NANOS : LONGER_NANOS));
    }

    StepArrival runsUp(StepArrival via, StepMap.Step step) {
        List<StepDoors.Door> doors = board.map.doors.runUps(step.from, board.worlds(via).at(via.tick));
        int turn = doors.isEmpty() ? 0 : runs.merge(StepRoad.key(step), 1, Integer::sum) - 1;
        return turn >= RUNS * doors.size() ? null : pressed(via, step, Collections.singletonList(doors.get(turn % doors.size()).switches), null, RUN_PATIENCE, LONGER_NANOS);
    }

    StepArrival landsOnward(StepArrival via, StepMap.Step step) {
        StepArrival from = via.before;
        List<List<PressedBlocks>> doors = doors(via);
        Opened opened = new Opened(from, doors);
        StepArrival start = opened.copies(from, 0);
        List<StepArrival> flown = board.back.chained(start, Collections.singletonList(via.node), step.to, board.back.goal(step.to), HopChain.ROUNDS, FIRST_NANOS);
        if (flown.isEmpty()) {
            return null;
        }
        StepArrival last = flown.get(flown.size() - 1);
        int ticks = last.tick - start.tick;
        int[] keys = new int[ticks];
        float[] yaws = new float[ticks];
        for (StepArrival leg = last; leg != start; leg = leg.before) {
            System.arraycopy(leg.keys, 0, keys, leg.before.tick - start.tick, leg.keys.length);
            System.arraycopy(leg.yaws, 0, yaws, leg.before.tick - start.tick, leg.yaws.length);
        }
        return pressed(from, step, doors, new StepPresser.Guide(keys, yaws), PATIENT, LONGER_NANOS);
    }

    StepArrival again(StepArrival from, StepMap.Step step, StepArrival leg) {
        return pressed(from, step, doors(leg), new StepPresser.Guide(leg.keys, leg.yaws), PATIENT, FIRST_NANOS);
    }

    private static List<List<PressedBlocks>> doors(StepArrival leg) {
        return leg.clicks.stream().map(click -> Collections.singletonList(click.blocks)).distinct().collect(Collectors.toList());
    }

    StepArrival landsOver(StepArrival from, StepMap.Step step, int round) {
        List<List<List<PressedBlocks>>> asks = board.map.doors.asks(step.from, step.to, step.doors, board.worlds(from).at(from.tick));
        return round >= asks.size() ? null : pressed(from, step, asks.get(round), null, PATIENT, LONGER_NANOS);
    }

    StepArrival landsPatient(StepArrival from, StepMap.Step step, long nanos) {
        List<List<List<PressedBlocks>>> asks = board.map.doors.asks(step.from, step.to, step.doors, board.worlds(from).at(from.tick));
        long until = StepClock.nanos() + nanos;
        for (int i = 0; i < asks.size(); i++) {
            long left = (until - StepClock.nanos()) / (asks.size() - i);
            StepArrival out = left <= 0L ? null : pressed(from, step, asks.get(i), null, PATIENT << MOST_LONGER, left);
            if (out != null) {
                return out;
            }
        }
        return null;
    }

    StepArrival landsPast(StepArrival from, StepArrival via, StepMap.Step step, int turn, int round) {
        long nanos = PAST_NANOS << 2 * round;
        List<List<PressedBlocks>> known = new ArrayList<List<PressedBlocks>>();
        for (StepArrival leg = via; leg != from; leg = leg.before) {
            leg.clicks.forEach(click -> known.add(0, Collections.singletonList(click.blocks)));
        }
        if (!known.isEmpty() && turn == 0) {
            return pressed(from, step, known, null, PATIENT << round, nanos);
        }
        double x = (step.from.x + step.to.x) / 2.0;
        double z = (step.from.z + step.to.z) / 2.0;
        List<List<PressedBlocks>> doors = Stream.concat(board.map.doors.between(step.from, step.to).stream(), board.map.doors.between(from.node, step.to).stream()).distinct()
                .filter(door -> door.switches.get(0).byHand() && known.stream().noneMatch(one -> door.switches.contains(one.get(0))))
                .sorted(Comparator.comparingDouble(door -> Far.of(door.at[0] + 0.5 - x, door.at[2] + 0.5 - z))).map(door -> door.switches).collect(Collectors.toList());
        int door = known.isEmpty() ? turn : turn - 1;
        return door >= Math.min(MOST_PAST, doors.size()) ? null : pressed(from, step, Collections.singletonList(doors.get(door)), null, PATIENT << round, nanos);
    }

    private StepArrival pressed(StepArrival from, StepMap.Step step, List<List<PressedBlocks>> doors, StepPresser.Guide guide, int patience, long nanos) {
        StepPresser.Leg leg;
        try (RouteTimes.Span span = RouteTimes.span("presses a button")) {
            boolean climbs = guide == null && !doors.isEmpty() && !step.to.swims() && !step.to.dips();
            double[] closest = {Double.POSITIVE_INFINITY};
            leg = climbs ? climbed(from, step, doors, patience, CLIMB_NANOS, closest) : null;
            long until = StepClock.nanos() + nanos;
            leg = leg != null ? leg : presser.press(from.player, board.worlds(from).from(from.tick), doors, goal(step), MOST, guide, patience, () -> board.task.over() || StepClock.nanos() > until);
            if (leg == null && closest[0] < CLOSE && close.merge(StepRoad.key(step), 1, Integer::sum) <= MOST_CLOSE) {
                leg = climbed(from, step, doors, patience, MORE_NANOS, closest);
            }
        }
        if (leg == StepPresser.Leg.ONLY_THROUGH) {
            through.add(StepRoad.key(step));
        }
        if (leg == null || leg == StepPresser.Leg.ONLY_THROUGH) {
            return null;
        }
        StepArrival out = new StepArrival(from, step.to, leg.player, leg.keys, leg.yaws);
        out.worlds = new StepWorlds(leg.worlds[0], leg.worlds, out.tick);
        out.clicks = leg.clicks.stream().map(click -> new StepPresser.Click(click.blocks, from.tick + click.tick)).collect(Collectors.toList());
        return out;
    }

    private StepPresser.Leg climbed(StepArrival from, StepMap.Step step, List<List<PressedBlocks>> doors, int patience, long nanos, double[] closest) {
        FastWorld[] worlds = board.worlds(from).from(from.tick);
        FastWorld open = presser.around(from.player, worlds, doors, MOST)[0];
        long until = StepClock.nanos() + nanos;
        for (int i = 0; i < CLIMBS; i++) {
            StepPresser.Guide[] flown = new StepPresser.Guide[1];
            StepClimb climb = new StepClimb(open, from.player, Collections.singletonList(step.to), Math.min(MOST, step.ticks + RUN_TICKS), StepRoad.key(step) + nanos + i);
            climb.climbs(FLIGHTS, () -> board.task.over() || StepClock.nanos() > until, (keys, yaws) -> (flown[0] = new StepPresser.Guide(keys, yaws)) != null);
            closest[0] = Math.min(closest[0], climb.closest());
            if (flown[0] == null) {
                StepRoad.says("CLICK climbs %s > %s past %s in vain, nearest %.2f, %.2f s", StepRoad.at(from.node), StepRoad.at(step.to), Arrays.toString(doors.get(0).get(0).button), climb.closest(), (StepClock.nanos() - until + nanos) / 1.0e9);
                return null;
            }
            long placing = StepClock.nanos() + FIRST_NANOS;
            StepPresser.Leg leg = presser.press(from.player, worlds, doors, goal(step), MOST, flown[0], patience, () -> board.task.over() || StepClock.nanos() > placing);
            boolean placed = leg != null && leg != StepPresser.Leg.ONLY_THROUGH;
            StepRoad.says("CLICK climbs %s > %s past %s, %d ticks, click %s, %.2f s", StepRoad.at(from.node), StepRoad.at(step.to), Arrays.toString(doors.get(0).get(0).button), flown[0].keys.length, placed ? "placed" : "not placed", (StepClock.nanos() - until + nanos) / 1.0e9);
            if (placed) {
                return leg;
            }
        }
        return null;
    }

    private final class Opened {
        private final StepWorlds worlds;
        private final Map<StepArrival, StepArrival> real = new IdentityHashMap<StepArrival, StepArrival>();

        private Opened(StepArrival via, List<List<PressedBlocks>> doors) {
            FastWorld[] open = presser.opened(via.player, board.worlds(via).from(via.tick), doors, MOST);
            this.worlds = new StepWorlds(open[0], open, via.tick);
        }

        private StepArrival lands(StepSearch steps, StepArrival via, StepArrival running, StepMap.Step step, int longer) {
            StepMap.Step open = step.opened();
            if (!StepLeaps.asks(open)) {
                return null;
            }
            List<StepArrival> out = board.leaps.solves(copies(via, 0), open, Double.NEGATIVE_INFINITY, StepScout.LEAP_NANOS << longer);
            if (out.isEmpty()) {
                steps.bouncesQuick(copies(running, StepLeap.MOST_LEGS), open, null, Double.NEGATIVE_INFINITY, StepLeap.MOST_LEGS, StepScout.PAIR_NANOS << longer, out);
            }
            return out.isEmpty() ? null : out.get(0);
        }

        private StepArrival copies(StepArrival at, int legs) {
            StepArrival out = at.before == null || legs == 0 ? StepArrival.guess(at.node, at.player, at.tick) : new StepArrival(copies(at.before, legs - 1), at.node, at.player, at.keys, at.yaws);
            out.worlds = worlds;
            real.put(out, at);
            return out;
        }

        private StepArrival real(StepArrival at) {
            StepArrival known = real.get(at);
            if (known != null || at.before == null) {
                return known;
            }
            StepArrival before = real(at.before);
            FastPlayer end = before == null ? null : board.worlds(before).plays(before, at.keys, at.yaws);
            boolean same = end != null && end.posX == at.player.posX && end.posY == at.player.posY && end.posZ == at.player.posZ && end.motionX == at.player.motionX && end.motionZ == at.player.motionZ;
            return same ? new StepArrival(before, at.node, end, at.keys, at.yaws) : null;
        }
    }

    private HopGoal goal(StepMap.Step step) {
        StepLand.Node to = step.to;
        RouteGoal goal = board.ends(step) ? board.task.goal : board.ground.goal(to);
        return to.hangs() ? StepTrial.holding(to) : to.swims() ? StepTrial.boost(to) : to.dips() ? StepTrial.dip(goal, to) : StepTrial.on(goal, to);
    }

    boolean takes(StepArrival last) {
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>();
        for (StepArrival at = last; at != null; at = at.before) {
            clicks.addAll(0, at.clicks);
        }
        clicks = Collections.unmodifiableList(clicks);
        RoutePresser.Pressed route = presser.joined(board.task.origin(), board.worlds.from(0), last.allKeys(), last.allYaws(), clicks, pitch, goesOn);
        boolean taken = route != null && found.take(route);
        if (!taken && RouteWhy.on()) {
            RouteWhy.says("CLICKS of a way with %d ticks are refused, %d clicks, joined %b%s", last.tick, clicks.size(), route != null, route == null ? "" : parted(route, last, clicks));
        }
        return taken;
    }

    private String parted(RoutePresser.Pressed route, StepArrival last, List<StepPresser.Click> clicks) {
        FastPlayer from = board.task.origin();
        int[] keys = last.allKeys();
        float[] yaws = last.allYaws();
        FastWorld[] before = new FastWorld[keys.length + 1];
        Arrays.setAll(before, last.worlds::at);
        FastPlayer[] planned = ModelReplay.states(before, 0, from, keys, yaws);
        FastWorld[] plain = new FastWorld[route.keys.length + 1];
        Arrays.fill(plain, board.worlds.from(0)[0]);
        FastPlayer[] played = ModelReplay.states(route.worlds.on(plain, 0), 0, from, route.keys, route.yaws);
        StringBuilder out = new StringBuilder(", clicks at");
        for (int i = 0; i < clicks.size(); i++) out.append(' ').append(clicks.get(i).tick).append(' ').append(Arrays.toString(clicks.get(i).blocks.button)).append(' ').append(route.pitches[route.clicks[i]]);
        for (int t = 0; t < Math.min(planned.length, played.length); t++) {
            if (Math.abs(planned[t].posX - played[t].posX) + Math.abs(planned[t].posY - played[t].posY) + Math.abs(planned[t].posZ - played[t].posZ) > 1.0e-6) {
                return out.append(String.format(", parts at tick %d, planned %s %s %s, played %s %s %s", t, planned[t].posX, planned[t].posY, planned[t].posZ, played[t].posX, played[t].posY, played[t].posZ)).toString();
            }
        }
        return out.append(", same to the end").toString();
    }
}
