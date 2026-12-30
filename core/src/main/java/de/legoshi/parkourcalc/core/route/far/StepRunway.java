package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepRunway {

    private static final double FAR = 9.0;
    private static final double WIDE = Math.toRadians(60.0);
    private static final double ASIDE = Math.toRadians(40.0);
    private static final double NEAREST = 2.0;
    private static final double FARTHEST = 8.0;
    private static final double OFF = 1.0;
    private static final double SLOWER = 2.0;
    private static final int LANDINGS = 8;
    private static final int MOST_LANDINGS = 6000;
    private static final int WALKS = 3;
    private static final int MOST_RUN = 14;
    private static final int MOST_HOPS = 2;
    private static final int LONGEST = 60;
    private static final int SPRINTS = 100;

    static final class Way {
        final StepArrival from;
        final int[] keys;
        final float[] yaws;
        private final double off;

        private Way(StepArrival from, int[] keys, float[] yaws, double off) {
            this.from = from;
            this.keys = keys;
            this.yaws = yaws;
            this.off = off;
        }

        private Way then(int[] nextKeys, float[] nextYaws) {
            int[] allKeys = Arrays.copyOf(keys, keys.length + nextKeys.length);
            float[] allYaws = Arrays.copyOf(yaws, yaws.length + nextYaws.length);
            System.arraycopy(nextKeys, 0, allKeys, keys.length, nextKeys.length);
            System.arraycopy(nextYaws, 0, allYaws, yaws.length, nextYaws.length);
            return new Way(from, allKeys, allYaws, off);
        }
    }

    private final StepLand.Node to;
    private final FastWorld world;
    private final Movement189 movement;
    private final HopGoal goal;
    private final HopLine line;
    private final double height;
    private final SplittableRandom luck;
    private final List<Map.Entry<StepLand.Node, double[]>> floor;
    private final List<StepArrival> starts = new ArrayList<StepArrival>();
    private final Deque<Way> ways = new ArrayDeque<Way>();
    private FastPlayer fastest;
    private int landings;

    private StepRunway(StepBoard board, StepArrival from, StepLand.Node to, HopGoal goal, HopLine line, SplittableRandom luck) {
        this.to = to;
        this.world = board.worlds(from).at(from.tick);
        this.movement = Movement189.on(world);
        this.goal = goal;
        this.line = line;
        this.height = from.player.posY;
        this.luck = luck;
        this.floor = StepStroll.floor(from.node, Collections.singleton(to), FAR);
        for (Map.Entry<StepLand.Node, double[]> spot : StepStroll.apart(floor)) {
            new StepStroll(board, from, spot.getKey(), spot.getValue(), luck.nextLong()).lands(starts, starts.size() + 1);
        }
        for (int i = 0; i < SPRINTS && !starts.isEmpty(); i++) {
            runs(starts.get(luck.nextInt(starts.size())), floor.get(luck.nextInt(floor.size())).getValue(), null, luck.nextInt(MOST_RUN + 1), MOST_HOPS);
        }
    }

    static StepRunway of(StepBoard board, StepArrival first, StepArrival from, StepLand.Node to, int[] keys, float[] yaws, SplittableRandom luck, BooleanSupplier over) {
        FastWorld world = board.worlds(from).at(from.tick);
        Movement189 movement = Movement189.on(world);
        FastPlayer p = from.player.copy();
        FastPlayer before = null;
        FastPlayer last = null;
        int at = 0;
        int next = 0;
        for (int t = 0; t < keys.length; t++) {
            if (p.onGround && (keys[t] & FastMovement.JUMP) != 0) {
                before = last;
                at = next;
                last = p.copy();
                next = t;
            }
            p.yaw = yaws[t];
            movement.tick(p, keys[t]);
        }
        if (before == null || before.posY != last.posY || before.posY != from.player.posY) {
            return null;
        }
        HopGoal goal = StepTrial.on(board.ground.goal(to), to);
        FastPlayer[] states = new StepMend(world).states(before, Arrays.copyOfRange(keys, at, keys.length), Arrays.copyOfRange(yaws, at, yaws.length), to, goal, false);
        HopLine line = HopLine.missing(new HopScenes(), world, states, goal, false, over);
        if (line == null || line.parts() != 2) {
            return null;
        }
        return new StepRunway(board, first, to, goal, line, luck);
    }

    boolean over() {
        return ways.isEmpty() && landings > MOST_LANDINGS || fastest == null;
    }

    Way next(BooleanSupplier over) {
        for (int i = 0; i < LANDINGS && fastest != null && ways.isEmpty() && !over.getAsBoolean(); i++) {
            landings++;
            double[] spot = floor.get(luck.nextInt(floor.size())).getValue();
            double heading = Math.atan2(spot[0] - to.x, to.z - spot[1]) + WIDE * (2.0 * luck.nextDouble() - 1.0);
            FastPlayer landing = lands(spot, heading);
            line.flies(landing, goal, new int[]{0, luck.nextInt(WALKS)}, over, (keys, yaws, end) -> {
                leads(landing, heading, keys, yaws);
                return true;
            });
        }
        return ways.poll();
    }

    private FastPlayer lands(double[] spot, double heading) {
        FastPlayer p = fastest.copy();
        double speed = speed(p);
        p.jumpTicks = 0;
        movement.setPosition(p, spot[0], height, spot[1]);
        p.motionX = -Math.sin(heading) * speed;
        p.motionY = fastest.motionY;
        p.motionZ = Math.cos(heading) * speed;
        p.onGround = true;
        return p;
    }

    private void leads(FastPlayer landing, double heading, int[] keys, float[] yaws) {
        List<Way> found = new ArrayList<Way>();
        for (StepArrival start : starts) {
            double x = landing.posX - start.player.posX;
            double z = landing.posZ - start.player.posZ;
            double far = Math.hypot(x, z);
            if (far < NEAREST || far > FARTHEST || Math.abs(Math.IEEEremainder(Math.atan2(-x, z) - heading, 2.0 * Math.PI)) > ASIDE) {
                continue;
            }
            Way best = null;
            for (int hops = 1; hops <= MOST_HOPS; hops++) {
                for (int run = 0; run <= MOST_RUN; run++) {
                    Way way = runs(start, new double[]{landing.posX, landing.posZ}, landing, run, hops);
                    if (way != null && (best == null || way.off < best.off)) {
                        best = way;
                    }
                }
            }
            if (best != null && best.off < OFF) {
                found.add(best.then(keys, yaws));
            }
        }
        found.sort(Comparator.comparingDouble(way -> way.off));
        ways.addAll(found);
    }

    private static double speed(FastPlayer p) {
        return Math.hypot(p.motionX, p.motionZ);
    }

    private Way runs(StepArrival start, double[] spot, FastPlayer landing, int run, int hops) {
        FastPlayer p = start.player.copy();
        int[] keys = new int[LONGEST];
        float[] yaws = new float[LONGEST];
        int jumps = 0;
        for (int t = 0; t < LONGEST; t++) {
            if (p.onGround && jumps == hops) {
                fastest = fastest == null || speed(p) > speed(fastest) ? p : fastest;
                double off = landing == null ? 0.0 : Math.hypot(p.posX - landing.posX, p.posZ - landing.posZ) + SLOWER * Math.hypot(p.motionX - landing.motionX, p.motionZ - landing.motionZ);
                return new Way(start, Arrays.copyOf(keys, t), Arrays.copyOf(yaws, t), off);
            }
            if (p.posY < height - 0.1) {
                return null;
            }
            boolean leaps = p.onGround && t >= run;
            jumps += leaps ? 1 : 0;
            keys[t] = leaps ? StepRuns.RUN | FastMovement.JUMP : StepRuns.RUN;
            yaws[t] = (float) Math.toDegrees(Math.atan2(p.posX - spot[0], spot[1] - p.posZ));
            p.yaw = yaws[t];
            movement.tick(p, keys[t]);
        }
        return null;
    }
}
