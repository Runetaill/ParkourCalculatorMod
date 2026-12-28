package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.Arrays;
import java.util.SplittableRandom;

final class FrontDart {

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

    private final Front darts;
    private final SplittableRandom random;
    private final Movement189 movement;
    private final FastPlayer p = new FastPlayer();
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];
    private double spread;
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

    FrontDart(Front darts, SplittableRandom random) {
        this.darts = darts;
        this.random = random;
        this.movement = Movement189.on(darts.world(0));
    }

    int[] keys(int ticks) {
        return Arrays.copyOf(keys, ticks);
    }

    int flown() {
        return Math.max(1, flown);
    }

    double miss() {
        return miss;
    }

    FastPlayer end() {
        return p;
    }

    int crossed() {
        return crossed;
    }

    float[] yaws(int ticks) {
        return Arrays.copyOf(yaws, ticks);
    }

    final java.util.ArrayList<Front.Held> later = new java.util.ArrayList<Front.Held>();
    long ticks;

    void flies(Front.Held start, Front.Aim aim, Throw base, double wide) {
        p.copyFrom(start.at.player);
        this.wide = wide;
        raw = false;
        one = base == null ? fresh(start, aim.to) : changed(base, aim.to);
        crossing = aim.crossing(random);
        miss = Double.POSITIVE_INFINITY;
        crossed = 0;
        flown = 0;
        boolean lands = plays(start, aim);
        ticks += flown;
        last = lands ? 0 : Math.min(miss, off(aim.to) + HIGHER * Math.abs(p.posY - aim.to.height));
        if (!lands) (near == null ? aim : near).close(start, keys, yaws, flown, last, random);
        if (!lands)
            aim.nears(
                    start,
                    one,
                    Math.min(miss, off(aim.to) + HIGHER * Math.abs(p.posY - aim.to.height)));
    }

    private int[] rk = new int[LONGEST + 8];
    private float[] ry = new float[LONGEST + 8];
    private int rn;
    boolean raw;
    static final int OPS = Integer.getInteger("f.ops", 3);
    static final int[] MODES = {
        RUNS,
        RUNS,
        RUNS,
        FastMovement.W,
        0,
        FastMovement.S,
        RUNS | FastMovement.SNEAK,
        RUNS | FastMovement.JUMP,
        RUNS | FastMovement.A,
        RUNS | FastMovement.D,
        FastMovement.A,
        FastMovement.D,
        FastMovement.JUMP
    };

    void again(Front.Held start, Front.Aim aim, int[] k, float[] y, double wide) {
        p.copyFrom(start.at.player);
        one = null;
        raw = true;
        rn = Math.min(k.length, LONGEST - 4);
        System.arraycopy(k, 0, rk, 0, rn);
        System.arraycopy(y, 0, ry, 0, rn);
        for (int n = 1 + random.nextInt(OPS); n > 0; n--) edits(wide);
        miss = Double.POSITIVE_INFINITY;
        crossed = 0;
        flown = 0;
        int full = rn;
        grid = false;
        if (!repeats(start, aim)) {
            double m = Math.min(miss, off(aim.to) + HIGHER * Math.abs(p.posY - aim.to.height));
            last = m;
            if (alone) {
                ticks += flown;
                raw = false;
                return;
            }
            Front.Aim to = near == null ? aim : near;
            to.close(start, rk, ry, full, m, random);
            if (grid && Front.QD) to.spots(start, rk, ry, full, m, gx, gz, gvx, gvz, random);
        } else last = 0;
        ticks += flown;
        raw = false;
    }

    Front.Held made;
    boolean chains;

    boolean chain(Front.Held start, Front.Aim aim, int[] k, float[] y) {
        chains = true;
        try {
            for (int i = 0; i < 9; i++) {
                made = null;
                if (exact(start, aim, k, y)) return true;
                if (made == null || flown >= k.length) return false;
                int n = flown;
                k = Arrays.copyOfRange(k, n, k.length);
                y = Arrays.copyOfRange(y, n, y.length);
                start = made;
                aim = Front.leads(start.place, aim.to, aim.place);
            }
            return false;
        } finally {
            chains = false;
        }
    }

    boolean exact(Front.Held start, Front.Aim aim, int[] k, float[] y) {
        p.copyFrom(start.at.player);
        one = null;
        raw = true;
        rn = k.length;
        System.arraycopy(k, 0, rk, 0, rn);
        System.arraycopy(y, 0, ry, 0, rn);
        miss = Double.POSITIVE_INFINITY;
        crossed = 0;
        flown = 0;
        boolean lands = repeats(start, aim);
        last = lands ? -1 : Math.min(miss, off(aim.to) + HIGHER * Math.abs(p.posY - aim.to.height));
        ticks += flown;
        raw = false;
        return lands;
    }

    void given(Front.Held start, Front.Aim aim, int[] k, float[] y, int at, int n) {
        p.copyFrom(start.at.player);
        one = null;
        raw = true;
        rn = n;
        for (int i = 0; i < n; i++) {
            rk[i] = k[at + i];
            ry[i] = y[at + i];
        }
        miss = Double.POSITIVE_INFINITY;
        crossed = 0;
        flown = 0;
        repeats(start, aim);
        if (flown != n) missed++;
        ticks += flown;
        raw = false;
    }

    int missed;

    private void edits(double wide) {
        double by = wide * 40.0 * Math.exp(-8.0 * random.nextDouble()) * gauss();
        int a = random.nextInt(rn), b = random.nextInt(rn);
        if (a > b) {
            int c = a;
            a = b;
            b = c;
        }
        switch (random.nextInt(12)) {
            case 0:
            case 1:
                for (int t = a; t < rn; t++) ry[t] += by;
                break;
            case 2:
            case 3:
                for (int t = a; t <= b; t++) ry[t] += by;
                break;
            case 4:
                for (int t = 0; t < rn; t++) ry[t] += by;
                break;
            case 5:
                {
                    int m = (a + b) / 2;
                    for (int t = a; t <= b; t++)
                        ry[t] += (float) (by * (1.0 - Math.abs(t - m) / (1.0 + (b - a) / 2.0)));
                    break;
                }
            case 6:
                {
                    float from = ry[a], to = turn(ry[b] - from);
                    for (int t = a; t <= b; t++) ry[t] = from + to * (t - a) / Math.max(1, b - a);
                    break;
                }
            case 7:
                if (rn > 2) {
                    System.arraycopy(rk, a + 1, rk, a, rn - a - 1);
                    System.arraycopy(ry, a + 1, ry, a, rn - a - 1);
                    rn--;
                }
                break;
            case 8:
                if (rn < LONGEST - 6) {
                    System.arraycopy(rk, a, rk, a + 1, rn - a);
                    System.arraycopy(ry, a, ry, a + 1, rn - a);
                    rn++;
                }
                break;
            case 9:
                {
                    int m = MODES[random.nextInt(MODES.length)];
                    int e = random.nextBoolean() ? Math.min(rn - 1, a + random.nextInt(3)) : b;
                    for (int t = a; t <= e; t++) rk[t] = m;
                    break;
                }
            case 10:
                if (random.nextInt(3) == 0) {
                    float g = random.nextInt(360) - 180;
                    for (int t = a; t <= b; t++) ry[t] = g;
                } else ry[a] += by;
                break;
            default:
                {
                    int to = random.nextInt(rn);
                    rk[a] = rk[to];
                    if (random.nextBoolean()) rk[a] ^= FastMovement.JUMP;
                }
        }
    }

    private static float turn(float v) {
        return (float) (v - 360.0 * Math.rint(v / 360.0));
    }

    private boolean repeats(Front.Held from, Front.Aim aim) {
        boolean hangs = hangs(from), dry = false, was = !p.onGround;
        int start = from.at.tick;
        double low = Math.min(aim.to.height, from.at.player.posY) - MISSED;
        for (int t = 0; t < Math.min(LONGEST, rn + 14); t++) {
            int k = t < rn ? rk[t] : rk[rn - 1] & ~FastMovement.JUMP;
            keys[t] = k;
            yaws[t] = wrapped(t < rn ? ry[t] : ry[rn - 1]);
            p.yaw = yaws[t];
            boolean aloft = !p.onGround;
            double bx = p.posX,
                    bz = p.posZ,
                    before = p.posY,
                    h = aim.to.height,
                    beside =
                            aloft && before > h + EDGE && before + p.motionY < h + EDGE
                                    ? off(aim.to)
                                    : Double.NaN;
            movement.world(from.world(darts, t));
            movement.tick(p, k);
            flown = t + 1;
            dry |= !p.onGround && p.medium == 0;
            if (beside == beside) {
                gx = bx;
                gz = bz;
                gvx = p.motionX;
                gvz = p.motionZ;
                grid = true;
            }
            if (beside < miss) miss = beside;
            if (darts.reaches(p)) {
                darts.ends(from, aim, this, keys(t + 1), yaws(t + 1));
                return true;
            }
            if (start + t + 1 >= darts.best()
                    || darts.isBelow(p)
                    || p.motionY < 0.0 && !p.onGround && p.posY < low) return false;
            if (p.onGround
                    ? aloft || t + 1 >= rn
                    : p.medium != 0 && (dry && !holds() || t + 1 >= rn)
                            || chains
                                    && t + 1 >= rn
                                    && aim.to.hangs()
                                    && darts.ground.under(p, from.world(darts, t + 1)) == aim.to) {
                StepLand.Node on = darts.lands(from, aim, this, p, t + 1);
                if (on != null || t + 1 >= rn) return on == aim.to;
            }
        }
        return false;
    }

    int[] lastKeys() {
        return Arrays.copyOf(rk, rn);
    }

    float[] lastYaws() {
        return Arrays.copyOf(ry, rn);
    }

    int lastCount() {
        return rn;
    }

    boolean alone;
    double last = 9;
    Front.Aim near;
    double gx, gz, gvx, gvz;
    boolean grid;

    private boolean holds() {
        return false;
    }

    Throw how() {
        return one;
    }

    double wide = 1.0;

    private Throw fresh(Front.Held from, StepLand.Node to) {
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
        out.run =
                random.nextInt(5) < 2
                        ? 0
                        : 1 + (int) (-Math.log(1.0 - random.nextDouble()) * RUN_UP);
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
        out.stops =
                out.walks && random.nextInt(3) == 0
                        ? out.run + 1
                        : hangs && out.run > 0 && random.nextBoolean() ? out.run : LONGEST;
        out.sneaks = hangs && random.nextInt(6) == 0;
        out.swims = (p.medium & SOAKED) != 0 && random.nextInt(4) != 0;
        out.curve = random.nextInt(3) == 0 ? 0.0 : MOST_CURVE * (2.0 * random.nextDouble() - 1.0);
        out.rests = random.nextInt(4) == 0;
        out.strafes = strafe();
        if (random.nextInt(6) == 0) {
            straight(out);
        }
        return out;
    }

    private Throw changed(Throw of, StepLand.Node to) {
        Throw out = of.copy();
        spread = wide * CHANGE * Math.exp(-7.0 * random.nextDouble());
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
                    out.curve =
                            Math.max(-MOST_CURVE, Math.min(MOST_CURVE, out.curve + 0.3 * gauss()));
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
            }
        }
        return out;
    }

    private boolean plays(Front.Held from, Front.Aim aim) {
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
            if (one.ahead > 0.0
                    && !leaves
                    && !hangs
                    && (t > LONGEST_RUN || p.onGround && isEdge(from.at.node))) {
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
                    if (fall == 0
                            && p.posY < height - BELOW
                            && !aim.to.stands()
                            && !aim.to.hangs()) {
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
                yaw = t < one.back ? one.backs : t < one.run ? one.runs : one.jumps;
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
            boolean aloft = !p.onGround;
            double before = p.posY;
            double beside =
                    stands && t > 0 && before > height + EDGE && before + p.motionY < height + EDGE
                            ? off(aim.to)
                            : Double.NaN;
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
                darts.ends(from, aim, this, keys(t + 1), yaws(t + 1));
                return true;
            }
            if (start + t + 1 >= darts.best()
                    || darts.isBelow(p)
                    || leaves && !p.onGround && p.motionY < 0.0 && p.posY < height - MISSED) {
                return false;
            }
            if (leaves
                    && !p.onGround
                    && aim.to.hangs()
                    && catches(aim.to, from.world(darts, t + 1))) {
                return darts.lands(from, aim, this, p, t + 1) == aim.to;
            }
            boolean later = t > one.run + 1;
            if (leaves
                    && (p.onGround ? aloft || later : p.medium != 0 && later && (dry || !hangs))) {
                return darts.lands(from, aim, this, p, t + 1) == aim.to;
            }
        }
        return false;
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
        return p.posY >= rung.height
                && p.posY < rung.height + 1.0
                && Math.floor(p.posX) == Math.floor(rung.x)
                && Math.floor(p.posZ) == Math.floor(rung.z)
                && StepWorlds.climbs(p, world);
    }

    private boolean hangs(Front.Held from) {
        return !p.onGround && (p.medium != 0 || from.at.node.hangs());
    }

    private void aims(Throw out, StepLand.Node to) {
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

    static final double INSET = Double.parseDouble(System.getProperty("f.inset", "0.03"));

    private double gap(double[] rect) {
        double ix = Math.min(INSET, 0.4 * (rect[1] - rect[0])),
                iz = Math.min(INSET, 0.4 * (rect[3] - rect[2]));
        double x = Math.max(0.0, Math.max(rect[0] + ix - p.posX, p.posX - rect[1] + ix));
        double z = Math.max(0.0, Math.max(rect[2] + iz - p.posZ, p.posZ - rect[3] + iz));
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
        return BELL
                * (random.nextDouble()
                        + random.nextDouble()
                        + random.nextDouble()
                        + random.nextDouble()
                        - 2.0);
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
        return Math.sqrt(1.0 - part)
                * (90.0 + part * (ASIDE_1 + part * (ASIDE_2 + part * ASIDE_3)));
    }

    private int fall(double to) {
        int out =
                nextFall > 0 && p.posY == nextY && p.motionY == nextSpeed
                        ? nextFall
                        : falls(p.posY, p.motionY, to);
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
