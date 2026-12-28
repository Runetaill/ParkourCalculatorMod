package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

final class StepDarts {

    interface Taker {

        void takes(StepArrival arrival);

        void ends(StepArrival from, int[] keys, float[] yaws);
    }

    static final class Near {
        final Held from;
        final StepDart.Throw how;
        private final double miss;

        private Near(Held from, StepDart.Throw how, double miss) {
            this.from = from;
            this.how = how;
            this.miss = miss;
        }
    }

    static final class Aim {
        private static final int NEAREST = 8;
        private static final double FARTHEST = 3.0;
        private static final int SEEN = 4;
        final StepLand.Node to;
        private final Place place;
        private final double weight;
        private final int[] crossed = new int[SEEN];
        private int crossings;
        private long thrown;
        private final Near[] nearest = new Near[NEAREST];

        private Aim(StepLand.Node to, Place place, double weight) {
            this.to = to;
            this.place = place;
            this.weight = weight;
        }

        Near near(SplittableRandom random) {
            return nearest[random.nextInt(NEAREST)];
        }

        void nears(Held from, StepDart.Throw how, double miss, SplittableRandom random) {
            int at = random.nextInt(NEAREST);
            Near old = nearest[at];
            if (miss < FARTHEST && (old == null || miss <= old.miss)) {
                nearest[at] = new Near(from, how, miss);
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
        private final double left;
        private final long[] cells = new long[KEPT + 1];
        private final Held[] held = new Held[KEPT + 1];
        private int count;
        private final PriorityQueue<Held> open = new PriorityQueue<Held>(Comparator.comparingDouble((Held one) -> one.cost));
        private Aim[] aims;
        private double soonest = Double.POSITIVE_INFINITY;
        private volatile double worst = Double.POSITIVE_INFINITY;
        private volatile double cost = Double.POSITIVE_INFINITY;
        private long rounds;
        private volatile long landings;

        private Place(StepLand.Node node, double left) {
            this.node = node;
            this.left = left;
        }

        private void weighs() {
            cost = open.isEmpty() ? Double.POSITIVE_INFINITY : soonest + PER_DOUBLING * Math.log(1 + rounds) / LOG_2;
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
            soonest = Math.min(soonest, next.rank);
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

    private static final double PER_TICK = 0.5;
    private static final double PER_SPEED = 40.0;
    private static final double PER_BOUNCE = 20.0;
    private static final double PER_DOUBLING = 8.0;
    private static final double LOG_2 = Math.log(2.0);
    private static final double PER_TRY = 1.5;
    private static final double SPREADS = 4.0;
    private static final double TIRES = 200.0;
    private static final double EVENLY = 0.1;
    private static final double HOPS = 0.1;
    private static final double AT_RANDOM = 0.3;
    private static final double ONWARD = 0.8;
    private static final double LEAST_SHARE = 0.5;
    private static final double BOUNCES = 0.1;
    private static final double ALONG = 0.8;
    private static final int CHOICES = 4;
    private static final int KEPT = 64;
    private static final int THROWS = 6;
    private static final int PICKED = 4;
    private static final double PER_BLOCK = 4.0;
    private static final double PER_SPEED_CELL = 16.0;
    private static final int PLACE_BITS = 18;
    private static final int SPEED_BITS = 8;

    private final FastWorld[] worlds;
    private final StepGround ground;
    private final Taker taker;
    private final GoalReach goal;
    private final Place[] places;
    private final Map<Long, Place> beside = new ConcurrentHashMap<Long, Place>();
    private final List<Place> begun = new CopyOnWriteArrayList<Place>();
    private final double lowest;
    private volatile Leg[] along = new Leg[0];
    private volatile int best = Integer.MAX_VALUE;

    StepDarts(FastWorld[] worlds, FastPlayer start, RouteGoal goal, StepLand land, StepMap map, Taker taker) {
        this.worlds = worlds;
        this.goal = GoalReach.of(goal);
        this.taker = taker;
        this.ground = new StepGround(land, true);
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
        if (first != null) {
            holds(new Held(new StepArrival(first.node, start.copy()), null, null, first, first.left), cell(start));
        }
    }

    private Aim[] aims(Place from, List<StepMap.Step> steps) {
        List<Aim> out = new ArrayList<Aim>();
        for (StepMap.Step step : steps) {
            Place to = places[step.to.id];
            if (to != null) {
                out.add(new Aim(step.to, to, Math.exp((from.left - step.ticks - to.left) / SPREADS) + EVENLY / steps.size()));
            }
        }
        if (from.node.stands() && !from.node.slime) {
            out.add(new Aim(from.node, from, HOPS));
        }
        return out.toArray(new Aim[0]);
    }

    int best() {
        return best;
    }

    void best(int ticks) {
        best = Math.min(best, ticks);
    }

    void run(long seed, BooleanSupplier over) {
        SplittableRandom random = new SplittableRandom(seed);
        StepDart dart = new StepDart(this, random);
        Held[] picked = new Held[PICKED];
        Aim[][] aims = new Aim[PICKED][THROWS];
        while (!over.getAsBoolean()) {
            int all = picks(random, picked, aims);
            if (all == 0) {
                return;
            }
            for (int i = 0; i < all; i++) {
                for (Aim aim : aims[i]) {
                    dart.flies(picked[i], aim);
                }
            }
        }
    }

    private int picks(SplittableRandom random, Held[] picked, Aim[][] aims) {
        int out = 0;
        for (int i = 0; i < picked.length; i++) {
            Leg[] way = along;
            if (way.length > 0 && random.nextDouble() < ALONG) {
                Leg leg = way[random.nextInt(way.length)];
                picked[out] = early(leg.from, random);
                Arrays.fill(aims[out++], leg.aim);
                continue;
            }
            Held one = pick(random);
            if (one == null) {
                break;
            }
            draws(one.place.aims, aims[out], random);
            picked[out++] = one;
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
            for (Place some : begun) {
                double cost = some.cost;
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

    private static void draws(Aim[] aims, Aim[] out, SplittableRandom random) {
        double[] upTo = new double[aims.length];
        double sum = 0.0;
        for (int i = 0; i < aims.length; i++) {
            Aim aim = aims[i];
            sum += aim.weight / (Math.sqrt(1 + aim.place.landings) * (1.0 + aim.thrown / TIRES));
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

    StepLand.Node lands(Held from, Aim aim, StepDart dart, FastPlayer p, int ticks) {
        StepLand.Node node = ground.under(p, world(from.at.tick + ticks));
        if (node == null && !p.onGround && (p.medium & StepDart.SOAKED) == 0) {
            return null;
        }
        Place place = node == null ? beside(from, p, ticks) : places[node.id];
        if (place == null) {
            return node;
        }
        place.landings++;
        if (place.aims.length == 0 || place.count >= KEPT && rank(p, from.at.tick + ticks, place.left) >= place.worst) {
            return node;
        }
        long cell = cell(p);
        synchronized (place) {
            int known = place.find(cell);
            if (known >= 0 && place.held[known].at.tick <= from.at.tick + ticks) {
                return node;
            }
        }
        Held next = new Held(new StepArrival(from.at, place.node, p.copy(), dart.keys(ticks), dart.yaws(ticks)), from, aim, place, place.left);
        if (holds(next, cell) && node != null) {
            taker.takes(next.at);
        }
        return node;
    }

    private Place beside(Held from, FastPlayer p, int ticks) {
        long key = StepGround.cell((int) Math.floor(p.posX), (int) Math.round(p.posY * PER_BLOCK), (int) Math.floor(p.posZ));
        return beside.computeIfAbsent(key, k -> {
            Place out = new Place(from.place.node, Math.max(1.0, from.left - ONWARD * ticks));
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
        return PER_TICK * tick + left - PER_SPEED * Math.sqrt(p.motionX * p.motionX + p.motionZ * p.motionZ) - (p.onGround ? PER_BOUNCE * Math.max(0.0, p.motionY) : 0.0);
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
