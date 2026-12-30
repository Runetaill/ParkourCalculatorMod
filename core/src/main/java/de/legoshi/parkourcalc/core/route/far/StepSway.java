package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

final class StepSway {

    private static final int ASLANT = FastMovement.W | FastMovement.SPRINT | FastMovement.A;
    private static final float ASIDE = 45.0F;
    private static final double INSET = 0.05;
    private static final double SUNK = 1.5;
    private static final double BLOCKED = 0.3;
    private static final double FALLEN = 2.0;
    private static final double ASTRAY = 10.0;
    private static final double TURNED = 30.0;
    private static final double LEADS = 7.0;
    private static final int LONGEST = 60;
    private static final int FANS = 12;
    private static final int SHAKES = 12;
    private static final int STALE = 400;
    private static final double GAINED = 1.0e-3;
    private static final int LATER = 3;
    private static final int LONGER = 20;
    private static final int STRETCHED = 4;
    private static final int HOLDS = 10;
    private static final int KINDS = 4;
    private static final int HOPS = 1;
    private static final int RUNS = 2;
    private static final int RUN = 10;
    private static final int HOP = 12;
    private static final double VEERS = 20.0;
    private static final float HALF_TURN = 180.0F;

    private final class Try {
        private final int[] keys;
        private final float[] yaws;
        private final int holds;
        private final double held;
        private final double[] aim;
        private final double lead;
        private double miss;

        private Try(int[] keys, float[] yaws, int holds, double held, double[] aim, double lead) {
            this.keys = keys;
            this.yaws = yaws;
            this.holds = holds;
            this.held = held;
            this.aim = aim;
            this.lead = lead;
            this.miss = misses(this);
        }
    }

    private final StepBoard board;
    private final StepWorlds worlds;
    private final StepArrival start;
    private final List<StepArrival> over;
    private final StepLand.Node to;
    private final HopGoal goal;
    private final Movement189 movement;
    private final double[] box;
    private final double[] slime;
    private final Random random;
    private final int[] keys;
    private final float[] yaws;
    private final int longest;
    private final boolean hopsFirst;
    private int played;
    private int landed;

    StepSway(StepBoard board, StepArrival from, int back, StepLand.Node to, int round) {
        this.board = board;
        List<StepArrival> over = new ArrayList<StepArrival>();
        StepArrival at = from;
        for (int i = 0; i < back && at.before != null; i++, at = at.before) {
            over.add(0, at);
        }
        this.over = over;
        this.start = at;
        this.worlds = board.worlds(at);
        this.to = to;
        this.goal = StepAsks.goal(to);
        this.movement = Movement189.on(worlds.at(at.tick));
        this.box = shrunk(to.hangs() ? room(worlds.at(from.tick), to) : HopRects.hull(to.rects));
        this.slime = HopRects.hull(from.node.rects);
        this.random = new Random(31L * (31L * at.tick + to.id) + round);
        this.keys = new int[from.tick - at.tick + LONGER + LATER + LONGEST];
        this.longest = from.tick - at.tick + LONGER;
        this.hopsFirst = round % 2 == 1;
        this.yaws = new float[keys.length];
    }

    List<StepArrival> lands(long nanos) {
        StepClock clock = StepClock.after(nanos);
        try (RouteTimes.Span span = RouteTimes.span("changes the way onto a slime for the jump behind it")) {
            Try top = null;
            for (int i = 0; !clock.over() && !board.task.over(); i++) {
                int kind = hopsFirst && i % KINDS != KINDS - 1 ? HOPS : i % KINDS;
                Try best = climbs(clock, kind == KINDS - 1 ? top : null, hopsFirst || i > 0, kind);
                top = top == null || best.miss < top.miss ? best : top;
                if (best.miss == 0.0) {
                    return arrivals(best);
                }
            }
        }
        return new ArrayList<StepArrival>();
    }

    private Try climbs(StepClock clock, Try top, boolean shaken, int kind) {
        Try best = known();
        for (int i = 1; i < FANS && best.miss > 0.0 && !clock.over(); i++) {
            Try next = top != null ? top : kind == HOPS || kind == RUNS ? runs(known(), kind == HOPS) : known();
            for (int k = random.nextInt(SHAKES); shaken && k >= 0; k--) {
                Try other = moved(next);
                next = other.miss < ASTRAY ? other : next;
            }
            best = shaken && i == 1 || next.miss < best.miss ? next : best;
        }
        for (int since = 0; best.miss > 0.0 && since < STALE && !clock.over(); since++) {
            Try next = moved(best);
            since = next.miss < best.miss - GAINED ? 0 : since;
            best = next.miss <= best.miss ? next : best;
        }
        return best;
    }

    private Try known() {
        int ticks = over.stream().mapToInt(at -> at.keys.length).sum();
        int[] keys = new int[ticks];
        float[] yaws = new float[ticks];
        int next = 0;
        for (StepArrival at : over) {
            System.arraycopy(at.keys, 0, keys, next, at.keys.length);
            System.arraycopy(at.yaws, 0, yaws, next, at.keys.length);
            next += at.keys.length;
        }
        double[] aim = {box[0] + (box[1] - box[0]) * random.nextDouble(), box[2] + (box[3] - box[2]) * random.nextDouble()};
        return new Try(keys, yaws, random.nextInt(HOLDS), 360.0 * random.nextDouble(), aim, LEADS * random.nextDouble());
    }

    private Try runs(Try known, boolean hops) {
        int last = over.get(over.size() - 1).keys.length;
        int since = known.keys.length - last;
        int jump = since;
        while (jump < known.keys.length && (known.keys[jump] & FastMovement.JUMP) == 0) {
            jump++;
        }
        int away = random.nextInt(RUN);
        int towards = hops ? HOP - random.nextInt(2) : 1 + random.nextInt(RUN);
        int air = known.keys.length - jump;
        int ticks = since + away + towards + air;
        if (air == 0 || ticks > longest) {
            return known;
        }
        int[] keys = Arrays.copyOf(known.keys, ticks);
        float[] yaws = Arrays.copyOf(known.yaws, ticks);
        float there = known.yaws[jump] + (float) (VEERS * random.nextGaussian());
        float back = there + HALF_TURN + (float) (2.0 * VEERS * random.nextGaussian());
        for (int i = since; i < since + away + towards; i++) {
            keys[i] = FastMovement.W | FastMovement.SPRINT | (hops && i >= since + away ? FastMovement.JUMP : 0);
            yaws[i] = i < since + away ? back : there;
        }
        System.arraycopy(known.keys, jump, keys, ticks - air, air);
        System.arraycopy(known.yaws, jump, yaws, ticks - air, air);
        return new Try(keys, yaws, known.holds, known.held, known.aim, known.lead);
    }

    private Try moved(Try best) {
        int[] keys = best.keys.clone();
        float[] yaws = best.yaws.clone();
        double wide = TURNED * Math.pow(10.0, -2.5 * random.nextDouble());
        int changes = random.nextInt(3);
        for (int i = 0; i < changes && keys.length > 1; i++) {
            int since = random.nextInt(keys.length);
            int until = Math.min(keys.length, since + 1 + random.nextInt(keys.length));
            int kind = random.nextInt(8);
            float turn = (float) (wide * random.nextGaussian());
            if (kind == 0) {
                Arrays.fill(keys, since, Math.min(until, since + LATER), keys[random.nextInt(keys.length)]);
            } else if (kind <= 2) {
                int more = random.nextInt(STRETCHED) + 1;
                for (int k = 0; k < more; k++) {
                    if (kind == 1 && keys.length < longest) {
                        keys = longer(keys, since);
                        yaws = longer(yaws, since);
                    } else if (kind == 2 && keys.length > since + 1) {
                        keys = shorter(keys, since);
                        yaws = shorter(yaws, since);
                    }
                }
            } else {
                for (int k = since; k < until; k++) {
                    yaws[k] += turn;
                }
            }
        }
        double[] aim = best.aim.clone();
        for (int i = 0; i < aim.length; i++) {
            aim[i] += random.nextInt(4) == 0 ? BLOCKED * random.nextGaussian() : 0.0;
        }
        int holds = random.nextInt(4) == 0 ? Math.max(0, best.holds + random.nextInt(3) - 1) : best.holds;
        double held = random.nextInt(4) == 0 ? best.held + 3.0 * wide * random.nextGaussian() : best.held;
        double lead = random.nextInt(4) == 0 ? Math.max(0.0, best.lead + random.nextGaussian()) : best.lead;
        return new Try(keys, yaws, holds, held, aim, lead);
    }

    private double misses(Try next) {
        FastPlayer p = start.player.copy();
        StepLand.Node pad = over.get(over.size() - 1).node;
        played = 0;
        landed = 0;
        for (int i = 0; i < next.keys.length + LATER; i++) {
            int last = Math.min(i, next.keys.length - 1);
            plays(p, next.keys[last], next.yaws[last]);
            if (p.motionY > 0.0 && p.onGround && board.ground.under(p, worlds.at(start.tick + played - 1)) == pad) {
                landed = played;
                return bounces(next, p);
            }
        }
        return ASTRAY + gap(slime, p) + Math.abs(p.posY - pad.height);
    }

    private double bounces(Try next, FastPlayer p) {
        double miss = ASTRAY - INSET;
        double blocked = 0.0;
        for (int tick = 0; tick < LONGEST && (tick == 0 || !p.onGround) && p.posY > over.get(over.size() - 1).node.height - FALLEN; tick++) {
            double x = p.posX + next.lead * p.motionX;
            double z = p.posZ + next.lead * p.motionZ;
            double heading = tick < next.holds ? next.held : Math.toDegrees(Math.atan2(x - next.aim[0], next.aim[1] - z));
            plays(p, ASLANT, (float) heading + ASIDE);
            if (goal.reached(p, worlds.at(start.tick + played - 1)) && (to.hangs() || board.ground.under(p, worlds.at(start.tick + played - 1)) == to)) {
                return 0.0;
            }
            if (p.motionY < 0.0 || to.hangs()) {
                blocked = p.collidedHorizontally ? BLOCKED : blocked;
                miss = Math.min(miss, INSET + blocked + gap(box, p) + SUNK * Math.max(0.0, to.height - p.posY));
            }
        }
        return miss;
    }

    private void plays(FastPlayer p, int held, float yaw) {
        keys[played] = held;
        yaws[played] = yaw;
        worlds.tick(movement, p, start.tick + played, held, yaw);
        played++;
    }

    private List<StepArrival> arrivals(Try best) {
        misses(best);
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepArrival pad = part(start, over.get(over.size() - 1).node, 0, landed);
        out.add(pad);
        out.add(part(pad, to, landed, played));
        return out;
    }

    private StepArrival part(StepArrival at, StepLand.Node node, int since, int until) {
        int[] keys = Arrays.copyOfRange(this.keys, since, until);
        float[] yaws = Arrays.copyOfRange(this.yaws, since, until);
        return new StepArrival(at, node, worlds.plays(at, keys, yaws), keys, yaws);
    }

    private static int[] longer(int[] all, int at) {
        int[] out = Arrays.copyOf(all, all.length + 1);
        System.arraycopy(all, at, out, at + 1, all.length - at);
        return out;
    }

    private static float[] longer(float[] all, int at) {
        float[] out = Arrays.copyOf(all, all.length + 1);
        System.arraycopy(all, at, out, at + 1, all.length - at);
        return out;
    }

    private static int[] shorter(int[] all, int at) {
        int[] out = Arrays.copyOf(all, all.length - 1);
        System.arraycopy(all, at + 1, out, at, out.length - at);
        return out;
    }

    private static float[] shorter(float[] all, int at) {
        float[] out = Arrays.copyOf(all, all.length - 1);
        System.arraycopy(all, at + 1, out, at, out.length - at);
        return out;
    }

    private static double[] room(FastWorld world, StepLand.Node rung) {
        double[] cell = HopRects.hull(rung.rects);
        double[] free = {cell[1], cell[0], cell[3], cell[2]};
        for (double x = cell[0] + INSET; x < cell[1]; x += INSET) {
            for (double z = cell[2] + INSET; z < cell[3]; z += INSET) {
                if (StepPark.free(world, x, rung.height, z)) {
                    free = new double[]{Math.min(free[0], x - INSET), Math.max(free[1], x + INSET), Math.min(free[2], z - INSET), Math.max(free[3], z + INSET)};
                }
            }
        }
        return free[0] < free[1] ? free : cell;
    }

    private static double[] shrunk(double[] pad) {
        return new double[]{pad[0] + INSET, pad[1] - INSET, pad[2] + INSET, pad[3] - INSET};
    }

    private static double gap(double[] rect, FastPlayer p) {
        return HopRects.gap(rect, new double[]{p.posX, p.posX, p.posZ, p.posZ});
    }
}
