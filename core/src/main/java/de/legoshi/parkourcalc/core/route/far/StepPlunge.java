package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

final class StepPlunge {

    private static final int AHEAD = FastMovement.W | FastMovement.SPRINT;
    private static final int ASLANT = AHEAD | FastMovement.A;
    private static final float ASIDE = 45.0F;
    private static final double KICK = 0.3;
    private static final double NEARLY = 1.0e-3;
    private static final double INSET = 0.05;
    private static final double SOAKED = 0.26;
    private static final double SUNK = 1.5;
    private static final double BLOCKED = 0.3;
    private static final double FALLEN = 2.0;
    private static final double DRY = 5.0;
    private static final double UNKICKED = 3.0;
    private static final double SHORT = 20.0;
    private static final double FAR = 40.0;
    private static final int LONGEST = 45;
    private static final int FANS = 400;
    private static final int STALE = 2_500;
    private static final int WALKS = 0;
    private static final int RUNS = 1;
    private static final int BENDS = 2;
    private static final int PAUSES = 3;
    private static final int TURNS = 4;
    private static final int SWINGS = 5;
    private static final int[] MOST = {10, 6, 9, 5, 9, 15};
    private static final int WALK = 0;
    private static final int RUN = 1;
    private static final int JUMP = 2;
    private static final int RISE = 3;
    private static final int FALL = 4;
    private static final int AIM = 5;
    private static final int LEAP = 6;
    private static final int FLY = 7;
    private static final int SWING = 8;
    private static final int PRESS = 9;
    private static final double[] WIDE = {60.0, 20.0, 20.0, 20.0, 20.0, 20.0, 15.0, 20.0, 20.0, 20.0};

    private static final class Try {
        private final int[] ticks;
        private final double[] yaws;
        private final double[] aim;
        private double lead;
        private double miss = Double.MAX_VALUE;

        private Try(int[] ticks, double[] yaws, double[] aim, double lead) {
            this.ticks = ticks;
            this.yaws = yaws;
            this.aim = aim;
            this.lead = lead;
        }

        private Try copy() {
            return new Try(ticks.clone(), yaws.clone(), aim.clone(), lead);
        }
    }

    private final StepBoard board;
    private final StepWorlds worlds;
    private final StepArrival from;
    private final StepLand.Node ledge;
    private final StepLand.Node pool;
    private final StepLand.Node to;
    private final HopGoal goal;
    private final Movement189 movement;
    private final double[] box;
    private final Random random;
    private final int[] keys = new int[4 * LONGEST];
    private final float[] yaws = new float[4 * LONGEST];
    private int played;
    private int landed;
    private int kicked;

    StepPlunge(StepBoard board, StepArrival from, StepLand.Node ledge, StepLand.Node pool, StepLand.Node to, int round) {
        this.board = board;
        this.worlds = board.worlds(from);
        this.from = from;
        this.ledge = ledge;
        this.pool = pool;
        this.to = to;
        this.goal = StepAsks.goal(to);
        this.movement = Movement189.on(worlds.at(from.tick));
        this.box = to.dips() ? open() : shrunk(HopRects.hull(to.rects), INSET);
        this.random = new Random(31L * (31L * from.tick + to.id) + round);
    }

    static boolean asks(StepLand.Node pool, StepLand.Node to) {
        return pool.boosts() && (to.dips() || to.stands() || to.hangs());
    }

    List<StepArrival> lands(long nanos) {
        StepClock clock = StepClock.after(nanos);
        try (RouteTimes.Span span = RouteTimes.span("jumps through floating water")) {
            while (!clock.over() && !board.task.over()) {
                Try best = climbs(clock);
                if (best != null && best.miss == 0.0) {
                    return arrivals(best);
                }
            }
        }
        return new ArrayList<StepArrival>();
    }

    private Try climbs(StepClock clock) {
        Try best = null;
        for (int i = 0; i < FANS && !clock.over(); i++) {
            Try next = fresh();
            next.miss = misses(next);
            best = best == null || next.miss < best.miss ? next : best;
        }
        for (int since = 0; best != null && best.miss > 0.0 && since < STALE && !clock.over(); since++) {
            Try next = moved(best);
            next.miss = misses(next);
            since = next.miss < best.miss ? 0 : since;
            best = next.miss <= best.miss ? next : best;
        }
        return best;
    }

    private Try fresh() {
        int[] ticks = new int[MOST.length];
        for (int i = 0; i < ticks.length; i++) {
            ticks[i] = random.nextInt(MOST[i]);
        }
        FastPlayer p = from.player;
        double on = ledge == null ? 0.0 : heading(ledge.x - p.posX, ledge.z - p.posZ);
        double past = ledge == null ? heading(pool.x - p.posX, pool.z - p.posZ) : heading(pool.x - ledge.x, pool.z - ledge.z);
        double[] yaws = {360.0 * random.nextDouble(), on, on, on, on, past, past, past, past, past};
        for (int i = RUN; i < PRESS; i++) {
            yaws[i] += WIDE[i] * random.nextGaussian();
        }
        yaws[PRESS] += (random.nextBoolean() ? 90.0 : -90.0) * random.nextDouble() * random.nextDouble();
        double[] aim = {box[0] + (box[1] - box[0]) * random.nextDouble(), box[2] + (box[3] - box[2]) * random.nextDouble()};
        return new Try(ticks, yaws, aim, 7.0 * random.nextDouble());
    }

    private Try moved(Try best) {
        Try next = best.copy();
        double wide = Math.pow(10.0, -1.5 * random.nextDouble());
        for (int i = 0; i < next.ticks.length; i++) {
            next.ticks[i] = random.nextInt(4) == 0 ? Math.max(0, next.ticks[i] + random.nextInt(3) - 1) : next.ticks[i];
        }
        for (int i = 0; i < next.yaws.length; i++) {
            next.yaws[i] += random.nextInt(3) == 0 ? wide * WIDE[i] * random.nextGaussian() : 0.0;
        }
        for (int i = 0; i < next.aim.length; i++) {
            double moved = next.aim[i] + (random.nextInt(5) == 0 ? BLOCKED * random.nextGaussian() : 0.0);
            next.aim[i] = Math.max(box[2 * i], Math.min(box[2 * i + 1], moved));
        }
        next.lead = random.nextInt(5) == 0 ? Math.max(0.0, next.lead + random.nextGaussian()) : next.lead;
        return next;
    }

    private double misses(Try next) {
        FastPlayer p = from.player.copy();
        played = 0;
        landed = 0;
        if (ledge != null) {
            double miss = reaches(next, p);
            if (miss > 0.0) {
                return miss;
            }
            landed = played;
        }
        for (int i = 0; i < next.ticks[PAUSES]; i++) {
            if (!p.onGround) {
                return SHORT;
            }
            plays(p, ASLANT, next.yaws[AIM]);
        }
        if (!p.onGround) {
            return SHORT;
        }
        plays(p, AHEAD | FastMovement.JUMP, next.yaws[LEAP]);
        for (int tick = 1; tick < LONGEST && !p.onGround; tick++) {
            boolean wet = p.inWater;
            boolean presses = wet || tick >= next.ticks[TURNS] + next.ticks[SWINGS];
            plays(p, wet ? ASLANT | FastMovement.JUMP : ASLANT, next.yaws[presses ? PRESS : tick < next.ticks[TURNS] ? FLY : SWING]);
            if (p.collidedHorizontally && Math.abs(p.motionY - KICK) < NEARLY) {
                kicked = played;
                return flies(next, p);
            }
            if (p.posY < pool.height - 1.0) {
                break;
            }
        }
        double gap = gap(HopRects.hull(pool.rects), p);
        return gap > 0.0 ? DRY + gap : UNKICKED;
    }

    private double reaches(Try next, FastPlayer p) {
        for (int i = 0; i < next.ticks[WALKS] + next.ticks[RUNS]; i++) {
            if (!p.onGround) {
                return FAR;
            }
            plays(p, i < next.ticks[WALKS] ? FastMovement.W : ASLANT, next.yaws[i < next.ticks[WALKS] ? WALK : RUN]);
        }
        if (!p.onGround) {
            return FAR;
        }
        plays(p, AHEAD | FastMovement.JUMP, next.yaws[JUMP]);
        for (int tick = 1; tick < LONGEST && !p.onGround && (p.motionY > 0.0 || p.posY > ledge.height); tick++) {
            plays(p, ASLANT, next.yaws[tick < next.ticks[BENDS] ? RISE : FALL]);
        }
        boolean there = p.onGround && board.ground.under(p, worlds.at(from.tick + played - 1)) == ledge;
        return there ? 0.0 : SHORT + 1.0 + gap(HopRects.hull(ledge.rects), p);
    }

    private double flies(Try next, FastPlayer p) {
        double miss = UNKICKED - NEARLY;
        double level = to.height - (to.dips() ? SOAKED : 0.0);
        double blocked = 0.0;
        for (int tick = 0; tick < LONGEST && !p.onGround && p.posY > level - FALLEN; tick++) {
            double x = p.posX + next.lead * p.motionX;
            double z = p.posZ + next.lead * p.motionZ;
            plays(p, ASLANT | FastMovement.JUMP, heading(next.aim[0] - x, next.aim[1] - z));
            if (lands(p)) {
                return 0.0;
            }
            if (p.motionY < 0.0) {
                blocked = p.collidedHorizontally ? BLOCKED : blocked;
                miss = Math.min(miss, NEARLY + blocked + gap(box, p) + SUNK * Math.max(0.0, level - p.posY));
            }
        }
        return miss;
    }

    private boolean lands(FastPlayer p) {
        if (to.dips()) {
            return goal.soaks(p, worlds.at(from.tick + played - 1));
        }
        return goal.reached(p, worlds.at(from.tick + played - 1)) && board.ground.under(p, worlds.at(from.tick + played - 1)) == to;
    }

    private void plays(FastPlayer p, int held, double heading) {
        keys[played] = held;
        yaws[played] = (float) heading + ((held & FastMovement.A) != 0 ? ASIDE : 0.0F);
        worlds.tick(movement, p, from.tick + played, keys[played], yaws[played]);
        played++;
    }

    private List<StepArrival> arrivals(Try best) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        misses(best);
        StepArrival at = from;
        int since = 0;
        if (ledge != null) {
            at = part(at, ledge, 0, landed);
            out.add(at);
            since = landed;
        }
        at = part(at, pool, since, kicked);
        out.add(at);
        out.add(part(at, to, kicked, played));
        return out;
    }

    private StepArrival part(StepArrival at, StepLand.Node node, int since, int until) {
        int[] keys = Arrays.copyOfRange(this.keys, since, until);
        float[] yaws = Arrays.copyOfRange(this.yaws, since, until);
        return new StepArrival(at, node, worlds.plays(at, keys, yaws), keys, yaws);
    }

    private double[] open() {
        double[] pad = HopRects.hull(to.rects);
        double[] out = {pad[1], pad[0], pad[3], pad[2]};
        for (double x = pad[0] + INSET / 2.0; x < pad[1]; x += INSET) {
            for (double z = pad[2] + INSET / 2.0; z < pad[3]; z += INSET) {
                if (StepPark.free(worlds.at(from.tick), x, to.height - SOAKED, z)) {
                    out = new double[]{Math.min(out[0], x), Math.max(out[1], x), Math.min(out[2], z), Math.max(out[3], z)};
                }
            }
        }
        return out[0] > out[1] ? shrunk(pad, INSET) : out;
    }

    private static double[] shrunk(double[] pad, double inset) {
        return new double[]{pad[0] + inset, pad[1] - inset, pad[2] + inset, pad[3] - inset};
    }

    private static double heading(double x, double z) {
        return Math.toDegrees(Math.atan2(-x, z));
    }

    private static double gap(double[] rect, FastPlayer p) {
        return HopRects.gap(rect, new double[]{p.posX, p.posX, p.posZ, p.posZ});
    }
}
