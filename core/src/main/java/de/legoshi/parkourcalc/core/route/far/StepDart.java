package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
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
    private static final int LONGEST_CLIMB = 24;
    private static final double UPWARD = 0.75;
    private static final double RISES = (MovementRules.LADDER_CLIMB - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
    private static final int LATE = 12;
    private static final int GRIPS = 16;
    private static final double WALL = 0.42;
    private static final double AT_WALL = 0.6;
    private static final double WALL_WIDE = 0.45;
    private static final double BEHIND = 0.25;
    private static final int LONGEST_BACK = 6;
    private static final int LONGEST_RUN = 20;
    private static final double EDGES = 0.25;
    private static final double SPRINGS = 0.1;
    private static final double RESTS = 0.8;
    private static final double MOST_CURVE = 1.1;
    private static final double AGAIN = 0.75;
    private static final double OWN = 0.6;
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
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];
    private double spread;
    private double wallX;
    private double wallZ;
    private Throw one;
    private int crossing;
    private double miss;
    private int flown;
    private int nextFall;
    private double nextY;
    private double nextSpeed;
    private int crossed;

    static final class Throw implements Cloneable {
        private double toX;
        private double toZ;
        private double runs;
        private double backs;
        private double jumps;
        private double bends;
        private double curve;
        private int run;
        private int back;
        private int bent;
        private int stops;
        private double clings;
        private double grips;
        private boolean holds;
        private double wallX;
        private double wallZ;
        private double ahead;
        private boolean walks;
        private boolean rests;
        private boolean sneaks;
        private boolean swims;
        private int strafes;

        int kind() {
            return run;
        }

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

    int crossed() {
        return crossed;
    }

    float[] yaws(int ticks) {
        return Arrays.copyOf(yaws, ticks);
    }

    void flies(StepDarts.Held from, StepDarts.Aim aim) {
        StepDarts.Near own = random.nextDouble() < OWN ? from.near(aim, random) : null;
        StepDarts.Near near = own != null ? own : random.nextDouble() < AGAIN ? aim.near(random) : null;
        StepDarts.Held start = near == null || own != null || random.nextInt(4) < (darts.best() < Integer.MAX_VALUE ? STAYS : 1) ? from : near.from;
        p.copyFrom(start.at.player);
        one = near == null ? fresh(start, aim.to) : changed(near.how, aim.to);
        crossing = aim.crossing(random);
        miss = Double.POSITIVE_INFINITY;
        crossed = 0;
        boolean lands = plays(start, aim);
        if (lands) {
            aim.lands(start, one, p, start.at.tick + flown);
        } else {
            aim.nears(start, one, Math.min(miss, off(aim.to) + HIGHER * Math.abs(p.posY - aim.to.height)), this, random);
        }
    }

    private Throw fresh(StepDarts.Held from, StepLand.Node to) {
        Throw out = new Throw();
        boolean hangs = hangs(from);
        aims(out, to);
        spread = WIDEST * Math.exp(-NARROWER * random.nextDouble());
        double way = heading(out.toX - p.posX, out.toZ - p.posZ);
        out.walks = from.at.node.stands() && random.nextInt(8) == 0;
        out.runs = random.nextInt(4) == 0 ? random.nextInt(360) : way + off();
        out.jumps = way + off();
        out.bends = way + BENDS * off();
        out.bent = random.nextDouble() < BENT ? 1 + random.nextInt(LONGEST_BEND) : 0;
        out.run = random.nextInt(5) < 2 ? 0 : 1 + (int) (-Math.log(1.0 - random.nextDouble()) * RUN_UP);
        if (hangs) {
            out.runs = random.nextBoolean() ? 90 * random.nextInt(4) : random.nextInt(360);
            out.run = random.nextInt(4) == 0 ? 0 : random.nextInt(LONGEST_CLIMB);
        } else if (!p.onGround || p.motionY > SPRINGS) {
            out.bent = random.nextInt(2) * random.nextInt(LONGEST_BEND);
        }
        if (!hangs && p.onGround && random.nextInt(4) == 0) {
            out.back = 1 + random.nextInt(LONGEST_BACK);
            out.backs = random.nextInt(360);
            out.runs = way + off();
            out.run += out.back + 1;
        }
        if (!hangs && !out.walks && random.nextDouble() < EDGES) {
            out.run = LONGEST;
            out.ahead = 0.5 + 1.5 * random.nextDouble();
        }
        out.stops = out.walks && random.nextInt(3) == 0 ? out.run + 1 : hangs && out.run > 0 && random.nextBoolean() ? out.run : LONGEST;
        out.sneaks = hangs && random.nextInt(6) == 0;
        if (hangs && to.height > p.posY && random.nextDouble() < UPWARD) {
            climbs(out, from, to);
        }
        out.swims = (p.medium & SOAKED) != 0 && random.nextInt(4) != 0;
        out.curve = random.nextInt(3) == 0 ? 0.0 : MOST_CURVE * (2.0 * random.nextDouble() - 1.0);
        out.rests = random.nextInt(4) == 0;
        out.strafes = strafe();
        if (to.hangs() && random.nextInt(8) > 0) {
            out.grips = 2.0 + 8.0 * random.nextDouble();
            out.holds = random.nextBoolean();
        }
        if (random.nextInt(6) == 0) {
            straight(out);
        }
        return out;
    }

    private void climbs(Throw out, StepDarts.Held from, StepLand.Node to) {
        double x = Math.floor(p.posX) + 0.5;
        double z = Math.floor(p.posZ) + 0.5;
        if (!walls(from.world(darts, 0), x, p.posY, z)) {
            return;
        }
        out.clings = 2.0 + 8.0 * random.nextDouble();
        out.wallX = x + 0.5 * wallX;
        out.wallZ = z + 0.5 * wallZ;
        out.run = (int) Math.ceil((to.height - p.posY) / RISES) + random.nextInt(LATE);
        out.stops = to.hangs() ? out.run : LONGEST;
        out.sneaks = random.nextBoolean();
    }

    private boolean walls(FastWorld world, double x, double y, double z) {
        BlockKind rung = world.at((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
        wallX = rung.boxCount == 0 ? 0.0 : Math.rint(rung.boxes[0] + rung.boxes[3] - 1.0);
        wallZ = rung.boxCount == 0 ? 0.0 : Math.rint(rung.boxes[2] + rung.boxes[5] - 1.0);
        return rung.has(BlockKind.LADDER) && wallX + wallZ != 0.0;
    }

    private Throw changed(Throw of, StepLand.Node to) {
        Throw out = of.copy();
        spread = CHANGE * Math.exp(-NARROWER * random.nextDouble());
        for (int n = 1 + random.nextInt(3); n > 0; n--) {
            switch (random.nextInt(11)) {
                case 0:
                    out.runs += off();
                    out.backs += 2.0 * off();
                    out.back = Math.max(0, out.back + (out.back == 0 ? 0 : random.nextInt(3) - 1));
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
                case 9:
                    straight(out);
                    break;
                case 8:
                    out.strafes = strafe();
                    break;
                default:
                    out.rests ^= random.nextInt(3) == 0;
                    out.holds ^= random.nextInt(3) == 0;
                    out.grips *= 0.7 + 0.6 * random.nextDouble();
            }
        }
        return out;
    }

    private boolean plays(StepDarts.Held from, StepDarts.Aim aim) {
        boolean hangs = hangs(from);
        boolean leaves = !hangs && (!p.onGround || p.motionY > SPRINGS);
        double height = aim.to.height;
        boolean stands = aim.to.stands() || aim.to.hangs();
        boolean dry = false;
        boolean crosses = true;
        int air = 0;
        nextFall = 0;
        int start = from.at.tick;
        for (int t = 0; t < LONGEST; t++) {
            if (one.ahead > 0.0 && !leaves && !hangs && (t > LONGEST_RUN || p.onGround && isEdge(from.at.node))) {
                one.run = t;
                one.ahead = 0.0;
            }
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
                    int fall = fall(height);
                    if (fall == 0 && p.posY < height - BELOW && !aim.to.stands() && !aim.to.hangs()) {
                        return false;
                    }
                    fall = crossing > air && fall > 0 ? Math.min(fall, crossing - air) : fall;
                    yaw = steers(stands && fall > 1 ? fall - 1 : fall);
                    if (one.rests && yaw != yaw) {
                        k = 0;
                        yaw = p.yaw;
                    }
                }
            } else if (hangs || p.onGround) {
                yaw = t < one.back ? one.backs : t >= one.run ? one.jumps : one.clings > 0.0 ? heading(one.wallX - p.posX - one.clings * p.motionX, one.wallZ - p.posZ - one.clings * p.motionZ) : one.runs;
                k |= t < one.run && one.sneaks ? FastMovement.SNEAK : 0;
                k |= t >= one.run && !one.walks && !hangs ? FastMovement.JUMP : 0;
                leaves = t >= one.run && (hangs || !one.walks);
            } else {
                yaw = one.jumps;
                leaves = true;
            }
            if (one.swims && (p.medium & SOAKED) != 0) {
                k |= FastMovement.JUMP;
            }
            if (one.strafes != 0 && k == RUNS) {
                k |= one.strafes > 0 ? FastMovement.A : FastMovement.D;
                yaw += SLANTED * one.strafes;
            }
            if (p.inWeb && t > 0) {
                k = keys[t - 1];
                yaw = yaws[t - 1];
            }
            boolean aloft = !p.onGround;
            double before = p.posY;
            double beside = stands && t > 0 && before > height + EDGE && before + p.motionY < height + EDGE ? off(aim.to) : Double.NaN;
            keys[t] = k;
            yaws[t] = wrapped(yaw);
            p.yaw = yaws[t];
            movement.world(from.world(darts, t));
            movement.tick(p, k);
            flown = t + 1;
            dry |= p.medium == 0;
            air += flies ? 1 : 0;
            if (crosses && air > 0 && before > height + EDGE && p.posY < height + EDGE) {
                aim.crosses(air);
                crossed = t + 1;
                miss = stands ? beside : off(aim.to);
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
            if (leaves && !p.onGround && aim.to.hangs() && catches(aim.to, from.world(darts, t + 1))) {
                if (one.grips > 0.0 && walls(from.world(darts, t + 1), p.posX, p.posY, p.posZ)) {
                    return grips(from, aim, t + 1);
                }
                return darts.lands(from, aim, this, p, t + 1) == aim.to;
            }
            boolean later = t > one.run + 1;
            if (leaves && (p.onGround ? aloft || later : p.medium != 0 && later && (dry || !hangs) && holds(from.world(darts, t + 1)))) {
                return darts.lands(from, aim, this, p, t + 1) == aim.to;
            }
        }
        return false;
    }

    private boolean grips(StepDarts.Held from, StepDarts.Aim aim, int since) {
        double x = Math.floor(p.posX) + 0.5 + 0.5 * wallX;
        double z = Math.floor(p.posZ) + 0.5 + 0.5 * wallZ;
        for (int t = since; !p.collidedHorizontally && t < LONGEST && t < since + GRIPS; t++) {
            keys[t] = RUNS | (one.holds ? FastMovement.SNEAK : 0);
            yaws[t] = wrapped(heading(x - p.posX - one.grips * p.motionX, z - p.posZ - one.grips * p.motionZ));
            p.yaw = yaws[t];
            movement.world(from.world(darts, t));
            movement.tick(p, keys[t]);
            flown = t + 1;
            miss = Math.min(miss, Math.abs((x - p.posX) * wallX + (z - p.posZ) * wallZ) - WALL);
            if (p.onGround || from.at.tick + flown >= darts.best() || !StepWorlds.climbs(p, from.world(darts, t + 1))) {
                return false;
            }
        }
        return p.collidedHorizontally && darts.lands(from, aim, this, p, flown) == aim.to;
    }

    private void straight(Throw out) {
        int which = random.nextInt(4);
        out.runs = which == 1 || which == 2 ? out.runs : SLANTED * Math.rint(out.runs / SLANTED);
        out.jumps = which == 0 || which == 2 ? out.jumps : SLANTED * Math.rint(out.jumps / SLANTED);
        out.bends = which < 2 ? out.bends : SLANTED * Math.rint(out.bends / SLANTED);
    }

    private boolean isEdge(StepLand.Node node) {
        double x = p.posX + one.ahead * p.motionX;
        double z = p.posZ + one.ahead * p.motionZ;
        return x < node.region[0] || x > node.region[1] || z < node.region[2] || z > node.region[3];
    }

    private boolean catches(StepLand.Node rung, FastWorld world) {
        return p.posY >= rung.height && p.posY < rung.height + 1.0 && Math.floor(p.posX) == Math.floor(rung.x) && Math.floor(p.posZ) == Math.floor(rung.z)
                && StepWorlds.climbs(p, world);
    }

    private boolean hangs(StepDarts.Held from) {
        return !p.onGround && (p.medium != 0 || from.at.node.hangs());
    }

    private boolean holds(FastWorld world) {
        return (p.medium & SOAKED) != 0 || darts.isPlace(p, world);
    }

    private void aims(Throw out, StepLand.Node to) {
        if (to.hangs() && random.nextDouble() < AT_WALL && walls(darts.world(0), to.x, to.height, to.z)) {
            double aside = WALL_WIDE * (2.0 * random.nextDouble() - 1.0);
            out.toX = to.x + BEHIND * wallX + aside * wallZ;
            out.toZ = to.z + BEHIND * wallZ + aside * wallX;
            return;
        }
        double[] rect = to.rects.length > 0 ? to.rects[random.nextInt(to.rects.length)] : to.region;
        out.toX = rect[0] + random.nextDouble() * (rect[1] - rect[0]);
        out.toZ = rect[2] + random.nextDouble() * (rect[3] - rect[2]);
    }

    private double off(StepLand.Node to) {
        double out = gap(to.region);
        for (double[] rect : to.rects) {
            out = rect == to.rects[0] ? gap(rect) : Math.min(out, gap(rect));
        }
        return out;
    }

    private double gap(double[] rect) {
        double x = Math.max(0.0, Math.max(rect[0] - p.posX, p.posX - rect[1]));
        double z = Math.max(0.0, Math.max(rect[2] - p.posZ, p.posZ - rect[3]));
        return Math.sqrt(x * x + z * z);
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
        if (yaw > -180.0 && yaw < 180.0) {
            return (float) yaw;
        }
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

    private int fall(double to) {
        int out = nextFall > 0 && p.posY == nextY && p.motionY == nextSpeed ? nextFall : falls(p.posY, p.motionY, to);
        nextFall = out - 1;
        nextY = p.posY + p.motionY;
        nextSpeed = (p.motionY - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        return out;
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
