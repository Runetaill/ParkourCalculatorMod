package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class StepScout {

    private static final double FAR = 100.0;
    private static final double[] SECONDS = {0.15, 0.5, 2.0};
    private static final double[] DOUBTS = {100.0, 1000.0, 10000.0};
    private static final int LEVELS = 9;
    private static final int CREW = 2;
    private static final int RISK_TICKS = 4;
    private static final double[] RISKS = {0.5, 3.0, 5.0, 8.0, 14.0, 36.0, 100.0};
    private static final int WALKS = 3;
    private static final int MOST_STEPS = 600;
    private static final int GUESSES = 1;
    private static final int STANDING = 1;
    private static final int STRONGER = 2;
    private static final int REAL = 3;
    private static final double SPRINGS = 0.6;
    private static final double TALL = 1.8F;
    private static final double RESTS = -0.0784000015258789;
    private static final double SHARE = 0.1;

    static final class Look {
        private final List<StepArrival> lands = new ArrayList<StepArrival>();
        private int level;
        private int tries;
        private double speed;
        private boolean busy;
        private int won;
        private int more;
        private int doubted;
        private final Map<StepArrival, Integer> asked = new IdentityHashMap<StepArrival, Integer>();
        private StepMap.Step nearer;

        private double strongest() {
            return lands.stream().mapToDouble(landing -> landing.player.motionY).max().getAsDouble();
        }

        private int least() {
            return lands.stream().mapToInt(landing -> landing.keys.length).min().getAsInt();
        }
    }

    static final class Ahead {
        final StepMap.Step step;
        private final StepArrival from;
        private final Look look;
        private final int level;
        private final boolean more;

        private Ahead(StepMap.Step step, StepArrival from, Look look, int level, boolean more) {
            this.step = step;
            this.from = from;
            this.look = look;
            this.level = level;
            this.more = more;
        }
    }

    private final StepBoard board;
    private Map<StepMap.Step, Look> looks = new IdentityHashMap<StepMap.Step, Look>();
    private Map<Integer, List<StepLand.Node>> parts = new HashMap<Integer, List<StepLand.Node>>();
    private List<StepMap.Step> plan = new ArrayList<StepMap.Step>();
    private StepMap.Reach reach;
    private StepArrival front;
    private long plannedAt;
    private long plannedTook;
    private boolean idle;
    private boolean changed = true;

    StepScout(StepBoard board) {
        this.board = board;
    }

    boolean lost() {
        return leads() && left(front.node, front.player.motionY) >= DOUBTS[DOUBTS.length - 1];
    }

    boolean leads() {
        return reach != null;
    }

    void takesOver(StepScout old) {
        Map<List<Object>, StepLand.Node> places = new HashMap<List<Object>, StepLand.Node>();
        board.map.nodes.forEach(node -> places.put(place(node), node));
        Map<StepMap.Step, Look> known = old.looks;
        looks = new IdentityHashMap<StepMap.Step, Look>();
        parts = new HashMap<Integer, List<StepLand.Node>>();
        for (Map.Entry<StepMap.Step, Look> one : known.entrySet()) {
            StepMap.Step was = one.getKey();
            Look look = one.getValue();
            StepLand.Node from = places.get(place(was.from));
            StepLand.Node to = places.get(place(was.to));
            StepMap.Step now = from == null || to == null || was.beside ? null : board.steps.known(from).stream().filter(step -> step.to == to && !step.beside).findFirst().orElse(null);
            if (now == null) {
                continue;
            }
            look.nearer = nearer(now);
            looks.put(now, look);
            look.lands.replaceAll(landing -> lands(landing, from, to));
            if (!look.lands.isEmpty()) {
                now.lands(look.least());
                springs(now, look);
            } else if (look.level > 0) {
                now.doubts(doubts(look.level - 1), look.speed);
            }
        }
        changed = true;
        idle = false;
        reach = null;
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

    Ahead next() {
        if (reach == null || changed && !idle || idle && System.nanoTime() - plannedAt > plannedTook / SHARE) {
            long now = System.nanoTime();
            plans();
            plannedAt = System.nanoTime();
            plannedTook = plannedAt - now;
            changed = false;
            idle = false;
        }
        if (idle) {
            return null;
        }
        Ahead real = plan.isEmpty() ? null : real(plan.get(0));
        if (real != null) {
            return real;
        }
        Look before = null;
        double tick = front.tick;
        for (StepMap.Step step : plan) {
            Look look = look(step);
            if (opens(step, look)) {
                StepArrival from = from(step, before, look, (int) tick);
                if (from != null) {
                    look.busy = true;
                    look.tries++;
                    return new Ahead(step, from, look, look.level, false);
                }
            }
            tick += step.cost() < DOUBTS[0] ? step.cost() : step.ticks;
            before = look;
        }
        Ahead more = more();
        idle = more == null;
        return more;
    }

    private static double seconds(int level) {
        return SECONDS[Math.min(level, SECONDS.length - 1)];
    }

    private static double doubts(int level) {
        return DOUBTS[Math.min(level, DOUBTS.length - 1)] * Math.max(1, level - DOUBTS.length + 2);
    }

    private Ahead more() {
        Look before = null;
        for (StepMap.Step step : plan) {
            Look look = look(step);
            if (look.lands.isEmpty() && !step.landed()) {
                StepArrival from = look.level == 0 || look.more * CREW >= board.workers() ? null : from(step, before, look, front.tick);
                if (from == null) {
                    return null;
                }
                look.tries++;
                look.more++;
                return new Ahead(step, from, look, look.level, true);
            }
            before = look;
        }
        return null;
    }

    private Ahead real(StepMap.Step step) {
        Look look = look(step);
        if (look.lands.isEmpty() || look.more * REAL >= board.workers()) {
            return null;
        }
        StepArrival from = board.there(step.from).stream().filter(at -> look.asked.getOrDefault(at, 0) < SECONDS.length && (!StepBounces.springs(step.from) || step.carried(at.player.motionY)))
                .min(Comparator.<StepArrival>comparingInt(at -> look.asked.getOrDefault(at, 0)).thenComparingInt(at -> at.tick)).orElse(null);
        if (from == null) {
            return null;
        }
        look.more++;
        return new Ahead(step, from, look, Math.max(look.won, look.asked.merge(from, 1, Integer::sum) - 1), true);
    }

    private static boolean opens(StepMap.Step step, Look look) {
        if (look.busy || look.level >= LEVELS) {
            return false;
        }
        return look.lands.isEmpty() ? !step.landed() : StepBounces.springs(step.to) && look.level < STRONGER && look.strongest() < step.bounce - StepMap.STRONGER;
    }

    private double risks(StepMap.Step step) {
        if (step.landed()) {
            return 0.0;
        }
        Look look = look(step);
        if (look.nearer != step && look(look.nearer).level != look.doubted) {
            look.doubted = look(look.nearer).level;
            look.nearer = nearer(step);
        }
        if (look.nearer != step) {
            return look.nearer.cost() + risks(look.nearer) - look.nearer.ticks;
        }
        double risk = look.level > 0 ? 0.0 : RISKS[Math.min(RISKS.length - 1, step.ticks / RISK_TICKS)];
        return look.busy && look.level < LEVELS ? doubts(look.level) : risk;
    }

    private Look look(StepMap.Step step) {
        Look out = looks.get(step);
        if (out == null) {
            out = new Look();
            out.nearer = nearer(step);
            looks.put(step, out);
        }
        return out;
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
        if (parts.isEmpty()) {
            board.map.nodes.stream().filter(StepLand.Node::stands).forEach(node -> parts.computeIfAbsent(node.part, k -> new ArrayList<StepLand.Node>()).add(node));
        }
        for (StepLand.Node node : parts.get(step.from.part)) {
            for (StepMap.Step other : board.steps.known(node)) {
                if (other.to == step.to && !other.beside && other.doors.isEmpty() && other.ticks + WALKS < step.ticks && (out == step || other.cost() < out.cost())) {
                    out = other;
                }
            }
        }
        return out;
    }

    double left(StepLand.Node node, double speed) {
        return StepBounces.springs(node) ? board.steps.known(node).stream().filter(step -> step.carried(speed)).mapToDouble(step -> ends(step, speed)).min().orElse(StepMap.NEVER) : reach.left(node);
    }

    double ends(StepMap.Step step, double speed) {
        return step.cost(speed) + risks(step) + board.steps.ends(step, reach);
    }

    private StepArrival from(StepMap.Step step, Look before, Look look, int tick) {
        List<StepArrival> known = new ArrayList<StepArrival>(board.there(step.from));
        if (before != null) {
            before.lands.stream().filter(landing -> landing.node == step.from).forEach(known::add);
        }
        boolean stands = step.from.stands() && !StepBounces.springs(step.from);
        if (stands && (known.isEmpty() || look.level == STANDING)) {
            return stands(step.from, step.to, tick, look.level == STANDING);
        }
        return known.isEmpty() ? null : known.get(look.tries % known.size());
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
        FastPlayer p = new FastPlayer();
        FastPlayer own = board.task.origin();
        p.speed = own.speed;
        p.slowness = own.slowness;
        p.jumpBoost = own.jumpBoost;
        p.yaw = own.yaw;
        p.posX = (on[0] + on[1]) / 2.0;
        p.posY = node.height;
        p.posZ = (on[2] + on[3]) / 2.0;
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
            out.worlds = new StepWorlds(board.map.doors.opened(node.door), null, 0);
        }
        return out;
    }

    private void plans() {
        reach = board.steps.reach(null, this::risks);
        front = board.front();
        plan = new ArrayList<StepMap.Step>();
        StepLand.Node at = front.node;
        double vy = front.player.motionY;
        while (!at.aim && plan.size() < MOST_STEPS) {
            StepMap.Step next = null;
            double least = StepMap.NEVER;
            for (StepMap.Step step : board.steps.from(at)) {
                if (step.beside || StepBounces.springs(at) && !step.carried(vy)) {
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
                return;
            }
            plan.add(next);
            Look look = looks.get(next);
            vy = look == null || look.lands.isEmpty() || opens(next, look) ? next.bounce : look.strongest();
            at = next.to;
        }
    }

    void search(StepSearch steps, Ahead ahead) {
        List<StepArrival> landings = new ArrayList<StepArrival>();
        try {
            if (ahead.step.doors.isEmpty()) {
                jumps(steps, ahead, landings);
            } else {
                presses(ahead, landings);
            }
        } finally {
            synchronized (board) {
                ends(ahead, landings);
            }
            board.steps.respread();
        }
    }

    private void presses(Ahead ahead, List<StepArrival> landings) {
        int most = StepPresses.ROUNDS / SECONDS.length;
        for (int round = ahead.level % SECONDS.length * most; round < (ahead.level % SECONDS.length + 1) * most && landings.isEmpty(); round++) {
            StepArrival landing = board.presses.lands(ahead.from, ahead.step, round);
            if (landing != null) {
                landings.add(landing);
            }
        }
    }

    private static void jumps(StepSearch steps, Ahead ahead, List<StepArrival> landings) {
        StepMap.Step step = ahead.step;
        double springs = !StepBounces.springs(step.to) ? Double.NEGATIVE_INFINITY : ahead.look.lands.isEmpty() ? SPRINGS * step.bounce : ahead.look.strongest() + StepMap.STRONGER;
        long nanos = (long) (seconds(ahead.level) * 1.0e9);
        boolean together = StepBounces.springs(step.from) ? ahead.level > 0 && steps.bounces(ahead.from, step, nanos, ahead.level - 1, landings)
                : ahead.level > STANDING && steps.together(ahead.from, step, nanos, landings);
        if (ahead.level == 0 && steps.dives(ahead.from, step, landings)) {
            return;
        }
        if (!together || landings.isEmpty()) {
            steps.tries(ahead.from, step, steps.goal(step), Integer.MAX_VALUE, nanos, springs, landings);
        }
    }

    private void ends(Ahead ahead, List<StepArrival> landings) {
        Look look = ahead.look;
        changed = true;
        if (ahead.more) {
            look.more--;
            if (landings.isEmpty()) {
                return;
            }
            if (!look.lands.isEmpty()) {
                landings.stream().filter(landing -> !landing.guessed).forEach(board::takes);
                return;
            }
        } else {
            look.busy = false;
        }
        if (!landings.isEmpty()) {
            look.won = look.lands.isEmpty() ? look.level : look.won;
            look.level = Math.max(1, look.lands.isEmpty() ? look.level : look.level + 1);
            look.lands.addAll(landings);
            landings.stream().filter(landing -> !landing.guessed).forEach(board::takes);
            ahead.step.lands(look.least());
            springs(ahead.step, look);
            return;
        }
        if (!look.lands.isEmpty()) {
            look.level++;
            springs(ahead.step, look);
            return;
        }
        boolean hangs = !ahead.step.from.stands() || StepBounces.springs(ahead.step.from);
        if (!hangs || look.tries % GUESSES == 0) {
            look.speed = Math.max(look.level == 0 ? Double.NEGATIVE_INFINITY : look.speed, ahead.from.player.motionY);
            ahead.step.doubts(doubts(look.level), ahead.from.player.motionY);
            look.level++;
        }
    }

    private static void springs(StepMap.Step step, Look look) {
        if (StepBounces.springs(step.to) && look.level >= STRONGER) {
            step.springs(look.strongest());
        }
    }

    static boolean far(StepMap steps, StepLand map) {
        return map.leads() && steps.left(map.start) >= FAR;
    }
}
