package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;

final class StepBlips {

    private static final int[] AHEAD = {0, FastMovement.W, FastMovement.W, FastMovement.W,
            FastMovement.W | FastMovement.SPRINT, FastMovement.W | FastMovement.SPRINT, FastMovement.W | FastMovement.SPRINT};
    private static final int[] ASIDE = {0, 0, FastMovement.A, FastMovement.D};
    private static final double NEAR = 4.0;
    private static final double SAME = 1.0e-6;
    private static final double SINKS = 0.7;
    private static final double FINE = 1000.0;
    private static final int EIGHTHS = 8;
    private static final float EIGHTH = 45.0F;
    private static final float WHOLE = 360.0F;
    private static final int SHORTEST = 14;
    private static final int LONGER = 3;
    private static final int HELD = 8;
    private static final int LIFTED = 8;
    private static final int TOPMOST = 3;
    private static final int KEPT = 400;
    private static final int THROWS = 50;
    private static final int MOST = 160;

    private static final class Stand {
        private final Stand before;
        private final FastPlayer player;
        private final int tick;
        private final int[] keys;
        private final float[] yaws;

        private Stand(Stand before, FastPlayer player, int tick, int[] keys, float[] yaws) {
            this.before = before;
            this.player = player;
            this.tick = tick;
            this.keys = keys;
            this.yaws = yaws;
        }
    }

    private final StepWorlds worlds;
    private final StepArrival from;
    private final StepLand.Node to;
    private final Movement189 movement;
    private final Random random;
    private final TreeMap<Long, List<Stand>> levels = new TreeMap<Long, List<Stand>>();
    private final FastPlayer p = new FastPlayer();
    private final int[] keys = new int[SHORTEST + LONGER];
    private final float[] yaws = new float[SHORTEST + LONGER];

    StepBlips(StepWorlds worlds, StepArrival from, StepLand.Node to, long seed) {
        this.worlds = worlds;
        this.from = from;
        this.to = to;
        this.movement = Movement189.on(worlds.at(from.tick));
        this.random = new Random(31L * (31L * from.tick + to.id) + seed);
    }

    static boolean asks(StepArrival from, StepLand.Node to) {
        if (!from.node.stands() || from.node.slime || !to.stands() || !from.player.onGround) {
            return false;
        }
        double over = to.height - from.node.height - StepFlight.apex(Movement189.jumpMotion(from.player.jumpBoost));
        return over > 0.0 && over < MovementRules.STEP_HEIGHT && HopRects.gap(from.node.rects, to.rects) < NEAR;
    }

    StepArrival lands(long nanos) {
        StepClock clock = StepClock.after(nanos);
        try (RouteTimes.Span span = RouteTimes.span("blips up to a block")) {
            keeps(new Stand(null, from.player.copy(), 0, new int[0], new float[0]));
            while (!clock.over()) {
                Stand at = picks();
                for (int i = 0; i < THROWS; i++) {
                    Stand landing = flies(at);
                    if (landing != null) {
                        return arrival(landing);
                    }
                }
            }
        }
        return null;
    }

    private Stand picks() {
        List<Long> heights = new ArrayList<Long>(levels.keySet());
        int last = heights.size() - 1;
        int level = random.nextInt(TOPMOST) == 0 ? random.nextInt(heights.size()) : Math.max(0, last - random.nextInt(TOPMOST));
        List<Stand> stands = levels.get(heights.get(level));
        return stands.get(random.nextInt(stands.size()));
    }

    private Stand flies(Stand at) {
        p.copyFrom(at.player);
        int ticks = SHORTEST + random.nextInt(LONGER);
        int walks = random.nextInt(EIGHTHS) == 0 ? 1 + random.nextInt(HELD) : 0;
        int held = 0;
        float yaw = 0.0F;
        int until = 0;
        for (int i = 0; i < ticks; i++) {
            if (i == until) {
                held = AHEAD[random.nextInt(AHEAD.length)] | ASIDE[random.nextInt(ASIDE.length)];
                yaw = random.nextBoolean() ? EIGHTH * random.nextInt(EIGHTHS) : WHOLE * random.nextFloat();
                until = i + 1 + random.nextInt(HELD);
            }
            keys[i] = held | (i == 0 && walks == 0 ? FastMovement.JUMP : 0);
            yaws[i] = yaw;
            worlds.tick(movement, p, from.tick + at.tick + i, keys[i], yaws[i]);
            if (p.posY < from.node.height - SINKS) {
                return null;
            }
            if (p.onGround && (walks > 0 ? i + 1 >= walks : i >= LIFTED)) {
                Stand next = new Stand(at, p.copy(), at.tick + i + 1, Arrays.copyOf(keys, i + 1), Arrays.copyOf(yaws, i + 1));
                if (lands(p)) {
                    return next;
                }
                keeps(next);
                return null;
            }
        }
        return null;
    }

    private void keeps(Stand next) {
        if (next.tick > MOST) {
            return;
        }
        List<Stand> stands = levels.computeIfAbsent(Math.round(next.player.posY * FINE), k -> new ArrayList<Stand>());
        if (stands.size() < KEPT) {
            stands.add(next);
            return;
        }
        int at = random.nextInt(KEPT);
        if (stands.get(at).tick >= next.tick) {
            stands.set(at, next);
        }
    }

    private boolean lands(FastPlayer p) {
        return Math.abs(p.posY - to.height) < SAME && Arrays.stream(to.rects).anyMatch(rect -> p.posX >= rect[0] && p.posX <= rect[1] && p.posZ >= rect[2] && p.posZ <= rect[3]);
    }

    private StepArrival arrival(Stand landing) {
        int[] keys = new int[landing.tick];
        float[] yaws = new float[landing.tick];
        for (Stand at = landing; at.before != null; at = at.before) {
            System.arraycopy(at.keys, 0, keys, at.before.tick, at.keys.length);
            System.arraycopy(at.yaws, 0, yaws, at.before.tick, at.yaws.length);
        }
        return new StepArrival(from, to, worlds.plays(from, keys, yaws), keys, yaws);
    }
}
