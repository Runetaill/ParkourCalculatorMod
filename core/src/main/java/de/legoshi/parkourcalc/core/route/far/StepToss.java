package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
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
    private static final int LONGEST_BRAKE = 14;
    private static final int LONGEST_TURN = 16;
    private static final int LONGEST_AGAIN = 10;
    private static final int LONGEST_WALK = 40;
    private static final int TURNS = 1;
    private static final int WALKS = 2;
    private static final int PASSES = 6;
    private static final double NEAR_SPOT = 0.2;
    private static final double MOST_ASIDE = 1.2;
    private static final double MOST_TURN = 14.0;
    private static final double SHAKES = 60.0;
    private static final double SHAKES_LESS = 5.0;
    private static final double MOST_FIT = 45.0;
    private static final int FITS = 5;
    private static final int LINES = 8;
    private static final int LONGEST_RUN = 16;
    private static final int LONGEST_CRAWL = 60;
    private static final int MOST_BACK = 6;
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
    private static final int ANEW = Integer.getInteger("anew", 5000);
    private static final double GRIP = 0.3;
    private static final int MOST_SINK = 8;
    private static final double SLOW = 0.1;
    private static final double RESTING = -0.0784000015258789;
    private static final double EDGE = 1.0e-3;
    private static final double LANDED = 1.0e3;
    static final double LATE = 0.02;
    private static final double BLOCKED = 1.0;
    private static final double SOAKED = 0.6;
    private static final double WETS = 0.25;
    private static final double BELOW = 0.7;
    private static final double NEARBY = 0.4;
    private static final double BESIDE = 0.4;
    private static final double RIM = 0.2;
    private static final int WEBBED = 5;
    private static final double NEVER = 1.0e9;
    private static final double LOW_BOUNCE = 5.0;
    private static final double GROUND_CARRY = 1.0;
    private static final double GROUND_DRAG = 0.546;
    private static final double AWAY = 50.0;
    private static final int PULLS = 12;
    private static final int PATIENCE = 2;
    private static final double CLOSE = 0.02;
    private static final double[] CARRY = new double[LONGEST_FALL + 1];
    private static final double[] PUSH = new double[LONGEST_FALL + 1];
    private static final double[] KEEPS = new double[LONGEST_FALL + 1];
    private static final int ARCS = 64;
    private static final double MOST_ARC = 540.0;
    private static final double[][] ARC_PARTS = new double[LONGEST_FALL + 1][ARCS + 1];
    private static final double[][] ARC_LEANS = new double[LONGEST_FALL + 1][ARCS + 1];

    static {
        for (int tick = 1; tick <= LONGEST_FALL; tick++) {
            KEEPS[tick] = Math.pow(MovementRules.AIR_DRAG, tick);
            CARRY[tick] = 1.0 + CARRY[tick - 1] * MovementRules.AIR_DRAG;
            PUSH[tick] = PUSH[tick - 1] + MovementRules.SPRINT_AIR_PUSH * CARRY[tick];
        }
        for (int fall = 1; fall <= LONGEST_FALL; fall++) {
            boolean ends = false;
            for (int at = 0; at <= ARCS; at++) {
                double turn = Math.toRadians(MOST_ARC) * at / ARCS / fall;
                double along = 0.0;
                double aside = 0.0;
                for (int tick = 0; tick < fall; tick++) {
                    double push = MovementRules.SPRINT_AIR_PUSH * CARRY[fall - tick];
                    along += push * Math.cos(turn * tick);
                    aside += push * Math.sin(turn * tick);
                }
                double part = Math.sqrt(along * along + aside * aside) / PUSH[fall];
                ends = ends || at > 0 && part >= ARC_PARTS[fall][at - 1];
                ARC_PARTS[fall][at] = ends ? 0.0 : part;
                ARC_LEANS[fall][at] = ends ? ARC_LEANS[fall][at - 1] : Math.toDegrees(Math.atan2(aside, along));
            }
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
        private boolean ramps;
        private float[] views;
        private int[] holds;
        private int left;
        private boolean replays;
        private double nearX;
        private double nearZ;
        private int near;
        private int arcs;
        private int start;
        private int hops;
        private double hop;
        private double tops;
        private int backs;
        private double back;
        private boolean clings;
        private int late;
        private double veers;
        private double swings;
        private double sways;
        private int again;
        private double after;
        private double[] spot;
        private double[] past;
        private boolean wades;
        private int sinks;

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
            out.late = late;
            out.veers = veers;
            out.swings = swings;
            out.sways = sways;
            out.again = again;
            out.after = after;
            out.spot = spot;
            out.past = past;
            out.wades = wades;
            out.sinks = sinks;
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
            out.ramps = ramps;
            out.views = views;
            out.holds = holds;
            out.left = left;
            out.replays = replays;
            out.nearX = nearX;
            out.nearZ = nearZ;
            out.near = near;
            out.arcs = arcs;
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
    private double rise;
    private FastPlayer start;
    private int ticks;
    private int crossed;
    private Line[] kept;
    private double[] missed;
    private double miss;
    private boolean strays;
    private boolean shakes;
    private int left;
    private int near;
    private double nearX;
    private double nearZ;
    private int webbed;
    private boolean within;
    private double onward = Double.NaN;
    private HopGoal water;
    private double level;
    private double[][] rects;
    private double pullX;
    private double pullZ;
    private boolean pulled;

    StepToss(FastWorld world, FastPlayer like, StepLand.Node from, StepLand.Node to) {
        this.world = world;
        this.like = like;
        this.from = from;
        this.to = to;
        this.fastest = FASTEST * (1.0 + BY_POTION * Math.max(0, like.speed));
        this.movement = Movement189.on(world);
        this.level = to.height;
        this.rects = to.rects;
        this.random = new SplittableRandom(Arrays.hashCode(from.region) * 31L + Arrays.hashCode(to.region));
    }

    StepToss from(List<FastPlayer> starts, long seed) {
        given = starts;
        random = new SplittableRandom(seed);
        return this;
    }

    StepToss into(HopGoal water) {
        this.water = water;
        level = water.low() + SOAKED;
        double[] box = water.box();
        double wide = to.dips() ? 0.0 : WETS;
        rects = new double[][]{{box[0] - wide, box[1] + wide, box[2] - wide, box[3] + wide}};
        return this;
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
        return PUSH[fall] - off(next.rects, p.posX + keeps * p.motionX, p.posZ + keeps * p.motionZ);
    }

    StepToss rising(double up) {
        rise = up;
        return this;
    }

    interface Taker {

        double takes(int start, FastPlayer end, int[] keys, float[] yaws);

        default void strays(int start, FastPlayer end, int[] keys, float[] yaws) {
        }
    }

    static final class Near {

        final int start;
        final FastPlayer from;
        final double miss;
        final int[] keys;
        final float[] yaws;

        private Near(int start, FastPlayer from, double miss, int[] keys, float[] yaws) {
            this.start = start;
            this.from = from;
            this.miss = miss;
            this.keys = keys;
            this.yaws = yaws;
        }
    }

    FastPlayer began() {
        return start.copy();
    }

    double closest() {
        return missed == null ? NEVER : Arrays.stream(missed).min().orElse(NEVER);
    }

    List<Near> nears(double most) {
        List<Near> out = new ArrayList<Near>();
        for (int slot = 0; water == null && kept != null && slot < LINES; slot++) {
            if (kept[slot] != null && missed[slot] > 0.0 && missed[slot] < most) {
                miss = NEVER;
                crossed = 0;
                plays(kept[slot]);
                if (crossed > 0) {
                    out.add(new Near(kept[slot].start, start.copy(), miss, Arrays.copyOf(keys, crossed), Arrays.copyOf(yaws, crossed)));
                }
            }
        }
        out.sort(Comparator.comparingDouble((Near one) -> one.miss));
        return out;
    }

    void gathers(int most, int first, BooleanSupplier over, Taker taker) {
        List<double[]> spots = given == null ? spots() : Collections.<double[]>singletonList(null);
        if (spots.isEmpty()) {
            return;
        }
        Line[] best = new Line[LINES];
        double[] misses = new double[LINES];
        kept = best;
        missed = misses;
        Arrays.fill(misses, NEVER);
        boolean good = false;
        boolean landed = false;
        int until = first;
        for (int round = 0; round < (good ? most : until); round++) {
            if (round % ASKS == 0 && over.getAsBoolean()) {
                return;
            }
            int slot = random.nextInt(LINES);
            boolean fresh = round < FRESH || best[slot] == null || random.nextInt(4) == 0;
            Line line = fresh ? fresh(spots.get(random.nextInt(spots.size())), slot) : changed(best[slot]);
            miss = NEVER;
            strays = false;
            shakes = !landed && 2 * round > until;
            if (plays(line) && isExact()) {
                landed = true;
                double worth = taker.takes(line.start, player, keys(), yaws());
                if (Double.isNaN(worth)) {
                    return;
                }
                until = Math.min(until, Math.max(PATIENCE * most, 2 * round));
                good |= worth + LATE * ticks >= 0.0;
                miss = slot % 2 == 0 ? 0.0 : -LANDED - worth;
            } else if (strays && !landed) {
                taker.strays(line.start, player, keys(), yaws());
            }
            if (miss <= misses[slot]) {
                misses[slot] = miss;
                best[slot] = noted(line);
            }
        }
    }

    static boolean asks(StepLand.Node from, StepLand.Node to) {
        return !to.aim && !StepBounces.springs(from) && (from.stands() || from.hangs()) && (to.stands() || to.hangs());
    }

    boolean lands(int most, BooleanSupplier over) {
        List<double[]> spots = spots();
        Line[] best = new Line[LINES];
        double[] misses = new double[LINES];
        kept = new Line[LINES];
        missed = new double[LINES];
        Arrays.fill(misses, NEVER);
        Arrays.fill(missed, NEVER);
        for (int round = 0; round < most && !spots.isEmpty(); round++) {
            if (round % ASKS == 0 && over.getAsBoolean()) {
                return false;
            }
            int since = round % ANEW;
            if (since == 0) {
                Arrays.fill(best, null);
                Arrays.fill(misses, NEVER);
            }
            int slot = random.nextInt(LINES);
            boolean fresh = since < FRESH || best[slot] == null || random.nextInt(4) == 0;
            Line line = fresh ? fresh(spots.get(random.nextInt(spots.size())), slot) : changed(best[slot]);
            miss = NEVER;
            shakes = 2 * since > ANEW;
            if (plays(line) && isExact()) {
                return true;
            }
            if (miss < misses[slot]) {
                misses[slot] = miss;
                best[slot] = noted(line);
            }
            if (miss < missed[slot]) {
                missed[slot] = miss;
                kept[slot] = noted(line);
            }
        }
        return false;
    }

    boolean isExact() {
        return water != null || to.hangs() || off() == 0.0 || within;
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

    private Line fresh(double[] spot, int slot) {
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
        line.run = hangs ? random.nextInt(4) == 0 ? 0 : random.nextInt(random.nextBoolean() ? LONGEST_CLIMB : 2 * LONGEST_CLIMB) : random.nextInt(5) < 2 ? 0 : 1 + (int) (-Math.log(1.0 - random.nextDouble()) * 2.0);
        line.bent = random.nextDouble() < BENT ? 1 + random.nextInt(LONGEST_BEND) : 0;
        if (given != null && (slot & TURNS) != 0) {
            line.veers = MOST_TURN * StepDart.gauss(random);
            line.bent = 1 + random.nextInt(LONGEST_TURN);
            line.bends = line.jumps + spread * StepDart.gauss(random);
        }
        if (given != null && slot == PASSES) {
            double aside = MOST_ASIDE * StepDart.gauss(random);
            double part = 0.2 + 0.6 * random.nextDouble();
            line.past = new double[]{line.x + part * (line.toX - line.x), line.z + part * (line.toZ - line.z)};
            double far = Math.max(1.0, Math.hypot(line.toX - line.x, line.toZ - line.z));
            line.past[0] -= aside * (line.toZ - line.z) / far;
            line.past[1] += aside * (line.toX - line.x) / far;
            line.bent = 1 + random.nextInt(LONGEST_TURN);
        }
        if (given != null && !hangs && (slot & WALKS) != 0) {
            double[] rect = from.rects[random.nextInt(from.rects.length)];
            double[] near = StepProbe.onto(from, line.toX, line.toZ);
            line.spot = random.nextBoolean() ? StepProbe.within(rect, between(rect[0], rect[1]), between(rect[2], rect[3])) : StepProbe.within(rect, near[0] + (random.nextDouble() - 0.5) * AROUND, near[1] + (random.nextDouble() - 0.5) * AROUND);
        }
        line.swings = given != null && !hangs && random.nextInt(3) == 0 ? MOST_TURN * StepDart.gauss(random) : 0.0;
        line.curve = random.nextInt(3) == 0 ? 0.0 : between(-MOST_CURVE, MOST_CURVE);
        line.rests = random.nextInt(4) == 0;
        line.strafes = random.nextInt(3) > 0 ? 0 : random.nextBoolean() ? 1 : -1;
        line.turns = random.nextInt(Double.isNaN(onward) ? 4 : 2) == 0;
        line.arcs = random.nextInt(3) - 1;
        line.leaves = Double.isNaN(onward) ? random.nextInt(360) : onward + AWAY * StepDart.gauss(random);
        line.hops = hangs || line.walks || random.nextInt(3) > 0 ? 0 : 1 + random.nextInt(2);
        line.hop = way + spread * StepDart.gauss(random);
        line.sways = line.hops > 0 && random.nextBoolean() ? MOST_TURN * StepDart.gauss(random) : 0.0;
        line.again = line.hops > 0 && random.nextBoolean() ? random.nextInt(LONGEST_AGAIN) : 0;
        line.after = line.jumps + spread * StepDart.gauss(random);
        line.backs = hangs || given == null || random.nextBoolean() ? 0 : 1 + random.nextInt(MOST_BACK);
        line.back = random.nextInt(360);
        line.run += line.backs;
        line.clings = hangs && random.nextBoolean();
        line.wades = given != null && random.nextInt(webbed > WEBBED ? 2 : 8) == 0;
        if (line.clings && given != null && random.nextBoolean()) {
            brakes(line, given.get(line.start));
        }
        line.late = line.clings && random.nextInt(3) == 0 ? random.nextInt(line.run + 1) : 0;
        line.sinks = hangs && to.height <= from.height && random.nextBoolean() ? random.nextInt(MOST_SINK) : 0;
        line.ramps = !hangs && line.run > line.backs + 1 && random.nextBoolean();
        line.tops = hangs && to.height > from.height && random.nextBoolean() ? to.height - LEAVES * random.nextDouble() : NEVER;
        line.run = given != null && !hangs && random.nextInt(6) == 0 ? random.nextInt(LONGEST_RUN) : line.run;
        line.run = given != null && !hangs && given.get(line.start).inWeb && random.nextInt(3) > 0 ? random.nextInt(LONGEST_CRAWL) : line.run;
        return line;
    }

    private void brakes(Line line, FastPlayer at) {
        line.backs = 1 + random.nextInt(LONGEST_BRAKE);
        line.back = StepDart.heading(-at.motionX, -at.motionZ) + SLANTED * StepDart.gauss(random);
        line.run += line.backs;
        line.strafes = random.nextInt(3) - 1;
    }

    private void aims(Line line) {
        double[] rect = rects[random.nextInt(rects.length)];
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
        if (shakes && of.views != null && random.nextInt(8) < (of.replays ? 7 : 4)) {
            return shaken(of);
        }
        Line line = of.copy();
        line.replays = false;
        double spread = CHANGE * Math.exp(-NARROWER * random.nextDouble());
        if (given != null && random.nextInt(4) == 0) {
            line.start = random.nextInt(given.size());
        }
        line.ramps = random.nextInt(16) == 0 ? !line.ramps && !from.hangs() : line.ramps;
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
                line.swings += line.swings == 0.0 ? 0.0 : 0.3 * spread * StepDart.gauss(random);
                break;
            case 1:
                line.jumps += by;
                break;
            case 2:
                line.bends += BENDS * by;
                line.veers += line.veers == 0.0 ? 0.0 : 0.3 * spread * StepDart.gauss(random);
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
                line.spot = nudged(line.spot, spread);
                line.past = nudged(line.past, spread);
                moves(line, NEARBY / CHANGE * by, NEARBY / CHANGE * spread * StepDart.gauss(random));
                break;
            case 11:
            case 12:
                line.hop += spread * StepDart.gauss(random);
                line.sways += line.sways == 0.0 ? 0.0 : 0.3 * spread * StepDart.gauss(random);
                line.after += spread * StepDart.gauss(random);
                line.again = Math.max(0, line.again + random.nextInt(3) - 1);
                break;
            default:
                line.strafes = random.nextInt(3) - 1;
                line.rests ^= random.nextInt(3) == 0;
                line.late = line.clings ? Math.max(0, line.late + random.nextInt(3) - 1) : 0;
                line.arcs = random.nextInt(3) == 0 ? random.nextInt(3) - 1 : line.arcs;
        }
    }

    private double[] nudged(double[] at, double spread) {
        return at == null ? null : new double[]{at[0] + NEARBY / CHANGE * spread * StepDart.gauss(random), at[1] + NEARBY / CHANGE * spread * StepDart.gauss(random)};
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
        int landed = -1;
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
                yaw = line.hop + line.sways * air;
            } else if (flies) {
                int fall = water == null ? falls(player.posY, player.motionY, level) : soaks();
                fall = fall > 1 && water == null ? fall - 1 : fall;
                double x = line.toX - player.posX - CARRY[fall] * player.motionX;
                double z = line.toZ - player.posZ - CARRY[fall] * player.motionZ;
                double part = fall == 0 ? 0.0 : Math.sqrt(x * x + z * z) / PUSH[fall];
                boolean rests = air >= line.bent && fall > 0 && line.rests && part < RESTS;
                held = rests ? 0 : held;
                if (line.turns && air == 0) {
                    pulled = part < 1.0 && fall > 1 && pulls(x, z, line.leaves, fall);
                }
                if (line.arcs != 0 && air >= line.bent && fall > 1 && part < 1.0) {
                    yaw = arched(StepDart.heading(x, z), part, fall, line.arcs);
                    rests = false;
                    held = RUNS;
                } else if (line.turns && pulled && fall > 0) {
                    yaw = turned(line.leaves, fall);
                    rests = false;
                    held = RUNS;
                } else {
                    yaw = air < line.bent ? line.past != null ? StepDart.heading(line.past[0] - player.posX, line.past[1] - player.posZ) : line.bends + line.veers * air : rests ? player.yaw : fall == 0 ? StepDart.heading(line.toX - player.posX, line.toZ - player.posZ) : StepDart.heading(x, z) + (part < 1.0 && !line.rests ? line.curve * StepDart.aside(part) : 0.0);
                }
            } else if (hangs || player.onGround) {
                boolean goes = landed >= 0 ? ticks >= landed + line.again : line.spot != null ? ticks >= line.backs && (ticks >= LONGEST_WALK || reaches(line.spot)) : line.tops == NEVER ? ticks >= line.run + line.sinks : player.posY >= line.tops || !StepWorlds.climbs(player, world);
                yaw = landed >= 0 ? goes ? line.jumps : line.after : goes ? hops > 0 ? line.hop : line.jumps : ticks < line.backs ? line.back : line.spot != null ? StepDart.heading(line.spot[0] - player.posX, line.spot[1] - player.posZ) : line.ramps ? line.runs + StepDart.wrapped(line.jumps - line.runs) * (ticks - line.backs) / Math.max(1, line.run - line.backs) : line.runs + line.swings * (ticks - line.backs);
                held |= goes && !line.walks && !hangs ? FastMovement.JUMP : 0;
                flies = goes && (hangs || !line.walks);
            } else {
                flies = true;
            }
            held |= water != null && flew ? FastMovement.JUMP : 0;
            if (!line.replays && line.strafes != 0 && (held & ~FastMovement.JUMP) == RUNS) {
                held |= line.strafes > 0 ? FastMovement.A : FastMovement.D;
                yaw += SLANTED * line.strafes;
            }
            if (!line.replays && line.clings && ticks >= line.late && !flies && !player.collidedHorizontally) {
                held = held & ~FastMovement.SPRINT | FastMovement.SNEAK;
            }
            held = !line.replays && ticks < line.sinks ? 0 : held;
            left = flies ? Math.min(left, ticks) : left;
            double wasX = player.posX;
            double wasZ = player.posZ;
            boolean aloft = !player.onGround;
            within = off() == 0.0;
            double before = player.posY;
            double beside = hops == 0 && (water == null ? before > level + EDGE && before + player.motionY < level + EDGE : water.floats(player)) ? off() : -1.0;
            player.yaw = StepDart.wrapped(yaw);
            keys[ticks] = held;
            yaws[ticks] = player.yaw;
            movement.tick(player, held);
            ticks++;
            air += flew ? 1 : 0;
            blocked = flew && player.collidedHorizontally && !hangs ? BLOCKED : blocked;
            if (beside >= 0.0 && (water == null ? player.posY < level + EDGE : !water.floats(player)) && beside + blocked < miss) {
                miss = beside + blocked;
                crossed = ticks;
            }
            if (beside >= 0.0 && player.posY < to.height + EDGE) {
                near = ticks - 1;
                nearX = wasX;
                nearZ = wasZ;
            }
            if (water != null && flies && water.reached(player, world)) {
                return true;
            }
            boolean webs = !start.inWeb && !line.wades && (player.medium & Movement189.MEDIUM_WEB) != 0;
            webbed += webs ? 1 : 0;
            boolean soaks = webs || (player.medium & ((water == null ? Movement189.MEDIUM_WATER : 0) | Movement189.MEDIUM_LAVA)) != 0 && !hangs && !to.hangs();
            if (soaks || hops > 0 && player.posY < from.height - BELOW || hops == 0 && flies && !player.onGround && !(hangs && StepWorlds.climbs(player, world)) && player.motionY < 0.0 && player.posY < level - BELOW) {
                return false;
            }
            if (to.hangs() ? flies && holds() : water == null && player.onGround && (aloft || line.walks || flies) && stands()) {
                return true;
            }
            if (hops > 0 && player.onGround && aloft && Math.abs(player.posY - from.height) < EDGE) {
                hops--;
                landed = ticks;
                flies = false;
                air = 0;
                continue;
            }
            if (player.onGround && aloft && (to.hangs() ? flies : !line.walks)) {
                strays = Math.abs(player.posY - from.height) < EDGE;
                return false;
            }
        }
        return false;
    }

    private boolean reaches(double[] spot) {
        double x = spot[0] - player.posX;
        double z = spot[1] - player.posZ;
        return x * x + z * z < NEAR_SPOT * NEAR_SPOT || x * player.motionX + z * player.motionZ < 0.0 && x * x + z * z < BESIDE;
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

    private static double arched(double way, double part, int fall, int side) {
        double[] parts = ARC_PARTS[fall];
        int at = 1;
        while (at < ARCS && parts[at] > part) {
            at++;
        }
        double within = Math.max(0.0, Math.min(1.0, (parts[at - 1] - part) / Math.max(1.0e-9, parts[at - 1] - parts[at])));
        return way - side * (ARC_LEANS[fall][at - 1] + within * (ARC_LEANS[fall][at] - ARC_LEANS[fall][at - 1]));
    }

    private boolean holds() {
        return player.posY >= to.height && player.posY < to.height + 1.0 && Math.floor(player.posX) == Math.floor(to.x) && Math.floor(player.posZ) == Math.floor(to.z) && StepWorlds.climbs(player, world);
    }

    private boolean stands() {
        return Math.abs(player.posY - to.height) < EDGE && off() < RIM && (!StepBounces.springs(to) || player.motionY > 0.0);
    }

    private int soaks() {
        double y = player.posY;
        double speed = player.motionY;
        int last = 0;
        for (int tick = 0; tick < LONGEST_FALL && (speed > 0.0 || water.floats(y, speed)); tick++) {
            last = tick;
            y += speed;
            speed = (speed - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        }
        return last;
    }

    private double off() {
        return off(rects, player.posX, player.posZ);
    }

    private static double off(double[][] rects, double atX, double atZ) {
        double out = NEVER;
        for (double[] rect : rects) {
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
