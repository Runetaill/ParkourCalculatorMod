package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.Arrays;
import java.util.SplittableRandom;

final class StepDart {

    static final double PAST = 3.0;
    private static final double MISSED = 6.0;
    private static final double BELOW = 4.0;
    private static final int LONGEST = 120;
    private static final int LONGEST_FALL = 60;
    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;
    static final int SOAKED = Movement189.MEDIUM_WATER | Movement189.MEDIUM_LAVA;
    private static final double WIDEST = 80.0;
    private static final double NARROWER = 4.0;
    private static final double BENDS = 2.2;
    private static final double BENT = 0.35;
    private static final int LONGEST_BEND = 9;
    private static final double RUN_UP = 3.5;
    private static final double BACK = 0.25;
    private static final int LONGEST_BACK = 10;
    private static final int LONGEST_RUN = 12;
    private static final double EDGES = 0.4;
    private static final int MORE = 6;
    private static final int LONGEST_CLIMB = 24;
    private static final double SPRINGS = 0.1;
    private static final double RESTS = 0.8;
    private static final double MOST_CURVE = 1.1;
    private static final double AGAIN = 0.75;
    private static final int STAYS = 3;
    private static final double CHANGE = 30.0;
    private static final double SLANTED = 45.0;
    private static final double HIGHER = 2.0;
    private static final double BELL = 1.7320508;
    private static final double ROUND = 14.02;
    private static final double ROUNDER = 3.79;
    private static final double ASIDE_1 = -12.153;
    private static final double ASIDE_2 = 4.2549;
    private static final double ASIDE_3 = -1.0731;
    private static final double SLIDES = 0.15;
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
    private final SplittableRandom random;
    private final Movement189 movement;
    private final FastPlayer p = new FastPlayer();
    private final FastPlayer stood = new FastPlayer();
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];
    private double spread;
    private Throw one;
    private int crossing;
    private double miss;

    static final class Throw implements Cloneable {
        private double toX;
        private double toZ;
        private double runs;
        private double jumps;
        private double bends;
        private double curve;
        private int run;
        private int bent;
        private int back;
        private double away;
        private boolean edges;
        private int stops;
        private boolean walks;
        private boolean rests;
        private boolean sneaks;
        private boolean swims;
        private int strafes;

        private Throw copy() {
            try {
                return (Throw) clone();
            } catch (CloneNotSupportedException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    StepDart(StepDarts darts, SplittableRandom random) {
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
        StepDarts.Near near = random.nextDouble() < AGAIN ? aim.near(random) : null;
        StepDarts.Held start = near == null || random.nextInt(4) < (darts.best() < Integer.MAX_VALUE ? STAYS : 1) ? from : near.from;
        p.copyFrom(start.at.player);
        one = near == null ? fresh(start, aim.to) : changed(near.how, aim.to);
        crossing = aim.crossing(random);
        miss = Double.POSITIVE_INFINITY;
        boolean lands = plays(start, aim);
        aim.nears(start, one, lands ? 0.0 : Math.min(miss, off(aim.to) + HIGHER * Math.abs(p.posY - aim.to.height)), random);
    }

    private Throw fresh(StepDarts.Held from, StepLand.Node to) {
        Throw out = new Throw();
        boolean hangs = !p.onGround && p.medium != 0;
        aims(out, to);
        spread = WIDEST * Math.exp(-NARROWER * random.nextDouble());
        double way = heading(out.toX - p.posX, out.toZ - p.posZ);
        out.walks = from.at.node.stands() && random.nextInt(8) == 0;
        out.runs = random.nextInt(4) == 0 ? random.nextInt(360) : way + off();
        out.jumps = way + off();
        out.bends = way + BENDS * off();
        out.bent = random.nextDouble() < BENT ? 1 + random.nextInt(LONGEST_BEND) : 0;
        out.run = random.nextInt(5) < 2 ? 0 : 1 + (int) (-Math.log(1.0 - random.nextDouble()) * RUN_UP);
        if (p.onGround && p.motionY <= SPRINGS && !out.walks && random.nextDouble() < BACK) {
            out.back = 1 + random.nextInt(LONGEST_BACK);
            out.away = out.jumps + 180.0 + off();
            out.runs = out.jumps + off();
            out.run = out.back + 1 + random.nextInt(LONGEST_RUN);
        }
        out.edges = !hangs && !out.walks && out.run > 0 && random.nextDouble() < EDGES;
        out.run += out.edges ? MORE : 0;
        if (hangs) {
            out.runs = random.nextBoolean() ? 90 * random.nextInt(4) : random.nextInt(360);
            out.run = random.nextInt(4) == 0 ? 0 : random.nextInt(LONGEST_CLIMB);
        } else if (!p.onGround || p.motionY > SPRINGS) {
            out.bent = random.nextInt(2) * random.nextInt(LONGEST_BEND);
        }
        out.stops = out.walks && random.nextInt(3) == 0 ? out.run + 1 : hangs && out.run > 0 && random.nextBoolean() ? out.run : LONGEST;
        out.sneaks = hangs && random.nextInt(6) == 0;
        out.swims = (p.medium & SOAKED) != 0 && random.nextInt(4) != 0;
        out.curve = random.nextInt(3) == 0 ? 0.0 : MOST_CURVE * (2.0 * random.nextDouble() - 1.0);
        out.rests = random.nextInt(4) == 0;
        out.strafes = strafe();
        return out;
    }

    private Throw changed(Throw of, StepLand.Node to) {
        Throw out = of.copy();
        spread = CHANGE * Math.exp(-NARROWER * random.nextDouble());
        for (int n = 1 + random.nextInt(3); n > 0; n--) {
            switch (random.nextInt(out.back > 0 ? 12 : 10)) {
                case 0:
                    out.runs += off();
                    break;
                case 1:
                case 2:
                    out.jumps += off();
                    break;
                case 3:
                    out.bends += BENDS * off();
                    break;
                case 4:
                    out.bent = Math.max(0, out.bent + (random.nextBoolean() ? 1 : -1));
                    break;
                case 5:
                    int by = out.run > 0 && random.nextBoolean() ? -1 : 1;
                    out.run += by;
                    out.stops += out.stops < LONGEST ? by : 0;
                    break;
                case 6:
                    out.curve = Math.max(-MOST_CURVE, Math.min(MOST_CURVE, out.curve + 0.3 * gauss()));
                    break;
                case 7:
                    aims(out, to);
                    break;
                case 8:
                    out.strafes = strafe();
                    break;
                case 10:
                    out.away += off();
                    break;
                case 11:
                    int more = out.back > 1 && random.nextBoolean() ? -1 : 1;
                    out.back += more;
                    out.run += more;
                    break;
                default:
                    out.rests ^= random.nextInt(3) == 0;
            }
        }
        return out;
    }

    private boolean plays(StepDarts.Held from, StepDarts.Aim aim) {
        boolean hangs = !p.onGround && p.medium != 0;
        boolean leaves = !hangs && (!p.onGround || p.motionY > SPRINGS);
        double height = aim.to.height;
        boolean dry = false;
        boolean crosses = true;
        int air = 0;
        int start = from.at.tick;
        for (int t = 0; t < LONGEST; t++) {
            if (t >= one.stops && (p.onGround || hangs && p.medium != 0)) {
                return darts.lands(from, aim, this, p, t) == aim.to;
            }
            int k = RUNS;
            double yaw;
            boolean flies = leaves;
            if (leaves) {
                if (air < one.bent) {
                    yaw = one.bends;
                } else {
                    int fall = falls(p.posY, p.motionY, height);
                    if (fall == 0 && p.posY < height - BELOW && !aim.to.stands() && !aim.to.hangs()) {
                        return false;
                    }
                    yaw = steers(crossing > air && fall > 0 ? Math.min(fall, crossing - air) : fall);
                    if (one.rests && yaw != yaw) {
                        k = 0;
                        yaw = p.yaw;
                    }
                }
            } else if (hangs || p.onGround) {
                yaw = t < one.back ? one.away : t < one.run ? one.runs : one.jumps;
                k |= t < one.run && one.sneaks ? FastMovement.SNEAK : 0;
                k |= t >= one.run && !one.walks && !hangs ? FastMovement.JUMP : 0;
                leaves = t >= one.run && (hangs || !one.walks);
            } else {
                yaw = one.jumps;
                leaves = true;
            }
            if (leaves && aim.to.hangs() && grabs(aim.to)) {
                k |= FastMovement.SNEAK;
            }
            if (one.swims && (p.medium & SOAKED) != 0) {
                k |= FastMovement.JUMP;
            }
            if (one.strafes != 0 && k == RUNS) {
                k |= one.strafes > 0 ? FastMovement.A : FastMovement.D;
                yaw += SLANTED * one.strafes;
            }
            boolean aloft = !p.onGround;
            double before = p.posY;
            double beforeX = p.posX;
            double beforeZ = p.posZ;
            keys[t] = k;
            yaws[t] = wrapped(yaw);
            p.yaw = yaws[t];
            movement.world(darts.world(start + t));
            boolean near = !leaves && !hangs && !aloft && t < one.run && (one.edges || t < one.back);
            if (near) {
                stood.copyFrom(p);
            }
            movement.tick(p, k);
            if (near && !p.onGround) {
                p.copyFrom(stood);
                if (t < one.back) {
                    one.run -= one.back - t;
                    one.back = t;
                } else {
                    one.run = t;
                }
                t--;
                continue;
            }
            dry |= p.medium == 0;
            air += flies ? 1 : 0;
            if (crosses && air > 0 && before > height + EDGE && p.posY < height + EDGE) {
                aim.crosses(air);
                miss = off(aim.to, beforeX, beforeZ);
                crosses = false;
                crossing = 0;
            }
            if (darts.reaches(p)) {
                darts.ends(from, aim, keys(t + 1), yaws(t + 1));
                return true;
            }
            if (start + t + 1 >= darts.best() || darts.isBelow(p) || leaves && !p.onGround && p.motionY < 0.0 && p.posY < height - MISSED) {
                return false;
            }
            boolean later = t > one.run + 1;
            if (leaves && (p.onGround ? aloft || later : p.medium != 0 && later && (dry || !hangs))) {
                return darts.lands(from, aim, this, p, t + 1) == aim.to;
            }
        }
        return false;
    }

    private boolean grabs(StepLand.Node to) {
        double[] in = to.region;
        return !p.onGround && p.motionY < 0.0 && p.posY >= to.height && p.posY - SLIDES < to.height && p.posX >= in[0] && p.posX < in[1] && p.posZ >= in[2] && p.posZ < in[3];
    }

    private void aims(Throw out, StepLand.Node to) {
        double[] rect = to.rects.length > 0 ? to.rects[random.nextInt(to.rects.length)] : to.region;
        out.toX = rect[0] + random.nextDouble() * (rect[1] - rect[0]);
        out.toZ = rect[2] + random.nextDouble() * (rect[3] - rect[2]);
    }

    private double off(StepLand.Node to) {
        return off(to, p.posX, p.posZ);
    }

    private static double off(StepLand.Node to, double x, double z) {
        double out = gap(to.region, x, z);
        for (double[] rect : to.rects) {
            out = rect == to.rects[0] ? gap(rect, x, z) : Math.min(out, gap(rect, x, z));
        }
        return out;
    }

    private static double gap(double[] rect, double x, double z) {
        double offX = Math.max(0.0, Math.max(rect[0] - x, x - rect[1]));
        double offZ = Math.max(0.0, Math.max(rect[2] - z, z - rect[3]));
        return Math.sqrt(offX * offX + offZ * offZ);
    }

    private double steers(int fall) {
        double x = one.toX - p.posX - CARRY[fall] * p.motionX;
        double z = one.toZ - p.posZ - CARRY[fall] * p.motionZ;
        if (fall == 0) {
            return heading(one.toX - p.posX, one.toZ - p.posZ);
        }
        double part = Math.sqrt(x * x + z * z) / PUSH[fall];
        if (one.rests && part < RESTS) {
            return Double.NaN;
        }
        return heading(x, z) + (part < 1.0 && !one.rests ? one.curve * aside(part) : 0.0);
    }

    private int strafe() {
        return random.nextInt(3) > 0 ? 0 : random.nextBoolean() ? 1 : -1;
    }

    private double off() {
        return gauss() * spread;
    }

    private double gauss() {
        return BELL * (random.nextDouble() + random.nextDouble() + random.nextDouble() + random.nextDouble() - 2.0);
    }

    private static float wrapped(double yaw) {
        double turns = yaw / 360.0;
        return (float) (yaw - 360.0 * (int) (turns < 0.0 ? turns - 0.5 : turns + 0.5));
    }

    private static double heading(double x, double z) {
        double a = Math.abs(x);
        double b = Math.abs(z);
        double out = a + b == 0.0 ? 0.0 : a < b ? flat(a / b) : 90.0 - flat(b / a);
        out = z < 0.0 ? 180.0 - out : out;
        return x > 0.0 ? -out : out;
    }

    private static double flat(double slope) {
        return slope * (45.0 + (1.0 - slope) * (ROUND + ROUNDER * slope));
    }

    private static double aside(double part) {
        return Math.sqrt(1.0 - part) * (90.0 + part * (ASIDE_1 + part * (ASIDE_2 + part * ASIDE_3)));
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
