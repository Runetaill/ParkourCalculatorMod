package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Once;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.WayOut;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;

final class StepBoard {

    static final int FIRST_PART = 100;
    private static final int MOST_HELD = 100;
    private static final long HELD_NANOS = 10_000_000L;
    static final int DONE = 199;
    private static final long WAY_NANOS = 50_000_000L;
    private static final double FRESH_SHARE = 0.25;
    private static final long FRESH_NANOS = 2_000_000_000L;
    private static final int FRESH_TRIES = 4;
    private static final int WAY_STEPS = 12;
    private static final int AIM = -1;
    private static final int BESIDE = -2;
    private static final long FREE_NANOS = 1_000_000_000L;
    private static final double SWUM_SHARE = 0.05;
    private static final double FAN_SHARE = 0.1;
    private static final double GREED = 1.3;
    private static final double AGAIN = 6.0;
    private static final double ROUND = 2.0;
    private static final long OLD = 1_000_000_000L;
    private static final double LATER = 6.0;
    private static final int FRESH = 3;
    private static final double CROWD = 1.5;
    private static final double OTHERS = 0.2;
    private static final double TRIED = 1.5;
    private static final double LONG = 0.3;
    private static final int SHORT = 12;
    private static final int TURNS = 3;
    private static final double EARLY = 0.05;
    private static final double ASIDE = 1000.0;
    private static final int LATEST = 6;
    private static final int DRIFTS = 2;
    private static final int MOST_GLIDES = 8;
    private static final double GLIDED = 20.0;
    private static final double AGAIN_GLIDES = 10.0;
    private static final long GLIDES_NANOS = 15_000_000_000L;
    private static final double SOAKS = 0.3;
    private static final double FASTER = 0.08;
    private static final long WADING = 5L;
    private static final long GLIDING = 2L;
    private static final long PROVING = 4L;
    private static final int LEAVING = 2;
    private static final long CHECKING = 5L;
    private static final long TOUCHING = 8L;
    private static final long TOUCHES = 2_000_000_000L;
    private static final long UNASKED_AFTER = 4_000_000_000L;
    private static final double NEARER = 5.0;
    private static final long STOOD_NANOS = 1_000_000_000L;
    private static final double STOOD_TICKS = 40.0;
    private static final double WIDER_TICKS = 120.0;
    private static final long LOOKING = 3L;
    private static final long LOOKS_AFTER = 1_000_000_000L;
    private static final long PROVES_AFTER = 1_000_000_000L;
    static final long CLICKED = 4L;
    private static final long FANS_AFTER = 1_000_000_000L;
    private static final long WEB_NANOS = 1_000_000_000L;
    private static final double WAITS = 1000.0;
    private static final int MOST_RENEWED = 4;
    private static final double DRY = 12.0;
    private static final double AGAIN_WEBS = 100.0;
    private static final double WEBS_AWAY = 20.0;
    private static final double SAME_WEBS = 6.0;
    private static final double DRIFT_SIDE = 10.0;
    private static final double DRIFT_ABOVE = 1.3;
    private static final double DRIFT_BELOW = 12.0;
    private static final double DRIFT_SPEED = 0.25;
    private static final double DRIFT_TICKS = 10.0;
    private static final double LEAST_BOUNCE = 0.1;
    private static final double BOUNCES = 0.6;
    private static final long LOOK_MILLIS = 100L;
    private static final int MOST_IDLED = 10;
    private static final long WILD_QUIET = 2_000_000_000L;
    private static final double DOUBTED = 200.0;
    private static final long GUESS_NANOS = 2_000_000_000L;
    private static final int GUESSES = 12;
    private static final int MOST_GUESSES = 120;
    private static final int GUESS_RESTS = 8;
    private static final long STANDS_NANOS = 20_000_000_000L;
    private static final double LOST_SHARE = 1.5;
    static final double ALIKE = 0.005;
    private static final double UNTRIED_SHARE = 0.4;
    private static final double UNTRIED_TICKS = 0.05;
    private static final long UNTRIED_AGAIN = 5_000_000L;
    private static final double SAME_JUMP = 10.0;
    private static final int SAME_SHARE = 4;
    private static final double AROUND = 40.0;
    private static final int FIRSTS = 4;
    private static final int RELANDS = 4;
    private static final long RELANDS_AFTER = 1_000_000_000L;
    private static final double REFUTED = 100.0;
    private static final long WILD_AFTER = 50_000_000L;
    private static final double WILD_SHARE = 0.5;
    private static final double STUCK_SHARE = 1.0;
    private static final long STUCK_AFTER = 4_000_000_000L;
    private static final long STUCK_ASKED = 500_000_000L;
    private static final long STUCK_FAR = 40_000_000_000L;
    private static final double NEAR_TICKS = 250.0;

    static final class Job {
        final StepArrival from;
        final StepMap.Step step;
        final StepWindows.Window window;
        final StepScout.Ahead ahead;
        long began;
        private int level;
        private double worth;
        private boolean untried;
        private boolean runs;
        private boolean first;
        private boolean relands;
        private boolean fresh;
        StepLand.Node walks;
        StepMap.Step proves;
        boolean asks;
        boolean leaves;
        StepMap.Step glide;
        StepArrival by;
        int round;

        private Job() {
            this(null, null);
        }

        private Job(StepArrival from, StepMap.Step step) {
            this.from = from;
            this.step = step;
            this.window = null;
            this.ahead = null;
        }

        private Job(StepScout.Ahead ahead) {
            this.from = null;
            this.step = null;
            this.window = null;
            this.ahead = ahead;
        }

        private Job(StepArrival from, StepMap.Step step, int level, double worth) {
            this(from, step);
            this.level = level;
            this.worth = worth;
        }

        private Job(StepWindows.Window window) {
            this.from = null;
            this.step = null;
            this.window = window;
            this.ahead = null;
        }

        boolean wild() {
            return from == null && window == null && ahead == null && proves == null && !asks && !leaves;
        }

        boolean runs() {
            return runs;
        }

        boolean fresh() {
            return fresh;
        }

        boolean first() {
            return first;
        }

        int level() {
            return level;
        }

        boolean drifts() {
            return from != null && step == null;
        }

        String name() {
            return leaves ? "job: can a jump from here land" : asks ? "job: can the plan land" : proves != null ? "job: can it land" : window != null ? "job: shorter window" : ahead != null ? "job: look ahead" : wild() ? "job: wild tries" : first ? "job: first try" : fresh ? "job: new arrival for the waiting step" : drifts() ? "job: out of webs" : runs ? "job: walks the plan" : untried ? "job: untried step" : "job: next step";
        }
    }

    private final class Owed {
        private final Job job;

        private Owed(Job job) {
            this.job = job;
        }

        private boolean sooner(StepArrival next) {
            for (StepArrival known = job.from; known != null; known = known.before) {
                if (known.node == next.node && next.tick < known.tick && next.player.onGround && !worlds(next).wet(next)) {
                    return true;
                }
            }
            return false;
        }
    }

    final RouteEngine.Task task;
    final StepLand map;
    volatile StepMap steps;
    volatile StepGround ground;
    final StepWorlds worlds;
    volatile boolean spreads = true;
    volatile BooleanSupplier rests = () -> false;
    final HopScenes scenes = HopScenes.narrow();
    final StepWeigh weigh = new StepWeigh(this);
    final StepWindows windows;
    final StepWild wild;
    final StepLeaps leaps = new StepLeaps(this);
    final Map<Object, Integer> probed = new ConcurrentHashMap<Object, Integer>();
    final Map<Object, Integer> swayed = new ConcurrentHashMap<Object, Integer>();
    final Set<Object> unanswered = ConcurrentHashMap.newKeySet();
    final StepBack back = StepBack.on(this);
    final StepCorners corners = new StepCorners(this);
    final StepDirect direct = new StepDirect(this);
    final StepProof proof = new StepProof(this);
    private final Map<Integer, Integer> held = new ConcurrentHashMap<Integer, Integer>();
    final StepScout scout;
    final StepArrival start;
    final boolean throwsAhead;
    StepDarts hears;
    private final RouteEngine.Found found;
    private final int levels;
    final int workers;
    StepRoad road;
    private boolean deepened;
    private int hands;
    private int lent;
    private long forgiven;
    private final List<StepArrival> arrivals = new ArrayList<StepArrival>();
    private final Map<StepLand.Node, List<StepArrival>> at = new LinkedHashMap<StepLand.Node, List<StepArrival>>();
    private final Map<StepLand.Node, StepLand.Node> quirks = new HashMap<StepLand.Node, StepLand.Node>();
    private final List<Owed> owed = new ArrayList<Owed>();
    private final Deque<Job> due = new ArrayDeque<Job>();
    private final Deque<Job> ready = new ArrayDeque<Job>();
    private volatile int best = Integer.MAX_VALUE;
    private StepArrival last;
    private Runnable shorter;
    private int picks;
    private long worked;
    private long scouted;
    private long checked;
    private double before = Double.POSITIVE_INFINITY;
    private long nearedAt;
    private long stoodAt;
    private long touching;
    private final Deque<StepMap.Step> seen = new ArrayDeque<StepMap.Step>();
    private long proved;
    private boolean asked;
    private long waded;
    private long webbed;
    private int soaking;
    private final Set<List<Integer>> hopeless = new HashSet<List<Integer>>();
    private final List<FastPlayer> drifted = new ArrayList<FastPlayer>();
    private StepWebs.Search halfway;
    private int wading;
    private int turns;
    private boolean mended;
    private boolean mendedRun;
    private int active;
    private int scouting;
    private int proving;
    private long planned;
    private boolean asking;
    private long wayAt;
    private int running;
    private int narrowing;
    private int straying;
    private long strayed;
    private long guessed;
    private long quietUntil = System.nanoTime();
    private long gained;
    private volatile int renewed;
    private volatile int idled;
    private int trying;
    private int firsts;
    private int relanding;
    private long relanded;
    private int freshening;
    private long freshened;
    private StepMap.Step freshOn;
    private final Set<StepMap.Step> touched = new HashSet<StepMap.Step>();
    private long triedNew;
    private long nothingNew;
    private long fresh;
    private double nearest = Double.POSITIVE_INFINITY;
    private long newest;
    private long looked;
    private StepBounces bounces;
    private final List<StepArrival> aside = new ArrayList<StepArrival>();
    private final List<StepArrival> soaked = new ArrayList<StepArrival>();
    private long swum;
    private long fanning;
    private final Set<StepLand.Node> fanned = Collections.newSetFromMap(new IdentityHashMap<StepLand.Node, Boolean>());
    private long searched;
    final StepRoom room;
    volatile StepPresses presses;
    final StepWhy why;

    StepBoard(RouteEngine.Task task, RouteEngine.Found found, StepLand map, WayOut out, int levels, int workers) {
        this.task = task;
        this.found = found;
        this.map = map;
        this.levels = levels;
        this.workers = workers;
        this.room = new StepRoom(workers);
        this.worlds = new StepWorlds(task);
        this.steps = new StepMap(map, task.goal.region());
        this.bounces = new StepBounces(steps, map.pace);
        this.ground = new StepGround(map, false);
        this.windows = new StepWindows(this);
        this.wild = new StepWild(this);
        this.scout = StepScout.far(steps, map) ? new StepScout(this) : null;
        this.start = new StepArrival(map.start, task.origin());
        this.throwsAhead = out == null;
        this.why = StepWhy.of(this);
        put(start);
        if (out != null) {
            put(new StepArrival(start, map.start, out.player, out.keys(new int[0]), out.yaws(new float[0])));
        }
    }

    int workers() {
        return workers;
    }

    void leaves() {
        leaps.leaves();
        wild.leaves();
    }

    int best() {
        return best;
    }

    StepWorlds worlds(StepArrival at) {
        return at.worlds == null ? worlds : at.worlds;
    }

    void follows(Runnable shorter) {
        this.shorter = shorter;
    }

    private void follows() {
        int known = shorter == null ? 0 : task.bestTicks();
        if (known > 0 && known < best) {
            shorter.run();
        }
    }

    synchronized boolean stuck() {
        return best == Integer.MAX_VALUE && (map.isOpen() || worked - newest > (scout == null ? asked ? STUCK_ASKED : STUCK_AFTER : STUCK_FAR) || scout != null && (map.scope.tight() && (presses == null || !isNear() || worked - newest > STUCK_AFTER) || scout.lost()));
    }

    private boolean isNear() {
        return map.leads() && steps.left(start.node) < NEAR_TICKS;
    }

    synchronized void takesOver(StepBoard old) {
        swayed.putAll(old.swayed);
        Map<StepArrival, StepArrival> now = new IdentityHashMap<StepArrival, StepArrival>();
        List<StepArrival> known = new ArrayList<StepArrival>(arrivals);
        Map<Integer, List<StepLand.Node>> places = map.nodes.stream().collect(Collectors.groupingBy(node -> Arrays.hashCode(node.region)));
        int starts = 0;
        for (StepArrival from : old.arrivals()) {
            if (from.before == null) {
                StepArrival same = known.get(starts++);
                now.put(from, same);
                remembers(old, from, same);
                continue;
            }
            StepArrival next = takesOver(old, from, now, known, places);
            if (next == null) {
                continue;
            }
            if (steps.left(next.node) >= StepMap.NEVER && old.quirks.containsKey(from.node)) {
                quirks(next.before.node, next.node, from.keys.length);
            }
            if (leads(next.node, from.tick)) {
                put(next);
                learns(next);
                remembers(old, from, next);
            }
        }
        steps.takesOver(old.steps);
        drifted.addAll(old.drifted);
        direct.takesOver(old.direct);
        old.probed.forEach((jump, missed) -> {
            if (missed < StepProbe.LANDED) {
                probed.put(jump, missed);
            }
        });
        unanswered.addAll(old.unanswered);
        if (scout != null && old.scout != null) {
            scout.takesOver(old.scout);
        }
    }

    private StepArrival takesOver(StepBoard old, StepArrival from, Map<StepArrival, StepArrival> now, List<StepArrival> starts, Map<Integer, List<StepLand.Node>> places) {
        Deque<StepArrival> chain = new ArrayDeque<StepArrival>();
        for (StepArrival at = from; at != null && !now.containsKey(at); at = at.before) {
            chain.push(at);
        }
        for (StepArrival at : chain) {
            if (at.before == null) {
                now.put(at, starts.stream().filter(start -> start.exact(at.player)).findFirst().orElse(null));
                continue;
            }
            StepArrival before = now.get(at.before);
            StepLand.Node node = before == null ? null : place(at, old.worlds(at).at(at.tick - 1), places);
            StepArrival next = null;
            if (node != null && !node.aim) {
                next = new StepArrival(before, node, at.player, at.keys, at.yaws);
                next.worlds = at.worlds;
                next.clicks = at.clicks;
                next.moved = at.moved;
                next.laid = at.laid;
                next.drifts = at.drifts;
            }
            now.put(at, next);
        }
        return now.get(from);
    }

    private StepLand.Node place(StepArrival at, FastWorld world, Map<Integer, List<StepLand.Node>> places) {
        StepLand.Node node = ground.under(at.player, world);
        return node != null ? node : places.getOrDefault(Arrays.hashCode(at.node.region), Collections.emptyList()).stream().filter(known -> known.same(at.node)).findFirst().orElse(null);
    }

    private void remembers(StepBoard old, StepArrival from, StepArrival next) {
        for (StepMap.Step was : old.steps.from(from.node)) {
            int slot = old.slot(was);
            int level = from.notes().levels.getOrDefault(slot, 0);
            StepMap.Step step = level == 0 || level >= FIRST_PART || was.beside ? null : steps.from(next.node).stream().filter(now -> !now.beside && now.doors.equals(was.doors) && now.to.same(was.to)).findFirst().orElse(null);
            if (step == null) {
                continue;
            }
            int possible = from.notes().possible.getOrDefault(slot, 0);
            next.notes().levels.put(slot(step), level);
            next.notes().possible.put(slot(step), possible);
            next.notes().expected.put(slot(step), from.notes().expected.getOrDefault(slot, 0));
            step.misses(possible, level - 1, next.player.motionY);
            if (level >= StepSearch.QUICK && next.node.slime) {
                wantsParts(next, step);
            }
        }
    }

    synchronized StepArrival soaked() {
        if (soaked.isEmpty() || swum > FREE_NANOS + SWUM_SHARE * searched) {
            return null;
        }
        StepArrival out = Collections.min(soaked, Comparator.comparingDouble(at -> steps.left(at.node)));
        soaked.remove(out);
        return out;
    }

    synchronized boolean fans(StepLand.Node node) {
        return !fanned.contains(node) && fanning <= FREE_NANOS + FAN_SHARE * searched;
    }

    synchronized void fanned(StepLand.Node node, long nanos) {
        fanned.add(node);
        fanning += nanos;
    }

    synchronized void swum(long nanos) {
        swum += nanos;
    }

    synchronized int renewed() {
        return Math.min(MOST_RENEWED, renewed);
    }

    boolean isIdle() {
        return idled >= MOST_IDLED;
    }

    synchronized Job next() {
        while (!task.over() && !rests.getAsBoolean() && (presses == null || best == Integer.MAX_VALUE)) {
            follows();
            int now = Math.max(1, Math.min(task.hands(), room.crew()) - lent);
            forgiven = now == 1 && hands > 1 ? Math.max(forgiven, scouted - worked) : forgiven;
            hands = now;
            boolean full = active >= hands;
            Job job = full ? null : chosen();
            job = job == null && !full ? looks() : job;
            job = job == null && !full && presses == null && spreads && best == Integer.MAX_VALUE && scout == null && soaking * 2 < hands ? webs() : job;
            if (job != null) {
                active++;
                job.began = StepClock.nanos();
                if (job.window != null) {
                    narrowing++;
                } else if (job.asks) {
                    asking = true;
                    proving++;
                } else if (job.leaves || job.proves != null) {
                    proving++;
                } else if (job.ahead != null) {
                    scouting++;
                } else if (job.wild()) {
                    return strays(job);
                } else if (job.drifts()) {
                    job.glide = job.glide == null && job.from.glides <= job.from.drifts ? glide(job.from) : job.glide;
                    if (job.glide != null) {
                        job.round = job.from.glides++;
                        job.from.notes().soaked.merge(job.glide.to.id, 1, Integer::sum);
                    } else {
                        job.from.drifting = true;
                    }
                    drifted.add(job.from.player);
                    soaking++;
                    wading += dry(job.from) ? 1 : 0;
                } else if (job.first) {
                    firsts++;
                    touched.add(job.step);
                    job.from.notes().busy.add(slot(job.step));
                } else {
                    trying += job.untried ? 1 : 0;
                    freshening += job.fresh ? 1 : 0;
                    running += job.runs ? 1 : 0;
                    relanding += job.relands ? 1 : 0;
                    job.step.begins();
                    job.from.notes().busy.add(slot(job.step));
                    job.from.tried += job.from.notes().levels.getOrDefault(slot(job.step), 0) < StepSearch.QUICK ? 0 : 1;
                }
                return job;
            }
            if (!full && active == narrowing + straying + scouting + proving && (active == straying || renewed < MOST_RENEWED)) {
                if (best < Integer.MAX_VALUE && renewed >= MOST_RENEWED && strayed - gained >= WILD_QUIET) {
                    notifyAll();
                    return null;
                }
                renew();
            }
            if (!full && presses == null) {
                active++;
                return strays(new Job());
            }
            idled += active == 0 ? 1 : 0;
            try {
                wait(LOOK_MILLIS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return null;
            }
        }
        return null;
    }

    synchronized void lends(int more) {
        lent += more;
    }

    private Job looks() {
        StepScout.Ahead out = scout == null || !spreads || best < Integer.MAX_VALUE || !hasRoom() ? null : scout.next();
        return out == null ? null : new Job(out);
    }

    private boolean looksAhead() {
        return scouted <= (alone() ? worked + forgiven : LOOKING * worked + LOOKS_AFTER);
    }

    private boolean sparesLook() {
        return alone() ? looksAhead() : hasRoom() && scouting + proving < room();
    }

    private boolean hasRoom() {
        return scouting < room();
    }

    private int room() {
        return Math.max(1, hands * 3 / 4);
    }

    synchronized boolean alone() {
        return hands == 1 && lent == 0;
    }

    synchronized String shares() {
        return String.format(Locale.ROOT, "real %.1f s, looks ahead %.1f s, plan proofs %.1f s, landing checks %.1f s, first tries %.1f s, checks %.1f s", worked / 1.0e9, scouted / 1.0e9, planned / 1.0e9, proved / 1.0e9, touching / 1.0e9, checked / 1.0e9);
    }

    private void explores() {
        long now = worked + strayed;
        long began = System.nanoTime();
        if (!map.isOpen() && !map.isDoubted() || best < Integer.MAX_VALUE || now - guessed < GUESS_NANOS || began - quietUntil < 0L) {
            return;
        }
        int most = guessed == 0L ? GUESSES : (int) Math.min(MOST_GUESSES, GUESSES * (now - guessed) / GUESS_NANOS);
        boolean more = map.guesses(at.keySet(), most, node -> steps.left(node) - steps.plain(node) > DOUBTED / 2.0 ? StepMap.NEVER : steps.left(node));
        guessed = now;
        long opened = more ? rebuilds() : 0L;
        if (more) {
            ready.clear();
        }
        long ended = System.nanoTime();
        quietUntil = ended + GUESS_RESTS * (ended - began - opened);
    }

    synchronized void done(Job job) {
        active--;
        narrowing -= job.window == null ? 0 : 1;
        long nanos = StepClock.nanos() - job.began;
        searched += nanos;
        if (job.asks || job.leaves) {
            asking = asking && !job.asks;
            proving--;
            planned += nanos;
            notifyAll();
            return;
        }
        if (job.proves != null) {
            proving--;
            proved += nanos;
            notifyAll();
            return;
        }
        if (job.wild()) {
            straying--;
            strayed += nanos;
            explores();
            notifyAll();
            return;
        }
        if (job.ahead != null) {
            scouting--;
            if (job.ahead.real) {
                worked += nanos;
                steps.worked(worked);
            } else {
                scouted += nanos;
            }
            notifyAll();
            return;
        }
        if (job.first) {
            firsts--;
            touching += nanos;
            notifyAll();
            return;
        }
        worked += nanos;
        steps.worked(worked);
        if (map.isOpen()) {
            explores();
            steps.respread();
        } else if (map.isDoubted() || best == Integer.MAX_VALUE && steps.failed() > DOUBTED && worked - newest > STANDS_NANOS) {
            map.doubts();
            explores();
        }
        if (job.step != null) {
            job.step.ends();
        }
        running -= job.runs ? 1 : 0;
        if (job.relands) {
            relanding--;
            relanded += nanos;
        }
        if (job.fresh) {
            freshening--;
            freshened += nanos;
        }
        if (job.untried) {
            trying--;
            triedNew += nanos;
        }
        if (job.drifts()) {
            soaking--;
            webbed += nanos;
        }
        if (job.drifts() && dry(job.from)) {
            waded += nanos;
            wading--;
        }
        neared();
        notifyAll();
    }

    private void neared() {
        if (nearest < before - NEARER) {
            before = nearest;
            nearedAt = worked + scouted;
        }
        long now = worked + scouted;
        if (standsLong() && now - stoodAt > STOOD_NANOS * hands && scout != null && spreads && scout.leads()) {
            stoodAt = now;
            scout.stands(STOOD_TICKS);
        }
    }

    private boolean standsLong() {
        return best == Integer.MAX_VALUE && worked + scouted - nearedAt > UNASKED_AFTER * hands;
    }

    synchronized void owes(StepMap.Step step) {
        if (at.containsKey(step.from) && there(step.to).stream().allMatch(one -> one.slips)) {
            seen.add(step);
        }
    }

    private Job owed() {
        while (!seen.isEmpty()) {
            StepMap.Step step = seen.poll();
            Job out = null;
            for (StepArrival from : there(step.from)) {
                int level = from.notes().levels.getOrDefault(slot(step), 0);
                if (level < FIRST_PART && offered(from, step, level) && (out == null || from.tick < out.from.tick)) {
                    out = new Job(from, step, level, 0.0);
                }
            }
            if (out != null && there(step.to).stream().allMatch(one -> one.slips) && opens(out.from, step) < StepMap.GONE) {
                return runs(out);
            }
        }
        return null;
    }

    private Job unasked() {
        if (!standsLong() || trying > 0 || triedNew > UNTRIED_SHARE * worked) {
            return null;
        }
        StepArrival front = scout.front();
        Job out = null;
        for (StepMap.Step step : front == null || !at.containsKey(front.node) ? Collections.<StepMap.Step>emptyList() : steps.untried(front.node)) {
            out = untried(out, there(front.node), step, ahead(front, step));
        }
        if (out != null) {
            out.untried = true;
        }
        return out;
    }

    private Job chosen() {
        Job fresh = fresh();
        if (fresh != null) {
            return fresh;
        }
        if (spreads && best == Integer.MAX_VALUE && !asking && (hands == 1 || scouting + proving < room()) && (scout != null || searched > wayAt) && proof.isBehind(scout != null ? scout.plan() : way())) {
            Job asks = new Job();
            asks.asks = true;
            return asks;
        }
        if (spreads && best == Integer.MAX_VALUE && proving * LEAVING < workers && (hands == 1 || scouting + proving < room()) && proof.isLeaving()) {
            Job leaves = new Job();
            leaves.leaves = true;
            return leaves;
        }
        wayAt = Math.max(wayAt, searched + WAY_NANOS);
        Job first = scout == null || !spreads || best < Integer.MAX_VALUE || !scout.leads() || firsts * FIRSTS >= workers || touching * TOUCHING > worked + scouted + TOUCHES * TOUCHING ? null : first();
        if (first != null) {
            return first;
        }
        Job again = !spreads || best < Integer.MAX_VALUE || relanding > 0 || relanded * RELANDS > worked + scouted + RELANDS_AFTER ? null : overdue(job -> job.relands);
        if (again != null) {
            return again;
        }
        Job web = !spreads || scout != null && (best < Integer.MAX_VALUE || !scout.leads()) ? null : wades();
        if (web != null) {
            return web;
        }
        StepMap.Step doubt = scout == null || !spreads || scout.opensNext() || best < Integer.MAX_VALUE || proving * PROVING >= workers || proved * PROVING > worked + scouted - (workers < PROVING ? PROVES_AFTER : 0L) ? null : direct.doubt(scout.plan());
        if (doubt != null) {
            Job proof = new Job();
            proof.proves = doubt;
            return proof;
        }
        StepScout.Ahead known = scout == null || !spreads || best < Integer.MAX_VALUE || !scout.leads() ? null : scout.known();
        if (known != null) {
            return new Job(known);
        }
        Job real = scout == null || !spreads || best < Integer.MAX_VALUE || !scout.leads() ? null : owed();
        real = real != null || scout == null || !spreads || best < Integer.MAX_VALUE || running > 0 || !scout.leads() || !scout.waits() ? real : runs();
        if (real != null) {
            return real;
        }
        Job fan = scout != null || !spreads || searched < FANS_AFTER || best < Integer.MAX_VALUE || proving * PROVING >= workers || proved * PROVING * (worked - newest < FANS_AFTER ? 2L : 1L) > searched ? null : fan();
        if (fan != null) {
            return fan;
        }
        StepScout.Ahead ahead = scout == null || !spreads || best < Integer.MAX_VALUE || !sparesLook() ? null : looksAhead() ? scout.next() : scout.soonest();
        if (ahead != null) {
            return new Job(ahead);
        }
        Job anew = scout == null || !spreads || best < Integer.MAX_VALUE || !scout.leads() ? null : unasked();
        if (anew != null) {
            return anew;
        }
        Job run = scout == null || !spreads || best < Integer.MAX_VALUE || running * 2 >= Math.max(2, workers - scouting) || !scout.leads() ? null : runs();
        if (run != null) {
            return run;
        }
        if ((presses == null || map.isOpen()) && strays()) {
            return new Job();
        }
        boolean narrow = last != null && narrowing * 2 < active + turns++ % 2;
        Job job = narrow ? window() : null;
        job = job == null && !mended ? overdue(due -> true) : job;
        mended = job != null && !narrow;
        job = job == null ? untried() : job;
        job = job == null ? pick() : job;
        job = job == null ? overdue(due -> true) : job;
        return job == null && !narrow ? window() : job;
    }

    private Job strays(Job job) {
        straying++;
        job.began = StepClock.nanos();
        return job;
    }

    private boolean strays() {
        boolean lost = best == Integer.MAX_VALUE && map.isOpen();
        return worked > WILD_AFTER && strayed < (lost ? LOST_SHARE : stuck() ? STUCK_SHARE : WILD_SHARE) * worked && (lost || straying * 2 < Math.max(2, workers));
    }

    private Job fresh() {
        if (!spreads || best < Integer.MAX_VALUE || freshening > 0 || scout != null && !scout.leads() || freshened > FRESH_SHARE * (worked + scouted + proved + planned) + FRESH_NANOS) {
            return null;
        }
        List<StepMap.Step> plan = scout != null ? scout.plan() : way();
        StepMap.Step step = freshOn != null && freshOn.freshed < FRESH_TRIES && !reached(freshOn) ? freshOn : plan.isEmpty() ? null : plan.get(0);
        if (step == null || step.freshed >= FRESH_TRIES || reached(step) || step.freshed == 0 && (!StepFresh.asks(step) || step.spent() == 0L && (scout == null || !scout.missed(step)))) {
            return null;
        }
        int slot = slot(step);
        List<StepArrival> open = standing(step.from);
        if (open.isEmpty() || there(step.from).stream().anyMatch(from -> from.notes().busy.contains(slot))) {
            return null;
        }
        step.freshed++;
        freshOn = step;
        Job out = new Job(open.get(0), step, 0, 0.0);
        out.fresh = true;
        return out;
    }

    private boolean reached(StepMap.Step step) {
        return there(step.to).stream().anyMatch(at -> !at.slips);
    }

    synchronized List<StepArrival> standing(StepLand.Node node) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        for (StepArrival from : there(node)) {
            if (!from.slips && from.player.onGround) {
                out.add(from);
            }
        }
        return out;
    }

    private Job first() {
        double wide = standsLong() ? WIDER_TICKS * (worked + scouted - nearedAt - UNASKED_AFTER * hands) / (STOOD_NANOS * hands) : 0.0;
        double least = ahead(front()) + AROUND + wide;
        Job out = null;
        for (Map.Entry<StepLand.Node, List<StepArrival>> place : at.entrySet()) {
            StepLand.Node node = place.getKey();
            StepArrival from = place.getValue().get(0);
            double left = StepBounces.springs(node) ? StepMap.NEVER : ahead(from);
            boolean stood = standsLong();
            if (left > least && (!stood || scout.front() == null || scout.front().node != node)) {
                continue;
            }
            for (StepMap.Step step : steps.untried(node)) {
                if (out != null && step.springs.isEmpty() && !StepBounces.springs(step.to) && step.ticks + steps.left(step.to) >= out.worth) {
                    continue;
                }
                if (touched.contains(step) || !StepLeaps.asks(step) || !(stood || scout.nears(step) < left)) {
                    continue;
                }
                double worth = ahead(from, step);
                if ((out == null || worth < out.worth) && offered(from, step, 0)) {
                    out = new Job(from, step, 0, worth);
                }
            }
        }
        if (out != null) {
            out.first = true;
        }
        return out;
    }

    private StepMap.Step glide(StepArrival from) {
        StepMap.Step best = null;
        for (StepMap.Step step : from.glides < MOST_GLIDES ? steps.from(from.node) : Collections.<StepMap.Step>emptyList()) {
            if (!hopeless.contains(Arrays.asList(step.from.id, step.to.id)) && steps.left(step.to) < StepMap.NEVER && (best == null || soaks(from, step) < soaks(from, best)) && StepGlide.leaves(from, step.to, worlds(from))) {
                best = step;
            }
        }
        from.glides = best == null ? MOST_GLIDES : from.glides;
        return best;
    }

    synchronized void glidesNoMore(StepMap.Step step) {
        hopeless.add(Arrays.asList(step.from.id, step.to.id));
    }

    private double soaks(StepArrival from, StepMap.Step step) {
        return steps.left(step.to) + GLIDED * from.notes().soaked.getOrDefault(step.to.id, 0);
    }

    private Job wades() {
        long all = worked + scouted + (scout == null ? strayed : 0L);
        long share = webbed < GLIDES_NANOS ? GLIDING : WADING;
        Job glides = scout != null || soaking * share >= workers || webbed * share > all ? null : glides(best < Integer.MAX_VALUE ? map.start : front().node);
        return glides != null || best < Integer.MAX_VALUE ? glides : soaking * WADING >= workers || (webbed + WEB_NANOS) * WADING > all ? null : webs();
    }

    private Job glides(StepLand.Node node) {
        Job out = null;
        for (StepArrival from : there(node)) {
            double worth = from.tick + AGAIN_GLIDES * from.glides;
            if (from.glides >= MOST_GLIDES || out != null && worth >= out.worth || !StepWebs.near(from, worlds(from))) {
                continue;
            }
            StepMap.Step step = glide(from);
            if (step != null) {
                out = new Job(from, null, 0, worth);
                out.glide = step;
            }
        }
        return out;
    }

    private Job webs() {
        if (halfway != null && !halfway.from.drifting) {
            return new Job(halfway.from, null, 0, 0.0);
        }
        StepArrival front = front();
        boolean fresh = front != null && StepWebs.near(front, worlds(front)) && again(front.player) == 0;
        Job out = null;
        for (StepArrival from : fresh ? there(front.node) : arrivals) {
            if (from.drifting || from.drifts >= DRIFTS + renewed || !StepWebs.near(from, worlds(from))) {
                continue;
            }
            double left = drifted.size() % 2 == 0 ? beyondWebs(from) - from.tick : ahead(from);
            double worth = left + WEBS_AWAY * StepWebs.away(from, worlds(from)) + CROWD * from.crowd;
            if (left < StepMap.NEVER && (out == null || worth < out.worth)) {
                worth += AGAIN_WEBS * again(from.player);
                out = out == null || worth < out.worth ? new Job(from, null, 0, worth) : out;
            }
        }
        return out;
    }

    private long again(FastPlayer p) {
        return drifted.stream().filter(one -> Far.of(one.posX - p.posX, one.posZ - p.posZ) < SAME_WEBS && Math.abs(one.posY - p.posY) < SAME_WEBS).count();
    }

    private Job runs() {
        double least = ahead(front()) + AROUND;
        Predicate<Job> near = job -> ahead(job.from) <= least + AROUND && (job.step.landed() || !scout.asks(job.step));
        Job mends = mendedRun ? null : overdue(near);
        mendedRun = mends != null;
        if (mends != null) {
            return runs(mends);
        }
        Job out = null;
        for (List<StepArrival> there : at.values()) {
            StepLand.Node node = there.get(0).node;
            if (StepBounces.springs(node)) {
                out = soonest(out, there, steps.known(node), true, least);
            } else if (ahead(there.get(0)) <= least) {
                out = soonest(out, there, steps.from(node), false, least);
            }
        }
        out = out == null ? overdue(near) : out;
        return out == null ? null : runs(out);
    }

    private Job runs(Job job) {
        job.runs = true;
        job.walks = scout.walks(job.step);
        return job;
    }

    private Job window() {
        StepWindows.Window window = last == null ? null : windows.pick(last);
        return window == null ? null : new Job(window);
    }

    private void renew() {
        renewed++;
        if (best < Integer.MAX_VALUE) {
            steps.forgets();
        }
        for (StepArrival from : arrivals) {
            from.notes().levels.replaceAll((slot, level) -> level >= levels ? StepSearch.QUICK : level);
        }
    }

    private Job soonest(Job best, List<StepArrival> there, List<StepMap.Step> all, boolean springs, double least) {
        Job out = best;
        double[] after = scout.after(all);
        double most = out == null ? Math.nextUp(least + REFUTED) : out.worth;
        for (StepArrival from : there) {
            if (springs && ahead(from) > least) {
                continue;
            }
            for (int i = 0; i < after.length; i++) {
                StepMap.Step step = all.get(i);
                if (step.ticks + after[i] >= most) {
                    continue;
                }
                int level = from.notes().levels.getOrDefault(slot(step), 0);
                boolean owed = !step.landed() && level < FRESH && scout.stuck(from.node);
                if (level >= FIRST_PART || !offered(from, step, level) || (step.landed() ? isThere(from, step) && !scout.stuck(step.to) : !owed && scout.asks(step))) {
                    continue;
                }
                double worth = (springs ? scout.ends(step, from.player.motionY) : step.cost(from.player.motionY) - (owed ? step.doubted() : 0.0) + after[i]) + again(from, step, level) + CROWD * from.crowd;
                if (worth < most && opens(from, step) < StepMap.GONE) {
                    out = new Job(from, step, level, worth);
                    most = worth;
                }
            }
        }
        return out;
    }

    private boolean isThere(StepArrival from, StepMap.Step step) {
        return (StepBounces.springs(from.node) && StepBounces.springs(step.to) ? soonest(from, step) : latest(step.to)) <= from.tick + step.ticks;
    }

    private Job overdue(Predicate<Job> wanted) {
        for (Iterator<Job> all = due.iterator(); all.hasNext(); ) {
            Job job = all.next();
            if (wanted.test(job) && !job.from.notes().busy.contains(slot(job.step))) {
                all.remove();
                int level = job.from.notes().levels.getOrDefault(slot(job.step), 0);
                if (!open(job.step, level)) {
                    continue;
                }
                if (level < FIRST_PART && level >= StepSearch.QUICK) {
                    job.from.notes().levels.put(slot(job.step), 0);
                }
                return job;
            }
        }
        return null;
    }

    private Job fan() {
        Job out = null;
        double least = Double.POSITIVE_INFINITY;
        for (Map.Entry<StepLand.Node, List<StepArrival>> place : at.entrySet()) {
            for (StepMap.Step step : steps.untried(place.getKey())) {
                double worth = step.ticks + steps.left(step.to);
                if (worth >= least || worth >= StepMap.NEVER) {
                    continue;
                }
                for (StepArrival from : place.getValue()) {
                    if (worth + from.tick < least && direct.isOpen(from, step)) {
                        least = worth + from.tick;
                        out = out == null ? new Job() : out;
                        out.proves = step;
                        out.by = from;
                    }
                }
            }
        }
        asked = out == null;
        if (out != null) {
            out.round = direct.fanned(out.by, out.proves);
        }
        return out;
    }

    private Job untried() {
        if (!spreads || best < Integer.MAX_VALUE || triedNew > UNTRIED_SHARE * worked || trying > UNTRIED_SHARE * workers || worked < nothingNew) {
            return null;
        }
        Job out = null;
        for (Map.Entry<StepLand.Node, List<StepArrival>> place : at.entrySet()) {
            StepLand.Node node = place.getKey();
            for (StepMap.Step step : steps.untried(node)) {
                if (out != null && (StepBounces.springs(node) || step.springs.isEmpty() && !StepBounces.springs(step.to)) && step.ticks + steps.left(step.to) >= out.worth) {
                    continue;
                }
                double same = node.bounce > 0.0 || StepBounces.springs(node) ? Double.NEGATIVE_INFINITY : ahead(place.getValue().get(0), step);
                if (out == null || same < out.worth) {
                    out = untried(out, place.getValue(), step, same);
                }
            }
        }
        if (out == null) {
            nothingNew = worked + UNTRIED_AGAIN;
        } else {
            out.untried = true;
        }
        return out;
    }

    private Job untried(Job best, List<StepArrival> there, StepMap.Step step, double same) {
        Job out = best;
        double sure = StepBounces.springs(step.from) ? step.ticks + steps.left(step.to) : Double.NEGATIVE_INFINITY;
        for (StepArrival from : there) {
            if (out != null && sure + UNTRIED_TICKS * from.tick >= out.worth) {
                continue;
            }
            double worth = (same > Double.NEGATIVE_INFINITY ? same : ahead(from, step)) + UNTRIED_TICKS * from.tick;
            if ((out == null || worth < out.worth) && leads(from.node, from.tick) && !(from.node == map.start && from.player.inWeb)
                    && !from.notes().levels.containsKey(slot(step)) && offered(from, step, 0) && opens(from, step) < StepMap.GONE) {
                out = new Job(from, step, 0, worth);
            }
        }
        return out;
    }

    private double ahead(StepArrival from, StepMap.Step step) {
        return Math.max(step.cost(from.player.motionY) + steps.left(step.to), left(from, step));
    }

    private boolean offered(StepArrival from, StepMap.Step step, int level) {
        return !(step.beside && from.notes().levels.getOrDefault(AIM, 0) < StepSearch.QUICK) && from.leadsTo(step) && !(from.slips && step.to.height >= from.node.height) && open(step, level) && !from.notes().busy.contains(slot(step)) && (from.node.bounce <= 0.0 || step.carried(from.player.motionY)) && !yields(from, step);
    }

    boolean yields(StepArrival from, StepMap.Step step) {
        long own = step.landed() ? 1L : step.spent();
        if (StepScout.sure(step) || own == 0L || step.beside || !step.doors.isEmpty()) {
            return false;
        }
        long spent = 0L;
        boolean asks = false;
        for (StepMap.Step other : steps.others(step)) {
            if (other.landed()) {
                return false;
            }
            spent += other.doors.isEmpty() ? other.spent() : other.spent() / CLICKED;
            asks |= from.leadsTo(other) && open(other, from.notes().levels.getOrDefault(slot(other), 0)) && opens(from, other) < StepMap.GONE;
        }
        return asks && spent < own;
    }

    private Job pick() {
        while (!ready.isEmpty()) {
            Job job = ready.poll();
            StepArrival from = job.from;
            if (job.drifts() ? !from.drifting && !(crowded() && dry(from)) : !from.notes().busy.contains(slot(job.step)) && from.notes().levels.getOrDefault(slot(job.step), 0) == job.level) {
                return job;
            }
        }
        if (worked > 2L * fresh) {
            fresh = worked;
            aside.stream().filter(one -> one.tick + steps.sure(one.node) < best && at.get(one.node).stream().noneMatch(known -> known.covers(one))).forEach(this::put);
            aside.clear();
        }
        for (PriorityQueue<Job> most = ranked(); !most.isEmpty(); ) {
            ready.push(most.poll());
        }
        return ready.poll();
    }

    private static PriorityQueue<Job> worstFirst() {
        return new PriorityQueue<Job>(Comparator.comparingDouble((Job job) -> -job.worth));
    }

    private PriorityQueue<Job> ranked() {
        PriorityQueue<Job> out = worstFirst();
        if (worked - looked > OLD) {
            looked = worked;
            bounces = new StepBounces(steps, map.pace);
        }
        double greed = best == Integer.MAX_VALUE ? GREED : 1.0;
        int turn = best == Integer.MAX_VALUE ? ++picks % TURNS : TURNS;
        boolean patient = turn == 0;
        boolean near = turn == 1;
        for (StepArrival from : arrivals) {
            from.sure = (near ? 0 : from.tick) + (StepWebs.near(from, worlds(from)) ? 0.0 : steps.left(from.node) + (patient ? EARLY * from.tick : CROWD * from.crowd + TRIED * from.tried));
        }
        List<StepArrival> order = new ArrayList<StepArrival>(arrivals);
        order.sort(Comparator.comparingDouble(from -> from.sure));
        int most = spreads ? Math.max(1, workers / SAME_SHARE) : Integer.MAX_VALUE;
        Map<StepMap.Alike, PriorityQueue<Job>> jumps = new IdentityHashMap<StepMap.Alike, PriorityQueue<Job>>();
        for (StepArrival from : order) {
            if (from.sure >= least(out)) {
                break;
            }
            if (StepWebs.near(from, worlds(from)) && from.drifts < DRIFTS + renewed && !from.drifting) {
                double ends = beyondWebs(from);
                double worth = from.tick + greed * (ends - from.tick) + AGAIN * from.drifts + CROWD * from.crowd + (dry(from) ? DRY * (1 + from.drifts) + (waded * WADING > worked || crowded() ? WAITS : 0.0) : 0.0);
                if (ends < best) {
                    offers(out, new Job(from, null, 0, worth));
                }
            }
            if (from.tick + steps.sure(from.node) >= best || !leads(from.node, from.tick) || from.node == map.start && from.player.inWeb) {
                continue;
            }
            for (StepMap.Step step : steps.from(from.node)) {
                int slot = slot(step);
                int level = from.notes().levels.getOrDefault(slot, 0);
                if (!offered(from, step, level)) {
                    continue;
                }
                int opens = opens(from, step);
                double there = Math.max(opens, from.tick + caught(from, step) + Math.max(Math.max(step.cost(from.player.motionY, from.notes().expected.getOrDefault(slot, 0)) - (from.runsUp && level <= FRESH || from.crowd == 0 && level < FRESH ? step.paid() : 0.0), step.flies(from.player.motionY)), from.notes().possible.getOrDefault(slot, 0)));
                double ends = Math.max(steps.ends(step, there), from.tick + left(from, step));
                double tries = again(from, step, level) + CROWD * from.crowd + TRIED * from.tried;
                double worth = near ? Math.max(there - from.tick + steps.left(step.to), left(from, step)) + tries
                        : patient ? ends + rounds(level) + EARLY * from.tick + (steps.onward(step) ? 0.0 : ASIDE)
                        : there + greed * (ends - there) + tries + LONG * Math.max(0, step.ticks - SHORT);
                if (Math.max(opens, from.tick + Math.max(step.ticks, from.notes().possible.getOrDefault(slot, 0))) + steps.sure(step.to) < best && opens < StepMap.GONE) {
                    Job job = new Job(from, step, level, worth + SAME_JUMP * Math.max(0, step.alike.busy() + 1 - most));
                    PriorityQueue<Job> same = jumps.computeIfAbsent(step.alike, k -> worstFirst());
                    if (same.size() >= Math.max(1, most - step.alike.busy())) {
                        if (job.worth >= same.peek().worth) {
                            continue;
                        }
                        out.remove(same.poll());
                    }
                    same.add(job);
                    offers(out, job);
                }
            }
        }
        return out;
    }

    private int caught(StepArrival from, StepMap.Step step) {
        return from.player.inWeb ? from.notes().caught.computeIfAbsent(slot(step), k -> StepWebs.leaves(from, step.to, worlds(from))) : 0;
    }

    private double left(StepArrival from, StepMap.Step step) {
        if (StepBounces.springs(from.node)) {
            return Math.max(bounces.way(from.node, from.player.motionY).left, step.springs.size() == 1 ? bounces.left(step, from.player.motionY) : 0.0);
        }
        StepMap.Step first = step.springs.isEmpty() ? step : step(from.node, step.springs.get(0).from);
        if (first == null || !StepBounces.springs(first.to)) {
            return 0.0;
        }
        double after = first.ticks + bounces.way(first.to, first.bounce).left + (first == step ? 0.0 : LATER);
        step.leaves(after - step.ticks);
        return after;
    }

    private double least(PriorityQueue<Job> known) {
        return known.size() < workers ? StepMap.NEVER : known.peek().worth;
    }

    private void offers(PriorityQueue<Job> known, Job job) {
        if (job.worth < least(known)) {
            known.add(job);
            if (known.size() > workers) {
                known.poll();
            }
        }
    }

    private boolean crowded() {
        return wading > 0 && wading * WADING >= workers;
    }

    private boolean dry(StepArrival from) {
        return from.player.onGround && !from.player.inWeb && !worlds(from).wet(from);
    }

    private int opens(StepArrival from, StepMap.Step step) {
        int out = steps.opens(step, from.tick);
        return out == StepMap.GONE && leads(step.to, from.tick + step.atLeast()) ? from.tick + step.atLeast() : out;
    }

    private boolean leads(StepLand.Node node, double tick) {
        return steps.leads(node, tick) || renewed > 0 && best == Integer.MAX_VALUE && steps.left(node) < StepMap.NEVER;
    }

    private double again(StepArrival from, StepMap.Step step, int level) {
        return level >= FIRST_PART && step.bounce > 0.0 ? rounds(level - 1) : rounds(level) + (level >= StepSearch.QUICK && level < FIRST_PART ? LATER : 0.0);
    }

    private static double rounds(int level) {
        if (level < StepSearch.QUICK) {
            return ROUND * level;
        }
        return AGAIN * (level >= FIRST_PART - 1 ? level - FIRST_PART + 1 : level - StepSearch.QUICK);
    }

    private boolean open(StepMap.Step step, int level) {
        if (step.never()) {
            return false;
        }
        int parts = step.to.stands() || step.to.dips() ? StepGoals.MOST_PARTS + (step.bounce > 0.0 ? 1 : 0) : step.to.swims() ? step.to.sides.length : 1;
        return level < levels || level >= FIRST_PART && level < FIRST_PART + parts;
    }

    private double beyondWebs(StepArrival from) {
        double out = StepMap.UNKNOWN;
        FastPlayer p = from.player;
        if (from.around == null) {
            from.around = map.nodes.stream().filter(node -> node != from.node && Far.of(node.x - p.posX, node.z - p.posZ) < DRIFT_SIDE
                    && node.height < p.posY + DRIFT_ABOVE && node.height > p.posY - DRIFT_BELOW).collect(Collectors.toList());
        }
        for (StepLand.Node node : from.around) {
            if (steps.left(node) < StepMap.NEVER) {
                double there = from.tick + DRIFT_TICKS + Far.of(node.x - p.posX, node.z - p.posZ) / DRIFT_SPEED;
                out = Math.min(out, StepBounces.springs(node) ? there + bounces.way(node, node.bounce).left : steps.ends(node, there));
            }
        }
        for (StepMap.Step step : steps.from(from.node)) {
            if (step.swims || !step.to.stands()) {
                out = Math.min(out, steps.ends(step, from.tick + step.cost()));
            }
        }
        return out;
    }

    synchronized double leastBounce(StepMap.Step step) {
        if (step.to.aim || !step.to.slime) {
            return Double.NEGATIVE_INFINITY;
        }
        double least = Math.max(LEAST_BOUNCE, BOUNCES * step.bounce);
        if (StepBounces.springs(step.from)) {
            return least;
        }
        return scout != null && scout.leads() ? scout.least(step.to, least, step.bounce) : bounces.least(step.to, least, step.bounce);
    }

    boolean ends(StepMap.Step step) {
        return step.to.aim && !step.beside;
    }

    int slot(StepMap.Step step) {
        return !step.doors.isEmpty() ? StepPresses.SLOT - step.to.id : step.beside ? BESIDE : ends(step) ? AIM : step.to.id;
    }

    synchronized int soonest(StepArrival from, StepMap.Step step) {
        int out = Integer.MAX_VALUE;
        double springs = springs(from, step);
        for (StepArrival there : ends(step) ? Collections.<StepArrival>emptyList() : at.getOrDefault(step.to, Collections.<StepArrival>emptyList())) {
            if ((step.bounce <= 0.0 || there.player.motionY >= step.bounce - StepMap.STRONGER) && !bouncedTwice(there) && !(Math.abs(there.player.motionY - springs) > ALIKE)) {
                out = Math.min(out, there.tick);
            }
        }
        return out;
    }

    private double springs(StepArrival from, StepMap.Step step) {
        boolean once = StepBounces.springs(from.node) && StepBounces.springs(step.to) && StepGoals.reaches(step, from.player.motionY, map.pace);
        return once ? StepBounces.strength(from.player.motionY, step.to.height - step.from.height) : Double.NaN;
    }

    private boolean bouncedTwice(StepArrival there) {
        StepMap.Step step = there.before == null || !there.before.node.slime ? null : step(there.before.node, there.node);
        return step != null && StepGoals.bouncesTwice(step, there.before.player.motionY, there.tick - there.before.tick);
    }

    long worked() {
        return worked + scouted;
    }

    StepArrival front() {
        StepArrival out = front(false);
        return out == null ? front(true) : out;
    }

    synchronized boolean opensNext() {
        return scout != null && scout.opensNext();
    }

    synchronized boolean checks() {
        return scout != null && !scout.opensNext() && checked * CHECKING <= worked + scouted;
    }

    synchronized void checked(long nanos) {
        checked += nanos;
    }

    private StepArrival front(boolean slips) {
        StepArrival out = null;
        double least = Double.POSITIVE_INFINITY;
        for (List<StepArrival> all : at.values()) {
            List<StepArrival> there = slips ? all : held(all);
            if (there.isEmpty()) {
                continue;
            }
            boolean springs = StepBounces.springs(there.get(0).node);
            for (StepArrival from : springs ? there : there.subList(0, 1)) {
                double left = ahead(from);
                if (out == null || left < least) {
                    out = from;
                    least = left;
                }
            }
        }
        return out;
    }

    private static List<StepArrival> held(List<StepArrival> there) {
        if (there.stream().noneMatch(at -> at.slips)) {
            return there;
        }
        return there.stream().filter(at -> !at.slips).collect(Collectors.toList());
    }

    private double ahead(StepArrival from) {
        return scout == null ? steps.left(from.node) : scout.left(from);
    }

    synchronized boolean lands(StepArrival from, StepMap.Step step) {
        return there(step.to).stream().anyMatch(at -> at.before == from);
    }

    List<StepArrival> there(StepLand.Node node) {
        return at.getOrDefault(node, Collections.<StepArrival>emptyList());
    }

    StepLand.Node after(StepLand.Node node, int tick) {
        StepMap steps = this.steps;
        StepLand.Node out = null;
        double least = StepMap.NEVER;
        for (StepMap.Step step : (node.stands() || node.boosts() || node.dips()) && !node.aim ? from(steps, node) : Collections.<StepMap.Step>emptyList()) {
            double ends = steps.ends(step, tick + step.cost());
            if (ends < least) {
                least = ends;
                out = step.to;
            }
        }
        return out;
    }

    private List<StepMap.Step> from(StepMap steps, StepLand.Node node) {
        if (steps.knows(node)) {
            return steps.known(node);
        }
        synchronized (this) {
            return steps.from(node);
        }
    }

    synchronized List<FastPlayer> landed(StepArrival via, StepMap.Step step) {
        return landings(via, step).stream().map(known -> known.player).collect(Collectors.toList());
    }

    synchronized List<StepArrival> landings(StepArrival via, StepMap.Step step) {
        return at.getOrDefault(step.to, Collections.<StepArrival>emptyList()).stream().filter(known -> known.before == via).collect(Collectors.toList());
    }

    synchronized StepMap.Step step(StepLand.Node from, StepLand.Node to) {
        for (StepMap.Step step : steps.from(from)) {
            if (step.to == to) {
                return step;
            }
        }
        return null;
    }

    synchronized List<StepMap.Step> way() {
        if (scout != null) {
            scout.replans();
            return new ArrayList<StepMap.Step>(scout.plan());
        }
        List<StepMap.Step> out = new ArrayList<StepMap.Step>();
        StepLand.Node node = at.isEmpty() ? null : Collections.min(at.keySet(), Comparator.comparingDouble(steps::left));
        while (node != null && !node.aim && out.size() < WAY_STEPS && steps.left(node) < StepMap.NEVER) {
            List<StepMap.Step> next = leading(node);
            if (next.isEmpty()) {
                break;
            }
            out.add(next.get(0));
            node = next.get(0).to;
        }
        return out;
    }

    synchronized List<StepMap.Step> leading(StepArrival from) {
        List<StepMap.Step> out = new ArrayList<StepMap.Step>();
        for (StepMap.Step step : from.node.aim ? Collections.<StepMap.Step>emptyList() : steps.from(from.node)) {
            if (opens(from, step) < StepMap.GONE) {
                out.add(step);
            }
        }
        out.sort(Once.by(step -> steps.ends(step, from.tick + step.cost())));
        return out;
    }

    boolean rises(StepLand.Node pool) {
        if (!pool.dips() && !pool.swims()) {
            return false;
        }
        List<StepMap.Step> onward = leading(pool);
        return !onward.isEmpty() && onward.get(0).to.height >= pool.height;
    }

    synchronized List<StepMap.Step> leading(StepLand.Node pool) {
        List<StepMap.Step> out = new ArrayList<StepMap.Step>(steps.from(pool));
        out.sort(Once.by(step -> step.cost() + steps.left(step.to)));
        return out;
    }

    synchronized void wantsParts(StepArrival from, StepMap.Step step) {
        if (soonest(from, step) == Integer.MAX_VALUE) {
            wantsParts(from, step, false);
        }
    }

    synchronized void needsParts(StepArrival from, StepMap.Step step) {
        wantsParts(from, step, true);
    }

    synchronized void relands(StepArrival from, StepMap.Step step) {
        wantsParts(from, step, true);
        due.stream().filter(job -> job.from == from.askedFrom && job.step == from.asked).forEach(job -> job.relands = true);
    }

    private void wantsParts(StepArrival from, StepMap.Step step, boolean needed) {
        if (from.asked == null && from.node.bounce > 0.0 && from.before != null) {
            StepMap.Step into = step(from.before.node, from.node);
            if (into != null) {
                from.asks(from.before, into);
            }
        }
        if (from.asked == null) {
            return;
        }
        Job job = new Job(from.askedFrom, from.asked);
        int slot = slot(job.step);
        int level = job.from.notes().levels.getOrDefault(slot, 0);
        boolean other = from.node.bounce > 0.0 && misses(job.from, from, step, needed);
        level = level < FIRST_PART ? FIRST_PART : other ? Math.min(level, FIRST_PART + 1) : level;
        if (!job.from.notes().busy.contains(slot)) {
            job.from.notes().levels.put(slot, level);
        }
        level = job.from.notes().levels.getOrDefault(slot, 0);
        if (level >= FIRST_PART && open(job.step, level) && due.stream().noneMatch(known -> known.from == job.from && known.step == job.step)) {
            due.add(job);
        }
    }

    private boolean misses(StepArrival via, StepArrival from, StepMap.Step step, boolean needed) {
        boolean reaches = StepGoals.reaches(step, from.player.motionY, map.pace);
        double left = from.node.slime ? bounces.left(step, from.player.motionY) : steps.left(step.to);
        StepArrival.Missed known = via.notes().missed.get(step.from);
        boolean nearer = known == null || reaches && !known.reaches || reaches == known.reaches && left < known.left;
        if (!nearer && !(needed && reaches) || !via.notes().wanted.add(step)) {
            return false;
        }
        via.notes().missed.put(step.from, new StepArrival.Missed(step, reaches, left));
        return true;
    }

    synchronized void triesAgain(StepArrival landing) {
        StepMap.Step missed = landing.before.missed(landing.node);
        if (landing.node.bounce > 0.0 && missed != null && at.getOrDefault(landing.node, Collections.<StepArrival>emptyList()).contains(landing)) {
            newest = worked;
            landing.notes().levels.putIfAbsent(slot(missed), StepSearch.QUICK - 1);
            due.add(new Job(landing, missed));
        }
    }

    synchronized boolean tried(StepArrival from, StepMap.Step step) {
        return from.notes().levels.getOrDefault(slot(step), 0) >= StepSearch.QUICK;
    }

    synchronized void goesOn(StepArrival landing) {
        StepMap.Step next = StepBounces.springs(landing.node) ? bounces.way(landing.node, landing.player.motionY).next : null;
        if (next != null && (landing.further || landing.before.further || landing.before.goesOn) && at.getOrDefault(landing.node, Collections.<StepArrival>emptyList()).contains(landing)) {
            landing.goesOn = true;
            newest = worked;
            due.add(new Job(landing, next));
        }
    }

    synchronized void owes(StepArrival from, StepMap.Step step) {
        owed.add(new Owed(new Job(from, step)));
    }

    int latest(StepLand.Node node) {
        return steps.latest(node);
    }

    synchronized void walked(Job job) {
        job.from.notes().busy.remove(slot(job.step));
        notifyAll();
    }

    synchronized StepWebs.Search halfway(StepArrival from) {
        StepWebs.Search out = halfway != null && halfway.from == from ? halfway : null;
        halfway = out == null ? halfway : null;
        return out;
    }

    synchronized void halfway(StepWebs.Search search) {
        if (halfway != null) {
            halfway.from.drifts++;
        }
        halfway = search;
    }

    synchronized void drifted(StepArrival from) {
        from.drifts += halfway != null && halfway.from == from ? 0 : 1;
        from.drifting = false;
        notifyAll();
    }

    boolean plays(StepArrival from, int[] keys, float[] yaws) {
        FastPlayer p = worlds(from).plays(from, keys, yaws);
        StepLand.Node node = ground.under(p, worlds(from).at(from.tick + keys.length - 1));
        StepArrival next = node == null ? null : new StepArrival(from, node, p, keys, yaws);
        return next != null && (node != from.node || node.stands() && (!from.near(p) || worlds(from).wet(from) && !worlds(next).wet(next))) && takes(next);
    }

    synchronized void offers(StepArrival next) {
        for (StepArrival known : at.getOrDefault(next.node, Collections.<StepArrival>emptyList())) {
            if (!known.slips && known.tick <= next.tick && (!StepBounces.springs(next.node) || known.player.motionY > next.player.motionY - StepMap.STRONGER)) {
                return;
            }
        }
        takes(next);
    }

    boolean takes(StepArrival next) {
        if (!turns(next)) {
            return false;
        }
        next.slips = !worlds(next).holds(next.node, next.player, next.tick);
        StepArrival held = next.slips && there(next.node).stream().allMatch(at -> at.slips) ? held(next) : null;
        if (held != null && takes(held)) {
            return true;
        }
        boolean ends = next.node.aim && (next.clicks.isEmpty() ? worlds(next.before).lands(next.before, next.keys, next.yaws, task.goal) != null : StepWorlds.on(next.player, task.goal));
        strikes(next);
        return (ends || wants(next)) && takes(next, ends);
    }

    StepArrival held(StepArrival next) {
        boolean asks = next.before != null && next.keys.length > 0 && next.clicks.isEmpty() && next.node.hangs() && held.merge(next.node.id, 1, Integer::sum) <= MOST_HELD;
        return asks ? new StepHeld(worlds(next.before), next).held(HELD_NANOS) : null;
    }

    private void strikes(StepArrival next) {
        if (next.guessed || next.before == null || !StepBounces.springs(next.node)) {
            return;
        }
        for (StepMap.Step step : steps.known(next.before.node)) {
            if (step.to == next.node && !step.beside) {
                step.strikes(next);
            }
        }
    }

    private boolean turns(StepArrival next) {
        if (next.guessed || next.before == null || next.laid) {
            return true;
        }
        synchronized (next) {
            next.laid = next.laid || turns(next.before) && lays(next);
            return next.laid;
        }
    }

    private boolean lays(StepArrival next) {
        float[] turned = FacingTurn.played(next.before.player.yaw, next.yaws);
        if (!next.before.moved && Arrays.equals(turned, next.yaws)) {
            return true;
        }
        FastPlayer p = worlds(next.before).clicked(next.before.tick, next.keys.length, next.clicks).plays(next.before, next.keys, turned);
        if (!next.same(p)) {
            return false;
        }
        System.arraycopy(turned, 0, next.yaws, 0, turned.length);
        next.moved = !next.exact(p);
        next.player.copyFrom(p);
        return true;
    }

    private boolean wants(StepArrival next) {
        return leads(next.node, next.tick) && next.tick + steps.sure(next.node) < best;
    }

    private synchronized boolean takes(StepArrival next, boolean ends) {
        if (ends || !wants(next)) {
            return ends && finishes(next);
        }
        List<StepArrival> there = at.getOrDefault(next.node, Collections.<StepArrival>emptyList());
        for (StepArrival known : there) {
            if (known.slips && !next.slips) {
                continue;
            }
            if (known.covers(next)) {
                return false;
            }
            if (!known.isDead() && !next.further && next.toward == null && known.toward == null && next.tick > known.tick + LATEST && known.near(next.player) && worlds(known).wet(known) == worlds(next).wet(next) && (StepBounces.springs(next.node) ? !bouncesFurther(next, known) : next.player.motionY < known.player.motionY + StepMap.STRONGER) && pace(next) < pace(known) + FASTER) {
                aside.add(next);
                return false;
            }
        }
        put(next);
        if (!next.slips) {
            learns(next);
        }
        notifyAll();
        return true;
    }

    boolean bouncesFurther(StepArrival next, StepArrival known) {
        return Math.abs(next.player.motionY - known.player.motionY) > ALIKE && (springsOn(next) < springsOn(known) || passesFailed(next, known) || reachesMore(next, known));
    }

    private double springsOn(StepArrival from) {
        double left = bounces.way(from.node, from.player.motionY).left;
        return scout != null && scout.leads() ? Math.max(left, scout.left(from.node, from.player.motionY)) : left;
    }

    private boolean reachesMore(StepArrival next, StepArrival known) {
        double strong = next.player.motionY;
        double weak = known.player.motionY;
        return strong > weak + StepMap.STRONGER && steps.known(next.node).stream().anyMatch(step -> step.carried(strong) && !step.carried(weak) && steps.left(step.to) < StepMap.NEVER);
    }

    private boolean passesFailed(StepArrival next, StepArrival known) {
        return steps.known(next.node).stream().anyMatch(step -> known.player.motionY < step.unfailed() && next.player.motionY >= step.unfailed());
    }

    private void learns(StepArrival next) {
        for (StepMap.Step step : next.before == null ? Collections.<StepMap.Step>emptyList() : steps.from(next.before.node)) {
            if (step.to == next.node && !step.beside && (step.bounce <= 0.0 || next.player.motionY >= step.bounce - StepMap.STRONGER)) {
                step.lands(next.tick - next.before.tick);
            }
        }
    }

    private static double pace(StepArrival at) {
        return Math.hypot(at.player.motionX, at.player.motionZ);
    }

    synchronized void deepens() {
        deepened = true;
        arrivals.forEach(this::deepens);
    }

    private void deepens(StepArrival next) {
        for (StepMap.Step step : deepened ? steps.from(next.node) : Collections.<StepMap.Step>emptyList()) {
            if (step.deep() > 0) {
                next.notes().levels.putIfAbsent(slot(step), step.deep());
            }
        }
    }

    private void put(StepArrival next) {
        List<StepArrival> there = at.computeIfAbsent(next.node, k -> new ArrayList<StepArrival>());
        for (StepArrival known : there) {
            if (known.toward == null && next.toward == null && known.near(next.player)) {
                boolean weaker = StepBounces.springs(next.node) && bouncesFurther(next, known);
                (weaker || known.tick > next.tick ? known : next).crowd += !spreads || known.alike(next.player) ? 1.0 : OTHERS;
            }
        }
        fresh = there.isEmpty() ? worked : fresh;
        nearest = there.isEmpty() ? Math.min(nearest, steps.plain(next.node)) : nearest;
        newest = there.isEmpty() || bouncesAnew(there, next) ? worked : newest;
        if (there.isEmpty() && scout != null && !next.slips) {
            steps.from(next.node).stream().filter(step -> step.look != null && !step.look.lands.isEmpty()).forEach(this::owes);
        }
        if (next.node.dips() && there.stream().noneMatch(known -> known.alike(next.player) && Math.abs(known.player.posY - next.player.posY) < SOAKS)) {
            soaked.add(next);
        }
        there.add(next);
        arrivals.add(next);
        deepens(next);
        map.sees(next.node);
        if (next.before != null && StepLand.guessed(next.before.node, next.node)) {
            quirks.put(next.node, next.before.node);
        }
        if (hears != null) {
            hears.hears(next);
        }
        wild.starts(next);
        for (Iterator<Owed> all = owed.iterator(); all.hasNext(); ) {
            Owed one = all.next();
            if (one.sooner(next)) {
                due.add(one.job);
                all.remove();
            }
        }
    }

    boolean leadsOn(StepLand.Node node, double vy) {
        return !StepBounces.springs(node) || steps.left(node) >= StepMap.NEVER || bouncesOn(node, vy);
    }

    private synchronized boolean bouncesOn(StepLand.Node node, double vy) {
        return bounces.way(node, vy).next != null;
    }

    private boolean bouncesAnew(List<StepArrival> there, StepArrival next) {
        return StepBounces.springs(next.node) && there.stream().noneMatch(known -> Math.abs(known.player.motionY - next.player.motionY) < StepMap.STRONGER) && bounces.way(next.node, next.player.motionY).next != null;
    }

    synchronized void tells(StepDarts darts) {
        darts.hears(arrivals);
        hears = darts;
    }

    synchronized List<StepArrival> arrivals() {
        return new ArrayList<StepArrival>(arrivals);
    }

    synchronized double nearest() {
        return nearest;
    }

    synchronized int places() {
        return at.size();
    }

    synchronized StepArrival last() {
        return last;
    }

    synchronized boolean ends(StepArrival from, int[] keys, float[] yaws) {
        StepArrival last = new StepArrival(from, map.aims.get(0), worlds(from).plays(from, keys, yaws), keys, yaws);
        return turns(last) && finishes(last);
    }

    synchronized void joins(List<StepArrival> all) {
        all.removeIf(next -> best < Integer.MAX_VALUE || steps.left(next.node) < StepMap.NEVER && !map.beyond(next.node) || next.before.node.hops.containsKey(next.node));
        if (all.isEmpty()) {
            return;
        }
        all.forEach(next -> connects(next.before.node, next.node, next.keys.length));
        rebuilds();
        ready.clear();
        for (StepArrival known : arrivals) {
            known.notes().levels.remove(AIM);
            known.notes().levels.remove(BESIDE);
        }
    }

    private void quirks(StepLand.Node from, StepLand.Node to, int ticks) {
        connects(from, to, ticks);
        rebuilds();
    }

    private void connects(StepLand.Node from, StepLand.Node to, int ticks) {
        if (map.overlooked(from, to, ticks)) {
            quirks.put(to, from);
        }
        map.joins(from, to, ticks);
    }

    private long rebuilds() {
        long began = System.nanoTime();
        map.joined(task::over);
        long opened = System.nanoTime() - began;
        steps = new StepMap(map, task.goal.region(), steps);
        bounces = new StepBounces(steps, map.pace);
        ground = new StepGround(map, false);
        if (scout != null) {
            scout.takesOver(scout);
        }
        return opened;
    }

    synchronized void shows(StepSight sight) {
        for (Map.Entry<StepLand.Node, List<StepArrival>> there : at.entrySet()) {
            StepArrival first = Collections.min(there.getValue(), Comparator.comparingLong(StepBoard::weakness).thenComparingInt(known -> known.tick));
            sight.reaches(first, left(first), first.before != null && quirks.get(first.node) == first.before.node);
            for (StepMap.Step step : steps.known(first.node)) {
                if (!at.containsKey(step.to)) {
                    sight.misses(first, step, steps.left(step.to));
                }
            }
        }
        for (StepArrival from : arrivals) {
            for (StepMap.Step step : from.notes().busy.isEmpty() ? Collections.<StepMap.Step>emptyList() : steps.known(from.node)) {
                if (from.notes().busy.contains(slot(step))) {
                    sight.tries(from, step);
                }
            }
        }
    }

    private static long weakness(StepArrival at) {
        return at.node.slime ? -Math.round(at.player.motionY / StepMap.STRONGER) : 0L;
    }

    double left(StepArrival at) {
        if (!at.node.slime || at.node.aim) {
            return steps.left(at.node);
        }
        return steps.known(at.node).stream().filter(step -> step.carried(at.player.motionY)).mapToDouble(step -> step.cost(at.player.motionY) + steps.left(step.to)).min().orElse(StepMap.NEVER);
    }

    private boolean finishes(StepArrival last) {
        if (last.tick >= best || !(presses == null ? found.take(last.allKeys(), last.allYaws()) : presses.takes(last))) {
            return false;
        }
        ends(last);
        return true;
    }

    synchronized boolean closes(StepArrival last) {
        return finishes(last);
    }

    private void ends(StepArrival last) {
        best = last.tick;
        gained = strayed;
        renewed = 0;
        fresh = worked;
        ready.clear();
        this.last = last;
        wild.ends(last);
    }

    synchronized void seeds(StepArrival next, boolean ends) {
        StepMap.Step step = steps.into(next.before.node, next.node, !ends);
        if (step != null) {
            step.lands(next.keys.length);
        }
        if (ends) {
            ends(next);
        } else {
            put(next);
        }
        steps.respread();
    }
}
