package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.Arrays;
import java.util.SplittableRandom;

final class WildWave {

    static final class Stretch {
        int index;
        final int size;
        private final int[] keys;
        private final float[] yaws;
        private final FastPlayer[] old;
        private final RouteGoal goal;
        private final GoalReach reach;
        private WildTrim mends;
        private RouteEngine.Found found;
        int rounds;
        boolean played;

        Stretch(WildCourse course, int index) {
            WildCourse.Window window = course.windows.get(index);
            this.index = index;
            size = window.to - window.from;
            keys = Arrays.copyOfRange(course.keys, window.from, window.to);
            yaws = Arrays.copyOfRange(course.yaws, window.from, window.to);
            old = Arrays.copyOfRange(course.states, window.from, window.to + 1);
            goal = window.goal;
            reach = GoalReach.of(goal);
        }
    }

    private static final int FIRST = 32;
    private static final int MOST = 256;
    private static final int TRIES = 8;
    private static final int CELLS = 4;
    private static final int GROUPS = 64;
    private static final int BINS = 64;
    private static final int ARRIVALS = 8;
    private static final int NEARLY = 8;
    private static final int BACK = 2;
    private static final int AHEAD = 8;
    private static final double LOWEST = -14.0;
    private static final double HIGHEST = 10.0;
    private static final int RANKS = 1 << 16;
    private static final double STEP = (RANKS - 1) / (HIGHEST - LOWEST);
    private static final int BIN = 1 << 8;
    private static final double PLACES = 16.0;
    private static final double SPEEDS = 64.0;
    private static final double RISES = 1.5;
    private static final double CARRIES = 7.0;
    private static final long NONE = Long.MAX_VALUE;
    private static final int RUN = FastMovement.W | FastMovement.SPRINT;
    private static final int[] HELD = {RUN, RUN, RUN, RUN, RUN, RUN, RUN, RUN | FastMovement.A, RUN | FastMovement.D, FastMovement.S | FastMovement.SPRINT, FastMovement.SPRINT, FastMovement.W};

    private final FastWorld[] worlds;
    private final Movement189 movement;
    private final SplittableRandom random;
    private Stretch stretch;
    private int[] keys;
    private float[] yaws;
    private FastPlayer[] old;
    private GoalReach goal;
    private int size;
    private int width;
    private int row;

    private double perBlock;
    private double coasts;
    private double chance;
    private double gain;

    private FastPlayer[] now = new FastPlayer[0];
    private FastPlayer[] next = new FastPlayer[0];
    private int[] nowRow;
    private int[] nextRow;
    private int[][] parents = new int[0][];
    private int[][] wayKeys;
    private float[][] wayYaws;
    private boolean[][] stands;
    private int[] someKeys;
    private float[] someYaws;
    private int[] someRows;
    private byte[] someGroups;
    private long[] cells;
    private int used;
    private final long[] arrivals = new long[ARRIVALS];
    private final long[] nearly = new long[NEARLY];
    private final int[] top = new int[GROUPS];
    private final int[] count = new int[GROUPS];
    private final int[] bins = new int[GROUPS * BINS];
    private final double[] share = new double[GROUPS];
    private final double[] cut = new double[GROUPS];

    WildWave(FastWorld world, SplittableRandom random) {
        worlds = new FastWorld[]{world};
        movement = Movement189.on(world);
        this.random = random;
    }

    void plays(Stretch stretch, RouteEngine.Found found) {
        this.stretch = stretch;
        keys = stretch.keys;
        yaws = stretch.yaws;
        old = stretch.old;
        goal = stretch.reach;
        size = stretch.size;
        width = Math.min(MOST, FIRST << Math.min(3, stretch.rounds));
        widens();
        weighs();
        wave(found);
    }

    float off(Stretch of, int[] keys, float[] yaws) {
        FastPlayer p = next[0];
        FastPlayer end = of.old[of.size];
        p.copyFrom(of.old[0]);
        for (int t = 0; t < keys.length; t++) {
            p.yaw = yaws[t];
            movement.tick(p, keys[t]);
        }
        return (float) Math.hypot(p.posX - end.posX + CARRIES * (p.motionX - end.motionX), p.posZ - end.posZ + CARRIES * (p.motionZ - end.motionZ));
    }

    private void widens() {
        if (now.length < width) {
            now = players(width);
            next = players(width);
            nowRow = new int[width];
            nextRow = new int[width];
            someKeys = new int[width * TRIES];
            someYaws = new float[width * TRIES];
            someRows = new int[width * TRIES];
            someGroups = new byte[width * TRIES];
            cells = new long[width * CELLS];
        }
        if (parents.length < size || parents[0].length < width) {
            int longest = Math.max(size, parents.length);
            parents = new int[longest][width];
            wayKeys = new int[longest][width];
            wayYaws = new float[longest][width];
            stands = new boolean[longest][width];
        }
        used = width * CELLS;
    }

    private static FastPlayer[] players(int width) {
        FastPlayer[] out = new FastPlayer[width];
        for (int i = 0; i < width; i++) {
            out[i] = new FastPlayer();
        }
        return out;
    }

    private void weighs() {
        perBlock = 12.5 * Math.pow(3.5, -random.nextDouble());
        coasts = 2.0 + 5.0 * random.nextDouble();
        chance = 0.1 + 0.4 * random.nextDouble();
        gain = 0.3 + 0.7 * random.nextDouble();
    }

    private void wave(RouteEngine.Found found) {
        int ticks = size - 1;
        Arrays.fill(cells, 0, used, NONE);
        now[0].copyFrom(old[0]);
        nowRow[0] = 0;
        int kept = 1;
        long since = System.nanoTime();
        for (int t = 0; t < ticks && kept > 0; t++) {
            Arrays.fill(arrivals, NONE);
            grows(t, kept);
            Arrays.sort(arrivals);
            for (int i = 0; i < ARRIVALS && arrivals[i] != NONE; i++) {
                offers((int) arrivals[i], kept, t, found);
            }
            if (t + 1 == ticks) {
                mends(t, kept, found, System.nanoTime() - since);
                return;
            }
            kept = keeps(t, kept);
        }
    }

    private void grows(int t, int kept) {
        FastPlayer p = next[0];
        FastPlayer end = old[size];
        for (int i = 0; i < width * TRIES; i++) {
            int parent = i % kept;
            int at = Math.min(nowRow[parent], size - 1);
            draws(i, keys[at], yaws[at], now[parent].yaw);
            plays(p, now[parent], i);
            double score = score(p, t + 1);
            if (score < LOWEST) {
                continue;
            }
            someRows[i] = row;
            someGroups[i] = group(p);
            long rank = RANKS - 1 - (long) Math.min(RANKS - 1, (score - LOWEST) * STEP);
            int cell = (int) ((cell(p, PLACES) >>> 1) % used);
            cells[cell] = Math.min(cells[cell], rank << 32 | i);
            if (goal.reached(p) && p.isLevelWith(end) && p.sprinting == end.sprinting) {
                double x = p.posX - end.posX + CARRIES * (p.motionX - end.motionX);
                double z = p.posZ - end.posZ + CARRIES * (p.motionZ - end.motionZ);
                int slot = (int) ((cell(p, 40.0) >>> 1) % ARRIVALS);
                arrivals[slot] = Math.min(arrivals[slot], (long) (Math.min(1000.0, x * x + z * z) * 1.0e6) << 32 | i);
            }
        }
    }

    private void plays(FastPlayer p, FastPlayer from, int some) {
        p.copyFrom(from);
        p.yaw = someYaws[some];
        movement.tick(p, someKeys[some]);
    }

    private void draws(int i, int oldKeys, float oldYaw, float yaw) {
        double way = random.nextDouble();
        someYaws[i] = way < 0.4 ? oldYaw + 8.0F * spread() : way < 0.75 ? yaw + 6.0F * spread() : yaw + (float) (random.nextDouble() * 360.0 - 180.0);
        if (random.nextBoolean()) {
            someKeys[i] = oldKeys;
        } else {
            int held = HELD[random.nextInt(HELD.length)];
            someKeys[i] = random.nextInt(3) == 0 ? held | FastMovement.JUMP : held;
        }
    }

    private float spread() {
        long some = random.nextLong();
        long sum = (some & 0xffffL) + (some >>> 16 & 0xffffL) + (some >>> 32 & 0xffffL) + (some >>> 48);
        return (sum - 0x1fffeL) * (1.7320508F / 0x10000);
    }

    private double score(FastPlayer p, int t) {
        double best = Double.NEGATIVE_INFINITY;
        double placeX = p.posX + coasts * p.motionX;
        double placeZ = p.posZ + coasts * p.motionZ;
        for (int k = Math.max(0, t - BACK); k <= Math.min(size, t + AHEAD); k++) {
            FastPlayer to = old[k];
            double x = placeX - to.posX - coasts * to.motionX;
            double z = placeZ - to.posZ - coasts * to.motionZ;
            double y = Math.abs(p.posY - to.posY) + RISES * Math.abs(p.motionY - to.motionY);
            double score = k - t - (Math.sqrt(x * x + z * z) + y) * perBlock;
            if (score > best) {
                best = score;
                row = k;
            }
        }
        return best;
    }

    private static long cell(FastPlayer p, double places) {
        long h = mixed(mixed(mixed(7L, floor(p.posX * places)), floor(p.posZ * places)), floor(p.posY * 16.0));
        h = mixed(mixed(mixed(h, floor(p.motionX * SPEEDS)), floor(p.motionZ * SPEEDS)), floor(p.motionY * 16.0));
        h = mixed(h, (p.onGround ? 1 : 0) | (p.sprinting ? 2 : 0) | (p.sneaking ? 4 : 0) | (p.inWater ? 8 : 0) | (p.jumpTicks > 0 ? 16 : 0));
        return h ^ h >>> 32;
    }

    private static byte group(FastPlayer p) {
        return (byte) (mixed(mixed(mixed(3L, Math.round(p.posY * 1000.0)), Math.round(p.motionY * 1000.0)), p.onGround ? 1L : 0L) >>> 20 & GROUPS - 1);
    }

    private static long floor(double value) {
        return (long) Math.floor(value);
    }

    private static long mixed(long h, long value) {
        long mixed = (h ^ value) * 0x9E3779B97F4A7C15L;
        return mixed ^ mixed >>> 29;
    }

    private int keeps(int t, int from) {
        int all = shares();
        double free = all <= width ? 0.0 : chance * width / (all - (1.0 - chance) * width);
        int kept = 0;
        for (int i = 0; i < used; i++) {
            long cell = cells[i];
            cells[i] = NONE;
            if (cell == NONE || kept == width) {
                continue;
            }
            int some = (int) cell;
            double edge = cut[someGroups[some]] - bin(cell);
            if (edge < 1.0 && random.nextDouble() >= edge && random.nextDouble() >= free) {
                continue;
            }
            FastPlayer p = next[kept];
            int parent = some % from;
            plays(p, now[parent], some);
            nextRow[kept] = someRows[some];
            parents[t][kept] = parent;
            wayKeys[t][kept] = someKeys[some];
            wayYaws[t][kept] = someYaws[some];
            stands[t][kept] = p.onGround;
            kept++;
        }
        FastPlayer[] players = now;
        now = next;
        next = players;
        int[] rows = nowRow;
        nowRow = nextRow;
        nextRow = rows;
        return kept;
    }

    private int bin(long cell) {
        return Math.min(BINS - 1, ((int) (cell >>> 32) - top[someGroups[(int) cell]]) / BIN);
    }

    private int shares() {
        Arrays.fill(top, RANKS);
        Arrays.fill(count, 0);
        Arrays.fill(bins, 0);
        int all = 0;
        int least = RANKS;
        for (int i = 0; i < used; i++) {
            long cell = cells[i];
            if (cell != NONE) {
                int group = someGroups[(int) cell];
                top[group] = Math.min(top[group], (int) (cell >>> 32));
                least = Math.min(least, top[group]);
                count[group]++;
                all++;
            }
        }
        if (all <= width) {
            Arrays.fill(cut, BINS);
            return all;
        }
        for (int i = 0; i < used; i++) {
            long cell = cells[i];
            if (cell != NONE) {
                bins[someGroups[(int) cell] * BINS + bin(cell)]++;
            }
        }
        for (int g = 0; g < GROUPS; g++) {
            share[g] = Math.exp(-gain * (top[g] - least) / STEP);
        }
        double most = level((1.0 - chance) * width);
        for (int g = 0; g < GROUPS; g++) {
            double left = Math.min(count[g], most * share[g]);
            int bin = 0;
            while (bin < BINS && left >= bins[g * BINS + bin]) {
                left -= bins[g * BINS + bin++];
            }
            cut[g] = bin == BINS ? BINS : bin + left / bins[g * BINS + bin];
        }
        return all;
    }

    private double level(double wanted) {
        double low = 0.0;
        double high = 2.0 * width;
        for (int k = 0; k < 20; k++) {
            double mid = 0.5 * (low + high);
            double sum = 0.0;
            for (int g = 0; g < GROUPS; g++) {
                sum += Math.min(count[g], mid * share[g]);
            }
            low = sum < wanted ? mid : low;
            high = sum < wanted ? high : mid;
        }
        return low;
    }

    private void mends(int t, int kept, RouteEngine.Found found, long nanos) {
        Stretch of = stretch;
        of.found = found;
        if (of.mends == null) {
            RouteEngine.Task task = new RouteEngine.Task(worlds[0], worlds, old[0], of.goal, 1, () -> of.size, () -> false, Thread::new);
            of.mends = new WildTrim(task, worlds, keys, yaws, () -> of.size, () -> false, (someKeys, someYaws) -> of.found.take(someKeys, someYaws), random.split());
            of.mends.keepsTicks();
        }
        WildTrim mends = of.mends;
        Arrays.fill(nearly, NONE);
        for (int i = 0; i < used; i++) {
            long cell = cells[i];
            if (cell != NONE) {
                int slot = (int) ((schedule((int) cell % kept, t) >>> 1) % NEARLY);
                nearly[slot] = Math.min(nearly[slot], cell);
            }
        }
        for (long cell : nearly) {
            if (cell != NONE) {
                offers((int) cell, kept, t, (someKeys, someYaws) -> {
                    mends.adds(someKeys, someYaws);
                    return false;
                });
            }
        }
        if (mends.fits()) {
            mends.run(nanos);
        }
    }

    private long schedule(int at, int t) {
        long h = 1L;
        for (int i = t - 1; i >= 0; i--) {
            h = mixed(h, stands[i][at] ? 1L : 0L);
            at = parents[i][at];
        }
        return h ^ h >>> 32;
    }

    private boolean offers(int some, int kept, int t, RouteEngine.Found found) {
        int[] outKeys = new int[t + 1];
        float[] outYaws = new float[t + 1];
        outKeys[t] = someKeys[some];
        outYaws[t] = someYaws[some];
        int at = some % kept;
        for (int i = t - 1; i >= 0; i--) {
            outKeys[i] = wayKeys[i][at];
            outYaws[i] = wayYaws[i][at];
            at = parents[i][at];
        }
        return found.take(outKeys, outYaws);
    }
}
