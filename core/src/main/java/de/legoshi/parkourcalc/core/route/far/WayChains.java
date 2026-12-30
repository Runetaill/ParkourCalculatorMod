package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.stream.Collectors;

final class WayChains {

    private static final double QUIET = 1.0;
    private static final double EARLY = 3.0;
    private static final double EARLY_SHARE = 0.4;
    private static final double SOON = 0.5;
    private static final double SHARE = 0.85;
    private static final double SECONDS = 0.25;
    private static final double MOVED_SECONDS = 0.4;
    private static final double PAUSE = 0.2;
    private static final int MOST_HOPS = 4;
    private static final int MOST_WAYS = 300;
    private static final int MOST_LOOKED = 20_000;
    private static final double UNTRIED = 4.0;
    private static final double HOP = 0.5;
    private static final double NEW = 0.3;
    private static final double FAILED = 0.6;
    private static final double LATER = 0.6;
    private static final int WIDER = 2;
    private static final int MOST_SWAPS = 12;
    private static final double NEARLY = 0.02;
    private static final int MOST_LATER = 8;
    private static final int MOST_SOONER = 3;
    private static final int MOST_LANDED = 3;
    private static final int LONGER = 4;
    private static final double AGAIN = 0.3;
    private static final double OWN = 0.01;

    static final class Chain {
        final StepArrival root;
        final List<StepLand.Node> nodes;
        final int most;
        private final double worth;
        final int later;
        private final int sooner;
        boolean isSwapped;
        private boolean isAgain;

        private Chain(StepArrival root, List<StepLand.Node> nodes, int most, double worth, int later, int sooner) {
            this.root = root;
            this.nodes = nodes;
            this.most = most;
            this.worth = worth;
            this.later = later;
            this.sooner = sooner;
        }

        private List<Integer> mark() {
            return nodes.stream().map(node -> node.id).collect(Collectors.toList());
        }

        private StepLand.Node end() {
            return nodes.get(nodes.size() - 1);
        }

        private Chain again() {
            Chain out = new Chain(root, nodes, most, worth * AGAIN, later, sooner);
            out.isSwapped = isSwapped;
            out.isAgain = true;
            return out;
        }

        double seconds() {
            return (later + sooner > 0 ? MOVED_SECONDS : SECONDS) * (isAgain ? LONGER : 1);
        }
    }

    private static final class Swap {
        private final List<StepLand.Node> nodes;
        private final double longer;

        private Swap(List<StepLand.Node> nodes, double longer) {
            this.nodes = nodes;
            this.longer = longer;
        }
    }

    private static final class Path {
        private final Path before;
        private final StepLand.Node node;
        private final double ticks;
        private final double rank;
        private final int hops;
        private final int since;

        private Path(Path before, StepLand.Node node, double ticks, double rank) {
            this.before = before;
            this.node = node;
            this.ticks = ticks;
            this.rank = rank;
            hops = before == null ? 0 : before.hops + 1;
            since = before == null ? (int) ticks : before.since;
        }

        private List<StepLand.Node> nodes() {
            List<StepLand.Node> out = new ArrayList<StepLand.Node>();
            for (Path path = this; path != null; path = path.before) {
                out.add(0, path.node);
            }
            return out;
        }

        private boolean visits(StepLand.Node there) {
            for (Path path = this; path != null; path = path.before) {
                if (path.node == there) {
                    return true;
                }
            }
            return false;
        }
    }

    private final StepWays ways;
    private final HopScenes scenes;
    private final RouteEngine.Task task;
    private final RouteEngine.Found found;
    private final Map<List<Integer>, Integer> tried = new HashMap<List<Integer>, Integer>();
    private final Map<List<Integer>, Integer> failed = new HashMap<List<Integer>, Integer>();
    private final List<Chain> waiting = new ArrayList<Chain>();
    private StepWays.Way way;
    private double asked;
    private double solved;
    private double quiet;
    private double before;
    private double paused;
    private boolean isSoon;

    WayChains(StepWays ways, HopScenes scenes, RouteEngine.Task task, RouteEngine.Found found) {
        this.ways = ways;
        this.scenes = scenes;
        this.task = task;
        this.found = found;
    }

    void soon() {
        isSoon = true;
    }

    void asks(double seconds) {
        asked += seconds;
    }

    Chain next() {
        double now = asked + solved;
        if (way != ways.way) {
            way = ways.way;
            waiting.clear();
            quiet = now + (isSoon ? SOON : QUIET);
            before = solved;
            paused = 0.0;
        }
        if (now < Math.max(quiet, paused) || solved - before > share(now - quiet)) {
            return null;
        }
        long began = StepClock.nanos();
        List<Chain> all = planned();
        all.addAll(waiting);
        if (all.stream().allMatch(chain -> chain.isAgain)) {
            all.addAll(along());
        }
        Chain out = all.stream().max(Comparator.comparingDouble((Chain chain) -> chain.worth)).orElse(null);
        solved += (StepClock.nanos() - began) / 1.0e9;
        if (out == null) {
            paused = now + PAUSE;
            return null;
        }
        waiting.remove(out);
        tried.put(out.mark(), out.most);
        solved += SECONDS;
        return out;
    }

    private static double share(double seconds) {
        return EARLY_SHARE * Math.min(seconds, EARLY) + SHARE * Math.max(0.0, seconds - EARLY);
    }

    private List<Chain> planned() {
        PriorityQueue<Path> next = new PriorityQueue<Path>(Comparator.comparingDouble((Path path) -> path.rank));
        for (Map.Entry<Integer, StepArrival> landing : ways.landings.entrySet()) {
            StepLand.Node node = landing.getValue().node;
            next.add(new Path(null, node, landing.getKey(), landing.getKey() + ways.left[node.id]));
        }
        List<Chain> out = new ArrayList<Chain>();
        for (int looked = 0; looked < MOST_LOOKED && !next.isEmpty() && out.size() < MOST_WAYS; looked++) {
            Path path = next.poll();
            Integer known = path.node.aim ? Integer.valueOf(way.keys.length) : ways.line.get(path.node);
            if (path.hops > 0 && known != null) {
                Chain chain = path.hops > 1 && path.ticks < known ? chain(path, known) : null;
                if (chain != null) {
                    out.add(chain);
                }
                continue;
            }
            for (WayEdge edge : path.hops < MOST_HOPS ? ways.edges(path.node) : new ArrayList<WayEdge>()) {
                double ticks = path.ticks + edge.least();
                double left = ways.left[edge.to.id];
                if (!path.visits(edge.to) && left < StepMap.NEVER && ticks + left < way.keys.length) {
                    double late = edge.isKnown() ? 0.0 : UNTRIED * (1.0 + edge.wasted());
                    next.add(new Path(path, edge.to, ticks, path.rank - ways.left[path.node.id] + edge.least() + left + late + HOP));
                }
            }
        }
        return out;
    }

    private List<Chain> along() {
        List<Chain> out = new ArrayList<Chain>();
        for (StepArrival root : ways.landings.values()) {
            List<StepLand.Node> nodes = new ArrayList<StepLand.Node>();
            nodes.add(root.node);
            for (StepArrival landing : new TreeMap<Integer, StepArrival>(ways.landings).tailMap(root.tick, false).values()) {
                nodes.add(landing.node);
                Chain chain = new Chain(root, new ArrayList<StepLand.Node>(nodes), landing.tick - root.tick - 1, OWN * nodes.size(), 0, 0);
                if (nodes.size() > 2 && isNew(chain)) {
                    out.add(chain);
                }
            }
        }
        return out;
    }

    private Chain chain(Path path, int known) {
        List<StepLand.Node> nodes = path.nodes();
        if (nodes.stream().allMatch(node -> node.aim || ways.line.containsKey(node))) {
            return null;
        }
        StepArrival root = ways.landings.get(path.since);
        double worth = Math.log1p(known - path.ticks);
        for (int i = 1; i < nodes.size(); i++) {
            WayEdge edge = ways.edge(nodes.get(i - 1), nodes.get(i));
            worth *= edge != null && edge.isKnown() ? 1.0 : NEW / (1.0 + (edge == null ? 0.0 : edge.wasted()));
            worth *= Math.pow(FAILED, failed.getOrDefault(pair(nodes, i), 0));
        }
        if (root.before != null) {
            root = root.before;
            nodes.add(0, root.node);
        }
        Chain out = new Chain(root, nodes, known - root.tick - 1, worth, 0, 0);
        return isNew(out) ? out : null;
    }

    private boolean isNew(Chain chain) {
        return chain.most <= WayLines.LONGEST && tried.getOrDefault(chain.mark(), 0) < chain.most;
    }

    private boolean isBack(List<StepLand.Node> nodes, int i) {
        return !ways.line.containsKey(nodes.get(i - 1)) && ways.line.containsKey(nodes.get(i));
    }

    private static List<Integer> pair(List<StepLand.Node> nodes, int i) {
        return Arrays.asList(nodes.get(i - 1).id, nodes.get(i).id);
    }

    void solves(Chain chain) {
        long began = StepClock.nanos();
        StepLand.Node end = chain.end();
        StepWays.Way at;
        WayEnds rest;
        Integer known;
        StepClock clock = StepClock.after((long) (chain.seconds() * 1.0e9));
        synchronized (ways) {
            ways.looks();
            at = way;
            rest = ways.ends;
            known = end.aim ? null : ways.line.get(end);
        }
        int[] most = {known == null ? chain.most : Math.min(chain.most, known - chain.root.tick - 1)};
        int[] landed = {0};
        boolean[] joined = {false};
        double[] miss = {Double.POSITIVE_INFINITY};
        StepArrival[] best = {null};
        List<HopGoal> goals = chain.nodes.stream().map(ways::goal).collect(Collectors.toList());
        HopChain.lands(scenes, task.world, chain.root.player.copy(), goals, () -> clock.over() || task.over(), (keys, yaws, player) -> {
            if (keys.length <= most[0]) {
                StepArrival landing = new StepArrival(chain.root, end, player.copy(), keys, yaws);
                best[0] = best[0] == null || keys.length < best[0].keys.length ? landing : best[0];
                landed[0]++;
                most[0] = known == null ? keys.length - 1 : most[0];
                joined[0] = known != null && rest.rejoins(landing, known, task::over, found, miss);
            }
            return joined[0] || landed[0] >= MOST_LANDED;
        }, 1, () -> most[0]);
        synchronized (ways) {
            solved += (StepClock.nanos() - began) / 1.0e9 - SECONDS;
            if (landed[0] == 0 && way == at) {
                misses(chain, clock.over());
            }
            for (int i = 1; !joined[0] && i < chain.nodes.size(); i++) {
                if (best[0] == null ? i > 1 : isBack(chain.nodes, i)) {
                    failed.merge(pair(chain.nodes, i), 1, Integer::sum);
                }
            }
        }
        if (best[0] != null && !joined[0]) {
            goesOn(chain, ways.lands(best[0]), miss[0]);
        }
    }

    void misses(Chain chain, boolean isCut) {
        if (isCut && !chain.isAgain) {
            waiting.add(chain.again());
        }
    }

    private void goesOn(Chain chain, List<StepArrival> hops, double miss) {
        synchronized (ways) {
            Integer known = chain.end().aim ? null : ways.line.get(chain.end());
            if (known == null || hops.isEmpty() || way != ways.way) {
                return;
            }
            if (miss < NEARLY) {
                swaps(chain);
            }
            later(chain, hops.get(hops.size() - 1), known);
            StepArrival root = chain.root.before;
            if (chain.sooner < MOST_SOONER && root != null) {
                List<StepLand.Node> nodes = new ArrayList<StepLand.Node>(chain.nodes);
                nodes.add(0, root.node);
                waits(new Chain(root, nodes, further(nodes, known, root.tick) - root.tick - 1, chain.worth, chain.later, chain.sooner + 1));
            }
        }
    }

    private int further(List<StepLand.Node> nodes, int known, int root) {
        int out = known;
        int more = 0;
        for (Map.Entry<Integer, StepArrival> landing : new TreeMap<Integer, StepArrival>(ways.landings).tailMap(known, false).entrySet()) {
            if (more >= WIDER || landing.getKey() - root > WayLines.LONGEST) {
                break;
            }
            nodes.add(landing.getValue().node);
            out = landing.getKey();
            more += way.states[out].onGround ? 1 : 0;
        }
        return out;
    }

    void swaps(Chain chain) {
        List<Swap> all = new ArrayList<Swap>();
        for (int i = 1; !chain.isSwapped && i + 1 < chain.nodes.size(); i++) {
            StepLand.Node next = chain.nodes.get(i + 1);
            for (WayEdge edge : ways.edges(chain.nodes.get(i - 1))) {
                WayEdge on = chain.nodes.contains(edge.to) ? null : ways.edge(edge.to, next);
                if (on != null) {
                    List<StepLand.Node> nodes = new ArrayList<StepLand.Node>(chain.nodes);
                    nodes.set(i, edge.to);
                    all.add(new Swap(nodes, edge.least() + on.least() - least(chain, i) - least(chain, i + 1)));
                }
            }
        }
        all.sort(Comparator.comparingDouble(swap -> swap.longer));
        for (Swap swap : all.subList(0, Math.min(MOST_SWAPS, all.size()))) {
            Chain out = new Chain(chain.root, swap.nodes, chain.most, chain.worth, chain.later, chain.sooner);
            out.isSwapped = true;
            waits(out);
        }
    }

    private double least(Chain chain, int i) {
        WayEdge edge = ways.edge(chain.nodes.get(i - 1), chain.nodes.get(i));
        return edge == null ? 0.0 : edge.least();
    }

    private void later(Chain chain, StepArrival last, int known) {
        List<StepLand.Node> nodes = new ArrayList<StepLand.Node>();
        int next = 0;
        for (Map.Entry<Integer, StepArrival> landing : new TreeMap<Integer, StepArrival>(ways.landings).tailMap(known, false).entrySet()) {
            nodes.add(landing.getValue().node);
            next = landing.getKey();
            if (way.states[next].onGround) {
                break;
            }
        }
        if (chain.later >= MOST_LATER || nodes.isEmpty() || last.tick >= known) {
            return;
        }
        StepArrival root = last;
        nodes.add(0, root.node);
        while (root != chain.root && root.before != null && next - root.before.tick <= WayLines.LONGEST) {
            root = root.before;
            nodes.add(0, root.node);
        }
        waits(new Chain(root, nodes, next - root.tick - 1, chain.worth * (chain.later == 0 ? 1.0 : LATER), chain.later + 1, 0));
    }

    private void waits(Chain chain) {
        if (isNew(chain) && waiting.stream().noneMatch(known -> known.most >= chain.most && known.mark().equals(chain.mark()))) {
            waiting.add(chain);
        }
    }
}
