package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import java.util.stream.Stream;

import java.util.stream.Collectors;

final class StepRoadPiece {

    static final int LATER = 420;
    private static final long PATIENCE = 3_000_000_000L;
    private static final long LOOKS = 250_000_000L;
    private static final int LEARNS = 4;
    private static final long LONGEST = 60_000_000_000L;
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
    private static final int HARD = 2;
    private static final int ALONE = 4;
    private static final long SHARED_NANOS = 12_000_000_000L;
    private static final long CHAINS = 12_000_000_000L;

    private final StepRoad road;
    private final StepRoad.Job job;
    private final StepRoad.Start start;
    private final long patience;
    private final Map<Long, double[]> told = new HashMap<Long, double[]>();
    private final Set<StepArrival> seen = new HashSet<StepArrival>();
    final Set<Integer> reached = new HashSet<Integer>();
    final double least;
    final Set<Integer> known;
    final StepRoad.Place best;
    private double nearest;
    private final long began = System.nanoTime();
    private volatile long gained;
    private long looked;
    private int looks;
    private int priced;
    long flown;
    private StepBoard board;
    private int[] parts;
    private volatile boolean ends;
    private final Thread own = Thread.currentThread();
    private final int most;
    private volatile RouteSteps.Shared shared;
    StepArrival end;

    StepRoadPiece(StepRoad road, StepRoad.Job job, StepRoad.Start start) {
        this.road = road;
        this.job = job;
        this.start = start;
        this.least = road.least(start);
        this.known = road.places(start);
        this.best = road.best(start);
        this.nearest = job.from.left;
        this.most = start.isle.misses() < HARD || job.refused ? 0 : road.hands() - Math.max(1, road.hands() / ALONE);
        long patience = (long) Math.min(LONGEST, job.refused ? PATIENCE : Math.max(road.stood(job), PATIENCE * Math.max(1 << Math.min(MOST_DOUBLED, job.from.fails), 1.0 + 0.5 * start.isle.misses())));
        this.patience = most > 0 ? Math.max(patience / (1 + most), SHARED_NANOS) : patience;
    }

    boolean isOpen() {
        RouteSteps.Shared open = shared;
        return open != null && !ends && open.inside() < most;
    }

    void helps() {
        RouteSteps.Shared open = shared;
        if (open != null) {
            open.helps(most);
        }
    }

    private int crew() {
        RouteSteps.Shared open = shared;
        return open == null ? 1 : 1 + open.inside();
    }

    void run() {
        RouteGoal goal = job.to.aim ? road.task.goal : StepGoals.on(job.to);
        FastWorld world = around();
        FastWorld[] worlds = start.running.isEmpty() ? null : new StepWorlds(world, null, 0).clicked(0, RUNS, start.running).from(0);
        RouteEngine.Task task = new RouteEngine.Task(worlds == null ? world : worlds[0], worlds, start.player, goal, 1, () -> 0, this::over, road.task::made).with(this::crew);
        gained = System.nanoTime() + LONGEST;
        StepLand map = map(goal);
        if (map == null || over()) {
            return;
        }
        gained = System.nanoTime();
        parts = map.nodes.stream().mapToInt(node -> node.part).toArray();
        StepBoard next = new StepBoard(task, (keys, yaws) -> ends = true, map, null, StepSearch.MOST_LEVELS, 1 + most);
        if (road.first.presses != null) {
            next.presses = road.first.presses.on(next, route -> ends = true);
        }
        if (worlds == null) {
            next.direct.shares(road.first.direct);
            next.back.shares(road.first.back);
        }
        weighs(next);
        knows(next);
        board = next;
        StepFlyer flyer = new StepFlyer(next, this::over);
        if (!job.chain.isEmpty()) {
            gained = System.nanoTime() + LONGEST;
            flyer.chains(job.chain, CHAINS);
            gained = System.nanoTime();
        }
        flyer.flies();
        flown = System.nanoTime() - gained;
        gained = Math.max(gained, System.nanoTime());
        if (most > 0) {
            shared = new RouteSteps.Shared(next);
            shared.run();
        } else {
            RouteSteps.run(next);
        }
        harvests();
        end = next.last() == null ? null : whole(next.last(), job.to);
        if (end != null && !job.to.aim) {
            lands(end);
        }
        learns();
    }

    private boolean over() {
        if (ends || road.over()) {
            return true;
        }
        long now = System.nanoTime();
        if (board != null && Thread.currentThread() == own && now - looked > LOOKS) {
            looked = now;
            if (++looks % LEARNS == 0) {
                learns();
            }
            harvests();
            ends |= road.passes(job);
        }
        return now - gained > patience;
    }

    private void harvests() {
        if (priced != road.priced()) {
            knows(board);
        }
        for (StepArrival at : board.arrivals()) {
            if (at.before == null || at.guessed || at.slips || !seen.add(at)) {
                continue;
            }
            StepLand.Node node = road.ground.under(at.player, board.worlds(at).at(at.tick));
            if (node != null) {
                lands(whole(at, node));
            }
        }
    }

    private StepArrival whole(StepArrival at, StepLand.Node node) {
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>();
        for (StepArrival one = at; one != null; one = one.before) {
            clicks.addAll(0, one.clicks);
        }
        StepArrival out = new StepArrival(new StepArrival(start.node, start.player), node, at.player.copy(), at.allKeys(), at.allYaws());
        out.clicks = clicks;
        return out;
    }

    private void lands(StepArrival at) {
        double left = road.worth(at);
        if (left >= StepMap.NEVER) {
            return;
        }
        reached.add(at.node.part);
        road.lands(start, at);
        if (left < nearest - BETTER) {
            nearest = left;
            gained = System.nanoTime();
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

    private void weighs(StepBoard next) {
        Map<List<Object>, StepWeigh.Known> known = road.weighed();
        bounces(next).filter(step -> known.containsKey(StepWeigh.spot(step))).forEach(step -> step.weighed = known.get(StepWeigh.spot(step)));
    }

    private static Stream<StepMap.Step> bounces(StepBoard board) {
        return board.map.nodes.stream().filter(StepBounces::springs).flatMap(node -> board.steps.from(node).stream()).filter(step -> !step.beside);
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
                } else if (step.wasted() >= TRIED) {
                    double[] all = costs.computeIfAbsent(StepRoad.key(step), k -> new double[2]);
                    all[0] += step.wasted();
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
        road.weighs(bounces(board).filter(step -> step.weighed != StepWeigh.Known.NOTHING).collect(Collectors.toList()));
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
        int margin = MARGIN + WIDER * Math.min(MOST_WIDER, job.from.fails);
        int[] box = {(int) Math.max(world.minX(), low[0] - margin), (int) Math.max(world.minY(), low[1] - margin), (int) Math.max(world.minZ(), low[2] - margin),
                (int) Math.min(world.maxX(), high[0] + margin), (int) Math.min(world.maxY(), high[1] + ABOVE), (int) Math.min(world.maxZ(), high[2] + margin)};
        FastWorld out = new FastWorld(box[0], box[1], box[2], box[3], box[4], box[5]);
        for (int x = box[0]; x <= box[3]; x++) {
            for (int y = box[1]; y <= box[4]; y++) {
                for (int z = box[2]; z <= box[5]; z++) {
                    BlockKind kind = world.at(x, y, z);
                    if (kind != null && kind != BlockKind.EMPTY) {
                        out.set(x, y, z, kind);
                    }
                }
            }
        }
        return out;
    }
}
