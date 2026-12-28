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
        private volatile Place place;
        private volatile HopNear near;
        private volatile FastWorld world;
        private int step = EVERY;
        private boolean claimed;
        private boolean bare;

        private Part(Place place) {
            this.place = place;
        }

        private synchronized boolean isMine() {
            boolean mine = !claimed;
            claimed = true;
            return mine;
        }

        private boolean isOpen() {
            return near == null || !near.isWon();
        }
    }

    private final HopScenes scenes;
    private final FastWorld[] worlds;
    private final RouteGoal goal;
    private final boolean keepsEnd;
    private Played seen;
    private volatile List<Part> parts = new ArrayList<Part>();
    private int turn;
    private volatile long looked;

    JoinedCut(HopScenes scenes, FastWorld[] worlds, RouteGoal goal, boolean keepsEnd) {
        this.scenes = scenes;
        this.worlds = worlds;
        this.goal = goal;
        this.keepsEnd = keepsEnd;
    }

    static boolean fits(RouteGoal goal) {
        AABB pad = goal.region();
        return pad.max.y - pad.min.y < LEVEL && goal.needsGround();
    }

    boolean next(Supplier<Played> now, RouteEngine.Task task, RouteEngine.Found found) {
        List<Part> all;
        int first;
        synchronized (this) {
            if (!looks(now)) {
                return false;
            }
            all = parts;
            first = turn++;
        }
        for (int i = 0; i < all.size(); i++) {
            Part part = all.get((first + i) % all.size());
            if (part.place == null || part.near == null && !(part.isMine() && builds(part, task::over))) {
                continue;
            }
            BooleanSupplier over = () -> task.over() || isGone(part, now);
            if (part.place != null && !part.near.isWon() && part.near.next(over, (keys, yaws) -> takes(part, now, keys, yaws, found))) {
                return true;
            }
        }
        return parts != all;
    }

    private boolean isGone(Part part, Supplier<Played> now) {
        long time = System.nanoTime();
        if (time - looked > LOOK_NANOS) {
            looked = time;
            looks(now);
        }
        return part.place == null;
    }

    private synchronized boolean looks(Supplier<Played> now) {
        Played way = now.get();
        if (way == null) {
            return false;
        }
        if (seen == null || !Arrays.equals(seen.keys, way.keys) || !Arrays.equals(seen.yaws, way.yaws)) {
            lays(way);
            seen = way;
        }
        return true;
    }

    private void lays(Played way) {
        List<Part> old = parts;
        List<Part> out = new ArrayList<Part>();
        int n = way.keys.length;
        List<Integer> joints = ModelReplay.landings(way.states);
        Map<Integer, Part> kept = new TreeMap<Integer, Part>();
        for (Part part : old) {
            joints.stream().filter(at -> part.isOpen() && part.place.isAt(way, at) && (part.near == null || part.world == world(at, at + part.place.to - part.place.from))).findFirst().ifPresent(at -> kept.put(at, part));
        }
        int due = 0;
        int last = 0;
        for (int from : joints) {
            Part part = kept.get(from);
            if (part != null) {
                part.place = new Place(way, from, from + part.place.to - part.place.from);
            } else {
                int to = end(joints, from, n);
                if (from < due || n - from < REST || last == n || to - from < Math.min(EVERY, n - from) || kept.keySet().stream().anyMatch(at -> at > from && at < from + REST)) {
                    continue;
                }
                part = new Part(new Place(way, from, to));
            }
            out.add(part);
            last = part.bare ? last : part.place.to;
            due = from + part.step;
        }
        parts = out;
        old.stream().filter(part -> !out.contains(part)).forEach(part -> part.place = null);
        shares();
    }

    private void shares() {
        int built = (int) parts.stream().filter(part -> !part.bare).count();
        parts.stream().filter(part -> part.near != null).forEach(part -> part.near.sharesWith(built));
    }

    private boolean builds(Part part, BooleanSupplier over) {
        Place place = part.place;
        if (place == null) {
            return false;
        }
        int n = place.way.keys.length;
        FastWorld world = world(place.from, place.to);
        FastPlayer[] states = ModelReplay.still(Arrays.copyOfRange(place.way.states, place.from, place.to + 1));
        int size = place.to - place.from;
        HopTail line = world == null ? null : line(world, states, size, place.isLast(), over);
        int stuck = line == null || line.works() ? 0 : line.stuck();
        if (stuck > 0) {
            for (int at : ModelReplay.landings(states)) {
                size = at < stuck ? at : size;
            }
            line = size >= EVERY ? line(world, states, size, false, over) : line;
        }
        FastPlayer[] own = Arrays.copyOf(states, size + 1);
        HopTail tail = line == null || !line.works() ? null : place.from + size < n ? line.pinned(own) : line;
        HopNear near = tail == null || over.getAsBoolean() ? null : new HopNear(scenes, world, tail, own);
        synchronized (this) {
            Place at = part.place;
            if (at == null) {
                return false;
            }
            part.bare = near == null;
            part.step = stuck > 0 ? Math.max(1, stuck) : EVERY;
            part.place = near == null ? at : new Place(at.way, at.from, at.from + size);
            part.near = near;
            part.world = world;
            if (stuck > 0) {
                lays(at.way);
            } else {
                shares();
            }
        }
        return near != null;
    }

    private FastWorld world(int from, int to) {
        return ModelReplay.steady(worlds, from, to);
    }

    private int end(List<Integer> joints, int from, int n) {
        int until = from;
        while (until < n && ModelReplay.at(worlds, until + 1) == ModelReplay.at(worlds, from)) {
            until++;
        }
        int out = keepsEnd || n - from > WHOLE || until < n ? from : n;
        for (int i = 0; i < joints.size() && out < Math.min(keepsEnd ? n - REST : n, from + PART); i++) {
            out = joints.get(i) > out && joints.get(i) <= Math.min(from + WHOLE, Math.min(until - 1, n - REST)) ? joints.get(i) : out;
        }
        return out;
    }

    private HopTail line(FastWorld world, FastPlayer[] states, int to, boolean last, BooleanSupplier over) {
        FastPlayer end = states[to];
        return HopTail.of(scenes, world, Arrays.copyOf(states, to + 1), last ? stand() : HopGoal.stand(end.posX - NEAR, end.posX + NEAR, end.posZ - NEAR, end.posZ + NEAR, end.posY), over);
    }

    private boolean takes(Part part, Supplier<Played> now, int[] keys, float[] yaws, RouteEngine.Found found) {
        looks(now);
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
        FastPlayer p = ModelReplay.states(worlds, place.from, way.states[place.from], keys, yaws)[keys.length];
        FastWorld[] after = new FastWorld[way.keys.length - place.to + 1];
        Arrays.setAll(after, i -> ModelReplay.at(worlds, at + i));
        return RowsReturn.after(after, p, way.keys, way.yaws, way.states, place.to, () -> false);
    }

    private HopGoal stand() {
        AABB pad = goal.region();
        return HopGoal.stand(Math.max(pad.min.x, -FARTHEST), Math.min(pad.max.x, FARTHEST), Math.max(pad.min.z, -FARTHEST), Math.min(pad.max.z, FARTHEST), pad.min.y);
    }
}
