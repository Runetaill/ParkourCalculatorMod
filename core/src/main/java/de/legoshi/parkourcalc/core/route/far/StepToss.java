package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepToss {

    static final int[] THROWS = {2_000, 20_000, 100_000};
    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;
    private static final int LONGEST = 80;
    private static final int LONGEST_FALL = 60;
    private static final int LONGEST_CLIMB = 24;
    private static final int LONGEST_BEND = 9;
    private static final int LINES = 8;
    private static final int LONGEST_RUN = 16;
    private static final int MOST_BACK = 6;
    private static final double HEAD_ROOM = 0.8;
    private static final int MOST_LOW_HOPS = 3;
    private static final int LONGEST_LOW_RUN = 6;
    private static final double LEAVES = 0.4;
    private static final int FRESH = 20;
    private static final int SPOTS = 24;
    private static final int LOOKS = 60;
    private static final int ASKS = 64;
    private static final double AROUND = 1.2;
    private static final double FASTEST = 0.36;
    private static final double BY_POTION = 0.1;
    private static final double WIDEST = 80.0;
    private static final double CHANGE = 30.0;
    private static final double NARROWER = 4.0;
    private static final double BENDS = 2.2;
    private static final double BENT = 0.35;
    private static final double MOST_CURVE = 1.1;
    private static final double RESTS = 0.8;
    private static final double SLANTED = 45.0;
    private static final double GRIP = 0.3;
    private static final double SLOW = 0.1;
    private static final double RESTING = -0.0784000015258789;
    private static final double EDGE = 1.0e-3;
    private static final double LANDED = 1.0e3;
    static final double LATE = 0.02;
    static final double ENOUGH = 0.4;
    static final double HOPELESS = -0.9;
    private static final double BLOCKED = 1.0;
    private static final double BELOW = 0.7;
    private static final double NEARBY = 0.4;
    private static final double BESIDE = 0.4;
    private static final double NEVER = 1.0e9;
    private static final double LOW_BOUNCE = 5.0;
    private static final double GROUND_CARRY = 1.0;
    private static final double GROUND_DRAG = 0.546;
    private static final double AWAY = 50.0;
    private static final int PULLS = 12;
    private static final double SHAKES = 60.0;
    private static final double SHAKES_LESS = 5.0;
    private static final double MOST_FIT = 45.0;
    private static final int FITS = 5;
    private static final double CLOSE = 0.02;
    private static final double STEP_UP = 0.6;
    private static final double[] CARRY = new double[LONGEST_FALL + 1];
    private static final double[] PUSH = new double[LONGEST_FALL + 1];
    private static final double[] KEEPS = new double[LONGEST_FALL + 1];

    static {
        for (int tick = 1; tick <= LONGEST_FALL; tick++) {
            KEEPS[tick] = Math.pow(MovementRules.AIR_DRAG, tick);
            CARRY[tick] = 1.0 + CARRY[tick - 1] * MovementRules.AIR_DRAG;
            PUSH[tick] = PUSH[tick - 1] + MovementRules.SPRINT_AIR_PUSH * CARRY[tick];
        }
    }

    private static final class Line {
        private double x;
        private double z;
        private double toX;
        private double toZ;
        private double speed;
        private double going;
        private boolean walks;
        private double runs;
        private double jumps;
        private double bends;
        private int run;
        private int bent;
        private double curve;
        private boolean rests;
        private int strafes;
        private boolean turns;
        private double leaves;
        private float[] views;
        private int[] holds;
        private int left;
        private boolean replays;
        private double nearX;
        private double nearZ;
        private int near;
        private int start;
        private int hops;
        private double hop;
        private double tops;
        private int backs;
        private double back;
        private boolean clings;

        private Line copy() {
            Line out = new Line();
            out.x = x;
            out.z = z;
            out.toX = toX;
            out.toZ = toZ;
            out.speed = speed;
            out.going = going;
            out.walks = walks;
            out.hops = hops;
            out.hop = hop;
            out.tops = tops;
            out.backs = backs;
            out.back = back;
            out.clings = clings;
            out.runs = runs;
            out.jumps = jumps;
            out.bends = bends;
            out.run = run;
            out.bent = bent;
            out.curve = curve;
            out.rests = rests;
            out.strafes = strafes;
            out.turns = turns;
            out.leaves = leaves;
            out.views = views;
            out.holds = holds;
            out.left = left;
            out.replays = replays;
            out.nearX = nearX;
            out.nearZ = nearZ;
            out.near = near;
            out.start = start;
            return out;
        }
    }

    private final FastWorld world;
    private final FastPlayer like;
    private final StepLand.Node from;
    private final StepLand.Node to;
    private final Movement189 movement;
    private SplittableRandom random;
    private final FastPlayer player = new FastPlayer();
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];
    private final double fastest;
    private List<FastPlayer> given;
    private boolean low;
    private double rise;
    private FastPlayer start;
    private int ticks;
    private double miss;
    private boolean within;
    private double onward = Double.NaN;
    private double pullX;
    private double pullZ;
    private boolean pulled;
    private int left;
    private int near;
    private double nearX;
    private double nearZ;

    StepToss(FastWorld world, FastPlayer like, StepLand.Node from, StepLand.Node to) {
        this.world = world;
        this.like = like;
        this.from = from;
        this.to = to;
        this.fastest = FASTEST * (1.0 + BY_POTION * Math.max(0, like.speed));
        this.movement = Movement189.on(world);
        this.random = new SplittableRandom(Arrays.hashCode(from.region) * 31L + Arrays.hashCode(to.region));
    }

    StepToss from(List<FastPlayer> starts, long seed) {
        given = starts;
        random = new SplittableRandom(seed);
        low = !from.hangs() && starts.stream().anyMatch(this::isLow);
        return this;
    }

    private boolean isLow(FastPlayer rest) {
        return bumps(movement, rest);
    }

    static boolean bumps(FastMovement movement, FastPlayer rest) {
        FastPlayer jumping = rest.copy();
        double floor = jumping.posY;
        double top = floor;
        movement.tick(jumping, FastMovement.JUMP);
        while (jumping.posY > top) {
            top = jumping.posY;
            movement.tick(jumping, 0);
        }
        return top > floor && top - floor < HEAD_ROOM;
    }

    StepToss toward(StepLand.Node next) {
        onward = next == null ? Double.NaN : StepDart.heading(next.x - to.x, next.z - to.z);
        return this;
    }

    static double spare(FastPlayer p, StepLand.Node at, StepLand.Node next) {
        boolean springs = StepBounces.springs(at) && p.motionY > SLOW;
        double up = springs ? p.motionY : MovementRules.JUMP_SPEED;
        int fall = Math.min(LONGEST_FALL, falls(p.posY, up, next.height));
        if (fall == 0) {
            return up - LOW_BOUNCE;
        }
        double keeps = springs ? CARRY[fall] : GROUND_CARRY + GROUND_DRAG * CARRY[fall - 1];
        return PUSH[fall] - off(next, p.posX + keeps * p.motionX, p.posZ + keeps * p.motionZ);
    }

    StepToss rising(double up) {
        rise = up;
        return this;
    }

    interface Taker {

        double takes(int start, FastPlayer end, int[] keys, float[] yaws);
    }

    void gathers(int most, int first, BooleanSupplier over, Taker taker) {
        gathers(most, first, first, over, taker);
    }

    void gathers(int most, int first, int narrow, BooleanSupplier over, Taker taker) {
        Line[] best = new Line[LINES];
        double[] misses = new double[LINES];
        Arrays.fill(misses, NEVER);
        double nearest = Double.NEGATIVE_INFINITY;
        for (int round = 0; round < rounds(nearest, most, first, narrow); round++) {
            if (round % ASKS == 0 && over.getAsBoolean()) {
                return;
            }
            int slot = random.nextInt(LINES);
            boolean fresh = round < FRESH || best[slot] == null || random.nextInt(4) == 0;
            Line line = fresh ? fresh(null) : changed(best[slot]);
            miss = NEVER;
            if (plays(line) && isExact()) {
                double worth = taker.takes(line.start, player, keys(), yaws());
                if (Double.isNaN(worth)) {
                    return;
                }
                nearest = Math.max(nearest, worth + LATE * ticks);
                miss = slot % 2 == 0 ? 0.0 : -LANDED - worth;
            }
            if (miss <= misses[slot]) {
                misses[slot] = miss;
                best[slot] = noted(line);
            }
        }
    }

    private static int rounds(double nearest, int most, int first, int narrow) {
        return nearest == Double.NEGATIVE_INFINITY ? first : nearest >= ENOUGH || nearest < HOPELESS ? most : narrow;
    }

    static boolean asks(StepLand.Node from, StepLand.Node to) {
        return !to.aim && !StepBounces.springs(from) && (from.stands() || from.hangs()) && (to.stands() || to.hangs());
    }

    boolean lands(int most, BooleanSupplier over) {
        List<double[]> spots = spots();
        Line[] best = new Line[LINES];
        double[] misses = new double[LINES];
        Arrays.fill(misses, NEVER);
        for (int round = 0; round < most && !spots.isEmpty(); round++) {
            if (round % ASKS == 0 && over.getAsBoolean()) {
                return false;
            }
            int slot = random.nextInt(LINES);
            boolean fresh = round < FRESH || best[slot] == null || random.nextInt(4) == 0;
            Line line = fresh ? fresh(spots.get(random.nextInt(spots.size()))) : changed(best[slot]);
            miss = NEVER;
            if (plays(line)) {
                return true;
            }
            if (miss < misses[slot]) {
                misses[slot] = miss;
                best[slot] = noted(line);
            }
        }
        return false;
    }

    boolean isExact() {
        return to.hangs() || off() == 0.0 || within;
    }

    FastPlayer start() {
        return start.copy();
    }

    FastPlayer end() {
        return player.copy();
    }

    int[] keys() {
        return Arrays.copyOf(keys, ticks);
    }

    float[] yaws() {
        return Arrays.copyOf(yaws, ticks);
    }

    private List<double[]> spots() {
        double[] near = StepProbe.onto(from, to.x, to.z);
        List<double[]> out = new ArrayList<double[]>();
        for (int look = 0; look < LOOKS && out.size() < SPOTS; look++) {
            double[] rect = from.rects[random.nextInt(from.rects.length)];
            double[] at = look == 0 ? near : look % 2 == 0 ? StepProbe.within(rect, near[0] + (random.nextDouble() - 0.5) * AROUND, near[1] + (random.nextDouble() - 0.5) * AROUND) : StepProbe.within(rect, between(rect[0], rect[1]), between(rect[2], rect[3]));
            if (from.hangs() || StepPark.free(world, at[0], from.height, at[1])) {
                out.add(at);
            }
        }
        return out;
    }

    private Line fresh(double[] spot) {
        Line line = new Line();
        line.start = given == null ? 0 : random.nextInt(given.size());
        line.x = given == null ? spot[0] : given.get(line.start).posX;
        line.z = given == null ? spot[1] : given.get(line.start).posZ;
        aims(line);
        double way = StepDart.heading(line.toX - line.x, line.toZ - line.z);
        double spread = WIDEST * Math.exp(-NARROWER * random.nextDouble());
        boolean hangs = from.hangs();
        line.speed = hangs || random.nextInt(3) == 0 ? 0.0 : fastest * Math.sqrt(random.nextDouble());
        line.going = way + 1.5 * spread * StepDart.gauss(random);
        line.walks = !hangs && random.nextInt(8) == 0;
        line.runs = hangs ? random.nextInt(4) > 0 ? 90.0 * random.nextInt(4) : random.nextInt(360) : way + spread * StepDart.gauss(random);
        line.jumps = way + spread * StepDart.gauss(random);
        line.bends = way + BENDS * spread * StepDart.gauss(random);
        line.run = hangs ? random.nextInt(4) == 0 ? 0 : random.nextInt(LONGEST_CLIMB) : random.nextInt(5) < 2 ? 0 : 1 + (int) (-Math.log(1.0 - random.nextDouble()) * 2.0);
        line.bent = random.nextDouble() < BENT ? 1 + random.nextInt(LONGEST_BEND) : 0;
        line.curve = random.nextInt(3) == 0 ? 0.0 : between(-MOST_CURVE, MOST_CURVE);
        line.rests = random.nextInt(4) == 0;
        line.strafes = random.nextInt(3) > 0 ? 0 : random.nextBoolean() ? 1 : -1;
        line.turns = !Double.isNaN(onward) && random.nextBoolean();
        line.leaves = onward + AWAY * StepDart.gauss(random);
        line.hops = hangs || line.walks || random.nextInt(3) > 0 ? 0 : 1 + random.nextInt(2);
        line.hop = way + spread * StepDart.gauss(random);
        line.backs = hangs || given == null || random.nextBoolean() ? 0 : 1 + random.nextInt(MOST_BACK);
        line.back = random.nextInt(360);
        line.run += line.backs;
        line.clings = hangs && random.nextBoolean();
        line.tops = hangs && to.height > from.height && random.nextBoolean() ? to.height - LEAVES * random.nextDouble() : NEVER;
        line.run = given != null && !hangs && random.nextInt(6) == 0 ? random.nextInt(LONGEST_RUN) : line.run;
        if (low && random.nextInt(4) > 0) {
            line.walks = false;
            line.backs = 0;
            line.hops = 1 + random.nextInt(MOST_LOW_HOPS);
            line.run = 1 + random.nextInt(LONGEST_LOW_RUN);
        }
        return line;
    }

    private void aims(Line line) {
        double[] rect = to.rects[random.nextInt(to.rects.length)];
        line.toX = between(rect[0], rect[1]);
        line.toZ = between(rect[2], rect[3]);
    }

    private Line noted(Line line) {
        if (line.hops == 0 && left < ticks) {
            line.views = yaws();
            line.holds = keys();
            line.left = left;
            line.near = near;
            line.nearX = nearX;
            line.nearZ = nearZ;
        }
        return line;
    }

    private Line shaken(Line of) {
        Line line = of.copy();
        line.replays = true;
        if (given != null && random.nextInt(8) == 0) {
            line.start = random.nextInt(given.size());
        }
        int size = of.views.length;
        float[] views = of.views.clone();
        int[] holds = of.holds.clone();
        if (of.left > 0 && random.nextInt(6) == 0) {
            int at = random.nextInt(of.left);
            int by = random.nextBoolean() && of.left > 1 || size >= LONGEST - 1 ? -1 : 1;
            views = new float[size + by];
            holds = new int[size + by];
            for (int tick = 0; tick < size + by; tick++) {
                int was = tick <= at ? tick : tick - by;
                views[tick] = of.views[Math.min(size - 1, was)];
                holds[tick] = of.holds[Math.min(size - 1, was)];
            }
            line.left = of.left + by;
            line.near = Math.max(0, of.near + by);
        }
        for (int bumps = 1 + random.nextInt(2); bumps > 0; bumps--) {
            double middle = random.nextDouble() * views.length;
            double wide = 0.5 + random.nextDouble() * random.nextDouble() * views.length;
            double high = SHAKES * Math.exp(-SHAKES_LESS * random.nextDouble()) * StepDart.gauss(random);
            boolean onward = random.nextInt(3) == 0;
            for (int tick = 0; tick < views.length; tick++) {
                double off = onward && tick > middle ? 0.0 : (tick - middle) / wide;
                views[tick] += (float) (high * Math.exp(-off * off));
            }
        }
        if (of.near > 0 && line.left == of.left && random.nextInt(8) > 0) {
            if (random.nextInt(3) == 0) {
                aims(line);
            }
            fits(line, of.views, views, holds);
        }
        line.views = views;
        line.holds = holds;
        return line;
    }

    private void fits(Line line, float[] was, float[] views, int[] holds) {
        int end = Math.min(line.near, holds.length);
        double awayX = line.toX - line.nearX;
        double awayZ = line.toZ - line.nearZ;
        for (int tick = line.left + 1; tick < end; tick++) {
            if ((holds[tick] & FastMovement.W) != 0) {
                double turn = Math.toRadians(was[tick] - slant(holds[tick]));
                double push = MovementRules.SPRINT_AIR_PUSH * CARRY[Math.min(LONGEST_FALL, line.near - tick)];
                awayX -= push * Math.sin(turn);
                awayZ += push * Math.cos(turn);
            }
        }
        for (int round = 0; round < FITS; round++) {
            double offX = awayX;
            double offZ = awayZ;
            double xx = 1.0e-9;
            double xz = 0.0;
            double zz = 1.0e-9;
            for (int tick = line.left + 1; tick < end; tick++) {
                if ((holds[tick] & FastMovement.W) != 0) {
                    double turn = Math.toRadians(views[tick] - slant(holds[tick]));
                    double push = MovementRules.SPRINT_AIR_PUSH * CARRY[Math.min(LONGEST_FALL, line.near - tick)];
                    double x = -push * Math.cos(turn);
                    double z = -push * Math.sin(turn);
                    offX -= z;
                    offZ += x;
                    xx += x * x;
                    xz += x * z;
                    zz += z * z;
                }
            }
            if (offX * offX + offZ * offZ < CLOSE * CLOSE) {
                return;
            }
            double size = xx * zz - xz * xz;
            double pullsX = (zz * offX - xz * offZ) / size;
            double pullsZ = (xx * offZ - xz * offX) / size;
            for (int tick = line.left + 1; tick < end; tick++) {
                if ((holds[tick] & FastMovement.W) != 0) {
                    double turn = Math.toRadians(views[tick] - slant(holds[tick]));
                    double push = MovementRules.SPRINT_AIR_PUSH * CARRY[Math.min(LONGEST_FALL, line.near - tick)];
                    double by = Math.toDegrees(-push * (Math.cos(turn) * pullsX + Math.sin(turn) * pullsZ));
                    views[tick] += (float) Math.max(-MOST_FIT, Math.min(MOST_FIT, by));
                }
            }
        }
    }

    private static double slant(int held) {
        return (held & FastMovement.A) != 0 ? SLANTED : (held & FastMovement.D) != 0 ? -SLANTED : 0.0;
    }

    private Line changed(Line of) {
        if (of.views != null && random.nextInt(8) < (of.replays ? 7 : 4)) {
            return shaken(of);
        }
        Line line = of.copy();
        line.replays = false;
        double spread = CHANGE * Math.exp(-NARROWER * random.nextDouble());
        if (given != null && random.nextInt(4) == 0) {
            line.start = random.nextInt(given.size());
        }
        for (int changes = 1 + random.nextInt(3); changes > 0; changes--) {
            changes(line, random.nextInt(line.hops > 0 ? 13 : 11), spread);
        }
        return line;
    }

    private void changes(Line line, int kind, double spread) {
        double by = spread * StepDart.gauss(random);
        switch (kind) {
            case 0:
                line.runs += by;
                break;
            case 1:
                line.jumps += by;
                break;
            case 2:
                line.bends += BENDS * by;
                break;
            case 3:
                line.leaves += 2.0 * BENDS * by;
                line.bent = Math.max(0, line.bent + (random.nextBoolean() ? 1 : -1));
                break;
            case 4:
                line.run = Math.max(0, line.run + (random.nextBoolean() ? 1 : -1));
                break;
            case 5:
                line.curve = Math.max(-MOST_CURVE, Math.min(MOST_CURVE, line.curve + 0.3 * StepDart.gauss(random)));
                break;
            case 6:
                aims(line);
                break;
            case 7:
                line.going += 2.0 * by;
                line.back += 2.0 * by;
                break;
            case 8:
                line.backs = line.backs == 0 ? 0 : Math.max(1, line.backs + (random.nextBoolean() ? 1 : -1));
                line.speed = from.hangs() ? 0.0 : Math.max(0.0, Math.min(fastest, line.speed + 0.08 * StepDart.gauss(random)));
                break;
            case 9:
                moves(line, NEARBY / CHANGE * by, NEARBY / CHANGE * spread * StepDart.gauss(random));
                break;
            case 11:
            case 12:
                line.hop += spread * StepDart.gauss(random);
                break;
            default:
                line.strafes = random.nextInt(3) - 1;
                line.rests ^= random.nextInt(3) == 0;
        }
    }

    private void moves(Line line, double byX, double byZ) {
        double[] at = StepProbe.onto(from, line.x + byX, line.z + byZ);
        if (from.stands() && StepPark.free(world, at[0], from.height, at[1])) {
            line.x = at[0];
            line.z = at[1];
        }
    }

    private void begins(Line line) {
        if (given != null) {
            player.copyFrom(given.get(line.start));
            start = given.get(line.start);
            return;
        }
        double going = Math.toRadians(line.going);
        player.copyFrom(like);
        movement.setPosition(player, line.x, from.height + (from.hangs() ? GRIP : 0.0), line.z);
        player.motionX = -line.speed * Math.sin(going);
        player.motionZ = line.speed * Math.cos(going);
        player.motionY = rise > 0.0 ? rise : from.hangs() ? 0.0 : RESTING;
        player.onGround = from.stands();
        player.inWeb = false;
        player.inWater = false;
        player.sprinting = line.speed > SLOW;
        player.jumpTicks = 0;
        start = player.copy();
    }

    private boolean plays(Line line) {
        begins(line);
        boolean hangs = from.hangs();
        boolean flies = player.motionY > SLOW && StepBounces.springs(from);
        int air = 0;
        int hops = line.hops;
        double blocked = 0.0;
        left = LONGEST;
        near = 0;
        for (ticks = 0; ticks < LONGEST; ) {
            int held = RUNS;
            double yaw = line.jumps;
            boolean flew = flies;
            if (line.replays) {
                int at = Math.min(ticks, line.views.length - 1);
                yaw = line.views[at];
                held = line.holds[at];
                flies = flies || ticks >= line.left;
            } else if (flies && hops > 0) {
                yaw = line.hop;
            } else if (flies) {
                int fall = falls(player.posY, player.motionY, to.height);
                fall = fall > 1 ? fall - 1 : fall;
                double x = line.toX - player.posX - CARRY[fall] * player.motionX;
                double z = line.toZ - player.posZ - CARRY[fall] * player.motionZ;
                double part = fall == 0 ? 0.0 : Math.sqrt(x * x + z * z) / PUSH[fall];
                boolean rests = air >= line.bent && fall > 0 && line.rests && part < RESTS;
                held = rests ? 0 : held;
                if (line.turns && air == 0) {
                    pulled = part < 1.0 && fall > 1 && pulls(x, z, line.leaves, fall);
                }
                if (line.turns && pulled && fall > 0) {
                    yaw = turned(line.leaves, fall);
                    rests = false;
                    held = RUNS;
                } else {
                    yaw = air < line.bent ? line.bends : rests ? player.yaw : fall == 0 ? StepDart.heading(line.toX - player.posX, line.toZ - player.posZ) : StepDart.heading(x, z) + (part < 1.0 && !line.rests ? line.curve * StepDart.aside(part) : 0.0);
                }
            } else if (hangs || player.onGround) {
                boolean goes = line.tops == NEVER ? ticks >= line.run : player.posY >= line.tops || !StepWorlds.climbs(player, world);
                yaw = goes ? line.jumps : ticks < line.backs ? line.back : line.runs;
                held |= goes && !line.walks && !hangs ? FastMovement.JUMP : 0;
                flies = goes && (hangs || !line.walks);
            } else {
                flies = true;
            }
            if (!line.replays && line.strafes != 0 && held == RUNS) {
                held |= line.strafes > 0 ? FastMovement.A : FastMovement.D;
                yaw += SLANTED * line.strafes;
            }
            if (!line.replays && line.clings && !flies && !player.collidedHorizontally) {
                held = FastMovement.W | FastMovement.SNEAK;
            }
            left = flies ? Math.min(left, ticks) : left;
            boolean aloft = !player.onGround;
            within = off() == 0.0;
            double before = player.posY;
            double wasX = player.posX;
            double wasZ = player.posZ;
            double beside = hops == 0 && before > to.height + EDGE && before + player.motionY < to.height + EDGE ? off() : -1.0;
            player.yaw = StepDart.wrapped(yaw);
            keys[ticks] = held;
            yaws[ticks] = player.yaw;
            movement.tick(player, held);
            ticks++;
            air += flew ? 1 : 0;
            blocked = flew && player.collidedHorizontally && !hangs ? BLOCKED : blocked;
            if (beside >= 0.0 && player.posY < to.height + EDGE) {
                near = ticks - 1;
                nearX = wasX;
                nearZ = wasZ;
            }
            miss = beside >= 0.0 && player.posY < to.height + EDGE ? Math.min(miss, beside + blocked) : miss;
            boolean soaks = (player.medium & (Movement189.MEDIUM_WEB | Movement189.MEDIUM_WATER | Movement189.MEDIUM_LAVA)) != 0 && !hangs && !to.hangs();
            if (soaks || hops > 0 && player.posY < from.height - BELOW || hops == 0 && flies && !player.onGround && !(hangs && StepWorlds.climbs(player, world)) && player.motionY < 0.0 && player.posY < to.height - BELOW) {
                return false;
            }
            if (to.hangs() ? flies && holds() : player.onGround && (aloft || line.walks || flies) && stands()) {
                return true;
            }
            if (hops > 0 && player.onGround && aloft && player.posY > from.height - EDGE && player.posY < from.height + STEP_UP) {
                hops--;
                flies = false;
                air = 0;
                continue;
            }
            if (player.onGround && aloft && (to.hangs() ? flies : !line.walks)) {
                return false;
            }
        }
        return false;
    }

    private boolean pulls(double x, double z, double leaves, int fall) {
        double turn = Math.toRadians(leaves);
        double outX = -Math.sin(turn);
        double outZ = Math.cos(turn);
        double first = KEEPS[fall] / CARRY[fall] / Math.max(CLOSE, Math.sqrt(x * x + z * z));
        pullX = x * first;
        pullZ = z * first;
        for (int round = 0; round < PULLS; round++) {
            double offX = x;
            double offZ = z;
            double xx = 0.0;
            double xz = 0.0;
            double zz = 0.0;
            for (int left = fall; left > 0; left--) {
                double carry = CARRY[left];
                double alongX = pullX * carry + outX * KEEPS[left];
                double alongZ = pullZ * carry + outZ * KEEPS[left];
                double size = Math.max(SLOW, Math.sqrt(alongX * alongX + alongZ * alongZ));
                double push = MovementRules.SPRINT_AIR_PUSH * carry;
                alongX /= size;
                alongZ /= size;
                offX -= push * alongX;
                offZ -= push * alongZ;
                double bends = push * carry / size;
                xx += bends * alongZ * alongZ;
                xz -= bends * alongX * alongZ;
                zz += bends * alongX * alongX;
            }
            double miss = Math.sqrt(offX * offX + offZ * offZ);
            if (miss < CLOSE) {
                return true;
            }
            double size = xx * zz - xz * xz;
            if (size <= 1.0e-12) {
                return false;
            }
            double byX = (zz * offX - xz * offZ) / size;
            double byZ = (xx * offZ - xz * offX) / size;
            double most = 0.5 * Math.max(Math.sqrt(pullX * pullX + pullZ * pullZ), KEEPS[fall] / CARRY[fall] + 0.02);
            double by = Math.sqrt(byX * byX + byZ * byZ);
            double part = by > most ? most / by : 1.0;
            pullX += part * byX;
            pullZ += part * byZ;
        }
        return false;
    }

    private double turned(double leaves, int left) {
        double turn = Math.toRadians(leaves);
        return StepDart.heading(pullX * CARRY[left] - Math.sin(turn) * KEEPS[left], pullZ * CARRY[left] + Math.cos(turn) * KEEPS[left]);
    }

    private boolean holds() {
        return player.posY >= to.height && player.posY < to.height + 1.0 && Math.floor(player.posX) == Math.floor(to.x) && Math.floor(player.posZ) == Math.floor(to.z) && StepWorlds.climbs(player, world);
    }

    private boolean stands() {
        return Math.abs(player.posY - to.height) < EDGE && off() < BESIDE;
    }

    private double off() {
        return off(to, player.posX, player.posZ);
    }

    private static double off(StepLand.Node node, double atX, double atZ) {
        double out = NEVER;
        for (double[] rect : node.rects) {
            double x = Math.max(0.0, Math.max(rect[0] - atX, atX - rect[1]));
            double z = Math.max(0.0, Math.max(rect[2] - atZ, atZ - rect[3]));
            out = Math.min(out, Math.sqrt(x * x + z * z));
        }
        return out;
    }

    private double between(double low, double high) {
        return low + random.nextDouble() * (high - low);
    }

    private static int falls(double y, double speed, double to) {
        for (int tick = 1; tick <= LONGEST_FALL; tick++) {
            double next = y + speed;
            if (y >= to - EDGE && next < to + EDGE && speed < 0.0) {
                return tick;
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
