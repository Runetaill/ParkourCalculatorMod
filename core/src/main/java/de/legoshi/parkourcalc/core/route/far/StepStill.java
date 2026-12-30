package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;

final class StepStill {

    private static final int MOST = 70;
    private static final double DEG = 180.0 / Math.PI;
    private static final double COASTS = 2.2;
    private static final double RUNS = 1.5;
    private static final double WALKS = 0.25;
    private static final double TAP = 0.0587;
    private static final double SAME = 0.004;
    private static final double RESTS = 0.005;
    private static final double NEAR = 0.15;

    private final StepBoard board;
    private final StepArrival from;
    private final FastPlayer start;
    private final StepArrival landed;
    private final StepMap.Step step;
    private final StepWorlds worlds;
    private final Movement189 movement;
    private final int[] keys = new int[MOST];
    private final float[] yaws = new float[MOST];
    private final FastPlayer p;
    private int ticks;
    private StepArrival rest;

    StepStill(StepBoard board, StepArrival from, StepArrival landed, StepMap.Step step) {
        this(board, from, landed.before.player, landed, step);
    }

    StepStill(StepBoard board, StepArrival from, FastPlayer start) {
        this(board, from, start, null, null);
    }

    private StepStill(StepBoard board, StepArrival from, FastPlayer start, StepArrival landed, StepMap.Step step) {
        this.board = board;
        this.from = from;
        this.start = start;
        this.landed = landed;
        this.step = step;
        this.worlds = board.worlds(from);
        this.movement = Movement189.on(worlds.at(from.tick));
        this.p = from.player.copy();
    }

    StepArrival rest() {
        return rest;
    }

    StepArrival lands(double springs) {
        while (ticks < MOST - 1) {
            double x = start.posX - p.posX - COASTS * p.motionX;
            double z = start.posZ - p.posZ - COASTS * p.motionZ;
            double off = Far.of(x, z);
            boolean rests = Far.of(p.motionX, p.motionZ) < RESTS;
            if (rests && off < NEAR) {
                rest = new StepArrival(from, from.node, p.copy(), Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks));
                StepArrival out = landed != null && step.doors.isEmpty() ? again(springs) : null;
                if (out != null || landed == null || off < SAME) {
                    return out;
                }
            }
            double yaw = Math.atan2(-x, z) * DEG;
            boolean goes = off > WALKS ? plays(off > RUNS ? FastMovement.W | FastMovement.SPRINT : FastMovement.W, yaw) : !rests ? plays(0, yaw) : taps(off, yaw);
            if (!goes) {
                return null;
            }
        }
        return null;
    }

    private boolean taps(double off, double yaw) {
        if (off > 2.0 * TAP) {
            return plays(FastMovement.W | FastMovement.SNEAK, yaw);
        }
        double aside = Math.acos(off / (2.0 * TAP)) * DEG;
        return plays(FastMovement.W | FastMovement.SNEAK, yaw + aside) && plays(FastMovement.W | FastMovement.SNEAK, yaw - aside);
    }

    private boolean plays(int key, double yaw) {
        keys[ticks] = key;
        yaws[ticks] = (float) yaw;
        worlds.tick(movement, p, from.tick + ticks, key, yaws[ticks]);
        ticks++;
        return p.onGround && Math.abs(p.posY - from.node.height) < 1.0e-6;
    }

    private StepArrival again(double springs) {
        FastPlayer q = p.copy();
        for (int i = 0; i < landed.keys.length; i++) {
            worlds.tick(movement, q, rest.tick + i, landed.keys[i], landed.yaws[i]);
        }
        if (!board.leaps.lands(worlds, rest, step, q, landed.keys.length, springs, board.ends(step))) {
            return null;
        }
        StepArrival out = new StepArrival(rest, step.to, q, landed.keys, landed.yaws);
        out.asks(rest, step);
        return out;
    }
}
