package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.far.StepClock;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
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
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.stream.Collectors;

final class PressCannons {

    interface Lands {
        boolean lands(PressWay way);
    }

    private static final class Pad {
        final AABB box;
        final int[] way;
        final boolean through;

        Pad(AABB box, int[] way, boolean through) {
            this.box = box;
            this.way = way;
            this.through = through;
        }

        FastPlayer thrown(FastPlayer from) {
            FastPlayer out = from.copy();
            out.onGround = false;
            out.motionX = way[0] == 0 ? out.motionX : way[0];
            out.motionY = way[1] == 0 ? out.motionY : way[1];
            out.motionZ = way[2] == 0 ? out.motionZ : way[2];
            return out;
        }

        List<Integer> state(FastPlayer p) {
            return way[1] == 0 ? PressCannons.flying(p) : PressCannons.state(p);
        }
    }

    private static final class Line {
        final PriorityQueue<Shot> open = new PriorityQueue<Shot>(Comparator.comparingDouble(Shot::due));
        private final Random random = new Random(0L);
        int tries;
        long nanos;

        double due() {
            return open.isEmpty() ? Double.POSITIVE_INFINITY : open.peek().due() + AGAIN * nanos / FIRST_NANOS;
        }

        Shot poll() {
            if (tries++ % 2 == 0) {
                return open.poll();
            }
            Shot shot = new ArrayList<Shot>(open).get(random.nextInt(open.size()));
            open.remove(shot);
            return shot;
        }
    }

    private final class Shot {
        final PressWay at;
        final PressedBlocks cannon;
        final Pad pad;
        final AABB onto;
        final double rank;
        int turns;
        int arrived;
        Line line;
        final Set<List<Integer>> places = new HashSet<List<Integer>>();

        Shot(PressWay at, PressedBlocks cannon, Pad pad) {
            this.at = at;
            this.cannon = cannon;
            this.pad = pad;
            this.onto = pad.box;
            double climbs = at.presses() == 0 ? PER_BLOCK_UP * Math.max(0.0, onto.min.y - at.player.posY) : 0.0;
            this.rank = climbs + at.keys.length + PER_PRESS * at.presses() + ahead(at.player, onto) + (cannon == null ? 0.0 : PER_PRESS + ahead(middle(onto), region));
        }

        double due() {
            return rank + LATER * turns;
        }

        boolean isFlight() {
            return turns == 0 && (at.keys.length > 0 || pad.through);
        }

        List<Object> line() {
            List<Object> out = at.done.stream().map(press -> Arrays.stream(press.blocks.button).boxed().collect(Collectors.toList())).collect(Collectors.toList());
            out.add(pad);
            return out;
        }

        boolean repeats() {
            Set<Object> seen = new HashSet<Object>();
            return cannon != null && !seen.add(cannon) || at.done.stream().anyMatch(press -> !seen.add(press.blocks));
        }

        boolean ends(BooleanSupplier over) {
            int left = Math.min(MOST_LEG, most.getAsInt() - at.keys.length);
            if (left < 1) {
                return true;
            }
            if (isFlight()) {
                turns++;
                flies(this, at, left);
                return pad.through || over.getAsBoolean();
            }
            StepClock clock = StepClock.after(FIRST_NANOS << turns);
            int enough = MOST_ARRIVALS << turns;
            arrived = 0;
            BooleanSupplier stops = () -> over.getAsBoolean() || arrived >= enough || clock.over();
            HopSearch hop = new HopSearch(scenes, true, at.worlds, at.player.copy(), HopGoal.stand(onto.min.x, onto.max.x, onto.min.z, onto.max.z, onto.min.y), stops, (keys, yaws, last) -> arrives(this, keys, yaws));
            hop.shorterThan(left);
            return hop.run(stops) && arrived < enough || ++turns == TURNS;
        }
    }

    private static final double PER_BLOCK = 4.0;
    private static final double PER_BLOCK_UP = 8.0;
    private static final double PER_PRESS = 2.0;
    private static final double LATER = 8.0;
    private static final double AGAIN = 2.0;
    private static final int[] UP = {0, 1, 0};
    private static final double TALL = 1.7999;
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
    private static final int WAYS = 16;
    private static final int[] HELD = {0, FastMovement.W | FastMovement.SPRINT, FastMovement.W | FastMovement.SPRINT | FastMovement.JUMP};
    private static final long FIRST_NANOS = 30_000_000L;

    private final HopScenes scenes;
    private final AABB region;
    private final IntSupplier most;
    private final Lands lands;
    private final List<PressedBlocks> cannons;
    private final Map<PistonMove, List<Pad>> pads = new IdentityHashMap<PistonMove, List<Pad>>();
    private final PriorityQueue<Shot> flights = new PriorityQueue<Shot>(Comparator.comparingDouble(Shot::due));
    private final Map<List<Object>, Line> lines = new LinkedHashMap<List<Object>, Line>();
    private final Pad end;
    private final Map<List<Object>, PressWay> launched = new HashMap<List<Object>, PressWay>();
    private long flown;
    private long searched;
    private int busy;

    PressCannons(PressWay start, RouteGoal goal, List<PressedBlocks> near, HopScenes scenes, IntSupplier most, Lands lands) {
        this.scenes = scenes;
        this.region = GoalArea.closed(goal.region(), start.player);
        this.end = new Pad(region, UP, false);
        this.most = most;
        this.lands = lands;
        this.cannons = near.stream().filter(PressCannons::launches).collect(Collectors.toList());
        cannons.forEach(cannon -> cannon.pistons.stream().filter(PistonMove::launches).forEach(piston -> pads.put(piston, pads(piston, start.settled()))));
        adds(start);
        thrown(start);
    }

    private void thrown(PressWay start) {
        for (int way = 0; way < WAYS && start.worlds[0].pushes().length > 0; way++) {
            for (int held : HELD) {
                int[] keys = new int[MovingBlock.STAGES];
                float[] yaws = new float[MovingBlock.STAGES];
                Arrays.fill(keys, held);
                Arrays.fill(yaws, start.player.yaw + way * 360.0F / WAYS);
                PressWay up = launch(start, keys, yaws, 0);
                if (up != null && isNew(true, up)) {
                    adds(up);
                }
            }
        }
    }

    static boolean launches(PressedBlocks press) {
        return press.pistons.stream().anyMatch(PistonMove::launches);
    }

    boolean helps() {
        return !cannons.isEmpty() || !launched.isEmpty();
    }

    void run(BooleanSupplier over) throws InterruptedException {
        for (Shot shot = next(over); shot != null; shot = next(over)) {
            boolean ends = true;
            long since = StepClock.nanos();
            try {
                ends = shot.ends(over);
            } finally {
                done(shot, ends, StepClock.nanos() - since);
            }
        }
    }

    private synchronized Shot next(BooleanSupplier over) throws InterruptedException {
        while (!over.getAsBoolean()) {
            Shot shot = polls();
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

    private Shot polls() {
        Line line = lines.values().stream().min(Comparator.comparingDouble(Line::due)).orElse(null);
        if (line == null || line.open.isEmpty() || !flights.isEmpty() && flown <= searched) {
            return flights.poll();
        }
        Shot shot = line.poll();
        shot.line = line;
        return shot;
    }

    private void opens(Shot shot) {
        if (shot.isFlight() && !shot.repeats()) {
            flights.add(shot);
        } else {
            lines.computeIfAbsent(shot.line(), key -> new Line()).open.add(shot);
        }
    }

    private synchronized void done(Shot shot, boolean ends, long nanos) {
        busy--;
        if (shot.line != null) {
            shot.line.nanos += nanos;
            searched += nanos;
        } else {
            flown += nanos;
        }
        if (!ends) {
            opens(shot);
        }
        notifyAll();
    }

    private synchronized void adds(PressWay at) {
        if (at.keys.length > 0) {
            opens(new Shot(at, null, end));
        }
        for (PressedBlocks cannon : cannons) {
            for (PistonMove piston : at.holds(cannon.button) ? new ArrayList<PistonMove>() : cannon.pistons) {
                if (piston.launches()) {
                    pads.get(piston).forEach(pad -> opens(new Shot(at, cannon, pad)));
                }
            }
        }
        notifyAll();
    }

    private static List<Pad> pads(PistonMove piston, FastWorld world) {
        int[] at = piston.head;
        int[] way = piston.way();
        if (way[1] != 0) {
            return Collections.singletonList(new Pad(new AABB(new Vec3dCore(at[0] - SIDE, at[1] + 1.0, at[2] - SIDE), new Vec3dCore(at[0] + 1.0 + SIDE, at[1] + 1.0, at[2] + 1.0 + SIDE)), way, false));
        }
        int[] cell = {at[0] + way[0], at[1], at[2] + way[2]};
        double[] low = {cell[0] - (way[0] > 0 ? -SIDE : SIDE), cell[1] - TALL, cell[2] - (way[2] > 0 ? -SIDE : SIDE)};
        double[] high = {cell[0] + 1.0 + (way[0] < 0 ? -SIDE : SIDE), cell[1] + 1.0, cell[2] + 1.0 + (way[2] < 0 ? -SIDE : SIDE)};
        List<Pad> out = new ArrayList<Pad>();
        out.add(new Pad(new AABB(new Vec3dCore(low[0], low[1], low[2]), new Vec3dCore(high[0], high[1], high[2])), way, true));
        floors(world, low, high).forEach((height, r) -> out.add(new Pad(new AABB(new Vec3dCore(r[0], height, r[2]), new Vec3dCore(r[1], height, r[3])), way, false)));
        return out;
    }

    private static Map<Double, double[]> floors(FastWorld world, double[] low, double[] high) {
        Map<Double, double[]> out = new LinkedHashMap<Double, double[]>();
        for (int x = (int) Math.floor(low[0] - SIDE); x <= (int) Math.floor(high[0] + SIDE); x++) {
            for (int y = (int) Math.floor(low[1]) - 1; y < high[1]; y++) {
                for (int z = (int) Math.floor(low[2] - SIDE); z <= (int) Math.floor(high[2] + SIDE); z++) {
                    BlockKind k = world.at(x, y, z);
                    for (int i = 0; i < k.boxCount * 6; i += 6) {
                        double top = y + k.boxes[i + 4];
                        double[] r = {Math.max(low[0], x + k.boxes[i] - SIDE), Math.min(high[0], x + k.boxes[i + 3] + SIDE), Math.max(low[2], z + k.boxes[i + 2] - SIDE), Math.min(high[2], z + k.boxes[i + 5] + SIDE)};
                        if (top > low[1] && top < high[1] && r[0] < r[1] && r[2] < r[3]) {
                            out.merge(top, r, (a, b) -> new double[]{Math.min(a[0], b[0]), Math.max(a[1], b[1]), Math.min(a[2], b[2]), Math.max(a[3], b[3])});
                        }
                    }
                }
            }
        }
        return out;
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
        for (PressFlights.Flight flight : PressFlights.onto(shot.onto, shot.pad.through, from, most)) {
            apart.merge(shot.cannon == null ? Collections.<Integer>emptyList() : shot.pad.state(flight.end), flight, (a, b) -> b.keys.length < a.keys.length ? b : a);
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
        for (Pad next : nexts(shot)) {
            int count = 0;
            for (int i = 0; i < all.size() && count < MOST_EACH; i++) {
                if (PressFlights.reaches(next.box, next.through, shot.pad.thrown(all.get(i).end), shot.at.settled())) {
                    out.add(all.get(i));
                    count++;
                }
            }
        }
        return out.isEmpty() ? all.subList(0, Math.min(MOST_EACH, all.size())) : out;
    }

    private List<Pad> nexts(Shot shot) {
        List<Pad> out = new ArrayList<Pad>(Collections.singletonList(end));
        for (PressedBlocks cannon : cannons) {
            if (cannon != shot.cannon) {
                cannon.pistons.stream().filter(PistonMove::launches).forEach(piston -> out.addAll(pads.get(piston)));
            }
        }
        return out;
    }

    private static List<Integer> state(FastPlayer p) {
        return Arrays.asList((int) Math.floor(p.posX / CELL), (int) Math.floor(p.posZ / CELL), (int) Math.round(p.motionX / SPEED), (int) Math.round(p.motionZ / SPEED));
    }

    private static List<Integer> flying(FastPlayer p) {
        List<Integer> out = new ArrayList<Integer>(state(p));
        out.add((int) Math.floor(p.posY / CELL));
        out.add((int) Math.round(p.motionY / SPEED));
        return out;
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
            if (up != null && up.clear && up.isSeen() && isNew(shot.pad.way[1] == 0, up)) {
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

    private synchronized boolean isNew(boolean flies, PressWay up) {
        List<Object> key = new ArrayList<Object>(flies ? flying(up.player) : state(up.player));
        key.add(Arrays.stream(last(up)).boxed().collect(Collectors.toList()));
        PressWay known = launched.get(key);
        if (known != null && known.keys.length <= up.keys.length) {
            return false;
        }
        launched.put(key, up);
        return true;
    }

    private static int[] last(PressWay way) {
        return way.presses() == 0 ? new int[0] : way.done.get(way.presses() - 1).blocks.button;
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
