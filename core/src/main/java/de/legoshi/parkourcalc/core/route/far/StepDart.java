package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.Arrays;
import java.util.Random;

final class StepDart {

    static final double PAST = 3.0;
    private static final double MISSED = 6.0;
    private static final double BELOW = 4.0;
    private static final int LONGEST = 120;
    private static final int LONGEST_FALL = 60;
    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;
    private static final int SOAKED = Movement189.MEDIUM_WATER | Movement189.MEDIUM_LAVA;
    private static final double WIDEST = 80.0;
    private static final double NARROWER = 4.0;
    private static final double BENDS = 2.2;
    private static final double BENT = 0.35;
    private static final int LONGEST_BEND = 9;
    private static final double RUN_UP = 3.5;
    private static final int LONGEST_CLIMB = 24;
    private static final double SPRINGS = 0.1;
    private static final double RESTS = 0.8;
    private static final double MOST_CURVE = 1.1;
    private static final double EDGE = 1.0e-3;
    private static final double[] CARRY = new double[LONGEST_FALL + 1];
    private static final double[] PUSH = new double[LONGEST_FALL + 1];

    static {
        for (int k = 1; k <= LONGEST_FALL; k++) {
            CARRY[k] = 1.0 + CARRY[k - 1] * MovementRules.AIR_DRAG;
            PUSH[k] = PUSH[k - 1] + MovementRules.SPRINT_AIR_PUSH * CARRY[k];
        }
    }

    private final StepDarts darts;
    private final Random random;
    private final Movement189 movement;
    private final FastPlayer p = new FastPlayer();
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];
    private double spread;
    private double toX;
    private double toZ;
    private double side;
    private double curve;
    private boolean rests;
    private int crossing;

    StepDart(StepDarts darts, Random random) {
        this.darts = darts;
        this.random = random;
        this.movement = Movement189.on(darts.world(0));
    }

    int[] keys(int ticks) {
        return Arrays.copyOf(keys, ticks);
    }

    float[] yaws(int ticks) {
        return Arrays.copyOf(yaws, ticks);
    }

    void flies(StepDarts.Held from, StepDarts.Aim aim) {
        p.copyFrom(from.at.player);
        boolean hangs = !p.onGround && p.medium != 0;
        boolean leaves = !hangs && (!p.onGround || p.motionY > SPRINGS);
        boolean walks = from.at.node.stands() && random.nextInt(8) == 0;
        aims(aim.to);
        double way = heading(toX - p.posX, toZ - p.posZ);
        double runs = random.nextInt(4) == 0 ? random.nextInt(360) : way + off();
        double jumps = way + off();
        double bends = way + BENDS * off();
        int bent = random.nextDouble() < BENT ? 1 + random.nextInt(LONGEST_BEND) : 0;
        int run = random.nextInt(5) < 2 ? 0 : 1 + (int) (-Math.log(1.0 - random.nextDouble()) * RUN_UP);
        if (hangs) {
            runs = random.nextBoolean() ? 90 * random.nextInt(4) : random.nextInt(360);
            run = random.nextInt(4) == 0 ? 0 : random.nextInt(LONGEST_CLIMB);
        }
        if (leaves) {
            bent = random.nextInt(2) * random.nextInt(LONGEST_BEND);
        }
        int stops = walks && random.nextInt(3) == 0 ? run + 1 : hangs && run > 0 && random.nextBoolean() ? run : LONGEST;
        boolean sneaks = hangs && random.nextInt(6) == 0;
        boolean swims = (p.medium & SOAKED) != 0 && random.nextInt(4) != 0;
        crossing = aim.crossing(random);
        flies(from, aim, hangs, leaves, walks, runs, jumps, bends, run, bent, stops, sneaks, swims);
    }

    private void flies(StepDarts.Held from, StepDarts.Aim aim, boolean hangs, boolean leaves, boolean walks, double runs, double jumps, double bends,
                       int run, int bent, int stops, boolean sneaks, boolean swims) {
        double height = aim.to.height;
        boolean dry = false;
        boolean crosses = true;
        int air = 0;
        int start = from.at.tick;
        for (int t = 0; t < LONGEST; t++) {
            if (t >= stops && (p.onGround || hangs && p.medium != 0)) {
                darts.lands(from, this, p, t);
                return;
            }
            int k = RUNS;
            double yaw;
            boolean flies = leaves;
            if (leaves) {
                if (air < bent) {
                    yaw = bends;
                } else {
                    int fall = falls(p.posY, p.motionY, height);
                    if (fall == 0 && p.posY < height - BELOW && !aim.to.stands() && !aim.to.hangs()) {
                        return;
                    }
                    yaw = steers(crossing > air && fall > 0 ? Math.min(fall, crossing - air) : fall);
                    if (rests && Double.isNaN(yaw)) {
                        k = 0;
                        yaw = p.yaw;
                    }
                }
            } else if (hangs || p.onGround) {
                yaw = t < run ? runs : jumps;
                k |= t < run && sneaks ? FastMovement.SNEAK : 0;
                k |= t >= run && !walks && !hangs ? FastMovement.JUMP : 0;
                leaves = t >= run && (hangs || !walks);
            } else {
                yaw = jumps;
                leaves = true;
            }
            if (swims && (p.medium & SOAKED) != 0) {
                k |= FastMovement.JUMP;
            }
            boolean aloft = !p.onGround;
            double before = p.posY;
            keys[t] = k;
            yaws[t] = (float) Math.IEEEremainder(yaw, 360.0);
            p.yaw = yaws[t];
            movement.world(darts.world(start + t));
            movement.tick(p, k);
            dry |= p.medium == 0;
            air += flies ? 1 : 0;
            if (crosses && air > 0 && before > height + EDGE && p.posY < height + EDGE) {
                aim.crosses(air);
                crosses = false;
                crossing = 0;
            }
            if (darts.reaches(p)) {
                darts.ends(from, keys(t + 1), yaws(t + 1));
                return;
            }
            if (start + t + 1 >= darts.best() || darts.isBelow(p) || leaves && !p.onGround && p.motionY < 0.0 && p.posY < height - MISSED) {
                return;
            }
            boolean later = t > run + 1;
            if (leaves && (p.onGround ? aloft || later : p.medium != 0 && later && (dry || !hangs))) {
                darts.lands(from, this, p, t + 1);
                return;
            }
        }
    }

    private void aims(StepLand.Node to) {
        double[] rect = to.rects.length > 0 ? to.rects[random.nextInt(to.rects.length)] : to.region;
        toX = rect[0] + random.nextDouble() * (rect[1] - rect[0]);
        toZ = rect[2] + random.nextDouble() * (rect[3] - rect[2]);
        spread = WIDEST * Math.exp(-NARROWER * random.nextDouble());
        side = random.nextBoolean() ? 1.0 : -1.0;
        curve = random.nextInt(3) == 0 ? 0.0 : MOST_CURVE * random.nextDouble();
        rests = random.nextInt(4) == 0;
    }

    private double steers(int fall) {
        double x = toX - p.posX - CARRY[fall] * p.motionX;
        double z = toZ - p.posZ - CARRY[fall] * p.motionZ;
        if (fall == 0) {
            return heading(toX - p.posX, toZ - p.posZ);
        }
        double part = Math.sqrt(x * x + z * z) / PUSH[fall];
        if (rests && part < RESTS) {
            return Double.NaN;
        }
        return heading(x, z) + (part < 1.0 && !rests ? side * curve * Math.toDegrees(Math.acos(part)) : 0.0);
    }

    private double off() {
        return random.nextGaussian() * spread;
    }

    private static double heading(double x, double z) {
        return Math.toDegrees(Math.atan2(-x, z));
    }

    private static int falls(double y, double speed, double to) {
        for (int k = 1; k <= LONGEST_FALL; k++) {
            double next = y + speed;
            if (y >= to - EDGE && next < to + EDGE && speed < 0.0) {
                return k;
            }
            y = next;
            speed = (speed - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            if (y < to && speed < 0.0) {
                return 0;
            }
        }
        return 0;
    }
}
