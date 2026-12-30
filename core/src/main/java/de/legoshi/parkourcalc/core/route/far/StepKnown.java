package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.known.KnownClick;
import de.legoshi.parkourcalc.core.route.known.KnownHop;
import de.legoshi.parkourcalc.core.route.known.KnownLeg;
import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class StepKnown {

    private static final int SHUTS = 300;
    private static final int MOST_ALIKE = 3;
    private static final double LEAST_ASKED = 0.05;
    private static final double FADES = 0.5;

    final class Root {
        final StepLand.Node node;
        final StepArrival start;
        private final KnownLeg leg;
        private final List<KnownLeg> later = new ArrayList<KnownLeg>();
        private List<StepArrival> ways;

        private Root(KnownLeg leg, StepLand.Node node, StepArrival start) {
            this.leg = leg;
            this.node = node;
            this.start = start;
        }

        int size() {
            return later.size();
        }

        synchronized List<StepArrival> ways() {
            if (ways == null) {
                ways = plays(this);
            }
            return ways;
        }
    }

    final KnownWays ways;
    final List<Root> roots = new ArrayList<Root>();
    final Set<List<Object>> landed = new HashSet<List<Object>>();
    final Map<List<Object>, KnownHop> asked = new HashMap<List<Object>, KnownHop>();
    private final StepLand map;
    private StepGround ground;
    private Set<Integer> begun = Collections.emptySet();
    private final StepWorlds worlds;
    private final FastWorld world;
    private final Map<List<Object>, StepLand.Node> nodes = new HashMap<List<Object>, StepLand.Node>();
    private final Map<StepArrival, KnownLeg> legs = Collections.synchronizedMap(new IdentityHashMap<StepArrival, KnownLeg>());

    StepKnown(KnownWays ways, StepBoard board) {
        this.ways = ways;
        this.map = board.map;
        this.worlds = board.worlds;
        this.world = worlds.at(0);
        map.nodes.forEach(node -> nodes.putIfAbsent(key(place(node)), node));
        Map<KnownLeg, Root> own = new IdentityHashMap<KnownLeg, Root>();
        for (KnownLeg leg : ways.all()) {
            Root root = leg.isRoot() ? root(leg) : own.get(leg.before);
            own.put(leg, root);
            if (leg.isWhole()) {
                continue;
            }
            if (root != null && leg.isRoot()) {
                roots.add(root);
            } else if (root != null) {
                root.later.add(leg);
            }
        }
    }

    private Root root(KnownLeg leg) {
        FastPlayer p = leg.start();
        if (!world.contains((int) Math.floor(p.posX), (int) Math.floor(p.posY), (int) Math.floor(p.posZ))) {
            return null;
        }
        StepLand.Node node = nodes.get(key(leg.place));
        node = node == null ? under(p, world) : node;
        if (node == null) {
            return null;
        }
        return new Root(leg, node, new StepArrival(node, p));
    }

    private synchronized StepLand.Node under(FastPlayer p, FastWorld now) {
        if (ground == null) {
            ground = new StepGround(map, true);
        }
        return ground.under(p, now);
    }

    private List<StepArrival> plays(Root root) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        Map<KnownLeg, StepArrival> played = new IdentityHashMap<KnownLeg, StepArrival>();
        played.put(root.leg, root.start);
        for (KnownLeg leg : root.later) {
            StepArrival from = played.get(leg.before);
            StepArrival next = from == null ? null : plays(from, leg, nodes.get(key(leg.place)));
            if (next != null) {
                played.put(leg, next);
                legs.put(next, leg);
                out.add(next);
            }
        }
        return out;
    }

    private Set<Integer> begins() {
        Set<List<Float>> known = ways.begins();
        return map.nodes.stream().filter(node -> known.contains(KnownWays.begin(node.x, node.height, node.z))).map(node -> node.part).collect(Collectors.toSet());
    }

    void shuts(StepBoard board) {
        Set<Integer> begins = begins();
        for (StepLand.Node to : begins.isEmpty() ? Collections.<StepLand.Node>emptyList() : map.nodes) {
            for (StepMap.Step step : board.steps.into(to)) {
                if (begins.contains(step.from.part) && StepDirect.asks(step.from, step) && ways.shut(world, at(step.from), at(step.to))) {
                    board.direct.knows(step);
                }
            }
        }
    }

    void playsAll() {
        begun = begins();
        roots.parallelStream().forEach(Root::ways);
        for (Root root : roots) {
            for (StepArrival at : root.ways()) {
                begun.add(at.before.node.part);
                landed.add(hop(at.before.node, at.node, at.clicks.isEmpty() ? 0 : 1));
            }
        }
    }

    static float[] place(StepLand.Node node) {
        return new float[]{node.kind.ordinal(), (float) node.x, (float) node.height, (float) node.z, node.aim ? 1.0F : 0.0F};
    }

    private static List<Object> key(float[] place) {
        return Arrays.<Object>asList(place[0], place[1], place[2], place[3], place[4]);
    }

    static double[] at(StepLand.Node node) {
        return new double[]{node.x, node.height, node.z};
    }

    static int doors(StepMap.Step step) {
        return step.doors.stream().mapToInt(door -> Arrays.hashCode(door.at)).sum();
    }

    private static List<Object> hop(StepLand.Node from, StepLand.Node to, int doors) {
        return Arrays.<Object>asList(from.part, to.part, doors);
    }

    private StepArrival plays(StepArrival from, KnownLeg leg, StepLand.Node node) {
        StepWorlds seen = from.worlds == null ? worlds : from.worlds;
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>();
        StepWorlds after = seen;
        for (KnownClick click : leg.clicks) {
            PressedBlocks blocks = click.blocks(after.at(from.tick + click.tick));
            if (blocks == null) {
                return null;
            }
            clicks.add(new StepPresser.Click(blocks, from.tick + click.tick));
            after = seen.clicked(from.tick, leg.keys.length + SHUTS, clicks);
        }
        FastPlayer p = after.plays(from, leg.keys, leg.yaws);
        if (!leg.ends(p)) {
            return null;
        }
        node = node == null ? under(p, after.at(from.tick + leg.keys.length)) : node;
        if (node == null) {
            return null;
        }
        StepArrival out = new StepArrival(from, node, p, leg.keys, leg.yaws);
        if (!clicks.isEmpty()) {
            out.worlds = after;
            out.clicks = clicks;
        }
        out.laid = true;
        return out;
    }

    Root root(StepLand.Node node) {
        Root out = null;
        for (Root root : roots) {
            if (root.node == node && (out == null || root.size() > out.size())) {
                out = root;
            }
        }
        return out;
    }

    Root root(FastPlayer start) {
        return roots.stream().filter(root -> root.start.player.describe().equals(start.describe())).findFirst().orElse(null);
    }

    static StepKnown starts(KnownWays ways, StepBoard board) {
        if (ways == null) {
            return null;
        }
        StepKnown known = new StepKnown(ways, board);
        known.shuts(board);
        Root root = known.root(board.start.player);
        int given = root == null ? 0 : known.gives(root, board);
        RouteWhy.says("KNOWN from earlier presses: %d places to start from, %d landings taken from this start", known.roots.size(), given);
        return known;
    }

    void keeps(StepBoard board) {
        StepArrival last = board.last();
        keeps(board, last == null ? Collections.<StepArrival>emptyList() : Collections.singletonList(last));
    }

    int gives(Root root, StepBoard board) {
        Map<StepArrival, StepArrival> own = new IdentityHashMap<StepArrival, StepArrival>();
        own.put(root.start, board.start);
        legs.put(board.start, root.leg);
        ways.uses(root.leg);
        int taken = 0;
        for (StepArrival known : root.ways()) {
            StepArrival from = own.get(known.before);
            boolean ends = StepWorlds.on(known.player, board.task.goal);
            if (known.node.aim && !ends) {
                continue;
            }
            StepArrival next = new StepArrival(from, ends ? map.aims.get(0) : known.node, known.player, known.keys, known.yaws);
            next.laid = true;
            if (!known.clicks.isEmpty()) {
                next.worlds = known.worlds;
                next.clicks = known.clicks;
            }
            own.put(known, next);
            legs.put(next, legs.get(known));
            taken += board.takes(next) ? 1 : 0;
        }
        return taken;
    }

    boolean isNew(StepMap.Step step) {
        return !begun.contains(step.from.part);
    }

    boolean lands(StepMap.Step step) {
        return landed.contains(hop(step.from, step.to, step.doors.isEmpty() ? 0 : 1));
    }

    KnownHop asked(StepMap.Step step) {
        return ways.hop(world, at(step.from), at(step.to), doors(step));
    }

    private KnownLeg leg(StepArrival at) {
        List<StepArrival> open = new ArrayList<StepArrival>();
        for (; at != null && !legs.containsKey(at); at = at.before) {
            open.add(at);
        }
        KnownLeg leg = at == null ? null : legs.get(at);
        for (int i = open.size() - 1; i >= 0; i--) {
            StepArrival next = open.get(i);
            if (next.before == null) {
                leg = ways.root(next.player, place(next.node));
            } else {
                List<KnownClick> clicks = new ArrayList<KnownClick>();
                next.clicks.forEach(click -> clicks.add(new KnownClick(click.blocks, click.tick - next.before.tick)));
                leg = ways.after(leg, next.keys, next.yaws, clicks, next.player, place(next.node));
            }
            legs.put(next, leg);
        }
        ways.uses(leg);
        return leg;
    }

    int keeps(StepBoard board, Collection<StepArrival> wanted) {
        Map<StepLand.Node, List<StepArrival>> there = new IdentityHashMap<StepLand.Node, List<StepArrival>>();
        List<StepArrival> all = board.arrivals();
        int had = legs.size();
        board.direct.keeps(ways, world);
        wanted.forEach(this::leg);
        for (StepArrival at : all) {
            List<StepArrival> known = there.computeIfAbsent(at.node, k -> new ArrayList<StepArrival>());
            if (at.guessed || known.size() >= MOST_ALIKE || known.stream().anyMatch(one -> one.alike(at.player))) {
                continue;
            }
            known.add(at);
            leg(at);
        }
        return legs.size() - had;
    }

    void says(StepMap.Step step, double seconds) {
        KnownHop known = asked(step);
        double all = seconds + (known == null ? 0.0 : FADES * known.asked);
        if (all > LEAST_ASKED && (known == null || !known.never)) {
            ways.says(world, at(step.from), at(step.to), doors(step), false, all);
        }
    }
}
