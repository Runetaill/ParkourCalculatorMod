package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

final class StepScout {

    private static final double FAR = 100.0;
    private static final double FAR_WITH_DOORS = 40.0;
    private static final double[] SECONDS = {0.3, 0.5, 0.8, 0.8, 2.5};
    private static final int ASKS = 3;
    private static final int MOST_LOST = 12;
    private static final int DISTRUSTS = 3;
    private static final double SISTER = 0.6;
    private static final double[] DOUBTS = {100.0, 1000.0, 10000.0};
    static final double LOST = 30000.0;
    private static final int NEAR = 40;
    private static final int SOON = 10;
    private static final int NEXT = 3;
    private static final double DOUBTFUL = 1000.0;
    private static final int LEVELS = 9;
    private static final int DETOURS = 2;
    private static final double SAME_BOUNCE = 1.0e5;
    private static final int TIGHTENED = 2;
    private static final double SURELY_SPENT = 3.0e9;
    private static final int FAR_TICKS = 20;
    private static final int CREW = 2;
    private static final int RISK_TICKS = 4;
    private static final double[] RISKS = {0.5, 3.0, 5.0, 8.0, 14.0, 36.0, 100.0};
    private static final double ONTO_SLIME = 8.0;
    private static final int WALKS = 3;
    private static final int MOST_STEPS = 600;
    private static final int GUESSES = 1;
    private static final int STANDING = 1;
    private static final int STRONGER = 2;
    private static final int REAL = 3;
    static final double SPRINGS = 0.6;
    static final double STRONG = 0.85;
    private static final double TALL = 1.8F;
    private static final double RESTS = -0.0784000015258789;
    private static final double SHARE = 0.02;
    private static final double PLANNING = 0.1;
    static final double OFF = 1.0;
    private static final double CLOSE = 0.4;
    private static final double CLOSER = 0.3;
    private static final double VAIN = 50.0;
    private static final double CIRCLES = 1000.0;
    private static final int MOST_CIRCLES = 4;
    private static final double RUSHED = 200.0;
    static final long LEAP_NANOS = 15_000_000L;
    static final long PAIR_NANOS = 50_000_000L;
    static final long SECOND_NANOS = 100_000_000L;
    static final int LEAP_LEVELS = 3;
    private static final long RUN_NANOS = 400_000_000L;
    private static final long SURE_RUN_NANOS = 3_000_000_000L;
    private static final long FALL_NANOS = 1_300_000_000L;
    private static final double SLOW_START = 0.1;
    private static final int RUNS = 2;
    private static final int MOST_OTHERS = 6;
    private static final long EVEN_PARTS = 2L;
    private static final long STRONG_PARTS = 8L;
    private static final int SPRUNG = 2;
    private static final double DETOUR = 20.0;
    private static final double WEAKER = 0.03;
    private static final long BACK_NANOS = 300_000_000L;
    private static final long CLIMBS_NANOS = 1_500_000_000L;
    private static final int MOST_REAL = 3;
    private static final int SPOTS = 6;
    private static final int SPOTS_EACH = 2;
    private static final long PRESS_NANOS = 250_000_000L;
    private static final int SPOT_TRIES = 3;
    private static final long SPOT_NANOS = 300_000_000L;
    private static final double RUNG_DOWN = 1.1;
    private static final double RUNG_ASIDE = 0.3;
    private static final long ELSEWHERE_NANOS = 100_000_000L;
    private static final int MOST_ELSEWHERE = 12;
    private static final double SAME_SPOT = 0.1;
    static final int PAIR = 2;

    static final class Look {
        private static final int ASKED = 2;
        List<StepArrival> lands = new ArrayList<StepArrival>();
        int level;
        private int tries;
        private double speed;
        boolean busy;
        private int still = -1;
        private StepArrival trusted;
        private boolean rushed;
        private int won;
        private int more;
        private int lost;
        private int weaker;
        private double doubted;
        private double circles;
        private long spent;
        private Map<StepArrival, Integer> asked = Collections.emptyMap();
        private StepMap.Step nearer;
        private List<Integer> vain;
        private volatile double closest = OFF;

        int asks(StepArrival from) {
            if (asked.isEmpty()) {
                asked = new IdentityHashMap<StepArrival, Integer>(ASKED);
            }
            return asked.merge(from, 1, Integer::sum);
        }

        private double strongest() {
            return lands.stream().mapToDouble(landing -> landing.player.motionY).max().orElse(Double.NEGATIVE_INFINITY);
        }

        private int least() {
            return lands.stream().mapToInt(landing -> landing.keys.length).min().getAsInt();
        }
    }

    private static final class Leaving {
        private final StepMap.Step step;
        private final StepMap.Step onward;
        private final double ends;

        private Leaving(StepMap.Step step, StepMap.Step onward, double ends) {
            this.step = step;
            this.onward = onward;
            this.ends = ends;
        }
    }

    static final class Ahead {
        final StepMap.Step step;
        private final StepArrival from;
        private final Look look;
        private final int level;
        private final boolean more;
        private StepArrival landed;
        private StepArrival running;
        private boolean brief;
        boolean real;

        Ahead(StepMap.Step step, StepArrival from, Look look, int level, boolean more) {
            this.step = step;
            this.from = from;
            this.look = look;
            this.level = level;
            this.more = more;
        }
    }

    private final StepBoard board;
    private final StepProbe checks;
    private final Random turns = new Random(1L);
    private List<StepMap.Step> looked = new ArrayList<StepMap.Step>();
    private List<StepMap.Step> plan = new ArrayList<StepMap.Step>();
    private final Map<StepMap.Step, Double> bounces = new IdentityHashMap<StepMap.Step, Double>();
    private StepSpread.Reach reach;
    private final Map<StepMap.Step, Double> detours = new HashMap<StepMap.Step, Double>();
    private Map<StepMap.Step, Double> around = new HashMap<StepMap.Step, Double>();
    private final Map<List<Object>, List<Leaving>> leavings = new HashMap<List<Object>, List<Leaving>>();
    private StepBounces chains;
    private StepArrival front;
    private long plannedAt;
    private long plannedTook;
    private StepLand.Node stuck;
    private final Map<StepLand.Node, Double> stood = new HashMap<StepLand.Node, Double>();
    private final Map<Long, Double> sisters = new HashMap<Long, Double>();
    private final Map<Long, Double> sistersFrom = new HashMap<Long, Double>();
    private final Map<List<Object>, Integer> runs = new ConcurrentHashMap<List<Object>, Integer>();
    private final Map<List<Object>, List<Integer>> vain = new HashMap<List<Object>, List<Integer>>();
    private boolean idle;
    private boolean changed = true;
    private StepSides sides;
    private boolean strays;

    StepScout(StepBoard board) {
        this.board = board;
        this.checks = new StepProbe(board);
    }

    List<StepMap.Step> plan() {
        return plan;
    }

    boolean lost() {
        return leads() && (left(front.node, front.player.motionY) >= LOST || board.map.scope.tight() && plan.stream().anyMatch(StepScout::doubtful));
    }

    private static boolean doubtful(StepMap.Step step) {
        Look look = step.look;
        return look != null && look.lands.isEmpty() && !step.landed() && look.level > 0 && doubts(look, look.level - 1) >= DOUBTFUL;
    }

    double risk(StepMap.Step step) {
        return risks(step);
    }

    double bouncing(StepMap.Step step) {
        return bounces.getOrDefault(step, 0.0);
    }

    void learns() {
        changed = true;
        idle = false;
    }

    void replans() {
        if (changed) {
            plansAgain();
        }
    }

    boolean leads() {
        return reach != null;
    }

    void takesOver(StepScout old) {
        vain.putAll(old.vain);
        Map<List<Object>, StepLand.Node> places = new HashMap<List<Object>, StepLand.Node>();
        board.map.nodes.forEach(node -> places.put(place(node), node));
        List<StepMap.Step> known = old.looked;
        looked = new ArrayList<StepMap.Step>();
        for (StepMap.Step was : known) {
            Look look = was.look;
            StepLand.Node from = places.get(place(was.from));
            StepLand.Node to = places.get(place(was.to));
            StepMap.Step now = from == null || to == null || was.beside ? null : board.steps.known(from).stream().filter(step -> step.to == to && !step.beside && step.doors.equals(was.doors)).findFirst().orElse(null);
            if (now == null) {
                continue;
            }
            now.weighed = was.weighed;
            look.nearer = nearer(now);
            look.asked = Collections.emptyMap();
            now.look = look;
            looked.add(now);
            boolean trusts = onlyTrusts(look);
            look.lands.replaceAll(landing -> lands(landing, from, to));
            if (trusts) {
                look.trusted = look.lands.get(0);
            }
            if (!look.lands.isEmpty()) {
                now.lands(look.least());
                springs(now, look);
            } else if (look.level > 0) {
                now.doubts(doubts(look, look.level - 1), look.speed);
            }
        }
        changed = true;
        idle = false;
        reach = null;
        sides = null;
        board.steps.respread();
    }

    private static StepArrival lands(StepArrival landing, StepLand.Node from, StepLand.Node to) {
        StepArrival out = new StepArrival(StepArrival.guess(from, landing.before.player, landing.before.tick), to, landing.player, landing.keys, landing.yaws);
        out.worlds = landing.worlds;
        return out;
    }

    private static List<Object> place(StepLand.Node node) {
        return Arrays.<Object>asList(node.kind, node.height, node.x, node.z);
    }

    private void plansInTime() {
        long since = System.nanoTime() - plannedAt;
        if (reach == null || (idle || changed) && since > plannedTook / (idle ? SHARE : PLANNING)) {
            plansAgain();
        }
    }

    Ahead next() {
        plansInTime();
        if (idle) {
            return null;
        }
        Ahead first = first();
        if (first == null && changed) {
            plansAgain();
            first = first();
        }
        Ahead out = first == null ? more() : first;
        idle = out == null;
        return out;
    }

    private void plansAgain() {
        long now = System.nanoTime();
        try (RouteTimes.Span span = RouteTimes.span("plans the way on the map")) {
            plans();
        }
        plannedAt = System.nanoTime();
        plannedTook = plannedAt - now;
        changed = false;
        idle = false;
    }

    private Ahead first() {
        Ahead real = plan.isEmpty() ? null : real(plan.get(0));
        if (real != null) {
            return real;
        }
        for (int turn = 0; turn < LEVELS + later(plan.size() - 1); turn++) {
            Ahead out = first(turn);
            if (out != null) {
                return out;
            }
        }
        return null;
    }

    private int later(int i) {
        if (plan.size() <= NEAR) {
            return 0;
        }
        return i < NEXT ? 0 : i < SOON ? 1 : 2 + i / NEAR;
    }

    private Ahead first(int turn) {
        Look before = null;
        double tick = front.tick;
        for (int i = 0; i < plan.size() && later(i) <= turn; i++) {
            StepMap.Step step = plan.get(i);
            if (step.never()) {
                return null;
            }
            Look look = look(step);
            Ahead out = look.level == turn - later(i) ? first(step, before, (int) tick) : null;
            if (out != null) {
                return out;
            }
            tick += step.cost() < DOUBTS[0] ? step.cost() : step.ticks;
            before = look;
        }
        return null;
    }

    Ahead known() {
        return reach == null || idle || !waits() ? null : real(plan.get(0));
    }

    Ahead soonest() {
        plansInTime();
        if (idle || plan.isEmpty()) {
            return null;
        }
        Ahead real = real(plan.get(0));
        return real == null ? first(plan.get(0), null, front.tick) : real;
    }

    Ahead first(StepMap.Step step, Look before, int tick) {
        boolean missed = step.doors.isEmpty() && !sure(step) && (look(step).tries > 0 || step.spent() > 0L);
        for (StepMap.Step other : missed ? board.steps.others(step) : Collections.<StepMap.Step>emptyList()) {
            if (worked(other) < (other.doors.isEmpty() ? 1L : StepBoard.CLICKED) * worked(step)) {
                Ahead out = other.landed() ? null : asked(other, before, tick);
                if (out != null || other.landed()) {
                    return out;
                }
            }
        }
        return asked(step, before, tick);
    }

    private long worked(StepMap.Step step) {
        return step.spent() + look(step).spent;
    }

    private Ahead asked(StepMap.Step step, Look before, int tick) {
        Look look = look(step);
        StepArrival from = look.level < LEVELS && opens(step, look) ? from(step, before, look, tick, false) : null;
        if (from == null) {
            return null;
        }
        look.busy = true;
        look.speed = Math.max(look.level == 0 ? Double.NEGATIVE_INFINITY : look.speed, from.player.motionY);
        look.tries++;
        return running(new Ahead(step, from, look, look.level, false), before);
    }

    StepArrival front() {
        return front;
    }

    void stands(double ticks) {
        if (front != null) {
            stood.merge(front.node, ticks, Double::sum);
            learns();
        }
    }

    boolean missed(StepMap.Step step) {
        Look look = step.look;
        return look != null && !look.busy && look.tries > 0 && look.lands.isEmpty();
    }

    boolean waits() {
        StepMap.Step next = plan.isEmpty() ? null : plan.get(0);
        return next != null && next.look != null && !next.look.lands.isEmpty() && opensNext();
    }

    boolean opensNext() {
        StepMap.Step next = plan.isEmpty() ? null : plan.get(0);
        if (next == null || next.look == null || next.look.busy) {
            return false;
        }
        if (next.landed() || !next.look.lands.isEmpty()) {
            return board.there(next.to).stream().allMatch(at -> at.slips);
        }
        return next.look.level < STRONGER;
    }

    boolean asks(StepMap.Step step) {
        return step.look != null && (step.look.busy || step.look.level > 0);
    }

    boolean stuck(StepLand.Node node) {
        return stuck == node;
    }

    private static double seconds(int level) {
        return SECONDS[Math.min(level, SECONDS.length - 1)];
    }

    private static double doubts(Look look, int level) {
        return doubts(look.rushed, look.closest, look.spent, level);
    }

    static double doubts(boolean rushed, double closest, double spent, int level) {
        double near = closest < CLOSE && !rushed ? CLOSER : 1.0;
        double waited = level < DOUBTS.length ? 1.0 : Math.max(1.0, spent / SURELY_SPENT);
        return (rushed ? RUSHED : 0.0) + near * DOUBTS[Math.min(level, DOUBTS.length - 1)] * waited;
    }

    private Ahead more() {
        Look before = null;
        for (StepMap.Step step : plan) {
            if (step.never()) {
                return null;
            }
            Look look = look(step);
            if (look.lands.isEmpty() && !step.landed()) {
                StepArrival from = look.level == 0 || look.more * CREW >= board.workers() ? null : from(step, before, look, front.tick, true);
                if (from != null) {
                    look.tries++;
                    look.more++;
                    return running(new Ahead(step, from, look, look.level, true), before);
                }
            }
            before = look;
        }
        return null;
    }

    private Ahead real(StepMap.Step step) {
        Ahead twin = step.landed() && !sure(step) ? first(step, null, front.tick) : null;
        if (twin != null) {
            return twin;
        }
        Ahead out = lands(step);
        if (out != null) {
            out.real = true;
        }
        return out;
    }

    private Ahead lands(StepMap.Step step) {
        Look look = look(step);
        if (look.lands.isEmpty() || look.more * REAL >= board.workers()) {
            return null;
        }
        Ahead again = again(step, look);
        List<StepArrival> there = new ArrayList<StepArrival>(board.there(step.from));
        there.removeIf(at -> slips(at, step) || StepBounces.springs(step.from) && Math.abs(at.player.motionY - front.player.motionY) > StepBoard.ALIKE);
        StepArrival from = again != null ? again.from : asks(look, there);
        if (from == null) {
            if (look.more == 0 && !there.isEmpty()) {
                unlands(step, look, there.stream().mapToDouble(at -> at.player.motionY).max().getAsDouble());
            }
            return null;
        }
        look.more++;
        if (again != null) {
            look.asks(from);
            return again;
        }
        Ahead out = new Ahead(step, from, look, Math.max(look.won, look.asks(from) - 1), true);
        out.landed = step.from.stands() && !StepBounces.springs(step.from) ? look.lands.stream().filter(landing -> landing.before != null && landing.before.before == null).findFirst().orElse(null) : null;
        return out;
    }

    boolean trusts(StepMap.Step step) {
        Look look = step.look;
        if (step.sure() == null || look == null || look.trusted != null || look.busy || look.tries == 0 || !look.lands.isEmpty()) {
            return false;
        }
        look.trusted = step.sure();
        look.lands.add(look.trusted);
        look.level = Math.max(1, look.level);
        step.lands(look.least());
        return true;
    }

    void misses(StepArrival via, StepMap.Step step) {
        Look look = step.look;
        if (onlyTrusts(look) && !via.guessed && ++look.lost >= DISTRUSTS) {
            unlands(step, look, via.player.motionY);
        }
    }

    static boolean sure(StepMap.Step step) {
        return step.landed() && !(onlyTrusts(step.look) && step.look.lost > 0);
    }

    private static boolean onlyTrusts(Look look) {
        return look != null && look.trusted != null && look.lands.size() == 1 && look.lands.get(0) == look.trusted;
    }

    private void unlands(StepMap.Step step, Look look, double speed) {
        if (board.there(step.to).isEmpty()) {
            look.lost = 0;
            look.lands = new ArrayList<StepArrival>();
            look.level = Math.max(look.level, look.won + 1);
            step.unlands(doubts(look, look.level), speed);
            changed = true;
        }
    }

    private Ahead again(StepMap.Step step, Look look) {
        for (StepArrival landing : look.lands) {
            StepArrival root = StepStill.root(landing);
            if (!landing.guessed || landing.before == root || !root.node.stands() || root.node.moved() || StepBounces.springs(root.node)) {
                continue;
            }
            StepArrival from = asks(look, board.there(root.node));
            if (from != null) {
                Ahead out = new Ahead(step, from, look, look.level, true);
                out.landed = landing;
                return out;
            }
        }
        return null;
    }

    private static StepArrival asks(Look look, List<StepArrival> from) {
        return from.stream().filter(at -> look.asked.getOrDefault(at, 0) < ASKS).min(Comparator.<StepArrival>comparingInt(at -> look.asked.getOrDefault(at, 0)).thenComparingInt(at -> at.tick)).orElse(null);
    }

    private boolean opens(StepMap.Step step, Look look) {
        if (look.busy || look.level >= LEVELS || step.never()) {
            return false;
        }
        if (StepBounces.springs(step.to) && step.landed()) {
            strongest(step, look);
        }
        return look.lands.isEmpty() ? !step.landed() : StepBounces.springs(step.to) && look.strongest() < step.bounce - StepMap.STRONGER && (look.level < STRONGER || opensMore(step, look.strongest()));
    }

    private void strongest(StepMap.Step step, Look look) {
        Stream.concat(Stream.of(step.struck()).filter(Objects::nonNull), board.there(step.to).stream().filter(at -> at.before != null && at.before.node == step.from)).max(Comparator.comparingDouble(at -> at.player.motionY)).filter(at -> at.player.motionY > look.strongest()).ifPresent(at -> {
            look.lands.add(at);
            look.level = Math.max(1, look.level);
        });
    }

    private boolean opensMore(StepMap.Step step, double strongest) {
        return board.steps.known(step.to).stream().anyMatch(next -> !next.carried(strongest) && next.carried(step.bounce));
    }

    private double risks(StepMap.Step step, double speed) {
        boolean stronger = step.look != null && step.look.busy && step.look.lands.isEmpty() && StepBounces.springs(step.from) && speed > step.look.speed + StepMap.STRONGER;
        return stronger ? 0.0 : risks(step);
    }

    private double risks(StepMap.Step step) {
        if (step.beside) {
            return StepMap.NEVER;
        }
        if (step.landed()) {
            return step.look == null ? 0.0 : step.look.circles;
        }
        Look look = look(step);
        if (look.nearer != step) {
            double cost = look.nearer.cost();
            if (cost != look.doubted) {
                look.doubted = cost;
                look.nearer = nearer(step);
            }
            return look.nearer == step ? risks(step) : look.nearer.cost() + risks(look.nearer) - look.nearer.ticks;
        }
        double risk = stood.getOrDefault(step.from, 0.0) + sister(step, look) + VAIN * look.vain.stream().filter(ticks -> ticks <= step.ticks).count() + (look.level > 0 ? 0.0 : jumps(step));
        for (StepMap.Step leg : step.legs) {
            risk += leg.landed() ? 0.0 : risks(leg);
        }
        return look.busy && look.level < LEVELS ? doubts(look, look.level) : risk;
    }

    private double sister(StepMap.Step step, Look look) {
        long key = StepRoad.key(step);
        boolean higher = step.from.height > sistersFrom.getOrDefault(key, Double.POSITIVE_INFINITY);
        return higher || step.landed() || !look.lands.isEmpty() ? 0.0 : Math.max(0.0, SISTER * sisters.getOrDefault(key, 0.0) - step.cost() + step.ticks);
    }

    private static boolean isRushed(StepMap.Step step) {
        return step.rushed && !StepBounces.springs(step.to);
    }

    private static double jumps(StepMap.Step step) {
        int ticks = step.ticks - step.legs.stream().mapToInt(leg -> leg.ticks).sum();
        double risk = RISKS[Math.max(0, Math.min(RISKS.length - 1, ticks / RISK_TICKS))] + (isRushed(step) ? RUSHED : 0.0);
        return StepBounces.springs(step.to) ? Math.min(risk, ONTO_SLIME) : risk;
    }

    Look look(StepMap.Step step) {
        if (step.look == null) {
            step.look = new Look();
            step.look.rushed = isRushed(step);
            step.look.nearer = nearer(step);
            step.look.vain = step.doors.isEmpty() && !step.swims ? Collections.<Integer>emptyList() : vain.computeIfAbsent(Arrays.asList(place(step.to), step.doors), k -> new ArrayList<Integer>());
            looked.add(step);
        }
        return step.look;
    }

    StepLand.Node walks(StepMap.Step step) {
        StepMap.Step nearer = look(step).nearer;
        return nearer == step ? null : nearer.from;
    }

    private StepMap.Step nearer(StepMap.Step step) {
        StepMap.Step out = step;
        if (!step.from.stands() || StepBounces.springs(step.from) || step.beside || !step.doors.isEmpty()) {
            return out;
        }
        for (StepMap.Step other : board.steps.into(step.to)) {
            if (other.from.part == step.from.part && other.from.stands() && !other.beside && other.doors.isEmpty() && other.ticks + WALKS < step.ticks && (out == step || other.cost() < out.cost())) {
                out = other;
            }
        }
        return out;
    }

    double left(StepLand.Node node, double speed) {
        if (!StepBounces.springs(node)) {
            return reach.left(node);
        }
        StepBounces.Way way = chains.way(node, speed);
        return way.next == null ? StepMap.NEVER : way.left;
    }

    double least(StepLand.Node node, double weakest, double strongest) {
        double most = left(node, strongest) + DETOUR;
        if (most >= StepMap.NEVER || left(node, weakest) <= most) {
            return weakest;
        }
        double out = strongest;
        while (out - WEAKER > weakest && left(node, out - WEAKER) <= most) {
            out -= WEAKER;
        }
        return out;
    }

    double left(StepArrival from) {
        double vy = from.player.motionY;
        if (!StepBounces.springs(from.node)) {
            return left(from.node, vy);
        }
        double out = StepMap.NEVER;
        for (Leaving leaving : leavings(from.node, vy)) {
            if (leaving.ends >= out) {
                break;
            }
            out = Math.min(out, from.fails(leaving.step, leaving.onward) ? leaving.ends + DOUBTS[1] : leaving.ends);
        }
        return out;
    }

    private List<Leaving> leavings(StepLand.Node node, double vy) {
        return leavings.computeIfAbsent(Arrays.<Object>asList(node.id, Math.round(vy * SAME_BOUNCE)), k -> {
            List<Leaving> out = new ArrayList<Leaving>();
            for (StepMap.Step step : board.steps.from(node)) {
                if (carries(step, vy)) {
                    out.add(new Leaving(step, StepBounces.springs(step.to) ? chains.way(step.to, bounces(step, vy)).next : null, ends(step, vy)));
                }
            }
            out.sort(Comparator.comparingDouble(leaving -> leaving.ends));
            return out;
        });
    }

    private boolean carries(StepMap.Step step, double vy) {
        return !step.beside && (!StepBounces.springs(step.from) || step.carried(vy) && !StepGoals.tooFar(step, vy, board.map.pace));
    }

    double[] after(List<StepMap.Step> all) {
        double[] out = new double[all.size()];
        for (int i = 0; i < out.length; i++) {
            StepMap.Step step = all.get(i);
            out[i] = risks(step) + board.steps.ends(step, reach) + detour(step);
        }
        return out;
    }

    double nears(StepMap.Step step) {
        return StepBounces.springs(step.to) ? board.steps.left(step.to) : reach.left(step.to);
    }

    double ends(StepMap.Step step, double speed) {
        return step.cost(speed) + risks(step, speed) + beyond(step, speed);
    }

    private double beyond(StepMap.Step step, double speed) {
        double out = board.steps.ends(step, reach, speed) + detour(step);
        return StepBounces.springs(step.from) && StepBounces.springs(step.to) ? Math.max(out, left(step.to, bounces(step, speed))) : out;
    }

    private StepArrival from(StepMap.Step step, Look before, Look look, int tick, boolean joins) {
        List<StepArrival> known = known(step, before);
        boolean stands = step.from.stands() && !StepBounces.springs(step.from);
        if (stands && (known.isEmpty() || look.level % 2 == STANDING) && !(joins && look.still == look.level)) {
            look.still = look.level;
            return stands(step.from, step.to, tick, look.level % 4 == STANDING);
        }
        if (StepBounces.springs(step.from) && known.stream().anyMatch(at -> step.carried(at.player.motionY))) {
            known.removeIf(at -> !step.carried(at.player.motionY));
        }
        if (StepBounces.springs(step.from)) {
            known.removeIf(at -> StepGoals.tooFar(step, at.player.motionY, board.map.pace) || StepBounces.springs(step.to) && left(step.to, bounces(step, at.player.motionY)) >= StepMap.NEVER);
        }
        if (StepBounces.springs(step.from) && StepBounces.springs(step.to)) {
            double least = springs(step, look, look.level, false);
            if (!look.lands.isEmpty() || known.stream().anyMatch(at -> bounces(step, at.player.motionY) >= least)) {
                known.removeIf(at -> bounces(step, at.player.motionY) < least);
            }
        }
        if (known.isEmpty()) {
            return null;
        }
        StepArrival out = leastAsked(look, step, known);
        look.asks(out);
        return out;
    }

    StepArrival leastAsked(Look look, StepMap.Step step, List<StepArrival> known) {
        return Collections.min(known, Comparator.<StepArrival>comparingInt(at -> StepBounces.springs(step.from) ? asked(look, at) : 0).thenComparingInt(at -> look.asked.getOrDefault(at, 0)).thenComparingDouble(at -> last(at.player, step)));
    }

    private static int asked(Look look, StepArrival at) {
        return look.asked.entrySet().stream().filter(asked -> alike(asked.getKey(), at)).mapToInt(Map.Entry::getValue).sum();
    }

    private static boolean alike(StepArrival one, StepArrival other) {
        boolean same = one.before == null || other.before == null ? one.before == other.before : one.before.node == other.before.node;
        return same && Math.abs(one.player.motionY - other.player.motionY) <= StepBoard.ALIKE;
    }

    private Ahead running(Ahead ahead, Look before) {
        ahead.running = ahead.from;
        if (ahead.from.before == null) {
            List<StepArrival> known = known(ahead.step, before);
            known.removeIf(at -> at.before == null);
            Collections.shuffle(known, turns);
            ahead.running = known.isEmpty() ? ahead.from : known.get(0);
        }
        if (ahead.step.from.boosts() && ahead.running.guessed) {
            StepArrival root = ahead.running;
            while (root.before != null) {
                root = root.before;
            }
            List<StepArrival> real = new ArrayList<StepArrival>(board.there(root.node));
            real.removeIf(at -> at.before == null || at.guessed);
            if (!real.isEmpty()) {
                ahead.running = after(real.get(turns.nextInt(real.size())), ahead.running);
            }
        }
        return ahead;
    }

    private static StepArrival after(StepArrival root, StepArrival at) {
        return at.before == null ? root : new StepArrival(after(root, at.before), at.node, at.player, at.keys, at.yaws);
    }

    private List<StepArrival> known(StepMap.Step step, Look before) {
        List<StepArrival> out = new ArrayList<StepArrival>(board.there(step.from));
        if (before != null) {
            before.lands.stream().filter(landing -> landing.node == step.from).forEach(out::add);
        }
        out.removeIf(at -> slips(at, step));
        return out;
    }

    static boolean slips(StepArrival at, StepMap.Step step) {
        return at.slips && step.to.height >= step.from.height;
    }

    private double last(FastPlayer p, StepMap.Step step) {
        if (StepBounces.springs(step.from)) {
            return ends(step, p.motionY);
        }
        return step.doors.isEmpty() ? -toward(p, step) : StepDoors.away(step.doors, p);
    }

    private HopGoal stops(StepMap.Step step, StepArrival via) {
        HopGoal out = board.back.goal(step.to);
        if (!StepBounces.springs(step.to)) {
            return out;
        }
        StepMap.Step onward = StepBounces.springs(step.from) ? onward(step, via) : null;
        HopGoal works = onward == null ? null : board.leaps.works(via, step, onward);
        return works == null ? out.rising(STRONG * bounces(step, via.player.motionY)) : works;
    }

    boolean runs(StepSearch steps, StepArrival via, StepMap.Step step, List<StepArrival> landings) {
        StepArrival from = via.before;
        while (from != null && from.node == via.node && from.before != null) {
            from = from.before;
        }
        if (from == null) {
            return false;
        }
        boolean rests = from.before == null && from.guessed && from.node.stands() && from.player.motionY <= 0.0;
        boolean works = board.probed.getOrDefault(StepProbe.key(step), 0) == StepProbe.LANDED;
        int turn = runs.merge(Arrays.<Object>asList(from.node.id, via.node.id, step.to.id, rests, works), 1, Integer::sum) - 1;
        if (turn >= RUNS) {
            return false;
        }
        HopGoal goal = stops(step, via);
        StepArrival start = rests ? stands(from.node, via.node, from.tick, true) : from;
        boolean falls = StepBounces.springs(step.from);
        StepMap.Step into = board.step(from.node, via.node);
        boolean hopsFirst = falls && into != null && from.node.stands() && !StepBounces.springs(from.node) && toward(start.player, into) < SLOW_START;
        List<List<StepLand.Node>> ways = new ArrayList<List<StepLand.Node>>();
        ways.add(hopsFirst ? Arrays.asList(from.node, via.node) : Collections.singletonList(via.node));
        if (falls && turn == 0) {
            for (StepLand.Node side : StepBack.stepsAside(board, from.node, via.node)) {
                ways.add(Arrays.asList(side, via.node));
            }
        }
        for (List<StepLand.Node> way : ways) {
            if (steps.onTheRun(start, way, step, goal, falls ? FALL_NANOS << turn : works ? SURE_RUN_NANOS : RUN_NANOS << turn, landings)) {
                return true;
            }
        }
        return false;
    }

    private static double toward(FastPlayer p, StepMap.Step step) {
        double x = step.to.x - p.posX;
        double z = step.to.z - p.posZ;
        return (p.motionX * x + p.motionZ * z) / Math.max(1.0e-9, Math.hypot(x, z));
    }

    private StepArrival stands(StepLand.Node node, StepLand.Node to, int tick, boolean runsUp) {
        double[] on = node.rects[0];
        double least = Double.MAX_VALUE;
        for (double[] rect : node.rects) {
            double off = Math.hypot((rect[0] + rect[1]) / 2.0 - to.x, (rect[2] + rect[3]) / 2.0 - to.z) * (runsUp ? -1.0 : 1.0);
            if (off < least) {
                least = off;
                on = rect;
            }
        }
        return stands(board, node, (on[0] + on[1]) / 2.0, (on[2] + on[3]) / 2.0, tick);
    }

    static StepArrival springs(StepBoard board, StepLand.Node node, double speed, int tick) {
        StepArrival out = stands(board, node, node.x, node.z, tick);
        out.player.motionY = speed;
        return out;
    }

    private static StepArrival stands(StepBoard board, StepLand.Node node, double x, double z, int tick) {
        FastPlayer p = new FastPlayer();
        FastPlayer own = board.task.origin();
        p.speed = own.speed;
        p.slowness = own.slowness;
        p.jumpBoost = own.jumpBoost;
        p.yaw = own.yaw;
        p.posX = x;
        p.posY = node.height;
        p.posZ = z;
        p.minX = p.posX - MovementRules.HALF_WIDTH;
        p.maxX = p.posX + MovementRules.HALF_WIDTH;
        p.minY = p.posY;
        p.maxY = p.posY + TALL;
        p.minZ = p.posZ - MovementRules.HALF_WIDTH;
        p.maxZ = p.posZ + MovementRules.HALF_WIDTH;
        p.motionY = RESTS;
        p.onGround = true;
        p.collidedVertically = true;
        StepArrival out = StepArrival.guess(node, p, tick);
        if (node.moved()) {
            FastWorld there = node.door == StepDoors.NONE ? board.map.blocks.with(node.when, tick) : board.map.doors.opened(node.door);
            out.worlds = there == null ? null : new StepWorlds(there, null, 0);
        }
        return out;
    }

    private void plans() {
        plansAhead();
        for (int round = 0; round < MOST_CIRCLES && plan.stream().filter(StepMap.Step::needsSpeed).count() > 0; round++) {
            plansAhead();
        }
        strays = !strays && strays();
        stuck = plan.stream().filter(step -> !step.landed() && look(step).level > 0).map(step -> step.from).findFirst().orElse(null);
    }

    private double detour(StepMap.Step step) {
        return !StepBounces.springs(step.to) || StepBounces.springs(step.from) ? 0.0 : detours.computeIfAbsent(step, k -> detour(step, reach));
    }

    private boolean strays() {
        StepMap.Step first = plan.isEmpty() ? null : plan.get(0);
        if (first == null || first.landed() || !first.from.stands() || StepBounces.springs(first.from) || first.cost() < StepSides.STUBBORN || look(first).level < STRONGER) {
            return false;
        }
        sides = sides == null ? new StepSides(board.steps) : sides;
        List<StepMap.Step> way = sides.way(first, board.there(first.from), node -> !board.there(node).isEmpty(), this::risks);
        if (way.isEmpty()) {
            return false;
        }
        front = Collections.max(board.there(way.get(0).from), Comparator.comparingDouble(at -> at.player.motionY));
        way.addAll(plan);
        plan = way;
        return true;
    }

    private double detour(StepMap.Step step, StepSpread.Reach hull, Map<StepMap.Step, Double> all) {
        return !StepBounces.springs(step.to) || StepBounces.springs(step.from) ? 0.0 : all.computeIfAbsent(step, k -> detour(k, hull));
    }

    private double detour(StepMap.Step step, StepSpread.Reach hull) {
        if (!StepBounces.springs(step.to) || StepBounces.springs(step.from)) {
            return 0.0;
        }
        Look look = step.look;
        if (look != null && step.landed()) {
            strongest(step, look);
        }
        boolean lands = look != null && !look.lands.isEmpty();
        double[] falls = lands ? look.lands.stream().mapToDouble(landing -> landing.player.motionY).toArray() : new double[]{step.bounce, StepBounces.strength(0.0, step.to.height - step.from.height)};
        double least = Arrays.stream(falls).map(vy -> left(step.to, vy)).min().getAsDouble() - board.steps.ends(step, hull);
        return Math.max(0.0, Math.min(DOUBTS[lands && !look.busy && !opens(step, look) ? 2 : 1], least));
    }

    private void plansAhead() {
        for (int circles = 0; circles <= MOST_CIRCLES && !leadsOn(); circles++) {
            StepMap.Step round = circle();
            if (round == null) {
                return;
            }
            look(round).circles += CIRCLES;
        }
    }

    private StepMap.Step circle() {
        if (plan.isEmpty() || !plan.stream().allMatch(StepMap.Step::landed)) {
            return null;
        }
        for (int i = plan.size() - 1; i >= 0; i--) {
            StepMap.Step step = plan.get(i);
            if (StepBounces.springs(step.to) && !StepBounces.springs(step.from)) {
                return step;
            }
            if (step.from == plan.get(plan.size() - 1).to) {
                return null;
            }
        }
        return null;
    }

    private boolean leadsOn() {
        boolean leads = follows();
        for (int i = 0; i < TIGHTENED && tightens(); i++) {
            leads = follows();
        }
        return leads;
    }

    private boolean tightens() {
        boolean out = false;
        for (StepMap.Step step : plan) {
            if (StepBounces.springs(step.from)) {
                double least = step.weakest();
                step.tightens();
                out |= step.weakest() > least;
            }
        }
        return out;
    }

    private boolean follows() {
        Map<StepMap.Step, Double> known = around;
        reach = board.steps.reach(step -> risks(step) + known.getOrDefault(step, 0.0), null, 0.0);
        chains = chains(reach);
        for (int i = 0; i < DETOURS; i++) {
            StepSpread.Reach before = reach;
            Map<StepMap.Step, Double> now = new HashMap<StepMap.Step, Double>();
            reach = board.steps.reach(step -> risks(step) + detour(step, before, now), null, 0.0);
            around = now;
            if (Arrays.equals(before.left, reach.left)) {
                break;
            }
            chains = chains(reach);
        }
        leavings.clear();
        detours.clear();
        front = board.front();
        plan = new ArrayList<StepMap.Step>();
        bounces.clear();
        StepLand.Node at = front.node;
        double vy = front.player.motionY;
        while (!at.aim && plan.size() < MOST_STEPS) {
            StepMap.Step next = null;
            double least = StepMap.NEVER;
            for (StepMap.Step step : board.steps.from(at)) {
                if (!carries(step, vy)) {
                    continue;
                }
                double ticks = ends(step, vy);
                if (ticks < least) {
                    least = ticks;
                    next = step;
                }
            }
            next = next == null || next.landed() ? next : look(next).nearer;
            if (next == null || plan.contains(next)) {
                return false;
            }
            plan.add(next);
            bounces.put(next, vy);
            Look look = next.look;
            vy = StepBounces.springs(next.from) || look == null || look.lands.isEmpty() ? bounces(next, vy) : falls(next, look);
            at = next.to;
        }
        return true;
    }

    private StepBounces chains(StepSpread.Reach known) {
        return new StepBounces(board.steps, board.map.pace, this::risks, known::left, true);
    }

    private double falls(StepMap.Step step, Look look) {
        double out = look.level < STRONGER && opens(step, look) ? step.bounce : look.strongest();
        for (StepArrival landing : look.lands) {
            out = left(step.to, landing.player.motionY) < left(step.to, out) ? landing.player.motionY : out;
        }
        return out;
    }

    void search(StepSearch steps, Ahead ahead) {
        List<StepArrival> landings = new ArrayList<StepArrival>();
        long began = System.nanoTime();
        long worked = StepClock.nanos();
        board.leaps.allows(Math.min(LEAP_LEVELS, ahead.level));
        try {
            StepArrival rest = stills(ahead, landings);
            if (landings.isEmpty() && ahead.from.node != ahead.step.from) {
                return;
            }
            if (landings.isEmpty() && ahead.step.doors.isEmpty()) {
                if (ahead.step.rushed) {
                    past(steps, ahead, landings);
                }
                if (landings.isEmpty()) {
                    jumps(steps, ahead, rest, landings);
                }
                past(steps, ahead, landings);
            } else if (landings.isEmpty()) {
                presses(steps, ahead, rest, landings);
            }
            if (ahead.step.to.hangs() || ahead.step.to.dips() || ahead.step.to.swims()) {
                landings.forEach(landing -> landing.slips = !board.worlds(landing).holds(landing.node, landing.player, landing.tick));
                StepArrival held = landings.isEmpty() || landings.stream().anyMatch(landing -> !landing.slips) ? null : board.held(landings.get(0));
                if (held != null) {
                    landings.add(0, held);
                }
                if (landings.stream().anyMatch(landing -> !landing.slips) || ahead.step.to.height >= ahead.step.from.height) {
                    landings.removeIf(landing -> landing.slips);
                }
            }
        } finally {
            board.leaps.allowsAny();
            if (board.why != null) {
                board.why.tried(ahead.step, !landings.isEmpty(), ahead.look.closest < OFF ? ahead.look.closest : Double.MAX_VALUE, System.nanoTime() - began, RouteWhy.note(), String.format(Locale.ROOT, " level %d from %s%s", ahead.level, StepWhy.state(ahead.from), landings.isEmpty() ? "" : String.format(Locale.ROOT, " lands %.2f up", landings.get(0).player.motionY)));
            }
            synchronized (board) {
                ahead.look.spent += StepClock.nanos() - worked;
                ahead.step.seeks(StepClock.nanos() - worked, !landings.isEmpty());
                ends(ahead, landings);
            }
            board.steps.respread();
        }
    }

    boolean hasAnother(StepArrival from, StepMap.Step step) {
        synchronized (board) {
            double most = step.ticks + board.steps.left(step.to) + DOUBTS[0];
            for (StepMap.Step other : board.steps.from(from.node)) {
                boolean open = other.to != step.to && other.to != from.node && other.doors.isEmpty() && !other.beside && (other.landed() || other.look == null || other.look.level == 0 && other.look.tries == 0);
                if (open && (other.to.stands() || other.to.hangs()) && other.carried(from.player.motionY) && !StepGoals.tooSlow(other, from.player, board.map.pace) && other.ticks + board.steps.left(other.to) < most) {
                    return true;
                }
            }
            return false;
        }
    }

    private List<StepArrival> there(StepLand.Node node) {
        synchronized (board) {
            return new ArrayList<StepArrival>(board.there(node));
        }
    }

    private void past(StepSearch steps, Ahead ahead, List<StepArrival> landings) {
        List<StepArrival> real = ahead.from.before != null ? Collections.singletonList(ahead.from) : there(ahead.step.from);
        real.stream().filter(at -> at.before != null).limit(MOST_REAL).forEach(at -> {
            StepArrival past = landings.isEmpty() ? steps.soaks(at, ahead.step, ahead.level) : null;
            past = landings.isEmpty() && past == null ? steps.past(at, ahead.step, ahead.level) : past;
            if (past != null) {
                landings.add(past);
            }
        });
    }

    private StepArrival stills(Ahead ahead, List<StepArrival> landings) {
        if (ahead.landed == null) {
            return ahead.from;
        }
        StepStill still = new StepStill(board, ahead.from, ahead.landed, ahead.step);
        StepArrival landing;
        try (RouteTimes.Span span = RouteTimes.span("walks to a known run-up")) {
            landing = still.lands(Double.NEGATIVE_INFINITY);
        }
        if (landing != null) {
            landings.add(landing);
        }
        return still.rest() == null ? ahead.from : still.rest();
    }

    private void presses(StepSearch steps, Ahead ahead, StepArrival from, List<StepArrival> landings) {
        int rounds = ahead.level == 0 ? 1 : board.presses.rounds(from, ahead.step);
        int spots = Math.min(SPOTS, (ahead.level + 1) * SPOTS_EACH);
        List<StepArrival> near = spots == 0 ? new ArrayList<StepArrival>() : there(ahead.step.from);
        near.remove(from);
        near.sort(Comparator.comparingDouble(at -> StepDoors.away(ahead.step.doors, at.player)));
        int real = rounds + Math.min(spots, near.size());
        for (int round = 0; round < real && landings.isEmpty() && !board.task.over(); round++) {
            StepArrival at = round < rounds ? from : near.get(round - rounds);
            presses(steps, ahead, at, at == from && ahead.running != null ? ahead.running : at, round % rounds, PRESS_NANOS << Math.min(LEAP_LEVELS, ahead.level), landings);
        }
        for (int i = 0; i < spots * SPOT_TRIES && landings.isEmpty() && !board.task.over(); i++) {
            StepArrival at = spot(from, ahead.step);
            for (int round = 0; at != null && round < rounds && landings.isEmpty(); round++) {
                presses(steps, ahead, at, at, round, SPOT_NANOS, landings);
            }
        }
        if (landings.isEmpty() && rungs(ahead.step).stream().anyMatch(board.presses::onlyMissesTheClick)) {
            ahead.look.closest = 0.0;
        }
    }

    private void presses(StepSearch steps, Ahead ahead, StepArrival at, StepArrival running, int round, long nanos, List<StepArrival> landings) {
        for (StepMap.Step step : at == null ? Collections.<StepMap.Step>emptyList() : rungs(ahead.step)) {
            StepArrival landing = landings.isEmpty() ? board.presses.lands(steps, at, running, step, round, ahead.level, nanos) : null;
            if (landing != null) {
                landings.add(landing);
            }
        }
    }

    private List<StepMap.Step> rungs(StepMap.Step step) {
        List<StepMap.Step> out = new ArrayList<StepMap.Step>(Collections.singletonList(step));
        synchronized (board) {
            board.steps.from(step.from).stream().filter(other -> isRungUnder(other, step)).max(Comparator.comparingDouble(other -> other.to.height)).ifPresent(rung -> out.add(0, rung));
        }
        return out;
    }

    private static boolean isRungUnder(StepMap.Step other, StepMap.Step step) {
        double down = step.to.height - other.to.height;
        return other.to.hangs() && !other.doors.isEmpty() && !other.beside && down > 0.0 && down <= RUNG_DOWN && Far.of(other.to.x - step.to.x, other.to.z - step.to.z) < RUNG_ASIDE;
    }

    private StepArrival spot(StepArrival from, StepMap.Step step) {
        if (!step.from.stands() || StepBounces.springs(step.from)) {
            return null;
        }
        double[] on = step.from.rects[turns.nextInt(step.from.rects.length)];
        StepArrival out = stands(board, step.from, on[0] + (on[1] - on[0]) * turns.nextDouble(), on[2] + (on[3] - on[2]) * turns.nextDouble(), from.tick);
        if (from.before == null) {
            return out;
        }
        StepStill still = new StepStill(board, from, out.player);
        still.lands(Double.NEGATIVE_INFINITY);
        return still.rest();
    }

    private static double springs(StepMap.Step step, Look look, int level, boolean more) {
        if (!StepBounces.springs(step.to)) {
            return Double.NEGATIVE_INFINITY;
        }
        return look.lands.isEmpty() ? (level == 0 ? STRONG : SPRINGS) * step.bounce : look.strongest() + (more ? -StepMap.STRONGER : StepMap.STRONGER);
    }

    StepMap.Step onward(StepMap.Step step, StepArrival from) {
        StepMap.Step planned = onward(step, from.player.motionY);
        if (planned == null || !StepLeaps.asks(step) || !board.leaps.barren(from, step, planned)) {
            return planned;
        }
        double bounce = bounces(step, from.player.motionY);
        Map<StepMap.Step, Double> others = new HashMap<StepMap.Step, Double>();
        synchronized (board) {
            for (StepMap.Step other : board.steps.from(step.to)) {
                if (other != planned && !other.beside && other.doors.isEmpty() && other.to != step.from && (other.to.stands() || other.to.hangs()) && other.weakest() <= bounce) {
                    others.put(other, other.cost() + board.steps.left(other.to));
                }
            }
        }
        return others.entrySet().stream().sorted(Map.Entry.comparingByValue()).limit(MOST_OTHERS).map(Map.Entry::getKey).filter(other -> !board.leaps.barren(from, step, other)).findFirst().orElse(planned);
    }

    private StepMap.Step onward(StepMap.Step step, double vy) {
        List<StepMap.Step> way = plan;
        int next = StepBounces.springs(step.to) ? way.indexOf(step) + 1 : 0;
        return next > 0 && next < way.size() && way.get(next).weakest() <= bounces(step, vy) ? way.get(next) : null;
    }

    static double bounces(StepMap.Step step, double vy) {
        return StepBounces.springs(step.from) ? Math.min(step.bounce, StepBounces.strength(Math.max(vy, StepLand.JUMP), step.to.height - step.from.height)) : step.bounce;
    }

    private static int level(Ahead ahead) {
        return Math.min(LEAP_LEVELS, ahead.level) + (StepBounces.springs(ahead.step.from) ? SPRUNG : 0);
    }

    private boolean strongest(StepMap.Step step, StepArrival from) {
        double bounce = bounces(step, from.player.motionY);
        synchronized (board) {
            return StepBounces.springs(step.to) && board.there(step.to).stream().noneMatch(at -> at.player.motionY + StepMap.STRONGER >= bounce);
        }
    }

    private boolean goesOn(StepSearch steps, Ahead ahead, StepArrival from, StepMap.Step onward, List<StepArrival> landings) {
        StepMap.Step step = ahead.step;
        landings.addAll(board.leaps.solves(from, step, onward, PAIR_NANOS << level(ahead)));
        landings.forEach(landing -> landing.asks(from, step));
        if (landings.isEmpty()) {
            steps.bouncesQuick(ahead.running == null ? from : ahead.running, step, onward, onward.weakest(), StepLeap.MOST_LEGS, PAIR_NANOS << level(ahead), landings);
        }
        return !landings.isEmpty();
    }

    private boolean elsewhere(Ahead ahead, StepArrival from, List<StepArrival> landings) {
        StepMap.Step step = ahead.step;
        List<StepArrival> all = new ArrayList<StepArrival>(Collections.singletonList(from));
        synchronized (board) {
            for (StepArrival at : board.there(step.from)) {
                boolean open = at.before != null && !at.slips && step.carried(at.player.motionY) && !step.weighed.closes(at.player.motionY) && !at.notes().vain.contains(step.to.id);
                if (open && all.size() < MOST_ELSEWHERE && all.stream().noneMatch(other -> same(other.player, at.player))) {
                    all.add(at);
                }
            }
        }
        for (StepArrival at : all) {
            StepMap.Step onward = onward(step, at);
            double springs = Math.min(springs(step, ahead.look, ahead.level, ahead.more), STRONG * bounces(step, at.player.motionY));
            List<StepArrival> quick = onward == null ? new ArrayList<StepArrival>() : board.leaps.solves(at, step, onward, ELSEWHERE_NANOS);
            if (quick.isEmpty() && (onward == null || ahead.level >= STRONGER || !at.fails(step, onward))) {
                quick = board.leaps.solves(at, step, springs, ELSEWHERE_NANOS);
            }
            if (!quick.isEmpty()) {
                quick.forEach(landing -> landing.asks(at, step));
                landings.addAll(quick);
                return true;
            }
            if (board.task.over()) {
                break;
            }
        }
        return false;
    }

    private static boolean same(FastPlayer one, FastPlayer other) {
        return Math.abs(one.posX - other.posX) + Math.abs(one.posZ - other.posZ) + Math.abs(one.motionX - other.motionX) + Math.abs(one.motionZ - other.motionZ) + Math.abs(one.motionY - other.motionY) < SAME_SPOT;
    }

    private void jumps(StepSearch steps, Ahead ahead, StepArrival from, List<StepArrival> landings) {
        StepMap.Step step = ahead.step;
        boolean sprung = StepBounces.springs(step.from) && from.before != null;
        if (sprung && StepLeaps.asks(step) && (elsewhere(ahead, from, landings) || step.carried(from.player.motionY) && runs(steps, from, step, landings))) {
            return;
        }
        if (sprung && (step.to.stands() || step.to.hangs()) && steps.sways(from, step, landings) || sprung && StepLeaps.asks(step) && ahead.level == 0) {
            return;
        }
        steps.stronger(from, step, false);
        StepMap.Step onward = onward(step, from);
        boolean strongest = onward != null && strongest(step, from);
        if (onward != null && StepLeaps.asks(step)) {
            board.leaps.allows(Math.min(LEAP_LEVELS, ahead.level), strongest ? STRONG_PARTS : EVEN_PARTS);
            if (goesOn(steps, ahead, from, onward, landings)) {
                return;
            }
            board.leaps.allows(Math.min(LEAP_LEVELS, ahead.level), EVEN_PARTS);
        }
        if (onward != null && steps.strongly(from, step, onward, landings)) {
            return;
        }
        boolean vain = from.notes().vain.contains(step.to.id);
        if (onward != null && ahead.level < STRONGER && from.fails(step, onward) && (vain || !strongest)) {
            if (vain) {
                steps.landsAnew(from, step, landings);
            }
            return;
        }
        StepArrival glided = steps.glides(from, step);
        if (glided != null) {
            glided.asks(from, step);
            landings.add(glided);
            return;
        }
        double springs = Math.min(springs(step, ahead.look, ahead.level, ahead.more), ahead.look.lands.isEmpty() ? STRONG * bounces(step, from.player.motionY) : Double.MAX_VALUE);
        boolean springy = from.before != null && StepBounces.springs(step.from);
        boolean slow = springy && StepGoals.outOfReach(step, from.player, board.map.pace);
        boolean hopeless = springy && (!step.carried(from.player.motionY) || board.weigh.closes(step, from) || StepGoals.hopeless(from, board.step(from.before.node, from.node), step, board.map.pace));
        boolean aside = springy && ahead.level == 0 && hasAnother(from, step);
        if (hopeless) {
            from.notes().vain.add(step.to.id);
            if (!StepGoals.tooFar(step, from.player.motionY, board.map.pace) && step.carried(from.player.motionY)) {
                from.before.ends(board.step(from.before.node, from.node), step);
            }
            if (!aside && (steps.stronger(from, step, true) || steps.landsAnew(from, step, landings))) {
                return;
            }
        }
        if (!hopeless && from.before != null && StepBounces.springs(step.from) && StepGoals.tooSlow(step, from.player, board.map.pace)) {
            hopeless = true;
            if (aside || steps.stronger(from, step, true)) {
                return;
            }
            from.notes().vain.add(step.to.id);
            if (steps.landsAnew(from, step, landings)) {
                return;
            }
        }
        double closest = 0.0;
        if (!hopeless && !slow && StepLeaps.asks(step)) {
            List<StepArrival> quick = board.leaps.solves(from, step, springs, (StepBounces.springs(step.from) ? PAIR_NANOS : LEAP_NANOS) << level(ahead));
            if (quick.isEmpty() && ahead.level == 0 && !StepBounces.springs(step.from) && !from.notes().vain.contains(step.to.id)) {
                double first = board.leaps.closest();
                quick = board.leaps.solves(from, step, springs, SECOND_NANOS);
                ahead.look.closest = Math.min(ahead.look.closest, first);
            }
            if (!quick.isEmpty()) {
                List<StepArrival> all = StepBounces.springs(step.from) ? quick : quick.subList(0, 1);
                all.forEach(landing -> landing.asks(from, step));
                landings.addAll(all);
                return;
            }
            hopeless = from.notes().vain.contains(step.to.id);
            if (hopeless && !aside && (steps.stronger(from, step, true) || steps.landsAnew(from, step, landings))) {
                return;
            }
            closest = board.leaps.closest();
            ahead.look.closest = Math.min(ahead.look.closest, closest);
        } else if (!hopeless && !slow && ahead.level == 0 && step.ticks > FAR_TICKS) {
            return;
        }
        StepArrival running = ahead.running == null ? from : ahead.running;
        double chased = steps.bouncesQuick(running, step, null, springs, ahead.level < STANDING ? PAIR : StepLeap.MOST_LEGS, PAIR_NANOS << level(ahead), landings);
        if (hopeless || landings.isEmpty() && (runs(steps, running, step, landings) || refuses(step, from, ahead.level))) {
            return;
        }
        if (landings.isEmpty() && (closest < OFF || springy || ahead.level >= STANDING) && StepCorners.asks(from, step)) {
            StepArrival hard = board.corners.lands(from, step, ahead.level);
            if (hard != null && hard.node == step.to) {
                hard.asks(hard.before, step);
                landings.add(hard);
                return;
            }
            if (hard != null) {
                catches(hard, step);
            }
        }
        if (landings.isEmpty() && steps.sprung(from, step, landings)) {
            return;
        }
        if (landings.isEmpty() && ahead.level >= STANDING && steps.backs(from.before == null ? running : from, step, BACK_NANOS, landings)) {
            return;
        }
        if (landings.isEmpty() && ahead.level >= STANDING && chased < CLOSE) {
            steps.bouncesQuick(running, step, null, springs, StepLeap.MOST_LEGS, PAIR_NANOS << LEAP_LEVELS, landings);
        }
        if (landings.isEmpty() && ahead.level >= STANDING && closest < StepLeaps.MOMENTUM && step.from.stands() && !StepBounces.springs(step.from) && StepLeaps.asks(step)) {
            List<StepArrival> quick = board.leaps.hops(from, step, springs, PAIR_NANOS << Math.min(LEAP_LEVELS, ahead.level));
            if (!quick.isEmpty()) {
                quick.get(0).asks(from, step);
                landings.add(quick.get(0));
            }
        }
        StepArrival rung = landings.isEmpty() ? steps.rung(from, step, ahead.level) : null;
        if (rung != null && rung.node == step.to) {
            landings.add(rung);
            return;
        }
        if (rung != null) {
            catches(rung, step);
            return;
        }
        if (landings.isEmpty() && step.from.hangs() && step.to.hangs() && step.to.height > step.from.height) {
            steps.together(from, step, CLIMBS_NANOS, landings);
        }
        if (!landings.isEmpty() || step.to.boosts() && ahead.level <= STRONGER || ahead.level <= (StepLeaps.asks(step) ? REAL : STANDING) && (StepBounces.springs(step.from) ? Math.min(closest, chased) : closest) > OFF) {
            ahead.brief = landings.isEmpty() && !step.from.stands() && !step.from.boosts();
            return;
        }
        long nanos = (long) (seconds(ahead.level) * 1.0e9);
        if (step.from.boosts()) {
            steps.bouncesQuick(running, step, null, springs, StepLeap.MOST_LEGS, nanos / PAIR, landings);
            if (landings.isEmpty()) {
                steps.landsAnew(running, step, landings);
            }
            return;
        }
        if (StepBounces.springs(step.from) && ahead.level > 0 && steps.faster(from, step, nanos, landings)) {
            return;
        }
        if (StepBounces.springs(step.from) && ahead.level > 0 && steps.bounces(from, step, nanos, (ahead.level - 1) % StepGoals.MOST_PARTS, landings) && !landings.isEmpty()) {
            return;
        }
        if (slow) {
            return;
        }
        steps.tries(from, step, steps.goal(step), Integer.MAX_VALUE, nanos, springs, landings);
        if (landings.isEmpty() && !StepBounces.springs(step.from) && ahead.level > STANDING) {
            steps.together(from, step, nanos / 2, landings);
        }
    }

    boolean refuses(StepMap.Step step, StepArrival from, int level) {
        if (level < STANDING || level > STRONGER || from.before != null) {
            return false;
        }
        return checks.fails(step) || checks.asks(step) && !checks.lands(step);
    }

    private void catches(StepArrival landing, StepMap.Step asked) {
        synchronized (board) {
            StepMap.Step into = board.step(landing.before.node, landing.node);
            landing.asks(landing.before, into == null ? asked : into);
            landing.further = true;
            landing.slips = !board.worlds(landing).holds(landing.node, landing.player, landing.tick);
            if (into != null && !into.beside && !landing.slips && look(into).lands.isEmpty()) {
                Look look = look(into);
                look.won = look.level;
                look.level = Math.max(1, look.level);
                look.lands.add(landing);
                into.lands(look.least());
                board.owes(into);
                changed = true;
            }
            if (!landing.guessed) {
                board.takes(landing);
            }
        }
    }

    private void ends(Ahead ahead, List<StepArrival> landings) {
        Look look = ahead.look;
        changed = true;
        if (ahead.more) {
            look.more--;
            if (landings.isEmpty()) {
                if (staysWeak(ahead.step, look)) {
                    return;
                }
                if (look.lands.isEmpty()) {
                    ahead.step.doubts(doubts(look, look.level), ahead.from.player.motionY);
                } else if (onlyTrusts(look)) {
                    misses(ahead.from, ahead.step);
                } else if (++look.lost >= MOST_LOST) {
                    unlands(ahead.step, look, ahead.from.player.motionY);
                }
                return;
            }
            if (!look.lands.isEmpty()) {
                landings.stream().filter(landing -> !landing.guessed).forEach(board::takes);
                strengthens(ahead.step, look);
                return;
            }
        } else {
            look.busy = false;
        }
        if (!landings.isEmpty()) {
            look.won = look.lands.isEmpty() ? look.level : look.won;
            look.level = Math.max(1, look.lands.isEmpty() ? look.level : look.level + 1);
            look.circles = landings.stream().anyMatch(at -> at.player.motionY > look.strongest() + StepMap.STRONGER) ? 0.0 : look.circles;
            look.lands.addAll(landings);
            landings.stream().filter(landing -> !landing.guessed).forEach(board::takes);
            sisters.remove(StepRoad.key(ahead.step));
            sistersFrom.remove(StepRoad.key(ahead.step));
            ahead.step.lands(look.least());
            springs(ahead.step, look);
            board.owes(ahead.step);
            return;
        }
        if (!look.lands.isEmpty()) {
            look.level++;
            misses(ahead.from, ahead.step);
            springs(ahead.step, look);
            return;
        }
        if (trusts(ahead.step)) {
            return;
        }
        if (ahead.step.swims || !ahead.step.doors.isEmpty()) {
            look.vain.add(ahead.step.ticks);
        }
        boolean hangs = !ahead.step.from.stands() || StepBounces.springs(ahead.step.from);
        if (!hangs || look.tries % GUESSES == 0) {
            look.speed = Math.max(look.level == 0 ? Double.NEGATIVE_INFINITY : look.speed, ahead.from.player.motionY);
            double doubts = doubts(look, ahead.brief ? 0 : look.level);
            ahead.step.doubts(doubts, ahead.from.player.motionY);
            if (!hangs) {
                sisters.merge(StepRoad.key(ahead.step), doubts, Math::max);
                sistersFrom.merge(StepRoad.key(ahead.step), ahead.step.from.height, Math::max);
            }
            look.level++;
        }
    }

    boolean staysWeak(StepMap.Step step, Look look) {
        if (!StepBounces.springs(step.to) || !step.landed()) {
            return false;
        }
        strongest(step, look);
        if (look.lands.isEmpty() || look.strongest() >= step.bounce || !opensMore(step, look.strongest())) {
            return false;
        }
        if (++look.weaker % DISTRUSTS == 0) {
            step.springs(look.strongest(), doubts(look, look.weaker / DISTRUSTS - 1));
        }
        return true;
    }

    void strengthens(StepMap.Step step, Look look) {
        if (look.weaker < DISTRUSTS) {
            return;
        }
        strongest(step, look);
        if (look.strongest() > step.springs() + StepMap.FINE) {
            step.springs(look.strongest(), step.stronger());
        }
    }

    private static void springs(StepMap.Step step, Look look) {
        if (StepBounces.springs(step.to) && look.level >= STRONGER) {
            step.springs(look.strongest(), doubts(look, look.level - STRONGER));
        }
    }

    static boolean far(StepMap steps, StepLand map) {
        return map.leads() && steps.left(map.start) >= (map.doors.all.isEmpty() ? FAR : FAR_WITH_DOORS);
    }
}
