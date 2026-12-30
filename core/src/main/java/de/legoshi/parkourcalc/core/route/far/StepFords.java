package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.function.BooleanSupplier;

final class StepFords {

    private static final int RUNS = FastMovement.W | FastMovement.A | FastMovement.SPRINT;
    private static final int JUMPS = RUNS | FastMovement.JUMP;
    private static final int LEAPS = FastMovement.W | FastMovement.SPRINT | FastMovement.JUMP;
    private static final float ASIDE = 45.0F;
    private static final int LONGEST_RUN = 8;
    private static final int LONGEST_JUMP = 24;
    private static final int LONGEST_SWIM = 12;
    private static final int LONGEST_FLIGHT = 24;
    private static final int LONGEST_SLIP = 8;
    private static final int LONGEST_CLIMB = 24;
    private static final int WAYS = 24;
    private static final int FIRST_PUSHES = 20_000;
    private static final double WIDE = 25.0;
    private static final double TO_THE_WALL = 60.0;
    private static final double DRY = 2.0;
    private static final double BESIDE = 0.5;
    private static final double KICK = 0.3;
    private static final double NEARLY = 1.0e-3;
    private static final double TOO_LOW = 1.8;
    private static final double BELOW = 2.0;
    private static final double LONGEST_FALL = 3.0;
    private static final double PER_PLACE = 12.0;
    private static final double SMALL = 0.5;
    private static final int ENOUGH = 8;
    private static final int KEPT = 12;
    private static final int FRESH = 4;
    private static final int STUCK = 1500;

    private static final class Leap {
        private int run;
        private int later;
        private boolean through;
        private double[] turns;
    }

    private static final class Throw {
        private Leap[] leaps;
        private double push;
        private int later;
        private double[] turns;
        private double misses = Double.POSITIVE_INFINITY;
    }

    private final StepBoard board;
    private final StepArrival from;
    private final List<StepLand.Node> places;
    private final StepLand.Node to;
    private final HopGoal pool;
    private final Movement189 movement;
    private long flown;
    private long pushed;
    private final Random random;
    private final int[] keys;
    private final float[] yaws;
    private final Throw[] nearest = new Throw[KEPT];
    private double here = Double.POSITIVE_INFINITY;
    private double closest = Double.POSITIVE_INFINITY;
    private int gained;
    private int thrown;

    StepFords(StepBoard board, StepArrival from, List<StepLand.Node> places, StepLand.Node to, long seed) {
        this.random = new Random(31L * (31L * from.tick + to.id) + seed);
        this.board = board;
        this.from = from;
        this.places = places;
        this.to = to;
        this.pool = to.dips() ? StepTrial.dip(board.ground.goal(to), to) : null;
        this.movement = Movement189.on(board.worlds(from).at(from.tick));
        this.keys = new int[places.size() * (LONGEST_RUN + LONGEST_JUMP) + LONGEST_SWIM + LONGEST_FLIGHT + LONGEST_SLIP + LONGEST_CLIMB + 1];
        this.yaws = new float[keys.length];
    }

    static boolean knows(StepArrival from, List<StepLand.Node> places, StepLand.Node to) {
        StepLand.Node pool = places.get(places.size() - 1);
        return from.player.onGround && (pool.swims() || pool.dips()) && !to.swims() && places.subList(0, places.size() - 1).stream().allMatch(StepLand.Node::stands);
    }

    List<StepArrival> lands(BooleanSupplier over, long nanos) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepClock clock = StepClock.after(nanos);
        StepClock first = StepClock.after(nanos / 4);
        while (out.size() < ENOUGH && !clock.over() && !over.getAsBoolean() && (closest < PER_PLACE || !first.over())) {
            Throw old = nearest[random.nextInt(KEPT)];
            Throw next = old == null || thrown % FRESH == 0 ? fresh() : moved(old);
            thrown++;
            StepArrival landed = flies(next);
            if (landed != null) {
                next.misses = 0.0;
                out.add(landed);
            }
            keeps(next);
        }
        return out;
    }

    String tells() {
        return String.format(Locale.ROOT, "%d thrown, nearest %.2f", thrown, closest);
    }

    private void keeps(Throw next) {
        int worst = 0;
        for (int i = 0; i < KEPT && nearest[worst] != null; i++) {
            worst = nearest[i] == null || nearest[i].misses > nearest[worst].misses ? i : worst;
        }
        if (nearest[worst] == null || next.misses < nearest[worst].misses) {
            nearest[worst] = next;
        }
        if (next.misses < here) {
            here = next.misses;
            gained = thrown;
        }
        closest = Math.min(closest, here);
        if (thrown - gained > STUCK) {
            Arrays.fill(nearest, null);
            here = Double.POSITIVE_INFINITY;
            gained = thrown;
        }
    }

    private Throw fresh() {
        Throw out = new Throw();
        out.leaps = new Leap[places.size()];
        for (int i = 0; i < out.leaps.length; i++) {
            Leap leap = new Leap();
            leap.run = random.nextInt(LONGEST_RUN);
            leap.later = 1 + random.nextInt(LONGEST_JUMP / 2);
            leap.through = random.nextBoolean();
            leap.turns = new double[]{turn(WIDE), turn(WIDE), turn(WIDE)};
            out.leaps[i] = leap;
        }
        out.push = turn(TO_THE_WALL);
        out.later = 1 + random.nextInt(LONGEST_JUMP / 2);
        out.turns = new double[]{turn(WIDE), turn(WIDE)};
        return out;
    }

    private Throw moved(Throw old) {
        Throw out = new Throw();
        double by = SMALL * Math.pow(random.nextDouble(), 3.0);
        int part = random.nextInt(old.leaps.length + 2);
        boolean all = part > old.leaps.length;
        out.leaps = new Leap[old.leaps.length];
        for (int i = 0; i < out.leaps.length; i++) {
            Leap known = old.leaps[i];
            if (!all && part != i) {
                out.leaps[i] = known;
                continue;
            }
            Leap leap = new Leap();
            leap.run = Math.max(0, Math.min(LONGEST_RUN - 1, known.run + nudge(1)));
            leap.later = Math.max(1, known.later + nudge(2));
            leap.through = known.through;
            leap.turns = Arrays.stream(known.turns).map(turn -> turn + by * turn(WIDE)).toArray();
            out.leaps[i] = leap;
        }
        out.push = old.push;
        out.later = old.later;
        out.turns = old.turns;
        if (!all && part < old.leaps.length) {
            return out;
        }
        out.push = old.push + by * turn(TO_THE_WALL);
        out.later = Math.max(1, old.later + nudge(2));
        out.turns = Arrays.stream(old.turns).map(turn -> turn + by * turn(WIDE)).toArray();
        return out;
    }

    private StepArrival flies(Throw as) {
        FastPlayer p = from.player.copy();
        StepArrival at = from;
        int tick = 0;
        for (int i = 0; i < places.size(); i++) {
            StepLand.Node place = places.get(i);
            StepLand.Node next = i + 1 < places.size() ? places.get(i + 1) : to;
            int began = tick;
            as.misses = PER_PLACE * (places.size() - i + 1);
            tick = leaps(p, as, as.leaps[i], place, next, tick);
            if (tick < 0) {
                return null;
            }
            at = new StepArrival(at, place, p.copy(), Arrays.copyOfRange(keys, began, tick), Arrays.copyOfRange(yaws, began, tick));
        }
        as.misses = PER_PLACE;
        int wet = tick;
        float push = StepKicks.toward(p, to, 0.0) + (float) as.push;
        while (!kicks(p)) {
            if (p.onGround || !p.inWater || tick >= wet + LONGEST_SWIM) {
                return null;
            }
            ticks(p, tick++, JUMPS, push);
        }
        double[] box = HopRects.hull(to.rects);
        int flying = tick;
        float straight = StepKicks.toward(p, to, 0.0);
        boolean flew = false;
        while (tick < flying + LONGEST_FLIGHT) {
            flew |= !p.inWater;
            ticks(p, tick, JUMPS, straight + (float) as.turns[tick < flying + as.later ? 0 : 1]);
            tick++;
            if (lands(p, tick)) {
                return ends(at, p, wet, tick);
            }
            if (p.onGround || p.posY < to.height - LONGEST_FALL) {
                return null;
            }
            as.misses = Math.min(as.misses, misses(p, to, box) + 3.0 * DRY);
            if (flew && (p.inWater || p.collidedHorizontally) && HopRects.gap(box, new double[]{p.posX, p.posX, p.posZ, p.posZ}) < BESIDE) {
                if (2 * pushed > flown + FIRST_PUSHES) {
                    return null;
                }
                as.misses = misses(p, to, box) + (p.inWater ? 3.0 : 2.0) * DRY;
                return pushes(as, at, p, wet, tick);
            }
        }
        return null;
    }

    private StepArrival pushes(Throw as, StepArrival at, FastPlayer met, int wet, int began) {
        for (int first = 0; first < (met.inWater ? 1 : WAYS); first++) {
            FastPlayer p = met.copy();
            int tick = began;
            while (!p.inWater && tick < began + LONGEST_SLIP && p.posY > to.height - LONGEST_FALL) {
                ticks(p, tick++, JUMPS, first * 360.0F / WAYS);
                pushed++;
                if (lands(p, tick)) {
                    return ends(at, p, wet, tick);
                }
            }
            as.misses = p.inWater && !met.inWater ? Math.min(as.misses, 1.5 * DRY) : as.misses;
            for (int second = 0; p.inWater && second < WAYS; second++) {
                StepArrival landed = kicks(as, at, p.copy(), wet, tick, second * 360.0F / WAYS);
                if (landed != null) {
                    return landed;
                }
            }
        }
        return null;
    }

    private StepArrival kicks(Throw as, StepArrival at, FastPlayer p, int wet, int began, float yaw) {
        boolean kicked = false;
        for (int tick = began; tick < began + LONGEST_CLIMB && (kicked || tick < began + LONGEST_SLIP && p.inWater); ) {
            ticks(p, tick, JUMPS, kicked ? StepKicks.toward(p, to, 0.0) : yaw);
            tick++;
            pushed++;
            if (lands(p, tick)) {
                return ends(at, p, wet, tick);
            }
            if (p.onGround) {
                return null;
            }
            kicked |= kicks(p);
            as.misses = p.collidedHorizontally ? Math.min(as.misses, kicked ? 0.5 * DRY : DRY) : as.misses;
        }
        return null;
    }

    private boolean lands(FastPlayer p, int tick) {
        FastWorld world = board.worlds(from).at(from.tick + tick);
        return to.dips() ? pool.soaks(p, world) : board.ground.under(p, world) == to;
    }

    private StepArrival ends(StepArrival at, FastPlayer p, int wet, int tick) {
        return new StepArrival(at, to, p, Arrays.copyOfRange(keys, wet, tick), Arrays.copyOfRange(yaws, wet, tick));
    }

    private int leaps(FastPlayer p, Throw as, Leap leap, StepLand.Node place, StepLand.Node next, int began) {
        double[] box = HopRects.hull(place.rects);
        double before = as.misses - PER_PLACE;
        boolean wet = place.swims() || place.dips();
        float straight = StepKicks.toward(p, leap.through ? next : place, 0.0);
        for (int tick = began; tick < began + leap.run + LONGEST_JUMP; ) {
            int since = tick - began;
            boolean leaps = since == leap.run;
            if (since <= leap.run && !p.onGround) {
                return -1;
            }
            float yaw = straight + (float) leap.turns[since < leap.run ? 0 : since < leap.run + leap.later ? 1 : 2];
            ticks(p, tick++, leaps ? LEAPS : since < leap.run ? RUNS : JUMPS, leaps ? yaw - ASIDE : yaw);
            if (since > leap.run && (wet ? p.inWater : p.onGround && board.ground.under(p, board.worlds(from).at(from.tick + tick)) == place)) {
                return tick;
            }
            if (since > leap.run && (p.onGround || p.inWater) || p.posY < place.height - BELOW) {
                return -1;
            }
            as.misses = Math.min(as.misses, before + misses(p, place, box));
        }
        return -1;
    }

    private static boolean kicks(FastPlayer p) {
        return p.collidedHorizontally && Math.abs(p.motionY - KICK) < NEARLY;
    }

    private static double misses(FastPlayer p, StepLand.Node place, double[] box) {
        return p.posY < place.height - TOO_LOW ? Double.POSITIVE_INFINITY : HopRects.gap(box, new double[]{p.posX, p.posX, p.posZ, p.posZ}) + Math.max(0.0, place.height - p.posY);
    }

    private void ticks(FastPlayer p, int tick, int with, float yaw) {
        flown++;
        keys[tick] = with;
        yaws[tick] = yaw;
        board.worlds(from).tick(movement, p, from.tick + tick, with, yaw);
    }

    private int nudge(int most) {
        return random.nextInt(4) == 0 ? random.nextInt(2 * most + 1) - most : 0;
    }

    private double turn(double wide) {
        return wide * random.nextGaussian();
    }
}
