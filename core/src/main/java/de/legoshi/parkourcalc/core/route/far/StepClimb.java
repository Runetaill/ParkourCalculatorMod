package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.SplittableRandom;
import java.util.TreeSet;
import java.util.function.BooleanSupplier;

final class StepClimb {

    interface Lands {
        boolean lands(int[] keys, float[] yaws);
    }

    static final double FAR = 1000.0;
    private static final int RUN = FastMovement.W | FastMovement.SPRINT;
    private static final int[] HELD = {RUN, RUN, RUN, RUN | FastMovement.JUMP, 0, FastMovement.S, RUN | FastMovement.A, RUN | FastMovement.D};
    private static final int ALIKE = 3;
    private static final int LOOKS = 6;
    private static final double FAR_OFF = 0.4;
    static final double CLEAR = 0.12;
    private static final double SPREAD = 0.05;
    private static final int STALE = 25_000;
    private static final int KINDS = 10;
    private static final int TURNS = 6;
    private static final int HOLDS = 8;
    private static final int SHORT = 4;
    private static final int LONG = 16;
    private static final int SHIFTS = 12;
    private static final int HOPS = 2;
    private static final double WIDE = 60.0;
    private static final double[] TURN = {WIDE, 10.0, 2.0, 0.3};
    private static final int QUICK = 4_000;
    private static final int RUNS = 4;
    private static final int HOP = 12;
    private static final double NEAR = 1.2;
    private static final double WARM = 0.5;
    private static final double COLD = 0.0002;
    private static final double COOLS = 0.9998;
    private static final double ABOVE = 1.2;
    private static final double BELOW = 0.8;
    private static final double LOWER = 2.0;
    private static final double HIGHER = 1.0;
    private static final double UNSEEN = 5.0;
    private static final double LEAST = 0.01;
    private static final double EXACT = 1.0e-3;
    private static final double SPRINGS = 0.2;
    private static final double HALF = 0.2995;
    private static final double EARLIER = 1.0;
    private static final double EDGE = 1.0e-4;
    private static final double MOST_WIDE = 3.0;
    private static final double HANGS = 0.5;
    private static final double SPOT = 0.3;
    private static final double SPOT_HALF = 0.25;
    private static final double SEES = 0.1;
    private static final double SLIM = 0.1;

    private final Movement189 movement;
    private final FastPlayer from;
    private final StepLand.Node[] way;
    private final double[] floors;
    private final int ticks;
    private final SplittableRandom random;
    private final FastPlayer p = new FastPlayer();
    private final double[][][] free;
    private final boolean solid;
    private final StepMend mend;
    private final int[] nearKeys;
    private final float[] nearYaws;
    private int landed;
    private int crossing;
    private boolean hops;
    private boolean around;
    private int near;
    private int rounds;
    private double closest = Double.POSITIVE_INFINITY;
    private final List<Double> nearest = new ArrayList<Double>();

    StepClimb(FastWorld world, FastPlayer from, List<StepLand.Node> way, int ticks, long seed) {
        this.movement = Movement189.on(world);
        this.mend = new StepMend(world);
        this.from = from.copy();
        this.way = way.toArray(new StepLand.Node[0]);
        this.ticks = ticks;
        this.solid = way.subList(0, way.size() - 1).stream().allMatch(node -> node.stands() && !StepBounces.springs(node));
        this.random = new SplittableRandom(seed);
        this.nearKeys = new int[ticks];
        this.nearYaws = new float[ticks];
        this.free = way.stream().map(this::free).toArray(double[][][]::new);
        this.floors = new double[way.size()];
        double low = Double.POSITIVE_INFINITY;
        for (int i = way.size() - 1; i >= 0; i--) {
            low = Math.min(low, this.way[i].height);
            floors[i] = Math.min(low, i == 0 ? from.posY : this.way[i - 1].height) - BELOW;
        }
    }

    static StepClimb around(FastWorld world, FastPlayer from, StepLand.Node floor, StepLand.Node to, double[] spot, int ticks, long seed) {
        StepClimb out = new StepClimb(world, from, Arrays.asList(floor, to), ticks, seed);
        out.around = true;
        out.free[0] = new double[][]{spot};
        return out;
    }

    static List<double[]> spots(FastWorld world, FastPlayer from, StepLand.Node floor, StepLand.Node to, int most) {
        StepClimb sight = new StepClimb(world, from, Collections.singletonList(to), 1, 0L);
        double level = Math.max(floor.height, to.height) + LEAST;
        List<double[]> out = new ArrayList<double[]>();
        if (!floor.stands() || sight.sees(level, from.posX, from.posZ)) {
            return out;
        }
        for (double[] rect : floor.rects) {
            for (double x = rect[0] - HALF; x <= rect[1] + HALF; x += SPOT) {
                for (double z = rect[2] - HALF; z <= rect[3] + HALF; z += SPOT) {
                    if (sight.fits(x, floor.height, z) && sight.sees(level, x, z)) {
                        out.add(new double[]{x - SPOT_HALF, x + SPOT_HALF, z - SPOT_HALF, z + SPOT_HALF});
                    }
                }
            }
        }
        Collections.sort(out, Comparator.comparingDouble(spot -> Math.hypot(spot[0] + SPOT_HALF - from.posX, spot[2] + SPOT_HALF - from.posZ) + sight.off(spot[0] + SPOT_HALF, spot[2] + SPOT_HALF)));
        List<double[]> apart = new ArrayList<double[]>();
        for (double[] spot : out) {
            if (apart.size() < most && apart.stream().noneMatch(one -> Math.hypot(one[0] - spot[0], one[2] - spot[2]) < 2.5 * SPOT)) {
                apart.add(spot);
            }
        }
        return apart;
    }

    private double off(double x, double z) {
        return aside(way[0], free[0], x, z);
    }

    private boolean sees(double level, double x, double z) {
        double[] goal = way[0].region;
        for (double[] rect : free[0]) {
            goal = outside(rect, 0.0, x, z) < outside(goal, 0.0, x, z) + EDGE ? rect : goal;
        }
        double toX = Math.max(goal[0], Math.min(goal[1], x));
        double toZ = Math.max(goal[2], Math.min(goal[3], z));
        int parts = (int) Math.ceil(Math.hypot(toX - x, toZ - z) / SEES);
        for (int i = 0; i <= parts; i++) {
            double part = parts == 0 ? 0.0 : (double) i / parts;
            if (!fits(x + (toX - x) * part, level, z + (toZ - z) * part, SLIM)) {
                return false;
            }
        }
        return true;
    }

    double closest() {
        return closest;
    }

    boolean settles() {
        return nearest.size() >= (mends() ? LOOKS : ALIKE) && nearest.get(0) > (mends() ? FAR_OFF : CLEAR) && nearest.get(ALIKE - 1) - nearest.get(0) < SPREAD;
    }

    double climbs(int flights, BooleanSupplier over, Lands lands) {
        double all = Double.POSITIVE_INFINITY;
        int flown = 0;
        while (flown < flights && !settles() && !over.getAsBoolean()) {
            float[] yaws = new float[ticks];
            int[] keys = new int[ticks];
            float[] turned = new float[ticks];
            int[] held = new int[ticks];
            hops = mends() && from.onGround && (way.length == 1 && rounds++ % RUNS != 0 || around);
            begins(keys, yaws);
            near = 0;
            double now = misses(keys, yaws);
            double best = now;
            double heat = WARM;
            int stale = 0;
            int most = mends() && (way.length == 1 || around) ? QUICK : STALE;
            for (; stale < most && flown < flights && ((flown & 63) != 0 || !over.getAsBoolean()); flown++) {
                changes(keys, yaws, held, turned);
                double miss = misses(held, turned);
                int[] tried = held;
                float[] faced = turned;
                if (miss == 0.0) {
                    if (lands.lands(Arrays.copyOf(held, landed), Arrays.copyOf(turned, landed))) {
                        return 0.0;
                    }
                    miss = LEAST;
                }
                heat = Math.max(COLD, heat * COOLS);
                if (miss <= now || random.nextDouble() < Math.exp((now - miss) / heat)) {
                    now = miss;
                    int[] keysBefore = keys;
                    float[] yawsBefore = yaws;
                    keys = held;
                    yaws = turned;
                    held = keysBefore;
                    turned = yawsBefore;
                }
                stale = miss < best - EXACT ? 0 : stale + 1;
                if (miss < best) {
                    best = miss;
                    closest = Math.min(closest, miss);
                    near = crossing;
                    System.arraycopy(tried, 0, nearKeys, 0, ticks);
                    System.arraycopy(faced, 0, nearYaws, 0, ticks);
                }
            }
            if (best < NEAR && near > 1 && mends() && mended(over, lands)) {
                return 0.0;
            }
            if (stale >= most && !hops) {
                nearest.add(best);
                Collections.sort(nearest);
            }
            all = Math.min(all, best);
        }
        return all;
    }

    private boolean mends() {
        return solid && (way[way.length - 1].stands() || way[way.length - 1].hangs());
    }

    private boolean mended(BooleanSupplier over, Lands lands) {
        StepLand.Node to = way[way.length - 1];
        HopGoal goal = to.hangs() ? StepTrial.holding(to) : StepTrial.on(StepGoals.on(to), to);
        return mend.lands(from, Arrays.copyOf(nearKeys, near), Arrays.copyOf(nearYaws, near), new int[0], to, goal, over, (keys, yaws, cuts) -> lands.lands(keys, yaws));
    }

    private void begins(int[] keys, float[] yaws) {
        double toX = around ? free[0][0][0] + SPOT_HALF : way[0].x;
        double toZ = around ? free[0][0][2] + SPOT_HALF : way[0].z;
        double aim = Math.toDegrees(Math.atan2(from.posX - toX, toZ - from.posZ));
        if (hops) {
            int late = around ? HOPS : RUNS;
            int first = random.nextInt(late);
            int next = first + HOP + random.nextInt(late);
            float yaw = 0.0F;
            for (int i = 0; i < ticks; i++) {
                yaw = i == 0 || random.nextInt(RUNS) == 0 ? (float) (aim + spread() * WIDE) : yaw;
                yaws[i] = yaw;
                keys[i] = RUN | (i == first || i == next ? FastMovement.JUMP : 0);
            }
            return;
        }
        int jumps = random.nextInt(HOPS) == 0 ? FastMovement.JUMP : 0;
        for (int i = 0; i < ticks; ) {
            int until = Math.min(ticks, i + 1 + random.nextInt(LONG));
            float yaw = (float) (aim + spread() * WIDE);
            int held = HELD[random.nextInt(HELD.length)] | jumps;
            for (; i < until; i++) {
                yaws[i] = yaw;
                keys[i] = held;
            }
        }
    }

    private void changes(int[] keys, float[] yaws, int[] held, float[] turned) {
        int kind = random.nextInt(KINDS);
        int at = random.nextInt(ticks);
        int shift = !hops && random.nextInt(SHIFTS) == 0 ? random.nextBoolean() ? 1 : -1 : 0;
        for (int i = 0; i < ticks; i++) {
            int was = i < at ? i : Math.max(0, Math.min(ticks - 1, i + shift));
            held[i] = keys[was];
            turned[i] = yaws[was];
        }
        int until = Math.min(ticks, at + 1 + random.nextInt(kind < TURNS - 1 ? SHORT : LONG));
        double turn = spread() * TURN[random.nextInt(TURN.length)];
        int keysThen = HELD[random.nextInt(HELD.length)];
        float yaw = (float) (random.nextDouble() * 360.0);
        for (int i = at; i < until; i++) {
            turned[i] = kind < TURNS ? turned[i] + (float) turn : kind < HOLDS ? turned[i] : yaw;
            held[i] = kind < TURNS ? held[i] : hops ? keysThen & ~FastMovement.JUMP | keys[i] & FastMovement.JUMP : keysThen;
        }
    }

    private double spread() {
        return Math.sqrt(-2.0 * Math.log(1.0 - random.nextDouble())) * Math.cos(2.0 * Math.PI * random.nextDouble());
    }

    private double misses(int[] keys, float[] yaws) {
        crossing = 0;
        p.copyFrom(from);
        int stage = 0;
        double best = Double.POSITIVE_INFINITY;
        double crossed = Double.POSITIVE_INFINITY;
        double earlier = 1.0;
        double high = Double.NEGATIVE_INFINITY;
        double low = Double.POSITIVE_INFINITY;
        for (int i = 0; i < ticks && p.posY > floors[stage]; i++) {
            p.yaw = yaws[i];
            StepLand.Node to = way[stage];
            double height = to.height;
            boolean over = p.posY >= height - EXACT;
            boolean stood = p.onGround;
            double before = over ? aside(to, free[stage], p.posX, p.posZ) : 1.0;
            movement.tick(p, keys[i]);
            double aside = aside(to, free[stage], p.posX, p.posZ);
            boolean there = aside == 0.0 && (to.hangs() ? Math.abs(p.posY - to.height) < HANGS : p.onGround && Math.abs(p.posY - to.height) < LEAST);
            if (there && stage == way.length - 1) {
                landed = i + 1;
                return 0.0;
            }
            if (there) {
                stage++;
                crossing = 0;
                best = Double.POSITIVE_INFINITY;
                crossed = Double.POSITIVE_INFINITY;
                high = Double.NEGATIVE_INFINITY;
                low = Double.POSITIVE_INFINITY;
                continue;
            }
            high = Math.max(high, p.posY);
            low = Math.min(low, p.posY);
            if (!to.hangs() && over && p.posY < height - EXACT) {
                double miss = before == 0.0 ? LEAST : LEAST + before + EARLIER * Math.min(1.0, earlier);
                crossing = miss < crossed ? i + 1 : crossing;
                crossed = Math.min(crossed, miss);
            }
            earlier = before;
            boolean may = to.hangs() || stood || p.onGround || p.posY >= height - EXACT || high < height - EXACT;
            if (may && p.motionY <= SPRINGS && p.posY <= to.height + ABOVE && p.posY >= to.height - BELOW) {
                double miss = LEAST + aside + LOWER * Math.max(0.0, to.height - p.posY) + HIGHER * Math.max(0.0, p.posY - to.height);
                crossing = to.hangs() && miss < best ? Math.min(ticks, i + 2) : crossing;
                best = Math.min(best, miss);
            }
        }
        double height = way[stage].height;
        best = crossed < FAR ? crossed : best;
        double miss = best < UNSEEN * FAR ? best : UNSEEN + Math.max(0.0, Math.max(low - height, height - high));
        return FAR * (way.length - 1 - stage) + miss;
    }

    private static double aside(StepLand.Node to, double[][] free, double x, double z) {
        if (!to.stands()) {
            return outside(to.region, 0.0, x, z);
        }
        double out = Double.POSITIVE_INFINITY;
        for (double[] rect : free) {
            out = Math.min(out, outside(rect, 0.0, x, z));
        }
        return out;
    }

    private double[][] free(StepLand.Node to) {
        List<double[]> out = new ArrayList<double[]>();
        for (double[] rect : to.stands() ? to.rects : new double[0][]) {
            double[] whole = {rect[0] - HALF, rect[1] + HALF, rect[2] - HALF, rect[3] + HALF};
            List<double[]> clear = rect[1] - rect[0] > MOST_WIDE || rect[3] - rect[2] > MOST_WIDE ? new ArrayList<double[]>() : clear(whole, to.height);
            if (clear.isEmpty()) {
                out.add(whole);
            }
            out.addAll(clear);
        }
        return out.toArray(new double[0][]);
    }

    private List<double[]> clear(double[] whole, double height) {
        double[] xs = cuts(whole[0], whole[1]);
        double[] zs = cuts(whole[2], whole[3]);
        List<double[]> out = new ArrayList<double[]>();
        for (int i = 0; i + 1 < xs.length; i++) {
            double[] open = null;
            for (int k = 0; k + 1 < zs.length; k++) {
                if (!fits((xs[i] + xs[i + 1]) / 2.0, height, (zs[k] + zs[k + 1]) / 2.0)) {
                    open = null;
                } else if (open == null) {
                    open = new double[]{xs[i] - EDGE, xs[i + 1] + EDGE, zs[k] - EDGE, zs[k + 1] + EDGE};
                    out.add(open);
                } else {
                    open[3] = zs[k + 1] + EDGE;
                }
            }
        }
        List<double[]> joined = new ArrayList<double[]>();
        for (double[] one : out) {
            double[] beside = joined.stream().filter(two -> two[2] == one[2] && two[3] == one[3] && Math.abs(two[1] - one[0]) < 3.0 * EDGE).findFirst().orElse(null);
            if (beside == null) {
                joined.add(one);
            } else {
                beside[1] = one[1];
            }
        }
        for (double[] one : joined) {
            one[0] = Math.max(one[0], whole[0]);
            one[1] = Math.min(one[1], whole[1]);
            one[2] = Math.max(one[2], whole[2]);
            one[3] = Math.min(one[3], whole[3]);
        }
        return joined;
    }

    private static double[] cuts(double low, double high) {
        TreeSet<Double> out = new TreeSet<Double>(Arrays.asList(low, high));
        for (int i = (int) Math.floor((low - 0.3) * 16.0); i <= (high + 0.3) * 16.0; i++) {
            for (double at : new double[]{i / 16.0 - 0.3, i / 16.0 + 0.3}) {
                if (at > low + EDGE && at < high - EDGE) {
                    out.add(at);
                }
            }
        }
        return out.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private boolean fits(double x, double y, double z) {
        return fits(x, y, z, 0.3);
    }

    private boolean fits(double x, double y, double z, double wide) {
        p.copyFrom(from);
        p.minX = x - wide;
        p.maxX = x + wide;
        p.minY = y;
        p.maxY = y + 1.8;
        p.minZ = z - wide;
        p.maxZ = z + wide;
        return movement.fits(p);
    }

    private static double outside(double[] rect, double wider, double x, double z) {
        return Math.hypot(Math.max(0.0, Math.max(rect[0] - wider - x, x - rect[1] - wider)), Math.max(0.0, Math.max(rect[2] - wider - z, z - rect[3] - wider)));
    }
}
