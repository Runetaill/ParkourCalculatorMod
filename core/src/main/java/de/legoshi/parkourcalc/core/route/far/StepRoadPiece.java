package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class StepRoadPiece {

    static final int LATER = 420;
    private static final long PATIENCE = 250_000_000L;
    private static final long FLIGHT = 600_000_000L;
    private static final long LOOKS = 250_000_000L;
    private static final int LEARNS = 4;
    private static final long LONGEST = 4_000_000_000L;
    private static final long SEARCHING = 600_000_000L;
    private static final long WHOLE_LONGER = 6_000_000_000L;
    private static final long WHOLE_SEARCH = 4_000_000_000L;
    private static final long CLICKING = 12_000_000_000L;
    private static final long RUNNING_UP = 3_000_000_000L;
    private static final long CHAINS = 12_000_000_000L;
    private static final long MOST_CHAIN = 6_000_000_000L;
    private static final long FIRST_CHAIN = 700_000_000L;
    private static final long FIRST_WET_CHAIN = 2_800_000_000L;
    private static final long RUN_BEFORE = 1_000_000_000L;
    private static final long RUN_BEFORE_WATER = 2_000_000_000L;
    private static final long TRIED = 50_000_000L;
    private static final int MOST_WIDER = 3;
    private static final int MOST_DOUBLED = 4;
    private static final int WIDEST = 5;
    private static final int RUNS = 900;
    private static final int MARGIN = 24;
    private static final int WIDER = 12;
    private static final int ABOVE = 16;
    private static final double BETTER = 3.0;
    private static final double APART = 5.0;
    private static final BlockKind WALL = BlockKind.of("minecraft:stone", 1, 0.6F, new double[]{0.0, 0.0, 0.0, 1.0, 1.0, 1.0});

    private final StepRoad road;
    private final StepRoad.Job job;
    private final StepRoad.Start start;
    final long patience;
    private final long flight;
    private StepFlyer flyer;
    private final Map<Long, double[]> told = new HashMap<Long, double[]>();
    private final Set<StepArrival> seen = new HashSet<StepArrival>();
    final Set<Integer> reached = new HashSet<Integer>();
    final double least;
    final Set<Integer> known;
    final StepRoad.Place best;
    private double nearest;
    private final long began = System.nanoTime();
    private StepClock rest;
    private StepClock whole;
    private long flying;
    private long looked;
    private int looks;
    private int priced;
    long flown;
    private StepBoard board;
    private int[] parts;
    private volatile boolean ends;
    private volatile boolean passed;
    private boolean vain;
    StepArrival end;

    StepRoadPiece(StepRoad road, StepRoad.Job job, StepRoad.Start start) {
        this.road = road;
        this.job = job;
        this.start = start;
        this.least = road.least(start);
        this.known = road.places(start);
        this.best = road.best(start);
        this.nearest = job.from.left;
        long least = job.runsUp ? RUNNING_UP : PATIENCE;
        this.patience = (long) Math.min(job.clicks ? CLICKING : job.runsUp ? RUNNING_UP : SEARCHING, job.refused ? least : least * Math.max(1 << Math.min(MOST_DOUBLED, job.from.fails), 1.0 + 0.5 * start.isle.misses()));
        this.flight = job.clicks ? LONGEST : Math.min(LONGEST, FLIGHT << Math.min(MOST_DOUBLED, job.from.fails));
    }

    void run() {
        RouteGoal goal = job.to.aim ? road.task.goal : StepGoals.on(job.to);
        FastWorld world = around();
        FastWorld[] worlds = start.running.isEmpty() ? null : new StepWorlds(world, null, 0).clicked(0, RUNS, start.running).from(0);
        RouteEngine.Task task = new RouteEngine.Task(worlds == null ? world : worlds[0], worlds, start.player, goal, 1, () -> 0, this::over, road.task::made).with(() -> 1);
        rest = StepClock.after(2 * LONGEST);
        StepLand map = map(goal);
        if (map == null || over()) {
            return;
        }
        rest = StepClock.after(flight);
        flying = System.nanoTime();
        parts = map.nodes.stream().mapToInt(node -> node.part).toArray();
        StepBoard next = new StepBoard(task, (keys, yaws) -> ends = true, map, null, StepSearch.MOST_LEVELS, 1);
        if (road.first.presses != null) {
            next.presses = road.first.presses.on(next, route -> ends = true);
        }
        if (worlds == null) {
            next.direct.shares(road.first.direct);
            next.back.shares(road.first.back);
            next.proof.shares(road.first.proof);
            next.weigh.shares(road.first.weigh);
        }
        knows(next);
        if (road.deepens(next.map.nodes, next.steps)) {
            next.deepens();
        }
        board = next;
        StepLand.Node rung = start.moves && start.node.hangs() ? new StepGround(map, true).under(start.player, task.world) : null;
        if (rung != null && rung.hangs()) {
            next.takes(new StepArrival(next.start, rung, start.player.copy(), new int[0], new float[0]));
        }
        flyer = new StepFlyer(next, this::over);
        boolean chained = true;
        if (!job.chain.isEmpty()) {
            StepLand.Node takeoff = job.chain.get(job.chain.size() - 2);
            boolean wet = takeoff.swims() || takeoff.dips() || takeoff.slime;
            long most = MOST_CHAIN;
            long asked = job.clicks ? Math.min(CHAINS, FIRST_WET_CHAIN << 2 * job.chained) : Math.min(most, (wet ? FIRST_WET_CHAIN : FIRST_CHAIN) << job.chained);
            boolean water = takeoff.swims() || takeoff.dips();
            if (!job.clicks && worlds == null && !start.node.swims() && !start.node.dips()) {
                rest = StepClock.after(water ? RUN_BEFORE_WATER << Math.min(1, job.chained) : RUN_BEFORE);
                flying = System.nanoTime();
                flyer.throwing(!job.to.aim);
                flyer.flies();
                harvests();
            }
            rest = StepClock.after(job.clicks ? StepFlyer.MOST_BESIDE * asked : Math.min(most, StepFlyer.MOST_BESIDE * asked));
            chained = ends || (job.clicks ? flyer.presses(job.chain, asked) : flyer.chains(job.chain, asked));
            if (!chained && job.clicks) {
                return;
            }
            rest = StepClock.after(flight);
            flying = System.nanoTime();
        }
        whole = StepClock.after(WHOLE_LONGER);
        if (worlds == null) {
            flyer.throwing(!job.to.aim);
        }
        if (job.chain.isEmpty() && job.line.size() > 1) {
            flyer.runsUp(job.line.get(1));
        }
        if (chained) {
            flyer.flies();
        }
        if (flyer.thrown > 0) {
            StepRoad.says("ROAD throws %d times from %s to %s, %d jumps land, %.2f s of %.2f", flyer.thrown, StepRoad.at(start.node), StepRoad.at(job.to), flyer.landedThrown, flyer.throwing / 1.0e9, (System.nanoTime() - flying) / 1.0e9);
        }
        flown = System.nanoTime() - flying;
        rest = StepClock.after(chained ? patience : Math.min(patience, PATIENCE));
        whole = StepClock.after(job.clicks || job.runsUp ? WHOLE_LONGER : WHOLE_SEARCH);
        flying = 0L;
        harvests();
        if (!over()) {
            road.stands(job, this);
        }
        RouteSteps.runs(next, this::over);
        vain = !ends && !road.over() && !rest.over() && !whole.over();
        harvests();
        StepArrival last = next.last() == null ? null : whole(next.last(), job.to);
        end = last == null ? null : really(last, next.last());
        end = end == null ? null : road.plays(start, end);
        if (end != null && !job.to.aim) {
            lands(end);
        }
        learns();
        road.misses(misses());
    }

    private Map<Long, int[]> misses() {
        Map<Long, int[]> out = new HashMap<Long, int[]>();
        for (StepLand.Node to : board.map.nodes) {
            for (StepMap.Step step : to.id < parts.length ? board.steps.into(to) : new ArrayList<StepMap.Step>()) {
                int[] missed = step.beside || step.landed() || !step.doors.isEmpty() || step.from.part == to.part ? new int[0] : step.missed();
                if (missed.length > 0) {
                    out.merge(StepRoad.key(step), missed, StepRoad::adds);
                }
            }
        }
        return out;
    }

    private boolean over() {
        if (ends || road.over()) {
            return true;
        }
        long now = System.nanoTime();
        if (board != null && now - looked > LOOKS) {
            looked = now;
            if (++looks % LEARNS == 0) {
                learns();
            }
            harvests();
            passed |= road.passes(job);
            ends |= passed;
        }
        return rest.over() || whole != null && whole.over() || board != null && board.isIdle();
    }

    private void harvests() {
        if (priced != road.priced()) {
            knows(board);
        }
        for (StepArrival at : board.arrivals()) {
            if (at.before == null || at.tick == 0 || at.guessed || at.slips || !seen.add(at)) {
                continue;
            }
            StepLand.Node node = road.ground.under(at.player, board.worlds(at).at(at.tick));
            if (node != null) {
                StepArrival real = really(whole(at, node), at);
                if (real != null) {
                    lands(real);
                }
            }
        }
    }

    private StepArrival whole(StepArrival at, StepLand.Node node) {
        return whole(start, at, node);
    }

    static StepArrival whole(StepRoad.Start start, StepArrival at, StepLand.Node node) {
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>();
        for (StepArrival one = at; one != null; one = one.before) {
            clicks.addAll(0, one.clicks);
        }
        StepArrival out = new StepArrival(new StepArrival(start.node, start.player), node, at.player.copy(), at.allKeys(), at.allYaws());
        out.clicks = clicks;
        return out;
    }

    private StepArrival really(StepArrival whole, StepArrival last) {
        StepWorlds worlds = board.worlds.clicked(0, whole.tick + 1, whole.clicks);
        FastPlayer real = worlds.plays(whole.before == null ? whole : whole.before, whole.keys, whole.yaws);
        if (real.exactly().equals(whole.player.exactly())) {
            return whole;
        }
        boolean near = StepRoad.near(real, whole.player, StepRoad.SAME);
        if (RouteWhy.on()) {
            tells(worlds, last, near);
        }
        if (!near) {
            return null;
        }
        StepArrival out = new StepArrival(whole.before, whole.node, real, whole.keys, whole.yaws);
        out.clicks = whole.clicks;
        return out;
    }

    private static void tells(StepWorlds worlds, StepArrival last, boolean near) {
        for (StepArrival at = last; at.before != null; at = at.before) {
            FastPlayer real = worlds.plays(at.before, at.keys, at.yaws);
            if (!real.exactly().equals(at.player.exactly())) {
                RouteWhy.says("ROAD landing %s at tick %d not as it plays, near %b, %d keys, %d clicks, planned %s, real %s", StepRoad.at(at.node), at.tick, near, at.keys.length, at.clicks.size(), at.player.exactly(), real.exactly());
            }
        }
    }

    private void lands(StepArrival landed) {
        double left = road.worth(landed);
        StepArrival at = left >= StepMap.NEVER ? null : road.plays(start, landed);
        if (at == null) {
            return;
        }
        reached.add(at.node.part);
        road.lands(start, at);
        if (left < nearest - BETTER) {
            nearest = left;
            rest = StepClock.after(flying > 0L ? flight : patience);
        }
    }

    private void knows(StepBoard next) {
        priced = road.priced();
        Map<Long, Double> dear = road.prices();
        dear.remove(job.free);
        boolean any = false;
        for (StepLand.Node to : dear.isEmpty() ? new ArrayList<StepLand.Node>() : next.map.nodes) {
            for (StepMap.Step step : next.steps.into(to)) {
                Double price = step.beside ? null : dear.get(StepRoad.key(step));
                if (price != null) {
                    step.doubts(price, 0.0);
                    any = true;
                }
            }
        }
        if (any) {
            next.steps.respread();
        }
    }

    private void learns() {
        Map<Long, double[]> costs = new HashMap<Long, double[]>();
        Set<Long> lands = new HashSet<Long>();
        for (StepLand.Node to : board.map.nodes) {
            for (StepMap.Step step : to.id < parts.length ? board.steps.into(to) : new ArrayList<StepMap.Step>()) {
                if (step.beside || step.from.part == to.part) {
                    continue;
                }
                if (step.landed()) {
                    lands.add(StepRoad.key(step));
                } else if (step.spent() >= TRIED) {
                    double[] all = costs.computeIfAbsent(StepRoad.key(step), k -> new double[2]);
                    all[0] += step.spent();
                    all[1] += Math.max(0, step.failures() - 1);
                }
            }
        }
        costs.keySet().removeAll(lands);
        costs.forEach((key, all) -> {
            double[] before = told.put(key, all.clone());
            all[0] -= before == null ? 0.0 : before[0];
            all[1] -= before == null ? 0.0 : before[1];
        });
        road.learns(costs, lands, start);
    }

    String ending() {
        return board == null ? "no map" : end != null ? "landed" : ends ? "let go" : rest.over() || whole != null && whole.over() ? "out of patience" : road.over() ? "over" : reached.isEmpty() ? "no way off this place" : "nothing left to try";
    }

    boolean tried(StepMap.Step step) {
        return told.containsKey(StepRoad.key(step)) || flyer != null && flyer.tried(step);
    }

    boolean isLetGo() {
        return passed && end == null;
    }

    boolean isVain() {
        return vain && reached.isEmpty();
    }

    boolean searched() {
        return board != null;
    }

    long took() {
        return System.nanoTime() - began;
    }

    private StepLand map(RouteGoal goal) {
        double[][] way = way();
        for (int wide = Math.min(job.from.fails, MOST_WIDER); wide < WIDEST && !over(); wide++) {
            double side = 10.0 + 7.0 * wide;
            double up = 8.0 + 6.0 * wide;
            double down = 10.0 + 8.0 * wide;
            StepLand out = new StepLand(road.first.map, start.player, goal.region(), node -> Arrays.stream(way).anyMatch(at ->
                    Math.abs(node.x - at[0]) < side && Math.abs(node.z - at[2]) < side && node.height - at[1] < up && at[1] - node.height < down), this::over);
            if (out.leads()) {
                return out;
            }
        }
        return null;
    }

    private double[][] way() {
        List<double[]> out = new ArrayList<double[]>();
        double[] from = {start.player.posX, start.player.posY, start.player.posZ};
        out.add(from);
        for (StepLand.Node node : job.line) {
            double[] to = {node.x, node.height, node.z};
            double off = Math.hypot(from[0] - to[0], from[2] - to[2]) + Math.abs(from[1] - to[1]);
            for (double at = APART; at < off; at += APART) {
                double part = at / off;
                out.add(new double[]{from[0] + part * (to[0] - from[0]), from[1] + part * (to[1] - from[1]), from[2] + part * (to[2] - from[2])});
            }
            out.add(to);
            from = to;
        }
        return out.toArray(new double[0][]);
    }

    private FastWorld around() {
        FastWorld world = road.task.world;
        double[] low = {start.player.posX, start.player.posY, start.player.posZ};
        double[] high = low.clone();
        for (StepLand.Node node : job.line) {
            double[] at = {node.x, node.height, node.z};
            for (int i = 0; i < 3; i++) {
                low[i] = Math.min(low[i], at[i]);
                high[i] = Math.max(high[i], at[i]);
            }
        }
        return cut(world, low, high, MARGIN + WIDER * Math.min(MOST_WIDER, job.from.fails));
    }

    static FastWorld cut(FastWorld world, double[] low, double[] high, int margin) {
        int[] from = {(int) Math.max(world.minX(), low[0] - margin), (int) Math.max(world.minY(), low[1] - margin), (int) Math.max(world.minZ(), low[2] - margin)};
        int[] to = {(int) Math.min(world.maxX(), high[0] + margin), (int) Math.min(world.maxY(), high[1] + ABOVE), (int) Math.min(world.maxZ(), high[2] + margin)};
        FastWorld out = new FastWorld(from[0], from[1], from[2], to[0], to[1], to[2]).play(world.rules());
        for (int x = from[0]; x <= to[0]; x++) {
            for (int y = from[1]; y <= to[1]; y++) {
                for (int z = from[2]; z <= to[2]; z++) {
                    boolean goesOn = x == from[0] && x > world.minX() || x == to[0] && x < world.maxX() || z == from[2] && z > world.minZ() || z == to[2] && z < world.maxZ() || y == to[1] && y < world.maxY();
                    BlockKind kind = goesOn ? WALL : world.at(x, y, z);
                    if (kind != null && kind != BlockKind.EMPTY) {
                        out.set(x, y, z, kind);
                    }
                }
            }
        }
        return out;
    }
}
