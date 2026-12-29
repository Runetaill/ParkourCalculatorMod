package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

final class StepCrawl {

    private static final int WALK = StepRuns.RUN;
    private static final float ASIDE = 45.0F;
    private static final double CREEPS = 0.25 * MovementRules.SPRINT_AIR_PUSH;
    private static final double SINKS = MovementRules.GRAVITY * MovementRules.FALL_DRAG * 0.05;
    private static final double INSIDE = 0.02;
    private static final double SHORT = 0.05;
    private static final double STILL = 1.0e-4;
    private static final int STUCK = 5;
    private static final int RUNS = 8;
    private static final int IDLES = 5;
    private static final int FLIES = 60;
    private static final int LONGEST = 900;
    private static final int MOST = 4;
    private static final int HEADINGS = 16;
    private static final double ASIDE_AIM = 2.0;
    private static final double BESIDE = 1.0;
    private static final double OVER = 2.0;
    private static final int LATE_TURN = 20;
    private static final double SPREAD = 45.0;

    static final int[] COUNTS = new int[4];
    static final double[] BEST = {-99.0};
    private final StepBoard board;
    private final StepArrival from;
    private final StepMap.Step step;
    private final HopGoal goal;
    private final Movement189 movement;
    private final StepWorlds worlds;
    private final double[] region;
    private final Random luck;
    private final int[] keys = new int[RUNS + FLIES + LONGEST];
    private final float[] yaws = new float[RUNS + FLIES + LONGEST];

    StepCrawl(StepBoard board, StepArrival from, StepMap.Step step, HopGoal goal, long seed) {
        this.board = board;
        this.from = from;
        this.step = step;
        this.goal = goal;
        this.worlds = board.worlds(from);
        this.movement = Movement189.on(worlds.at(from.tick));
        this.region = step.to.region;
        this.luck = new Random(seed);
    }

    void lands(StepClock clock, List<StepArrival> landings) {
        FastPlayer p = new FastPlayer();
        while (!clock.over() && !board.task.over() && landings.size() < MOST) {
            p.copyFrom(from.player);
            int ticks = flies(p);
            if (ticks > 0) {
                landings.add(new StepArrival(from, step.to, p.copy(), Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks)));
            }
        }
    }

    static boolean asks(StepArrival from, StepLand.Node to, StepWorlds worlds) {
        return (to.stands() || to.hangs()) && (StepWebs.near(from, worlds) || webbed(to.region, to.height, worlds.at(from.tick)));
    }

    private static boolean webbed(double[] region, double height, FastWorld world) {
        for (int x = (int) Math.floor(region[0] - BESIDE); x <= region[1] + BESIDE; x++) {
            for (int z = (int) Math.floor(region[2] - BESIDE); z <= region[3] + BESIDE; z++) {
                for (int y = (int) Math.floor(height); y <= height + OVER; y++) {
                    if (world.at(x, y, z).has(BlockKind.WEB)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    static List<StepArrival> leaves(StepBoard board, StepArrival from) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepWorlds worlds = board.worlds(from);
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        FastPlayer p = new FastPlayer();
        for (int i = 0; i < HEADINGS; i++) {
            float yaw = i * 360.0F / HEADINGS;
            p.copyFrom(from.player);
            int ticks = 0;
            while (p.inWeb && p.onGround && ticks < LONGEST) {
                worlds.tick(movement, p, from.tick + ticks++, WALK, yaw);
            }
            StepLand.Node node = p.inWeb || !p.onGround ? null : board.ground.under(p, worlds.at(from.tick + ticks - 1));
            if (node != null) {
                int[] keys = new int[ticks];
                float[] yaws = new float[ticks];
                Arrays.fill(keys, WALK);
                Arrays.fill(yaws, yaw);
                out.add(new StepArrival(from, node, p.copy(), keys, yaws));
            }
        }
        return out;
    }

    private int flies(FastPlayer p) {
        double x = within(region[0], region[1], luck.nextDouble());
        double z = within(region[2], region[3], luck.nextDouble());
        double around = luck.nextBoolean() ? 0.0 : ASIDE_AIM;
        double overX = x + around * (2.0 * luck.nextDouble() - 1.0);
        double overZ = z + around * (2.0 * luck.nextDouble() - 1.0);
        int run = luck.nextInt(RUNS + 1);
        int idle = luck.nextInt(3) > 0 ? 0 : luck.nextInt(IDLES + 1);
        float off = (float) (SPREAD * (2.0 * luck.nextDouble() - 1.0));
        boolean jumps = luck.nextInt(4) > 0;
        int turn = run + (luck.nextBoolean() ? 0 : luck.nextInt(LATE_TURN));
        int tick = 0;
        while (!p.inWeb && tick < run + FLIES) {
            boolean leaps = jumps && tick == run && p.onGround;
            boolean ground = p.onGround;
            float yaw = toward(p, overX, overZ) + (tick <= turn ? off : 0.0F);
            int pressed = tick <= run ? leaps ? WALK | FastMovement.JUMP : WALK : tick <= run + idle ? 0 : WALK | FastMovement.A;
            tick = plays(p, tick, pressed, pressed == (WALK | FastMovement.A) ? yaw + ASIDE : yaw);
            if (reached(p, tick)) {
                return tick;
            }
            if (ground && !jumps && tick > run && p.onGround || p.onGround && tick > run + 1 || p.posY < step.to.height - 1.0) {
                return 0;
            }
        }
        double way = Math.hypot(near(p.posX, region[0], region[1]) - p.posX, near(p.posZ, region[2], region[3]) - p.posZ);
        COUNTS[0]++; if (p.inWeb) { COUNTS[1]++; BEST[0] = Math.max(BEST[0], p.posY - way / CREEPS * SINKS - step.to.height); if (p.posY - way / CREEPS * SINKS >= step.to.height - SHORT) COUNTS[2]++; }
        return p.inWeb && p.posY - way / CREEPS * SINKS >= step.to.height - SHORT ? creeps(p, tick, x, z) : 0;
    }

    private boolean reached(FastPlayer p, int tick) {
        return (step.to.stands() || !p.inWeb) && goal.reached(p, worlds.at(from.tick + tick - 1));
    }

    private int creeps(FastPlayer p, int since, double x, double z) {
        int still = 0;
        double[] was = {p.posX, p.posY, p.posZ};
        for (int tick = since; tick < keys.length && still < STUCK && p.posY >= step.to.height - SHORT; ) {
            double wasX = p.posX;
            double wasZ = p.posZ;
            tick = plays(p, tick, WALK | FastMovement.A, toward(p, x, z) + ASIDE);
            if (reached(p, tick)) {
                return tick;
            }
            still = Math.abs(p.posX - wasX) + Math.abs(p.posZ - wasZ) < STILL ? still + 1 : 0;
            if (System.getProperty("creep") != null && (still >= STUCK || p.posY < step.to.height - SHORT)) System.out.printf("CREEP from %.3f %.3f %.3f ticks %d end %.3f %.3f %.3f web %b still %d aim %.2f %.2f%n", was[0], was[1], was[2], tick - since, p.posX, p.posY, p.posZ, p.inWeb, still, x, z);
        }
        return 0;
    }

    private int plays(FastPlayer p, int tick, int pressed, float yaw) {
        keys[tick] = pressed;
        yaws[tick] = yaw;
        worlds.tick(movement, p, from.tick + tick, pressed, yaw);
        return tick + 1;
    }

    private static float toward(FastPlayer p, double x, double z) {
        return (float) Math.toDegrees(Math.atan2(p.posX - x, z - p.posZ));
    }

    private static double near(double at, double low, double high) {
        double wide = Math.min(INSIDE, (high - low) / 2.0);
        return Math.max(low + wide, Math.min(high - wide, at));
    }

    private static double within(double low, double high, double share) {
        return low + share * (high - low);
    }
}
