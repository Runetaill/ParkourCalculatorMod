package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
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

        Near near(Random random) {
            return nearest[random.nextInt(NEAREST)];
        }

        void nears(Held from, StepDart.Throw how, double miss, Random random) {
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

        int crossing(Random random) {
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
            FastPlayer p = at.player;
            this.rank = at.tick + left - PER_SPEED * Math.hypot(p.motionX, p.motionZ) - (p.onGround ? PER_BOUNCE * Math.max(0.0, p.motionY) : 0.0);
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
        private final Map<Long, Held> held = new HashMap<Long, Held>();
        private final PriorityQueue<Held> open = new PriorityQueue<Held>(Comparator.comparingDouble((Held one) -> one.cost));
        private Aim[] aims;
        private double soonest = Double.POSITIVE_INFINITY;
        private double worst = Double.POSITIVE_INFINITY;
        private long rounds;
        private long landings;

        private Place(StepLand.Node node, double left) {
            this.node = node;
            this.left = left;
        }

        private double cost() {
            return soonest + PER_DOUBLING * Math.log(1 + rounds) / Math.log(2.0);
        }
    }

    private static final double PER_SPEED = 40.0;
    private static final double PER_BOUNCE = 20.0;
    private static final double PER_DOUBLING = 8.0;
    private static final double PER_TRY = 1.5;
    private static final double SPREADS = 4.0;
    private static final double HURRIES = 0.5;
    private static final double TIRES = 200.0;
    private static final double EVENLY = 0.1;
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
    private final Map<Object, Place> places = new HashMap<Object, Place>();
    private final List<Place> begun = new ArrayList<Place>();
    private final double lowest;
    private final List<Leg> along = new ArrayList<Leg>();
    private volatile int best = Integer.MAX_VALUE;

    StepDarts(FastWorld[] worlds, FastPlayer start, RouteGoal goal, StepLand land, StepMap map, Taker taker) {
        this.worlds = worlds;
        this.goal = GoalReach.of(goal);
        this.taker = taker;
        this.ground = new StepGround(land, true);
        double low = start.posY;
        for (StepLand.Node node : land.nodes) {
            double left = map.left(node);
            if (left < StepMap.NEVER) {
                places.put(node, new Place(node, left));
                low = Math.min(low, node.height);
            }
        }
        lowest = low;
        for (StepLand.Node node : land.nodes) {
            Place place = places.get(node);
            if (place != null) {
                place.aims = aims(place, map.known(node));
            }
        }
        StepLand.Node under = ground.under(start, ModelReplay.at(worlds, 0));
        Place first = places.get(under == null ? land.start : under);
        if (first == null) {
            first = places.get(land.start);
        }
        if (first != null) {
            holds(new Held(new StepArrival(first.node, start.copy()), null, null, first, first.left));
        }
    }

    private Aim[] aims(Place from, List<StepMap.Step> steps) {
        List<Aim> out = new ArrayList<Aim>();
        for (StepMap.Step step : steps) {
            Place to = places.get(step.to);
            if (to != null) {
                out.add(new Aim(step.to, to, Math.exp((from.left - step.ticks - to.left) / SPREADS) + EVENLY / steps.size()));
            }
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
        Random random = new Random(seed);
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

    private synchronized int picks(Random random, Held[] picked, Aim[][] aims) {
        int out = 0;
        for (int i = 0; i < picked.length; i++) {
            if (!along.isEmpty() && random.nextDouble() < ALONG) {
                Leg leg = along.get(random.nextInt(along.size()));
                picked[out] = early(leg.from, random);
                Arrays.fill(aims[out++], leg.aim);
                continue;
            }
            Held one = pick(random);
            if (one == null) {
                break;
            }
            double sum = 0.0;
            for (Aim aim : one.place.aims) {
                sum += weight(aim);
            }
            for (int n = 0; n < THROWS; n++) {
                Aim aim = drawn(one.place.aims, random.nextDouble() * sum);
                aim.thrown++;
                aims[out][n] = aim;
            }
            one.tries++;
            one.cost = one.rank + PER_TRY * one.tries;
            one.place.open.add(one);
            picked[out++] = one;
        }
        return out;
    }

    private static Held early(Place place, Random random) {
        List<Held> all = new ArrayList<Held>(place.held.values());
        Held out = null;
        for (int i = 0; i < CHOICES; i++) {
            Held one = all.get(random.nextInt(all.size()));
            out = out == null || one.rank < out.rank ? one : out;
        }
        return out;
    }

    private Held pick(Random random) {
        while (true) {
            Place place = null;
            double least = Double.POSITIVE_INFINITY;
            for (Place some : begun) {
                double cost = some.open.isEmpty() ? Double.POSITIVE_INFINITY : some.cost();
                if (cost < least) {
                    least = cost;
                    place = some;
                }
            }
            if (place == null) {
                return null;
            }
            place.rounds++;
            Held one = null;
            if (random.nextDouble() < AT_RANDOM) {
                one = new ArrayList<Held>(place.held.values()).get(random.nextInt(place.held.size()));
                place.open.remove(one);
            }
            while (one == null || one.dropped) {
                one = place.open.poll();
                if (one == null) {
                    break;
                }
            }
            if (one != null && one.at.tick + LEAST_SHARE * one.left < best) {
                return one;
            }
        }
    }

    private static double weight(Aim aim) {
        return aim.weight / Math.sqrt(1 + aim.place.landings) / (1.0 + aim.thrown / TIRES);
    }

    private static Aim drawn(Aim[] aims, double at) {
        for (int i = 0; i < aims.length - 1; i++) {
            at -= weight(aims[i]);
            if (at <= 0.0) {
                return aims[i];
            }
        }
        return aims[aims.length - 1];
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
            along.clear();
            along.add(new Leg(from.place, aim));
            for (Held one = from; one.before != null; one = one.before) {
                along.add(new Leg(one.before.place, one.by));
            }
        }
        taker.ends(from.at, keys, yaws);
    }

    StepLand.Node lands(Held from, Aim aim, StepDart dart, FastPlayer p, int ticks) {
        StepLand.Node node = ground.under(p, world(from.at.tick + ticks));
        if (node == null && !p.onGround && (p.medium & StepDart.SOAKED) == 0) {
            return null;
        }
        Held next;
        synchronized (this) {
            Object key = node == null ? (Object) StepGround.cell((int) Math.floor(p.posX), (int) Math.round(p.posY * PER_BLOCK), (int) Math.floor(p.posZ)) : node;
            Place place = places.get(key);
            if (place == null) {
                if (node != null) {
                    return node;
                }
                place = new Place(from.place.node, Math.max(1.0, from.left - ONWARD * ticks));
                place.aims = from.place.aims;
                places.put(key, place);
            }
            place.landings++;
            next = new Held(new StepArrival(from.at, place.node, p.copy(), dart.keys(ticks), dart.yaws(ticks)), from, aim, place, place.left);
            if (!holds(next)) {
                return node;
            }
        }
        if (node != null) {
            taker.takes(next.at);
        }
        return node;
    }

    private boolean holds(Held next) {
        Place place = next.place;
        if (place.aims.length == 0) {
            return false;
        }
        long cell = cell(next.at.player);
        Held old = place.held.get(cell);
        if (old == null ? place.held.size() >= KEPT && next.rank >= place.worst : old.at.tick <= next.at.tick) {
            return false;
        }
        if (old != null) {
            old.dropped = true;
        }
        if (place.held.isEmpty()) {
            begun.add(place);
        }
        place.held.put(cell, next);
        place.open.add(next);
        place.soonest = Math.min(place.soonest, next.rank - HURRIES * next.at.tick);
        if (place.held.size() > KEPT) {
            Held out = worst(place.held.values());
            out.dropped = true;
            place.held.values().remove(out);
        }
        if (place.held.size() == KEPT) {
            place.worst = worst(place.held.values()).rank;
        }
        return true;
    }

    private static Held worst(Collection<Held> held) {
        Held out = null;
        for (Held one : held) {
            if (out == null || one.rank > out.rank) {
                out = one;
            }
        }
        return out;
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
