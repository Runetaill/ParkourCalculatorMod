package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

final class StepVoyage {

    private static final double WEIGHT = 1.3;
    private static final double PER_VISIT = 8.0;
    private static final double PER_LANDED = 30.0;
    private static final double PER_FAIL = 6.0;
    private static final int HOPES = 6;
    private static final int APPEALS = 2;
    private static final int DEEP = 2;
    private static final int MOST_LEVEL = 5;
    private static final double PER_LEVEL = 0.3;
    private static final int PADDLES = 4_000;
    private static final int MOST_SWIMS = 400;
    private static final int FEW = 4;
    private static final int SWIMS = 5;
    private static final int AHEAD = 4;
    private static final int MOST_SKIPS = 6;
    private static final int LONGEST_BACK = 60;
    private static final double FIRST = 0.15;
    private static final double LEAST_PRESS = 1.0;
    private static final double LONGER = 1.6;
    private static final double PER_TRIAL = 0.5;
    private static final int WANTED = 3;
    private static final int MOST_WANTED = 7;
    private static final double APART = 0.03;
    private static final double SAME_SPEED = 0.01;
    private static final double SAME_RISE = 0.02;
    private static final long IDLE_NANOS = 5_000_000L;
    private static final int DEEPEST = 4;
    private static final int MOST_BACK = 3;
    private static final int ON_THE_WAY = 1;
    private static final double SECOND = 1.0e9;

    private static final class Stand {
        private final StepArrival at;
        private int fails;
        private int landings;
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
    private final boolean first;
    private volatile int made;
    private volatile int dropped;
    private final List<Stand> stands = new ArrayList<Stand>();
    private final Map<StepArrival, Stand> known = new ConcurrentHashMap<StepArrival, Stand>();
    private final Map<Integer, Integer> visits = new ConcurrentHashMap<Integer, Integer>();
    private final Set<Long> asking = ConcurrentHashMap.newKeySet();

    StepVoyage(StepBoard board, BooleanSupplier over, Consumer<StepArrival> landed) {
        this(board, new StepVoyagePlan(board), board.start, over, landed);
    }

    StepVoyage(StepBoard board, StepVoyagePlan plan, StepArrival from, BooleanSupplier over, Consumer<StepArrival> landed) {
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
        long began = StepClock.nanos();
        int had = made;
        List<StepMap.Step> way = next.way;
        boolean judged = false;
        long judging = 0L;
        try {
            judged = !hopes(asks, next.at) && judges(asks, next);
            judging = StepClock.nanos() - began;
            if (judged) {
                flies(steps, next);
            }
            ranks(next);
        } finally {
            StringBuilder line = new StringBuilder();
            way.stream().limit(4).forEach(step -> line.append(" > ").append(StepRoad.at(step.to)).append(plain(step) ? "" : "~"));
            StepRoad.says("FLIGHT %s tick %d%s%s, %s, judged %.2f s, flown %.2f s, %d landings, %d fails, left %d%s", StepRoad.at(next.at.node), next.at.tick, line, next.at.before == null ? "" : String.format(Locale.ROOT, " (from %s, v %.2f %.2f %.2f)", StepRoad.at(next.at.before.node), next.at.player.motionX, next.at.player.motionY, next.at.player.motionZ), judged ? "flown" : "NO", judging / 1.0e9, (StepClock.nanos() - began - judging) / 1.0e9, made - had, next.fails, next.cost, next.cost > 3500 ? plan.dear(next.at, way) : "");
            synchronized (stands) {
                next.busy = false;
            }
        }
        return true;
    }

    private boolean hopes(StepVoyageAsks asks, StepArrival at) {
        if (!plan.wantsHope()) {
            return false;
        }
        boolean asked = false;
        for (int round = 0; round < HOPES && !over.getAsBoolean(); round++) {
            boolean any = false;
            StepMap.Step before = came(at);
            for (StepMap.Step step : plan.hopes(at)) {
                any |= plan.doubts(step) == 1 && asks(asks, step, 1);
                Integer paired = before == null ? null : plan.paired(before, step);
                any |= paired != null && paired == 1 && asks(asks, before, step, 1);
                before = step;
            }
            asked |= any;
            if (!any) {
                break;
            }
        }
        return asked;
    }

    private boolean asks(StepVoyageAsks asks, StepMap.Step step, int look) {
        if (!asking.add(StepVoyagePlan.asked(step))) {
            return false;
        }
        try {
            boolean lands = asks.lands(step, look);
            if (over.getAsBoolean()) {
                return true;
            }
            if (lands) {
                plan.judges(step, true);
            } else {
                plan.raises(step);
            }
            return true;
        } finally {
            asking.remove(StepVoyagePlan.asked(step));
        }
    }

    private boolean asks(StepVoyageAsks asks, StepMap.Step first, StepMap.Step next, int look) {
        long key = ~StepVoyagePlan.paired(first.from.id, next);
        if (!asking.add(key)) {
            return false;
        }
        try {
            plan.pairs(first, next, asks.lands(first, next, look));
            return true;
        } finally {
            asking.remove(key);
        }
    }

    private StepMap.Step came(StepArrival at) {
        return at.before == null || !at.clicks.isEmpty() || at.worlds != at.before.worlds ? null : plan.step(at.before.node, at.node);
    }

    private boolean judges(StepVoyageAsks asks, Stand stand) {
        List<StepMap.Step> way = stand.way;
        boolean again = false;
        StepMap.Step before = came(stand.at);
        for (StepMap.Step step : way) {
            int doubts = plan.doubts(step);
            again |= doubts > 0 && doubts <= APPEALS && asks(asks, step, doubts);
            Integer paired = before == null ? null : plan.paired(before, step);
            again |= paired != null && paired > 0 && paired <= APPEALS && asks(asks, before, step, paired);
            before = step;
        }
        if (again) {
            return false;
        }
        for (StepMap.Step step : way.subList(0, Math.min(AHEAD + 1, way.size()))) {
            if (plan.judged(step) == null && plan.doubts(step) == 0 && step.doors.isEmpty() && asks(asks, step, 0) && plan.doubts(step) > 0) {
                return false;
            }
        }
        before = came(stand.at);
        for (StepMap.Step step : way.subList(0, Math.min(AHEAD, way.size()))) {
            if (before != null && StepVoyageAsks.dry(before) && StepVoyageAsks.dry(step) && !step.to.aim && plan.paired(before, step) == null && asks(asks, before, step, 0) && plan.paired(before, step) > 0) {
                return false;
            }
            before = step;
        }
        return true;
    }

    private void flies(StepSearch steps, Stand stand) {
        long since = StepClock.nanos();
        StepMap.Step first = stand.way.get(0);
        int had = plan.times(first);
        int level = Math.max(Math.min(stand.fails, stand.fails - stand.landings + 1), had == 0 ? 0 : Math.min(MOST_LEVEL, (int) (Math.log(1.0 + had / 2.0) / Math.log(2.0))));
        visits.merge(stand.at.node.part, 1, Integer::sum);
        boolean lands;
        if (!first.doors.isEmpty()) {
            lands = tries(steps, stand, first, 2.0 * PER_TRIAL + stand.fails);
        } else if (!plain(first)) {
            lands = swims(stand, level) || level >= DEEP && tries(steps, stand, first, PER_TRIAL * level);
        } else {
            lands = jumps(steps, stand, level);
        }
        stand.fails++;
        if (lands) {
            stand.landings++;
        } else {
            plan.misses(before(stand.at), first, StepClock.nanos() - since);
        }
    }

    private boolean swims(Stand stand, int level) {
        int at = 0;
        while (stand.way.get(at).to.boosts() && at + 1 < stand.way.size() && stand.way.get(at + 1).doors.isEmpty()) {
            at++;
        }
        StepLand.Node to = stand.way.get(at).to;
        if (to.boosts() || !stand.way.get(at).doors.isEmpty()) {
            return false;
        }
        StepArrival from = stand.at;
        FastWorld world = board.worlds(from).at(from.tick);
        List<FastPlayer> starts = Collections.singletonList(from.player);
        long seed = Double.doubleToLongBits(from.player.posX) * 31L + from.tick * 7919L + level;
        int most = PADDLES << Math.min(level, MOST_LEVEL);
        HopGoal goal = goal(board, to);
        Map<List<Long>, StepArrival> got = new HashMap<List<Long>, StepArrival>();
        if ((from.node.stands() || from.node.hangs()) && !to.stands() && !to.hangs()) {
            new StepToss(world, from.player, from.node, to).into(goal).from(starts, seed).gathers(most, most, over, (start, end, keys, yaws) -> {
                keeps(got, new StepArrival(from, to, end.copy(), keys, yaws));
                return -StepToss.LATE * keys.length;
            });
        }
        if (got.size() < FEW) {
            int[] landings = {0};
            new StepPaddle(world, starts, to, goal, seed).gathers(most, over, (start, end, keys, yaws) -> {
                keeps(got, new StepArrival(from, to, end, keys, yaws));
                return landings[0]++ > MOST_SWIMS;
            });
        }
        List<StepArrival> all = new ArrayList<StepArrival>(got.values());
        all.sort(Comparator.comparingInt((StepArrival one) -> one.tick));
        some(all, SWIMS).forEach(this::adds);
        return !all.isEmpty();
    }

    private static void keeps(Map<List<Long>, StepArrival> got, StepArrival at) {
        got.merge(StepBeam.place(at.player), at, (old, now) -> old.tick <= now.tick ? old : now);
    }

    private static List<StepArrival> some(List<StepArrival> all, int most) {
        if (all.size() <= most) {
            return all;
        }
        List<StepArrival> out = new ArrayList<StepArrival>();
        for (int i = 0; i < most; i++) {
            out.add(all.get(i * (all.size() - 1) / Math.max(1, most - 1)));
        }
        return out;
    }

    private boolean jumps(StepSearch steps, Stand stand, int level) {
        List<StepLand.Node> nodes = nodes(stand);
        int most = StepBeam.THROWS << Math.min(level, MOST_LEVEL);
        if (beams(stand.at, nodes, most, 0) > 0) {
            return true;
        }
        List<StepLand.Node> line = new ArrayList<StepLand.Node>(nodes.subList(0, 2));
        StepArrival at = stand.at;
        for (int back = 1; back <= MOST_BACK && level > 0 && goesBack(at) && stand.at.tick - at.before.tick <= LONGEST_BACK && StepBeam.asks(at.before.node, at.node); back++) {
            at = at.before;
            line.add(0, at.node);
            if (beams(at, line, 2 * most, back) > back) {
                return true;
            }
        }
        if (level < DEEP) {
            return false;
        }
        long nanos = (long) (SECOND * FIRST * Math.pow(LONGER, Math.min(level, MOST_SKIPS)));
        line = new ArrayList<StepLand.Node>(nodes.subList(0, 2));
        at = stand.at;
        for (int back = 0; back < MOST_BACK; back++) {
            if (chains(at, line, nanos, Math.min(level, MOST_SKIPS))) {
                return true;
            }
            if (!goesBack(at)) {
                break;
            }
            at = at.before;
            line.add(0, at.node);
        }
        return tries(steps, stand, stand.way.get(0), PER_LEVEL * (1 + level - DEEP));
    }

    private static boolean goesBack(StepArrival at) {
        return at.before != null && at.clicks.isEmpty() && at.worlds == at.before.worlds;
    }

    private int beams(StepArrival from, List<StepLand.Node> nodes, int most, int least) {
        StepBeam beam = new StepBeam(board.worlds(from).at(from.tick), over, node -> goal(board, node));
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
        return node.aim ? StepTrial.on(board.task.goal, node) : node.dips() ? StepTrial.dip(StepGoals.on(node), node) : board.back.goal(node);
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
        return left >= StepVoyagePlan.NEVER ? StepVoyagePlan.NEVER : stand.at.tick + WEIGHT * left + PER_FAIL * stand.fails * (stand.fails + 1) + PER_LANDED * stand.landings * (stand.landings + 1) + (stand.fails > 0 ? 0.0 : PER_VISIT * visited(stand));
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
