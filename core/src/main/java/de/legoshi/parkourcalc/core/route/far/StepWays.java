package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class StepWays {

    private static final double NEVER = StepMap.NEVER;
    private static final int[] BACK = {0, 0, 0, 0, 0, 0, 1, 0, 1};
    private static final double[] SECONDS = {0.006, 0.015, 0.04, 0.1, 0.25, 0.5, 0.6, 1.0, 1.5};
    private static final double[] CHANCES = {0.4, 0.2, 0.15, 0.1, 0.08, 0.06, 0.04, 0.04, 0.03};
    private static final double[] SURER = {0.6, 0.5, 0.5, 0.5, 0.4, 0.3, 0.05, 0.2, 0.05};
    private static final double LONGER = 1.5;
    private static final double MOST_SECONDS = 0.5;
    private static final double HOPE = 0.4;
    private static final int UNTRIED = 4;
    private static final int PART = 60;
    private static final double FIRST_SHARE = 0.01;
    private static final double LIKELY = 20.0;
    private static final double SPREAD = 3.0;
    private static final double LEAST_GAIN = 0.05;
    private static final double AGAIN = 0.2;
    private static final double WASTED = 0.3;
    private static final double ASKED = 0.85;
    private static final double LOOP = 0.3;
    private static final double LATE = 0.5;
    private static final double LATE_FURTHER = 0.85;
    private static final double FURTHER = 0.03;
    private static final int LATER = 2;
    private static final int GUESSES = 1;
    private static final int TIGHTENS = 8;
    private static final int SPENT = 1000;
    private static final int MOST_THERE = 20;
    private static final int MOST_WAITING = 40;
    private static final long MOST_OPEN = 300_000L;
    private static final double SHARE = 10.0;
    private static final double LIKE = 1.0e-3;
    private static final long IDLE_MILLIS = 20L;

    public static final class Way {
        final int[] keys;
        final float[] yaws;
        final FastPlayer[] states;
        final Way behind;
        final FastWorld[] behindWorlds;

        public Way(int[] keys, float[] yaws, FastPlayer[] states) {
            this.keys = keys;
            this.yaws = yaws;
            this.states = states;
            behind = null;
            behindWorlds = null;
        }

        public Way(Way way, Way behind, FastWorld[] behindWorlds) {
            keys = way.keys;
            yaws = way.yaws;
            states = way.states;
            this.behind = behind;
            this.behindWorlds = behindWorlds;
        }

        public int ticks() {
            return keys.length;
        }

        public FastPlayer[] states() {
            return states;
        }
    }

    private static final class Job {
        private final StepArrival from;
        private final WayEdge edge;
        private final int level;
        private final int most;
        private final double seconds;
        private final double worth;

        private Job(StepArrival from, WayEdge edge, int level, int most, double seconds, double worth) {
            this.from = from;
            this.edge = edge;
            this.level = level;
            this.most = most;
            this.seconds = seconds;
            this.worth = worth;
        }
    }

    private final RouteEngine.Task task;
    private final Supplier<Way> now;
    private final RouteEngine.Found found;
    private final FastWorld world;
    private final HopScenes scenes;
    private final WayShapes shapes;
    private final Map<Object, StepLand.Node> places = new HashMap<Object, StepLand.Node>();
    private final long mostOpen;
    private final StepLand land;
    private final StepGround ground;
    private final StepMap steps;
    private final StepArrival start;
    private final WayLines chains;
    private final WayChains wide;
    private final WaySteps far;
    private final Map<StepLand.Node, List<WayEdge>> edges = new HashMap<StepLand.Node, List<WayEdge>>();
    private final Map<StepLand.Node, List<WayEdge>> into = new HashMap<StepLand.Node, List<WayEdge>>();
    private final Map<StepLand.Node, List<StepArrival>> at = new HashMap<StepLand.Node, List<StepArrival>>();
    final Map<StepLand.Node, Integer> line = new HashMap<StepLand.Node, Integer>();
    final Map<Integer, StepArrival> landings = new HashMap<Integer, StepArrival>();
    private final Map<List<Object>, WayAsk> open = new LinkedHashMap<List<Object>, WayAsk>();
    private final Set<List<Object>> tightened = new HashSet<List<Object>>();
    private final ArrayDeque<Job> waiting = new ArrayDeque<Job>();
    private final Map<Integer, Double> spent = new HashMap<Integer, Double>();
    double[] left;
    private double[][] near;
    private boolean stale;
    Way way;
    WayEnds ends;
    private int busy;
    private int shaped;
    private long looked;
    private long looking;

    public StepWays(RouteEngine.Task task, HopScenes scenes, Supplier<Way> now, RouteEngine.Found found, int sharers) {
        this(task, scenes, now, found, sharers, new WayShapes());
    }

    public StepWays(RouteEngine.Task task, HopScenes scenes, Supplier<Way> now, RouteEngine.Found found, int sharers, WayShapes shapes) {
        this.task = task;
        this.shapes = shapes;
        mostOpen = MOST_OPEN / sharers;
        this.scenes = scenes;
        this.now = now;
        this.found = found;
        world = task.world;
        land = new StepLand(world, null, task.origin(), task.goal.region(), task::over);
        steps = new StepMap(land, task.goal.region());
        land.soaks.rests();
        ground = new StepGround(land, true);
        start = new StepArrival(land.start, task.origin());
        start.player.follows = false;
        chains = new WayLines(world, scenes, this::goal, task::over, shapes.kept);
        wide = new WayChains(this, scenes, task, found);
        far = new WaySteps(this, task);
        for (StepLand.Node node : land.nodes) {
            if (node.near) {
                places.putIfAbsent(WayShapes.place(node), node);
                edges(node);
            }
        }
    }

    public void search() {
        List<Thread> crew = new ArrayList<Thread>();
        for (int i = 1; i < task.threads; i++) {
            crew.add(task.beside(this::work));
        }
        work();
        for (Thread thread : crew) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public StepWays withChainsSoon() {
        wide.soon();
        return this;
    }

    public synchronized double hope() {
        return waiting.isEmpty() ? 0.0 : waiting.peek().worth;
    }

    public void work() {
        work(task::over);
    }

    public void work(BooleanSupplier over) {
        if (land.aims.isEmpty()) {
            return;
        }
        for (Job job = begins(over); job != null; job = begins(over)) {
            for (WayChains.Chain chain = chained(); chain != null; chain = over.getAsBoolean() ? null : chained()) {
                wide.solves(chain);
            }
            for (WaySteps.Stretch stretch = stretched(); stretch != null; stretch = over.getAsBoolean() ? null : stretched()) {
                far.solves(stretch);
            }
            long began = StepClock.nanos();
            try {
                asks(job);
            } finally {
                ends(job, (StepClock.nanos() - began) / 1.0e9);
            }
        }
    }

    private synchronized WayChains.Chain chained() {
        return left == null ? null : wide.next();
    }

    private synchronized Job begins(BooleanSupplier over) {
        while (!over.getAsBoolean()) {
            looks(now.get());
            Job job = next();
            if (job != null) {
                busy++;
                job.from.notes().busy.add(job.edge.to.id);
                job.edge.asks(job.from.tick);
                return job;
            }
            if (busy == 0) {
                return null;
            }
            try {
                wait(IDLE_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    private synchronized void ends(Job job, double seconds) {
        busy--;
        wide.asks(seconds);
        far.asks(seconds);
        spent.merge(job.from.tick / PART, seconds, Double::sum);
        job.from.notes().busy.remove(job.edge.to.id);
        job.from.notes().levels.merge(job.edge.to.id, job.level + 1, Math::max);
        notifyAll();
    }

    void looks() {
        looks(now.get());
    }

    synchronized void readies() {
        looks();
        if (left == null) {
            plans();
        }
    }

    private void looks(Way next) {
        if (next == way || way != null && Arrays.equals(way.keys, next.keys) && Arrays.equals(way.yaws, next.yaws)) {
            return;
        }
        way = next;
        ends = new WayEnds(scenes, world, task.goal, way);
        line.clear();
        landings.clear();
        landings.put(0, start);
        puts(start);
        for (StepArrival to : hops(start, way, land.aims.get(0))) {
            WayEdge edge = edge(to.before.node, to.node, to.keys.length);
            edge.takes(to.keys.length);
            edge.shows(Collections.singletonList(to));
            line.put(to.node, to.tick);
            landings.put(to.tick, to);
            puts(to);
        }
        stale = true;
    }

    private List<StepArrival> hops(StepArrival start, Way way, StepLand.Node end) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepArrival from = start;
        int since = 0;
        boolean air = false;
        for (int t = 1; t < way.states.length; t++) {
            boolean last = t == way.keys.length;
            StepLand.Node node = last ? end : ground.touched(way.states[t - 1], way.states[t], world);
            if (node != null && (last || node != from.node && (air || node.part != from.node.part) && !(node.hangs() && from.node.hangs()))) {
                from = new StepArrival(from, node, way.states[t], Arrays.copyOfRange(way.keys, since, t), Arrays.copyOfRange(way.yaws, since, t));
                out.add(from);
                since = t;
            }
            air = node == null;
        }
        return out;
    }

    List<StepArrival> lands(StepArrival landing) {
        FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, landing.before.player, landing.keys, landing.yaws);
        List<StepArrival> out = hops(landing.before, new Way(landing.keys, landing.yaws, states), landing.node);
        lands(out);
        return out;
    }

    private synchronized WaySteps.Stretch stretched() {
        return left == null ? null : far.next();
    }

    double[] plain(StepLand.Node from, double most) {
        double[] out = new double[land.nodes.size()];
        Arrays.fill(out, NEVER);
        PriorityQueue<double[]> next = new PriorityQueue<double[]>(Comparator.comparingDouble((double[] one) -> one[0]));
        spreads(out, next, from, 0.0);
        while (!next.isEmpty()) {
            double[] one = next.poll();
            for (WayEdge edge : one[0] > out[(int) one[1]] || one[0] > most ? Collections.<WayEdge>emptyList() : edges(land.nodes.get((int) one[1]))) {
                spreads(out, next, edge.to, one[0] + edge.least());
            }
        }
        return out;
    }

    private WayEdge edge(StepLand.Node from, StepLand.Node to, int ticks) {
        WayEdge edge = edge(from, to);
        return edge == null ? adds(from, to, ticks) : edge;
    }

    WayEdge edge(StepLand.Node from, StepLand.Node to) {
        for (WayEdge edge : edges(from)) {
            if (edge.to == to) {
                return edge;
            }
        }
        return null;
    }

    private WayEdge adds(StepLand.Node from, StepLand.Node to, int ticks) {
        WayEdge edge = new WayEdge(from, to, ticks, shapes);
        edges.get(from).add(edge);
        into.computeIfAbsent(to, node -> new ArrayList<WayEdge>()).add(edge);
        return edge;
    }

    List<WayEdge> edges(StepLand.Node node) {
        if (edges.putIfAbsent(node, new ArrayList<WayEdge>()) == null && node.near) {
            for (StepMap.Step step : steps.from(node)) {
                if (step.to != node && !step.beside && step.to.near) {
                    adds(node, step.to, step.ticks);
                }
            }
        }
        return edges.get(node);
    }

    private double[][] nears() {
        double[][] out = new double[UNTRIED + 1][];
        out[0] = spreads(true);
        for (int i = 1; i < out.length; i++) {
            out[i] = out[i - 1].clone();
            PriorityQueue<double[]> next = new PriorityQueue<double[]>(Comparator.comparingDouble((double[] one) -> one[0]));
            for (List<WayEdge> all : edges.values()) {
                for (WayEdge edge : all) {
                    if (!edge.isKnown() && !edge.isUnlikely() && out[i - 1][edge.to.id] < NEVER) {
                        spreads(out[i], next, edge.from, out[i - 1][edge.to.id] + edge.cost());
                    }
                }
            }
            spreads(out[i], next, true);
        }
        return out;
    }

    private double[] spreads(boolean known) {
        double[] out = new double[land.nodes.size()];
        Arrays.fill(out, NEVER);
        PriorityQueue<double[]> next = new PriorityQueue<double[]>(Comparator.comparingDouble((double[] one) -> one[0]));
        for (StepLand.Node aim : land.aims) {
            spreads(out, next, aim, 0.0);
        }
        for (Map.Entry<StepLand.Node, Integer> there : line.entrySet()) {
            spreads(out, next, there.getKey(), way.keys.length - there.getValue());
        }
        spreads(out, next, known);
        return out;
    }

    private void spreads(double[] out, PriorityQueue<double[]> next, boolean known) {
        while (!next.isEmpty()) {
            double[] one = next.poll();
            StepLand.Node node = land.nodes.get((int) one[1]);
            for (WayEdge edge : one[0] > out[node.id] ? Collections.<WayEdge>emptyList() : into.getOrDefault(node, Collections.<WayEdge>emptyList())) {
                spreads(out, next, edge.from, one[0] + (known ? edge.real() : edge.cost()));
            }
        }
    }

    private static void spreads(double[] out, PriorityQueue<double[]> next, StepLand.Node node, double ticks) {
        if (ticks < out[node.id]) {
            out[node.id] = ticks;
            next.add(new double[]{ticks, node.id});
        }
    }

    private Job next() {
        Job next = System.nanoTime() - looked > SHARE * looking ? null : waiting.poll();
        while (next != null && !isOpen(next)) {
            next = waiting.poll();
        }
        if (next != null) {
            return next;
        }
        long began = System.nanoTime();
        plans();
        waiting.clear();
        waiting.addAll(jobs());
        looked = System.nanoTime();
        looking = looked - began;
        return waiting.poll();
    }

    private void plans() {
        learns();
        if (stale) {
            left = spreads(false);
            near = nears();
            stale = false;
        }
    }

    private void learns() {
        List<WayShape> fresh = shapes.since(shaped);
        shaped += fresh.size();
        for (WayShape shape : fresh) {
            StepLand.Node from = places.get(shape.from);
            StepLand.Node to = places.get(shape.to);
            for (WayEdge edge : from == null || to == null ? Collections.<WayEdge>emptyList() : edges.getOrDefault(from, Collections.<WayEdge>emptyList())) {
                if (edge.to == to) {
                    edge.learns(shape);
                    stale = true;
                }
            }
        }
    }

    private boolean isOpen(Job job) {
        int to = job.edge.to.id;
        return !job.from.notes().busy.contains(to) && job.level >= job.from.notes().levels.getOrDefault(to, 0) && job.from.tick + job.edge.least() + left[to] < way.keys.length;
    }

    private List<Job> jobs() {
        List<Job> out = new ArrayList<Job>();
        for (List<StepArrival> there : at.values()) {
            StepArrival soonest = Collections.min(there, Comparator.comparingInt((StepArrival one) -> one.tick));
            for (StepArrival from : there) {
                for (WayEdge edge : edges(from.node)) {
                    Job job = job(from, edge, soonest);
                    if (job != null) {
                        out.add(job);
                    }
                }
            }
        }
        out.sort(Comparator.comparingDouble((Job one) -> -one.worth));
        return shared(out);
    }

    private List<Job> shared(List<Job> jobs) {
        Map<Integer, ArrayDeque<Job>> parts = new HashMap<Integer, ArrayDeque<Job>>();
        jobs.forEach(job -> parts.computeIfAbsent(job.from.tick / PART, part -> new ArrayDeque<Job>()).add(job));
        Map<Integer, Double> planned = new HashMap<Integer, Double>(spent);
        List<Job> out = new ArrayList<Job>();
        while (!parts.isEmpty() && out.size() < MOST_WAITING) {
            int part = Collections.min(parts.keySet(), Comparator.comparingDouble((Integer one) -> (FIRST_SHARE + planned.getOrDefault(one, 0.0)) / parts.get(one).peek().worth));
            Job job = parts.get(part).poll();
            out.add(job);
            planned.merge(part, job.seconds, Double::sum);
            if (parts.get(part).isEmpty()) {
                parts.remove(part);
            }
        }
        return out;
    }

    private Job job(StepArrival from, WayEdge edge, StepArrival soonest) {
        int to = edge.to.id;
        int level = from.notes().levels.getOrDefault(to, 0);
        double room = way.keys.length - from.tick;
        if (level >= BACK.length || from.notes().busy.contains(to) || edge.least() + left[to] >= room) {
            return null;
        }
        int possible = from.notes().possible.getOrDefault(to, 0);
        double gain = gain(room - Math.max(edge.cost(), possible), to);
        int most = (int) (room - left[to]) + (edge.to.aim ? -1 : LATER);
        if (gain <= LEAST_GAIN || possible > most) {
            return null;
        }
        double seconds = BACK[level] == 0 ? Math.max(SECONDS[level], Math.min(MOST_SECONDS, LONGER * edge.took())) : SECONDS[level];
        double chance = (edge.isKnown() ? SURER[level] : CHANCES[level] / (1.0 + edge.wasted() / WASTED)) * Math.pow(ASKED, edge.asked(from.tick)) * edge.chance(from.player, level)
                * Math.pow(edge.gap(from.player) < edge.gap(soonest.player) - FURTHER ? LATE_FURTHER : LATE, from.tick - soonest.tick)
                * (visits(from, edge.to) ? LOOP : 1.0) * (from.notes().caught.containsKey(to) ? AGAIN : 1.0);
        return new Job(from, edge, level, Math.min(most, edge.most(possible)), seconds, gain * chance / seconds);
    }

    private double gain(double room, int to) {
        double hope = 1.0;
        double gain = 0.0;
        for (double[] ticks : near) {
            gain = Math.max(gain, hope * gain(room - ticks[to]));
            hope *= HOPE;
        }
        return Math.max(gain, hope * gain(room - left[to]));
    }

    private static double gain(double ticks) {
        return LIKELY * Math.log1p(SPREAD * Math.log1p(Math.exp(ticks / SPREAD)) / LIKELY);
    }

    private static boolean visits(StepArrival from, StepLand.Node node) {
        for (StepArrival one = from; one != null; one = one.before) {
            if (one.node == node) {
                return true;
            }
        }
        return false;
    }

    private void asks(Job job) {
        if (BACK[job.level] > 0) {
            searches(job, job.from.before);
            return;
        }
        if (job.level >= GUESSES || job.edge.isMissed()) {
            chains.guesses(job.edge, job.from.player);
        }
        chains.falls(job.edge, job.from.player);
        if (isFresh(job.from, job.edge)) {
            StepArrival like = chains.like(job.from, job.edge, job.most);
            List<StepArrival> chain = like != null ? Collections.singletonList(like) : chains.joins(job.from, job.edge, job.most);
            if (!chain.isEmpty()) {
                caught(job);
                lands(chain);
                return;
            }
        }
        searches(job, job.from);
    }

    private static boolean isFresh(StepArrival from, WayEdge edge) {
        int known = edge.known();
        Integer had = from.notes().liked.put(edge.to.id, known);
        return known > (had == null ? 0 : had);
    }

    private synchronized void caught(Job job) {
        job.from.notes().caught.put(job.edge.to.id, 1);
    }

    private void searches(Job job, StepArrival from) {
        int lead = from == null ? 0 : job.from.tick - from.tick;
        if (from == null || job.most + lead > WayLines.LONGEST) {
            return;
        }
        List<Object> key = Arrays.<Object>asList(from, job.edge, lead);
        WayAsk ask;
        synchronized (open) {
            ask = open.remove(key);
        }
        ask = ask == null ? new WayAsk(world, scenes, from, job.edge.to, goal(job.edge.to), job.most + lead, task::over) : ask;
        long began = StepClock.nanos();
        boolean isSpent = ask.run(job.seconds);
        double seconds = (StepClock.nanos() - began) / 1.0e9;
        if (!isSpent) {
            keeps(key, ask);
        }
        told(job, ask, lead, isSpent, seconds);
        for (StepArrival landing : ask.fresh) {
            lands(Collections.singletonList(landing));
        }
    }

    private void keeps(List<Object> key, WayAsk ask) {
        synchronized (open) {
            open.put(key, ask);
            long size = open.values().stream().mapToLong(WayAsk::size).sum();
            Iterator<WayAsk> old = open.values().iterator();
            while (size > HeapFloor.room(mostOpen) && old.hasNext()) {
                size -= old.next().size();
                old.remove();
            }
        }
    }

    private synchronized void told(Job job, WayAsk ask, int lead, boolean isSpent, double seconds) {
        WayEdge edge = job.edge;
        FastPlayer player = job.from.player;
        if (lead == 0) {
            job.from.notes().possible.merge(edge.to.id, isSpent && ask.all.isEmpty() ? SPENT : ask.possible(), Math::max);
        }
        if (ask.fresh.isEmpty()) {
            edge.misses(seconds);
        } else {
            job.from.notes().caught.put(edge.to.id, 1);
        }
        if (lead == 0 && ask.all.isEmpty()) {
            edge.misses(player, job.level, isSpent ? job.most + 1 : ask.possible());
        } else if (lead == 0 && !ask.fresh.isEmpty()) {
            edge.lands(player, ask.first());
            edge.shows(ask.fresh.subList(0, 1));
        }
        stale = true;
    }

    void offers(int tick, FastPlayer there, List<int[]> keys, List<float[]> yaws) {
        StepArrival from;
        synchronized (this) {
            readies();
            from = landings.get(tick);
        }
        if (from == null || !from.player.isAt(there)) {
            return;
        }
        List<StepArrival> chain = new ArrayList<StepArrival>();
        int[] hop = new int[0];
        float[] facings = new float[0];
        for (int i = 0; i < keys.size(); i++) {
            hop = StepShortcuts.joined(hop, keys.get(i));
            facings = StepShortcuts.joined(facings, yaws.get(i));
            FastPlayer end = ModelReplay.states(new FastWorld[]{world}, 0, from.player, hop, facings)[hop.length];
            StepLand.Node node = i == keys.size() - 1 && StepWorlds.on(end, task.goal) ? land.aims.get(0) : ground.under(end, world);
            if (node == null || node == from.node) {
                continue;
            }
            from = new StepArrival(from, node, end, hop, facings);
            chain.add(from);
            hop = new int[0];
            facings = new float[0];
        }
        if (!chain.isEmpty()) {
            lands(chain);
        }
    }

    private void lands(List<StepArrival> chain) {
        List<StepArrival> next = chain;
        for (int i = 0; i <= TIGHTENS && !next.isEmpty(); i++) {
            boolean isNew = false;
            for (StepArrival landing : next) {
                isNew = puts(landing) || landing.node.aim;
                if (isNew) {
                    rejoins(landing);
                }
            }
            next = isNew && i < TIGHTENS ? tightens(next.get(next.size() - 1)) : Collections.<StepArrival>emptyList();
        }
    }

    private List<StepArrival> tightens(StepArrival landing) {
        List<StepArrival> hops = WayLines.tightened(landing);
        synchronized (this) {
            if (hops.size() < 2 || landing.tick + left[landing.node.id] >= way.keys.length + SPREAD || !tightened.add(Arrays.<Object>asList(hops.get(0).before, landing.node, landing.tick))) {
                return Collections.emptyList();
            }
        }
        return chains.tightens(hops);
    }

    boolean returns(StepArrival landing, BooleanSupplier over) {
        WayEnds rest;
        Integer to;
        synchronized (this) {
            looks(now.get());
            rest = ends;
            to = line.get(landing.node);
        }
        return to != null && to > landing.tick && rest.returns(landing, to, over, found);
    }

    private void rejoins(StepArrival landing) {
        if (landing.node.aim) {
            if (StepWorlds.on(landing.player, task.goal)) {
                found.take(landing.allKeys(), landing.allYaws());
            }
            return;
        }
        WayEnds rest;
        Integer to;
        synchronized (this) {
            looks(now.get());
            rest = ends;
            to = line.get(landing.node);
        }
        if (to != null && to > landing.tick) {
            rest.rejoins(landing, to, task::over, found);
        }
    }

    HopGoal goal(StepLand.Node node) {
        return node.hangs() ? StepTrial.holding(node) : node.swims() ? StepTrial.boost(node) : node.dips() ? StepTrial.dip(ground.goal(node), node)
                : StepTrial.on(node.aim ? task.goal : ground.goal(node), node);
    }

    private static boolean isLike(StepArrival known, StepArrival next) {
        FastPlayer p = known.player;
        FastPlayer q = next.player;
        return p.onGround == q.onGround && Math.abs(p.posY - q.posY) < LIKE && Far.of(p.posX - q.posX, p.posZ - q.posZ) < LIKE && Far.of(p.motionX - q.motionX, p.motionZ - q.motionZ) < LIKE;
    }

    private static void remembers(StepArrival known, StepArrival next) {
        for (Map.Entry<Integer, Integer> level : known.notes().levels.entrySet()) {
            int to = level.getKey();
            if (!known.notes().caught.containsKey(to)) {
                next.notes().levels.put(to, level.getValue());
                next.notes().possible.put(to, known.notes().possible.getOrDefault(to, 0));
                next.notes().liked.put(to, known.notes().liked.getOrDefault(to, 0));
            }
        }
    }

    private synchronized boolean puts(StepArrival next) {
        if (next.before != null) {
            WayEdge edge = edge(next.before.node, next.node, next.keys.length);
            edge.takes(next.keys.length);
            stale = true;
        }
        List<StepArrival> there = at.computeIfAbsent(next.node, node -> new ArrayList<StepArrival>());
        if (there.stream().anyMatch(known -> WayAsk.covers(known, next))) {
            return false;
        }
        there.stream().filter(known -> isLike(known, next)).findFirst().ifPresent(known -> remembers(known, next));
        there.removeIf(known -> WayAsk.covers(next, known) && known.notes().busy.isEmpty());
        if (there.size() >= MOST_THERE) {
            StepArrival last = there.stream().filter(known -> known.notes().busy.isEmpty()).max(Comparator.comparingInt((StepArrival known) -> known.tick)).orElse(null);
            if (last == null || last.tick <= next.tick) {
                return false;
            }
            there.remove(last);
        }
        return there.add(next);
    }
}
