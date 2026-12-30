package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

final class StepCorner {

    static final int AS_IT_IS = -1;

    private static final int STARTS = 6;
    private static final int BEST = 12;
    private static final int LONGEST = 90;
    private static final double FLIGHT = 10.0;
    private static final int MOST_HOP = 40;
    private static final int MOST_RUN = 14;
    private static final int LEGS = 5;
    private static final int RUNGS = 3;
    private static final int CLIMB = 40;
    private static final int SPREADS = 2000;
    private static final int SPREAD_STARTS = 30;
    private static final int SPREAD_LEG = 6;
    private static final double SPREAD_WIDE = 0.15;
    private static final double SPREAD_HIGH = 0.3;
    private static final int MOST_RUNG = 16;
    private static final int HOLDS = 1 << RUNGS;
    private static final double WIDE = 1.2;
    private static final double FRESH = 0.25;
    private static final double BELOW = 0.1;
    private static final double CLOSE = 0.6;
    private static final double SLIPS = 0.3;
    private static final double PLACE = 0.125;
    private static final double SPEED = 0.04;
    private static final double FASTEST = 0.29;
    private static final int MOST_SEEN = 40;
    private static final int MOST_WANTS = 40;
    private static final int SEEKS = 40;
    private static final int MEETINGS = 6;
    private static final double JUMP = 0.42;
    private static final int MOST_ASKED = 100;
    private static final int PRESSES = 150;
    private static final int POOLS = 3;
    private static final int RENEW = 4000;
    private static final double SMALLER = 0.8;
    private static final long MEND_NANOS = 60_000_000L;
    private static final long THROW_NANOS = 20_000L;
    private static final long RUNWAY_NANOS = 160_000_000L;

    private static final class Flight {
        private final double[] headings = new double[LEGS];
        private final int[] ticks = new int[LEGS];
        private int holds;

        private Flight() {
        }

        private Flight(Flight of) {
            System.arraycopy(of.headings, 0, headings, 0, LEGS);
            System.arraycopy(of.ticks, 0, ticks, 0, LEGS);
            holds = of.holds;
        }
    }

    private static final class Want {
        private final FastPlayer at;
        private final Flight flight;

        private Want(FastPlayer at, Flight flight) {
            this.at = at;
            this.flight = flight;
        }

        private double off(FastPlayer p) {
            double x = (at.posX - p.posX) / PLACE;
            double z = (at.posZ - p.posZ) / PLACE;
            double u = (at.motionX - p.motionX) / SPEED;
            double v = (at.motionZ - p.motionZ) / SPEED;
            return Math.sqrt(x * x + z * z + u * u + v * v);
        }
    }

    private static final class Throw {
        private final Flight[] flights;
        private Flight climb;
        private boolean hops;
        private int before;
        private double start;
        private double hop;
        private double miss = StepMap.NEVER;
        private boolean meets;

        private Throw(int flights) {
            this.flights = new Flight[flights];
        }
    }

    private static final class Start {
        private final StepArrival at;
        private final List<Throw> best = new ArrayList<Throw>();
        private double nearest = StepMap.NEVER;
        private double mended = StepMap.NEVER;
        private int tries;

        private Start(StepArrival at) {
            this.at = at;
        }
    }

    private final StepBoard board;
    private final Collection<StepLand.Node> targets;
    private final StepLand.Node to;
    private final List<StepLand.Node> between;
    private final StepWorlds worlds;
    private final SplittableRandom luck;
    private final double springs;
    private final List<Start> starts = new ArrayList<Start>();
    private final FastPlayer p = new FastPlayer();
    private final List<FastPlayer> seen = new ArrayList<FastPlayer>();
    private final List<Want> wants = new ArrayList<Want>();
    private Want almost;
    private double almostMiss = StepMap.NEVER;
    private int seenAt;
    private int asked;
    private int arrivals;
    private StepAround around;
    private double nearOff = StepMap.NEVER;
    private int renews = RENEW;
    private Start first;
    private FastWorld springsIn;
    private final List<double[]> springy = new ArrayList<double[]>();
    private final int longest;
    private final int[] keys;
    private final float[] yaws;
    private StepLand.Node landed;
    private final double lowest;
    private final double highest;
    private int used;
    private int closest;
    private double level;
    private int thrown;
    private StepRunway runway;
    private long ran;

    StepCorner(StepBoard board, StepArrival from, List<StepLand.Node> between, StepLand.Node to, Collection<StepLand.Node> targets, int skipped, double springs, long seed) {
        this.springs = springs;
        StepLand.Node low = to;
        StepLand.Node high = to;
        while (low.below != null) {
            low = low.below;
        }
        while (high.above != null) {
            high = high.above;
        }
        this.lowest = low.height;
        this.highest = high.height + 1.0;
        this.board = board;
        this.to = to;
        this.between = between;
        this.longest = LONGEST * (1 + between.size()) + (from.node.hangs() ? CLIMB : 0);
        this.keys = new int[longest];
        this.yaws = new float[longest];
        this.targets = targets;
        this.worlds = board.worlds(from);
        this.luck = new SplittableRandom(seed);
        starts.add(new Start(from));
        if (from.node.hangs()) {
            spreads(from);
            return;
        }
        if (from.springs() || skipped == AS_IT_IS) {
            return;
        }
        List<Map.Entry<StepLand.Node, double[]>> spots = StepStroll.spots(from.node, between.isEmpty() ? targets : Collections.singleton(between.get(0)));
        for (int i = 0; i < Math.min(STARTS, spots.size()); i++) {
            Map.Entry<StepLand.Node, double[]> spot = spots.get((i + skipped) % spots.size());
            List<StepArrival> there = new ArrayList<StepArrival>();
            new StepStroll(board, from, spot.getKey(), spot.getValue(), luck.nextLong()).lands(there, 1);
            for (StepArrival at : there) {
                starts.add(new Start(at));
            }
        }
    }

    void lands(BooleanSupplier over, int most, List<StepArrival> landings) {
        arrivals = arrivals == 0 ? starts.size() : arrivals;
        while (landings.size() < most && !over.getAsBoolean()) {
            if (runway != null && ran < thrown * THROW_NANOS) {
                long since = StepClock.nanos();
                runs(over, landings);
                ran += StepClock.nanos() - since;
                continue;
            }
            if (!seen.isEmpty() && wants.size() < MOST_WANTS && luck.nextInt(wants.isEmpty() ? 2 : 4) == 0) {
                seeks();
                continue;
            }
            Start start = turn();
            Throw next = start.best.isEmpty() || luck.nextDouble() < FRESH ? fresh(start) : changed(start.best.get(luck.nextInt(start.best.size())));
            int ticks = flies(start.at, next);
            thrown++;
            if (ticks == 0) {
                continue;
            }
            if (landed != null) {
                landings.add(new StepArrival(start.at, landed, p.copy(), Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks)));
                continue;
            }
            if (!to.hangs() && next.climb == null && !next.meets && next.miss < Math.min(CLOSE, SMALLER * start.mended)) {
                start.mended = next.miss;
                mends(start.at, Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), MEND_NANOS, over, landings);
                plans(start.at, ticks, over);
            }
            start.nearest = Math.min(start.nearest, next.miss);
            start.tries++;
            if (start.best.size() < BEST) {
                start.best.add(next);
            } else {
                Throw worst = start.best.stream().max((a, b) -> Double.compare(a.miss, b.miss)).get();
                if (next.miss < worst.miss) {
                    start.best.set(start.best.indexOf(worst), next);
                }
            }
        }
    }

    private void plans(StepArrival from, int ticks, BooleanSupplier over) {
        StepArrival first = starts.get(0).at;
        if (runway == null && targets.size() == 1 && to.stands() && !to.slime && from.node.stands() && !from.node.slime && first.node.part == from.node.part && between.stream().allMatch(node -> node.part == from.node.part)) {
            runway = StepRunway.of(board, first, from, to, Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), luck.split(), over);
        }
    }

    private void runs(BooleanSupplier over, List<StepArrival> landings) {
        StepRunway.Way way = runway.next(over);
        if (way != null) {
            mends(way.from, way.keys, way.yaws, RUNWAY_NANOS, over, landings);
        } else if (runway.over()) {
            runway = null;
        }
    }

    private Start turn() {
        if (starts.size() < POOLS * arrivals) {
            for (int i = 0; i < arrivals; i++) {
                for (int k = 1; k < POOLS; k++) {
                    starts.add(new Start(starts.get(i).at));
                }
            }
        }
        if (thrown >= renews) {
            renews = thrown + RENEW;
            Start best = Collections.min(starts, (a, b) -> Double.compare(a.nearest, b.nearest));
            Start worst = null;
            for (Start start : starts) {
                if (start != best && start.tries > RENEW / 4 && (worst == null || start.nearest > worst.nearest)) {
                    worst = start;
                }
            }
            if (worst != null) {
                worst.best.clear();
                worst.nearest = StepMap.NEVER;
                worst.mended = StepMap.NEVER;
                worst.tries = 0;
            }
            first = best;
        }
        return first != null && luck.nextInt(3) == 0 ? first : starts.get(luck.nextInt(starts.size()));
    }

    private void seeks() {
        FastPlayer near = seen.get(luck.nextInt(seen.size()));
        Want known = null;
        double x;
        double z;
        double u;
        double v;
        if (!wants.isEmpty() && luck.nextInt(4) > 0) {
            known = nearest(near);
            double share = luck.nextDouble();
            x = known.at.posX + share * (near.posX - known.at.posX) + 0.03 * gauss();
            z = known.at.posZ + share * (near.posZ - known.at.posZ) + 0.03 * gauss();
            u = known.at.motionX + share * (near.motionX - known.at.motionX) + 0.01 * gauss();
            v = known.at.motionZ + share * (near.motionZ - known.at.motionZ) + 0.01 * gauss();
        } else if (wants.isEmpty() && luck.nextInt(2) == 0) {
            StepLand.Node on = between.get(between.size() - 1);
            double[] rect = on.rects[luck.nextInt(on.rects.length)];
            x = rect[0] + (rect[1] - rect[0]) * luck.nextDouble();
            z = rect[2] + (rect[3] - rect[2]) * luck.nextDouble();
            double heading = Math.atan2(x - to.x, to.z - z) + WIDE * gauss();
            double speed = FASTEST * Math.sqrt(luck.nextDouble());
            u = -Math.sin(heading) * speed;
            v = Math.cos(heading) * speed;
        } else {
            if (asked++ > MOST_ASKED) {
                asked = 0;
                almost = null;
                almostMiss = StepMap.NEVER;
            }
            known = wants.isEmpty() && almost != null && luck.nextInt(5) > 0 ? almost : null;
            FastPlayer like = known == null ? near : known.at;
            double wide = known == null ? 1.0 : Math.pow(10.0, -2.0 * luck.nextDouble());
            x = like.posX + 0.3 * wide * gauss();
            z = like.posZ + 0.3 * wide * gauss();
            u = like.motionX + 0.08 * wide * gauss();
            v = like.motionZ + 0.08 * wide * gauss();
        }
        if (Math.hypot(u, v) > FASTEST || webs(worlds.at(starts.get(0).at.tick + seenAt), x, near.posY, z) || webbed(worlds.at(starts.get(0).at.tick + seenAt), x, near.posY, z) > 0.0) {
            return;
        }
        FastPlayer at = near.copy();
        at.minX += x - at.posX;
        at.maxX += x - at.posX;
        at.minZ += z - at.posZ;
        at.maxZ += z - at.posZ;
        at.posX = x;
        at.posZ = z;
        at.motionX = u;
        at.motionZ = v;
        StepArrival from = starts.get(0).at;
        Movement189 movement = Movement189.on(worlds.at(from.tick + seenAt));
        Flight best = known == null ? fresh(starts.get(0)).flights[between.size()] : known.flight;
        double least = StepMap.NEVER;
        for (int i = 0; i < SEEKS; i++) {
            Flight flight = i == 0 ? best : known == null && i < SEEKS / 4 ? fresh(starts.get(0)).flights[between.size()] : changed(best, Math.pow(10.0, -2.0 * luck.nextDouble()));
            double miss = ends(movement, from, at, flight);
            if (landed != null) {
                if (wants.isEmpty()) {
                    starts.forEach(start -> start.best.clear());
                }
                wants.add(new Want(at, flight));
                landed = null;
                return;
            }
            if (miss < least) {
                least = miss;
                best = flight;
            }
        }
        if (least < almostMiss) {
            almostMiss = least;
            asked = 0;
            almost = new Want(at, best);
        }
    }

    private double ends(Movement189 movement, StepArrival from, FastPlayer at, Flight flight) {
        Throw one = new Throw(between.size() + 1);
        one.flights[between.size()] = flight;
        p.copyFrom(at);
        used = seenAt;
        landed = null;
        flies(movement, from, one, between.size());
        return one.miss;
    }

    private Want nearest(FastPlayer near) {
        return Collections.min(wants, (a, b) -> Double.compare(a.off(near), b.off(near)));
    }

    private double webbed(FastWorld world, double x, double y, double z) {
        if (world != springsIn) {
            springsIn = world;
            springy.clear();
            for (double[] rect : between.get(between.size() - 1).rects) {
                double[] xs = edges(rect[0], rect[1]);
                double[] zs = edges(rect[2], rect[3]);
                for (int i = 0; i + 1 < xs.length; i++) {
                    for (int k = 0; k + 1 < zs.length; k++) {
                        double midX = 0.5 * (xs[i] + xs[i + 1]);
                        double midZ = 0.5 * (zs[k] + zs[k + 1]);
                        if (xs[i + 1] - xs[i] > 0.01 && zs[k + 1] - zs[k] > 0.01 && !webs(world, midX, y, midZ) && world.at((int) Math.floor(midX), (int) Math.floor(y - 0.2), (int) Math.floor(midZ)).has(BlockKind.SLIME)) {
                            springy.add(new double[] {xs[i] + 0.001, xs[i + 1] - 0.001, zs[k] + 0.001, zs[k + 1] - 0.001});
                        }
                    }
                }
            }
        }
        double least = 4.0;
        for (double[] rect : springy) {
            least = Math.min(least, Math.hypot(Math.max(0.0, Math.max(rect[0] - x, x - rect[1])), Math.max(0.0, Math.max(rect[2] - z, z - rect[3]))));
        }
        return least;
    }

    private static double[] edges(double from, double to) {
        TreeSet<Double> out = new TreeSet<Double>();
        out.add(from);
        out.add(to);
        for (int cell = (int) Math.floor(from) - 1; cell <= (int) Math.floor(to) + 1; cell++) {
            for (double at : new double[] {cell - 0.3, cell, cell + 0.3}) {
                if (at > from && at < to) {
                    out.add(at);
                }
            }
        }
        return out.stream().mapToDouble(at -> at).toArray();
    }

    private static boolean webs(FastWorld world, double x, double y, double z) {
        for (int i = (int) Math.floor(x - 0.3); i <= (int) Math.floor(x + 0.3); i++) {
            for (int k = (int) Math.floor(z - 0.3); k <= (int) Math.floor(z + 0.3); k++) {
                for (int j = (int) Math.floor(y); j <= (int) Math.floor(y + 1.8); j++) {
                    if (world.at(i, j, k).has(BlockKind.WEB)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private double around(StepArrival from, double straight) {
        if (straight == 0.0) {
            return straight;
        }
        if (around == null) {
            double low = to.hangs() ? lowest : to.height;
            around = new StepAround(worlds.at(from.tick + used), to.rects, low, Math.max(low + 0.5, starts.get(0).at.player.minY + 1.3), to.hangs());
        }
        return around.left(p, straight);
    }

    private double peaks() {
        double rise = 0.0;
        double speed = StepArrival.springs(p) ? p.motionY : JUMP;
        while (speed > 0.0) {
            rise += speed;
            speed = (speed - 0.08) * 0.98;
        }
        return p.posY + rise;
    }

    private void meets(Movement189 movement, StepArrival from, Throw how) {
        double low = (to.hangs() ? lowest : to.height) - peaks();
        if (low > 0.0) {
            how.meets = true;
            how.miss = FLIGHT - 1.0 + Math.min(0.99, 0.05 + 0.2 * webbed(worlds.at(from.tick + used), p.posX, between.get(between.size() - 1).height, p.posZ));
            return;
        }
        seenAt = used;
        if (seen.size() < MOST_SEEN) {
            seen.add(p.copy());
        } else {
            seen.set(luck.nextInt(MOST_SEEN), p.copy());
        }
        if (wants.isEmpty()) {
            return;
        }
        FastPlayer at = p.copy();
        Want want = nearest(at);
        double off = want.off(at);
        how.meets = true;
        how.miss = Math.min(FLIGHT - 1.0, 0.5 * off);
        boolean news = off < 0.98 * nearOff;
        nearOff = news ? off : 1.0002 * nearOff;
        int most = news && off < 3.0 ? PRESSES : (int) Math.min(MEETINGS, 8.0 / off);
        Flight best = want.flight;
        double least = StepMap.NEVER;
        for (int i = 0; i < most; i++) {
            used = seenAt;
            p.copyFrom(at);
            Throw one = new Throw(between.size() + 1);
            one.flights[between.size()] = i == 0 ? best : changed(best, Math.pow(10.0, -2.0 * luck.nextDouble()));
            flies(movement, from, one, between.size());
            if (one.miss < least) {
                least = one.miss;
                best = one.flights[between.size()];
            }
            if (landed != null) {
                how.miss = 0.0;
                return;
            }
        }
    }

    private Flight changed(Flight of, double size) {
        Flight out = new Flight(of);
        for (int i = 0; i < LEGS; i++) {
            if (luck.nextBoolean()) {
                out.headings[i] += size * gauss();
            }
            if (luck.nextInt(LEGS) == 0) {
                out.ticks[i] = Math.max(i == 0 ? 0 : 1, out.ticks[i] + luck.nextInt(3) - 1);
            }
        }
        return out;
    }

    private void mends(StepArrival from, int[] pressed, float[] turned, long nanos, BooleanSupplier over, List<StepArrival> landings) {
        StepLand.Node near = targets.stream().min((a, b) -> Double.compare(off(a, p.posX, p.posZ), off(b, p.posX, p.posZ))).get();
        while (near.hangs() && near.below != null && near.height > level) {
            near = near.below;
        }
        while (near.hangs() && near.above != null && near.above.height <= level) {
            near = near.above;
        }
        StepLand.Node wanted = near;
        long end = System.nanoTime() + nanos;
        new StepMend(worlds.at(from.tick)).lands(from.player, pressed, turned, new int[0], wanted, wanted.hangs() ? StepTrial.holding(wanted).inside(0.05 + 0.1 * luck.nextInt(3)) : StepTrial.on(board.ground.goal(wanted), wanted), () -> System.nanoTime() > end || over.getAsBoolean(), (found, facing, cuts) -> {
            FastPlayer on = worlds.plays(from, found, facing);
            StepLand.Node node = board.ground.under(on, worlds.at(from.tick + found.length - 1));
            if (!catches(node) || on.motionY < springs || wanted.hangs() && !worlds.holds(on, from.tick + found.length)) {
                return false;
            }
            landings.add(new StepArrival(from, node, on, found, facing));
            return true;
        });
    }

    double springs() {
        return springs;
    }

    double nearest() {
        return starts.stream().mapToDouble(start -> start.nearest).min().orElse(StepMap.NEVER);
    }

    private Throw fresh(Start start) {
        Throw out = new Throw(between.size() + 1);
        double x = start.at.player.posX;
        double z = start.at.player.posZ;
        for (int k = 0; k < out.flights.length; k++) {
            StepLand.Node next = k < between.size() ? between.get(k) : to;
            double heading = Math.atan2(x - next.x, next.z - z);
            Flight flight = new Flight();
            for (int i = 0; i < LEGS; i++) {
                flight.headings[i] = heading + WIDE * gauss();
                flight.ticks[i] = i > 0 ? 1 + luck.nextInt(8) : k > 0 ? luck.nextInt(3) : luck.nextInt(MOST_RUN);
            }
            if (k == 0) {
                out.climb = start.at.node.hangs() ? rungs() : null;
                out.hops = out.climb == null && !start.at.springs() && luck.nextBoolean();
                out.before = luck.nextInt(MOST_RUN);
                out.start = heading + WIDE * gauss();
                out.hop = out.start + 0.3 * gauss();
                flight.ticks[0] = out.hops ? luck.nextInt(3) : flight.ticks[0];
            }
            out.flights[k] = flight;
            x = next.x;
            z = next.z;
        }
        return out;
    }

    private void spreads(StepArrival from) {
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        List<StepArrival> pool = new ArrayList<StepArrival>(Collections.singletonList(from));
        Set<List<Long>> places = new HashSet<List<Long>>();
        for (int i = 0; i < SPREADS; i++) {
            StepArrival at = pool.get(luck.nextInt(pool.size()));
            int had = at == from ? 0 : at.keys.length;
            p.copyFrom(at.player);
            System.arraycopy(at.keys, 0, keys, 0, had);
            System.arraycopy(at.yaws, 0, yaws, 0, had);
            used = had;
            double heading = 2.0 * Math.PI * luck.nextDouble();
            boolean sneaks = luck.nextInt(3) == 0;
            int ends = Math.min(CLIMB / 2, had + 1 + luck.nextInt(SPREAD_LEG));
            while (used < ends && StepWorlds.climbs(p, worlds.at(from.tick + used))) {
                holds(movement, from, heading, sneaks);
            }
            boolean stays = used > had && !p.onGround && StepWorlds.climbs(p, worlds.at(from.tick + used));
            if (stays && places.add(Arrays.asList(Math.round(p.posX / SPREAD_WIDE), Math.round(p.posY / SPREAD_HIGH), Math.round(p.posZ / SPREAD_WIDE)))) {
                pool.add(new StepArrival(from, from.node, p.copy(), Arrays.copyOf(keys, used), Arrays.copyOf(yaws, used)));
            }
        }
        for (int i = 1; i < pool.size() && starts.size() < SPREAD_STARTS; i++) {
            Collections.swap(pool, i, i + luck.nextInt(pool.size() - i));
            starts.add(new Start(pool.get(i)));
        }
    }

    private Flight rungs() {
        Flight out = new Flight();
        for (int i = 0; i < RUNGS; i++) {
            out.headings[i] = 2.0 * Math.PI * luck.nextDouble();
            out.ticks[i] = luck.nextInt(MOST_RUNG);
        }
        out.holds = luck.nextInt(HOLDS) & luck.nextInt(HOLDS);
        return out;
    }

    private Throw changed(Throw of) {
        Throw out = new Throw(of.flights.length);
        out.climb = of.climb == null ? null : changed(of.climb, Math.pow(10.0, -2.0 * luck.nextDouble()));
        out.hops = of.hops;
        out.before = Math.max(0, of.before + (luck.nextInt(LEGS) == 0 ? luck.nextInt(3) - 1 : 0));
        out.start = of.start;
        out.hop = of.hop;
        double size = Math.pow(10.0, -2.0 * luck.nextDouble());
        if (luck.nextInt(3) == 0) {
            out.start += size * gauss();
            out.hop += size * gauss();
        }
        int only = luck.nextInt(2 * out.flights.length);
        for (int k = 0; k < out.flights.length; k++) {
            out.flights[k] = new Flight(of.flights[k]);
            if (only < out.flights.length && only != k) {
                continue;
            }
            Flight flight = out.flights[k];
            for (int i = 0; i < LEGS; i++) {
                if (luck.nextBoolean()) {
                    flight.headings[i] += size * gauss();
                }
                if (luck.nextInt(LEGS) == 0) {
                    flight.ticks[i] = Math.max(i == 0 ? 0 : 1, flight.ticks[i] + luck.nextInt(3) - 1);
                }
            }
        }
        return out;
    }

    private int flies(StepArrival from, Throw how) {
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        p.copyFrom(from.player);
        landed = null;
        used = 0;
        if (how.climb != null && !climbs(movement, from, how.climb)) {
            used = 0;
            return 0;
        }
        if (how.hops) {
            for (int i = 0; i < how.before; i++) {
                presses(movement, from, how.start, false);
            }
            if (!p.onGround) {
                return 0;
            }
            presses(movement, from, how.start, true);
            while (!p.onGround && used < MOST_HOP && p.posY > from.node.height - BELOW) {
                presses(movement, from, how.hop, false);
            }
        }
        for (int k = 0; k < how.flights.length; k++) {
            if (!flies(movement, from, how, k)) {
                return used;
            }
            if (k == between.size() - 1) {
                meets(movement, from, how);
                if (how.meets) {
                    return used;
                }
            }
        }
        return used;
    }

    private boolean climbs(Movement189 movement, StepArrival from, Flight climb) {
        int leg = 0;
        int left = climb.ticks[0];
        while (used < longest / 2 && StepWorlds.climbs(p, worlds.at(from.tick + used))) {
            while (left <= 0 && leg < RUNGS - 1) {
                left = climb.ticks[++leg];
            }
            holds(movement, from, climb.headings[leg], (climb.holds >> leg & 1) != 0);
            left--;
        }
        return used < longest / 2 && !p.onGround;
    }

    private boolean flies(Movement189 movement, StepArrival from, Throw how, int k) {
        Flight flight = how.flights[k];
        boolean last = k == between.size();
        boolean hangs = last && to.hangs();
        double height = hangs ? lowest : last ? to.height : between.get(k).height;
        double nearest = StepMap.NEVER;
        boolean bounced = k == between.size() - 1 && (to.hangs() ? lowest : to.height) > height + 1.3;
        boolean bounces = StepArrival.springs(p) || k == 0 && how.climb != null;
        for (int i = 0; !bounces && i < flight.ticks[0] && p.onGround && used < longest - 1; i++) {
            presses(movement, from, flight.headings[0], false);
        }
        if (!p.onGround && (k > 0 || how.climb == null) || used == longest - 1) {
            used = k == 0 ? 0 : used;
            return false;
        }
        int leg = 1;
        int left = flight.ticks[1];
        boolean jumps = !bounces;
        while (used < longest - 1) {
            double x = p.posX;
            double z = p.posZ;
            presses(movement, from, flight.headings[leg], jumps);
            jumps = false;
            if (p.inWeb && bounced) {
                how.meets = true;
                how.miss = FLIGHT - 1.0 + Math.min(0.99, 0.05 + 0.2 * webbed(worlds.at(from.tick + used), p.posX, height, p.posZ));
                return false;
            }
            if (hangs && p.posY >= lowest && p.posY < highest) {
                StepLand.Node node = p.onGround || !StepWorlds.climbs(p, worlds.at(from.tick + used - 1)) ? null : board.ground.under(p, worlds.at(from.tick + used - 1));
                double slips = catches(node) ? worlds.slips(movement, p, from.tick + used) : 1.0;
                double off = around(from, StepStroll.off(p.posX, p.posZ, to)) + SLIPS * slips;
                if (off < nearest) {
                    nearest = off;
                    closest = used;
                    level = p.posY;
                }
                if (slips == 0.0) {
                    landed = node;
                    how.miss = 0.0;
                    return true;
                }
            }
            if (hangs && (p.onGround || p.motionY < 0.0 && p.posY < height - BELOW)) {
                how.miss = nearest;
                used = nearest < StepMap.NEVER ? Math.min(closest + 1, used) : used;
                return true;
            }
            if (!hangs && (p.onGround || p.motionY < 0.0 && p.posY < height)) {
                StepLand.Node node = p.onGround ? board.ground.under(p, worlds.at(from.tick + used - 1)) : null;
                if (!last && bounced && (node == null || node.part != between.get(k).part)) {
                    how.meets = true;
                    how.miss = FLIGHT - 1.0 + Math.min(0.99, 0.05 + 0.2 * webbed(worlds.at(from.tick + used), x, height, z));
                    return false;
                }
                if (!last) {
                    how.miss = FLIGHT * (between.size() - k) + off(between.get(k), x, z);
                    return node != null && node.part == between.get(k).part;
                }
                landed = node != null && node.part == to.part && p.motionY >= springs ? node : null;
                how.miss = landed == null && targets.size() == 1 && p.motionY < 0.0 ? around(from, off(to, x, z)) : targets.stream().mapToDouble(one -> off(one, x, z)).min().orElse(StepMap.NEVER) + Math.max(0.0, Math.min(1.0, springs - p.motionY));
                return true;
            }
            if (--left <= 0 && leg < LEGS - 1) {
                left = flight.ticks[++leg];
            }
        }
        return false;
    }

    private boolean catches(StepLand.Node node) {
        return node != null && (to.hangs() ? node.hangs() && node.group == to.group : node.part == to.part);
    }

    private void holds(Movement189 movement, StepArrival from, double heading, boolean sneaks) {
        keys[used] = sneaks ? FastMovement.W | FastMovement.SNEAK : StepRuns.RUN;
        yaws[used] = (float) Math.toDegrees(heading);
        worlds.tick(movement, p, from.tick + used, keys[used], yaws[used]);
        used++;
    }

    private void presses(Movement189 movement, StepArrival from, double heading, boolean jumps) {
        keys[used] = StepRuns.RUN | (jumps ? FastMovement.JUMP : FastMovement.A);
        yaws[used] = (float) Math.toDegrees(heading) + (jumps ? 0.0f : 45.0f);
        worlds.tick(movement, p, from.tick + used, keys[used], yaws[used]);
        used++;
    }

    private double off(StepLand.Node node, double x, double z) {
        return StepStroll.off(x, z, node.slime ? new double[][]{node.region} : node.rects) + Math.max(0.0, p.posY - node.height);
    }

    private double gauss() {
        return Math.sqrt(-2.0 * Math.log(1.0 - luck.nextDouble())) * Math.cos(2.0 * Math.PI * luck.nextDouble());
    }
}
