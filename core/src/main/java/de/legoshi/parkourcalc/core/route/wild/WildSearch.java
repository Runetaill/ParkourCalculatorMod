package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

public final class WildSearch implements WildCard.Grounds {

    public interface Route {
        double left(FastPlayer p);

        void takes(WildArrival next, boolean ends);
    }

    private static final double SIDE = 5.0;
    private static final double BELOW = 12.0;
    private static final double ABOVE = 6.0;
    private static final double PACE = 0.36;
    private static final double FIRST = 1.0;
    private static final double TRIED = 2.0;
    private static final double CROWD = 0.5;
    private static final double UNSEEN = 1.5;
    private static final double OFF = 20.0;
    private static final double TIRED = 8.0;
    private static final double VISITED = 0.3;
    private static final double PATIENT = 5.0;
    private static final int GIVES_UP = 4;
    private static final double NEARLY = 0.1;
    private static final double VISITS = 3.0;
    private static final int LANES = 2;
    private static final int MOST_OPEN = 60000;
    private static final double CARD_REPAIRS = Double.parseDouble(System.getProperty("cardRepairs", "0.35"));
    private static final double CARD_EVOLVES = Double.parseDouble(System.getProperty("cardEvolves", "0.3"));
    private static final int CARD_LONGEST = 60;
    private static final int MOST_WAITING = 4096;
    private static final int AHEAD = 10;
    private static final int SHORTEST = 15;

    static final class Offer {
        final WildArrival from;
        final int[] keys;
        final float[] yaws;

        private Offer(WildArrival from, int[] keys, float[] yaws) {
            this.from = from;
            this.keys = keys;
            this.yaws = yaws;
        }
    }

    private static final class Turn {
        private final WildArrival at;
        private final double worth;

        private Turn(WildArrival at, double worth) {
            this.at = at;
            this.worth = worth;
        }
    }

    static final class Pick {
        final WildTops.Top top;
        final WildTops.Miss miss;
        final int[] keys;
        final float[] yaws;
        final double off;

        private Pick(WildTops.Top top, WildTops.Miss miss) {
            this.top = top;
            this.miss = miss;
            this.keys = miss.keys;
            this.yaws = miss.yaws;
            this.off = miss.off;
        }
    }

    private final Map<Long, WildPlace> places = new ConcurrentHashMap<Long, WildPlace>();
    private final List<PriorityQueue<Turn>> open = new ArrayList<PriorityQueue<Turn>>();
    private final FastWorld[] worlds;
    private final Route route;
    private final IntSupplier best;
    private final BooleanSupplier over;
    private final GoalReach ends;
    private final double[] low;
    private final double[] high;
    final AABB goal;
    final WildTops tops;
    final boolean knows;
    private volatile Map<WildPlace, Integer> passed = Collections.emptyMap();
    private final Queue<WildArrival> given = new ConcurrentLinkedQueue<WildArrival>();
    private final Queue<Offer> offered = new ConcurrentLinkedQueue<Offer>();
    private final List<WildClimb> climbs = new ArrayList<WildClimb>();
    private WildWay whole = new WildWay();
    private final AtomicInteger waiting = new AtomicInteger();
    private int picks;
    private final SplittableRandom jobs = new SplittableRandom(1L);
    private final Map<FastWorld, List<WildGround.Job>> jobsIn = new IdentityHashMap<FastWorld, List<WildGround.Job>>();
    private double[] rects;
    private final List<WildArrival> chain = new ArrayList<WildArrival>();

    public WildSearch(FastWorld[] worlds, FastPlayer origin, RouteGoal goal, int room, Route route, IntSupplier best, BooleanSupplier over) {
        this(worlds, origin, goal, room, route, best, over, false);
    }

    WildSearch(FastWorld[] worlds, FastPlayer origin, RouteGoal goal, int room, Route route, IntSupplier best, BooleanSupplier over, boolean knows) {
        this.knows = knows;
        this.worlds = worlds;
        this.route = route;
        this.best = best;
        this.over = over;
        this.ends = GoalReach.of(goal);
        this.goal = GoalArea.closed(goal.region(), origin);
        double side = SIDE + room;
        this.low = new double[]{Math.min(origin.posX, this.goal.min.x) - side, Math.min(origin.posY, this.goal.min.y) - BELOW - room, Math.min(origin.posZ, this.goal.min.z) - side};
        this.high = new double[]{Math.max(origin.posX, this.goal.max.x) + side, Math.max(origin.posY, this.goal.max.y) + ABOVE + room, Math.max(origin.posZ, this.goal.max.z) + side};
        FastWorld[] seen = worlds.length == 1 ? worlds : new FastWorld[]{worlds[0], worlds[worlds.length - 1]};
        this.tops = new WildTops(seen, this.goal, floor(low), floor(high), springs(origin.jumpBoost), knows);
        for (int i = 0; i < LANES; i++) {
            open.add(new PriorityQueue<Turn>(Comparator.comparingDouble((Turn turn) -> turn.worth)));
        }
    }

    private static double springs(int jumpBoost) {
        double height = 0.0;
        for (double up = Movement189.jumpMotion(jumpBoost); up > 0.0; up = (up - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
            height += up;
        }
        return height;
    }

    private static int[] floor(double[] at) {
        return new int[]{(int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2])};
    }

    FastWorld world(int tick) {
        return ModelReplay.at(worlds, tick);
    }

    boolean still() {
        return worlds.length == 1;
    }

    boolean over() {
        return over.getAsBoolean();
    }

    boolean ends(FastPlayer p) {
        return ends.reached(p);
    }

    boolean leaves(FastPlayer p, int tick) {
        int most = best.getAsInt();
        return most < Integer.MAX_VALUE && (tick >= most || tick + left(p) >= most) || p.posX < low[0] || p.posX > high[0] || p.posY < low[1] || p.posY > high[1] || p.posZ < low[2] || p.posZ > high[2];
    }

    private double left(FastPlayer p) {
        return left(p.posX, p.posX, p.posZ, p.posZ);
    }

    private double left(double x0, double x1, double z0, double z1) {
        return Math.max(0.0, Far.of(Math.max(0.0, Math.max(goal.min.x - x1, x0 - goal.max.x)), Math.max(0.0, Math.max(goal.min.z - z1, z0 - goal.max.z))) / PACE - FIRST);
    }

    public WildArrival starts(WildArrival before, FastPlayer player, int tick, int[] keys, float[] yaws, Object known, double left) {
        WildArrival next = new WildArrival(before, player, tick, keys, yaws, known, left);
        synchronized (this) {
            puts(next, places.computeIfAbsent(WildPlace.of(player), k -> new WildPlace()));
            if (before != null && keys.length <= WildWay.LONGEST) {
                given.add(next);
            }
        }
        return next;
    }

    public WildArrival joins(WildArrival before, FastPlayer player, int[] keys, float[] yaws) {
        return new WildArrival(before, player, before.tick + keys.length, keys, yaws, null, 0.0);
    }

    public synchronized void ends(WildArrival last) {
        Map<WildPlace, Integer> out = new HashMap<WildPlace, Integer>();
        List<WildArrival> all = back(last, last.tick);
        WildWay way = new WildWay();
        for (WildArrival at : last.tick > WildWay.MOST ? Collections.<WildArrival>emptyList() : all) {
            way.adds(at.keys, at.yaws, at.keys.length);
            if (at.place != null && at != last) {
                out.put(at.place, at.tick);
            }
        }
        whole = way;
        passed = out;
        chain.clear();
        for (WildArrival at : all) {
            if (at != last && at.place != null) {
                chain.add(at);
            }
        }
    }

    synchronized WildArrival passes(SplittableRandom random) {
        return chain.isEmpty() ? null : chain.get(random.nextInt(chain.size()));
    }

    synchronized boolean onward(WildArrival from, WildWay way) {
        Integer at = passed.get(from.place);
        if (at == null || way.size + whole.size - at > WildWay.MOST) {
            return false;
        }
        for (int i = at; i < whole.size; i++) {
            way.put(way.size++, whole.keys[i], whole.yaws[i]);
        }
        return true;
    }

    int most() {
        return best.getAsInt();
    }

    static List<WildArrival> back(WildArrival last, int most) {
        List<WildArrival> out = new ArrayList<WildArrival>();
        int ticks = 0;
        for (WildArrival at = last; at.before != null && ticks + at.keys.length <= most; at = at.before) {
            ticks += at.keys.length;
            out.add(at);
        }
        Collections.reverse(out);
        return out;
    }

    WildArrival lands(WildArrival from, FastPlayer p, int tick, WildWay way, int size) {
        boolean ending = ends(p);
        long id = WildPlace.of(p);
        WildPlace place = places.get(id);
        if (tick >= best.getAsInt() || !ending && place != null && !place.wants(p, tick)) {
            return null;
        }
        WildArrival next = new WildArrival(from, p.copy(), tick, way.keys(size), way.yaws(size), null, route.left(p));
        if (!ending) {
            synchronized (this) {
                place = places.computeIfAbsent(id, k -> new WildPlace());
                if (!place.wants(p, tick)) {
                    return null;
                }
                puts(next, place);
            }
            if (p.onGround && tops.reaches(p)) {
                synchronized (this) {
                    tops.reached(p);
                }
            }
        } else {
            ends(next);
        }
        route.takes(next, ending);
        return next;
    }

    private void puts(WildArrival next, WildPlace place) {
        place.put(next);
        for (int lane = 0; lane < LANES; lane++) {
            open.get(lane).add(new Turn(next, worth(next, lane)));
            if (open.get(lane).size() > MOST_OPEN) {
                List<Turn> all = new ArrayList<Turn>(open.get(lane));
                all.removeIf(turn -> turn.at.dropped);
                all.sort(Comparator.comparingDouble((Turn turn) -> turn.worth));
                open.get(lane).clear();
                open.get(lane).addAll(all.subList(0, Math.min(all.size(), MOST_OPEN / 2)));
            }
        }
    }

    private double worth(WildArrival at, int lane) {
        double least = left(at.player);
        double left = lane == 0 ? least : at.left < 0.0 ? UNSEEN * least : Math.max(least, at.left);
        return at.tick + left + TRIED * at.tries + CROWD * at.place.tries;
    }

    WildArrival given() {
        return given.poll();
    }

    Offer offered() {
        Offer next = offered.poll();
        if (next != null) {
            waiting.decrementAndGet();
        }
        return next;
    }

    @Override
    public WildGround ground(int most) {
        if (over()) {
            return null;
        }
        for (int i = 0; waiting.get() < MOST_WAITING && i < most; i++) {
            WildGround.Job job = job();
            if (job == null) {
                break;
            }
            jobsIn.computeIfAbsent(world(job.from.tick + job.keys.length / 2 + AHEAD), k -> new ArrayList<WildGround.Job>()).add(job);
        }
        FastWorld world = world(0);
        for (Map.Entry<FastWorld, List<WildGround.Job>> one : jobsIn.entrySet()) {
            world = one.getValue().size() > jobsIn.getOrDefault(world, Collections.<WildGround.Job>emptyList()).size() ? one.getKey() : world;
        }
        List<WildGround.Job> jobs = jobsIn.remove(world);
        if (rects == null) {
            rects = tops.rects();
        }
        synchronized (this) {
            return new WildGround(world, low, high, goal, most(), rects, tops.worst(), jobs == null ? Collections.<WildGround.Job>emptyList() : jobs);
        }
    }

    private WildGround.Job job() {
        double dice = jobs.nextDouble();
        Pick pick = dice < CARD_REPAIRS ? miss(jobs) : null;
        if (pick != null && pick.keys.length <= CARD_LONGEST) {
            return new WildGround.Job(pick.miss.from, pick.keys, pick.yaws, pick.top.index);
        }
        WildArrival from = next();
        if (from == null || from.before == null || dice < 1.0 - CARD_EVOLVES || from.keys.length > CARD_LONGEST) {
            return from == null ? null : new WildGround.Job(from);
        }
        WildTops.Miss known = whole(from.before, from.keys, from.yaws, from.keys.length, 0.0, SHORTEST + jobs.nextInt(CARD_LONGEST - SHORTEST));
        return new WildGround.Job(known.from, known.keys, known.yaws, -1);
    }

    @Override
    public void finds(WildGround ground, List<WildCard.Find> finds) {
        for (WildCard.Find find : finds) {
            waiting.incrementAndGet();
            offered.add(new Offer(ground.jobs.get(find.window).from, find.keys, find.yaws));
        }
    }

    synchronized WildArrival next() {
        int lane = picks++ % LANES;
        PriorityQueue<Turn> turns = open.get(lane);
        while (!turns.isEmpty()) {
            Turn turn = turns.poll();
            WildArrival at = turn.at;
            if (at.dropped || at.tick + left(at.player) >= best.getAsInt()) {
                continue;
            }
            double worth = worth(at, lane);
            if (worth > turn.worth) {
                turns.add(new Turn(at, worth));
                continue;
            }
            at.tries++;
            at.place.tries++;
            turns.add(new Turn(at, worth(at, lane)));
            return at;
        }
        return null;
    }

    void misses(WildTops.Top top, WildArrival from, WildWay way, int size, double off) {
        misses(top, from, way, size, off, WildWay.LONGEST);
    }

    private void misses(WildTops.Top top, WildArrival from, WildWay way, int size, double off, int most) {
        WildArrival first = first(from, most - Math.min(most, size));
        if (!tops.wants(top, first, off)) {
            return;
        }
        WildTops.Miss next = whole(from, way.keys, way.yaws, size, off, most);
        synchronized (this) {
            if (tops.wants(top, first, off)) {
                tops.misses(top, next);
            }
        }
    }

    void misses(WildAim aim, WildArrival from, WildWay way, int size, double off, int most) {
        WildAim known;
        synchronized (this) {
            known = tops.known(aim);
        }
        if (known != null && !known.reached && off < known.worst) {
            misses((WildTops.Top) known, from, way, size, off, most);
        }
    }

    synchronized WildClimb climb() {
        climbs.removeIf(WildClimb::ends);
        WildClimb out = null;
        double least = Double.POSITIVE_INFINITY;
        for (WildClimb climb : climbs) {
            double worth = worth(climb.aim, climb.miss, climb.off()) + TIRED * climb.spent() + VISITS * climb.aim.spent;
            if (worth < least) {
                least = worth;
                out = climb;
            }
        }
        WildAim fresh = null;
        WildTops.Miss from = null;
        for (WildAim aim : tops.aims) {
            for (WildTops.Miss miss : aim.misses) {
                double worth = worth(aim, miss, miss.off) + TRIED * miss.tries + VISITED * aim.visits + VISITS * aim.spent;
                if (worth < least) {
                    least = worth;
                    fresh = aim;
                    from = miss;
                }
            }
        }
        if (fresh != null) {
            fresh.visits++;
            from.tries++;
            return new WildClimb(fresh, fresh instanceof WildWeb && from.tries % 2 == 1 ? longer(from) : from, from.off < NEARLY == (from.tries - 1) / 2 % 2 < 1);
        }
        climbs.remove(out);
        return out;
    }

    private static WildTops.Miss longer(WildTops.Miss miss) {
        return whole(miss.from, miss.keys, miss.yaws, miss.keys.length, miss.off, WildWay.LONGEST);
    }

    private static WildTops.Miss whole(WildArrival from, int[] keys, float[] yaws, int size, double off, int most) {
        WildArrival first = first(from, most - Math.min(most, size));
        int ticks = from.tick - first.tick;
        int[] allKeys = new int[ticks + size];
        float[] allYaws = new float[ticks + size];
        System.arraycopy(keys, 0, allKeys, ticks, size);
        System.arraycopy(yaws, 0, allYaws, ticks, size);
        for (WildArrival at = from; at != first; at = at.before) {
            ticks -= at.keys.length;
            System.arraycopy(at.keys, 0, allKeys, ticks, at.keys.length);
            System.arraycopy(at.yaws, 0, allYaws, ticks, at.yaws.length);
        }
        return new WildTops.Miss(first, allKeys, allYaws, off);
    }

    private static WildArrival first(WildArrival from, int most) {
        WildArrival at = from;
        for (int left = most; at.before != null && at.keys.length <= left; at = at.before) {
            left -= at.keys.length;
        }
        return at;
    }

    private double worth(WildAim aim, WildTops.Miss miss, double off) {
        double ends = miss.ends() + left(aim.rect[0], aim.rect[1], aim.rect[2], aim.rect[3]);
        return ends < best.getAsInt() && aim.onto(tops) != null ? ends + OFF * off : Double.POSITIVE_INFINITY;
    }

    synchronized void rests(WildClimb climb, int runs) {
        climb.aim.spent += runs / (double) climb.aim.tries;
        climbs.add(climb);
    }

    synchronized Pick miss(SplittableRandom random) {
        Pick out = null;
        double least = Double.POSITIVE_INFINITY;
        for (WildTops.Top top : tops.near) {
            double left = left(top.rect[0], top.rect[1], top.rect[2], top.rect[3]);
            for (WildTops.Miss miss : top.misses) {
                double ends = miss.ends() + left;
                double worth = ends + OFF * miss.off + miss.tries + VISITED * top.visits;
                if ((worth < least || worth == least && top.index < out.top.index) && ends < best.getAsInt()) {
                    least = worth;
                    out = new Pick(top, miss);
                }
            }
        }
        if (out == null || random.nextDouble() * (PATIENT + out.top.visits) > PATIENT) {
            return null;
        }
        out.miss.tries++;
        out.top.visits++;
        if (out.miss.tries > GIVES_UP) {
            tops.drops(out.top, out.miss);
        }
        return out;
    }

    synchronized void closer(Pick pick, WildWay way, double off, boolean lands) {
        if (lands) {
            pick.top.visits = 0;
        }
        if (off >= pick.miss.off) {
            return;
        }
        pick.miss.keys = way.keys(way.size);
        pick.miss.yaws = way.yaws(way.size);
        pick.miss.off = off;
        pick.miss.tries = Math.max(0, pick.miss.tries - 3);
    }
}
