package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopNear;
import de.legoshi.parkourcalc.core.route.hop.HopTail;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class JoinedCut {

    private static final double LEVEL = 1.0e-3;
    private static final double FARTHEST = 1.0e7;
    private static final int WHOLE = 150;
    private static final int PART = 110;
    private static final double NEAR = 0.05;
    private static final int EVERY = 30;
    private static final int REST = 10;
    private static final long LOOK_NANOS = 50_000_000L;

    private static final class Part {
        private final int from;
        private final int to;
        private final HopNear near;

        private Part(int from, int to, HopNear near) {
            this.from = from;
            this.to = to;
            this.near = near;
        }
    }

    private final FastWorld world;
    private final RouteGoal goal;
    private Played seen;
    private List<Part> parts = new ArrayList<Part>();
    private int turn;
    private volatile long looked;
    private volatile int ticks = Integer.MAX_VALUE;

    JoinedCut(FastWorld world, RouteGoal goal) {
        this.world = world;
        this.goal = goal;
    }

    static boolean fits(RouteGoal goal, FastWorld[] worlds) {
        AABB pad = goal.region();
        return Arrays.stream(worlds).allMatch(world -> world == worlds[0]) && pad.max.y - pad.min.y < LEVEL && goal.needsGround();
    }

    boolean next(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        Played way;
        List<Part> all;
        int first;
        synchronized (this) {
            way = now.get();
            if (way == null) {
                return false;
            }
            if (seen == null || !Arrays.equals(seen.keys, way.keys) || !Arrays.equals(seen.yaws, way.yaws)) {
                parts = parts(way, task::over);
                seen = way;
            }
            all = parts;
            first = turn++;
        }
        BooleanSupplier over = () -> task.over() || ticks(now) < way.keys.length;
        for (int i = 0; i < all.size(); i++) {
            Part part = all.get((first + i) % all.size());
            if (!part.near.isWon() && part.near.next(over, (keys, yaws) -> takes(way, part, keys, yaws, found))) {
                return true;
            }
        }
        return false;
    }

    private int ticks(Supplier<Played> now) {
        long time = System.nanoTime();
        if (time - looked > LOOK_NANOS) {
            looked = time;
            Played way = now.get();
            ticks = way == null ? 0 : way.keys.length;
        }
        return ticks;
    }

    private List<Part> parts(Played way, BooleanSupplier over) {
        List<Part> out = new ArrayList<Part>();
        int n = way.keys.length;
        FastPlayer[] states = states(way);
        List<Integer> joints = joints(way);
        int due = 0;
        int last = 0;
        for (int from : joints) {
            if (from < due || n - from < REST || last == n || over.getAsBoolean()) {
                continue;
            }
            int to = n;
            for (int i = joints.size() - 1; i >= 0 && n - from > WHOLE; i--) {
                to = joints.get(i) >= from + PART && joints.get(i) <= n - REST ? joints.get(i) : to;
            }
            HopTail line = line(states, from, to, n, over);
            int stuck = line.works() ? 0 : from + line.stuck();
            for (int i = 0; i < joints.size() && stuck > 0; i++) {
                to = joints.get(i) < stuck ? joints.get(i) : to;
            }
            line = stuck > 0 && to - from >= EVERY ? line(states, from, to, n, over) : line;
            FastPlayer[] own = Arrays.copyOfRange(states, from, Math.max(from, to) + 1);
            HopTail part = !line.works() ? null : to < n ? line.pinned(own) : line;
            if (part != null) {
                out.add(new Part(from, to, new HopNear(world, part, own)));
                last = to;
            }
            due = stuck > 0 ? Math.max(from + 1, stuck) : from + EVERY;
        }
        return out;
    }

    private HopTail line(FastPlayer[] states, int from, int to, int n, BooleanSupplier over) {
        FastPlayer end = states[to];
        return HopTail.of(world, Arrays.copyOfRange(states, from, to + 1), to == n ? stand() : HopGoal.stand(end.posX - NEAR, end.posX + NEAR, end.posZ - NEAR, end.posZ + NEAR, end.posY), over);
    }

    private boolean takes(Played way, Part part, int[] keys, float[] yaws, RouteEngine.Found found) {
        int n = way.keys.length;
        int at = part.from + keys.length;
        int saved = part.to - at;
        int[] allKeys = Arrays.copyOf(way.keys, n - saved);
        float[] allYaws = Arrays.copyOf(way.yaws, n - saved);
        System.arraycopy(keys, 0, allKeys, part.from, keys.length);
        System.arraycopy(yaws, 0, allYaws, part.from, keys.length);
        return saved > 0 && (part.to == n || returns(way, part.to, at, allKeys, allYaws)) && found.take(allKeys, allYaws);
    }

    private boolean returns(Played way, int from, int at, int[] keys, float[] yaws) {
        int n = way.keys.length;
        FastPlayer p = way.states[0].copy();
        p.follows = false;
        Movement189 movement = Movement189.on(world);
        for (int i = 0; i < at; i++) {
            p.yaw = yaws[i];
            movement.tick(p, keys[i]);
        }
        FastWorld[] worlds = new FastWorld[n + 1];
        Arrays.fill(worlds, world);
        RowsReturn.Result back = RowsReturn.back(worlds, p, Arrays.copyOfRange(way.keys, from, n), Arrays.copyOfRange(way.yaws, from, n), Arrays.copyOfRange(way.states, from, n + 1), 1, n);
        if (back.keys == null) {
            return false;
        }
        for (int i = at; i < keys.length; i++) {
            keys[i] = way.keys[i + from - at];
            yaws[i] = i - at < back.ticks ? back.yaws[i - at] : way.yaws[i + from - at];
        }
        return true;
    }

    private HopGoal stand() {
        AABB pad = goal.region();
        return HopGoal.stand(Math.max(pad.min.x, -FARTHEST), Math.min(pad.max.x, FARTHEST), Math.max(pad.min.z, -FARTHEST), Math.min(pad.max.z, FARTHEST), pad.min.y);
    }

    private static FastPlayer[] states(Played way) {
        FastPlayer[] out = Arrays.copyOf(way.states, way.keys.length + 1);
        for (int i = 0; i < out.length; i++) {
            out[i] = out[i].copy();
            out[i].follows = false;
        }
        return out;
    }

    private static List<Integer> joints(Played way) {
        List<Integer> out = new ArrayList<Integer>();
        out.add(0);
        for (int i = 1; i < way.keys.length; i++) {
            if (way.states[i].onGround && !way.states[i - 1].onGround) {
                out.add(i);
            }
        }
        out.add(way.keys.length);
        return out;
    }
}
