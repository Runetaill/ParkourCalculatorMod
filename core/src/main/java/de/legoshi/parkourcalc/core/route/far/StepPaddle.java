package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepPaddle {

    private static final int LEGS = 4;
    private static final int LINES = 8;
    private static final int LONGEST = 90;
    private static final int LONGEST_LEG = 24;
    private static final int FRESH = 40;
    private static final int ANEW = 5000;
    private static final int ASKS = 64;
    private static final double BELOW = 4.0;
    private static final double ABOVE = 1.3;
    private static final double GLIDES = 10.0;
    private static final double NEVER = 1.0e9;
    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;

    interface Taker {

        boolean takes(int start, FastPlayer end, int[] keys, float[] yaws);
    }

    private static final class Line {

        private int start;
        private final int[] lasts = new int[LEGS];
        private final int[] held = new int[LEGS];
        private final double[] yaws = new double[LEGS];
        private final boolean[] aims = new boolean[LEGS];
        private double toX;
        private double toZ;
        private double glides;

        private Line copy() {
            Line out = new Line();
            out.start = start;
            System.arraycopy(lasts, 0, out.lasts, 0, LEGS);
            System.arraycopy(held, 0, out.held, 0, LEGS);
            System.arraycopy(yaws, 0, out.yaws, 0, LEGS);
            System.arraycopy(aims, 0, out.aims, 0, LEGS);
            out.toX = toX;
            out.toZ = toZ;
            out.glides = glides;
            return out;
        }
    }

    private final FastWorld world;
    private final List<FastPlayer> starts;
    private final StepLand.Node to;
    private final HopGoal goal;
    private final double low;
    private final double high;
    private final double[][] rects;
    private final boolean sinks;
    private final Movement189 movement;
    private final SplittableRandom random;
    private final FastPlayer player = new FastPlayer();
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];
    private int ticks;
    private double miss;
    private double least;

    StepPaddle(FastWorld world, List<FastPlayer> starts, StepLand.Node to, HopGoal goal, long seed) {
        this.world = world;
        this.starts = starts;
        this.to = to;
        this.goal = goal;
        boolean wet = !to.stands() && !to.hangs();
        this.low = wet ? goal.low() : to.height;
        this.high = wet ? to.height + 1.0 : to.height + ABOVE;
        this.rects = wet ? new double[][]{goal.box()} : to.rects;
        this.sinks = to.dips();
        this.movement = Movement189.on(world);
        this.random = new SplittableRandom(seed);
    }

    double least() {
        return least;
    }

    void gathers(int most, BooleanSupplier over, Taker taker) {
        Line[] best = new Line[LINES];
        double[] misses = new double[LINES];
        least = NEVER;
        for (int round = 0; round < most; round++) {
            if (round % ASKS == 0 && over.getAsBoolean()) {
                return;
            }
            int since = round % ANEW;
            if (since == 0) {
                Arrays.fill(best, null);
                Arrays.fill(misses, NEVER);
            }
            int slot = random.nextInt(LINES);
            Line line = since < FRESH || best[slot] == null || random.nextInt(5) == 0 ? fresh() : changed(best[slot]);
            miss = NEVER;
            if (plays(line)) {
                miss = -1.0 / ticks;
                if (taker.takes(line.start, player.copy(), Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks))) {
                    least = 0.0;
                    return;
                }
            }
            least = Math.min(least, Math.max(0.0, miss));
            if (miss <= misses[slot]) {
                misses[slot] = miss;
                best[slot] = line;
            }
        }
    }

    private Line fresh() {
        Line line = new Line();
        line.start = random.nextInt(starts.size());
        aims(line);
        FastPlayer from = starts.get(line.start);
        double way = StepDart.heading(line.toX - from.posX, line.toZ - from.posZ);
        int legs = 1 + random.nextInt(LEGS);
        for (int leg = 0; leg < LEGS; leg++) {
            line.lasts[leg] = leg < LEGS - legs ? 0 : 1 + random.nextInt(LONGEST_LEG);
            line.aims[leg] = leg == LEGS - 1 || random.nextInt(4) == 0;
            line.yaws[leg] = way + 70.0 * StepDart.gauss(random);
            line.held[leg] = held();
        }
        line.glides = GLIDES * random.nextDouble();
        return line;
    }

    private int held() {
        int kind = random.nextInt(8);
        return kind < 5 ? RUNS | FastMovement.JUMP : kind < 6 ? RUNS : kind < 7 ? 0 : FastMovement.W | FastMovement.SNEAK;
    }

    private void aims(Line line) {
        double[] rect = rects[random.nextInt(rects.length)];
        line.toX = rect[0] + (rect[1] - rect[0]) * random.nextDouble();
        line.toZ = rect[2] + (rect[3] - rect[2]) * random.nextDouble();
    }

    private Line changed(Line of) {
        Line line = of.copy();
        for (int change = 1 + random.nextInt(3); change > 0; change--) {
            int leg = random.nextInt(LEGS);
            switch (random.nextInt(7)) {
                case 0:
                    aims(line);
                    break;
                case 1:
                    line.glides = Math.max(0.0, line.glides + 2.0 * StepDart.gauss(random));
                    break;
                case 2:
                    line.held[leg] = held();
                    break;
                case 3:
                    line.start = random.nextInt(starts.size());
                    break;
                case 4:
                    line.lasts[leg] = Math.max(0, line.lasts[leg] + random.nextInt(7) - 3);
                    break;
                default:
                    line.yaws[leg] += (random.nextBoolean() ? 25.0 : 4.0) * StepDart.gauss(random);
                    break;
            }
        }
        return line;
    }

    private boolean plays(Line line) {
        FastPlayer from = starts.get(line.start);
        player.copyFrom(from);
        double floor = Math.min(from.posY, to.height) - BELOW;
        int leg = 0;
        int since = 0;
        for (ticks = 0; ticks < LONGEST; ) {
            while (leg < LEGS - 1 && since >= line.lasts[leg]) {
                leg++;
                since = 0;
            }
            double yaw = line.aims[leg] ? StepDart.heading(line.toX - player.posX - line.glides * player.motionX, line.toZ - player.posZ - line.glides * player.motionZ) : line.yaws[leg];
            player.yaw = StepDart.wrapped(yaw);
            keys[ticks] = line.held[leg];
            yaws[ticks] = player.yaw;
            movement.tick(player, line.held[leg]);
            ticks++;
            since++;
            if (goal.reached(player, world)) {
                return true;
            }
            if (player.posY < floor) {
                return false;
            }
            double off = sinks && !goal.floats(player) ? NEVER : Math.max(0.0, low - player.posY) + 0.3 * Math.max(0.0, player.posY - high);
            if (off < miss) {
                miss = Math.min(miss, off + aside());
            }
        }
        return false;
    }

    private double aside() {
        double out = NEVER;
        for (double[] rect : rects) {
            double x = Math.max(0.0, Math.max(rect[0] - player.posX, player.posX - rect[1]));
            double z = Math.max(0.0, Math.max(rect[2] - player.posZ, player.posZ - rect[3]));
            out = Math.min(out, Math.sqrt(x * x + z * z));
        }
        return out;
    }
}
