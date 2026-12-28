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
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class RowsSwap {

    interface Swapped {
        void take(Played way, int from, int to, int[] keys, float[] yaws, int back);
    }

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
    private static final int MOST_HOPPED = 100;
    private static final int MOST_HOPS = 6;
    private static final int[] TURNS = {0, -7, 7, -15, 15, -25, 25, -40, 40};
    private static final double PACE = 0.37;
    private static final double HEAD_START = 1.5;
    private static final double SAME_PLACE = 0.1;
    private static final int MOST_WORK = 60_000;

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
    private final int[] hopKeys = new int[MOST_HOPPED + LONGEST_FLIGHT];
    private final float[] hopYaws = new float[hopKeys.length];
    private final Set<Long> hopped = new HashSet<Long>();
    private int work;
    private int led;
    private int[] triedKeys;
    private float[] triedYaws;
    private Played way;
    private Swapped swapped;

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
                keys = triedKeys;
                yaws = triedYaws;
                replay(from);
                for (int t = from + led - 1; t >= from; t--) weight = 1.0 + drag(t) * weight;
                end = from;
                continue;
            }
            end--;
            weight = 1.0 + drag(end) * weight;
        }
    }

    void swap(Played way, int end, double weight, boolean hops, Swapped swapped) {
        this.way = way;
        this.swapped = swapped;
        this.weight = weight;
        keys = way.keys;
        yaws = way.yaws;
        states = way.states;
        if (hops) hopsTo(end);
        else bridgesTo(end);
    }

    double[] weights(Played way) {
        states = way.states;
        double[] weights = new double[way.keys.length + 1];
        for (int end = way.keys.length - 1; end >= 0; end--) weights[end] = 1.0 + drag(end) * weights[end + 1];
        return weights;
    }

    private int joined(int end) {
        int from = hopsTo(end);
        return from < 0 && !over.getAsBoolean() ? bridgesTo(end) : from;
    }

    private int hopsTo(int end) {
        for (int from = Math.max(0, end - MOST_HOPPED); arrives(end) && from <= end - 2 * LEAST; from++) {
            if (over.getAsBoolean()) return -1;
            if (!arrives(from)) continue;
            long name = ~(name(name(worlds.length == 1 ? 0L : from + 1L, states[from]), states[end]) + end - from);
            if (tried.contains(name)) continue;
            work = MOST_WORK;
            hopped.clear();
            if (hops(from, end, states[from], 0, 0)) return from;
            if (!over.getAsBoolean()) tried.add(name);
        }
        return -1;
    }

    private int bridgesTo(int end) {
        for (int from = Math.max(0, end - MOST); from <= end - LEAST; from++) {
            if (over.getAsBoolean()) return -1;
            if (!states[from].onGround) continue;
            long name = name(name(worlds.length == 1 ? 0L : from + 1L, states[from]), states[end]) + end - from;
            if (tried.contains(name)) continue;
            led = 0;
            if (bridged(from, end, states[from], 0)) return from;
            if (!over.getAsBoolean()) tried.add(name);
        }
        return -1;
    }

    private boolean arrives(int tick) {
        return tick == 0 || states[tick].onGround && !states[tick - 1].onGround;
    }

    private boolean hops(int from, int end, FastPlayer p, int used, int count) {
        FastPlayer q = states[end];
        double x = q.posX - p.posX;
        double z = q.posZ - p.posZ;
        int left = end - from - used;
        if (!p.onGround || (Far.of(x, z) - HEAD_START) / PACE >= left || work <= 0 || over.getAsBoolean()) return false;
        if (count > 0 && bridged(from, end, p, used)) {
            led = used;
            return true;
        }
        if (count == MOST_HOPS) return false;
        float ahead = yaw(Math.atan2(z, x));
        for (int turn : TURNS) {
            float yaw = ahead + turn;
            FastPlayer r = p.copy();
            int at = used;
            do {
                boolean jumps = at == used;
                hopKeys[at] = jumps ? RUN | FastMovement.JUMP : RUN | FastMovement.D;
                r.yaw = at - used < 2 ? FacingTurn.follow(r.yaw, jumps ? yaw : yaw - 45.0f) : r.yaw;
                hopYaws[at] = r.yaw;
                movement.world(world(from + at));
                movement.tick(r, hopKeys[at++]);
                work--;
            } while (!r.onGround && !r.collidedHorizontally && at - used < LONGEST_FLIGHT && at < end - from);
            if (!r.onGround || at >= end - from) continue;
            long name = at;
            for (double value : new double[]{r.posX, r.posY, r.posZ}) name = name * 100_003L + Math.round(value / SAME_PLACE);
            if (hopped.add(name) && hops(from, end, r, at, count + 1)) return true;
        }
        return false;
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
        FastPlayer[] played = ModelReplay.states(worlds, from, states[from], Arrays.copyOfRange(keys, from, keys.length), Arrays.copyOfRange(yaws, from, keys.length));
        System.arraycopy(played, 0, next, from, played.length);
        states = next;
    }

    private void step(int tick, float yaw) {
        triedYaws[tick] = FacingTurn.follow(player.yaw, yaw);
        player.yaw = triedYaws[tick];
        movement.world(world(tick));
        movement.tick(player, triedKeys[tick]);
    }

    private FastWorld world(int tick) {
        return ModelReplay.at(worlds, tick);
    }

    private double slip(int tick, FastPlayer p) {
        return world(tick).at((int) Math.floor(p.posX), (int) Math.floor(p.minY) - 1, (int) Math.floor(p.posZ)).slipperiness * (double) MovementRules.AIR_DRAG;
    }

    private double drag(int tick) {
        return states[tick].onGround ? slip(tick, states[tick]) : MovementRules.AIR_DRAG;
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

    private boolean bridged(int from, int end, FastPlayer p, int used) {
        FastPlayer q = states[end];
        double rise = q.posY - p.posY;
        int flight = flight(p, rise);
        int span = end - from - used;
        if (flight < LEAST_FLIGHT) return false;
        double ground = slip(from + used, p);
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
                if (lands(from, end, p, used, n, split, jumps, yaw(a), yaw(b))) {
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

    private boolean lands(int before, int end, FastPlayer p, int used, int n, int split, boolean jumps, float first, float second) {
        int from = before + used;
        int saved = end - from - n;
        int size = keys.length - saved;
        triedKeys = Arrays.copyOf(keys, size);
        triedYaws = Arrays.copyOf(yaws, size);
        System.arraycopy(hopKeys, 0, triedKeys, before, used);
        System.arraycopy(hopYaws, 0, triedYaws, before, used);
        player.copyFrom(p);
        work -= n;
        for (int t = from; t < from + n; t++) {
            triedKeys[t] = jumps && t - from + 1 == split ? RUN | FastMovement.JUMP : RUN;
            step(t, t - from < split ? first : second);
        }
        FastPlayer old = states[end];
        if (!player.isLevelWith(old)) return false;
        landed.copyFrom(player);
        if (swapped != null) return isTaken(before, end, from + n);
        if (follows(from + n, saved)) return true;
        if (end == keys.length) return false;
        RowsReturn.Result back = back(from + n, end);
        if (back.keys == null) return false;
        player.copyFrom(landed);
        for (int t = from + n; t < size; t++) {
            triedKeys[t] = keys[t + saved];
            step(t, t - from - n < back.ticks ? back.yaws[t - from - n] : yaws[t + saved]);
        }
        return ends();
    }

    private RowsReturn.Result back(int at, int end) {
        FastWorld[] after = new FastWorld[keys.length - end + 1];
        for (int i = 0; i < after.length; i++) after[i] = world(at + i);
        return RowsReturn.after(after, landed.copy(), keys, yaws, states, end, over);
    }

    private boolean isTaken(int from, int end, int at) {
        RowsReturn.Result back = end == keys.length ? null : back(at, end);
        if (back == null ? !player.onGround || !reached() : back.keys == null) return false;
        swapped.take(way, from, end, Arrays.copyOfRange(triedKeys, from, at), Arrays.copyOfRange(triedYaws, from, at), back == null ? 0 : back.ticks);
        return true;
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
