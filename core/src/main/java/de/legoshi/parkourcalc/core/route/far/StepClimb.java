package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepClimb {

    interface Lands {
        boolean lands(int[] keys, float[] yaws);
    }

    static final double FAR = 1000.0;
    private static final int RUN = FastMovement.W | FastMovement.SPRINT;
    private static final int[] HELD = {RUN, RUN, RUN, RUN | FastMovement.JUMP, 0, FastMovement.S, RUN | FastMovement.A, RUN | FastMovement.D};
    private static final int ALIKE = 3;
    static final double CLEAR = 0.12;
    private static final double SPREAD = 0.05;
    private static final int STALE = 25_000;
    private static final int KINDS = 10;
    private static final int TURNS = 6;
    private static final int HOLDS = 8;
    private static final int SHORT = 4;
    private static final int LONG = 16;
    private static final int SHIFTS = 12;
    private static final double WIDE = 60.0;
    private static final double FINE = 10.0;
    private static final double WARM = 0.5;
    private static final double COLD = 0.002;
    private static final double COOLS = 0.9998;
    private static final double ABOVE = 1.2;
    private static final double BELOW = 0.8;
    private static final double LOWER = 2.0;
    private static final double HIGHER = 0.1;
    private static final double UNSEEN = 5.0;
    private static final double LEAST = 0.01;
    private static final double EXACT = 1.0e-3;
    private static final double SPRINGS = 0.2;
    private static final double HALF = 0.299;
    private static final double HANGS = 0.5;

    private final Movement189 movement;
    private final FastPlayer from;
    private final StepLand.Node[] way;
    private final double[] floors;
    private final int ticks;
    private final SplittableRandom random;
    private final FastPlayer p = new FastPlayer();
    private int landed;
    private final List<Double> nearest = new ArrayList<Double>();

    StepClimb(FastWorld world, FastPlayer from, List<StepLand.Node> way, int ticks, long seed) {
        this.movement = Movement189.on(world);
        this.from = from.copy();
        this.way = way.toArray(new StepLand.Node[0]);
        this.ticks = ticks;
        this.random = new SplittableRandom(seed);
        this.floors = new double[way.size()];
        double low = Double.POSITIVE_INFINITY;
        for (int i = way.size() - 1; i >= 0; i--) {
            low = Math.min(low, this.way[i].height);
            floors[i] = Math.min(low, i == 0 ? from.posY : this.way[i - 1].height) - BELOW;
        }
    }

    boolean settles() {
        return nearest.size() >= ALIKE && nearest.get(0) > CLEAR && nearest.get(ALIKE - 1) - nearest.get(0) < SPREAD;
    }

    double climbs(int flights, BooleanSupplier over, Lands lands) {
        double all = Double.POSITIVE_INFINITY;
        int flown = 0;
        while (flown < flights && !settles() && !over.getAsBoolean()) {
            float[] yaws = new float[ticks];
            int[] keys = new int[ticks];
            float[] turned = new float[ticks];
            int[] held = new int[ticks];
            begins(keys, yaws);
            double now = misses(keys, yaws);
            double best = now;
            double heat = WARM;
            int stale = 0;
            for (; stale < STALE && flown < flights && ((flown & 63) != 0 || !over.getAsBoolean()); flown++) {
                changes(keys, yaws, held, turned);
                double miss = misses(held, turned);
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
                best = Math.min(best, miss);
            }
            if (stale >= STALE) {
                nearest.add(best);
                Collections.sort(nearest);
            }
            all = Math.min(all, best);
        }
        return all;
    }

    private void begins(int[] keys, float[] yaws) {
        double aim = Math.toDegrees(Math.atan2(from.posX - way[0].x, way[0].z - from.posZ));
        for (int i = 0; i < ticks; i++) {
            yaws[i] = (float) (aim + spread() * WIDE);
            keys[i] = HELD[random.nextInt(HELD.length)];
        }
    }

    private void changes(int[] keys, float[] yaws, int[] held, float[] turned) {
        int kind = random.nextInt(KINDS);
        int at = random.nextInt(ticks);
        int shift = random.nextInt(SHIFTS) == 0 ? random.nextBoolean() ? 1 : -1 : 0;
        for (int i = 0; i < ticks; i++) {
            int was = i < at ? i : Math.max(0, Math.min(ticks - 1, i + shift));
            held[i] = keys[was];
            turned[i] = yaws[was];
        }
        int until = Math.min(ticks, at + 1 + random.nextInt(kind < TURNS - 1 ? SHORT : LONG));
        double turn = spread() * (random.nextBoolean() ? WIDE : FINE);
        int keysThen = HELD[random.nextInt(HELD.length)];
        float yaw = (float) (random.nextDouble() * 360.0);
        for (int i = at; i < until; i++) {
            turned[i] = kind < TURNS ? turned[i] + (float) turn : kind < HOLDS ? turned[i] : yaw;
            held[i] = kind < TURNS ? held[i] : keysThen;
        }
    }

    private double spread() {
        return Math.sqrt(-2.0 * Math.log(1.0 - random.nextDouble())) * Math.cos(2.0 * Math.PI * random.nextDouble());
    }

    private double misses(int[] keys, float[] yaws) {
        p.copyFrom(from);
        int stage = 0;
        double best = Double.POSITIVE_INFINITY;
        double crossed = Double.POSITIVE_INFINITY;
        double high = Double.NEGATIVE_INFINITY;
        double low = Double.POSITIVE_INFINITY;
        for (int i = 0; i < ticks && p.posY > floors[stage]; i++) {
            p.yaw = yaws[i];
            StepLand.Node to = way[stage];
            double height = to.height;
            boolean over = p.posY >= height - EXACT;
            boolean stood = p.onGround;
            double before = over ? aside(to, p.posX, p.posZ) : 0.0;
            movement.tick(p, keys[i]);
            double aside = aside(to, p.posX, p.posZ);
            boolean there = aside == 0.0 && (to.hangs() ? Math.abs(p.posY - to.height) < HANGS : p.onGround && Math.abs(p.posY - to.height) < LEAST);
            if (there && stage == way.length - 1) {
                landed = i + 1;
                return 0.0;
            }
            if (there) {
                stage++;
                best = Double.POSITIVE_INFINITY;
                crossed = Double.POSITIVE_INFINITY;
                high = Double.NEGATIVE_INFINITY;
                low = Double.POSITIVE_INFINITY;
                continue;
            }
            high = Math.max(high, p.posY);
            low = Math.min(low, p.posY);
            if (!to.hangs() && over && p.posY < height - EXACT) {
                crossed = Math.min(crossed, LEAST + before);
            }
            boolean may = to.hangs() || stood || p.onGround || p.posY >= height - EXACT || high < height - EXACT;
            if (may && p.motionY <= SPRINGS && p.posY <= to.height + ABOVE && p.posY >= to.height - BELOW) {
                best = Math.min(best, LEAST + aside + LOWER * Math.max(0.0, to.height - p.posY) + HIGHER * Math.max(0.0, p.posY - to.height));
            }
        }
        double height = way[stage].height;
        best = crossed < FAR ? crossed : best;
        double miss = best < UNSEEN * FAR ? best : UNSEEN + Math.max(0.0, Math.max(low - height, height - high));
        return FAR * (way.length - 1 - stage) + miss;
    }

    private static double aside(StepLand.Node to, double x, double z) {
        if (!to.stands()) {
            return outside(to.region, 0.0, x, z);
        }
        double out = Double.POSITIVE_INFINITY;
        for (double[] rect : to.rects) {
            out = Math.min(out, outside(rect, HALF, x, z));
        }
        return out;
    }

    private static double outside(double[] rect, double wider, double x, double z) {
        return Math.hypot(Math.max(0.0, Math.max(rect[0] - wider - x, x - rect[1] - wider)), Math.max(0.0, Math.max(rect[2] - wider - z, z - rect[3] - wider)));
    }
}
