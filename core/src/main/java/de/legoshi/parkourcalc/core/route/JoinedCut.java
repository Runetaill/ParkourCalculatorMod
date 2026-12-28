package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopNear;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopTail;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsJoined;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

final class JoinedCut {

    private static final double LEVEL = 1.0e-3;
    private static final double FARTHEST = 1.0e7;
    private static final int WHOLE = 230;
    private static final int PART = 110;
    private static final double NEAR = 0.05;
    private static final int EVERY = 30;
    private static final int REST = 10;
    private static final long LOOK_NANOS = 50_000_000L;

    private static final class Place {
        private final Played way;
        private final int from;
        private final int to;

        private Place(Played way, int from, int to) {
            this.way = way;
            this.from = from;
            this.to = to;
        }

        private boolean isLast() {
            return to == way.keys.length;
        }

        private boolean isAt(Played now, int at) {
            int end = at + to - from;
            if (end > now.keys.length || isLast() != (end == now.keys.length) || !way.states[from].isAt(now.states[at]) || !way.states[to].isAt(now.states[end])) {
                return false;
            }
            for (int i = from; i < to; i++) {
                if (way.keys[i] != now.keys[i - from + at]) {
                    return false;
                }
            }
            return true;
        }
    }

    private static final class Part {
        private final HopNear near;
        private final int step;
        private volatile Place place;

        private Part(HopNear near, int step, Place place) {
            this.near = near;
            this.step = step;
            this.place = place;
        }
    }

    private final HopScenes scenes;
    private final FastWorld world;
    private final RouteGoal goal;
    private Played seen;
    private List<Part> parts = new ArrayList<Part>();
    private int turn;
    private volatile long looked;

    JoinedCut(HopScenes scenes, FastWorld world, RouteGoal goal) {
        this.scenes = scenes;
        this.world = world;
        this.goal = goal;
    }

    static boolean fits(RouteGoal goal, FastWorld[] worlds) {
        AABB pad = goal.region();
        return Arrays.stream(worlds).allMatch(world -> world == worlds[0]) && pad.max.y - pad.min.y < LEVEL && goal.needsGround();
    }

    boolean next(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        List<Part> all;
        int first;
        synchronized (this) {
            if (!looks(now, task::over)) {
                return false;
            }
            all = parts;
            first = turn++;
        }
        for (int i = 0; i < all.size(); i++) {
            Part part = all.get((first + i) % all.size());
            BooleanSupplier over = () -> task.over() || isGone(part, now, task::over);
            if (part.place != null && !part.near.isWon() && part.near.next(over, (keys, yaws) -> takes(part, now, task::over, keys, yaws, found))) {
                return true;
            }
        }
        return false;
    }

    private boolean isGone(Part part, Supplier<Played> now, BooleanSupplier over) {
        long time = System.nanoTime();
        if (time - looked > LOOK_NANOS) {
            looked = time;
            looks(now, over);
        }
        return part.place == null;
    }

    private synchronized boolean looks(Supplier<Played> now, BooleanSupplier over) {
        Played way = now.get();
        if (way == null) {
            return false;
        }
        if (seen == null || !Arrays.equals(seen.keys, way.keys) || !Arrays.equals(seen.yaws, way.yaws)) {
            List<Part> old = parts;
            parts = parts(way, old, over);
            old.stream().filter(part -> !parts.contains(part)).forEach(part -> part.place = null);
            seen = way;
        }
        return true;
    }

    private List<Part> parts(Played way, List<Part> old, BooleanSupplier over) {
        List<Part> out = new ArrayList<Part>();
        int n = way.keys.length;
        FastPlayer[] states = ModelReplay.still(way.states);
        List<Integer> joints = ModelReplay.landings(way.states);
        Map<Integer, Part> kept = new TreeMap<Integer, Part>();
        for (Part part : old) {
            joints.stream().filter(at -> !part.near.isWon() && part.place.isAt(way, at)).findFirst().ifPresent(at -> kept.put(at, part));
        }
        int due = 0;
        int last = 0;
        for (int from : joints) {
            Part known = kept.get(from);
            if (known != null) {
                known.place = new Place(way, from, from + known.place.to - known.place.from);
                out.add(known);
                last = known.place.to;
                due = from + known.step;
                continue;
            }
            if (from < due || n - from < REST || last == n || over.getAsBoolean() || kept.keySet().stream().anyMatch(at -> at > from && at < from + REST)) {
                continue;
            }
            int to = end(joints, from, n);
            if (to - from < Math.min(EVERY, n - from)) {
                continue;
            }
            HopTail line = line(states, from, to, n, over);
            int stuck = line.works() ? 0 : from + line.stuck();
            for (int i = 0; i < joints.size() && stuck > 0; i++) {
                to = joints.get(i) < stuck ? joints.get(i) : to;
            }
            line = stuck > 0 && to - from >= EVERY ? line(states, from, to, n, over) : line;
            FastPlayer[] own = Arrays.copyOfRange(states, from, Math.max(from, to) + 1);
            HopTail part = !line.works() ? null : to < n ? line.pinned(own) : line;
            due = stuck > 0 ? Math.max(from + 1, stuck) : from + EVERY;
            if (part != null) {
                out.add(new Part(new HopNear(scenes, world, part, own), due - from, new Place(way, from, to)));
                last = to;
            }
        }
        out.forEach(part -> part.near.sharesWith(out.size()));
        return out;
    }

    private static int end(List<Integer> joints, int from, int n) {
        int out = n - from > WHOLE ? from : n;
        for (int i = 0; i < joints.size() && out < Math.min(n, from + PART); i++) {
            out = joints.get(i) > out && joints.get(i) <= Math.min(from + WHOLE, n - REST) ? joints.get(i) : out;
        }
        return out;
    }

    private HopTail line(FastPlayer[] states, int from, int to, int n, BooleanSupplier over) {
        FastPlayer end = states[to];
        return HopTail.of(scenes, world, Arrays.copyOfRange(states, from, to + 1), to == n ? stand() : HopGoal.stand(end.posX - NEAR, end.posX + NEAR, end.posZ - NEAR, end.posZ + NEAR, end.posY), over);
    }

    private boolean takes(Part part, Supplier<Played> now, BooleanSupplier over, int[] keys, float[] yaws, RouteEngine.Found found) {
        looks(now, over);
        Place place = part.place;
        if (place == null) {
            return false;
        }
        Played way = place.way;
        int at = place.from + keys.length;
        RowsReturn.Result back = at >= place.to || place.to == way.keys.length ? null : returns(way, place, at, keys, yaws);
        if (at >= place.to || back != null && back.keys == null) {
            return false;
        }
        RowsJoined all = RowsJoined.within(way.keys, way.yaws, place.from, place.to, keys, yaws, back);
        return found.take(all.keys, all.yaws);
    }

    private RowsReturn.Result returns(Played way, Place place, int at, int[] keys, float[] yaws) {
        FastWorld[] worlds = new FastWorld[way.keys.length + 1];
        Arrays.fill(worlds, world);
        FastPlayer p = ModelReplay.states(worlds, 0, way.states[place.from], keys, yaws)[keys.length];
        return RowsReturn.after(worlds, p, way.keys, way.yaws, way.states, place.to, () -> false);
    }

    private HopGoal stand() {
        AABB pad = goal.region();
        return HopGoal.stand(Math.max(pad.min.x, -FARTHEST), Math.min(pad.max.x, FARTHEST), Math.max(pad.min.z, -FARTHEST), Math.min(pad.max.z, FARTHEST), pad.min.y);
    }
}
