package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class StepVoyage {

    private static final double WEIGHT = 1.3;
    private static final double PER_VISIT = 20.0;
    private static final double PER_FAIL = 6.0;
    private static final double PER_THROWN = 40.0;
    private static final int AHEAD = 4;
    private static final int MOST_SKIPS = 6;
    private static final int LONGEST_BACK = 60;
    private static final double FIRST = 0.15;
    private static final double LEAST_PRESS = 1.0;
    private static final double LONGER = 1.8;
    private static final double LONGEST = 4.0;
    private static final double PER_TRIAL = 0.5;
    private static final int WANTED = 3;
    private static final int MOST_WANTED = 7;
    private static final double APART = 0.03;
    private static final double SAME_SPEED = 0.01;
    private static final double SAME_RISE = 0.02;
    private static final long IDLE_NANOS = 5_000_000L;
    private static final int DEEPEST = 4;
    private static final int DEEPER = 6;
    private static final int MOST_BACK = 3;
    private static final int ON_THE_WAY = 1;
    private static final double FALLS = 6.0;
    private static final double SECOND = 1.0e9;

    private static final class Stand {
        private final StepArrival at;
        private int fails;
        private int thrown;
        private int threw;
        private int visited;
        private double rank;
        private List<StepMap.Step> way;
        private int cost;
        private int ranked = -1;
        private int guessed = -1;
        private boolean busy;

        private Stand(StepArrival at) {
            this.at = at;
        }
    }

    private final StepBoard board;
    private final StepVoyagePlan plan;
    private final BooleanSupplier over;
    private final Consumer<StepArrival> landed;
    private final Consumer<StepMap.Step> refused;
    private final boolean first;
    private volatile int made;
    private volatile int dropped;
    private final List<Stand> stands = new ArrayList<Stand>();
    private final Map<StepArrival, Stand> known = new ConcurrentHashMap<StepArrival, Stand>();
    private final Map<Integer, Integer> visits = new ConcurrentHashMap<Integer, Integer>();
    private final Set<Long> asking = ConcurrentHashMap.newKeySet();

    StepVoyage(StepBoard board, BooleanSupplier over, Consumer<StepArrival> landed) {
        this(board, new StepVoyagePlan(board), board.start, over, landed, step -> { });
    }

    StepVoyage(StepBoard board, StepVoyagePlan plan, StepArrival from, BooleanSupplier over, Consumer<StepArrival> landed, Consumer<StepMap.Step> refused) {
        this.refused = refused;
        this.board = board;
        this.over = over;
        this.landed = landed;
        this.plan = plan;
        this.first = from == board.start;
        adds(from);
    }

    void flies() {
        StepSearch steps = new StepSearch(board);
        StepVoyageAsks asks = new StepVoyageAsks(board, steps, over);
        while (!over.getAsBoolean()) {
            if (!flies(steps, asks)) {
                LockSupport.parkNanos(IDLE_NANOS);
            }
        }
    }

    boolean flies(StepSearch steps, StepVoyageAsks asks) {
        Stand next = next();
        if (next == null) {
            return false;
        }
        if (next.fails == 0) {
            visits.merge(next.at.node.part, 1, Integer::sum);
        }
        long began = StepClock.nanos();
        int had = made;
        List<StepMap.Step> way = next.way;
        boolean judged = false;
        long judging = 0L;
        try {
            if (next.fails == 0 && plain(next.way.get(0)) && throwsOn(next, StepBeam.THROWS)) {
                judged = true;
                next.fails++;
                ranks(next);
            } else {
                long since = StepClock.nanos();
                judged = judges(asks, next.way);
                judging = StepClock.nanos() - since;
                if (judged) {
                    flies(steps, next);
                    ranks(next);
                }
            }
        } finally {
            StringBuilder line = new StringBuilder();
            way.stream().limit(4).forEach(step -> line.append(" > ").append(StepRoad.at(step.to)).append(plain(step) ? "" : "~"));
            StepRoad.says("FLIGHT %s tick %d%s%s, %s, judged %.2f s, flown %.2f s, %d landings, %d fails, left %d%s", StepRoad.at(next.at.node), next.at.tick, line, next.at.before == null ? "" : String.format(java.util.Locale.ROOT, " (from %s, v %.2f %.2f %.2f)", StepRoad.at(next.at.before.node), next.at.player.motionX, next.at.player.motionY, next.at.player.motionZ), judged ? "flown" : "NO", judging / 1.0e9, (StepClock.nanos() - began - judging) / 1.0e9, made - had, next.fails, next.cost, next.cost > 3500 ? plan.dear(next.at, way) : "");
            synchronized (stands) {
                next.busy = false;
            }
        }
        return true;
    }


    private boolean judges(StepVoyageAsks asks, List<StepMap.Step> way) {
        for (StepMap.Step step : way.subList(0, Math.min(AHEAD + 1, way.size()))) {
            if (plan.judged(step) != null || plan.doubts(step) > 0 || !asking.add(StepVoyagePlan.asked(step))) {
                continue;
            }
            try {
                if (asks.lands(step, 0)) {
                    plan.judges(step, true);
                    continue;
                }
                plan.raises(step);
                return false;
            } finally {
                asking.remove(StepVoyagePlan.asked(step));
            }
        }
        return true;
    }

    static final long[][] COUNTS = new long[7][3];

    private static boolean counts(int kind, long since, boolean lands) {
        synchronized (COUNTS) {
            COUNTS[kind][0]++;
            COUNTS[kind][1] += lands ? 1 : 0;
            COUNTS[kind][2] += (StepClock.nanos() - since) / 1_000_000L;
        }
        return lands;
    }

    private void flies(StepSearch steps, Stand stand) {
        long since = StepClock.nanos();
        StepMap.Step first = stand.way.get(0);
        boolean lands = plain(first) ? jumps(steps, stand) : tries(steps, stand, first, 2.0 * PER_TRIAL + stand.fails);
        stand.fails++;
        if (!lands && !plain(first)) {
            plan.misses(before(stand.at), first, StepClock.nanos() - since);
        }
    }

    private boolean jumps(StepSearch steps, Stand stand) {
        long since = StepClock.nanos();
        StepMap.Step first = stand.way.get(0);
        boolean falls = first.edge.height - first.to.height > FALLS;
        List<StepLand.Node> nodes = nodes(stand);
        long nanos = (long) (SECOND * Math.min(LONGEST, FIRST * Math.pow(LONGER, stand.fails)));
        int skips = Math.min(stand.fails, MOST_SKIPS);
        int missed = 1;
        while (missed < nodes.size() - 1 && chains(stand.at, nodes.subList(0, missed + 1), nanos / 2L, skips)) {
            missed++;
        }
        if (counts(1, since, missed > 1)) {
            tires(stand, nodes.get(missed), StepClock.nanos() - since);
            return true;
        }
        long next = StepClock.nanos();
        if (falls && counts(2, next, tries(steps, stand, first, nanos / SECOND))) {
            return true;
        }
        next = StepClock.nanos();
        if (counts(3, next, rewinds(stand, nanos))) {
            return true;
        }
        next = StepClock.nanos();
        if (!falls && counts(4, next, tries(steps, stand, first, nanos / SECOND))) {
            return true;
        }
        next = StepClock.nanos();
        if (counts(5, next, back(stand.at, nodes.subList(0, missed + 1), nanos, skips))) {
            return true;
        }
        tires(stand, nodes.get(missed), StepClock.nanos() - since);
        return false;
    }

    private boolean throwsOn(Stand stand, int most) {
        List<StepLand.Node> nodes = nodes(stand);
        long since = StepClock.nanos();
        int got = beams(stand.at, nodes, most, 0);
        boolean further = got > stand.thrown;
        stand.thrown = Math.max(stand.thrown, got);
        if (got > 0 && got < nodes.size() - 1) {
            tires(stand, nodes.get(got + 1), StepClock.nanos() - since);
        }
        return further;
    }

    private boolean rewinds(Stand stand, long nanos) {
        List<StepArrival> starts = new ArrayList<StepArrival>(Collections.singletonList(stand.at));
        for (StepArrival at = stand.at; starts.size() <= MOST_BACK && at.before != null && at.clicks.isEmpty() && at.worlds == at.before.worlds && StepBeam.asks(at.before.node, at.node); at = at.before) {
            starts.add(at.before);
        }
        List<StepLand.Node> ahead = nodes(stand);
        StepClock clock = StepClock.after(nanos);
        for (int round = 0; !clock.over() && !over.getAsBoolean(); round++) {
            int back = round % starts.size();
            List<StepLand.Node> line = new ArrayList<StepLand.Node>(ahead);
            for (int i = 1; i <= back; i++) {
                line.add(0, starts.get(i).node);
            }
            int least = back + (back == 0 ? stand.thrown : 0);
            if (beams(starts.get(back), line, StepBeam.THROWS * DEEPER + stand.threw++, least) > least) {
                stand.thrown = Math.max(1, stand.thrown);
                return true;
            }
        }
        return false;
    }

    private int beams(StepArrival from, List<StepLand.Node> nodes, int most, int least) {
        StepBeam beam = new StepBeam(board.worlds(from).at(from.tick), over);
        beam.flies(from, nodes, most);
        if (beam.levels.size() <= least) {
            return beam.levels.size();
        }
        for (int i = 0; i < beam.levels.size(); i++) {
            List<StepArrival> all = beam.levels.get(i);
            int kept = i == beam.levels.size() - 1 ? DEEPEST : ON_THE_WAY;
            for (int j = 0; j < kept && j < all.size(); j++) {
                adds(all.get(j * all.size() / Math.min(kept, all.size())));
            }
        }
        return beam.levels.size();
    }

    private void tires(Stand stand, StepLand.Node to, long nanos) {
        int at = 0;
        while (stand.way.get(at).to != to) {
            at++;
        }
        plan.misses(at == 0 ? before(stand.at) : stand.way.get(at - 1).from.id, stand.way.get(at), nanos);
    }

    private static int before(StepArrival at) {
        return at.before == null ? -1 : at.before.node.id;
    }

    private static List<StepLand.Node> nodes(Stand stand) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>(Collections.singletonList(stand.at.node));
        for (int i = 0; i < Math.min(AHEAD, stand.way.size()) && plain(stand.way.get(i)); i++) {
            out.add(stand.way.get(i).to);
        }
        for (int i = out.size() - 2; i > 0; i--) {
            if (climbs(out.get(i), out.get(i + 1))) {
                out.remove(i);
            }
        }
        return out;
    }

    private static boolean climbs(StepLand.Node from, StepLand.Node to) {
        return from.hangs() && to.hangs() && from.x == to.x && from.z == to.z && to.height > from.height;
    }

    private static boolean plain(StepMap.Step step) {
        return step.doors.isEmpty() && !step.swims && (step.to.stands() || step.to.hangs());
    }

    private boolean back(StepArrival at, List<StepLand.Node> nodes, long nanos, int skips) {
        if (at.before == null || !at.clicks.isEmpty() || at.worlds != at.before.worlds || at.tick - at.before.tick > LONGEST_BACK) {
            return false;
        }
        List<StepLand.Node> line = new ArrayList<StepLand.Node>(nodes);
        line.add(0, at.before.node);
        return chains(at.before, line, nanos, skips);
    }

    private boolean tries(StepSearch steps, Stand stand, StepMap.Step step, double seconds) {
        if (!step.doors.isEmpty()) {
            StepArrival at = board.presses.landsAgain(steps, stand.at, step, stand.fails, (long) (Math.max(LEAST_PRESS, seconds) * SECOND));
            return at != null && adds(at);
        }
        int most = Math.min(MOST_WANTED, Math.max(plain(step) ? 1 : WANTED, (int) seconds));
        boolean out = false;
        for (StepArrival at : steps.lands(stand.at, step, most, (long) (seconds * SECOND), over)) {
            out |= adds(at);
        }
        return out;
    }

    private boolean chains(StepArrival from, List<StepLand.Node> line, long nanos, int skips) {
        if (line.get(line.size() - 1).part == from.node.part) {
            return false;
        }
        StepClock clock = StepClock.after(nanos);
        List<HopGoal> places = new ArrayList<HopGoal>();
        line.forEach(node -> places.add(goal(board, node)));
        List<StepArrival> out = new ArrayList<StepArrival>();
        int[] skipped = {0};
        HopChain.lands(board.scenes, board.worlds(from).at(from.tick), from.player.copy(), places, () -> over.getAsBoolean() || clock.over(), (keys, yaws, end) -> {
            out.clear();
            out.addAll(landings(from, line, places, keys.clone(), yaws.clone()));
            return skipped[0]++ >= skips;
        });
        out.forEach(this::adds);
        return !out.isEmpty();
    }

    static HopGoal goal(StepBoard board, StepLand.Node node) {
        return node.aim ? StepTrial.on(board.task.goal, node) : board.back.goal(node);
    }

    private List<StepArrival> landings(StepArrival from, List<StepLand.Node> line, List<HopGoal> places, int[] keys, float[] yaws) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepWorlds worlds = board.worlds(from);
        FastPlayer player = from.player.copy();
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        StepArrival at = from;
        int since = 0;
        int last = line.size() - 1;
        for (int i = 0; i < keys.length; i++) {
            worlds.tick(movement, player, from.tick + i, keys[i], yaws[i]);
            int next = out.size() + 1;
            boolean ends = i == keys.length - 1;
            if (ends && next < last) {
                return Collections.singletonList(new StepArrival(from, line.get(last), player, keys, yaws));
            }
            if (ends || next < last && places.get(next).reached(player, worlds.at(from.tick + i + 1))) {
                at = new StepArrival(at, line.get(next), player.copy(), Arrays.copyOfRange(keys, since, i + 1), Arrays.copyOfRange(yaws, since, i + 1));
                out.add(at);
                since = i + 1;
            }
        }
        return out;
    }

    void meets(StepArrival at) {
        if (!isKnown(at)) {
            stands(at);
        }
    }

    private boolean isKnown(StepArrival at) {
        synchronized (stands) {
            return stands.stream().anyMatch(stand -> covers(stand.at, at));
        }
    }

    private boolean adds(StepArrival at) {
        if (at.before != null) {
            plan.lands(at);
        }
        if (isKnown(at)) {
            return false;
        }
        if (at.before != null) {
            if (first) {
                board.takes(at);
            }
            landed.accept(at);
        }
        stands(at);
        return true;
    }

    private void stands(StepArrival at) {
        made++;
        Stand stand = new Stand(at);
        known.put(at, stand);
        ranks(stand);
        synchronized (stands) {
            stands.add(stand);
        }
    }

    private static boolean covers(StepArrival one, StepArrival other) {
        FastPlayer a = one.player;
        FastPlayer b = other.player;
        return one.node.part == other.node.part && one.tick <= other.tick && Math.hypot(a.posX - b.posX, a.posZ - b.posZ) < APART
                && Math.hypot(a.motionX - b.motionX, a.motionZ - b.motionZ) < SAME_SPEED && Math.abs(a.motionY - b.motionY) < SAME_RISE;
    }

    private void cheapens() {
        int now = plan.dropped();
        if (now == dropped) {
            return;
        }
        dropped = now;
        List<Stand> all;
        synchronized (stands) {
            all = new ArrayList<Stand>(stands);
        }
        for (Stand stand : all) {
            double least = rank(stand, plan.left(stand.at));
            synchronized (stands) {
                if (!stand.busy && least < stand.rank) {
                    stand.rank = least;
                    stand.ranked = -1;
                    stand.way = null;
                }
            }
        }
    }

    private Stand next() {
        cheapens();
        while (!over.getAsBoolean()) {
            Stand best;
            synchronized (stands) {
                best = stands.stream().filter(stand -> !stand.busy && stand.rank < StepVoyagePlan.NEVER).min((a, b) -> Double.compare(a.rank, b.rank)).orElse(null);
                if (best == null) {
                    return null;
                }
                best.busy = true;
            }
            if (best.ranked == plan.version() && best.visited == visited(best) || ranksSame(best)) {
                return best;
            }
            synchronized (stands) {
                best.busy = false;
            }
        }
        return null;
    }

    private boolean ranksSame(Stand stand) {
        double had = stand.rank;
        int now = plan.version();
        if (stand.guessed != now) {
            stand.guessed = now;
            double least = rank(stand, plan.left(stand.at));
            if (least > had) {
                stand.rank = least;
                return false;
            }
        }
        ranks(stand);
        return stand.way != null && stand.rank <= had + SAME_SPEED;
    }

    private int visited(Stand stand) {
        return visits.getOrDefault(stand.at.node.part, 0);
    }

    private double rank(Stand stand, int left) {
        return left >= StepVoyagePlan.NEVER ? StepVoyagePlan.NEVER : stand.at.tick + WEIGHT * left + PER_FAIL * stand.fails * (stand.fails + 1) + PER_THROWN * stand.thrown + (stand.fails > 0 ? 0.0 : PER_VISIT * visited(stand));
    }

    private void ranks(Stand stand) {
        int now = plan.version();
        List<StepMap.Step> way = stand.way == null ? inherits(stand) : stand.way;
        int cost = way == null ? 0 : plan.cost(stand.at, way);
        if (way == null || stand.way != null && cost > stand.cost) {
            way = plan.way(stand.at);
            cost = way == null ? StepVoyagePlan.NEVER : plan.cost(stand.at, way);
        }
        stand.way = way;
        stand.cost = cost;
        stand.visited = visited(stand);
        stand.ranked = now;
        stand.guessed = now;
        stand.rank = rank(stand, cost);
    }

    private List<StepMap.Step> inherits(Stand stand) {
        StepArrival before = stand.at.before;
        Stand from = before == null || stand.at.node.bounce > 0.0 ? null : known.get(before);
        List<StepMap.Step> way = from == null ? null : from.way;
        boolean goesOn = way != null && way.size() > 1 && way.get(0).to == stand.at.node && plan.cost(before, way) <= from.cost;
        return goesOn ? way.subList(1, way.size()) : null;
    }
}
