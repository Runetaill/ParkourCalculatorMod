package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteProbe;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.util.Arrays;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class RowsSwap {

    private static final int LEAST = 4;
    private static final int MOST = 50;
    private static final int RUN_UP = 5;
    private static final int LEAST_FLIGHT = 3;
    private static final int LONGEST_FLIGHT = 40;
    private static final double ROUND = 1.0e4;
    private static final long MIX = 0x9E3779B97F4A7C15L;
    private static final double SLACK = 0.3;
    private static final double DROP = 0.6;
    private static final int RUN = FastMovement.W | FastMovement.SPRINT;

    private final FastWorld[] worlds;
    private final RouteGoal goal;
    private final Set<Long> tried;
    private final BooleanSupplier over;
    private final RouteEngine.Found found;
    private final Movement189 movement;
    private final FastSimulator probe;
    private final FastPlayer player = new FastPlayer();
    private final FastPlayer landed = new FastPlayer();
    private int[] keys;
    private float[] yaws;
    private FastPlayer[] states;
    private double weight;
    private int[] triedKeys;
    private float[] triedYaws;

    RowsSwap(FastWorld[] worlds, RouteGoal goal, Set<Long> tried, BooleanSupplier over, RouteEngine.Found found) {
        this.worlds = worlds;
        this.goal = goal;
        this.tried = tried;
        this.over = over;
        this.found = found;
        movement = Movement189.on(worlds[0]);
        probe = new FastSimulator(Movement189.on(worlds[0]));
    }

    void swap(Played way) {
        keys = way.keys;
        yaws = way.yaws;
        states = way.states.clone();
        weight = 0.0;
        for (int end = keys.length; end > 0 && !over.getAsBoolean(); ) {
            int from = states[end].onGround ? joined(end) : -1;
            if (from >= 0) {
                end = from;
                continue;
            }
            end--;
            weight = 1.0 + drag(end) * weight;
        }
    }

    private int joined(int end) {
        for (int from = Math.max(0, end - MOST); from <= end - LEAST; from++) {
            if (over.getAsBoolean()) return -1;
            if (!states[from].onGround) continue;
            long name = name(name(worlds.length == 1 ? 0L : from + 1L, states[from]), states[end]) + end - from;
            if (tried.contains(name)) continue;
            if (!bridged(from, end)) {
                if (!over.getAsBoolean()) tried.add(name);
                continue;
            }
            keys = triedKeys;
            yaws = triedYaws;
            replay(from);
            return from;
        }
        return -1;
    }

    private static long name(long before, FastPlayer p) {
        long name = before;
        for (double value : new double[]{p.posX, p.posY, p.posZ, p.motionX, p.motionZ}) {
            name = (name ^ Math.round(value * ROUND)) * MIX;
            name ^= name >>> 32;
        }
        return name;
    }

    private void replay(int from) {
        FastPlayer[] next = Arrays.copyOf(states, keys.length + 1);
        player.copyFrom(states[from]);
        for (int t = from; t < keys.length; t++) {
            player.yaw = yaws[t];
            movement.world(world(t));
            movement.tick(player, keys[t]);
            next[t + 1] = player.copy();
        }
        states = next;
    }

    private void step(int tick, float yaw) {
        triedYaws[tick] = FacingTurn.follow(player.yaw, yaw);
        player.yaw = triedYaws[tick];
        movement.world(world(tick));
        movement.tick(player, triedKeys[tick]);
    }

    private FastWorld world(int tick) {
        return worlds[Math.min(tick, worlds.length - 1)];
    }

    private double slip(int tick) {
        FastPlayer p = states[tick];
        return world(tick).at((int) Math.floor(p.posX), (int) Math.floor(p.minY) - 1, (int) Math.floor(p.posZ)).slipperiness * (double) MovementRules.AIR_DRAG;
    }

    private double drag(int tick) {
        return states[tick].onGround ? slip(tick) : MovementRules.AIR_DRAG;
    }

    private static int flight(FastPlayer p, double rise) {
        double y = 0.0;
        double speed = Movement189.jumpMotion(p.jumpBoost);
        for (int t = 1; t <= LONGEST_FLIGHT; t++) {
            if (speed < 0.0 && y + speed <= rise) return y >= rise ? t : 0;
            y += speed;
            speed = (speed - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        }
        return 0;
    }

    private boolean bridged(int from, int end) {
        FastPlayer p = states[from];
        FastPlayer q = states[end];
        double rise = q.posY - p.posY;
        int flight = flight(p, rise);
        int span = end - from;
        if (flight < LEAST_FLIGHT) return false;
        double ground = slip(from);
        double push = Movement189.sprintSpeed(p.speed, p.slowness) * MovementRules.GROUND_PUSH / (ground * ground * ground) * MovementRules.INPUT_SCALE;
        double glide = MovementRules.SPRINT_AIR_PUSH * MovementRules.INPUT_SCALE;
        double air = 0.0;
        double carry = weight;
        for (int t = 1; t < flight; t++) {
            carry = 1.0 + MovementRules.AIR_DRAG * carry;
            air += glide * carry;
        }
        carry = 1.0 + ground * carry;
        double launch = (push + MovementRules.SPRINT_JUMP_PUSH) * carry;
        double runs = weight;
        double run = 0.0;
        boolean level = Math.abs(rise) < 1.0e-9;
        for (int n = level ? 1 : flight; n < Math.min(span, flight + RUN_UP); n++) {
            boolean jumps = n >= flight;
            if (!jumps) {
                runs = 1.0 + ground * runs;
                run += push * runs;
            } else if (n > flight) {
                carry = 1.0 + ground * carry;
                launch += push * carry;
            }
            if (n < 2) continue;
            int split = jumps ? n - flight + 1 : n - n / 2;
            double second = jumps ? air : late(ground, push, n / 2);
            double first = jumps ? launch : run - second;
            double c = jumps ? carry : runs;
            double x = q.posX - p.posX + weight * q.motionX - c * p.motionX;
            double z = q.posZ - p.posZ + weight * q.motionZ - c * p.motionZ;
            double r = Far.of(x, z);
            if (r < 1.0e-6 || r > first + second + SLACK || r < Math.abs(first - second) - SLACK) continue;
            double bend = Math.acos(Math.max(-1.0, Math.min(1.0, (first * first + r * r - second * second) / (2.0 * first * r))));
            for (int side = -1; side <= 1; side += 2) {
                double a = Math.atan2(z, x) + side * bend;
                double b = Math.atan2(z - first * Math.sin(a), x - first * Math.cos(a));
                if (lands(from, end, n, split, jumps, yaw(a), yaw(b))) {
                    weight = c;
                    return true;
                }
                if (r >= first + second) break;
            }
        }
        return false;
    }

    private double late(double ground, double push, int count) {
        double c = weight;
        double sum = 0.0;
        for (int i = 0; i < count; i++) {
            c = 1.0 + ground * c;
            sum += push * c;
        }
        return sum;
    }

    private static float yaw(double heading) {
        return (float) (Math.toDegrees(heading) - 90.0);
    }

    private boolean lands(int from, int end, int n, int split, boolean jumps, float first, float second) {
        int saved = end - from - n;
        int size = keys.length - saved;
        triedKeys = Arrays.copyOf(keys, size);
        triedYaws = Arrays.copyOf(yaws, size);
        player.copyFrom(states[from]);
        for (int t = from; t < from + n; t++) {
            triedKeys[t] = jumps && t - from + 1 == split ? RUN | FastMovement.JUMP : RUN;
            step(t, t - from < split ? first : second);
        }
        FastPlayer old = states[end];
        if (!RowsCut.same(player, old)) return false;
        landed.copyFrom(player);
        if (follows(from + n, saved)) return true;
        if (end == keys.length) return false;
        FastWorld[] after = new FastWorld[size - from - n + 1];
        for (int i = 0; i < after.length; i++) after[i] = world(from + n + i);
        RowsReturn.Result back = RowsReturn.back(after, landed.copy(), Arrays.copyOfRange(keys, end, keys.length), Arrays.copyOfRange(yaws, end, keys.length),
                Arrays.copyOfRange(states, end, states.length), 0, null, 1, keys.length, over);
        if (back.keys == null) return false;
        player.copyFrom(landed);
        for (int t = from + n; t < size; t++) {
            triedKeys[t] = keys[t + saved];
            step(t, t - from - n < back.ticks ? back.yaws[t - from - n] : yaws[t + saved]);
        }
        return ends();
    }

    private boolean follows(int tick, int saved) {
        for (int t = tick; t < triedKeys.length; t++) {
            triedKeys[t] = keys[t + saved];
            step(t, yaws[t + saved]);
            if (player.posY < states[t + 1 + saved].posY - DROP) return false;
        }
        return ends();
    }

    private boolean ends() {
        return player.onGround && reached() && found.take(triedKeys, triedYaws);
    }

    private boolean reached() {
        double x = player.posX;
        double z = player.posZ;
        if (x < goal.region().min.x || x > goal.region().max.x || z < goal.region().min.z || z > goal.region().max.z) return false;
        probe.player().copyFrom(player);
        return goal.reached(RouteProbe.read(probe));
    }
}
