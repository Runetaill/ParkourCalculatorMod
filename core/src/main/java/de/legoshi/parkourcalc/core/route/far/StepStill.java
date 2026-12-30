package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedList;
import java.util.List;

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
    private final List<StepArrival> legs;
    private final StepMap.Step step;
    private final StepWorlds worlds;
    private final Movement189 movement;
    private final int[] keys = new int[MOST];
    private final float[] yaws = new float[MOST];
    private final FastPlayer p;
    private int ticks;
    private StepArrival rest;

    StepStill(StepBoard board, StepArrival from, StepArrival landed, StepMap.Step step) {
        this(board, from, root(landed).player, legs(landed), step);
    }

    StepStill(StepBoard board, StepArrival from, FastPlayer start) {
        this(board, from, start, Collections.<StepArrival>emptyList(), null);
    }

    private StepStill(StepBoard board, StepArrival from, FastPlayer start, List<StepArrival> legs, StepMap.Step step) {
        this.board = board;
        this.from = from;
        this.start = start;
        this.legs = legs;
        this.step = step;
        this.worlds = board.worlds(from);
        this.movement = Movement189.on(worlds.at(from.tick));
        this.p = from.player.copy();
    }

    static StepArrival root(StepArrival landed) {
        StepArrival out = landed;
        while (out.before != null) {
            out = out.before;
        }
        return out;
    }

    private static List<StepArrival> legs(StepArrival landed) {
        LinkedList<StepArrival> out = new LinkedList<StepArrival>();
        for (StepArrival at = landed; at.before != null; at = at.before) {
            out.addFirst(at);
        }
        return out;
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
                StepArrival out = legs.isEmpty() ? null : again(springs);
                if (out != null || legs.isEmpty() || off < SAME) {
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
        StepArrival via = rest;
        for (StepArrival leg : legs) {
            boolean last = leg == legs.get(legs.size() - 1);
            StepMap.Step into = last ? step : board.step(leg.before.node, leg.node);
            if (into == null) {
                return null;
            }
            if (!into.doors.isEmpty()) {
                StepArrival opened = last && board.presses != null && !leg.clicks.isEmpty() ? board.presses.again(via, into, leg) : null;
                if (opened != null) {
                    opened.asks(via, into);
                }
                return opened;
            }
            FastPlayer q = via.player.copy();
            for (int i = 0; i < leg.keys.length; i++) {
                worlds.tick(movement, q, via.tick + i, leg.keys[i], leg.yaws[i]);
            }
            if (!board.leaps.lands(worlds, via, into, q, leg.keys.length, last ? springs : Double.NEGATIVE_INFINITY, last && board.ends(step))) {
                return null;
            }
            StepArrival out = new StepArrival(via, leg.node, q, leg.keys, leg.yaws);
            out.asks(via, into);
            out.further = !last;
            via = out;
        }
        return via;
    }
}
