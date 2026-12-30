package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.far.RouteSteps;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Once;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.route.wild.WildDive;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public final class PressSearch implements RoutePresser {

    private static final class Job implements PressSight.Work {
        final PressWay at;
        final PressedBlocks press;
        final List<Target> then;
        final Target to;
        final double rank;
        final int turn;
        volatile Leg leg;
        PressTimes times;
        Object onward;
        boolean hops;
        boolean far;

        Job(PressWay at, PressedBlocks press, List<Target> then, Target to, double rank, int turn) {
            this.at = at;
            this.press = press;
            this.then = then;
            this.to = to;
            this.rank = rank;
            this.turn = turn;
        }

        @Override
        public void shows(PressSight sight) {
            Leg now = leg;
            HopSearch hop = now == null ? null : now.hop;
            RouteSteps.Paused steps = now == null ? null : now.steps;
            if (steps != null && at.presses() > 0) {
                sight.blocks(at, steps.seen());
            } else if (hop != null) {
                sight.tries(at, hop.seen(), press, then != null);
            }
        }

        Job later() {
            boolean off = hops && times != null && times.isOff();
            Job out = new Job(at, press, then, to, rank + (off ? HOPS * LATER + 1.0 : hops ? 2.0 * LATER : LATER), turn + 1);
            out.far = off;
            out.hops = hops;
            out.leg = leg;
            out.times = times;
            out.onward = onward;
            return out;
        }
    }

    private final class Leg {
        private final List<PressWay> places = new ArrayList<PressWay>();
        private final Supplier<HopSearch> fresh;
        private final FastWorld[] worlds;
        private final FastPlayer from;
        private final RouteEngine.Found took;
        private volatile HopSearch hop;
        private volatile RouteSteps.Paused steps;
        private volatile long until;
        private volatile boolean landed;
        private WildDive dive;

        Leg(Target to, FastWorld[] worlds, FastPlayer from, RouteEngine.Found found) {
            AABB r = GoalArea.closed(to.goal.region(), from);
            this.worlds = worlds;
            this.from = from;
            took = (keys, yaws) -> {
                boolean takes = found.take(keys, yaws);
                landed |= takes;
                return takes;
            };
            fresh = () -> new HopSearch(scenes, true, worlds, from.copy(), HopGoal.stand(r.min.x, r.max.x, r.min.z, r.max.z, r.min.y), this::stops, (keys, yaws, last) -> took.take(keys, yaws));
        }

        void steps(RouteEngine.Task task, Target to, IntSupplier most, long nanos, long leading) {
            until = System.nanoTime();
            steps = steps == null ? RouteSteps.paused(task.to(to.goal, worlds, from, () -> Math.max(1, most.getAsInt()), () -> over() || System.nanoTime() >= until + MAP_NANOS).on(all), () -> System.nanoTime() >= until, took) : steps;
            boolean leads = steps.leads && leading > 0L;
            until = System.nanoTime() + (leads ? leading : nanos);
            steps.run(leads ? all : 1);
        }

        void dives(Target to, IntSupplier most, int hands) {
            dive = dive == null ? new WildDive(worlds, from, to.goal, most) : dive;
            long until = System.nanoTime() + DIVE_NANOS;
            List<Thread> crew = new ArrayList<Thread>();
            for (int i = 0; i < hands; i++) {
                Runnable hand = () -> dive.run(() -> landed || over() || System.nanoTime() >= until, took);
                if (i + 1 < hands) {
                    crew.add(task.beside(() -> safely(hand)));
                } else {
                    hand.run();
                }
            }
            join(crew);
        }

        private boolean stops() {
            return over() || places.size() >= PLACES || System.nanoTime() >= until;
        }

        boolean ends(int most, long nanos) {
            hop = hop == null ? fresh.get() : hop;
            hop.counts(sight.tries);
            until = System.nanoTime() + nanos;
            hop.shorterThan(Math.max(1, most));
            return hop.run(this::stops) || !places.isEmpty();
        }
    }

    private static final class Target {
        final RouteGoal goal;
        final Object spot;
        final int bare;

        Target(RouteGoal goal, Object spot) {
            this(goal, spot, -1);
        }

        Target(RouteGoal goal, Object spot, int bare) {
            this.goal = goal;
            this.spot = spot;
            this.bare = bare;
        }
    }

    public static final int MOST_TICKS = 220;
    private static final int LEG_TICKS = 110;
    private static final long MOST_NODES = Math.min(200_000L, Runtime.getRuntime().maxMemory() / 12_000L);
    private static final int DEEPER = 3;
    private static final int STAYS = 2;
    private static final int MOST_CLICKS = 24;
    private static final int MOST_EACH = 10;
    private static final int MOST_TOPS = 2;
    private static final int LATER_SHARE = 3;
    private static final int GROUP = 4;
    private static final int AROUND = 16;
    private static final int REACH = 7;
    private static final int HANDS = 4;
    private static final double OVER = 0.5;
    private static final Object PART = new Object();
    private static final int DEEP = 3;
    private static final long REST_NANOS = 500_000_000L;
    private static final int REST_SHARE = 3;
    private static final int WIDE = 2;
    private static final int BOTH = 24;
    private static final double PER_BLOCK = 4.0;
    private static final double PER_BLOCK_UP = 8.0;
    private static final double PER_PRESS = 2.0;
    private static final double PER_START = 3.0;
    private static final double LATER = 6.0;
    private static final int HOPS = 3;
    private static final int HOP_TURNS = 7;
    private static final int LEAD_SHARE = 2;
    private static final double SIDE = 0.2999;
    private static final int AGAIN = 8;
    private static final int SLACK = 2;
    private static final int TURNS = 6;
    private static final int STEPS = 3;
    private static final int DIVERS = 4;
    private static final int DIVE_SHARE = 8;
    private static final int MOST_STEPS = 12;
    private static final int PLACES = 3;
    private static final int MORE_LEFT = 3;
    private static final int MOST_ALIKE = 3;
    private static final long SMOOTH_NANOS = 1_000_000_000L;
    private static final long WATCH_MILLIS = 20L;
    private static final double APART = 1.0e-3;
    private static final double ELSEWHERE = 0.3;
    private static final double ALIKE = 0.05;
    private static final long AGAIN_NANOS = 100_000_000L;
    private static final long FIRST_NANOS = 50_000_000L;
    private static final long FRESH_NANOS = 3_000_000_000L;
    private static final long DIVE_NANOS = 300_000_000L;
    private static final long MAP_NANOS = 2_000_000_000L;
    private static final long LIFT_NANOS = 400_000_000L;
    private static final long LEAD_NANOS = 3_000_000_000L;
    private static final long ROUND_NANOS = 3L * LEAD_NANOS;
    private static final long LONG_NANOS = 15_000_000_000L;
    private static final long MOST_NANOS = 60_000_000_000L;
    private static final long SHARED_NANOS = 12_000_000_000L;
    private static final long LEAST_MORE_NANOS = 10_000_000_000L;
    private static final long SMOOTHED_MORE_NANOS = 3_000_000_000L;
    private static final double LONG_TICKS = 38.0;
    private static final long KNOWN_LEAST_NANOS = 30_000_000_000L;
    private static final long KNOWN_ROW_NANOS = 500_000_000L;
    private static final long KNOWN_QUIET_NANOS = 8_000_000_000L;
    private static final int KNOWN_ON = 2;

    private final PriorityQueue<Job> open = new PriorityQueue<Job>((a, b) -> Double.compare(a.rank, b.rank));
    private final Map<Object, List<PressWay>> reached = new HashMap<Object, List<PressWay>>();
    private final Map<List<Object>, double[]> seen = new ConcurrentHashMap<List<Object>, double[]>();
    private final Map<List<Integer>, PressWay> alike = new LinkedHashMap<List<Integer>, PressWay>();
    private final long began = System.nanoTime();
    private final long mostNodes;
    private final List<ButtonHint> hints;
    private int all;
    private volatile boolean timed;
    private volatile boolean hurries;
    private volatile boolean leads;
    private volatile boolean tried;
    private volatile PressAgain again;
    private volatile PressDives dives;
    private final HopScenes scenes = HopScenes.withClicks();
    private final PressSpots spots = new PressSpots();
    private RouteEngine.Task task;
    private Target end;
    private AABB region;
    private float pitch;
    private boolean goesOn;
    private Found found;
    private int busy;
    private final Map<Object, Long> spent = new HashMap<Object, Long>();
    private final Map<Object, Long> ledOn = new HashMap<Object, Long>();
    private final Map<Object, Integer> climbing = new HashMap<Object, Integer>();
    private final Map<Object, Integer> depths = new HashMap<Object, Integer>();
    private final Map<Object, GoalReach> places = new ConcurrentHashMap<Object, GoalReach>();
    private long onwards;
    private final Set<Object> astray = ConcurrentHashMap.newKeySet();
    private long led;
    private Job lead;
    private long others;
    private PressWay start;
    private volatile PressWay best;
    private volatile long gainedAt;
    private volatile PressShorten shorter;
    private volatile RouteEngine.Task smoothing;
    private PressSmooth smooth;
    private volatile PressWay smoothed;
    private volatile boolean climbed;
    private long leastNanos;
    private int rows;
    private volatile PressedBlocks trying;
    private final PressSight sight = new PressSight();
    private volatile RuntimeException failure;

    public PressSearch() {
        this(MOST_NODES);
    }

    public PressSearch(int all, List<ButtonHint> hints) {
        this(MOST_NODES, hints);
        this.all = all;
    }

    PressSearch(long mostNodes) {
        this(mostNodes, Collections.<ButtonHint>emptyList());
    }

    private PressSearch(long mostNodes, List<ButtonHint> hints) {
        this.mostNodes = mostNodes;
        this.hints = hints;
    }

    @Override
    public Pressed pressed(RouteEngine.Task task, float pitch, boolean goesOn, Known known) {
        begins(task, pitch, goesOn, known);
        PressWay way = way(known);
        return way == null ? null : way.pressed(pitch, goesOn);
    }

    @Override
    public void hears(Pressed route) {
        if (start == null || rows > 0 && route.keys.length >= rows) return;
        double[] pitches = new double[route.keys.length];
        for (int click : route.clicks) pitches[click] = route.pitches[click];
        PressWay way = way(new Known(route.keys, route.yaws, pitches, route.clicks));
        synchronized (this) {
            if (way == null || best != null && best.keys.length <= way.keys.length) return;
            best = way;
            alike.clear();
            gainedAt = System.nanoTime();
        }
    }

    private FastWorld[] begins(RouteEngine.Task task, float pitch, boolean goesOn, Known known) {
        this.task = task;
        this.goesOn = goesOn;
        this.pitch = pitch;
        end = new Target(task.goal, null);
        region = GoalArea.closed(task.goal.region(), task.origin());
        FastWorld[] plain = new FastWorld[Math.max(MOST_TICKS, known == null ? 0 : known.keys.length) + 1];
        for (int i = 0; i < plain.length; i++) {
            plain[i] = ModelReplay.at(task.world, task.worlds, i);
        }
        start = new PressWay(task.origin(), plain);
        return plain;
    }

    @Override
    public boolean search(RouteEngine.Task task, float pitch, boolean goesOn, Known known, Found found) {
        this.found = found;
        FastWorld[] plain = begins(task, pitch, goesOn, known);
        scenes.until(this::over);
        sight.begins(start);
        expand(start, null);
        if (open.isEmpty()) {
            return false;
        }
        PressWay old = known == null ? null : way(known);
        rows = old == null ? task.bestTicks() : 0;
        leastNanos = old == null ? 0L : Math.max(KNOWN_LEAST_NANOS, old.keys.length * KNOWN_ROW_NANOS);
        PressShorten shorter = new PressShorten(task, start, () -> old == null ? shortest() : shortest(old), way -> landed(end, way));
        this.shorter = old == null ? null : shorter;
        List<PressedBlocks> near = buttons(plain[0], task.origin());
        scenes.shares(old == null);
        PressTimes times = new PressTimes(start, task.goal, near, this::limit, false, way -> landed(end, way)).on(scenes).on(spots).tells(sight);
        List<Thread> crew = new ArrayList<Thread>();
        PressCannons cannons = new PressCannons(start, task.goal, near, scenes, this::limit, way -> landed(end, way));
        int shooters = old == null && cannons.helps() ? Math.max(1, task.threads * 3 / 4) : 0;
        for (int i = 0; i < shooters; i++) {
            crew.add(task.beside(() -> {
                shoots(cannons);
                work();
            }));
        }
        int shortens = old == null ? 0 : Math.max(1, task.threads * 3 / 4);
        for (int i = 0; i < shortens; i++) {
            boolean stays = i == 0;
            crew.add(task.beside(() -> {
                shorter.work(stays, this::over);
                work();
            }));
        }
        int beside = !times.helps() ? 0 : Math.max(1, times.hurries() ? task.threads - 1 - shortens : (task.threads - shortens) / 2);
        timed = beside > 0;
        hurries = times.hurries();
        leads = timed && old != null && old.keys.length > PressTimes.MOST_TICKS;
        if (timed) {
            again = new PressAgain(task, start, () -> old == null ? shortest() : shortest(old), this::limit, (way, bySince) -> new PressTimes(way, task.goal, buttons(way.settled(), way.player), this::limit, bySince, whole -> landed(end, whole)).on(scenes).on(spots).tells(sight), shorter, this::buttons);
            int lanes = Math.max(1, old == null ? beside / LATER_SHARE : leads ? Math.max(beside, all) : beside / 2);
            int groups = (lanes + GROUP - 1) / GROUP;
            for (int i = 0; i < groups; i++) {
                int hands = lanes / groups + (i < lanes % groups ? 1 : 0);
                crew.add(task.beside(() -> again(hands)));
            }
        }
        if (timed && old == null) {
            dives = new PressDives(task.goal, ticks -> Math.min(LEG_TICKS, limit() - ticks), way -> landed(end, way));
            List<Target> tops = tops(times.shut(), plain[0], near, start.player);
            AtomicInteger busy = new AtomicInteger(tops.size());
            AtomicInteger timing = new AtomicInteger(tops.size() + 1);
            for (Target top : tops) {
                List<PressWay> stood = new CopyOnWriteArrayList<PressWay>();
                PressTimes onto = new PressTimes(start, top.goal, near, this::limit, false, way -> stood.stream().noneMatch(other -> beside(other, way)) && landed(top, way) && (climbed = stood.add(way))).on(scenes).on(spots).tells(sight);
                crew.add(task.beside(() -> {
                    onto.run(() -> over() || gainedAt != 0L || known(top, MOST_TICKS), task.awake(() -> rests() ? 0 : Math.max(1, needsAll() ? all / (busy.get() + 1) : beside / 2 / tops.size())), Math.max(all, beside), task::beside);
                    onto.forgets();
                    busy.decrementAndGet();
                    ends(timing);
                    work();
                }));
            }
            for (int i = 0; i < Math.max(1, all / DIVE_SHARE); i++) {
                crew.add(task.beside(this::dives));
            }
            crew.add(task.beside(() -> {
                times.run(this::over, task.awake(() -> rests() ? 0 : gainedAt != 0L ? Math.max(1, beside / 4) : shared(needsAll() ? all / (busy.get() + 1) : busy.get() > 0 ? beside - beside / 2 : beside)), Math.max(all, beside), task::beside);
                ends(timing);
            }));
        } else if (timed && !leads && task.threads > HANDS) {
            int hands = Math.max(1, beside - beside / 2);
            crew.add(task.beside(() -> times.run(this::over, task.awake(() -> hands), hands, task::beside)));
        }
        for (int i = 0; i < (old == null ? all / 2 : 0); i++) {
            crew.add(task.beside(() -> {
                goesOn();
                shorter.work(false, this::over);
            }));
        }
        if (task.threads > 1) {
            crew.add(task.beside(this::smoothsBeside));
        }
        for (int i = shooters + shortens + Math.max(1, beside); i < task.threads; i++) {
            crew.add(task.beside(this::work));
        }
        if (old != null) {
            shorter.work(false, this::over);
        }
        work();
        join(crew);
        leads = false;
        if (failure != null) {
            throw failure;
        }
        return true;
    }

    @Override
    public void calm(RouteEngine.Task task) {
        smoothing = task;
        PressSmooth last = smooths();
        if (last != null) {
            last.ends();
        }
    }

    public synchronized void forgetsAll() {
        open.clear();
        reached.clear();
        again = null;
        dives = null;
        scenes.forgets();
    }

    private int shared(int hands) {
        return Math.max(1, goesOnward() ? (hands + 1) / 2 : hands);
    }

    private boolean rests() {
        return goesOnward() && (System.nanoTime() - began) / REST_NANOS % REST_SHARE != 0L;
    }

    private boolean goesOnward() {
        return climbed && gainedAt == 0L;
    }

    private void goesOn() {
        try {
            synchronized (this) {
                while (!climbed && gainedAt == 0L && !over()) {
                    wait(20L);
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        work(this::goesOnward);
    }

    private void shoots(PressCannons cannons) {
        try {
            cannons.run(this::over);
        } catch (HopScenes.Ended e) {
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            fails(e);
        }
    }

    private void dives() {
        try {
            dives.run(() -> over() || gainedAt != 0L);
        } catch (HopScenes.Ended e) {
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            fails(e);
        }
    }

    private void ends(AtomicInteger timing) {
        if (timing.decrementAndGet() == 0) {
            tried = true;
        }
    }

    public boolean needsAll() {
        return leads || hurries && (!tried || climbed) && gainedAt == 0L && others() == 0 && System.nanoTime() - began > SHARED_NANOS;
    }

    public boolean hasClimbed() {
        return climbed;
    }

    private void again(int hands) {
        try {
            again.work(hands, this::over);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private PressWay shortest() {
        return best;
    }

    private PressWay shortest(PressWay old) {
        PressWay now = best;
        return now == null || now.keys.length >= old.keys.length ? old : now;
    }

    private PressWay way(Known known) {
        PressWay way = start;
        for (int click : known.clicks) {
            int from = way.keys.length;
            if (click < from) {
                continue;
            }
            int[] keys = Arrays.copyOfRange(known.keys, from, click + 1);
            float[] yaws = Arrays.copyOfRange(known.yaws, from, click + 1);
            FastWorld seen = ModelReplay.at(way.worlds, click - from);
            FastPlayer player = ModelReplay.states(way.worlds, 0, way.player, keys, yaws)[click - from];
            for (PressedBlocks press : inReach(seen, player)) {
                if (click >= way.free(press.button) && ButtonRay.hits(seen, player, known.yaws[click], known.pitches[click], press.button)) {
                    way = way.press(press, click - from, keys, yaws, known.pitches[click]);
                    break;
                }
            }
        }
        way = way.walk(Arrays.copyOfRange(known.keys, way.keys.length, known.keys.length), Arrays.copyOfRange(known.yaws, way.keys.length, known.yaws.length));
        return way.presses() > 0 && GoalReach.of(end.goal).reached(way.player) ? way : null;
    }

    private void smoothsBeside() {
        try {
            while (!over()) {
                if (gainedAt != 0L && System.nanoTime() - gainedAt > SMOOTH_NANOS) {
                    PressSmooth now = smooths();
                    smoothed = now != null && now.isDone() ? now.best : null;
                }
                Thread.sleep(WATCH_MILLIS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private PressSmooth smooths() {
        PressWay way = best;
        if (way == null || way.presses() == 0) {
            return null;
        }
        if (smooth == null || smooth.best != way) {
            smooth = new PressSmooth(way, task.untilOnly(() -> isLeft(way)), start.worlds, calm -> found.take(calm.pressed(pitch, goesOn)));
        }
        List<PressWay> ways = new ArrayList<PressWay>(Arrays.asList(way));
        synchronized (this) {
            ways.addAll(best == way ? alike.values() : Collections.<PressWay>emptyList());
        }
        smooth.begins(ways);
        return smooth;
    }

    private boolean isLeft(PressWay way) {
        RouteEngine.Task last = smoothing;
        int ticks = task.bestTicks();
        return best != way || failure != null || ticks > 0 && ticks < way.keys.length || last != null && last.over();
    }

    static void join(Collection<Thread> crew) {
        for (Thread t : crew) {
            try {
                t.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private boolean over() {
        long now = System.nanoTime();
        long gained = gainedAt;
        return failure != null || task.over() || isThrough(now, gained) || gained == 0L && others() > 0 && now - began > MOST_NANOS || gained != 0L && now - gained > Math.max(leastMore(), gained - began) && now - began > leastNanos;
    }

    private long leastMore() {
        PressWay way = best;
        if (way == null || smoothed != way) {
            return LEAST_MORE_NANOS;
        }
        double size = way.keys.length / LONG_TICKS;
        return (long) Math.min(LEAST_MORE_NANOS, Math.max(SMOOTHED_MORE_NANOS, LEAST_MORE_NANOS * size * size));
    }

    private boolean isThrough(long now, long gained) {
        long at = shorter == null ? Long.MAX_VALUE : shorter.throughAt();
        return at != Long.MAX_VALUE && now - Math.max(at, gained) > Math.max(KNOWN_QUIET_NANOS, KNOWN_ON * (at - began));
    }

    private int others() {
        int ticks = task.bestTicks();
        return ticks == rows ? 0 : ticks;
    }

    private int limit() {
        int other = others();
        PressWay now = best;
        int own = now == null ? MOST_TICKS : now.keys.length;
        return other > 0 ? Math.min(own, other) : own;
    }

    private synchronized int bar() {
        int most = limit();
        return best != null && best.presses() > 0 && best.keys.length == most ? most + 1 : most;
    }

    private void expand(PressWay at, Object spot) {
        List<PressedBlocks> presses = buttons(at.worlds[0], at.player);
        List<Job> more = new ArrayList<Job>();
        for (PressedBlocks press : presses.subList(0, Math.min(MOST_EACH, presses.size()))) {
            if (at.holds(press.button)) {
                continue;
            }
            double from = at.keys.length + press.after + PER_PRESS * at.presses() + (press.byHand() ? LATER : 0.0);
            List<Target> all = targets(at, press, press.opened(at.worlds[0]), presses);
            tries(at, press, all, from, presses, more);
            if (spot instanceof List && ButtonRay.near(at.player, press.button, 1.0)) {
                sharesTime(more, press, end, (List<?>) spot);
            }
            for (Target place : press.byHand() ? around(at.worlds[0], press.button) : Collections.<Target>emptyList()) {
                AABB r = place.goal.region();
                double rank = from + over(at.player, (r.min.x + r.max.x) / 2.0, r.min.y, (r.min.z + r.max.z) / 2.0, end);
                more.add(new Job(at, press, all, new Target(place.goal, null, 0), rank, 0));
                more.add(new Job(at, press, all, place, rank, 0));
            }
            for (int[] hatch : press.hatches) {
                BlockKind closed = at.worlds[0].at(hatch[0], hatch[1], hatch[2]);
                double[] b = closed.boxes;
                double[] seen = closed.boxCount != 1 ? null : seenFrom(at, press.button, hatch, b);
                if (seen != null && !inside(top(hatch, b, seen).region())) {
                    more.add(new Job(at, press, all, new Target(top(hatch, b, seen), null), from + over(at.player, hatch[0] + 0.5, hatch[1] + b[4], hatch[2] + 0.5, end), 0));
                }
            }
        }
        for (PressedBlocks press : buttons(at.settled(), at.player)) {
            for (Target to : at.holds(press.button) ? targets(at, press, press.opened(at.settled()), presses) : Collections.<Target>emptyList()) {
                if (lifts(at, press, to)) {
                    more.add(lift(at, press, to, at.keys.length + press.after + PER_PRESS * at.presses()));
                }
            }
        }
        add(more);
    }

    private Job lift(PressWay at, PressedBlocks press, Target to, double from) {
        Job job = new Job(at, press, null, to, from + PER_PRESS + ahead(to), 0);
        job.onward = nearer(at, to.spot);
        return job;
    }

    private double[] seenFrom(PressWay at, int[] button, int[] hatch, double[] b) {
        double[] out = seen.computeIfAbsent(Arrays.<Object>asList(at.worlds[0], button[0], button[1], button[2], hatch[0], hatch[1], hatch[2]), key -> {
            double[] spots = PressLook.seenFrom(at.worlds[0], at.player, button, hatch[0] + b[0] - SIDE, hatch[0] + b[3] + SIDE, hatch[1] + b[4], hatch[2] + b[2] - SIDE, hatch[2] + b[5] + SIDE);
            return spots == null ? new double[0] : spots;
        });
        return out.length == 0 ? null : out;
    }

    private static List<Target> around(FastWorld world, int[] hatch) {
        List<Target> out = new ArrayList<Target>();
        for (int y = hatch[1] - DEEP; y <= hatch[1]; y++) {
            for (int x = hatch[0] - WIDE; x <= hatch[0] + WIDE; x++) {
                for (int z = hatch[2] - WIDE; z <= hatch[2] + WIDE; z++) {
                    BlockKind k = world.at(x, y, z);
                    if (k.boxCount == 1 && world.at(x, y + 1, z).boxCount == 0) {
                        double[] b = k.boxes;
                        out.add(new Target(top(new int[]{x, y, z}, b, new double[]{x + b[0] - OVER, x + b[3] + OVER, z + b[2] - OVER, z + b[5] + OVER}), null));
                    }
                }
            }
        }
        return out;
    }

    private List<Target> targets(PressWay at, PressedBlocks press, FastWorld moved, List<PressedBlocks> presses) {
        List<Target> all = new ArrayList<Target>(Arrays.asList(end));
        for (int[] hatch : press.moved()) {
            BlockKind k = moved.at(hatch[0], hatch[1], hatch[2]);
            if (k.boxCount > 0 && at.presses() + 1 < MOST_CLICKS) {
                Target onto = new Target(top(hatch, highest(k.boxes), null), Arrays.asList(hatch[0], hatch[1], hatch[2], k.meta, states(moved, presses)));
                if (!inside(onto.goal.region())) {
                    all.add(onto);
                }
            }
        }
        return all;
    }

    private List<Target> tops(List<int[]> hatches, FastWorld world, List<PressedBlocks> presses, FastPlayer from) {
        List<Target> out = new ArrayList<Target>();
        for (int[] hatch : hatches) {
            BlockKind shut = world.at(hatch[0], hatch[1], hatch[2]);
            out.add(new Target(top(hatch, shut.boxes, null), Arrays.asList(hatch[0], hatch[1], hatch[2], shut.meta, states(world, presses))));
        }
        out.removeIf(top -> inside(top.goal.region()) || GoalReach.of(top.goal).reached(from));
        out.sort((a, b) -> Double.compare(beyond(a, from), beyond(b, from)));
        return out.subList(0, Math.min(MOST_TOPS, out.size()));
    }

    private synchronized boolean isPassed(Target top, PressWay at) {
        List<?> name = ((List<?>) top.spot).subList(0, 3);
        return reached.entrySet().stream().anyMatch(one -> one.getKey() instanceof List && ((List<?>) one.getKey()).subList(0, 3).equals(name) && one.getValue().stream().anyMatch(known -> known.keys.length <= at.keys.length));
    }

    private void hops(PressWay at, Object spot) {
        FastWorld world = at.settled();
        List<PressedBlocks> near = buttons(world, at.player);
        List<Job> more = new ArrayList<Job>();
        FastPlayer[] states = states(at);
        double most = Math.max(ahead(at.player), ahead(start.player));
        for (Target top : tops(new PressTimes(at, task.goal, near, this::limit, false, way -> false).shut(), world, near, at.player)) {
            if ((ahead(top) <= most || top.goal.region().max.y > start.player.posY) && !stood(states, GoalReach.of(top.goal)) && !isPassed(top, at)) {
                Job job = new Job(at, null, null, top, at.keys.length + PER_PRESS * at.presses() + ahead(at.player) - HOPS * LATER, 0);
                job.hops = true;
                job.onward = nearer(at, spot);
                more.add(job);
            }
        }
        add(more);
    }

    private double beyond(Target top, FastPlayer from) {
        AABB r = top.goal.region();
        return over(from, (r.min.x + r.max.x) / 2.0, r.max.y, (r.min.z + r.max.z) / 2.0, end);
    }

    private static double[] highest(double[] boxes) {
        int best = 0;
        for (int i = 6; i < boxes.length; i += 6) {
            best = boxes[i + 4] > boxes[best + 4] ? i : best;
        }
        return Arrays.copyOfRange(boxes, best, best + 6);
    }

    private boolean inside(AABB r) {
        return r.max.y >= region.min.y && r.min.y <= region.max.y && r.max.x >= region.min.x && r.min.x <= region.max.x && r.max.z >= region.min.z && r.min.z <= region.max.z;
    }

    private void tries(PressWay at, PressedBlocks press, List<Target> targets, double from, List<PressedBlocks> presses, List<Job> more) {
        for (Target to : targets) {
            more.add(lifts(at, press, to) ? lift(at, press, to, from) : new Job(at, press, null, to, from + over(at.player, press, to), 0));
        }
        List<PressWay> starts = atOnce(at, press);
        goes(at, press, targets, starts, from, more);
        if (press.byHand() && !starts.isEmpty()) {
            more.add(new Job(at, press, null, null, from + PER_PRESS + over(at.player, press, end), 0));
        }
    }

    private void pairs(PressWay at, PressedBlocks press) {
        List<PressedBlocks> presses = buttons(at.worlds[0], at.player);
        List<Job> more = new ArrayList<Job>();
        double from = at.keys.length + press.after + PER_PRESS * at.presses() + LATER;
        List<PressWay> starts = atOnce(at, press);
        starts.sort((a, b) -> Double.compare(a.keys.length + over(a.player, press, end), b.keys.length + over(b.player, press, end)));
        for (PressedBlocks next : presses) {
            if (!next.byHand() || Arrays.equals(next.button, press.button) || at.holds(next.button)) {
                continue;
            }
            for (PressWay start : starts.subList(0, Math.min(BOTH, starts.size()))) {
                List<PressWay> both = atOnce(start, next);
                if (!both.isEmpty()) {
                    List<Target> all = targets(start, press, both.get(0).worlds[0], presses);
                    List<Target> others = targets(start, next, both.get(0).worlds[0], presses);
                    all.addAll(others.subList(1, others.size()));
                    goes(at, press, all, both.subList(0, Math.min(BOTH, both.size())), from + PER_PRESS, more);
                }
            }
        }
        add(more);
    }

    private static List<PressWay> atOnce(PressWay at, PressedBlocks press) {
        List<PressWay> out = new ArrayList<PressWay>();
        for (PressLook.Start start : PressLook.atOnce(at.worlds, press, at.player)) {
            out.add(at.press(press, start.click, start.keys, start.yaws));
        }
        return out;
    }

    private void goes(PressWay at, PressedBlocks press, List<Target> targets, List<PressWay> starts, double from, List<Job> more) {
        for (Target to : targets) {
            starts.sort((a, b) -> Double.compare(a.keys.length + over(a.player, press, to), b.keys.length + over(b.player, press, to)));
            for (int i = 0; i < starts.size(); i++) {
                PressWay start = starts.get(i);
                more.add(new Job(start, null, null, to, from + 1.0 + start.keys.length - at.keys.length + PER_START * i + over(start.player, press, to), 0));
            }
        }
    }

    private double over(FastPlayer p, PressedBlocks press, Target to) {
        double least = Double.POSITIVE_INFINITY;
        for (int[] hatch : press.moved()) {
            least = Math.min(least, over(p, hatch[0] + 0.5, hatch[1], hatch[2] + 0.5, to));
        }
        return least;
    }

    private synchronized void forgets() {
        List<Job> paused = open.stream().filter(job -> job.leg != null || job.times != null).sorted(Once.first(this::leads).thenComparingDouble(job -> job.rank)).collect(Collectors.toList());
        long most = HeapFloor.room(scenes.isShared() ? mostNodes / 2L : mostNodes);
        long nodes = 0L;
        int steps = 0;
        for (Job job : paused) {
            if (job.leg == null) {
                nodes += job.times.size();
                job.times = nodes > most ? null : job.times;
                continue;
            }
            nodes += job.leg.hop == null ? 0 : job.leg.hop.size();
            steps += job.leg.steps == null ? 0 : 1;
            job.leg.steps = steps > MOST_STEPS ? null : job.leg.steps;
            job.leg.hop = nodes > most ? null : job.leg.hop;
        }
    }

    private synchronized void add(List<Job> more) {
        more.forEach(job -> climbing(job, 1));
        open.addAll(more);
        notifyAll();
    }

    private double over(FastPlayer p, double x, double y, double z, Target to) {
        AABB r = to.goal.region();
        double first = apart(x - p.posX, y - p.posY, z - p.posZ);
        return to == end ? first + ahead(x, y, z) : first + apart((r.min.x + r.max.x) / 2.0 - x, r.max.y - y, (r.min.z + r.max.z) / 2.0 - z) + ahead(to);
    }

    private double ahead(Target to) {
        AABB r = to.goal.region();
        return ahead((r.min.x + r.max.x) / 2.0, r.max.y, (r.min.z + r.max.z) / 2.0);
    }

    private double ahead(double x, double y, double z) {
        return apart(Math.max(0.0, Math.max(region.min.x - x, x - region.max.x)), Math.max(region.min.y - y, Math.min(0.0, region.max.y - y)),
                Math.max(0.0, Math.max(region.min.z - z, z - region.max.z)));
    }

    private static double apart(double x, double up, double z) {
        return PER_BLOCK * Math.hypot(x, z) + (up > 0.0 ? PER_BLOCK_UP * up : -PER_BLOCK * up);
    }

    private static ConstraintGoal top(int[] at, double[] box, double[] seen) {
        double[] on = seen != null ? seen : new double[]{at[0] + box[0] - SIDE, at[0] + box[3] + SIDE, at[2] + box[2] - SIDE, at[2] + box[5] + SIDE};
        return on(on[0], on[1], on[2], on[3], at[1] + box[4]);
    }

    private static ConstraintGoal on(double west, double east, double north, double south, double height) {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, west, east, true, true),
                Constraint.range(Constraint.Field.Z, north, south, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, height)), height);
    }

    private static List<Integer> states(FastWorld world, List<PressedBlocks> all) {
        List<Integer> out = new ArrayList<Integer>();
        for (PressedBlocks press : all) {
            for (int[] at : press.moved()) {
                out.addAll(Arrays.asList(at[0], at[1], at[2], world.at(at[0], at[1], at[2]).meta));
            }
        }
        return out;
    }

    private List<PressedBlocks> buttons(FastWorld world, FastPlayer from) {
        int[] low = {floor(Math.min(from.posX, region.min.x)), floor(Math.min(from.posY, region.min.y)), floor(Math.min(from.posZ, region.min.z))};
        int[] high = {floor(Math.max(from.posX, region.max.x)), floor(Math.max(from.posY, region.max.y)), floor(Math.max(from.posZ, region.max.z))};
        for (int i = 0; i < 3; i++) {
            low[i] -= AROUND;
            high[i] += AROUND;
        }
        List<PressedBlocks> out = powered(world, low, high);
        List<PressedBlocks> hands = PressedBlocks.findByHand(world, low, high);
        hands.sort((a, b) -> Double.compare(detour(a, from), detour(b, from)));
        out.addAll(hands.subList(0, Math.min(HANDS, hands.size())));
        return out;
    }

    private List<PressedBlocks> powered(FastWorld world, int[] low, int[] high) {
        List<PressedBlocks> out = PressedBlocks.findSwitches(world, low, high);
        out.addAll(PressedBlocks.findReleases(world, low, high));
        return PressedBlocks.hinted(world, out, hints);
    }

    private List<PressedBlocks> inReach(FastWorld world, FastPlayer from) {
        int[] low = {floor(from.posX) - REACH, floor(from.posY) - REACH, floor(from.posZ) - REACH};
        int[] high = {floor(from.posX) + REACH, floor(from.posY) + REACH, floor(from.posZ) + REACH};
        List<PressedBlocks> out = powered(world, low, high);
        out.addAll(PressedBlocks.findByHand(world, low, high));
        return out;
    }

    private double detour(PressedBlocks press, FastPlayer from) {
        return over(from, press.button[0] + 0.5, press.button[1] + 0.5, press.button[2] + 0.5, end);
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }

    private Job onward() {
        Job out = lead != null || LEAD_SHARE * led > onwards + others ? null : open.stream().filter(this::leads).min(Comparator.comparingInt(this::round).thenComparingDouble(job -> -job.at.player.posY).thenComparingLong(job -> -ledOn(job.onward)).thenComparingInt(job -> job.hops ? job.turn + order(job) : 2 * job.turn + 2 + STAYS * order(job)).thenComparingDouble(job -> job.rank)).orElse(null);
        lead = out != null ? out : lead;
        out = out != null ? out : open.stream().filter(job -> job.onward != null && !isLeadOnly(job) && (onwards <= others || spent.getOrDefault(job.onward, 0L) < FRESH_NANOS)).min(Comparator.comparingDouble(this::fed).thenComparingDouble(job -> job.rank - LATER * job.turn).thenComparingInt(job -> -job.turn)).orElse(null);
        out = out != null ? out : open.stream().filter(job -> !isLeadOnly(job)).min(Comparator.comparingDouble(job -> job.rank)).orElse(busy == 0 ? open.peek() : null);
        open.remove(out);
        return out;
    }

    private boolean isLeadOnly(Job job) {
        return leads(job) && !job.hops;
    }

    private void yields(Object spot, PressWay way) {
        if (lead != null && lead.leg != null && reached.get(spot).size() == 1 && way.player.posY > lead.at.player.posY) {
            lead.leg.until = System.nanoTime();
        }
    }

    private long ledOn(Object spot) {
        return ledOn.getOrDefault(name(spot), 0L);
    }

    private int order(Job job) {
        FastPlayer at = job.at.player;
        double ahead = ahead(at);
        return (int) reached.entrySet().stream().filter(one -> name(one.getKey()).equals(name(job.onward))).flatMap(one -> one.getValue().stream()).filter(way -> way.player.posY == at.posY && ahead(way.player) < ahead).count();
    }

    private Object nearer(PressWay at, Object spot) {
        return ahead(at.player) > ahead(start.player) && at.player.posY <= start.player.posY ? null : spot;
    }

    private static void sharesTime(List<Job> more, PressedBlocks press, Target end, List<?> spot) {
        List<Object> own = new ArrayList<Object>(spot);
        own.add(Arrays.asList(press.button[0], press.button[1], press.button[2]));
        more.stream().filter(job -> job.press == press && job.then == null && job.to == end).forEach(job -> job.onward = own);
    }

    private double ahead(FastPlayer p) {
        return ahead(p.posX, p.posY, p.posZ);
    }

    private boolean leads(Job job) {
        return job.press == null && job.onward != null && (job.hops ? !job.far : job.turn > 0 && !astray.contains(job.onward) && !climbs(job.onward));
    }

    private boolean climbs(Object spot) {
        return climbing.getOrDefault(spot, 0) > 0 && ledOn(spot) < ROUND_NANOS;
    }

    private void climbing(Job job, int by) {
        if (job.hops && !job.far) {
            climbing.merge(job.onward, by, Integer::sum);
        }
    }

    private static Object name(Object spot) {
        return spot instanceof List ? new ArrayList<Object>(((List<?>) spot).subList(0, 3)) : spot;
    }

    private FastPlayer[] states(PressWay way) {
        return ModelReplay.states(way.over(start.worlds, 0), 0, start.player, way.keys, way.yaws);
    }

    private static boolean stood(FastPlayer[] states, GoalReach place) {
        return Arrays.stream(states).anyMatch(p -> p.onGround && place.reached(p));
    }

    private int depth(Target to, PressWay way) {
        if (to.spot != null) {
            places.putIfAbsent(to.spot, GoalReach.of(to.goal));
        }
        FastPlayer[] states = states(way);
        return (int) places.entrySet().stream().filter(place -> stood(states, place.getValue())).map(place -> name(place.getKey())).distinct().count();
    }

    private int round(Job job) {
        return Math.getExponent(1.0 + (double) ledOn(job.onward) / ROUND_NANOS) - DEEPER * depths.getOrDefault(name(job.onward), 0);
    }

    private double fed(Job job) {
        return Math.scalb((double) spent.getOrDefault(job.onward, 0L), -DEEPER * depths.getOrDefault(name(job.onward), 0));
    }

    private synchronized void spends(Job job, long nanos) {
        if (job.onward != null) {
            spent.merge(job.onward, job == lead ? all * nanos : nanos, Long::sum);
        }
        if (job == lead) {
            led += nanos;
            ledOn.merge(name(job.onward), nanos, Long::sum);
            lead = null;
        } else if (job.onward == null) {
            others += nanos;
        } else {
            onwards += nanos;
        }
    }

    private synchronized Job next(BooleanSupplier goesOn) throws InterruptedException {
        while (failure == null && !over() && goesOn.getAsBoolean()) {
            Job job = lead != null && busy > all / 2 ? null : onward();
            if (job == null && open.isEmpty() && busy == 0) {
                return null;
            }
            if (job == null) {
                wait(20L);
            } else if (job.at.keys.length + 1 < bar() && !known(job.to, job.at.keys.length)) {
                busy++;
                return job;
            } else {
                climbing(job, -1);
            }
        }
        return null;
    }

    private synchronized boolean known(Target to, int ticks) {
        return to != null && to.spot != null && reached.getOrDefault(to.spot, Collections.<PressWay>emptyList()).stream().filter(known -> known.keys.length <= ticks).count() >= PLACES;
    }

    private synchronized boolean known(Target to, PressWay way) {
        return to.spot != null && reached.getOrDefault(to.spot, Collections.<PressWay>emptyList()).stream().filter(known -> known.keys.length <= way.keys.length && lastsAs(known, way)).count() >= PLACES;
    }

    private static boolean lastsAs(PressWay known, PressWay way) {
        return known.left() + MORE_LEFT > way.left();
    }

    private boolean isAlike(Target to, PressWay way) {
        return reached.getOrDefault(to.spot, Collections.<PressWay>emptyList()).stream().anyMatch(known -> known.keys.length <= way.keys.length && lastsAs(known, way) && known.presses() == way.presses() && (to.spot instanceof List ? beside(known, way) : PressShorten.apart(known.player, way.player) < ALIKE));
    }

    private void work() {
        work(() -> true);
    }

    private void work(BooleanSupplier goesOn) {
        try {
            for (Job job = next(goesOn); job != null; job = next(goesOn)) {
                long began = System.nanoTime();
                sight.begins(job);
                try {
                    if (!done(job)) {
                        add(Collections.singletonList(job.later()));
                        forgets();
                    }
                } finally {
                    sight.ends(job);
                    spends(job, System.nanoTime() - began);
                    synchronized (this) {
                        busy--;
                        climbing(job, -1);
                        notifyAll();
                    }
                }
            }
        } catch (HopScenes.Ended e) {
            return;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            fails(e);
        }
    }

    private void safely(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException e) {
            fails(e);
        }
    }

    private synchronized void fails(RuntimeException e) {
        failure = e;
        notifyAll();
    }

    public PressedBlocks trying() {
        return trying;
    }

    public void shows(RouteSight sight) {
        this.sight.shows(sight);
    }

    private boolean done(Job job) {
        trying = job.press == null ? trying : job.press;
        PressWay at = job.at;
        if (job.to == null) {
            pairs(at, job.press);
            return true;
        }
        if (job.hops || job.press != null && job.then == null && lifts(at, job.press, job.to)) {
            job.times = job.times == null ? new PressTimes(at, job.to.goal, job.hops ? buttons(at.settled(), at.player) : Collections.singletonList(job.press), this::limit, false, way -> landed(job.to, way)).on(scenes).on(spots).tells(sight) : job.times;
            if (job.hops && job.turn == 0) {
                job.times.near();
            } else if (job.far) {
                job.times.widens();
            }
            long until = System.nanoTime() + (LIFT_NANOS << job.turn);
            int hands = job.hops && job == lead ? all : 1;
            boolean ends = job.times.run(() -> over() || System.nanoTime() >= until || known(job.to, MOST_TICKS), task.awake(() -> hands), hands, task::beside) || job.turn + 1 == (job.hops ? HOP_TURNS : TURNS);
            return ends && !job.times.isOff();
        }
        FastWorld[] worlds = job.press == null ? at.worlds : job.then == null ? job.press.openFrom(at.worlds, 1)
                : job.to.bare < 0 ? at.worlds : without(at.worlds, job.press.button, job.to.bare);
        RouteEngine.Found found = job.press == null ? (keys, yaws) -> landed(job.to, at.walk(keys, yaws))
                : job.then == null ? (keys, yaws) -> along(job, worlds, keys, yaws) : (keys, yaws) -> stands(job, worlds, keys, yaws);
        if (job.turn < TURNS) {
            job.leg = job.leg == null ? new Leg(job.to, worlds, at.player, found) : job.leg;
            boolean ends = job.leg.ends(Math.min(LEG_TICKS, bar() - at.keys.length), FIRST_NANOS << job.turn);
            boolean goesOn = job.onward != null && job.turn > 0;
            if (!ends && !job.leg.landed && job.onward != null && job.press == null) {
                job.leg.dives(job.to, () -> Math.min(LEG_TICKS, bar() - at.keys.length), job == lead ? all : Math.max(1, all / DIVERS));
            }
            if (!ends && !job.leg.landed && (goesOn || job.turn >= STEPS) && job.press == null) {
                job.leg.steps(task, job.to, () -> limit() - at.keys.length, 2L * FIRST_NANOS << job.turn, goesOn ? LEAD_NANOS : 0L);
                if (goesOn && !job.leg.steps.leads) {
                    astray.add(job.onward);
                }
            }
            return ends || (job.press == null || job.press.byHand()) && job.leg.landed || job.turn + 1 == TURNS && (job.then != null || job.leg.landed);
        }
        job.leg.steps(task, job.to, () -> limit() - at.keys.length, LONG_NANOS, job.onward == null ? 0L : LONG_NANOS);
        return true;
    }

    private static boolean lifts(PressWay at, PressedBlocks press, Target to) {
        return to.spot != null && !press.stays() && press.hatches.stream().anyMatch(hatch -> {
            BlockKind shut = at.worlds[0].at(hatch[0], hatch[1], hatch[2]);
            return shut.boxCount == 1 && GoalReach.of(top(hatch, shut.boxes, null)).reached(at.player);
        });
    }

    private static FastWorld[] without(FastWorld[] worlds, int[] hatch, int from) {
        FastWorld[] out = worlds.clone();
        for (int t = from; t < out.length; t++) {
            out[t] = out[t].changed(Arrays.asList(hatch[0], hatch[1], hatch[2]), world -> {
                FastWorld open = world.copy();
                open.set(hatch[0], hatch[1], hatch[2], BlockKind.EMPTY);
                return open;
            });
        }
        return out;
    }

    private boolean stands(Job job, FastWorld[] worlds, int[] keys, float[] yaws) {
        PressWay at = job.at;
        PressWay place = at.walk(keys, yaws);
        if (!place.clear) {
            return false;
        }
        for (PressWay o : job.leg.places) {
            if (place.keys.length > o.keys.length + 1 || place.keys.length == o.keys.length && same(place.player, o.player)) {
                return false;
            }
        }
        job.leg.places.add(place);
        List<Job> more = new ArrayList<Job>();
        if (GoalReach.of(job.to.goal).reached(place.player)) {
            tries(place, job.press, job.then, place.keys.length + job.press.after + PER_PRESS * place.presses(), buttons(place.worlds[0], place.player), more);
        }
        if (job.leg.places.size() == 1 && !job.press.byHand() && job.to.spot != PART) {
            for (Target part : parts(job.to)) {
                more.add(new Job(at, job.press, job.then, part, job.rank + LATER, 0));
            }
        }
        int blocked = PressLook.apart(at.worlds, worlds, at.player, keys, yaws);
        if (blocked > job.to.bare) {
            more.add(new Job(at, job.press, job.then, new Target(job.to.goal, null, blocked), job.rank + 1.0, 0));
        }
        for (PressLook.Start start : job.press.byHand() ? PressLook.along(at.worlds, at.worlds, job.press, at.player, keys, yaws, 1, keys.length - 1) : Collections.<PressLook.Start>emptyList()) {
            PressWay next = at.press(job.press, start.click, start.keys, start.yaws);
            for (Target to : job.then) {
                more.add(new Job(next, null, null, to, next.keys.length + PER_PRESS * next.presses() + over(next.player, job.press, to), 0));
            }
        }
        add(more);
        return false;
    }

    private static List<Target> parts(Target whole) {
        AABB r = whole.goal.region();
        double x = (r.min.x + r.max.x) / 2.0;
        double z = (r.min.z + r.max.z) / 2.0;
        return Arrays.asList(new Target(on(r.min.x, x, r.min.z, r.max.z, r.min.y), PART), new Target(on(x, r.max.x, r.min.z, r.max.z, r.min.y), PART),
                new Target(on(r.min.x, r.max.x, r.min.z, z, r.min.y), PART), new Target(on(r.min.x, r.max.x, z, r.max.z, r.min.y), PART));
    }

    private static boolean beside(PressWay some, PressWay other) {
        return some.keys.length <= other.keys.length && Math.hypot(some.player.posX - other.player.posX, some.player.posZ - other.player.posZ) < ELSEWHERE;
    }

    private static boolean same(FastPlayer p, FastPlayer q) {
        return Math.abs(p.posX - q.posX) + Math.abs(p.posZ - q.posZ) + Math.abs(p.motionX - q.motionX) + Math.abs(p.motionZ - q.motionZ) < APART;
    }

    private boolean along(Job job, FastWorld[] opened, int[] keys, float[] yaws) {
        PressWay at = job.at;
        List<PressLook.Start> starts = PressLook.along(at.worlds, opened, job.press, at.player, keys, yaws, 1, keys.length - 1);
        if (job.to.spot != null && !job.press.stays()) {
            starts.sort(Comparator.comparingDouble((PressLook.Start start) -> start.loss).thenComparingInt(start -> -start.click));
        }
        for (PressLook.Start start : starts.subList(0, Math.min(AGAIN, starts.size()))) {
            PressWay next = at.press(job.press, start.click, start.keys, start.yaws);
            int from = start.click + 1;
            PressWay same = next.walk(Arrays.copyOfRange(keys, from, keys.length), Arrays.copyOfRange(yaws, from, keys.length));
            if (GoalReach.of(job.to.goal).reached(same.player)) {
                job.leg.landed |= landed(job.to, same);
                break;
            }
            new Leg(job.to, next.worlds, next.player, (k, y) -> job.leg.landed |= landed(job.to, next.walk(k, y)))
                    .ends(Math.min(bar() - next.keys.length, keys.length + SLACK + 1 - from), AGAIN_NANOS);
        }
        return false;
    }

    private boolean landed(Target to, PressWay found) {
        if (!found.clear) {
            return false;
        }
        GoalReach place = GoalReach.of(to.goal);
        PressWay way = found.keys.length < bar() ? found.needed(start, one -> place.reached(one.player) && (to == end || one.settlesAs(found))) : found;
        int depth = to == end ? 0 : depth(to, way);
        synchronized (this) {
            if (way.keys.length >= bar() || known(to, way) || to != end && isAlike(to, way)) {
                return false;
            }
            if (to == end && way.keys.length == limit()) {
                if (way.presses() > 0 && !way.clicks().equals(best.clicks()) && alike.size() < MOST_ALIKE) {
                    alike.putIfAbsent(way.clicks(), way);
                }
                return false;
            }
            if (to != end) {
                reached.computeIfAbsent(to.spot, spot -> new ArrayList<PressWay>()).add(way);
                depths.merge(name(to.spot), depth, Math::min);
                sight.stands(way);
                yields(to.spot, way);
            } else if (rows > 0 && way.keys.length >= rows || this.found.take(way.pressed(pitch, goesOn))) {
                best = way;
                alike.clear();
                gainedAt = System.nanoTime();
                scenes.shares(false);
                return true;
            } else {
                return false;
            }
        }
        if (again != null && way.presses() > 0) {
            again.adds(way);
        }
        Object onward = way.presses() > 0 ? nearer(way, to.spot) : null;
        if (!GoalReach.of(end.goal).reached(way.player) || !landed(end, way)) {
            Job job = new Job(way, null, null, end, way.keys.length + PER_PRESS * way.presses() + ahead(way.player), 0);
            job.onward = onward;
            add(Collections.singletonList(job));
            if (job.onward != null && dives != null && gainedAt == 0L) {
                dives.adds(way);
            }
        }
        expand(way, onward);
        if (timed && way.presses() > 0) {
            hops(way, to.spot);
        }
        return true;
    }
}
