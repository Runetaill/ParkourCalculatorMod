package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.ToDoubleFunction;

final class StepMap {

    static final double NEVER = 1.0e8;
    static final double UNKNOWN = 1.0e9;
    static final double STRONGER = 0.05;
    private static final double WIDEST = 70.0;
    private static final double GRADES = 0.02;
    static final double FINE = 0.004;
    private static final double STROLL = 30.0;
    private static final double LONGEST_STROLL = 45.0;
    private static final double SHARED = 0.7;
    private static final double FAILED = 3.0;
    private static final double SURELY = 0.8;
    private static final double CLOSER = 2.0;
    private static final double FAILED_ALIKE = 0.5;
    private static final double SPENT_ALIKE = 0.15;
    private static final double INTO_DOUBLES = 2.5;
    private static final double INTO_SHARE = 0.017;
    private static final int INTO_ASKERS = 3;
    private static final double INTO_WIDE = 4.0;
    private static final double INTO_UP = 0.6;
    private static final double DOUBLES = 1.5;
    private static final double SHARE = 0.04;
    private static final double DEAREST = 10000.0;
    private static final double RULED_OUT = 40000.0;
    private static final int COUNTED = 8;
    private static final double SHORT = 1.0;
    private static final int SHORT_TRIES = 2;
    private static final double SAME_GAP = 1.0e-6;
    private static final int ENOUGH = 3;
    private static final int HORIZON = 200;
    private static final int ASIDE = 5;
    private static final double WIDER = 0.5;
    private static final double FAR_PRESS = 60.0;
    private static final double OPENED = 10.0;
    private static final double PERHAPS = 60.0;
    private static final double GUESSED = 15.0;
    private static final double SOAKS_FIRST = 1.0;
    private static final double DOUBTED = 200.0;
    private static final int ONE_JUMP = 14;
    private static final int SURE_AFTER = 3;
    static final int GONE = 1 << 20;
    private static final double QUIET = 10.0;
    private static final double TOO_LATE = 30.0;

    private volatile double doubles = DOUBLES;
    private volatile double intoDoubles = INTO_DOUBLES;

    private static final class Tried {
        private static final Tried NOTHING = new Tried();

        private volatile double carrying = Double.MAX_VALUE;
        private volatile double weakest = -1.0;
        private volatile byte[] grades = {};
        private volatile double[] bounces;
        private double cost;
        private boolean asked;
        private int[] missed;
        private int deep;
        private int failures;
        private long spent;
        private int starts;
        private int least;
        private volatile double after;
        private int falseBounces;
        private boolean bounced;
        private double weak = -UNKNOWN;
        private double sprung;
        private double stronger;
        private double doubts;
        private double refused;
        private double runs;
        private volatile StepArrival struck;
        private volatile StepArrival sure;

        private Tried() {
        }

        private Tried(Tried was) {
            asked = was.asked;
            cost = was.cost;
            missed = was.missed == null ? null : was.missed.clone();
            deep = was.deep;
            failures = was.failures;
            spent = was.spent;
            starts = was.starts;
            least = was.least;
            after = was.after;
            falseBounces = was.falseBounces;
            bounced = was.bounced;
            weak = was.weak;
            sprung = was.sprung;
            stronger = was.stronger;
        }

        private boolean landed() {
            return asked && cost < NEVER;
        }
    }

    private static final class Rise {
        private static final Rise NONE = new Rise(0.0, 0.0, 0.0);
        private static final Rise PRESSED = new Rise(0.0, 0.0, PERHAPS);

        private final double high;
        private final double weaker;
        private final double doubts;

        private Rise(double high, double weaker, double doubts) {
            this.high = high;
            this.weaker = weaker;
            this.doubts = doubts;
        }
    }

    final class Step {
        final StepLand.Node from;
        final StepLand.Node to;
        final int ticks;
        final boolean swims;
        final boolean beside;
        final double bounce;
        final List<StepLand.Hop> springs;
        private volatile Rise rise;
        final boolean rushed;
        private final StepLand.Hop leaves;
        private final boolean guessed;
        final Alike alike;
        private final Alike rung;
        final List<StepDoors.Door> doors;
        final StepLand.Node edge;
        List<Step> legs = Collections.emptyList();
        private final Step soaks;
        private Step behind;
        StepScout.Look look;
        int freshed;
        private volatile Tried tried = Tried.NOTHING;
        private volatile boolean never;
        private boolean judged;
        private volatile Step later;
        private int id = -1;
        private float odds = -1.0F;
        StepWeigh.Known weighed = StepWeigh.Known.NOTHING;

        private Step(StepLand.Node from, StepLand.Node to, Way way, Alike alike, boolean beside) {
            this.beside = beside;
            this.from = from;
            this.to = to;
            this.ticks = Math.max(1, (int) way.ticks);
            this.swims = way.swims;
            this.bounce = to.bounce > 0.0 ? strongest(from, to, swims) : 0.0;
            this.springs = way.springs;
            this.rushed = way.rushed;
            this.guessed = way.guessed;
            this.leaves = way.leaves;
            this.alike = alike;
            this.rung = to.hangs() ? rungs.computeIfAbsent((long) (from.part & 0xFFFFF) << 24 | to.id & 0xFFFFFF, k -> new Alike()) : alike;
            this.doors = way.doors;
            this.edge = way.edge == null ? from : way.edge;
            this.soaks = way.soaks;
            this.rise = way.rises == 0.0 && way.weaker == 0.0 ? Rise.NONE : new Rise(way.rises, way.weaker, 0.0);
        }

        double risk() {
            if (odds < 0.0F) {
                odds = beside || from.part == to.part ? 0.0F : (float) StepOdds.price(this);
            }
            return odds;
        }

        private double guess() {
            return !guessed ? 0.0 : map.isOpen() ? GUESSED : DOUBTED;
        }

        private double doubts() {
            Tried now = tried;
            return now == Tried.NOTHING ? guess() : now.doubts;
        }

        StepArrival sure() {
            return tried.sure;
        }

        void sure(StepArrival landing) {
            tried().sure = landing;
        }

        Step opened() {
            return new Step(from, to, new Way(this), new Alike(), beside);
        }

        private void recalls(Step was, boolean same) {
            double doubts = was.never && !same ? guess() : was.doubts();
            never = was.never && same;
            double soaked = tried.refused;
            double run = same ? was.tried.runs : 0.0;
            tried = was.tried == Tried.NOTHING ? Tried.NOTHING : new Tried(was.tried);
            if (tried != Tried.NOTHING || soaked > 0.0 || run > 0.0 || doubts != guess()) {
                Tried now = tried();
                now.doubts = doubts;
                now.refused = soaked;
                now.runs = run;
            }
            look = was.look;
            weighed = was.weighed;
            was.later = this;
        }

        private Tried tried() {
            if (tried == Tried.NOTHING) {
                synchronized (this) {
                    if (tried == Tried.NOTHING) {
                        Tried first = new Tried();
                        first.doubts = guess();
                        tried = first;
                    }
                }
            }
            return tried;
        }

        private double strongest(StepLand.Node from, StepLand.Node to, boolean swims) {
            double out = 0.0;
            for (StepLand.Hop hop : to.back) {
                if (hop.from == from || alongside(hop.from, from)) {
                    out = Math.max(out, hop.by.bounce);
                }
            }
            return Math.min(out, to.bounce);
        }

        boolean carried(double speed) {
            return !weighed.closes(speed) && carriedUp(speed);
        }

        boolean carriedUp(double speed) {
            Tried now = tried;
            return (falls() || speed >= now.carrying || (now.weakest < StepLand.JUMP || speed >= now.weakest) && carries(speed)) && flown(speed);
        }

        private boolean flown(double speed) {
            if (leaves == null || speed <= StepLand.JUMP) {
                return true;
            }
            int grade = StepLand.grade(speed);
            Tried now = tried();
            byte known = grade < now.grades.length ? now.grades[grade] : 0;
            if (known == 0) {
                known = (byte) (map.lands(leaves, grade) ? 1 : 2);
                synchronized (this) {
                    if (grade >= now.grades.length) {
                        now.grades = Arrays.copyOf(now.grades, grade + 1);
                    }
                    now.grades[grade] = known;
                }
            }
            return known == 1;
        }

        void tightens() {
            double least = weakest();
            while (leaves != null && least < from.bounce && !flown(least + FINE)) {
                least = StepLand.JUMP + StepLand.grade(least + FINE) * StepLand.GRADE;
            }
            tried().weakest = least;
        }

        void readies(double speed) {
            if (leaves != null && speed > StepLand.JUMP && (falls() || carries(speed))) {
                map.lands(leaves, StepLand.grade(speed));
            }
        }

        private boolean falls() {
            return springs.isEmpty() && rise.high <= 0.0 && rise.weaker <= 0.0;
        }

        private boolean carries(double speed) {
            if (StepFlight.apex(Math.max(speed, StepLand.JUMP)) < rise.high || Math.max(speed, StepLand.JUMP) <= rise.weaker) {
                return false;
            }
            for (StepLand.Hop hop : springs) {
                if (!StepLand.carries(speed, hop)) {
                    return false;
                }
            }
            if (!falls()) {
                Tried now = tried();
                now.carrying = Math.min(now.carrying, speed);
            }
            return true;
        }

        double weakest() {
            return Math.max(needs(), weighed.least());
        }

        double needs() {
            if (falls()) {
                return 0.0;
            }
            Tried now = tried();
            if (now.weakest < 0.0) {
                double out = StepLand.JUMP;
                while (out > 0.0 && out < from.bounce && !carries(out)) {
                    out += GRADES;
                }
                double lacks = Math.max(0.0, out - GRADES);
                while (out - lacks > FINE) {
                    double half = (out + lacks) / 2.0;
                    if (carries(half)) {
                        out = half;
                    } else {
                        lacks = half;
                    }
                }
                now.weakest = lacks;
            }
            return now.weakest;
        }

        double bounced(double least) {
            Tried now = tried();
            if (now.bounces == null) {
                double[] all = new double[1 + (int) Math.ceil(Math.max(0.0, from.bounce - StepLand.JUMP) / FINE)];
                for (int i = 0; i < all.length; i++) {
                    double speed = StepBounces.strength(StepLand.JUMP + i * FINE, to.height - from.height);
                    all[i] = i == 0 ? speed : Math.max(all[i - 1], speed);
                }
                now.bounces = all;
            }
            int grade = Arrays.binarySearch(now.bounces, least);
            return StepLand.JUMP + ((grade < 0 ? -1 - grade : grade) - 1) * FINE;
        }

        void spends(long nanos) {
            if (later != null) {
                later.spends(nanos);
                return;
            }
            if (!landed()) {
                tried().spent += nanos;
                alike.learned().spent += nanos;
                misses(nanos);
            }
        }

        private void misses(long nanos) {
            for (StepLand.Node node : map.nodes) {
                if (near(node, to) && !reached[node.id]) {
                    synchronized (intos) {
                        Into one = intos[node.id] == null ? new Into() : intos[node.id];
                        one.misses(id, HopRects.gap(from.rects, node.rects), nanos);
                        intos[node.id] = one;
                    }
                }
            }
        }

        private void reaches() {
            if (!reached[to.id]) {
                reached[to.id] = true;
                map.nodes.stream().filter(node -> near(node, to)).forEach(node -> intos[node.id] = null);
            }
        }

        private double around() {
            Into one = intos[to.id];
            return one == null || !one.asked ? 0.0 : one.price(gap(), intoDoubles);
        }

        void seeks(long nanos, boolean lands) {
            if (later != null) {
                later.seeks(nanos, lands);
                return;
            }
            if (lands) {
                reaches();
            } else if (!landed()) {
                misses(nanos);
            }
        }

        long spent() {
            return tried.spent;
        }

        double doubted() {
            return landed() ? 0.0 : price() - price(0.0);
        }

        private double price() {
            return price(Math.max(Math.max(doubts(), Math.max(tried.refused, tried.runs)), outOfReach() ? DEAREST : 0.0));
        }

        private boolean outOfReach() {
            Learned known = alike.learned;
            return known.outOfReach && known.more >= NEVER && gap() >= known.shortGap - SAME_GAP;
        }

        private double gap() {
            return HopRects.gap(from.rects, to.rects);
        }

        void fallsShort(double off, boolean fast) {
            if (later != null) {
                later.fallsShort(off, fast);
                return;
            }
            if (!landed() && off < UNKNOWN) {
                alike.learned().fallsShort(off, gap(), fast);
            }
        }

        private double price(double doubts) {
            double seconds = Math.max(tried.spent, SPENT_ALIKE * alike.learned.spent) / 1.0e9;
            double failed = FAILED * Math.min(COUNTED, Math.max(tried.failures, FAILED_ALIKE * alike.learned.failures));
            for (Step leg : legs) {
                failed += leg.landed() ? 0.0 : leg.cost() - leg.ticks;
            }
            failed += soaks == null || soaks.landed() ? 0.0 : SOAKS_FIRST + soaks.price();
            return failed + Math.max(around(), seconds <= 0.0 ? doubts : Math.max(doubts, Math.min(DEAREST, FAILED * (Math.pow(2.0, seconds / doubles) - 1.0))));
        }

        void bounces(boolean once) {
            Tried now = tried();
            now.bounced |= once;
            now.falseBounces += once ? 0 : 1;
        }

        double bounceCost(double speed, int flies) {
            Tried now = tried;
            return Math.max(flies, now.bounced ? 0.0 : cost(speed)) + (now.bounced ? 0.0 : FAILED * Math.min(COUNTED, now.falseBounces));
        }

        void leaves(double ticks) {
            if (ticks > tried.after) {
                tried().after = ticks;
            }
        }

        int failures() {
            return tried.failures;
        }

        double cost(double speed) {
            return (from.bounce > 0.0 && tried.failures > 0 && speed > tried.weak + STRONGER ? ticks : cost()) + (landed() ? 0.0 : weighed.price(speed));
        }

        double unfailed() {
            return from.bounce > 0.0 && tried.failures > 0 ? Math.nextUp(tried.weak + STRONGER) : 0.0;
        }

        double cost(double speed, int expected) {
            return Math.max(cost(speed), landed() ? expected : expected + price());
        }

        double paid() {
            return landed() ? 0.0 : price();
        }

        int flies(double speed) {
            StepLand.Hop hop = springs.isEmpty() ? null : springs.get(0);
            return hop == null || hop.to.height - hop.from.height < StepFlight.apex(StepLand.JUMP) ? 0 : ticks - hop.by.ticks + StepLand.flies(speed, hop);
        }

        double untriedCost() {
            double out = ticks + Math.max(guess(), rise.doubts) + (beside ? ASIDE : 0.0);
            for (Step leg : legs) {
                out += leg.untriedCost() - leg.ticks;
            }
            return out;
        }

        double cost() {
            return beside ? plain() + ASIDE : plain();
        }

        private double plain() {
            Tried now = tried;
            if (now.landed()) {
                return now.cost;
            }
            double sure = ticks + trust(now.starts) * Math.max(0, now.least - ticks);
            Learned known = alike.learned;
            if (!known.known) {
                return sure + price();
            }
            if (known.more < NEVER) {
                return Math.max(sure, ticks + SHARED * known.more) + price();
            }
            return Math.max(sure, ticks + SHARED * trust(known.failures) * known.least) + price();
        }

        private double trust(int seen) {
            return Math.min(1.0, (double) seen / SURE_AFTER);
        }

        int atLeast() {
            Tried now = tried;
            return now.starts < SURE_AFTER ? ticks : (int) Math.max(ticks, Math.min(now.least, now.cost));
        }

        boolean untried() {
            return !rung.learned.begun && !tried.asked;
        }

        int id() {
            return id;
        }

        double after() {
            return tried.after;
        }

        double rises() {
            return rise.high;
        }

        double springs() {
            Tried now = tried;
            return now.sprung > 0.0 ? now.sprung : bounce;
        }

        double stronger() {
            return tried.stronger;
        }

        void strikes(StepArrival landing) {
            StepArrival best = tried.struck;
            if (best == null || landing.player.motionY > best.player.motionY) {
                tried().struck = landing;
            }
        }

        StepArrival struck() {
            return tried.struck;
        }

        void springs(double most, double doubts) {
            Tried now = tried();
            now.sprung = most;
            now.stronger = doubts;
        }

        boolean landed() {
            return tried.landed();
        }

        void refutes(double speed) {
            doubts(DEAREST, speed);
        }

        void rulesOut() {
            if (later != null) {
                later.rulesOut();
                return;
            }
            never = true;
            doubts(RULED_OUT, unfailed());
        }

        boolean never() {
            return never && !landed();
        }

        boolean guessed() {
            return guessed;
        }

        void doubts(double ticks, double speed) {
            if (later != null) {
                later.doubts(ticks, speed);
                return;
            }
            Tried now = tried();
            now.doubts = Math.max(now.doubts, ticks);
            now.weak = Math.max(now.weak, speed);
            now.failures = Math.max(1, now.failures);
        }

        void refuses(double ticks) {
            tried().refused = ticks;
        }

        boolean runs(double ticks) {
            if (ticks <= tried.runs || landed()) {
                return false;
            }
            tried().runs = ticks;
            return true;
        }

        boolean needsSpeed() {
            Step jump = behind == null ? this : behind;
            if (judged || !rushed && !jump.swims || landed()) {
                return false;
            }
            double soaks = jump.swims ? map.soaks.price(jump.edge, to, map.nodes) : 0.0;
            if (Double.isNaN(soaks)) {
                return false;
            }
            judged = true;
            if (soaks > tried.refused) {
                rise = new Rise(rise.high, rise.weaker, Math.max(rise.doubts, soaks));
                refuses(soaks);
                return true;
            }
            if (!rushed) {
                return false;
            }
            if (tried.refused >= StepSoaks.NEEDS_SPEED || !map.soaks.needsSpeed(this, map.nodes)) {
                return false;
            }
            tried().refused = StepSoaks.NEEDS_SPEED;
            return true;
        }

        void begins() {
            rung.learned().begun = true;
            alike.learned().busy++;
        }

        void ends() {
            alike.learned().busy--;
        }

        void lands(double took) {
            if (later != null) {
                later.lands(took);
                return;
            }
            double real = Math.max(ticks, took);
            Tried now = tried();
            now.cost = now.asked && now.cost < real ? now.cost : real;
            now.asked = true;
            Learned known = alike.learned();
            known.known = true;
            known.more = Math.min(known.more, real - ticks);
            reaches();
        }

        void unlands(double ticks, double speed) {
            if (later != null) {
                later.unlands(ticks, speed);
                return;
            }
            forgets();
            doubts(ticks, speed);
        }

        private void forgets() {
            if (tried == Tried.NOTHING && guess() == 0.0) {
                alike.forgets();
                return;
            }
            Tried now = tried();
            now.asked = false;
            now.falseBounces = 0;
            now.after = 0.0;
            now.failures = 0;
            now.spent = 0L;
            now.starts = 0;
            now.least = 0;
            now.weak = -UNKNOWN;
            now.sprung = 0.0;
            now.doubts = 0.0;
            alike.forgets();
        }

        int deeper(int level) {
            Tried now = tried;
            int out = level;
            while (!now.landed() && now.missed != null && out + 1 < now.missed.length && now.missed[out] >= ENOUGH) {
                out++;
            }
            return out;
        }

        int[] missed() {
            int[] known = tried.missed;
            return known == null ? new int[0] : known.clone();
        }

        int deep() {
            return tried.deep;
        }

        void deepens(int[] before) {
            int level = tried.deep;
            while (level + 1 < before.length && before[level] >= ENOUGH) {
                level++;
            }
            if (level > tried.deep) {
                tried().deep = level;
            }
        }

        void misses(int possible, int level, double speed) {
            if (later != null) {
                later.misses(possible, level, speed);
                return;
            }
            Tried now = tried();
            now.weak = Math.max(now.weak, speed);
            now.starts += level == 0 ? 1 : 0;
            now.missed = now.missed == null ? new int[StepSearch.MOST_LEVELS] : now.missed;
            now.missed[level]++;
            now.cost = now.asked ? now.cost : UNKNOWN;
            now.asked = true;
            now.failures++;
            Learned known = alike.learned();
            known.known = true;
            known.failures++;
            known.least = Math.min(known.least, Math.max(0, possible - ticks));
            if (possible > 0) {
                now.least = now.least == 0 ? possible : Math.min(now.least, possible);
            }
        }
    }

    void worked(long nanos) {
        doubles = Math.max(DOUBLES, SHARE * nanos / 1.0e9);
        intoDoubles = Math.max(INTO_DOUBLES, INTO_SHARE * nanos / 1.0e9);
    }

    private static boolean near(StepLand.Node a, StepLand.Node b) {
        return a == b || a.kind == b.kind && Math.abs(a.height - b.height) <= INTO_UP && Math.hypot(a.x - b.x, a.z - b.z) <= INTO_WIDE;
    }

    private static final class Into {
        private final Set<Integer> askers = new HashSet<Integer>();
        private volatile boolean asked;
        private volatile double seconds;
        private volatile double nearest = NEVER;

        private void misses(int step, double gap, long nanos) {
            askers.add(step);
            nearest = Math.min(nearest, gap);
            seconds += nanos / 1.0e9;
            asked = askers.size() >= INTO_ASKERS;
        }

        private double price(double gap, double doubles) {
            return gap >= nearest - SAME_GAP ? Math.min(DEAREST, FAILED * (Math.pow(2.0, seconds / doubles) - 1.0)) : 0.0;
        }
    }

    static final class Alike {
        private volatile Learned learned = Learned.NOTHING;

        int busy() {
            return learned.busy;
        }

        private Learned learned() {
            if (learned == Learned.NOTHING) {
                synchronized (this) {
                    if (learned == Learned.NOTHING) {
                        learned = new Learned();
                    }
                }
            }
            return learned;
        }

        private void forgets() {
            if (learned != Learned.NOTHING) {
                learned.forgets();
            }
        }
    }

    private static final class Learned {
        private static final Learned NOTHING = new Learned();

        private int busy;
        private boolean known;
        private boolean begun;
        private int failures;
        private long spent;
        private double more = UNKNOWN;
        private double least = UNKNOWN;
        private int shorts;
        private boolean fastShort;
        private double shortBy = UNKNOWN;
        private volatile double shortGap = UNKNOWN;
        private volatile boolean outOfReach;

        private synchronized void fallsShort(double off, double gap, boolean fast) {
            shorts++;
            fastShort |= fast;
            shortBy = Math.min(shortBy, off);
            shortGap = Math.min(shortGap, gap);
            outOfReach = shorts >= SHORT_TRIES && fastShort && shortBy >= SHORT;
        }

        private synchronized void forgets() {
            known = false;
            failures = 0;
            spent = 0L;
            more = UNKNOWN;
            least = UNKNOWN;
            shorts = 0;
            fastShort = false;
            shortBy = UNKNOWN;
            shortGap = UNKNOWN;
            outOfReach = false;
        }
    }

    private static final class Way {
        private final double ticks;
        private final StepLand.Node at;
        private final boolean swims;
        private final List<StepLand.Hop> springs;
        private final double rises;
        private final double weaker;
        private final StepLand.Hop leaves;
        private final boolean rushed;
        private final boolean guessed;
        private final List<StepDoors.Door> doors;
        private final StepLand.Node edge;
        private final boolean left;
        private Step soaks;

        private Way(StepLand.Node at, double ticks) {
            this(at, ticks, Collections.<StepDoors.Door>emptyList());
        }

        private Way(StepLand.Node at, double ticks, List<StepDoors.Door> doors) {
            this.doors = doors;
            this.ticks = ticks;
            this.at = at;
            this.swims = false;
            this.springs = Collections.emptyList();
            this.rises = 0.0;
            this.weaker = 0.0;
            this.leaves = null;
            this.rushed = false;
            this.guessed = false;
            this.edge = null;
            this.left = false;
        }

        private Way(Step shut) {
            this.doors = Collections.emptyList();
            this.ticks = shut.ticks;
            this.at = shut.to;
            this.swims = shut.swims;
            this.springs = shut.springs;
            this.rises = shut.rise.high;
            this.weaker = shut.rise.weaker;
            this.leaves = shut.leaves;
            this.rushed = shut.rushed;
            this.guessed = shut.guessed;
            this.edge = shut.edge;
            this.left = false;
            this.soaks = shut.soaks;
        }

        private Way(Way before, StepLand.Hop hop) {
            this.ticks = before.ticks + hop.by.ticks;
            this.at = hop.to;
            this.swims = before.swims || hop.by.swims;
            this.doors = joined(before.doors, hop.by.doors);
            this.edge = before.left ? before.edge : hop.from;
            this.left = before.left || !alongside(hop.from, hop.to);
            this.soaks = before.soaks;
            this.rises = before.at.bounce > 0.0 && hop.by.swims ? Math.max(before.rises, hop.by.soaked - hop.from.height) : before.rises;
            this.weaker = before.at.bounce > 0.0 && hop.by.swims ? Math.max(before.weaker, hop.by.weaker) : before.weaker;
            this.leaves = hop.from.slime && hop.by.weaker > 0.0 ? hop : before.leaves;
            this.rushed = before.rushed || hop.by.rushed;
            this.guessed = before.guessed || hop.by.guessed;
            if (before.at.bounce > 0.0 && !hop.by.swims) {
                this.springs = new ArrayList<StepLand.Hop>(before.springs);
                this.springs.add(hop);
            } else {
                this.springs = before.springs;
            }
        }
    }

    private static final class Notes {
        private final double[] ticks;
        private final int[] at;
        private final Step[] steps;
        private int now;

        private Notes(int nodes) {
            this.ticks = new double[nodes];
            this.at = new int[nodes];
            this.steps = new Step[nodes];
        }

        private void begins() {
            now++;
        }

        private double ticks(StepLand.Node node) {
            return at[node.id] == now ? ticks[node.id] : Double.MAX_VALUE;
        }

        private Step step(StepLand.Node node) {
            return at[node.id] == now ? steps[node.id] : null;
        }

        private void puts(StepLand.Node node, double from, Step step) {
            at[node.id] = now;
            ticks[node.id] = from;
            steps[node.id] = step;
        }
    }

    private static List<StepDoors.Door> joined(List<StepDoors.Door> a, List<StepDoors.Door> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return a.isEmpty() ? b : a;
        }
        Set<StepDoors.Door> out = new LinkedHashSet<StepDoors.Door>(a);
        out.addAll(b);
        return new ArrayList<StepDoors.Door>(out);
    }

    private final StepLand map;
    private final Map<StepLand.Node, List<Step>> steps = new ConcurrentHashMap<StepLand.Node, List<Step>>();
    private final Map<StepLand.Node, List<Step>> untried = new HashMap<StepLand.Node, List<Step>>();
    private final Map<Long, Alike> alike = new ConcurrentHashMap<Long, Alike>();
    private final Into[] intos;
    private final boolean[] reached;
    private final Map<Long, Alike> rungs = new ConcurrentHashMap<Long, Alike>();
    private final Queue<Notes> notes = new ConcurrentLinkedQueue<Notes>();
    private final List<List<Step>> back = new ArrayList<List<Step>>();
    private final boolean[][] there;
    private final Set<StepLand.Node> wide;
    private final AtomicBoolean spreading = new AtomicBoolean();
    private volatile double[] left;
    private volatile StepSpread.Reach reach;
    private final double[] plain;
    private volatile double[] late;
    private volatile float[][] guessed;
    private volatile float[][] able;
    private int count;
    private StepSpread spread;
    private boolean strolls;
    private Step[] lines;
    private int[] starts;
    private volatile long spreadAt;
    private volatile long spreadTook;

    StepMap(StepLand map, AABB goal) {
        this(map, goal, null);
    }

    StepMap(StepLand map, AABB goal, StepMap old) {
        this.map = map;
        this.intos = old == null ? new Into[map.nodes.size()] : Arrays.copyOf(old.intos, map.nodes.size());
        this.reached = old == null ? new boolean[map.nodes.size()] : Arrays.copyOf(old.reached, map.nodes.size());
        if (old != null) {
            alike.putAll(old.alike);
            rungs.putAll(old.rungs);
        }
        this.wide = wide(map, goal);
        this.there = there();
        connects();
        if (left[map.start.id] >= NEVER) {
            strolls = true;
            steps.clear();
            alike.clear();
            rungs.clear();
            Arrays.fill(intos, null);
            Arrays.fill(reached, false);
            back.clear();
            count = 0;
            connects();
        }
        plain = left.clone();
        notes.clear();
        if (old != null) {
            recalls(old);
            spread();
        }
    }

    void takesOver(StepMap old) {
        Map<List<Object>, StepLand.Node> places = new HashMap<List<Object>, StepLand.Node>();
        map.nodes.forEach(node -> places.put(place(node), node));
        for (Map.Entry<StepLand.Node, List<Step>> all : old.steps.entrySet()) {
            StepLand.Node from = places.get(place(all.getKey()));
            for (Step was : from == null ? Collections.<Step>emptyList() : all.getValue()) {
                if (was.landed() || was.tried.failures == 0 && was.tried.spent == 0L || was.beside) {
                    continue;
                }
                StepLand.Node to = places.get(place(was.to));
                for (Step now : known(from)) {
                    if (now.to == to && !now.beside && !now.landed() && now.doors.equals(was.doors)) {
                        now.recalls(was, false);
                        now.look = null;
                    }
                }
            }
        }
    }

    private static List<Object> place(StepLand.Node node) {
        return Arrays.<Object>asList(node.kind, node.height, Arrays.hashCode(node.region));
    }

    private void recalls(StepMap old) {
        for (Map.Entry<StepLand.Node, List<Step>> all : steps.entrySet()) {
            for (Step was : old.steps.getOrDefault(all.getKey(), Collections.<Step>emptyList())) {
                for (Step now : all.getValue()) {
                    if (now.to == was.to && now.ticks == was.ticks && now.beside == was.beside && now.doors.equals(was.doors)) {
                        now.recalls(was, old.map == map);
                    }
                }
            }
        }
    }

    double failed() {
        return left[map.start.id] >= NEVER ? 0.0 : left[map.start.id] - plain[map.start.id];
    }

    private void connects() {
        for (int i = 0; i < map.nodes.size(); i++) {
            back.add(new ArrayList<Step>());
        }
        List<StepLand.Node> near = new ArrayList<StepLand.Node>();
        for (StepLand.Node node : map.nodes) {
            if (node.near && (!node.swims() || node.boosts())) {
                near.add(node);
            }
        }
        map.crew.each(near.size(), i -> from(near.get(i)));
        List<Step> all = new ArrayList<Step>();
        List<Integer> first = new ArrayList<Integer>();
        List<Step> shut = new ArrayList<Step>();
        for (StepLand.Node node : near) {
            List<Step> from = from(node);
            first.add(all.size());
            all.addAll(from);
            from.stream().filter(step -> !step.doors.isEmpty()).forEach(shut::add);
            from.removeIf(step -> !step.doors.isEmpty());
        }
        first.add(all.size());
        for (Step step : all) {
            if (step.doors.isEmpty()) {
                counts(step);
            }
        }
        presses(shut);
        all.forEach(this::opens);
        if (there != null) {
            lines = all.toArray(new Step[0]);
            starts = first.stream().mapToInt(Integer::intValue).toArray();
        }
        readies(near);
        spread = new StepSpread(map.aims, back, count);
        spread();
    }

    private void readies(List<StepLand.Node> near) {
        List<StepLand.Node> slimes = new ArrayList<StepLand.Node>();
        List<Double> speeds = new ArrayList<Double>();
        for (StepLand.Node node : near) {
            Map<Integer, Double> grades = new TreeMap<Integer, Double>();
            if (springs(node)) {
                back.get(node.id).forEach(into -> grades.merge(StepLand.grade(into.bounce), into.bounce, Math::max));
            }
            for (double speed : grades.values()) {
                slimes.add(node);
                speeds.add(speed);
            }
        }
        map.crew.each(slimes.size(), i -> from(slimes.get(i)).forEach(step -> step.readies(speeds.get(i))));
    }

    private void counts(Step step) {
        step.id = count++;
        back.get(step.to.id).add(step);
    }

    private void opens(Step step) {
        if (step.ticks > ONE_JUMP || !step.doors.isEmpty() || step.beside || step.swims || alongside(step.from, step.to) || !(step.from.stands() || step.from.hangs()) || springs(step.from)) {
            return;
        }
        Set<PressedBlocks> known = new HashSet<PressedBlocks>();
        for (StepDoors.Door door : map.doors.between(step.from, step.to)) {
            if (map.doors.seen(step.from).get(door.id) && known.addAll(door.switches)) {
                Step press = new Step(step.from, step.to, new Way(step.to, step.ticks, Collections.singletonList(door)), new Alike(), false);
                press.rise = Rise.PRESSED;
                press.tried().doubts = PERHAPS;
                steps.computeIfAbsent(step.from, k -> new ArrayList<Step>()).add(press);
                counts(press);
            }
        }
    }

    private void presses(List<Step> shut) {
        List<List<Step>> found = new ArrayList<List<Step>>(Collections.<List<Step>>nCopies(shut.size(), null));
        map.crew.each(shut.size(), i -> {
            Notes known = notes();
            found.set(i, presses(shut.get(i), known));
            notes.add(known);
        });
        for (List<Step> all : found) {
            for (Step press : all) {
                steps.computeIfAbsent(press.from, k -> new ArrayList<Step>()).add(press);
                counts(press);
            }
        }
    }

    private List<Step> presses(Step step, Notes known) {
        List<Step> out = new ArrayList<Step>();
        double window = step.doors.stream().mapToInt(door -> door.switches.stream().mapToInt(press -> press.ticks).max().orElse(0)).min().orElse(0);
        double most = Math.min(FAR_PRESS, window) - Math.min(step.ticks, window / 2.0);
        known.begins();
        PriorityQueue<Way> open = new PriorityQueue<Way>((a, b) -> Double.compare(a.ticks, b.ticks));
        open.add(new Way(step.from, 0.0));
        known.puts(step.from, 0.0, null);
        while (!open.isEmpty()) {
            Way way = open.poll();
            if (way.ticks > known.ticks(way.at)) {
                continue;
            }
            if (!springs(way.at) && step.doors.stream().allMatch(door -> map.doors.seen(way.at).get(door.id))) {
                Step press = new Step(way.at, step.to, new Way(step.to, way.ticks + step.ticks, step.doors), new Alike(), step.beside);
                press.behind = step;
                press.legs = new ArrayList<Step>();
                for (StepLand.Node at = way.at; at != step.from; at = known.step(at).to) {
                    press.legs.add(known.step(at));
                }
                out.add(press);
                continue;
            }
            Step after = way.at == step.from ? step : known.step(way.at);
            for (Step before : back.get(way.at.id)) {
                double ticks = way.ticks + before.ticks;
                if (ticks <= most && ticks < known.ticks(before.from) && (!springs(way.at) || after.carried(before.bounce))) {
                    known.puts(before.from, ticks, before);
                    open.add(new Way(before.from, ticks));
                }
            }
        }
        return out;
    }

    private static boolean alongside(StepLand.Node a, StepLand.Node b) {
        return a.part == b.part;
    }

    private static Set<StepLand.Node> wide(StepLand map, AABB goal) {
        Set<StepLand.Node> out = new HashSet<StepLand.Node>();
        for (StepLand.Node aim : map.isOpen() ? map.aims.subList(0, 1) : map.aims) {
            double[] pad = aim.region;
            if (aim.stands() && (goal.min.x - pad[0] > WIDER || pad[1] - goal.max.x > WIDER || goal.min.z - pad[2] > WIDER || pad[3] - goal.max.z > WIDER)) {
                out.add(aim);
            }
        }
        return out;
    }

    List<StepLand.Node> nodes() {
        return map.nodes;
    }

    double left(StepLand.Node node) {
        return left[node.id];
    }

    double plain(StepLand.Node node) {
        return plain[node.id];
    }

    double sure(StepLand.Node node) {
        return Math.max(0.0, SURELY * plain[node.id] - CLOSER);
    }

    boolean onward(Step step) {
        return plain[step.to.id] < plain[step.from.id];
    }

    double ends(StepLand.Node node, double tick) {
        int at = (int) Math.round(tick);
        double plain = tick + left[node.id];
        if (guessed != null && at >= guessed.length) {
            return late[node.id] < NEVER ? tick + late[node.id] : plain + TOO_LATE;
        }
        return guessed == null ? plain : guessed[at][node.id] < NEVER ? Math.max(plain, guessed[at][node.id]) : plain + TOO_LATE;
    }

    double ends(Step step, double tick) {
        return springs(step.to) ? Math.max(tick + beyond(step), ends(step.to, tick)) : ends(step.to, tick);
    }

    private double beyond(Step step) {
        StepSpread.Reach known = reach;
        return step.id < 0 || known == null ? 0.0 : known.beyond(step.id);
    }

    private boolean springs(StepLand.Node node) {
        return node.bounce > 0.0 && !node.aim;
    }

    boolean leads(StepLand.Node node, double tick) {
        int at = (int) Math.round(tick);
        return able == null ? left[node.id] < NEVER : at >= able.length ? late[node.id] < NEVER : able[at][node.id] < NEVER;
    }

    int opens(Step step, int tick) {
        int least = step.atLeast();
        int at = tick + least;
        while (able != null && at < able.length && able[at][step.to.id] >= NEVER) {
            if (!there[at - least][step.from.id]) {
                return GONE;
            }
            at++;
        }
        return leads(step.to, at) ? at : GONE;
    }

    int latest(StepLand.Node node) {
        if (able == null || able[able.length - 1][node.id] < NEVER) {
            return Integer.MAX_VALUE;
        }
        int at = able.length - 1;
        while (at >= 0 && able[at][node.id] >= NEVER) {
            at--;
        }
        return at;
    }

    List<Step> known(StepLand.Node node) {
        return steps.getOrDefault(node, Collections.<Step>emptyList());
    }

    List<Step> from(StepLand.Node node) {
        List<Step> known = steps.get(node);
        if (known == null) {
            known = grow(node);
            steps.put(node, known);
        }
        return known;
    }

    boolean knows(StepLand.Node node) {
        return steps.containsKey(node);
    }

    List<Step> untried(StepLand.Node node) {
        List<Step> out = untried.get(node);
        if (out == null) {
            out = new ArrayList<Step>(from(node));
            untried.put(node, out);
        }
        for (Step step : out) {
            if (!step.untried()) {
                out.removeIf(known -> !known.untried());
                break;
            }
        }
        return out;
    }

    Step into(StepLand.Node from, StepLand.Node to, boolean goesOn) {
        Step out = null;
        for (Step step : from(from)) {
            if (step.to == to && (out == null || step.beside == goesOn)) {
                out = step;
            }
        }
        if (out != null) {
            return out;
        }
        return back.get(to.id).isEmpty() ? null : back.get(to.id).get(0);
    }

    List<Step> into(StepLand.Node node) {
        return back.get(node.id);
    }

    private List<Step> grow(StepLand.Node from) {
        Notes known = notes();
        List<Step> out = grow(from, known);
        notes.add(known);
        return out;
    }

    private Notes notes() {
        Notes out = notes.poll();
        return out == null || out.ticks.length < map.nodes.size() ? new Notes(map.nodes.size()) : out;
    }

    private List<Step> grow(StepLand.Node from, Notes known) {
        List<Step> out = grow(from, false, known);
        if (map.doors.all.isEmpty()) {
            return out;
        }
        Map<List<Object>, Integer> plain = new HashMap<List<Object>, Integer>();
        out.forEach(step -> plain.merge(Arrays.<Object>asList(step.to, step.beside), step.ticks, Math::min));
        for (Step step : grow(from, true, known)) {
            if (!step.doors.isEmpty() && step.ticks + OPENED < plain.getOrDefault(Arrays.<Object>asList(step.to, step.beside), Integer.MAX_VALUE)) {
                out.add(step);
            }
        }
        return out;
    }

    private List<Step> grow(StepLand.Node from, boolean opened, Notes known) {
        List<Step> out = new ArrayList<Step>();
        if (wide.contains(from)) {
            out.add(new Step(from, from, new Way(from, ASIDE), new Alike(), false));
        }
        known.begins();
        PriorityQueue<Way> open = new PriorityQueue<Way>((a, b) -> Double.compare(a.ticks, b.ticks));
        open.add(new Way(from, 0.0));
        known.puts(from, 0.0, null);
        while (!open.isEmpty()) {
            Way way = open.poll();
            StepLand.Node at = way.at;
            if (way.ticks > known.ticks(at)) {
                continue;
            }
            boolean same = at == from || alongside(at, from);
            if (at != from && (at.stands() ? !same || at.aim : at.hangs() || at.boosts() || at.dips())) {
                Step step = new Step(from, at, way, alike.computeIfAbsent(pair(from, at), k -> new Alike()), false);
                out.add(step);
                if (wide.contains(at)) {
                    out.add(new Step(from, at, way, new Alike(), true));
                }
                way.soaks = at.boosts() && way.soaks == null ? step : way.soaks;
            }
            if (strolls && at != from && same && at.stands() && way.ticks > STROLL && way.ticks < LONGEST_STROLL) {
                out.add(new Step(from, at, way, new Alike(), false));
            }
            if (at != from && at.dips()) {
                continue;
            }
            if ((at.stands() || at.hangs()) && !same) {
                continue;
            }
            for (StepLand.Hop hop : at.hops.values()) {
                if (!opened && !hop.by.doors.isEmpty()) {
                    continue;
                }
                double ticks = way.ticks + hop.by.ticks;
                if (ticks <= WIDEST && hop.to != map.start && ticks < known.ticks(hop.to)) {
                    known.puts(hop.to, ticks, null);
                    open.add(new Way(way, hop));
                }
            }
        }
        return out;
    }

    List<Step> others(Step step) {
        List<Step> out = new ArrayList<Step>();
        for (Step other : from(step.from)) {
            boolean clicks = other.to == step.to && !other.doors.isEmpty() && other.legs.isEmpty();
            if (!other.beside && (clicks || other.doors.isEmpty() && rung(other.to, step.to))) {
                out.add(other);
            }
        }
        return out;
    }

    private static boolean rung(StepLand.Node rung, StepLand.Node top) {
        return rung.hangs() && top.stands() && rung.height + 1.0 == top.height && HopRects.gap(rung.region, new double[]{top.x, top.x, top.z, top.z}) <= 0.0;
    }

    private static long pair(StepLand.Node from, StepLand.Node to) {
        return (long) (from.part & 0xFFFFF) << 24 | to.group & 0xFFFFFF;
    }

    void forgets() {
        back.forEach(all -> all.forEach(Step::forgets));
        spread();
    }

    void respread() {
        long now = System.nanoTime();
        if (now - spreadAt < QUIET * spreadTook || !spreading.compareAndSet(false, true)) {
            return;
        }
        spread();
        spreadAt = System.nanoTime();
        spreadTook = spreadAt - now;
        spreading.set(false);
    }

    private synchronized void spread() {
        try (RouteTimes.Span span = RouteTimes.span("spreads the costs over the map")) {
            spreads();
        }
    }

    private void spreads() {
        left = spread(null);
        if (there != null) {
            late = spread(there[there.length - 1]);
            guessed = timely(false);
            able = timely(true);
        }
    }

    double ends(Step step, StepSpread.Reach reach) {
        return !springs(step.to) ? reach.left[step.to.id] : step.id < 0 ? UNKNOWN : reach.beyond(step.id);
    }

    double ends(Step step, StepSpread.Reach reach, double speed) {
        return !springs(step.to) || step.id < 0 || !springs(step.from) ? ends(step, reach) : reach.beyond(step.id, Math.max(speed, StepLand.JUMP));
    }

    private double[] spread(boolean[] still) {
        StepSpread.Reach out = spread.reach(StepPrices.LEARNED, still, step -> 0.0, null, 0.0, null);
        if (still == null) {
            reach = out.rests();
        }
        return out.left;
    }

    StepSpread.Reach reach(ToDoubleFunction<Step> more, boolean[] wanted, double around) {
        return spread.reach(StepPrices.LEARNED, null, more, wanted, around, null);
    }

    StepSpread.Reach untried(ToDoubleFunction<Step> more, int[][] proven) {
        return spread.reach(StepPrices.UNTRIED, null, more, null, 0.0, proven);
    }

    private float[][] timely(boolean surely) {
        int last = there.length - 1;
        int[] took = new int[lines.length];
        for (int i = 0; i < took.length; i++) {
            double ticks = surely ? lines[i].atLeast() : lines[i].cost();
            took[i] = ticks >= NEVER ? GONE : Math.max(1, (int) Math.round(ticks));
        }
        float[][] out = new float[last + 1][];
        for (int tick = last; tick >= 0; tick--) {
            float[] now = new float[map.nodes.size()];
            Arrays.fill(now, (float) UNKNOWN);
            for (StepLand.Node aim : map.aims) {
                if (tick == 0 || there[tick - 1][aim.id]) {
                    now[aim.id] = tick + (float) aim.off;
                }
            }
            for (int k = 0; k + 1 < starts.length; k++) {
                if (starts[k] < starts[k + 1]) {
                    int id = lines[starts[k]].from.id;
                    if (tick == 0 || there[tick - 1][id]) {
                        now[id] = Math.min(now[id], ends(out, took, tick, k, id));
                    }
                }
            }
            out[tick] = now;
        }
        return out;
    }

    private float ends(float[][] later, int[] took, int tick, int line, int id) {
        int last = there.length - 1;
        if (tick == last) {
            return (float) (tick + late[id]);
        }
        float out = there[tick][id] ? later[tick + 1][id] : (float) UNKNOWN;
        for (int i = starts[line]; i < starts[line + 1]; i++) {
            int at = tick + took[i];
            int to = lines[i].to.id;
            if (at < last) {
                out = Math.min(out, later[at][to]);
            } else if (there[last][to]) {
                out = Math.min(out, (float) (at + late[to]));
            }
        }
        return out;
    }

    private boolean[][] there() {
        if (map.blocks.settled() == 0 || !map.doors.all.isEmpty()) {
            return null;
        }
        int last = Math.min(HORIZON, map.blocks.settled() + 1);
        boolean[][] out = new boolean[last + 1][map.nodes.size()];
        boolean any = false;
        for (int tick = 0; tick <= last; tick++) {
            int version = map.blocks.version(tick);
            for (StepLand.Node node : map.nodes) {
                out[tick][node.id] = node.when == null || node.when.get(version);
                any |= out[tick][node.id] != out[0][node.id] && node.near;
            }
        }
        return any ? out : null;
    }
}
