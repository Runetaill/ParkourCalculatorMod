package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

final class StepDarts {

    interface Taker {

        void takes(StepArrival arrival);

        void ends(StepArrival from, int[] keys, float[] yaws);
    }

    static final class Near {
        final Held from;
        final StepDart.Throw how;
        final double miss;
        int[] keys;
        float[] yaws;

        private Near(Held from, StepDart.Throw how, double miss) {
            this.from = from;
            this.how = how;
            this.miss = miss;
        }
    }

    static final class Aim {
        private static final int NEAREST = 12;
        private static final double FARTHEST = 3.0;
        private static final int SEEN = 4;
        final StepLand.Node to;
        private final StepMap.Step step;
        private final Place place;
        private final double weight;
        private final int[] crossed = new int[SEEN];
        private int crossings;
        private long thrown;
        private volatile long mends = MENDS;
        private volatile long asks = ASKS;
        private long looks = ASK_NANOS;
        private final Near[] nearest = new Near[NEAREST];
        private final Near[] farthest = new Near[2 * DIRECTIONS];
        private final int direction;
        private final Aim before;
        private boolean landed;

        private Aim(StepLand.Node on, Aim before) {
            this.before = before;
            this.step = null;
            this.to = on;
            this.place = before.place;
            this.weight = HOPS * before.weight;
            this.direction = (before.direction + DIRECTIONS / 2) % DIRECTIONS;
        }

        private Aim(StepLand.Node from, StepLand.Node to, StepMap.Step step, Place place, double weight) {
            this.before = null;
            this.step = step;
            this.to = to;
            this.direction = (int) Math.floor(Math.atan2(to.z - from.z, to.x - from.x) / (2.0 * Math.PI) * DIRECTIONS + DIRECTIONS + 0.5) % DIRECTIONS;
            this.place = place;
            this.weight = weight;
        }

        Near near(SplittableRandom random) {
            if (!landed || random.nextInt(4) == 0) {
                return nearest[random.nextInt(NEAREST)];
            }
            return farthest[random.nextBoolean() ? random.nextInt(farthest.length) : 2 * (before == null ? place.onward(random) : before.direction) + random.nextInt(2)];
        }

        void lands(Held from, StepDart.Throw how, FastPlayer p, int tick) {
            landed = true;
            for (int i = 0; i < farthest.length; i++) {
                double off = lag(p, tick, i);
                Near old = farthest[i];
                if (old == null || off < old.miss) {
                    farthest[i] = new Near(from, how, off);
                }
            }
        }

        void nears(Held from, StepDart.Throw how, double miss, StepDart dart, SplittableRandom random) {
            from.nears(this, how, miss, random);
            int at = how.kind() % NEAREST;
            Near old = nearest[at];
            if (miss < FARTHEST && (old == null || miss <= old.miss)) {
                Near near = new Near(from, how, miss);
                if (!landed) {
                    near.keys = dart.keys(dart.crossed());
                    near.yaws = dart.yaws(dart.crossed());
                }
                nearest[at] = near;
            }
        }

        void crosses(int ticks) {
            int at = crossings;
            crossed[at & SEEN - 1] = ticks;
            crossings = at < Integer.MAX_VALUE ? at + 1 : SEEN;
        }

        int crossing(SplittableRandom random) {
            int known = Math.min(crossings, SEEN);
            return known == 0 || random.nextInt(4) == 0 ? 0 : crossed[random.nextInt(known)];
        }
    }

    static final class Held {
        final StepArrival at;
        private final Held before;
        private final Aim by;
        private final Place place;
        private final double left;
        private final double rank;
        private double cost;
        private int tries;
        private boolean dropped;
        private volatile Own own;

        FastWorld world(StepDarts darts, int ticks) {
            return at.worlds == null ? darts.world(at.tick + ticks) : at.worlds.at(at.tick + ticks);
        }

        Near near(Aim aim, SplittableRandom random) {
            Own mine = own;
            return mine == null || mine.aim != aim ? null : mine.nearest[random.nextInt(Own.NEAREST)];
        }

        private void nears(Aim aim, StepDart.Throw how, double miss, SplittableRandom random) {
            if (miss >= Aim.FARTHEST) {
                return;
            }
            Own mine = own;
            if (mine == null || mine.aim != aim) {
                mine = new Own(aim);
                own = mine;
            }
            int at = random.nextInt(Own.NEAREST);
            Near old = mine.nearest[at];
            if (old == null || miss <= old.miss) {
                mine.nearest[at] = new Near(this, how, miss);
            }
        }

        private Held(StepArrival at, Held before, Aim by, Place place, double left) {
            this.at = at;
            this.before = before;
            this.by = by;
            this.place = place;
            this.left = left;
            this.rank = rank(at.player, at.tick, left);
            this.cost = rank;
        }
    }

    private static final class Own {
        private static final int NEAREST = 3;
        private final Aim aim;
        private final Near[] nearest = new Near[NEAREST];

        private Own(Aim aim) {
            this.aim = aim;
        }
    }

    private static final class Leg {
        private final Place from;
        private final Aim aim;

        private Leg(Place from, Aim aim) {
            this.from = from;
            this.aim = aim;
        }
    }

    private static final class Place {
        private final StepLand.Node node;
        private final boolean springs;
        private final double left;
        private final double[] bounced;
        private final long[] cells = new long[KEPT + 1];
        private final Held[] held = new Held[KEPT + 1];
        private final Held[] far = new Held[2 * DIRECTIONS];
        private final double[] lags = new double[2 * DIRECTIONS];
        private int count;
        private final PriorityQueue<Held> open = new PriorityQueue<Held>(Comparator.comparingDouble((Held one) -> one.cost));
        private Aim[] aims;
        private double soonest = Double.POSITIVE_INFINITY;
        private volatile double worst = Double.POSITIVE_INFINITY;
        private volatile double cost = Double.POSITIVE_INFINITY;
        private volatile double onward = Double.POSITIVE_INFINITY;
        private long rounds;
        private boolean served;
        private volatile long landings;

        private Place(StepLand.Node node, double left) {
            this.node = node;
            this.springs = StepBounces.springs(node);
            this.left = left;
            this.bounced = springs ? new double[STRONGEST * STRENGTHS] : null;
        }

        private void weighs() {
            double tried = isServed() ? SERVED * rounds : rounds;
            cost = open.isEmpty() ? Double.POSITIVE_INFINITY : soonest + PER_DOUBLING * Math.log(1 + rounds) / LOG_2;
            onward = open.isEmpty() ? Double.POSITIVE_INFINITY : soonest + PER_DOUBLING * Math.log(1 + tried) / LOG_2 + PER_ROOT * Math.sqrt(tried);
        }

        private boolean isServed() {
            for (int i = 0; !served && i < aims.length; i++) {
                served = aims[i].landed && aims[i].before == null && aims[i].place.left < left - LEADS;
            }
            return served;
        }

        private int onward(SplittableRandom random) {
            Aim out = null;
            for (int i = 0; i < 3 && aims.length > 0; i++) {
                Aim one = aims[random.nextInt(aims.length)];
                out = out == null || one.weight > out.weight ? one : out;
            }
            return out == null ? 0 : out.direction;
        }

        private boolean furthers(FastPlayer p, int tick) {
            for (int i = 0; i < far.length; i++) {
                if (far[i] == null || lag(p, tick, i) < lags[i]) {
                    return true;
                }
            }
            return false;
        }

        private void furthers(Held next) {
            for (int i = 0; i < far.length; i++) {
                double off = lag(next.at.player, next.at.tick, i);
                if (far[i] == null || off < lags[i]) {
                    far[i] = next;
                    lags[i] = off;
                }
            }
        }

        private int find(long cell) {
            for (int i = 0; i < count; i++) {
                if (cells[i] == cell) {
                    return i;
                }
            }
            return -1;
        }

        private int last() {
            int out = 0;
            for (int i = 1; i < count; i++) {
                out = held[i].rank > held[out].rank ? i : out;
            }
            return out;
        }

        private boolean holds(Held next, long cell) {
            int at = find(cell);
            if (at < 0 ? count >= KEPT && next.rank >= worst : held[at].at.tick <= next.at.tick) {
                return false;
            }
            if (at >= 0) {
                held[at].dropped = true;
            } else {
                at = count++;
            }
            cells[at] = cell;
            held[at] = next;
            open.add(next);
            soonest = Math.min(soonest, next.rank - HURRIES * next.at.tick);
            if (count > KEPT) {
                int out = last();
                held[out].dropped = true;
                held[out] = held[--count];
                cells[out] = cells[count];
                held[count] = null;
            }
            if (count == KEPT) {
                worst = held[last()].rank;
            }
            weighs();
            return true;
        }
    }

    private static final double PER_SPEED = 40.0;
    private static final double PER_BOUNCE = 20.0;
    private static final double PER_DOUBLING = 8.0;
    private static final double LOG_2 = Math.log(2.0);
    private static final double PER_TRY = 1.5;
    private static final double SPREADS = 4.0;
    private static final double MOST_MISS = 0.5;
    private static final int MENDS = 500;
    private static final int MENDS_LATER = 4;
    private static final int MENDED = 4;
    private static final double RIM = 0.00199;
    private static final int MOST_BACK = 2;
    private static final long MEND_NANOS = 100_000_000L;
    private static final double HURRIES = 0.5;
    private static final double PER_ROOT = 3.0;
    private static final double TIRES = 200.0;
    private static final double EVENLY = 0.1;
    private static final double AT_RANDOM = 0.3;
    private static final double LEAST_SHARE = 0.5;
    private static final double BOUNCES = 0.1;
    private static final double ALONG = 0.8;
    private static final int CHOICES = 4;
    private static final int KEPT = 64;
    private static final double SUITED = 0.5;
    private static final int ASKS = 1500;
    private static final long ASK_NANOS = 10_000_000L;
    private static final int ASKED = 3;
    private static final double ASK_SHARE = 0.15;
    private static final double LEADS = 1.0;
    private static final double SERVED = 2000.0;
    private static final double LEAST_ONWARD = 0.3;
    private static final double MOST_ONWARD = 0.8;
    private static final double LONG_WAY = 600.0;
    private static final int STUCK = 30;
    private static final double BACK = 0.2;
    private static final double WIDE = 2.0;
    private static final double HOPS = 0.1;
    private static final double FALLS_SHORT = 1.0e-6;
    private static final int STRENGTHS = 50;
    private static final int STRONGEST = 4;
    private static final int DIRECTIONS = 16;
    private static final int[] ASIDES = {0, 0, 0, 0, 1, -1, 2, -2};
    private static final double CARRIES = 5.0;
    private static final double PER_OFF = 5.0;
    private static final double PER_OFF_FAR = 40.0;
    private static final int THROWS = 6;
    private static final int PICKED = 4;
    private static final double PER_BLOCK = 4.0;
    private static final double PER_SPEED_CELL = 16.0;
    private static final int PLACE_BITS = 18;
    private static final int SPEED_BITS = 8;
    private static final long MIXES = 0x9E3779B97F4A7C15L;

    private static final double[] ALONG_X = new double[DIRECTIONS];
    private static final double[] ALONG_Z = new double[DIRECTIONS];

    static {
        for (int i = 0; i < DIRECTIONS; i++) {
            ALONG_X[i] = Math.cos(2.0 * Math.PI * i / DIRECTIONS);
            ALONG_Z[i] = Math.sin(2.0 * Math.PI * i / DIRECTIONS);
        }
    }

    private final FastWorld[] worlds;
    private final RouteGoal wanted;
    private final StepGround ground;
    private final Taker taker;
    private final GoalReach goal;
    private final HopScenes scenes = new HopScenes();
    private final StepBounces bounces;
    private final AtomicLong asking = new AtomicLong();
    private final AtomicLong working = new AtomicLong();
    private final double onwards;
    private final Place[] places;
    private final Map<Long, Place> beside = new ConcurrentHashMap<Long, Place>();
    private final List<Place> begun = new CopyOnWriteArrayList<Place>();
    private final double lowest;
    private final Held begins;
    private volatile Leg[] along = new Leg[0];
    private volatile int best = Integer.MAX_VALUE;

    StepDarts(FastWorld[] worlds, FastPlayer start, RouteGoal goal, StepLand land, StepMap map, Taker taker) {
        this.worlds = worlds;
        this.goal = GoalReach.of(goal);
        this.wanted = goal;
        this.taker = taker;
        this.ground = new StepGround(land, true);
        this.bounces = new StepBounces(map, land.pace);
        this.places = new Place[land.nodes.size()];
        double low = start.posY;
        for (StepLand.Node node : land.nodes) {
            double left = map.left(node);
            if (left < StepMap.NEVER) {
                places[node.id] = new Place(node, left);
                low = Math.min(low, node.height);
            }
        }
        lowest = low;
        for (StepLand.Node node : land.nodes) {
            Place place = places[node.id];
            if (place != null) {
                place.aims = aims(place, map.known(node));
            }
        }
        StepLand.Node under = ground.under(start, ModelReplay.at(worlds, 0));
        Place first = under == null ? null : places[under.id];
        if (first == null) {
            first = places[land.start.id];
        }
        onwards = LEAST_ONWARD + (MOST_ONWARD - LEAST_ONWARD) * Math.min(1.0, (first == null ? 0.0 : first.left) / LONG_WAY);
        begins = first == null ? null : new Held(new StepArrival(first.node, start.copy()), null, null, first, first.left);
        if (first != null) {
            holds(begins, cell(start));
        }
    }

    void knows(List<int[]> keys, List<float[]> yaws) {
        Held at = begins;
        int[] pressed = new int[0];
        float[] turned = new float[0];
        for (int i = 0; at != null && i < keys.size(); i++) {
            pressed = StepShortcuts.joined(pressed, keys.get(i));
            turned = StepShortcuts.joined(turned, yaws.get(i));
            FastPlayer end = ModelReplay.states(worlds, at.at.tick, at.at.player, pressed, turned)[pressed.length];
            StepLand.Node node = ground.under(end, at.world(this, pressed.length));
            Place place = node == null ? null : places[node.id];
            if (place == null || place == at.place || place.aims.length == 0) {
                continue;
            }
            Aim by = Arrays.stream(at.place.aims).filter(aim -> aim.place == place).findFirst().orElse(null);
            by = by == null ? new Aim(at.place.node, node, null, place, 0.0) : by;
            at = new Held(new StepArrival(at.at, node, end, pressed, turned), at, by, place, place.left);
            holds(at, cell(end));
            pressed = new int[0];
            turned = new float[0];
        }
    }

    private Aim[] aims(Place from, List<StepMap.Step> steps) {
        List<Aim> out = new ArrayList<Aim>();
        for (StepMap.Step step : steps) {
            Place to = places[step.to.id];
            if (to != null && step.doors.isEmpty()) {
                out.add(new Aim(from.node, step.to, step, to, Math.exp((from.left - step.ticks - to.left) / SPREADS) + EVENLY / steps.size()));
            }
        }
        if (from.node.stands() && !from.springs && Math.max(from.node.region[1] - from.node.region[0], from.node.region[3] - from.node.region[2]) > WIDE) {
            out.stream().max(Comparator.comparingDouble(aim -> aim.weight)).ifPresent(next -> out.add(new Aim(from.node, next)));
        }
        return out.toArray(new Aim[0]);
    }


    int best() {
        return best;
    }

    void best(int ticks) {
        best = Math.min(best, ticks);
    }

    private HopGoal pad(StepLand.Node to) {
        RouteGoal land = to.aim ? wanted : ground.goal(to);
        return to.hangs() ? StepTrial.holding(to).inside(-RIM) : land == null || !to.stands() ? null : StepTrial.on(land, to);
    }

    private void asks(Held from, Aim aim, SplittableRandom random, BooleanSupplier over) {
        if (worlds.length > 1 || aim.landed || aim.thrown < aim.asks || aim.before != null || asking.get() > ASK_SHARE * working.get()) {
            return;
        }
        long most;
        synchronized (aim) {
            if (aim.thrown < aim.asks) {
                return;
            }
            aim.asks *= 2;
            most = aim.looks;
            aim.looks *= 2;
        }
        long began = StepClock.nanos();
        HopGoal pad = aim.place.left < from.place.left - LEADS ? pad(aim.to) : null;
        if (pad == null) {
            aim.asks = Long.MAX_VALUE;
            return;
        }
        for (int i = 0; i < ASKED && !aim.landed && !over.getAsBoolean(); i++) {
            Held at = i == 0 ? from : i == 1 ? early(from.place, random) : from.place.far[random.nextInt(2 * DIRECTIONS)];
            if (at.at.worlds != null) {
                continue;
            }
            long until = StepClock.nanos() + most;
            boolean[] won = {false};
            BooleanSupplier stops = () -> won[0] || aim.landed || StepClock.nanos() > until || over.getAsBoolean();
            new HopSearch(scenes, true, worlds, at.at.player.copy(), pad, stops, (keys, yaws, way) -> {
                won[0] = joins(at, Collections.<Held>emptyList(), aim, keys, yaws, new int[0]);
                return won[0];
            }).run(stops);
        }
        asking.addAndGet(StepClock.nanos() - began);
    }

    private void mends(Aim aim, StepMend mend, BooleanSupplier over) {
        if (mend == null || aim.landed || aim.thrown < aim.mends) {
            return;
        }
        List<Near> nears = new ArrayList<Near>();
        synchronized (aim) {
            if (aim.thrown < aim.mends) {
                return;
            }
            aim.mends *= MENDS_LATER;
            for (Near near : aim.nearest) {
                if (near != null && near.miss < MOST_MISS && near.keys != null && near.keys.length > 0 && near.from.at.worlds == null) {
                    nears.add(near);
                }
            }
        }
        nears.sort(Comparator.comparingDouble(near -> near.miss));
        HopGoal pad = pad(aim.to);
        if (pad == null) {
            aim.mends = Long.MAX_VALUE;
            return;
        }
        for (Near near : nears.subList(0, Math.min(MENDED, nears.size()))) {
            for (int back = 0; back <= MOST_BACK && !over.getAsBoolean() && !aim.landed; back++) {
                Held from = near.from;
                List<Held> legs = new ArrayList<Held>();
                while (from.before != null && legs.size() < back) {
                    legs.add(0, from);
                    from = from.before;
                }
                if (legs.size() < back) {
                    break;
                }
                long began = StepClock.nanos();
                Held first = from;
                boolean won = mend.lands(from.at.player, legs, near, aim.to, pad, () -> StepClock.nanos() - began > MEND_NANOS || over.getAsBoolean(), (keys, yaws, cuts) -> joins(first, legs, aim, keys, yaws, cuts));
                if (won) {
                    return;
                }
            }
        }
    }

    private boolean joins(Held from, List<Held> legs, Aim aim, int[] keys, float[] yaws, int[] cuts) {
        FastPlayer[] states = ModelReplay.states(worlds, from.at.tick, from.at.player, keys, yaws);
        Held at = from;
        int since = 0;
        for (int i = 0; i <= legs.size(); i++) {
            int to = i < legs.size() ? cuts[i] : keys.length;
            Aim by = i < legs.size() ? legs.get(i).by : aim;
            Place place = i < legs.size() ? legs.get(i).place : aim.place;
            if (to <= since || to >= states.length) {
                return false;
            }
            int[] pressed = Arrays.copyOfRange(keys, since, to);
            float[] turned = Arrays.copyOfRange(yaws, since, to);
            if (i == legs.size() && reaches(states[to])) {
                aim.landed = true;
                ends(at, aim, pressed, turned);
                return true;
            }
            if (i == legs.size()) {
                StepLand.Node under = ground.under(states[to], at.world(this, to - since));
                place = under == null ? null : places[under.id];
                if (place == null || place.aims.length == 0 || isLost(place, left(place, states[to]))) {
                    return false;
                }
            }
            Held next = new Held(new StepArrival(at.at, place.node, states[to].copy(), pressed, turned), at, by, place, left(place, states[to]));
            place.landings++;
            holds(next, cell(states[to]) ^ presses(next.at));
            taker.takes(next.at);
            at = next;
            since = to;
        }
        aim.landed = true;
        return true;
    }

    void run(long seed, BooleanSupplier over) {
        SplittableRandom random = new SplittableRandom(seed);
        StepDart dart = new StepDart(this, random);
        StepMend mend = worlds.length == 1 ? new StepMend(world(0)) : null;
        Held[][] picked = new Held[PICKED][THROWS];
        Aim[][] aims = new Aim[PICKED][THROWS];
        while (!over.getAsBoolean()) {
            int all = picks(random, picked, aims);
            if (all == 0) {
                return;
            }
            for (int i = 0; i < all; i++) {
                long began = StepClock.nanos();
                for (int n = 0; n < THROWS; n++) {
                    dart.flies(picked[i][n], aims[i][n]);
                    mends(aims[i][n], mend, over);
                    asks(picked[i][n], aims[i][n], random, over);
                }
                working.addAndGet(StepClock.nanos() - began);
            }
        }
    }

    private int picks(SplittableRandom random, Held[][] picked, Aim[][] aims) {
        int out = 0;
        for (int i = 0; i < picked.length; i++) {
            Leg[] way = along;
            if (way.length > 0 && random.nextDouble() < ALONG) {
                Leg leg = way[random.nextInt(way.length)];
                Arrays.fill(picked[out], early(leg.from, random));
                Arrays.fill(aims[out++], leg.aim);
                continue;
            }
            Held one = pick(random);
            if (one == null) {
                break;
            }
            Held to = one.place.rounds > STUCK && random.nextDouble() < BACK ? entered(one, random) : null;
            if (to != null) {
                Arrays.fill(aims[out], to.by);
                for (int n = 0; n < THROWS; n++) {
                    picked[out][n] = random.nextBoolean() ? early(to.before.place, random) : to.before.place.far[random.nextInt(2 * DIRECTIONS)];
                }
                out++;
                continue;
            }
            draws(one, one.place.aims, aims[out], random);
            suits(one, aims[out], picked[out], random);
            out++;
        }
        return out;
    }

    private static Held entered(Held one, SplittableRandom random) {
        Held out = null;
        for (Held at = one; at.before != null; at = at.before) {
            if (at.before.place != at.place) {
                out = at;
                if (random.nextDouble() >= BACK) {
                    break;
                }
            }
        }
        return out;
    }

    private static Held early(Place place, SplittableRandom random) {
        synchronized (place) {
            Held out = null;
            for (int i = 0; i < CHOICES; i++) {
                Held one = place.held[random.nextInt(place.count)];
                out = out == null || one.rank < out.rank ? one : out;
            }
            return out;
        }
    }

    private Held pick(SplittableRandom random) {
        while (true) {
            Place place = null;
            double least = Double.POSITIVE_INFINITY;
            boolean onward = random.nextDouble() < onwards;
            for (Place some : begun) {
                double cost = onward ? some.onward : some.cost;
                if (cost < least) {
                    least = cost;
                    place = some;
                }
            }
            if (place == null) {
                return null;
            }
            synchronized (place) {
                place.rounds++;
                Held one = null;
                if (random.nextDouble() < AT_RANDOM) {
                    one = place.held[random.nextInt(place.count)];
                    place.open.remove(one);
                }
                while (one == null || one.dropped) {
                    one = place.open.poll();
                    if (one == null) {
                        break;
                    }
                }
                boolean goes = one != null && one.at.tick + LEAST_SHARE * one.left < best;
                if (goes) {
                    one.tries++;
                    one.cost = one.rank + PER_TRY * one.tries;
                    place.open.add(one);
                }
                place.weighs();
                if (goes) {
                    return one;
                }
            }
        }
    }

    private static void suits(Held one, Aim[] aims, Held[] out, SplittableRandom random) {
        for (int n = 0; n < out.length; n++) {
            Held far = random.nextDouble() < SUITED ? one.place.far[2 * ((aims[n].direction + ASIDES[random.nextInt(ASIDES.length)] + DIRECTIONS) % DIRECTIONS) + random.nextInt(2)] : one;
            out[n] = carries(far, aims[n]) ? far : one;
        }
    }

    private static double lag(FastPlayer p, int tick, int way) {
        double ahead = (p.posX + CARRIES * p.motionX) * ALONG_X[way / 2] + (p.posZ + CARRIES * p.motionZ) * ALONG_Z[way / 2];
        return tick - ahead * ((way & 1) == 0 ? PER_OFF : PER_OFF_FAR);
    }

    private static boolean carries(Held from, Aim aim) {
        return !from.place.springs || aim.step.carried(from.at.player.motionY);
    }

    private static void draws(Held from, Aim[] aims, Aim[] out, SplittableRandom random) {
        double[] upTo = new double[aims.length];
        double sum = 0.0;
        for (int i = 0; i < aims.length; i++) {
            Aim aim = aims[i];
            sum += (carries(from, aim) ? 1.0 : FALLS_SHORT) * aim.weight / (Math.sqrt(1 + aim.place.landings) * (1.0 + aim.thrown / TIRES));
            upTo[i] = sum;
        }
        for (int n = 0; n < out.length; n++) {
            int at = Arrays.binarySearch(upTo, random.nextDouble() * sum);
            out[n] = aims[Math.min(at < 0 ? -1 - at : at, aims.length - 1)];
            out[n].thrown++;
        }
    }

    FastWorld world(int tick) {
        return ModelReplay.at(worlds, tick);
    }

    boolean reaches(FastPlayer p) {
        return goal.reached(p);
    }

    boolean isBelow(FastPlayer p) {
        return p.posY < lowest - StepDart.PAST;
    }

    void ends(Held from, Aim aim, int[] keys, float[] yaws) {
        synchronized (this) {
            int ticks = from.at.tick + keys.length;
            if (ticks >= best) {
                return;
            }
            best = ticks;
            List<Leg> legs = new ArrayList<Leg>();
            legs.add(new Leg(from.place, aim));
            for (Held one = from; one.before != null; one = one.before) {
                legs.add(new Leg(one.before.place, one.by));
            }
            along = legs.toArray(new Leg[0]);
        }
        taker.ends(from.at, keys, yaws);
    }

    boolean isPlace(FastPlayer p, FastWorld world) {
        return ground.under(p, world) != null;
    }

    StepLand.Node lands(Held from, Aim aim, StepDart dart, FastPlayer p, int ticks) {
        StepLand.Node node = ground.under(p, from.world(this, ticks));
        if (node == null && !p.onGround && (p.medium & StepDart.SOAKED) == 0) {
            return null;
        }
        Place place = node == null ? beside(from, p) : places[node.id];
        if (place == null) {
            return node;
        }
        place.landings++;
        if (place.aims.length == 0) {
            return node;
        }
        int tick = from.at.tick + ticks;
        long cell = cell(p) ^ presses(from.at);
        boolean further;
        double left = left(place, p);
        if (isLost(place, left)) {
            return node;
        }
        boolean keeps = place.count < KEPT || rank(p, tick, left) < place.worst;
        synchronized (place) {
            int known = keeps ? place.find(cell) : -1;
            keeps &= known < 0 || place.held[known].at.tick > tick;
            further = place.furthers(p, tick);
        }
        if (!keeps && !further) {
            return node;
        }
        Held next = new Held(new StepArrival(from.at, place.node, p.copy(), dart.keys(ticks), dart.yaws(ticks)), from, aim, place, left);
        if (further) {
            synchronized (place) {
                place.furthers(next);
            }
        }
        if ((keeps && holds(next, cell) || further) && node != null && node != from.at.node) {
            taker.takes(next.at);
        }
        return node;
    }

    private static boolean isLost(Place place, double left) {
        return left > place.left + StepBounces.LOST - 1.0;
    }

    private double left(Place place, FastPlayer p) {
        if (!place.springs) {
            return place.left;
        }
        int at = Math.max(0, Math.min(place.bounced.length - 1, (int) (p.motionY * STRENGTHS)));
        double known = place.bounced[at];
        if (known == 0.0) {
            synchronized (bounces) {
                known = 1.0 + bounces.way(place.node, (double) at / STRENGTHS).left;
            }
            place.bounced[at] = known;
        }
        return known - 1.0;
    }

    private Place beside(Held from, FastPlayer p) {
        long key = StepGround.cell((int) Math.floor(p.posX), (int) Math.round(p.posY * PER_BLOCK), (int) Math.floor(p.posZ));
        return beside.computeIfAbsent(key, k -> {
            Place out = new Place(from.place.node, from.left);
            out.aims = from.place.aims;
            return out;
        });
    }

    private boolean holds(Held next, long cell) {
        Place place = next.place;
        if (place.aims.length == 0) {
            return false;
        }
        boolean first;
        synchronized (place) {
            first = place.count == 0;
            if (first) {
                place.furthers(next);
            }
            if (!place.holds(next, cell)) {
                return false;
            }
        }
        if (first) {
            begun.add(place);
        }
        return true;
    }

    private static double rank(FastPlayer p, int tick, double left) {
        return tick + left - PER_SPEED * Math.sqrt(p.motionX * p.motionX + p.motionZ * p.motionZ) - (p.onGround ? PER_BOUNCE * Math.max(0.0, p.motionY) : 0.0);
    }

    private static long presses(StepArrival at) {
        return at.worlds == null ? 0L : System.identityHashCode(at.worlds) * MIXES;
    }

    private static long cell(FastPlayer p) {
        long out = part(p.posX * PER_BLOCK, PLACE_BITS);
        out = out << PLACE_BITS | part(p.posZ * PER_BLOCK, PLACE_BITS);
        out = out << SPEED_BITS | part(p.motionX * PER_SPEED_CELL, SPEED_BITS);
        out = out << SPEED_BITS | part(p.motionZ * PER_SPEED_CELL, SPEED_BITS);
        double third = p.onGround ? Math.max(0.0, p.motionY) / BOUNCES : p.posY * PER_BLOCK;
        return out << SPEED_BITS | part(third, SPEED_BITS);
    }

    private static long part(double value, int bits) {
        return (long) Math.floor(value) & (1L << bits) - 1L;
    }
}
