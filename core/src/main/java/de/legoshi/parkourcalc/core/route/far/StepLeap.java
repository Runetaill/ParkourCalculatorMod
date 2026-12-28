package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepLeap {

    private static final int KNOTS = 6;
    static final int MOST = 140;
    private static final int FLIGHT = KNOTS - 3;
    private static final int FORWARD = FastMovement.W | FastMovement.SPRINT;
    private static final int LEFT = FORWARD | FastMovement.A;
    private static final int RIGHT = FORWARD | FastMovement.D;
    private static final int[] RUNS = {FORWARD, FORWARD, FORWARD, LEFT, RIGHT, FastMovement.W, 0, FastMovement.S};
    private static final int[] FLIES = {FORWARD, FORWARD, FORWARD, FORWARD, LEFT, LEFT, RIGHT, RIGHT, RIGHT, FastMovement.W, 0, FastMovement.S};
    private static final int CORRECTS = 3;
    private static final double SPREAD = 20.0;
    private static final double BENDS = 15.0;
    private static final double CURVE = 40.0;
    private static final double CURVES = 0.4;
    private static final double EDGES = 0.4;
    private static final double CLIMBS = 0.5;
    private static final double FARTHEST = 3.0;
    private static final double MOST_TURN = 60.0;
    private static final double DEG = 180.0 / Math.PI;
    private static final double INSIDE = 0.1;
    private static final int WALKS = 60;

    private static final class Plan {
        private final double[] turns = new double[KNOTS];
        private int leaves;
        private int runs;
        private int jumps;
        private int flies;
        private boolean leaps;
        private boolean edge;
        private double ahead;
        private int span;

        private void copies(Plan other) {
            System.arraycopy(other.turns, 0, turns, 0, KNOTS);
            leaves = other.leaves;
            runs = other.runs;
            jumps = other.jumps;
            flies = other.flies;
            leaps = other.leaps;
            edge = other.edge;
            ahead = other.ahead;
            span = other.span;
        }
    }

    interface Landing {
        boolean takes(FastPlayer p, int ticks);
    }

    private StepArrival from;
    private StepLand.Node edge;
    private StepLand.Node to;
    private double[] pad;
    private Landing landing;
    private int longest;
    private StepWorlds worlds;
    private final SplittableRandom random;
    private Movement189 movement;
    private final FastPlayer p = new FastPlayer();
    private final FastPlayer ready = new FastPlayer();
    private final Plan plan = new Plan();
    private final Plan best = new Plan();
    private final double[] slopeX = new double[KNOTS];
    private final double[] slopeZ = new double[KNOTS];
    private final double[] speedX = new double[KNOTS];
    private final double[] speedZ = new double[KNOTS];
    private final double[] missX = new double[KNOTS];
    private final double[] missZ = new double[KNOTS];
    private double offX;
    private double offZ;
    private double miss;
    final int[] keys = new int[MOST];
    final float[] yaws = new float[MOST];
    private int walked;
    long played;

    StepLeap(long seed) {
        this.random = new SplittableRandom(seed);
    }

    boolean lands(StepWorlds worlds, StepArrival from, StepLand.Node edge, StepLand.Node to, double[] pad, int longest, long ticks, BooleanSupplier stop, Landing landing) {
        this.worlds = worlds;
        this.movement = Movement189.on(worlds.at(from.tick));
        this.from = from;
        this.edge = edge;
        this.to = to;
        this.pad = pad;
        this.landing = landing;
        this.longest = longest;
        long until = played + ticks;
        double bestMiss = Double.MAX_VALUE;
        double last = Double.MAX_VALUE;
        int corrects = 0;
        while (played < until && !stop.getAsBoolean()) {
            if (corrects == 0) {
                last = Double.MAX_VALUE;
                if (bestMiss < Double.MAX_VALUE && random.nextDouble() < CLIMBS) {
                    changes(bestMiss);
                } else {
                    if (!walks()) {
                        continue;
                    }
                    aims();
                }
            }
            if (flies()) {
                return true;
            }
            plan.edge = false;
            corrects++;
            if (miss < bestMiss) {
                bestMiss = miss;
                best.copies(plan);
            }
            if (corrects > CORRECTS || miss > FARTHEST || miss == 0.0 || miss > last * 0.8 || !corrects(0.001 + 0.15 * random.nextDouble())) {
                corrects = 0;
            }
            last = miss;
        }
        return false;
    }

    private boolean walks() {
        ready.copyFrom(from.player);
        walked = 0;
        if (edge == from.node || hanging() || inside(edge, ready.posX, ready.posZ) && random.nextInt(3) > 0) {
            return true;
        }
        double x = edge.region[0] + (edge.region[1] - edge.region[0]) * random.nextDouble();
        double z = edge.region[2] + (edge.region[3] - edge.region[2]) * random.nextDouble();
        for (int i = 0; i < WALKS && walked < MOST / 2; i++) {
            if (Math.abs(ready.posX + ready.motionX - x) < 0.3 && Math.abs(ready.posZ + ready.motionZ - z) < 0.3) {
                return true;
            }
            plays(ready, from.tick, FORWARD, toward(ready, x, z));
            if (ready.posY < edge.height - 1.0) {
                return false;
            }
        }
        return false;
    }

    private void plays(FastPlayer player, int tick, int key, float yaw) {
        keys[walked] = key;
        yaws[walked] = yaw;
        worlds.tick(movement, player, tick + walked, key, yaw);
        walked++;
        played++;
    }

    private static float toward(FastPlayer p, double x, double z) {
        return (float) (Math.atan2(p.posX - x, z - p.posZ) * DEG);
    }

    private double spread() {
        return Math.sqrt(-2.0 * Math.log(1.0 - random.nextDouble())) * Math.cos(2.0 * Math.PI * random.nextDouble());
    }

    private static double aside(int keys) {
        return keys == LEFT ? 45.0 : keys == RIGHT ? -45.0 : keys == FastMovement.S ? 180.0 : 0.0;
    }

    private void aims() {
        boolean springs = ready.onGround && ready.motionY > 0.1;
        double x = pad[0] + (pad[1] - pad[0]) * (INSIDE + (1.0 - 2.0 * INSIDE) * random.nextDouble());
        double z = pad[2] + (pad[3] - pad[2]) * (INSIDE + (1.0 - 2.0 * INSIDE) * random.nextDouble());
        double aim = toward(ready, x, z);
        plan.edge = !springs && random.nextDouble() < EDGES;
        plan.ahead = 0.5 + 1.5 * random.nextDouble();
        plan.leaves = springs ? random.nextInt(4) > 0 ? 0 : random.nextInt(3) : random.nextInt(3) > 0 ? random.nextInt(4) : random.nextInt(13);
        plan.leaps = springs ? random.nextInt(8) == 0 : random.nextInt(6) > 0;
        plan.runs = RUNS[random.nextInt(RUNS.length)];
        plan.flies = FLIES[random.nextInt(FLIES.length)];
        plan.jumps = random.nextInt(8) > 0 ? FORWARD : plan.flies;
        plan.span = flight(to.height - ready.posY, springs ? ready.motionY : StepLand.JUMP) / FLIGHT + 1;
        double curve = random.nextDouble() < CURVES ? CURVE * spread() : 0.0;
        for (int i = 0; i < KNOTS; i++) {
            plan.turns[i] = aim + aside(i == 0 ? plan.runs : i == 1 ? plan.jumps : plan.flies) + spread() * (i == 0 ? SPREAD : BENDS) + curve * (i - (KNOTS + 1) / 2.0);
        }
        plan.turns[0] += random.nextInt(6) > 0 ? 0.0 : 180.0;
        if (hanging()) {
            plan.edge = false;
            plan.leaps = false;
            plan.leaves = random.nextBoolean() ? 1 + random.nextInt(10) : 0;
            plan.runs = random.nextInt(4) > 0 ? FastMovement.W | FastMovement.SNEAK : FastMovement.SNEAK;
            if (random.nextInt(3) > 0) {
                double turn = 90.0 * random.nextInt(4);
                for (int i = 0; i < KNOTS; i++) {
                    plan.turns[i] = turn + 5.0 * spread();
                }
                plan.flies = FORWARD;
            }
        }
    }

    private void changes(double off) {
        plan.copies(best);
        double step = Math.min(40.0, 3.0 + 12.0 * off) * random.nextDouble() * 1.5;
        for (int i = 0; i < KNOTS; i++) {
            plan.turns[i] += random.nextBoolean() ? step * spread() : 0.0;
        }
        switch (random.nextInt(8)) {
            case 0:
                plan.leaves = Math.max(0, plan.leaves - 1);
                break;
            case 1:
                plan.leaves++;
                break;
            case 2:
                plan.runs = RUNS[random.nextInt(RUNS.length)];
                break;
            case 3:
                plan.flies = FLIES[random.nextInt(FLIES.length)];
                break;
            default:
        }
    }

    private static int flight(double rise, double speed) {
        double y = 0.0;
        double vy = speed;
        int ticks = 0;
        while (ticks < 80 && (vy > 0.0 || y + vy >= rise)) {
            y += vy;
            vy = StepFlight.falling(vy);
            ticks++;
        }
        return ticks + 2;
    }

    private boolean flies() {
        p.copyFrom(ready);
        Arrays.fill(slopeX, 0.0);
        Arrays.fill(slopeZ, 0.0);
        Arrays.fill(speedX, 0.0);
        Arrays.fill(speedZ, 0.0);
        miss = Double.MAX_VALUE;
        double height = to.height;
        double low = Math.min(p.posY, height) - 3.0;
        boolean waits = plan.edge;
        boolean hangs = to.hangs();
        for (int n = 0; walked + n < longest; n++) {
            if (waits && (n >= 14 || p.onGround && leaves())) {
                plan.leaves = n;
                waits = false;
            }
            plan.leaves = waits ? n + 1 : plan.leaves;
            int knot = n < plan.leaves ? 0 : 1;
            double share = 0.0;
            if (n > plan.leaves) {
                double at = (n - plan.leaves - 1) / (double) plan.span;
                int k = Math.min(FLIGHT - 1, (int) at);
                share = Math.min(1.0, at - k);
                knot = 2 + k;
            }
            float yaw = (float) (share == 0.0 ? plan.turns[knot] : plan.turns[knot] * (1.0 - share) + plan.turns[knot + 1] * share);
            int key = n < plan.leaves ? plan.runs : n == plan.leaves && plan.leaps ? plan.jumps | FastMovement.JUMP : plan.flies;
            double x = p.posX;
            double y = p.posY;
            double z = p.posZ;
            double vx = p.motionX;
            double vz = p.motionZ;
            boolean ground = p.onGround;
            keys[walked + n] = key;
            yaws[walked + n] = yaw;
            worlds.tick(movement, p, from.tick + walked + n, key, yaw);
            played++;
            if (p.posY < low || p.inWeb || p.inWater) {
                return false;
            }
            if (hangs ? y >= height && y < height + 1.0 : !ground && y >= height && p.posY <= height + 1.0e-9) {
                misses(x, z);
            }
            if (p.onGround ? !waits && (!ground || n > plan.leaves) : (p.medium & Movement189.MEDIUM_LADDER) != 0 && (hangs || !hanging() || n > 0)) {
                if (landing.takes(p, walked + n + 1)) {
                    return true;
                }
                if (p.onGround) {
                    return false;
                }
            }
            slopes(knot, share, key, x, z, vx, vz);
        }
        return false;
    }

    private boolean leaves() {
        return !inside(edge, p.posX + plan.ahead * p.motionX, p.posZ + plan.ahead * p.motionZ);
    }

    private static boolean inside(StepLand.Node node, double x, double z) {
        return x >= node.region[0] && x <= node.region[1] && z >= node.region[2] && z <= node.region[3];
    }

    private boolean hanging() {
        return !from.player.onGround && (from.player.medium & Movement189.MEDIUM_LADDER) != 0;
    }

    private void misses(double x, double z) {
        double dx = x < pad[0] ? pad[0] - x : x > pad[1] ? pad[1] - x : 0.0;
        double dz = z < pad[2] ? pad[2] - z : z > pad[3] ? pad[3] - z : 0.0;
        double off = Far.of(dx, dz);
        if (off < miss) {
            miss = off;
            offX = dx;
            offZ = dz;
            System.arraycopy(slopeX, 0, missX, 0, KNOTS);
            System.arraycopy(slopeZ, 0, missZ, 0, KNOTS);
        }
    }

    private void slopes(int knot, double share, int key, double x, double z, double vx, double vz) {
        double dx = p.posX - x;
        double dz = p.posZ - z;
        boolean freeX = p.motionX != 0.0 && Math.abs(dx) > 1.0e-7;
        boolean freeZ = p.motionZ != 0.0 && Math.abs(dz) > 1.0e-7;
        double cut = movement.rules().speedCut;
        double keptX = Math.abs(vx) < cut ? 0.0 : vx;
        double keptZ = Math.abs(vz) < cut ? 0.0 : vz;
        double pushX = freeX ? dx - keptX : 0.0;
        double pushZ = freeZ ? dz - keptZ : 0.0;
        if (freeX != freeZ) {
            double turn = p.yaw / DEG;
            double sin = Math.sin(turn);
            double cos = Math.cos(turn);
            int forward = ((key & FastMovement.W) != 0 ? 1 : 0) - ((key & FastMovement.S) != 0 ? 1 : 0);
            int strafe = ((key & FastMovement.A) != 0 ? 1 : 0) - ((key & FastMovement.D) != 0 ? 1 : 0);
            double headX = strafe * cos - forward * sin;
            double headZ = forward * cos + strafe * sin;
            if (freeX) {
                pushZ = Math.abs(headX) < 0.1 ? 0.0 : pushX * headZ / headX;
            } else {
                pushX = Math.abs(headZ) < 0.1 ? 0.0 : pushZ * headX / headZ;
            }
        }
        slopes(slopeX, speedX, knot, share, freeX, keptX != 0.0, -pushZ / DEG, freeX ? p.motionX / dx : 0.0);
        slopes(slopeZ, speedZ, knot, share, freeZ, keptZ != 0.0, pushX / DEG, freeZ ? p.motionZ / dz : 0.0);
    }

    private static void slopes(double[] place, double[] speed, int knot, double share, boolean free, boolean keeps, double push, double drag) {
        if (!free) {
            Arrays.fill(place, 0.0);
            Arrays.fill(speed, 0.0);
            return;
        }
        for (int k = 0; k <= Math.min(KNOTS - 1, knot + 1); k++) {
            double part = k == knot ? 1.0 - share : k == knot + 1 ? share : 0.0;
            speed[k] = (keeps ? speed[k] : 0.0) + push * part;
            place[k] += speed[k];
            speed[k] *= drag;
        }
    }

    private boolean corrects(double margin) {
        double a = 1.0e-6;
        double b = 0.0;
        double d = 1.0e-6;
        for (int k = 0; k < KNOTS; k++) {
            a += missX[k] * missX[k];
            b += missX[k] * missZ[k];
            d += missZ[k] * missZ[k];
        }
        double wantX = offX + Math.signum(offX) * margin;
        double wantZ = offZ + Math.signum(offZ) * margin;
        double det = a * d - b * b;
        double byX = offX == 0.0 ? 0.0 : offZ == 0.0 ? wantX / a : (d * wantX - b * wantZ) / det;
        double byZ = offZ == 0.0 ? 0.0 : offX == 0.0 ? wantZ / d : (a * wantZ - b * wantX) / det;
        if (!(Math.abs(byX) < 1.0e6 && Math.abs(byZ) < 1.0e6)) {
            return false;
        }
        for (int k = 0; k < KNOTS; k++) {
            plan.turns[k] += Math.max(-MOST_TURN, Math.min(MOST_TURN, missX[k] * byX + missZ[k] * byZ));
        }
        return true;
    }
}
