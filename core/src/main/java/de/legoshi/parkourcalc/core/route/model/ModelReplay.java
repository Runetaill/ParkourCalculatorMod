package de.legoshi.parkourcalc.core.route.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ModelReplay {

    private ModelReplay() {
    }

    public static FastWorld at(FastWorld[] worlds, int tick) {
        return worlds[Math.min(tick, worlds.length - 1)];
    }

    public static FastWorld[] until(FastWorld[] worlds, int last) {
        int end = Math.min(last, worlds.length - 1);
        while (end > 0 && worlds[end] == worlds[end - 1]) {
            end--;
        }
        return end == worlds.length - 1 ? worlds : Arrays.copyOf(worlds, end + 1);
    }

    public static FastWorld steady(FastWorld[] worlds, int from, int to) {
        FastWorld out = at(worlds, from);
        for (int t = from + 1; t <= to && t < worlds.length; t++) {
            if (worlds[t] != out) {
                return null;
            }
        }
        return out;
    }

    public static List<Object> seen(FastWorld[] worlds, int from, int to) {
        List<Object> out = new ArrayList<Object>();
        FastWorld last = null;
        for (int t = from; t <= to && (t == from || t < worlds.length); t++) {
            FastWorld now = at(worlds, t);
            if (now != last) {
                out.add(t - from);
                out.add(now);
                last = now;
            }
        }
        return out;
    }

    public static FastWorld at(FastWorld world, FastWorld[] worlds, int tick) {
        return worlds == null || worlds.length == 0 ? world : at(worlds, tick);
    }

    public static FastPlayer[] states(FastWorld[] worlds, int first, FastPlayer from, int[] keys, float[] yaws) {
        FastPlayer[] out = new FastPlayer[keys.length + 1];
        Movement189 movement = Movement189.on(worlds[0]);
        out[0] = from;
        for (int i = 0; i < keys.length; i++) {
            out[i + 1] = out[i].copy();
            out[i + 1].yaw = yaws[i];
            movement.world(at(worlds, first + i));
            movement.tick(out[i + 1], keys[i]);
        }
        return out;
    }

    public static int[] letsGo(FastWorld[] worlds, FastPlayer from, int[] keys, float[] yaws, FastPlayer end) {
        int last = keys.length - 1;
        if (!end.onGround || end.jumpTicks <= 1 || last < 0 || (keys[last] & FastMovement.JUMP) == 0) {
            return keys;
        }
        int[] out = keys.clone();
        out[last] &= ~FastMovement.JUMP;
        FastPlayer p = states(worlds, 0, from, out, yaws)[keys.length];
        boolean same = p.onGround && p.posX == end.posX && p.posY == end.posY && p.posZ == end.posZ && p.motionX == end.motionX && p.motionY == end.motionY && p.motionZ == end.motionZ;
        return same ? out : keys;
    }

    public static FastPlayer[] still(FastPlayer[] states) {
        FastPlayer[] out = new FastPlayer[states.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = states[i].copy();
            out[i].follows = false;
        }
        return out;
    }

    public static List<Integer> landings(FastPlayer[] states) {
        List<Integer> out = new ArrayList<Integer>();
        out.add(0);
        for (int i = 1; i < states.length - 1; i++) {
            if (states[i].onGround && !states[i - 1].onGround) {
                out.add(i);
            }
        }
        out.add(states.length - 1);
        return out;
    }

    public static int dropIdleJumps(FastWorld world, FastWorld[] worlds, FastPlayer start, int[] keys, float[] yaws) {
        int n = keys.length;
        double[] path = new double[n * 3];
        FastPlayer p = start.copy();
        Movement189 movement = Movement189.on(world);
        FastPlayer[] before = new FastPlayer[n];
        for (int i = 0; i < n; i++) {
            before[i] = p.copy();
            p.yaw = yaws[i];
            movement.world(at(world, worlds, i));
            movement.tick(p, keys[i]);
            path[i * 3] = p.posX;
            path[i * 3 + 1] = p.posY;
            path[i * 3 + 2] = p.posZ;
        }
        boolean grounded = p.onGround;
        int dropped = 0;
        for (int i = n - 1; i >= 0; i--) {
            if ((keys[i] & FastMovement.JUMP) == 0) {
                continue;
            }
            keys[i] &= ~FastMovement.JUMP;
            p.copyFrom(before[i]);
            boolean same = true;
            for (int t = i; t < n && same; t++) {
                p.yaw = yaws[t];
                movement.world(at(world, worlds, t));
                movement.tick(p, keys[t]);
                same = p.posX == path[t * 3] && p.posY == path[t * 3 + 1] && p.posZ == path[t * 3 + 2];
            }
            if (same && p.onGround == grounded) {
                dropped++;
            } else {
                keys[i] |= FastMovement.JUMP;
            }
        }
        return dropped;
    }
}
