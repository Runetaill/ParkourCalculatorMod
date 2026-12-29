package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.known.KnownHop;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.AbstractMap;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

final class StepFronts {

    private static final double APART = Double.parseDouble(System.getProperty("apart", "100"));
    private static final int MOST = Integer.getInteger("fronts", 40);
    private static final double NEAREST = 0.6;
    private static final double FURTHEST = 1.5;
    private static final double ROOM = 4.0;
    private static final double REAL = 3.0;
    private static final double SHARE = Double.parseDouble(System.getProperty("real", "0.4"));
    private static final double PROVES = Double.parseDouble(System.getProperty("proves", "20"));
    private static final long PROVE_NANOS = 3_000_000_000L;
    private static final int COME = 6;
    private static final double NEARER = 5.0;
    private static final double DEAR = Double.parseDouble(System.getProperty("dear", "100"));
    private static final long STALE_NANOS = (long) (1.0e9 * Double.parseDouble(System.getProperty("stale", "10")));
    private static final int CHAIN_BACK = 2;
    private static final int CHAIN_ON = 3;
    private static final long CHAIN_NANOS = 1_000_000_000L;
    private static final int STILL = 20;
    private static final int PARKS = 160;
    private static final int TAPS = 6;
    private static final int HEADINGS = 16;
    private static final int SETTLES = 14;
    private static final int SHUTS = 300;
    private static final double SPOT = 0.12;
    private static final int SPREAD = 720;
    private static final float FINEST = 0.004F;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};
    private static final double EXACT = 1.0e-5;
    private static final double DRIFT = 0.05;
    private static final double ASKED = 0.5;
    private static final double CLOSER = 0.3;
    private static final int MOST_KEPT = 48;

    static final class Front {
        final String name;
        final StepBoard board;
        final StepPilot pilot;
        final StepLand.Node root;
        final Map<Thread, Hands> hands = new IdentityHashMap<Thread, Hands>();
        long nanos;
        int busy;
        int seen;
        boolean idles;
        final Map<Front, StepArrival> ends = new IdentityHashMap<Front, StepArrival>();
        boolean told;
        final double left;
        double closest;
        long movedAt;
        boolean stale;
        boolean dead;
        boolean goal;
        double linkedAt;
        boolean joined;
        final List<StepArrival> come = new ArrayList<StepArrival>();

        private Front(String name, StepBoard board, StepPilot pilot, StepLand.Node root) {
            this.name = name;
            this.board = board;
            this.pilot = pilot;
            this.root = root;
            this.left = board.steps.plain(root);
            this.closest = left;
        }

        Front next() {
            return ends.keySet().stream().filter(front -> !front.stale).min(Comparator.comparingDouble(front -> front.left)).orElse(null);
        }

        boolean through() {
            return goal || next() != null;
        }
    }

    private static final class Hands {
        private final StepSearch search;
        private final StepWebs webs;
        private final StepRuns runs;
        private final StepSwims swims;
        private final StepKicks kicks;
        private final StepClings clings;

        private Hands(StepBoard board) {
            search = new StepSearch(board);
            webs = new StepWebs(board);
            runs = new StepRuns(board);
            swims = new StepSwims(board);
            kicks = new StepKicks(board);
            clings = new StepClings(board);
        }
    }

    final List<Front> fronts = new ArrayList<Front>();
    private final Front real;
    private final long began = System.nanoTime();
    private final Map<Integer, double[]> rooms = new java.util.concurrent.ConcurrentHashMap<Integer, double[]>();
    private final Deque<StepMap.Step> doubts = new ArrayDeque<StepMap.Step>();
    private int probing;
    private boolean joining;
    private boolean replacing;
    private boolean placed;

    private final StepKnown known;
    private final List<Map.Entry<StepMap.Step, Double>> prices = new ArrayList<Map.Entry<StepMap.Step, Double>>();

    StepFronts(StepBoard board, StepPilot pilot, StepKnown known) {
        this.known = known;
        this.real = new Front("real", board, pilot, board.start.node);
        fronts.add(real);
        if (known != null) {
            known.playsAll();
            for (StepLand.Node node : board.map.nodes) {
                for (StepMap.Step step : node.stands() || node.hangs() || node.dips() ? board.steps.from(node) : Collections.<StepMap.Step>emptyList()) {
                    if (StepPilot.strolls(step)) {
                        continue;
                    }
                    KnownHop asked = step.beside || known.lands(step) ? null : known.asked(step);
                    if (!step.beside && known.lands(step)) {
                        prices.add(new AbstractMap.SimpleEntry<StepMap.Step, Double>(step, -1.0));
                    } else if (asked != null) {
                        prices.add(new AbstractMap.SimpleEntry<StepMap.Step, Double>(step, asked.never ? 1.0e6 : ASKED * asked.asked));
                    }
                }
            }
            knows(pilot);
            pilot.probe.kept = known;
            StepKnown.Root root = known.root(board.start.player);
            System.out.printf("KNOWN roots %d hops landed %d prices %d, start known %b takes %d of %d%n", known.roots.size(), known.landed.size(), prices.size(), root != null, root == null ? 0 : known.gives(root, board), root == null ? 0 : root.ways().size());
        }
    }

    private void knows(StepPilot pilot) {
        prices.forEach(price -> pilot.knows(price.getKey(), price.getValue() < 0.0, price.getValue()));
    }

    synchronized void keeps() {
        if (known == null) {
            return;
        }
        Set<List<Object>> done = new HashSet<List<Object>>();
        Map<List<Object>, StepMap.Step> steps = new HashMap<List<Object>, StepMap.Step>();
        Map<List<Object>, Double> asked = new HashMap<List<Object>, Double>();
        for (Front front : fronts) {
            List<StepArrival> wanted = new ArrayList<StepArrival>();
            if (front.board.last != null) {
                wanted.add(front.board.last);
            }
            wanted.addAll(front.ends.values());
            int all = known.keeps(front.board, wanted);
            System.out.printf("KEEPS %s %d of %d%n", front.name, all, front.board.arrivals().size());
            synchronized (front.board) {
                front.pilot.edges.forEach((key, edge) -> {
                    if (edge.landed) {
                        done.add(key);
                    } else if (edge.turns > 0 && !StepPilot.strolls(edge.step)) {
                        steps.put(key, edge.step);
                        asked.merge(key, (edge.nanos - edge.given) / 1.0e9, Double::sum);
                    }
                });
            }
        }
        steps.forEach((key, step) -> {
            if (!done.contains(key)) {
                known.says(step, asked.get(key));
            }
        });
    }

    private double now() {
        return (System.nanoTime() - began) / 1.0e9;
    }

    private void places(Front from) {
        List<Map.Entry<Double, StepLand.Node>> line = from.pilot.line(from.root).stream().map(leg -> new AbstractMap.SimpleEntry<Double, StepLand.Node>(leg.getKey(), leg.getValue().to)).collect(Collectors.toList());
        System.out.printf("LINE from %s: %d places %.0f ticks to the goal %b%n", from.name, line.size(), line.isEmpty() ? 0.0 : line.get(line.size() - 1).getKey(), !line.isEmpty() && line.get(line.size() - 1).getValue().aim);
        System.out.printf("LINE known roots on it %d%n", known == null ? 0 : line.stream().filter(at -> known.root(at.getValue()) != null).count());
        Set<Integer> rooted = new HashSet<Integer>();
        synchronized (this) {
            fronts.forEach(front -> rooted.add(front.root.part));
        }
        double last = 0.0;
        double all = line.isEmpty() ? 0.0 : line.get(line.size() - 1).getKey();
        for (int i = 0; i < line.size() && fronts.size() <= MOST; i++) {
            double tick = line.get(i).getKey();
            if (rooted.contains(line.get(i).getValue().part)) {
                last = tick;
                continue;
            }
            StepKnown.Root kept = known == null ? null : known.root(line.get(i).getValue());
            if (kept != null && tick - last >= CLOSER * APART) {
                last = tick;
                rooted.add(kept.node.part);
                adds(kept);
                continue;
            }
            if (tick - last < APART * NEAREST) {
                continue;
            }
            Map.Entry<Double, StepLand.Node> best = null;
            FastPlayer stands = null;
            for (int k = i; k < line.size() && line.get(k).getKey() - last < APART * FURTHEST && !rooted.contains(line.get(k).getValue().part); k++) {
                Map.Entry<Double, StepLand.Node> at = line.get(k);
                if (all - at.getKey() > 0.5 * APART && at.getValue().stands() && !at.getValue().slime && (best == null || room(at.getValue()) > room(best.getValue()) + 0.5)) {
                    FastPlayer still = rests(at.getValue());
                    best = still == null ? best : at;
                    stands = still == null ? stands : still;
                }
            }
            if (best != null) {
                last = best.getKey();
                rooted.add(best.getValue().part);
                adds(best.getValue(), stands);
            }
        }
        adds(rooted);
    }

    private void adds(StepKnown.Root kept) {
        adds(kept.node, kept.start.player);
        Front front = fronts.get(fronts.size() - 1);
        System.out.printf("ROOT %s knows %d, takes %d%n", front.name, kept.ways().size(), known.gives(kept, front.board));
    }

    private void adds(Set<Integer> rooted) {
        List<Front> open = new ArrayList<Front>();
        synchronized (this) {
            open.addAll(fronts);
        }
        while (known != null && !open.isEmpty()) {
            Front from = open.remove(0);
            Set<Integer> there = from.board.arrivals().stream().map(at -> at.node.part).collect(Collectors.toSet());
            for (StepKnown.Root kept : known.roots) {
                if (there.contains(kept.node.part) && real.board.steps.plain(kept.node) < from.left && fronts.size() <= MOST_KEPT && rooted.add(kept.node.part)) {
                    adds(known.root(kept.node));
                    open.add(fronts.get(fronts.size() - 1));
                }
            }
        }
        synchronized (this) {
            fronts.forEach(front -> front.seen = 0);
            fronts.forEach(this::links);
        }
    }

    private double room(StepLand.Node node) {
        double[] box = rooms.computeIfAbsent(node.part, part -> {
            double[] out = {node.x, node.x, node.z, node.z};
            for (StepLand.Node one : real.board.map.nodes) {
                if (one.part == part) {
                    out[0] = Math.min(out[0], one.x);
                    out[1] = Math.max(out[1], one.x);
                    out[2] = Math.min(out[2], one.z);
                    out[3] = Math.max(out[3], one.z);
                }
            }
            return out;
        });
        return Math.min(ROOM, Math.hypot(box[1] - box[0], box[3] - box[2]));
    }

    private void adds(StepLand.Node node, FastPlayer still) {
        Front[] out = {null};
        long since = System.nanoTime();
        RouteEngine.Task task = real.board.task.after(still, 0);
        StepBoard board = new StepBoard(task, (keys, yaws) -> {
            out[0].goal = true;
            return true;
        }, real.board.map, node, null, StepSearch.MOST_LEVELS, real.board.workers(), real.board.steps);
        board.presses = real.board.presses == null ? null : real.board.presses.copied(board, route -> {
            out[0].goal = true;
            return true;
        });
        StepPilot pilot = new StepPilot(board, step -> true, fronts.size());
        pilot.probe = real.pilot.probe;
        if (!board.arrivals().contains(board.start)) {
            pilot.puts(board.start);
        }
        knows(pilot);
        out[0] = new Front(String.format("%.0f", board.steps.plain(node)), board, pilot, node);
        synchronized (this) {
            fronts.add(out[0]);
        }
        System.out.printf("ROOT %s room %.1f %.1f %.2f %.1f at %.1f s took %.2f s%n", out[0].name, room(node), node.x, node.height, node.z, now(), (System.nanoTime() - since) / 1.0e9);
    }

    private FastPlayer rests(StepLand.Node node) {
        FastPlayer p = real.board.task.origin();
        Movement189 movement = Movement189.on(real.board.worlds.at(0));
        movement.setPosition(p, node.x, node.height, node.z);
        p.motionX = 0.0;
        p.motionY = -0.0784000015258789;
        p.motionZ = 0.0;
        p.onGround = true;
        p.inWeb = false;
        p.inWater = false;
        p.sprinting = false;
        for (int i = 0; i < STILL; i++) {
            real.board.worlds.tick(movement, p, 0, 0, p.yaw);
        }
        StepLand.Node under = p.onGround && !p.inWeb && !p.inWater ? real.board.ground.under(p, real.board.worlds.at(0)) : null;
        return under != null && under.part == node.part && still(p) && Math.hypot(p.posX - node.x, p.posZ - node.z) < DRIFT ? p : null;
    }

    private static boolean still(FastPlayer p) {
        return p.onGround && p.motionX == 0.0 && p.motionZ == 0.0;
    }

    boolean run() {
        if (!placed && proves()) {
            return true;
        }
        Front front = picks();
        if (front == null) {
            return false;
        }
        long since = System.nanoTime();
        boolean worked = false;
        try {
            Hands hands;
            synchronized (front.hands) {
                hands = front.hands.computeIfAbsent(Thread.currentThread(), k -> new Hands(front.board));
            }
            worked = front.pilot.run(hands.search, hands.webs, hands.runs, hands.swims, hands.kicks, hands.clings);
        } finally {
            synchronized (this) {
                front.busy--;
                front.nanos += System.nanoTime() - since;
                front.idles = !worked;
                links(front);
            }
            joins();
            stands(front);
        }
        return worked;
    }

    private boolean proves() {
        StepMap.Step step;
        boolean plans = false;
        synchronized (this) {
            if (placed || replacing) {
                return false;
            }
            step = doubts.poll();
            if (step == null) {
                if (probing > 0) {
                    return false;
                }
                replacing = plans = true;
            } else {
                probing++;
            }
        }
        if (step != null) {
            try {
                real.pilot.probe.lands(step);
            } finally {
                synchronized (this) {
                    probing--;
                }
            }
            return true;
        }
        try {
            real.pilot.plans();
            List<StepMap.Step> asks = StepPilot.PROBES && now() < PROVES ? asks(real) : Collections.<StepMap.Step>emptyList();
            System.out.printf("PROVES %d hops at %.1f s, known %d, fail %d%n", asks.size(), now(), real.pilot.probe.count(), real.pilot.probe.failed());
            if (asks.isEmpty()) {
                places(real);
            }
            synchronized (this) {
                doubts.addAll(asks);
                placed = asks.isEmpty();
            }
        } finally {
            synchronized (this) {
                replacing = false;
            }
        }
        return true;
    }

    private static List<StepMap.Step> asks(Front front) {
        return front.pilot.line(front.root).stream().map(Map.Entry::getValue).filter(front.pilot.probe::asks).collect(Collectors.toList());
    }

    private void proves(Front front) {
        long until = System.nanoTime() + PROVE_NANOS;
        List<StepMap.Step> asks;
        do {
            front.pilot.plans();
            asks = StepPilot.PROBES ? asks(front) : Collections.<StepMap.Step>emptyList();
            for (int i = 0; i < asks.size() && System.nanoTime() < until; i++) {
                real.pilot.probe.lands(asks.get(i));
            }
        } while (!asks.isEmpty() && System.nanoTime() < until);
    }

    private synchronized Front picks() {
        Front best = null;
        double least = Double.MAX_VALUE;
        double all = 0.0;
        for (Front front : fronts) {
            all += front.nanos + 2.0e8 * front.busy;
        }
        if (!real.idles && !real.through() && real.nanos + 2.0e8 * real.busy < SHARE * all) {
            real.busy++;
            return real;
        }
        for (Front front : fronts) {
            boolean waits = front.through();
            if (waits && front != real) {
                continue;
            }
            double weight = front != real ? front.dead ? 0.1 : front.stale ? 0.15 : 1.0 : waits ? 0.5 : REAL;
            double score = (front.nanos + 2.0e8 * front.busy + (front.idles ? 1.0e9 : 0.0)) / weight;
            if (score < least) {
                least = score;
                best = front;
            }
        }
        if (best != null) {
            best.busy++;
        }
        return best;
    }

    private void links(Front front) {
        List<StepArrival> all = front.board.arrivals();
        for (; front.seen < all.size(); front.seen++) {
            StepArrival at = all.get(front.seen);
            double left = front.board.steps.plain(at.node);
            if (left < front.closest - NEARER) {
                front.closest = left;
                front.movedAt = front.nanos;
                front.stale = false;
                front.dead = false;
            }
            for (Front next : at.node.stands() ? fronts : Collections.<Front>emptyList()) {
                if (next.root.part != at.node.part || next.left >= front.left) {
                    continue;
                }
                if (front == real && next.come.size() < COME) {
                    next.come.add(at);
                }
                if (front.ends.putIfAbsent(next, at) == null) {
                    front.stale = false;
                    System.out.printf("LINK %s > %s after %.1f s, own work %.1f s%n", front.name, next.name, now(), front.nanos / 1.0e9);
                }
            }
        }
        if (front.goal && front.linkedAt == 0.0) {
            front.linkedAt = now();
            System.out.printf("LINK %s > goal after %.1f s, own work %.1f s%n", front.name, now(), front.nanos / 1.0e9);
        }
    }

    private void stands(Front front) {
        Front before;
        List<Front> all;
        synchronized (this) {
            if (front == real || front.through() || front.stale || front.told || front.nanos - front.movedAt < STALE_NANOS || replacing) {
                return;
            }
            replacing = true;
            front.movedAt = front.nanos;
            front.stale = front.told = true;
            front.dead = front.closest > front.left - APART * 0.25;
            all = fronts.stream().filter(one -> one.left > front.left).collect(Collectors.toList());
            before = all.stream().min(Comparator.comparingDouble(one -> one.left)).orElse(real);
        }
        try {
            if (front.dead) {
                System.out.printf("DEAD %s at %.1f s room %.1f%n  WORST %s%n", front.name, now(), room(front.root), front.pilot.worst(4));
                return;
            }
            all.forEach(one -> one.pilot.dears(front.root.part, DEAR));
            System.out.printf("STALE %s at %.1f s, closest %.0f, new way from %s%n", front.name, now(), front.closest, before.name);
            System.out.println("  WORST " + front.pilot.worst(4));
            proves(before);
            places(before);
        } finally {
            synchronized (this) {
                replacing = false;
            }
        }
    }

    private void joins() {
        while (true) {
            Front next = null;
            StepArrival from = null;
            synchronized (this) {
                for (int i = fronts.size() - 1; i > 0 && from == null && !joining; i--) {
                    next = fronts.get(i);
                    from = next.through() && !next.joined && !next.come.isEmpty() ? next.come.remove(0) : null;
                }
                if (joining || from == null) {
                    return;
                }
                joining = true;
            }
            try {
                StepArrival at = parks(from, next);
                System.out.printf("JOIN %s: parked %b at %.1f s%n", next.name, at != null, now());
                next.joined = at != null && replays(at, next, next.goal ? next.board.last : next.ends.get(next.next())) != null;
            } finally {
                synchronized (this) {
                    joining = false;
                    links(real);
                }
            }
        }
    }

    private StepArrival replays(StepArrival from, Front front, StepArrival end) {
        List<StepArrival> way = new ArrayList<StepArrival>();
        for (StepArrival at = end; at != null && at.before != null; at = at.before) {
            way.add(at);
        }
        Collections.reverse(way);
        StepArrival at = from;
        int chains = 0;
        for (int done = 0; done < way.size(); ) {
            StepArrival known = way.get(done);
            StepArrival next = replays(at, known);
            if (next != null) {
                real.board.takes(next);
                at = next;
                done++;
                continue;
            }
            int on = 0;
            StepArrival back = at;
            for (int k = 0; k <= Math.min(CHAIN_BACK, done) && on == 0; k++, back = back.before) {
                for (int n = 1; n <= CHAIN_ON && done + n <= way.size() && on == 0; n++) {
                    List<StepArrival> chain = way.subList(done - k, done + n);
                    if (chain.stream().anyMatch(one -> !one.clicks.isEmpty())) {
                        break;
                    }
                    List<StepLand.Node> over = chain.subList(0, chain.size() - 1).stream().map(one -> one.node).collect(Collectors.toList());
                    StepLand.Node to = chain.get(chain.size() - 1).node;
                    List<StepArrival> found = real.board.back.chained(back, over, to, real.pilot.goal(to), HopChain.ROUNDS, CHAIN_NANOS);
                    for (StepArrival one : found) {
                        real.board.takes(one);
                        at = one;
                    }
                    on = found.isEmpty() ? 0 : n;
                }
            }
            if (on == 0) {
                System.out.printf("JOIN %s breaks at landing %d of %d, %s %.1f %.2f %.1f > %s %.1f %.2f %.1f, clicks %d, off before %.6f, chains %d%n", front.name, done, way.size(), known.before.node.kind, known.before.node.x, known.before.node.height, known.before.node.z, known.node.kind, known.node.x, known.node.height, known.node.z, known.clicks.size(), Math.hypot(at.player.posX - known.before.player.posX, at.player.posZ - known.before.player.posZ), chains);
                return null;
            }
            chains++;
            done += on;
        }
        System.out.printf("JOIN %s done, %d landings, %d chains, tick %d at %.1f s%n", front.name, way.size(), chains, at.tick, now());
        return at;
    }

    private StepArrival replays(StepArrival at, StepArrival known) {
        float[] yaws = FacingTurn.turned(at.player.yaw, known.yaws);
        int shift = at.tick - known.before.tick;
        List<StepPresser.Click> clicks = known.clicks.stream().map(click -> new StepPresser.Click(click.blocks, click.tick + shift)).collect(Collectors.toList());
        StepWorlds worlds = real.board.worlds(at).clicked(at.tick, known.keys.length + SHUTS, clicks);
        FastPlayer p = worlds.plays(at, known.keys, yaws);
        double off = Math.hypot(p.posX - known.player.posX, p.posZ - known.player.posZ) + Math.abs(p.posY - known.player.posY);
        StepLand.Node node = known.node;
        if (off > DRIFT && node.stands() && p.onGround) {
            StepLand.Node under = real.board.ground.under(p, worlds.at(at.tick + known.keys.length - 1));
            node = under != null && under.part == node.part ? under : null;
        } else if (off > DRIFT) {
            node = null;
        }
        if (node == null || p.onGround != known.player.onGround) {
            return null;
        }
        StepArrival next = new StepArrival(at, node, p, known.keys, yaws);
        if (!clicks.isEmpty()) {
            next.worlds = worlds;
            next.clicks = clicks;
        }
        next.laid = true;
        return next;
    }

    private StepArrival parks(StepArrival from, Front front) {
        FastPlayer goal = front.board.start.player;
        List<StepArrival> starts = new ArrayList<StepArrival>();
        starts.add(from);
        new StepStroll(real.board, from, front.root, new double[]{goal.posX, goal.posZ}, 1L).lands(starts, TAPS);
        for (StepArrival start : starts) {
            StepArrival out = parks(start, goal, front.root);
            if (out != null) {
                return out;
            }
        }
        return null;
    }

    private StepArrival parks(StepArrival from, FastPlayer goal, StepLand.Node node) {
        StepWorlds worlds = real.board.worlds(from);
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        FastPlayer p = from.player.copy();
        int[] keys = new int[PARKS + 2 * SHUTS];
        float[] yaws = new float[keys.length];
        int tick = 0;
        while (tick < PARKS && !(still(p) && Math.hypot(p.posX - goal.posX, p.posZ - goal.posZ) < SPOT)) {
            double least = Double.MAX_VALUE;
            float yaw = p.yaw;
            int key = 0;
            for (int i = 0; i <= 2 * HEADINGS; i++) {
                int tryKey = i == 0 ? 0 : i <= HEADINGS ? FastMovement.W : FastMovement.W | FastMovement.SNEAK;
                float tryYaw = i == 0 ? p.yaw : 360.0F * (i % HEADINGS) / HEADINGS;
                FastPlayer q = p.copy();
                worlds.tick(movement, q, from.tick + tick, tryKey, tryYaw);
                for (int k = 1; k < SETTLES; k++) {
                    worlds.tick(movement, q, from.tick + tick + k, 0, tryYaw);
                }
                double off = Math.hypot(q.posX - goal.posX, q.posZ - goal.posZ) + 100.0 * Math.abs(q.posY - goal.posY);
                if (off < least - 1.0e-9) {
                    least = off;
                    key = tryKey;
                    yaw = tryYaw;
                }
            }
            keys[tick] = key;
            yaws[tick] = yaw;
            worlds.tick(movement, p, from.tick + tick, key, yaw);
            tick++;
        }
        for (int round = 0; round < TAPS && tick < PARKS + SHUTS && Math.hypot(p.posX - goal.posX, p.posZ - goal.posZ) > EXACT; round++) {
            float[] pair = pair(worlds, movement, p, from.tick + tick, goal);
            for (float yaw : pair) {
                tick = taps(worlds, movement, p, from.tick, keys, yaws, tick, yaw);
            }
        }
        double off = Math.hypot(p.posX - goal.posX, p.posZ - goal.posZ);
        while (tick < keys.length && worlds.changes(from.tick + tick)) {
            yaws[tick] = p.yaw;
            worlds.tick(movement, p, from.tick + tick, 0, p.yaw);
            tick++;
        }
        if (!still(p) || off > DRIFT || Math.abs(p.posY - goal.posY) > 1.0e-6) {
            System.out.printf("PARK misses by %.5f height %.3f still %b after %d ticks%n", off, p.posY - goal.posY, still(p), tick);
            return null;
        }
        System.out.printf("PARK off %.7f after %d ticks%n", off, tick);
        StepArrival out = new StepArrival(from, node, p, Arrays.copyOf(keys, tick), Arrays.copyOf(yaws, tick));
        out.laid = false;
        return out;
    }

    private static float[] pair(StepWorlds worlds, Movement189 movement, FastPlayer from, int tick, FastPlayer goal) {
        double[][] moves = new double[SPREAD][];
        FastPlayer p = new FastPlayer();
        for (int i = 0; i < SPREAD; i++) {
            p.copyFrom(from);
            taps(worlds, movement, p, tick, null, null, 0, 360.0F * i / SPREAD);
            moves[i] = new double[]{p.posX - from.posX, p.posZ - from.posZ};
        }
        double x = goal.posX - from.posX;
        double z = goal.posZ - from.posZ;
        float[] out = {0.0F, 0.0F};
        double least = Double.MAX_VALUE;
        for (int i = 0; i < SPREAD; i++) {
            for (int k = i; k < SPREAD; k++) {
                double off = Math.hypot(moves[i][0] + moves[k][0] - x, moves[i][1] + moves[k][1] - z);
                if (off < least) {
                    least = off;
                    out = new float[]{360.0F * i / SPREAD, 360.0F * k / SPREAD};
                }
            }
        }
        least = off(worlds, movement, from, p, tick, out, goal);
        for (float turn = 360.0F / SPREAD; turn > FINEST; turn *= 0.5F) {
            for (int side = 0; side < 8; side++) {
                float[] next = {out[0] + turn * SIDES[side][0], out[1] + turn * SIDES[side][1]};
                double off = off(worlds, movement, from, p, tick, next, goal);
                if (off < least) {
                    least = off;
                    out = next;
                }
            }
        }
        return out;
    }

    private static double off(StepWorlds worlds, Movement189 movement, FastPlayer from, FastPlayer p, int tick, float[] pair, FastPlayer goal) {
        p.copyFrom(from);
        int at = taps(worlds, movement, p, tick, null, null, 0, pair[0]);
        taps(worlds, movement, p, tick, null, null, at, pair[1]);
        return Math.hypot(p.posX - goal.posX, p.posZ - goal.posZ);
    }

    private static int taps(StepWorlds worlds, Movement189 movement, FastPlayer p, int since, int[] keys, float[] yaws, int tick, float yaw) {
        for (int i = 0; i < SETTLES; i++) {
            int key = i == 0 ? FastMovement.W | FastMovement.SNEAK : 0;
            if (keys != null) {
                keys[tick] = key;
                yaws[tick] = yaw;
            }
            worlds.tick(movement, p, since + tick, key, yaw);
            tick++;
        }
        return tick;
    }

    String shows() {
        StringBuilder out = new StringBuilder();
        synchronized (this) {
            for (Front front : fronts) {
                out.append(String.format("   F %s %s%s work %.1f s places %d nearest %.0f arrivals %d%n", front.name, front.goal ? "goal" : front.next() == null ? front.stale ? "stale" : "open" : "> " + front.next().name, front.linkedAt > 0.0 ? String.format(" at %.0f s", front.linkedAt) : "", front.nanos / 1.0e9, front.pilot.pools.size(), Math.min(1.0e6, front.pilot.nearest), front.board.arrivals().size()));
            }
        }
        return out.toString();
    }
}
