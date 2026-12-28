package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

final class StepMend {

    private static final double INSIDE = 0.02;
    static final int LATEST = 8;
    private static final int[] LATER = {0, 1, 2, 3, 4, 6, LATEST, -1, -2};
    private static final int TRIES = 6;
    private static final int LONGEST = 90;

    private final HopScenes scenes = new HopScenes();
    private final FastWorld world;

    StepMend(FastWorld world) {
        this.world = world;
    }

    interface Joined {
        boolean take(int[] keys, float[] yaws, int[] cuts);
    }

    boolean lands(FastPlayer from, List<StepDarts.Held> legs, StepDarts.Near near, StepLand.Node to, HopGoal goal, BooleanSupplier over, Joined joined) {
        int[] cuts = new int[legs.size()];
        int ticks = 0;
        for (int i = 0; i < cuts.length; i++) {
            ticks += legs.get(i).at.keys.length;
            cuts[i] = ticks;
        }
        int[] keys = new int[ticks + near.keys.length];
        float[] yaws = new float[keys.length];
        int at = 0;
        for (StepDarts.Held leg : legs) {
            System.arraycopy(leg.at.keys, 0, keys, at, leg.at.keys.length);
            System.arraycopy(leg.at.yaws, 0, yaws, at, leg.at.yaws.length);
            at += leg.at.keys.length;
        }
        System.arraycopy(near.keys, 0, keys, at, near.keys.length);
        System.arraycopy(near.yaws, 0, yaws, at, near.yaws.length);
        return lands(from, keys, yaws, cuts, to, goal, over, joined);
    }

    boolean lands(FastPlayer from, int[] keys, float[] yaws, int[] cuts, StepLand.Node to, HopGoal goal, BooleanSupplier over, Joined joined) {
        HopLine line = keys.length > LONGEST ? null : HopLine.missing(scenes, world, states(from, keys, yaws, to, goal), goal, over);
        for (int i = 0; line != null && i < LATER.length && !over.getAsBoolean(); i++) {
            int all = line.ticks() + LATER[i];
            Object[] won = {null, null};
            int[] runs = all < line.least() ? null : line.lands(from.copy(), goal, all, 1 + TRIES * Math.max(0, line.parts() - 1), over, (pressed, turned, end) -> {
                won[0] = pressed;
                won[1] = turned;
                return true;
            });
            if (runs != null) {
                HopLine found = line;
                return joined.take((int[]) won[0], (float[]) won[1], Arrays.stream(cuts).map(cut -> found.shifted(cut, runs)).toArray());
            }
        }
        return false;
    }

    private FastPlayer[] states(FastPlayer from, int[] keys, float[] yaws, StepLand.Node to, HopGoal goal) {
        Movement189 movement = Movement189.on(world);
        int crossing = keys.length - 1;
        FastPlayer[] out = new FastPlayer[crossing + (to.hangs() ? 1 : 2)];
        out[0] = from.copy();
        for (int t = 0; t < out.length - 1; t++) {
            if (t == crossing) {
                moves(movement, out[t], to);
            }
            FastPlayer p = out[t].copy();
            p.yaw = yaws[t];
            movement.tick(p, keys[t]);
            out[t + 1] = p;
        }
        if (to.hangs()) {
            moves(movement, out[crossing], to);
        }
        if (to.swims()) {
            out[crossing + 1].motionY = goal.rises;
            out[crossing + 1].collidedHorizontally = true;
        }
        return out;
    }

    private static void moves(Movement189 movement, FastPlayer p, StepLand.Node to) {
        double[] best = to.region;
        double least = Double.POSITIVE_INFINITY;
        for (double[] rect : to.spots(p.posY)) {
            double off = Math.hypot(within(p.posX, rect[0], rect[1]) - p.posX, within(p.posZ, rect[2], rect[3]) - p.posZ);
            if (off < least) {
                least = off;
                best = rect;
            }
        }
        double x = within(p.posX, best[0], best[1]);
        double z = within(p.posZ, best[2], best[3]);
        double y = p.posY;
        double vx = p.motionX;
        double vy = p.motionY;
        double vz = p.motionZ;
        movement.setPosition(p, x, y, z);
        p.motionX = vx;
        p.motionY = vy;
        p.motionZ = vz;
    }

    private static double within(double v, double low, double high) {
        double in = Math.min(INSIDE, (high - low) / 2.0);
        return Math.max(low + in, Math.min(high - in, v));
    }
}
