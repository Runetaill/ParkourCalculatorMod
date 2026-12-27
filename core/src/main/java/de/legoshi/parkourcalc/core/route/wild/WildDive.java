package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

public final class WildDive {

    private static final int SPAN = 12;
    private static final int KNOTS = 10;
    private static final int LONGEST = SPAN * (KNOTS - 1);
    private static final int CHANGES = 300;
    private static final int STANDS = 10;
    private static final double DEEP = 16.0;
    private static final double FAR = 100.0;
    private static final double RUN_TURN = 50.0;
    private static final double AIR_TURN = 25.0;
    private static final double FIRST_STEP = 20.0;
    private static final double MOST_STEP = 30.0;
    private static final double LEAST_STEP = 0.05;
    private static final double GROWS = 1.3;
    private static final double SHRINKS = 0.93;
    private static final int RUN = FastMovement.W | FastMovement.SPRINT;
    private static final int[] HELD = {RUN, RUN | FastMovement.A, RUN | FastMovement.D};
    private static final double[] ASIDE = {0.0, 45.0, -45.0};

    private static final class Plan {
        private int leaves;
        private int before;
        private int after;
        private boolean hops;
        private final double[] turns = new double[KNOTS + 1];

        private void takes(Plan other) {
            leaves = other.leaves;
            before = other.before;
            after = other.after;
            hops = other.hops;
            System.arraycopy(other.turns, 0, turns, 0, turns.length);
        }

        private float yaw(int tick) {
            if (tick < leaves) {
                return (float) turns[0];
            }
            double at = (tick - leaves) / (double) SPAN;
            int knot = Math.min(KNOTS - 2, (int) at);
            double share = Math.min(1.0, at - knot);
            return (float) (turns[1 + knot] * (1.0 - share) + turns[2 + knot] * share);
        }

        private int keys(int tick, boolean onGround) {
            return tick < leaves ? before : after | (tick == leaves || hops && onGround ? FastMovement.JUMP : 0);
        }
    }

    private final FastWorld[] worlds;
    private final FastPlayer from;
    private final GoalReach goal;
    private final AABB region;
    private final IntSupplier most;
    private final AtomicLong seeds = new AtomicLong();

    public WildDive(FastWorld[] worlds, FastPlayer from, RouteGoal goal, IntSupplier most) {
        this.worlds = worlds;
        this.from = from.copy();
        this.goal = GoalReach.of(goal);
        this.region = GoalArea.closed(goal.region(), from);
        this.most = most;
    }

    public void run(BooleanSupplier over, RouteEngine.Found found) {
        new Diver().run(over, found);
    }

    private final class Diver {
        private final SplittableRandom random = new SplittableRandom(seeds.incrementAndGet());
        private final Movement189 movement = Movement189.on(ModelReplay.at(worlds, 0));
        private final FastPlayer p = new FastPlayer();
        private final Plan plan = new Plan();
        private final Plan next = new Plan();
        private final int[] keys = new int[LONGEST];
        private final float[] yaws = new float[LONGEST];
        private int size;

        private void run(BooleanSupplier over, RouteEngine.Found found) {
            while (!over.getAsBoolean()) {
                begins();
                double least = misses(plan);
                double step = FIRST_STEP;
                for (int i = 0; i < CHANGES && least > 0.0 && !over.getAsBoolean(); i++) {
                    changes(step);
                    double now = misses(next);
                    step = now < least ? Math.min(MOST_STEP, step * GROWS) : now > least ? Math.max(LEAST_STEP, step * SHRINKS) : step;
                    if (now <= least) {
                        least = now;
                        plan.takes(next);
                    }
                }
                if (least == 0.0) {
                    misses(plan);
                    found.take(Arrays.copyOf(keys, size), Arrays.copyOf(yaws, size));
                }
            }
        }

        private void begins() {
            double aim = WildWay.toward(from, (region.min.x + region.max.x) / 2.0, (region.min.z + region.max.z) / 2.0);
            int air = random.nextInt(HELD.length);
            plan.leaves = random.nextInt(SPAN);
            plan.before = HELD[random.nextInt(HELD.length)];
            plan.after = HELD[air];
            plan.hops = random.nextInt(3) == 0;
            plan.turns[0] = aim + spread() * RUN_TURN;
            for (int i = 1; i < plan.turns.length; i++) {
                plan.turns[i] = aim + ASIDE[air] + spread() * AIR_TURN;
            }
        }

        private void changes(double step) {
            next.takes(plan);
            if (random.nextInt(6) == 0) {
                next.leaves = Math.max(0, plan.leaves + random.nextInt(3) - 1);
            }
            for (int i = 0; i < next.turns.length; i++) {
                next.turns[i] += random.nextBoolean() ? spread() * step : 0.0;
            }
        }

        private double spread() {
            return Math.sqrt(-2.0 * Math.log(1.0 - random.nextDouble())) * Math.cos(2.0 * Math.PI * random.nextDouble());
        }

        private double misses(Plan plan) {
            p.copyFrom(from);
            double floor = Math.min(from.posY, region.min.y) - DEEP;
            double least = Double.POSITIVE_INFINITY;
            int stands = 0;
            int ticks = Math.min(LONGEST, most.getAsInt() - 1);
            for (int i = 0; i < ticks && p.posY > floor && stands < STANDS; i++) {
                double y = p.posY;
                keys[i] = plan.keys(i, p.onGround);
                yaws[i] = plan.yaw(i);
                movement.world(ModelReplay.at(worlds, i));
                p.yaw = yaws[i];
                movement.tick(p, keys[i]);
                if (goal.reached(p)) {
                    size = i + 1;
                    return 0.0;
                }
                double aside = Math.hypot(outside(region.min.x, region.max.x, p.posX), outside(region.min.z, region.max.z, p.posZ));
                least = Math.min(least, y >= region.min.y && p.posY <= region.max.y ? aside : FAR + aside + outside(region.min.y, region.max.y, p.posY));
                stands += i > plan.leaves && p.onGround && p.posY == y ? 1 : 0;
            }
            return Math.nextUp(least);
        }

        private double outside(double low, double high, double at) {
            return Math.max(0.0, Math.max(low - at, at - high));
        }
    }
}
