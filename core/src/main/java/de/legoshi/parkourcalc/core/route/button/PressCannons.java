package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.PistonMove;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.SlimePush;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.MovingBlock;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

final class PressCannons {

    interface Lands {
        boolean lands(PressWay way);
    }

    private final class Shot {
        final PressWay at;
        final PressedBlocks cannon;
        final AABB onto;
        final double rank;
        int turns;
        int arrived;
        final Set<List<Integer>> places = new HashSet<List<Integer>>();

        Shot(PressWay at, PressedBlocks cannon, AABB onto) {
            this.at = at;
            this.cannon = cannon;
            this.onto = onto;
            double climbs = at.presses() == 0 ? PER_BLOCK_UP * Math.max(0.0, onto.min.y - at.player.posY) : 0.0;
            this.rank = climbs + at.keys.length + PER_PRESS * at.presses() + ahead(at.player, onto) + (cannon == null ? 0.0 : PER_PRESS + ahead(middle(onto), region));
        }

        double due() {
            return rank + (turns == 0 && at.presses() > 0 ? -FLIES_FIRST : LATER * turns);
        }

        boolean ends(BooleanSupplier over) {
            int left = Math.min(MOST_LEG, most.getAsInt() - at.keys.length);
            if (left < 1) {
                return true;
            }
            if (turns == 0 && at.presses() > 0) {
                turns++;
                flies(this, at, left);
                return over.getAsBoolean();
            }
            long until = System.nanoTime() + (FIRST_NANOS << turns);
            int enough = MOST_ARRIVALS << turns;
            arrived = 0;
            BooleanSupplier stops = () -> over.getAsBoolean() || arrived >= enough || System.nanoTime() >= until;
            HopSearch hop = new HopSearch(scenes, true, at.worlds, at.player.copy(), HopGoal.stand(onto.min.x, onto.max.x, onto.min.z, onto.max.z, onto.min.y), stops, (keys, yaws, last) -> arrives(this, keys, yaws));
            hop.shorterThan(left);
            return hop.run(stops) && arrived < enough || ++turns == TURNS;
        }
    }

    private static final double PER_BLOCK = 4.0;
    private static final double PER_BLOCK_UP = 8.0;
    private static final double PER_PRESS = 2.0;
    private static final double LATER = 8.0;
    private static final double FLIES_FIRST = 1000.0;
    private static final double SIDE = 0.2999;
    private static final int EARLIER = 2;
    private static final int MOST_EACH = 10;
    private static final double CELL = 0.2;
    private static final double SPEED = 0.1;
    private static final int MOST_LEG = 60;
    private static final int MOST_ARRIVALS = 4;
    private static final int MOST_LAUNCHES = 3;
    private static final int TURNS = 6;
    private static final int WAITS = 4;
    private static final long FIRST_NANOS = 60_000_000L;

    private final HopScenes scenes;
    private final AABB region;
    private final IntSupplier most;
    private final Lands lands;
    private final List<PressedBlocks> cannons;
    private final PriorityQueue<Shot> open = new PriorityQueue<Shot>(Comparator.comparingDouble(Shot::due));
    private final Map<List<Object>, PressWay> launched = new HashMap<List<Object>, PressWay>();
    private int busy;

    PressCannons(PressWay start, RouteGoal goal, List<PressedBlocks> near, HopScenes scenes, IntSupplier most, Lands lands) {
        this.scenes = scenes;
        this.region = GoalArea.closed(goal.region(), start.player);
        this.most = most;
        this.lands = lands;
        this.cannons = near.stream().filter(PressCannons::launches).collect(Collectors.toList());
        adds(start);
    }

    static boolean launches(PressedBlocks press) {
        return press.pistons.stream().anyMatch(PistonMove::launches);
    }

    boolean helps() {
        return !cannons.isEmpty();
    }

    void run(BooleanSupplier over) throws InterruptedException {
        for (Shot shot = next(over); shot != null; shot = next(over)) {
            boolean ends = true;
            try {
                ends = shot.ends(over);
            } finally {
                done(ends ? null : shot);
            }
        }
    }

    private synchronized Shot next(BooleanSupplier over) throws InterruptedException {
        while (!over.getAsBoolean()) {
            Shot shot = open.poll();
            if (shot != null) {
                busy++;
                return shot;
            }
            if (busy == 0) {
                return null;
            }
            wait(20L);
        }
        return null;
    }

    private synchronized void done(Shot again) {
        busy--;
        if (again != null) {
            open.add(again);
        }
        notifyAll();
    }

    private synchronized void adds(PressWay at) {
        if (at.presses() > 0) {
            open.add(new Shot(at, null, region));
        }
        for (PressedBlocks cannon : cannons) {
            for (PistonMove piston : at.holds(cannon.button) ? new ArrayList<PistonMove>() : cannon.pistons) {
                if (piston.launches()) {
                    open.add(new Shot(at, cannon, pad(piston)));
                }
            }
        }
        notifyAll();
    }

    private static AABB pad(PistonMove piston) {
        int[] at = piston.head;
        return new AABB(new Vec3dCore(at[0] - SIDE, at[1] + 1.0, at[2] - SIDE), new Vec3dCore(at[0] + 1.0 + SIDE, at[1] + 1.0, at[2] + 1.0 + SIDE));
    }

    private boolean arrives(Shot shot, int[] keys, float[] yaws) {
        shot.arrived++;
        boolean out = takes(shot, keys, yaws);
        if (shot.cannon != null) {
            FastPlayer[] states = ModelReplay.states(shot.at.worlds, 0, shot.at.player, keys, yaws);
            int last = keys.length - 1;
            while (last > 0 && !states[last].onGround) {
                last--;
            }
            for (int from = last; from >= Math.max(0, last - EARLIER) && states[from].onGround; from--) {
                List<Integer> place = state(states[from]);
                if (shot.places.add(place)) {
                    PressWay ground = shot.at.walk(Arrays.copyOf(keys, from), Arrays.copyOf(yaws, from));
                    flies(shot, ground, MOST_LEG);
                }
            }
        }
        return out;
    }

    private void flies(Shot shot, PressWay from, int most) {
        Map<List<Integer>, PressFlights.Flight> apart = new LinkedHashMap<List<Integer>, PressFlights.Flight>();
        for (PressFlights.Flight flight : PressFlights.onto(shot.onto, from, most)) {
            apart.merge(shot.cannon == null ? Collections.<Integer>emptyList() : state(flight.end), flight, (a, b) -> b.keys.length < a.keys.length ? b : a);
        }
        int before = from.keys.length - shot.at.keys.length;
        for (PressFlights.Flight flight : shot.cannon == null ? apart.values() : goingOn(shot, apart.values())) {
            int[] keys = Arrays.copyOfRange(from.keys, shot.at.keys.length, from.keys.length + flight.keys.length);
            float[] yaws = Arrays.copyOfRange(from.yaws, shot.at.keys.length, from.keys.length + flight.keys.length);
            System.arraycopy(flight.keys, 0, keys, before, flight.keys.length);
            System.arraycopy(flight.yaws, 0, yaws, before, flight.keys.length);
            takes(shot, keys, yaws);
        }
    }

    private Collection<PressFlights.Flight> goingOn(Shot shot, Collection<PressFlights.Flight> flights) {
        List<PressFlights.Flight> all = new ArrayList<PressFlights.Flight>(flights);
        all.sort(Comparator.comparingInt(flight -> flight.keys.length));
        Set<PressFlights.Flight> out = new LinkedHashSet<PressFlights.Flight>();
        for (AABB next : nexts(shot)) {
            int count = 0;
            for (int i = 0; i < all.size() && count < MOST_EACH; i++) {
                FastPlayer thrown = all.get(i).end.copy();
                thrown.onGround = false;
                thrown.motionY = 1.0;
                if (PressFlights.reaches(next, thrown, shot.at.settled())) {
                    out.add(all.get(i));
                    count++;
                }
            }
        }
        return out.isEmpty() ? all.subList(0, Math.min(MOST_EACH, all.size())) : out;
    }

    private List<AABB> nexts(Shot shot) {
        List<AABB> out = new ArrayList<AABB>(Collections.singletonList(region));
        for (PressedBlocks cannon : cannons) {
            if (cannon != shot.cannon) {
                cannon.pistons.stream().filter(PistonMove::launches).forEach(piston -> out.add(pad(piston)));
            }
        }
        return out;
    }

    private static List<Integer> state(FastPlayer p) {
        return Arrays.asList((int) Math.floor(p.posX / CELL), (int) Math.floor(p.posZ / CELL), (int) Math.round(p.motionX / SPEED), (int) Math.round(p.motionZ / SPEED));
    }

    private boolean takes(Shot shot, int[] keys, float[] yaws) {
        if (shot.cannon == null) {
            return lands.lands(shot.at.walk(keys, yaws));
        }
        int all = keys.length + WAITS;
        int[] held = Arrays.copyOf(keys, all);
        float[] turned = Arrays.copyOf(yaws, all);
        Arrays.fill(turned, keys.length, all, yaws[yaws.length - 1]);
        int found = 0;
        for (PressLook.Start start : PressLook.along(shot.at.worlds, shot.at.worlds, shot.cannon, shot.at.player, held, turned, 1, all - 1)) {
            PressWay up = found == MOST_LAUNCHES ? null : launch(shot.at.press(shot.cannon, start.click, start.keys, start.yaws), held, turned, start.click + 1);
            if (up != null && up.clear && up.isSeen() && isNew(up)) {
                found++;
                adds(up);
            }
        }
        return false;
    }

    private static PressWay launch(PressWay clicked, int[] keys, float[] yaws, int from) {
        int[] k = new int[MovingBlock.STAGES];
        float[] y = new float[MovingBlock.STAGES];
        for (int i = 0; i < k.length; i++) {
            k[i] = from + i < keys.length ? keys[from + i] : 0;
            y[i] = yaws[Math.min(from + i, yaws.length - 1)];
        }
        FastPlayer[] states = ModelReplay.states(clicked.worlds, 0, clicked.player, k, y);
        for (int t = 0; t < k.length; t++) {
            FastWorld world = ModelReplay.at(clicked.worlds, t);
            for (SlimePush push : world.pushes()) {
                if (push.touches(states[t + 1])) {
                    return clicked.walk(Arrays.copyOf(k, t + 1), Arrays.copyOf(y, t + 1));
                }
            }
        }
        return null;
    }

    private synchronized boolean isNew(PressWay up) {
        List<Object> key = new ArrayList<Object>(state(up.player));
        key.add(Arrays.stream(last(up)).boxed().collect(Collectors.toList()));
        PressWay known = launched.get(key);
        if (known != null && known.keys.length <= up.keys.length) {
            return false;
        }
        launched.put(key, up);
        return true;
    }

    private static int[] last(PressWay way) {
        return way.done.get(way.presses() - 1).blocks.button;
    }

    private static double[] middle(AABB r) {
        return new double[]{(r.min.x + r.max.x) / 2.0, r.max.y, (r.min.z + r.max.z) / 2.0};
    }

    private static double ahead(FastPlayer p, AABB r) {
        return ahead(new double[]{p.posX, p.posY, p.posZ}, r);
    }

    private static double ahead(double[] at, AABB r) {
        double x = Math.max(0.0, Math.max(r.min.x - at[0], at[0] - r.max.x));
        double z = Math.max(0.0, Math.max(r.min.z - at[2], at[2] - r.max.z));
        return PER_BLOCK * Math.hypot(x, z) + PER_BLOCK_UP * Math.abs(r.min.y - at[1]);
    }
}
