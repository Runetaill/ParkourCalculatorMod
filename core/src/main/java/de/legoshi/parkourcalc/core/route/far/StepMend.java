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
    private final Movement189 open;

    StepMend(FastWorld world) {
        this.world = world;
        this.open = Movement189.on(new FastWorld(0, 0, 0, 0, 0, 0).play(world.rules()));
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
        if (lands(from, keys, yaws, cuts, to, goal, over, joined, false)) {
            return true;
        }
        int all = keys.length + LATEST;
        int[] pressed = Arrays.copyOf(keys, all);
        float[] turned = Arrays.copyOf(yaws, all);
        Arrays.fill(pressed, keys.length, all, keys[keys.length - 1]);
        Arrays.fill(turned, yaws.length, all, yaws[yaws.length - 1]);
        int ticks = clear(from, pressed, turned, to);
        return ticks > 0 && lands(from, Arrays.copyOf(pressed, ticks), Arrays.copyOf(turned, ticks), cuts, to, goal, over, joined, true);
    }

    private int clear(FastPlayer from, int[] keys, float[] yaws, StepLand.Node to) {
        Movement189 movement = Movement189.on(world);
        FastPlayer p = from.copy();
        double level = to.height + (to.stands() ? 0.0 : 1.0 - INSIDE);
        boolean bumps = false;
        for (int t = 0; t < keys.length; t++) {
            p.yaw = yaws[t];
            bumps |= rises(movement, p, keys[t]);
            if (bumps && p.motionY < 0.0 && p.posY < level) {
                return t + 1;
            }
            bumps &= !p.onGround;
        }
        return 0;
    }

    private boolean rises(Movement189 movement, FastPlayer p, int keys) {
        FastPlayer free = p.copy();
        open.tick(free, keys);
        boolean goesUp = free.posY > p.posY;
        movement.tick(p, keys);
        if (!goesUp || p.posY >= free.posY || p.onGround || (p.medium & StepDart.SOAKED) != 0) {
            return false;
        }
        double vx = p.motionX;
        double vz = p.motionZ;
        movement.setPosition(p, p.posX, free.posY, p.posZ);
        p.motionX = vx;
        p.motionY = free.motionY;
        p.motionZ = vz;
        return true;
    }

    private boolean lands(FastPlayer from, int[] keys, float[] yaws, int[] cuts, StepLand.Node to, HopGoal goal, BooleanSupplier over, Joined joined, boolean clear) {
        if (keys.length > LONGEST) {
            return false;
        }
        FastPlayer[] states = states(from, keys, yaws, to, goal, clear);
        boolean touches = Arrays.stream(states).skip(1).anyMatch(state -> state.collidedHorizontally);
        return touches && lands(from, states, cuts, goal, over, joined, true) || lands(from, states, cuts, goal, over, joined, false);
    }

    private boolean lands(FastPlayer from, FastPlayer[] states, int[] cuts, HopGoal goal, BooleanSupplier over, Joined joined, boolean touches) {
        HopLine line = HopLine.missing(scenes, world, states, goal, touches, over);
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

    private FastPlayer[] states(FastPlayer from, int[] keys, float[] yaws, StepLand.Node to, HopGoal goal, boolean clear) {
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
            if (clear) {
                rises(movement, p, keys[t]);
            } else {
                movement.tick(p, keys[t]);
            }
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
