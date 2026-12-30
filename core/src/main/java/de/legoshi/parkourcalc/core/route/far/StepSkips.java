package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class StepSkips {

    public interface Joins {
        boolean joins(StepWays.Way route, int from, int to, int[] keys, float[] yaws);
    }

    private static final int LEAST_ROWS = 60;
    private static final int KEPT = 12;
    private static final int BEFORE = 2;
    private static final int BEHIND = 6;
    private static final int SLACK = 12;
    private static final int FURTHER_SLACK = 30;
    private static final int LONGEST = 59;
    private static final int ENOUGH = 3;
    private static final int MOST_LANDINGS = 60;
    private static final int MOST_PLANS = 40;
    private static final int MOST_VAIN = 24;
    private static final long LOOK_NANOS = 150_000_000L;
    private static final double PER_HOP = 0.5;
    private static final double JOINING = 1.0;
    private static final double SHUT = 3000.0;
    private static final double MISSED = 20.0;
    private static final double MISSED_BEFORE = 5.0;
    private static final double SLIME_FALL = 5.0;
    private static final double SLIME_RISE = 1.3;
    private static final double NEAR = 0.6;
    private static final double FAST = 0.3;
    private static final double PACE = 0.35;

    private static final class Skip {
        private int from;
        private int to;
        private double saves;
        private final List<StepMap.Step> steps = new ArrayList<StepMap.Step>();

        private String name(List<StepLand.Node> places) {
            StringBuilder out = new StringBuilder().append(places.get(from).id);
            for (StepMap.Step step : steps) {
                out.append(' ').append(step.to.id);
            }
            return out.append(' ').append(places.get(to).id).toString();
        }

        private double rank() {
            return saves / (4 + steps.size());
        }
    }

    private static final class Arrival {
        private final FastPlayer player;
        private final int[] keys;
        private final float[] yaws;

        private Arrival(FastPlayer player, int[] keys, float[] yaws) {
            this.player = player;
            this.keys = keys;
            this.yaws = yaws;
        }

        private Arrival then(FastPlayer end, int[] nextKeys, float[] nextYaws, int ticks) {
            return new Arrival(end.copy(), StepShortcuts.joined(keys, Arrays.copyOf(nextKeys, ticks)), StepShortcuts.joined(yaws, Arrays.copyOf(nextYaws, ticks)));
        }

        private double rank(StepLand.Node next) {
            double x = next.x - player.posX;
            double z = next.z - player.posZ;
            double far = Math.max(0.01, Math.sqrt(x * x + z * z));
            return keys.length - Math.min(8.0, 8.0 * (player.motionX * x + player.motionZ * z) / far / FAST) + far / PACE;
        }

        private List<Long> like() {
            return Arrays.asList(Math.round(player.posX * 8.0), Math.round(player.posZ * 8.0), Math.round(player.motionX * 12.0), Math.round(player.motionZ * 12.0));
        }
    }

    private final class Part {
        private final FastWorld world;
        private final Map<Long, Double> prices = new HashMap<Long, Double>();
        private final Map<Long, Double> learnt = new HashMap<Long, Double>();
        private final Map<Long, Integer> misses = new HashMap<Long, Integer>();
        private final Set<String> tried = new HashSet<String>();
        private StepLand land;
        private StepMap map;
        private StepGround ground;
        private StepWays.Way route;
        private List<StepLand.Node> places = new ArrayList<StepLand.Node>();
        private List<Integer> rows = new ArrayList<Integer>();
        private int first;
        private int last;
        private int vain;
        private boolean dry;

        private Part(FastWorld world) {
            this.world = world;
        }

        private synchronized void looks(StepWays.Way next, int from, int to) {
            if (route != next) {
                route = next;
                first = from;
                last = to;
                vain = 0;
                dry = false;
                if (land != null) {
                    follows();
                }
            }
        }

        private void draws(BooleanSupplier over) {
            FastPlayer start = route.states[first].copy();
            start.follows = false;
            FastPlayer end = route.states[last];
            double x = Math.floor(end.posX);
            double z = Math.floor(end.posZ);
            AABB goal = new AABB(new Vec3dCore(x, end.posY, z), new Vec3dCore(x + 1.0, end.posY, z + 1.0));
            StepScope scope = StepScope.FIRST.wider().wider().wider();
            StepLand drawn = new StepLand(world, null, start, goal, scope, over);
            map = new StepMap(drawn, goal);
            ground = new StepGround(drawn, true);
            land = drawn;
            follows();
        }

        private void follows() {
            places = new ArrayList<StepLand.Node>();
            rows = new ArrayList<Integer>();
            for (int row = first; row <= last; row++) {
                FastPlayer now = route.states[row];
                StepLand.Node node = row == 0 ? land.start : ground.touched(route.states[Math.max(0, row - 1)], now, world);
                boolean again = !places.isEmpty() && places.get(places.size() - 1) == node;
                if (node != null && node.id >= 0 && !again && (now.onGround || node.hangs())) {
                    places.add(node);
                    rows.add(row);
                }
            }
        }

        private synchronized Flight next(BooleanSupplier over) {
            if (dry || vain >= MOST_VAIN) {
                return null;
            }
            if (land == null) {
                draws(over);
            }
            for (int plan = 0; plan < MOST_PLANS && places.size() > 1 && !over.getAsBoolean(); plan++) {
                List<Skip> all = plan();
                for (Skip skip : all) {
                    if (tried.add(skip.name(places))) {
                        vain++;
                        return new Flight(this, skip);
                    }
                }
                if (all.isEmpty()) {
                    break;
                }
                for (Skip skip : all) {
                    prices.merge(key(skip.steps.get(plan % skip.steps.size())), 1.0, Double::sum);
                }
            }
            dry = !over.getAsBoolean();
            return null;
        }

        private double cost(StepMap.Step step) {
            boolean weak = step.to.slime && step.from.height < step.to.height + SLIME_FALL || step.from.slime && step.to.height > step.from.height + SLIME_RISE;
            return weak || !step.doors.isEmpty() ? SHUT : step.ticks + PER_HOP + prices.getOrDefault(key(step), 0.0);
        }

        private List<Skip> plan() {
            int known = places.size();
            int size = known + land.nodes.size();
            double[] ticks = new double[size];
            int[] before = new int[size];
            StepMap.Step[] by = new StepMap.Step[size];
            Arrays.fill(ticks, Double.POSITIVE_INFINITY);
            Map<StepLand.Node, List<Integer>> at = new IdentityHashMap<StepLand.Node, List<Integer>>();
            for (int i = 0; i < known; i++) {
                at.computeIfAbsent(places.get(i), key -> new ArrayList<Integer>()).add(i);
            }
            PriorityQueue<double[]> open = new PriorityQueue<double[]>(Comparator.comparingDouble(one -> one[0]));
            ticks[0] = 0.0;
            open.add(new double[]{0.0, 0.0});
            while (!open.isEmpty()) {
                double[] top = open.poll();
                int now = (int) top[1];
                if (top[0] > ticks[now]) {
                    continue;
                }
                if (now == known - 1) {
                    break;
                }
                StepLand.Node node = now < known ? places.get(now) : land.nodes.get(now - known);
                if (now < known) {
                    reaches(ticks, before, by, open, now, now + 1, top[0] + rows.get(now + 1) - rows.get(now), null);
                } else {
                    for (int back : at.getOrDefault(node, Collections.<Integer>emptyList())) {
                        reaches(ticks, before, by, open, now, back, top[0] + JOINING, null);
                    }
                }
                for (StepMap.Step step : map.from(node)) {
                    if (step.to != node && step.to.id >= 0) {
                        reaches(ticks, before, by, open, now, known + step.to.id, top[0] + cost(step), step);
                    }
                }
            }
            return skips(ticks, before, by, known);
        }

        private void reaches(double[] ticks, int[] before, StepMap.Step[] by, PriorityQueue<double[]> open, int from, int to, double after, StepMap.Step step) {
            if (after < ticks[to] - 1.0e-9) {
                ticks[to] = after;
                before[to] = from;
                by[to] = step;
                open.add(new double[]{after, to});
            }
        }

        private List<Skip> skips(double[] ticks, int[] before, StepMap.Step[] by, int known) {
            List<Integer> way = new ArrayList<Integer>();
            for (int at = known - 1; at != 0; at = before[at]) {
                way.add(at);
            }
            way.add(0);
            Collections.reverse(way);
            List<Skip> out = new ArrayList<Skip>();
            Skip now = null;
            for (int i = 1; i < way.size(); i++) {
                int from = way.get(i - 1);
                int to = way.get(i);
                if (from < known && to >= known) {
                    now = new Skip();
                    now.from = from;
                }
                if (to >= known) {
                    now.steps.add(by[to]);
                } else if (from >= known) {
                    now.to = to;
                    now.saves = rows.get(to) - rows.get(now.from) - (ticks[to] - ticks[now.from]);
                    if (now.saves >= 1.0) {
                        out.add(now);
                    }
                }
            }
            out.sort(Comparator.comparingDouble(skip -> -skip.rank()));
            return out;
        }

        private synchronized void learns(StepMap.Step step, int ticks) {
            learnt.merge(key(step), Math.max(0.0, ticks - step.ticks - 1.0), Math::min);
            prices.put(key(step), learnt.get(key(step)));
        }

        private synchronized void misses(StepMap.Step step, int arrivals) {
            boolean shut = misses.merge(key(step), 1, Integer::sum) > 1 || arrivals >= KEPT;
            prices.merge(key(step), shut ? SHUT : MISSED, Double::sum);
        }

        private synchronized void missesBefore(StepMap.Step step) {
            prices.merge(key(step), MISSED_BEFORE, Double::sum);
        }

        private synchronized void gains() {
            vain = 0;
        }

        private synchronized boolean isThrough() {
            return dry || vain >= MOST_VAIN;
        }
    }

    private final class Flight {
        private final Part part;
        private final Skip skip;
        private final StepWays.Way route;
        private final List<Integer> rows;
        private final List<StepLand.Node> places = new ArrayList<StepLand.Node>();
        private final int runUp;
        private final int joined;
        private final int start;

        private Flight(Part part, Skip skip) {
            this.part = part;
            this.skip = skip;
            route = part.route;
            rows = part.rows;
            int begin = Math.max(0, skip.from - BEFORE);
            start = rows.get(begin);
            runUp = skip.from - begin;
            places.addAll(part.places.subList(begin, skip.from + 1));
            for (StepMap.Step step : skip.steps) {
                places.add(step.to);
            }
            joined = places.size() - 1;
            places.addAll(part.places.subList(skip.to + 1, Math.min(rows.size(), skip.to + 1 + BEHIND)));
        }

        private int known(int at) {
            return rows.get(at <= runUp ? skip.from - runUp + at : skip.to + Math.max(at, joined) - joined) - start;
        }

        private StepMap.Step step(int at) {
            int i = at - runUp - 1;
            return i >= 0 && i < skip.steps.size() ? skip.steps.get(i) : null;
        }

        private boolean flies(BooleanSupplier over) {
            FastPlayer begins = route.states[start].copy();
            begins.follows = false;
            List<Arrival> now = Collections.singletonList(new Arrival(begins, new int[0], new float[0]));
            int soonest = 0;
            for (int at = 1; at < places.size(); at++) {
                List<Arrival> got = new ArrayList<Arrival>();
                if (at <= runUp) {
                    got.add(recorded(known(at)));
                }
                int most = at <= runUp ? known(places.size() - 1) : known(at);
                for (Arrival from : now) {
                    if (over.getAsBoolean()) {
                        return false;
                    }
                    lands(from, at, Math.min(LONGEST, most - 1 + SLACK - from.keys.length), got, over);
                }
                if (over.getAsBoolean()) {
                    return false;
                }
                StepMap.Step step = step(at);
                if (got.isEmpty()) {
                    if (step != null) {
                        part.misses(step, now.size());
                    } else {
                        part.missesBefore(skip.steps.get(skip.steps.size() - 1));
                    }
                    return false;
                }
                int least = got.stream().mapToInt(one -> one.keys.length).min().getAsInt();
                if (step != null) {
                    part.learns(step, least - soonest);
                }
                soonest = least;
                now = kept(got, places.get(Math.min(at + 1, places.size() - 1)), least);
                if (at >= joined && joins(now, known(at))) {
                    RouteWhy.says("SKIP lands over %d places, rows %d to %d", skip.steps.size(), rows.get(skip.from), rows.get(skip.to));
                    part.gains();
                    return true;
                }
            }
            return false;
        }

        private Arrival recorded(int ticks) {
            FastPlayer end = route.states[start + ticks].copy();
            end.follows = false;
            return new Arrival(end, Arrays.copyOfRange(route.keys, start, start + ticks), Arrays.copyOfRange(route.yaws, start, start + ticks));
        }

        private List<Arrival> kept(List<Arrival> got, StepLand.Node next, int least) {
            got.sort(Comparator.comparingDouble(one -> one.rank(next)));
            List<Arrival> out = new ArrayList<Arrival>();
            Set<List<Long>> seen = new HashSet<List<Long>>();
            for (Arrival one : got) {
                if (out.size() < KEPT && seen.add(one.like())) {
                    out.add(one);
                }
            }
            if (out.stream().noneMatch(one -> one.keys.length == least)) {
                got.stream().filter(one -> one.keys.length == least).findFirst().ifPresent(out::add);
            }
            return out;
        }

        private void lands(Arrival from, int at, int most, List<Arrival> got, BooleanSupplier over) {
            if (most < 1) {
                return;
            }
            StepLand.Node aim = places.get(at);
            int before = got.size();
            for (int further = 1; further >= 0; further--) {
                if (at + further >= places.size()) {
                    continue;
                }
                List<HopGoal> goals = new ArrayList<HopGoal>();
                for (int i = at - 1; i <= at + further; i++) {
                    goals.add(StepAsks.goal(places.get(i)));
                }
                StepClock until = StepClock.after(look);
                int[] landings = {0};
                int limit = most + further * FURTHER_SLACK;
                HopChain.lands(scenes, part.world, from.player.copy(), goals, () -> until.over() || over.getAsBoolean(), (keys, yaws, line) -> {
                    FastPlayer[] states = replay(from.player, keys, yaws);
                    for (int i = 1; i < states.length && i <= most; i++) {
                        if (part.ground.touched(states[i - 1], states[i], part.world) == aim && (states[i].onGround || aim.hangs())) {
                            got.add(from.then(states[i], keys, yaws, i));
                            break;
                        }
                    }
                    return ++landings[0] > MOST_LANDINGS;
                }, HopChain.ROUNDS, () -> limit);
            }
            if (got.size() - before < ENOUGH) {
                searches(from, aim, most, got, over);
            }
        }

        private void searches(Arrival from, StepLand.Node aim, int most, List<Arrival> got, BooleanSupplier over) {
            StepClock until = StepClock.after(3L * look);
            int[][] keys = {null};
            float[][] yaws = {null};
            int[] below = {most + 1};
            boolean[] lands = {true};
            while (lands[0] && below[0] > 1 && !until.over() && !over.getAsBoolean()) {
                lands[0] = false;
                BooleanSupplier ends = () -> lands[0] || until.over() || over.getAsBoolean();
                HopSearch search = new HopSearch(scenes, true, new FastWorld[]{part.world}, from.player.copy(), StepAsks.goal(aim), ends, (k, y, line) -> {
                    if (k.length < below[0]) {
                        keys[0] = k.clone();
                        yaws[0] = y.clone();
                        below[0] = k.length;
                    }
                    lands[0] = true;
                    return true;
                });
                search.shorterThan(below[0]);
                search.run(ends);
            }
            if (keys[0] != null) {
                got.add(from.then(replay(from.player, keys[0], yaws[0])[keys[0].length], keys[0], yaws[0], keys[0].length));
            }
        }

        private FastPlayer[] replay(FastPlayer from, int[] keys, float[] yaws) {
            return ModelReplay.states(new FastWorld[]{part.world}, 0, from.copy(), keys, yaws);
        }

        private boolean joins(List<Arrival> now, int known) {
            for (Arrival one : now) {
                for (int i = 0; i < rows.size() && one.keys.length < known; i++) {
                    int row = rows.get(i);
                    FastPlayer there = route.states[row];
                    double x = one.player.posX - there.posX;
                    double z = one.player.posZ - there.posZ;
                    if (row > start + one.keys.length && one.player.isLevelWith(there) && x * x + z * z < NEAR * NEAR && joins.joins(route, start, row, one.keys, one.yaws)) {
                        return true;
                    }
                }
            }
            return false;
        }
    }

    private final HopScenes scenes = HopScenes.narrow();
    private final FastWorld[] worlds;
    private final Supplier<StepWays.Way> route;
    private final Joins joins;
    private final long look;
    private final Map<FastWorld, Part> parts = new IdentityHashMap<FastWorld, Part>();
    private StepWays.Way seen;
    private int busy;

    public StepSkips(FastWorld[] worlds, Supplier<StepWays.Way> route, Joins joins) {
        this(worlds, route, joins, LOOK_NANOS);
    }

    StepSkips(FastWorld[] worlds, Supplier<StepWays.Way> route, Joins joins, long look) {
        this.worlds = worlds;
        this.route = route;
        this.joins = joins;
        this.look = look;
    }

    private static long key(StepMap.Step step) {
        return (long) step.from.id << 32 | step.to.id;
    }

    public boolean work(BooleanSupplier over) {
        synchronized (this) {
            looks(route.get());
            busy++;
        }
        try {
            List<Part> all;
            synchronized (this) {
                all = new ArrayList<Part>(parts.values());
            }
            for (Part part : all) {
                Flight flight = part.next(over);
                if (flight != null) {
                    flight.flies(over);
                    return true;
                }
            }
            return false;
        } finally {
            synchronized (this) {
                busy--;
            }
        }
    }

    public synchronized boolean isThrough() {
        StepWays.Way now = route.get();
        return seen != null && (now == null || now.states == seen.states) && busy == 0 && parts.values().stream().allMatch(Part::isThrough);
    }

    private void looks(StepWays.Way next) {
        if (next == null || seen != null && seen.states == next.states) {
            return;
        }
        seen = next;
        Map<FastWorld, int[]> spans = new IdentityHashMap<FastWorld, int[]>();
        int end = next.keys.length;
        for (int from = 0; from < end; ) {
            FastWorld world = ModelReplay.at(worlds, from);
            int to = from;
            while (to < end && ModelReplay.at(worlds, to) == world) {
                to++;
            }
            int[] known = spans.get(world);
            if (to - from >= LEAST_ROWS && (known == null || known[1] - known[0] < to - from)) {
                spans.put(world, new int[]{from, to});
            }
            from = to;
        }
        parts.keySet().retainAll(spans.keySet());
        spans.forEach((world, span) -> parts.computeIfAbsent(world, Part::new).looks(next, span[0], span[1]));
    }
}
