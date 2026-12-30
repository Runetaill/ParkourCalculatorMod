package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.LongAdder;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.ToDoubleFunction;
import java.util.function.BooleanSupplier;

final class StepDarts implements HeapFloor.Eased {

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
        private volatile double weight;
        private volatile int lost;
        private double value = Double.POSITIVE_INFINITY;
        private BitSet onward;
        private Place owner;
        private int slot;
        private final int direction;
        private volatile Thrown state = Thrown.NOTHING;

        private Thrown state() {
            if (state == Thrown.NOTHING) {
                synchronized (this) {
                    if (state == Thrown.NOTHING) {
                        state = new Thrown();
                    }
                }
            }
            return state;
        }

        private boolean isStuck() {
            Thrown now = state;
            return !now.landed && now.thrown > STUCK && now.least < WIDE_MISS;
        }

        private double left() {
            return step.ticks + place.left + PER_LOST * lost;
        }

        private int lost() {
            Thrown now = state;
            return now.landed ? 0 : Long.SIZE - Long.numberOfLeadingZeros(now.thrown / (now.least < WIDE_MISS ? NEAR_LOST : STUCK));
        }

        private Source source(Held from) {
            Thrown now = state();
            if (now.sources == null) {
                synchronized (this) {
                    now.sources = now.sources == null ? new ConcurrentHashMap<Place, Source>() : now.sources;
                }
            }
            Source known = now.sources.get(from.source());
            return known == null ? now.sources.computeIfAbsent(from.source(), key -> new Source()) : known;
        }

        private boolean waits() {
            Deque<Mend> known = state.waiting;
            return known != null && !known.isEmpty();
        }

        private Place next(Collection<Place> all) {
            Thrown now = state;
            return Collections.min(all, Comparator.comparingDouble((Place one) -> {
                Source known = now.sources == null ? null : now.sources.get(one);
                return known == null ? 0.0 : known.least * (1.0 + known.thrown / TIRES);
            }));
        }

        private boolean wants() {
            return state.hits < ENOUGH;
        }

        private synchronized void hits() {
            Thrown now = state();
            now.landed = true;
            if (++now.hits == ENOUGH) {
                now.hopes = null;
                now.waiting = null;
            }
        }

        private boolean carried(FastPlayer p) {
            return step == null || !StepBounces.springs(step.from) || step.carried(p.motionY);
        }

        private double weight(Held from) {
            if (step == null || !StepBounces.springs(step.from)) {
                return weight;
            }
            return carried(from.at.player) ? weight(from.left, left() + place.extra, from.place.aims.length) : 0.0;
        }

        private static double weight(double left, double after, int all) {
            return Math.exp((left - after) / SPREADS) + EVENLY / all;
        }

        private Aim(StepLand.Node from, StepLand.Node to, StepMap.Step step, Place place, double weight) {
            this.direction = (int) Math.floor(Math.atan2(to.z - from.z, to.x - from.x) / (2.0 * Math.PI) * DIRECTIONS + DIRECTIONS + 0.5) % DIRECTIONS;
            this.to = to;
            this.step = step;
            this.place = place;
            this.weight = weight;
        }

        Near near(Held from, SplittableRandom random) {
            Thrown now = state;
            if (!now.landed || random.nextInt(4) == 0) {
                return source(from).nearest[random.nextInt(NEAREST)];
            }
            Near[] known = now.farthest;
            return known == null ? null : known[random.nextBoolean() ? random.nextInt(known.length) : 2 * place.onward(random) + random.nextInt(2)];
        }

        void lands(Held from, StepDart.Throw how, FastPlayer p, int tick) {
            Thrown now = state();
            if (wants()) {
                hits();
            }
            Near[] known = now.farthest;
            if (known == null) {
                known = new Near[2 * DIRECTIONS];
                now.farthest = known;
            }
            for (int i = 0; i < known.length; i++) {
                double off = lag(p, tick, i);
                Near old = known[i];
                if (old == null || off < old.miss) {
                    known[i] = new Near(from, how, off);
                }
            }
        }

        void nears(Held from, StepDart.Throw how, double miss, StepDart dart, SplittableRandom random) {
            Thrown now = state();
            from.nears(this, how, miss, random);
            Source source = source(from);
            source.thrown++;
            source.least = Math.min(source.least, miss);
            now.least = Math.min(now.least, miss);
            int at = how.kind() % NEAREST;
            Near old = source.nearest[at];
            if (miss < FARTHEST && (old == null || miss <= old.miss)) {
                source.nearest[at] = new Near(from, how, miss);
            }
            if (wants() && miss < (to.hangs() || isStuck() ? WIDE_MISS : MOST_MISS)) {
                hopes(from, how, miss, dart);
            }
        }

        private synchronized void hopes(Held from, StepDart.Throw how, double miss, StepDart dart) {
            Thrown now = state();
            now.hopes = now.hopes == null ? new IdentityHashMap<Held, Near>(HOPES) : now.hopes;
            Near known = now.hopes.get(from);
            if (known != null && known.miss <= miss || from.mended == this && miss > CLOSER * from.missed) {
                return;
            }
            if (known == null && now.hopes.size() >= HOPES) {
                Near worst = Collections.max(now.hopes.values(), Comparator.comparingDouble(near -> near.miss));
                if (worst.miss <= miss) {
                    return;
                }
                now.hopes.remove(worst.from);
            }
            Near near = new Near(from, how, miss);
            near.keys = dart.keys(dart.crossed());
            near.yaws = dart.yaws(dart.crossed());
            now.hopes.put(from, near);
        }

        private void hopes() {
            Thrown now = state();
            if (now.hopes == null || now.hopes.isEmpty()) {
                return;
            }
            Near best = Collections.min(now.hopes.values(), Comparator.comparingDouble(near -> near.miss * (1 + source(near.from).mended)));
            source(best.from).mended++;
            now.hopes.remove(best.from);
            best.from.mended = this;
            best.from.missed = best.miss;
            now.waiting = now.waiting == null ? new ArrayDeque<Mend>() : now.waiting;
            for (int back = 0; back <= MOST_BACK && best.keys.length > 0; back++) {
                now.waiting.add(new Mend(best, back));
            }
        }

        void crosses(int ticks) {
            Thrown now = state();
            int[] known = now.crossed;
            if (known == null) {
                known = new int[SEEN];
                now.crossed = known;
            }
            int at = now.crossings;
            known[at & SEEN - 1] = ticks;
            now.crossings = at < Integer.MAX_VALUE ? at + 1 : SEEN;
        }

        int crossing(SplittableRandom random) {
            Thrown now = state;
            int known = now.crossed == null ? 0 : Math.min(now.crossings, SEEN);
            return known == 0 || random.nextInt(4) == 0 ? 0 : now.crossed[random.nextInt(known)];
        }
    }

    private static final class Thrown {
        private static final Thrown NOTHING = new Thrown();

        private int[] crossed;
        private int crossings;
        private long thrown;
        private volatile long mends = MENDS;
        private volatile long arrived;
        private volatile double least = Aim.FARTHEST;
        private volatile Map<Place, Source> sources;
        private Near[] farthest;
        private Map<Held, Near> hopes;
        private volatile Deque<Mend> waiting;
        private HopGoal pad;
        private volatile boolean landed;
        private volatile int hits;
    }

    private static final class Source {
        private final Near[] nearest = new Near[Aim.NEAREST];
        private double least = Aim.FARTHEST;
        private long thrown;
        private int mended;
    }

    static final class Held {
        final StepArrival at;
        final Held before;
        final Aim by;
        final Place place;
        final double left;
        private final double rank;
        private double cost;
        final StepDart.Throw how;
        int slots;
        int listed;
        int listedAlike;
        int picks;
        private int tries;
        private boolean dropped;
        private volatile Own own;
        private Aim mended;
        private double missed;

        FastWorld world(StepDarts darts, int ticks) {
            return at.worlds == null ? darts.world(at.tick + ticks) : at.worlds.at(at.tick + ticks);
        }

        FastPlayer[] states(StepDarts darts, int[] keys, float[] yaws) {
            return at.worlds == null ? ModelReplay.states(darts.worlds, at.tick, at.player, keys, yaws) : ModelReplay.states(at.worlds.from(at.tick), 0, at.player, keys, yaws);
        }

        Place source() {
            return before == null ? place : before.place;
        }

        Held beside(SplittableRandom random) {
            synchronized (place) {
                return place.kept.beside(this, random);
            }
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

        Held(StepArrival at, Held before, Aim by, Place place, StepDart.Throw how) {
            this.at = at;
            this.before = before;
            this.by = by;
            this.place = place;
            this.left = place.left(at.player);
            this.how = how;
            this.rank = rank(at.player, at.tick, left);
            this.cost = rank;
            at.held = this;
            place.opens();
        }
    }

    private static final class Mend {
        private final Near near;
        private final int back;

        private Mend(Near near, int back) {
            this.near = near;
            this.back = back;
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

    private static final class Wave {
        private final double after;
        private final Place place;
        private final Aim through;

        private Wave(double after, Place place, Aim through) {
            this.after = after;
            this.place = place;
            this.through = through;
        }
    }

    static final class Place {
        private static final Aim[] NOWHERE = {};
        private final StepLand.Node node;
        private final double left;
        private final Place base;
        private double now;
        private double first;
        volatile double extra;
        private final BitSet onward = new BitSet();
        private long[] cells;
        private Held[] held;
        private Held[] far;
        private double[] lags;
        private int count;
        StepKept kept;
        private PriorityQueue<Held> open;
        private Aim[] aims;
        private Aim[] into = NOWHERE;
        private List<Aim> through;
        private double soonest = Double.POSITIVE_INFINITY;
        private volatile double worst = Double.POSITIVE_INFINITY;
        private volatile double cost = Double.POSITIVE_INFINITY;
        private long rounds;
        private volatile long landings;

        Place(StepLand.Node node, double left) {
            this.node = node;
            this.left = left;
            this.base = this;
        }

        private Place(Place of) {
            this.node = of.node;
            this.left = of.left;
            this.aims = of.aims;
            this.base = of.base;
        }

        private synchronized boolean isBegun() {
            return count > 0;
        }

        private synchronized void opens() {
            if (held == null) {
                cells = new long[KEPT + 1];
                held = new Held[KEPT + 1];
                far = new Held[2 * DIRECTIONS];
                lags = new double[2 * DIRECTIONS];
                kept = new StepKept();
                open = new PriorityQueue<Held>(Comparator.comparingDouble((Held one) -> one.cost));
            }
        }

        private double left(FastPlayer p) {
            if (aims == null || !StepBounces.springs(node)) {
                return left;
            }
            return Arrays.stream(aims).filter(aim -> aim.step != null && aim.carried(p)).mapToDouble(aim -> aim.step.ticks + aim.place.left).min().orElse(LOST);
        }

        private boolean carries(FastPlayer p, BitSet onward) {
            boolean out = false;
            for (int i = 0; i < aims.length; i++) {
                if (!onward.get(i) && aims[i].step != null && aims[i].carried(p)) {
                    onward.set(i);
                    out = true;
                }
            }
            return out;
        }

        private double least(BitSet onward, ToDoubleFunction<Aim> value) {
            return onward.stream().mapToDouble(i -> value.applyAsDouble(aims[i])).min().orElse(LOST);
        }

        private double extra() {
            return onward.isEmpty() || now >= LOST ? extra : least(onward, aim -> aim.left() + aim.place.extra) - least(onward, aim -> aim.step.ticks + aim.place.left);
        }

        private void weighs() {
            cost = open.isEmpty() ? Double.POSITIVE_INFINITY : soonest + base.extra + PER_DOUBLING * Math.log(1 + rounds) / LOG_2;
        }

        private Aim stuck() {
            for (Aim aim : aims) {
                if (aim.place.left < left && aim.isStuck()) {
                    return aim;
                }
            }
            return null;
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
            for (int i = 0; far != null && i < far.length; i++) {
                if (far[i] == null || lag(p, tick, i) < lags[i]) {
                    return true;
                }
            }
            return far == null;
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

        private void widens() {
            for (int i = 0; i < count; i++) {
                kept.takes(held[i]);
            }
            for (Held one : far) {
                if (one != null && one.slots == 0) {
                    kept.takes(one);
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
            soonest = Math.min(soonest, next.rank - next.at.tick);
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

    private static final double LOST = 1000.0;
    private static final double PER_SPEED = 40.0;
    private static final double PER_BOUNCE = 20.0;
    private static final double PER_DOUBLING = 8.0;
    private static final double LOG_2 = Math.log(2.0);
    private static final double PER_TRY = 1.5;
    private static final double SPREADS = 4.0;
    private static final double MOST_MISS = 0.5;
    private static final double WIDE_MISS = 1.5;
    private static final int STUCK = 4000;
    private static final double ASKED = 1.0;
    private static final double PER_LOST = 40.0;
    private static final int SPRUNG = 4;
    private static final int NEAR_LOST = 64 * STUCK;
    static final int QUIET = 20000;
    private static final int MENDS = 150;
    private static final int MENDS_LATER = 50;
    private static final long THROW_NANOS = 27_000L;
    private static final int HOPES = 48;
    private static final int ENOUGH = 8;
    private static final double CLOSER = 0.5;
    private static final double RIM = 0.00199;
    private static final int MOST_BACK = 2;
    private static final long MEND_NANOS = 100_000_000L;
    private static final double TIRES = 200.0;
    private static final double EVENLY = 0.1;
    private static final double AT_RANDOM = 0.3;
    private static final double LEAST_SHARE = 0.5;
    private static final double WIDER = 0.5;
    private static final long LATER = 100L;
    private static final double VARIED = 0.25;
    private static final double BOUNCES = 0.1;
    private static final double ALONG = 0.8;
    private static final int CHOICES = 4;
    private static final int KEPT = 64;
    private static final double SUITED = 0.5;
    static final int DIRECTIONS = 16;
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
    private static final int MOST_KEPT = (int) Math.min(1_000_000L, Runtime.getRuntime().maxMemory() / 10_000L);
    private static final int LOOKS = 4096;
    private static final double SPARED = 0.75;
    private static final long LOOKS_PER_THROW = 40L;

    static final double[] ALONG_X = new double[DIRECTIONS];
    static final double[] ALONG_Z = new double[DIRECTIONS];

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
    private final Place[] places;
    private final ReentrantLock ranking = new ReentrantLock();
    private final LongAdder threw = new LongAdder();
    private volatile boolean outdated;
    private volatile long ranksAt;
    private final Map<Long, Place> beside = new ConcurrentHashMap<Long, Place>();
    private volatile boolean gathers;
    private boolean ranked;
    private final List<Place> begun = new CopyOnWriteArrayList<Place>();
    final Queue<Map<FastWorld, StepMend>> desks = new ConcurrentLinkedQueue<Map<FastWorld, StepMend>>();
    private final double lowest;
    private final Held begins;
    private volatile double nearest = Double.POSITIVE_INFINITY;
    volatile long quiet;
    private volatile Leg[] along = new Leg[0];
    private volatile int best = Integer.MAX_VALUE;
    private final AtomicInteger taken = new AtomicInteger();

    StepDarts(FastWorld[] worlds, FastPlayer start, RouteGoal goal, StepLand land, StepMap map, Taker taker) {
        this.worlds = worlds;
        this.goal = GoalReach.of(goal);
        this.wanted = goal;
        this.taker = taker;
        this.ground = new StepGround(land, true);
        this.places = new Place[land.nodes.size()];
        HeapFloor.eases(this);
        double low = start.posY;
        for (StepLand.Node node : land.nodes) {
            double left = map.plain(node);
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
        turnsRound();
        spreads();
        for (Place place : places) {
            if (place != null) {
                place.first = place.now;
            }
        }
        StepLand.Node under = ground.under(start, ModelReplay.at(worlds, 0));
        Place first = under == null ? null : places[under.id];
        if (first == null) {
            first = places[land.start.id];
        }
        begins = first == null ? null : new Held(new StepArrival(first.node, start.copy()), null, null, first, null);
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
            at = new Held(new StepArrival(at.at, node, end, pressed, turned), at, by, place, null);
            holds(at, cell(end));
            pressed = new int[0];
            turned = new float[0];
        }
    }

    Held hears(StepArrival next) {
        if (next.guessed || next.held != null) {
            return next.held;
        }
        if (next.before == null) {
            return begins;
        }
        Held from = hears(next.before);
        Place place = places[next.node.id];
        if (from == null || place == null) {
            return null;
        }
        Aim by = Arrays.stream(from.place.aims).filter(aim -> aim.place == place).findFirst().orElseGet(() -> new Aim(from.place.node, next.node, null, place, 0.0));
        Held out = new Held(next, from, by, place, null);
        if (place.aims.length == 0) {
            return out;
        }
        holds(out, cell(next.player) ^ presses(next));
        synchronized (place) {
            if (place.furthers(next.player, next.tick)) {
                place.furthers(out);
            }
            if (place.rounds >= LATER && place.kept.wants(next.player, next.tick, next.worlds, from.place)) {
                place.kept.takes(out);
            }
        }
        return out;
    }

    private Aim[] aims(Place from, List<StepMap.Step> steps) {
        List<Aim> out = new ArrayList<Aim>();
        for (StepMap.Step step : steps) {
            Place to = places[step.to.id];
            if (to != null && step.doors.isEmpty()) {
                out.add(new Aim(from.node, step.to, step, to, Aim.weight(from.left, step.ticks + to.left, steps.size())));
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

    private void mends(Aim aim, Map<FastWorld, StepMend> desks, BooleanSupplier slice, BooleanSupplier over) {
        do {
            Mend next = !aim.wants() || aim.state.thrown < aim.state.mends && !aim.waits() ? null : next(aim);
            if (next == null) {
                return;
            }
            mends(aim, next, desks, over);
        } while (!slice.getAsBoolean() && !over.getAsBoolean());
    }

    private Mend next(Aim aim) {
        synchronized (aim) {
            Thrown now = aim.state();
            if (!aim.waits() && now.thrown >= now.mends) {
                now.pad = now.pad == null ? pad(aim.to) : now.pad;
                now.mends = now.pad == null ? Long.MAX_VALUE : now.thrown + MENDS_LATER;
                if (now.pad != null) {
                    aim.hopes();
                }
            }
            return aim.waits() ? now.waiting.poll() : null;
        }
    }

    private HopGoal pad(StepLand.Node to) {
        if (to.swims()) {
            return StepTrial.boost(to);
        }
        if (to.dips()) {
            return StepTrial.dip(ground.goal(to), to);
        }
        RouteGoal land = to.aim ? wanted : ground.goal(to);
        return to.hangs() ? StepTrial.holding(to).inside(-RIM) : land == null || !to.stands() ? null : StepTrial.on(land, to);
    }

    private void mends(Aim aim, Mend next, Map<FastWorld, StepMend> desks, BooleanSupplier over) {
        Near near = next.near;
        Held from = near.from;
        List<Held> legs = new ArrayList<Held>();
        while (from.before != null && legs.size() < next.back && from.before.at.worlds == from.at.worlds) {
            legs.add(0, from);
            from = from.before;
        }
        FastWorld still = legs.size() < next.back ? null : still(from, near.from.at.tick + near.keys.length + StepMend.LATEST - from.at.tick);
        if (still == null) {
            return;
        }
        long began = StepClock.nanos();
        Held first = from;
        desks.computeIfAbsent(still, StepMend::new).lands(from.at.player, legs, near, aim.to, aim.state.pad, () -> !aim.wants() || StepClock.nanos() - began > MEND_NANOS || over.getAsBoolean(), (keys, yaws, cuts) -> joins(first, legs, aim, keys, yaws, cuts));
        synchronized (aim) {
            Thrown now = aim.state();
            now.mends = Math.max(now.mends, now.thrown) + (StepClock.nanos() - began) / THROW_NANOS;
        }
    }

    private FastWorld still(Held from, int ticks) {
        FastWorld out = from.world(this, 0);
        for (int t = 1; t <= ticks && out != null; t++) {
            out = from.world(this, t) == out ? out : null;
        }
        return out;
    }

    boolean joins(Held from, List<Held> legs, Aim aim, int[] keys, float[] yaws, int[] cuts) {
        FastPlayer[] states = from.states(this, keys, yaws);
        Held at = from;
        int since = 0;
        for (int i = 0; i <= legs.size(); i++) {
            int to = i < legs.size() ? cuts[i] : keys.length;
            Aim by = i < legs.size() ? legs.get(i).by : aim;
            if (to <= since || to >= states.length) {
                return false;
            }
            int[] pressed = Arrays.copyOfRange(keys, since, to);
            float[] turned = Arrays.copyOfRange(yaws, since, to);
            if (i == legs.size() && reaches(states[to])) {
                aim.hits();
                ends(at, aim, pressed, turned);
                return true;
            }
            StepLand.Node under = ground.under(states[to], at.world(this, to - since));
            Place place = under == null ? null : places[under.id];
            if (place == null || place.aims.length == 0 || i < legs.size() && place == at.place) {
                if (i == legs.size()) {
                    return false;
                }
                continue;
            }
            Held next = new Held(new StepArrival(at.at, place.node, states[to].copy(), pressed, turned), at, by, place, null);
            place.landings++;
            holds(next, cell(states[to]) ^ presses(next.at));
            taker.takes(next.at);
            at = next;
            since = to;
        }
        aim.hits();
        return true;
    }

    void run(long seed, BooleanSupplier over) {
        run(seed, over, over);
    }

    void run(long seed, BooleanSupplier slice, BooleanSupplier over) {
        SplittableRandom random = new SplittableRandom(seed);
        Map<FastWorld, StepMend> idle = desks.poll();
        Map<FastWorld, StepMend> desk = idle == null ? new IdentityHashMap<FastWorld, StepMend>() : idle;
        throwsOn(random, new StepDart(this, random), desk, slice, over);
        desks.add(desk);
    }

    private void throwsOn(SplittableRandom random, StepDart dart, Map<FastWorld, StepMend> desk, BooleanSupplier slice, BooleanSupplier over) {
        Held[][] picked = new Held[PICKED][THROWS];
        Aim[][] aims = new Aim[PICKED][THROWS];
        while (!slice.getAsBoolean() && !over.getAsBoolean()) {
            int all = picks(random, picked, aims);
            if (all == 0) {
                return;
            }
            quiet += all * THROWS;
            threw.add(all * THROWS);
            ranksOnceDue();
            boolean mends = quiet > QUIET || best < Integer.MAX_VALUE;
            for (int i = 0; i < all; i++) {
                for (int n = 0; n < THROWS; n++) {
                    if (aims[i][n] == null) {
                        dart.varies(picked[i][n]);
                    } else {
                        dart.flies(picked[i][n], aims[i][n]);
                        if (mends) {
                            mends(aims[i][n], desk, slice, over);
                        }
                        if (aims[i][n].lost() != aims[i][n].lost) {
                            aims[i][n].lost = aims[i][n].lost();
                            outdated = true;
                        }
                    }
                }
            }
        }
    }

    private void bounces(Held next) {
        synchronized (beside) {
            boolean more = next.place.carries(next.at.player, next.place.onward);
            Aim by = next.by;
            if (by != null && by.place == next.place) {
                by.onward = by.onward == null ? new BitSet() : by.onward;
                boolean first = by.onward.isEmpty();
                more |= next.place.carries(next.at.player, by.onward);
                if (first && !by.onward.isEmpty() && by.owner != null) {
                    next.place.through = next.place.through == null ? new ArrayList<Aim>() : next.place.through;
                    next.place.through.add(by);
                }
            }
            outdated |= more;
        }
        ranksOnceDue();
    }

    void hears(List<StepArrival> all) {
        gathers = true;
        all.forEach(this::hears);
        gathers = false;
        ranksOnceDue();
    }

    private void ranksOnceDue() {
        if (!outdated || gathers || threw.sum() < ranksAt || !ranking.tryLock()) {
            return;
        }
        try {
            outdated = false;
            long looks;
            synchronized (beside) {
                looks = ranks();
            }
            ranksAt = threw.sum() + looks / LOOKS_PER_THROW;
        } finally {
            ranking.unlock();
        }
    }

    private long ranks() {
        ranked = true;
        long looks = spreads();
        for (Place place : places) {
            if (place != null && place.now < LOST) {
                place.extra = place.now - place.first;
            }
        }
        begun.forEach(StepDarts::weighsAims);
        for (int i = 0; i < SPRUNG; i++) {
            for (Place place : begun) {
                place.extra = place.extra();
            }
        }
        for (Place place : begun) {
            synchronized (place) {
                place.weighs();
            }
        }
        return looks;
    }

    private void begins(Place place) {
        begun.add(place);
        synchronized (beside) {
            if (ranked) {
                weighsAims(place);
            }
        }
    }

    private static void weighsAims(Place place) {
        double now = place.base.now;
        if (now < LOST) {
            for (Aim one : place.aims) {
                one.weight = Aim.weight(now, one.value, place.aims.length);
            }
        }
    }

    private void turnsRound() {
        int[] all = new int[places.length];
        for (Place place : places) {
            for (int i = 0; place != null && i < place.aims.length; i++) {
                all[place.aims[i].to.id]++;
            }
        }
        for (Place place : places) {
            if (place != null) {
                place.into = new Aim[all[place.node.id]];
            }
        }
        for (Place place : places) {
            for (int i = 0; place != null && i < place.aims.length; i++) {
                Aim aim = place.aims[i];
                aim.owner = place;
                aim.slot = i;
                aim.place.into[--all[aim.to.id]] = aim;
            }
        }
    }

    private long spreads() {
        long looks = 0L;
        PriorityQueue<Wave> waves = new PriorityQueue<Wave>(Comparator.comparingDouble((Wave wave) -> wave.after));
        for (Place place : places) {
            if (place != null) {
                place.now = place.node.aim || place.aims.length == 0 ? place.left : Double.POSITIVE_INFINITY;
                looks += place.aims.length;
                for (Aim aim : place.aims) {
                    aim.value = Double.POSITIVE_INFINITY;
                }
                if (place.now < Double.POSITIVE_INFINITY) {
                    waves.add(new Wave(place.now, place, null));
                }
            }
        }
        for (Wave next = waves.poll(); next != null; next = waves.poll()) {
            if (next.through != null) {
                spreads(next.through, next.after, waves);
            } else if (next.after <= next.place.now) {
                looks += next.place.into.length;
                for (Aim aim : next.place.into) {
                    if (aim.onward == null || aim.onward.isEmpty()) {
                        spreads(aim, next.after, waves);
                    }
                }
            }
        }
        return looks;
    }

    private static void spreads(Aim aim, double left, PriorityQueue<Wave> waves) {
        if (aim.value < Double.POSITIVE_INFINITY) {
            return;
        }
        aim.value = aim.step.ticks + left + PER_LOST * aim.lost;
        Place from = aim.owner;
        if (aim.value < from.now) {
            from.now = aim.value;
            waves.add(new Wave(from.now, from, null));
        }
        for (int i = 0; from.through != null && i < from.through.size(); i++) {
            Aim before = from.through.get(i);
            if (before.value == Double.POSITIVE_INFINITY && before.onward.get(aim.slot)) {
                waves.add(new Wave(aim.value, null, before));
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
            if (one.at.keys.length > 0 && random.nextDouble() < VARIED) {
                Arrays.fill(picked[out], one);
                Arrays.fill(aims[out++], null);
                continue;
            }
            draws(one, aims[out], random);
            suits(one, aims[out], picked[out], random);
            out++;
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
                if (place.rounds == LATER) {
                    place.widens();
                }
                if (place.kept.count() > 0 && random.nextDouble() < WIDER) {
                    Aim stuck = place.stuck();
                    one = stuck == null ? place.kept.pick(random, best) : place.kept.from(stuck.next(place.kept.sources()), random);
                    if (one.at.tick + LEAST_SHARE * one.left < best) {
                        one.picks++;
                        place.weighs();
                        return one;
                    }
                    place.kept.forgets(one);
                    one = null;
                }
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
            Held far = one.place.far[2 * aims[n].direction + random.nextInt(2)];
            boolean keeps = one.slots > 0 && aims[n].isStuck();
            out[n] = !keeps && random.nextDouble() < SUITED && aims[n].carried(far.at.player) ? far : one;
        }
    }

    private static double lag(FastPlayer p, int tick, int way) {
        double ahead = (p.posX + CARRIES * p.motionX) * ALONG_X[way / 2] + (p.posZ + CARRIES * p.motionZ) * ALONG_Z[way / 2];
        return tick - ahead * ((way & 1) == 0 ? PER_OFF : PER_OFF_FAR);
    }

    private static void draws(Held one, Aim[] out, SplittableRandom random) {
        Aim[] aims = one.place.aims;
        double[] upTo = new double[aims.length];
        double sum = 0.0;
        for (int i = 0; i < aims.length; i++) {
            Aim aim = aims[i];
            boolean asked = aim.place != one.place && aim.carried(one.at.player) && aim.place.stuck() != null;
            double weight = asked ? Math.max(aim.weight(one), ASKED) : aim.weight(one);
            sum += weight / (Math.sqrt(1 + (asked ? aim.state.arrived : aim.place.landings)) * (1.0 + aim.state.thrown / TIRES));
            upTo[i] = sum;
        }
        for (int n = 0; n < out.length; n++) {
            int at = Arrays.binarySearch(upTo, random.nextDouble() * sum);
            out[n] = aims[Math.min(at < 0 ? -1 - at : at, aims.length - 1)];
            out[n].state().thrown++;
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
            legs.removeIf(leg -> !leg.from.isBegun());
            along = legs.toArray(new Leg[0]);
        }
        taker.ends(from.at, keys, yaws);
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
        by(from, aim, place).state().arrived++;
        if (place.aims.length == 0) {
            return node;
        }
        int tick = from.at.tick + ticks;
        long cell = cell(p) ^ presses(from.at);
        boolean further;
        boolean keeps = place.count < KEPT || rank(p, tick, place.left(p)) < place.worst;
        synchronized (place) {
            int known = keeps ? place.find(cell) : -1;
            keeps &= known < 0 || place.held[known].at.tick > tick;
            further = place.furthers(p, tick);
        }
        boolean wider;
        synchronized (place) {
            wider = place.rounds >= LATER && place.kept.wants(p, tick, from.at.worlds, from.place);
        }
        if (!keeps && !further && !wider) {
            return node;
        }
        Held next = new Held(new StepArrival(from.at, place.node, p.copy(), dart.keys(ticks), dart.yaws(ticks)), from, by(from, aim, place), place, dart.how());
        if (wider) {
            synchronized (place) {
                place.kept.takes(next);
            }
            if (taken.incrementAndGet() % LOOKS == 0) {
                forgets(HeapFloor.share(MOST_KEPT, this));
            }
        }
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

    @Override
    public void eases() {
        forgets(0L);
    }

    private synchronized void forgets(long most) {
        long all = 0;
        for (Place place : begun) {
            all += place.kept.count();
        }
        if (all <= most) {
            return;
        }
        List<Place> dearest = new ArrayList<Place>(begun);
        Map<Place, Double> costs = new IdentityHashMap<Place, Double>();
        dearest.forEach(place -> costs.put(place, place.cost));
        dearest.sort(Comparator.comparingDouble(costs::get).reversed());
        for (Place place : dearest) {
            if (all <= most * SPARED) {
                return;
            }
            synchronized (place) {
                all -= place.kept.count();
                place.kept.clears();
            }
        }
    }

    private static Aim by(Held from, Aim aim, Place place) {
        if (aim.place != place) {
            for (Aim one : from.place.aims) {
                if (one.place == place) {
                    return one;
                }
            }
        }
        return aim;
    }

    private Place beside(Held from, FastPlayer p) {
        long key = StepGround.cell((int) Math.floor(p.posX), (int) Math.round(p.posY * PER_BLOCK), (int) Math.floor(p.posZ));
        return beside.computeIfAbsent(key, k -> new Place(from.place));
    }

    private boolean holds(Held next, long cell) {
        Place place = next.place;
        if (next.left < nearest) {
            nearest = next.left;
            quiet = 0;
        }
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
            begins(place);
        }
        if (StepBounces.springs(place.node) && place == place.base) {
            bounces(next);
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

    static long part(double value, int bits) {
        return (long) Math.floor(value) & (1L << bits) - 1L;
    }
}
