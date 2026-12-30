package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

public final class HopScenes implements HeapFloor.Eased {

    private static final double WIDE = 6.0;
    private static final double DEEP = 3.0;
    private static final int GRID = 2;
    private static final int FALL = 12;
    private static final double BESIDE = 2.0;
    private static final int WIDEST = 4;
    private static final int LEAST_SHARE = 6;
    private static final int MOST = 400;
    private static final int MOST_LEAPS = 2000;
    private static final double NOWHERE = -1000.0;

    final HopJoins joins = new HopJoins();
    private final AtomicInteger made = new AtomicInteger();
    private final Map<Object, Integer> ids = new ConcurrentHashMap<Object, Integer>();
    private final AtomicInteger next = new AtomicInteger();
    private final AtomicInteger timing = new AtomicInteger();
    private volatile boolean shared;
    private final Map<Object, List<HopScene>> scenes = recent(MOST);
    private final Map<Object, HopGuide> guides = recent(MOST);
    private final Map<Object, Integer> pits = recent(MOST);
    private final Map<Object, Map<Object, Integer>> leaps = Collections.synchronizedMap(HopScenes.<Map<Object, Integer>>recent(MOST_LEAPS));

    final int widest;
    final boolean seesRare;
    private volatile Cover cover;
    private volatile BooleanSupplier over = () -> false;

    public static final class Ended extends CancellationException {
    }

    private final class Cover {
        private final Map<Object, HopGuide> maps = new ConcurrentHashMap<Object, HopGuide>();
        private final FastWorld world;
        private final int[] low;
        private final int[] high;
        private volatile HopScene whole;

        private Cover(FastWorld world, int[] low, int[] high) {
            this.world = world;
            this.low = low;
            this.high = high;
        }

        private void maps(FastPlayer first) {
            double jump = Movement189.jumpMotion(first.jumpBoost);
            double run = Movement189.sprintSpeed(first.speed, first.slowness);
            first.posY = NOWHERE;
            HopScene scene = new HopScene(HopScenes.this, made.getAndIncrement(), world, low, high, first);
            map(scene, jump, run, HopRunup.PAST);
            map(scene, jump, run, 0.0);
            whole = scene;
        }

        private HopGuide map(HopScene scene, double jump, double run, double past) {
            return maps.computeIfAbsent(Arrays.<Object>asList(jump, run, past), key -> new HopGuide(leaps, Collections.singletonList(scene), next.get(), HopGoal.NOWHERE, jump, run, high[1], 0.0, past, HopScenes.this::goesOn));
        }

        private boolean holds(int[] least, int[] most) {
            boolean out = true;
            for (int axis = 0; axis < 3; axis++) {
                out &= least[axis] >= low[axis] && most[axis] <= high[axis];
            }
            return out;
        }

        private HopScene region(FastWorld[] worlds, int[] least, int[] most, FastPlayer start) {
            HopScene scene = whole;
            return scene != null && Arrays.stream(worlds).allMatch(some -> some == world) && holds(least, most) && !scene.around(start) ? scene : null;
        }
    }

    public HopScenes() {
        this(WIDEST, true);
    }

    private HopScenes(int widest, boolean seesRare) {
        this.widest = widest;
        this.seesRare = seesRare;
        HeapFloor.eases(this);
    }

    public static HopScenes withClicks() {
        return new HopScenes(WIDEST, false);
    }

    public static HopScenes narrow() {
        return new HopScenes(1, true);
    }

    private static <T> Map<Object, T> recent(int most) {
        return new LinkedHashMap<Object, T>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Object, T> eldest) {
                return size() > most;
            }
        };
    }

    public synchronized void forgets() {
        eases();
    }

    @Override
    public void eases() {
        synchronized (scenes) {
            scenes.clear();
        }
        synchronized (guides) {
            guides.clear();
        }
        leaps.clear();
        joins.forgets();
    }

    public void until(BooleanSupplier over) {
        this.over = over;
    }

    private void goesOn() {
        if (over.getAsBoolean()) {
            throw new Ended();
        }
    }

    public void shares(boolean shared) {
        this.shared = shared;
    }

    public boolean isShared() {
        return shared;
    }

    void times(int more) {
        timing.addAndGet(more);
    }

    long room(long most) {
        return HeapFloor.room(shared ? Math.max(most / LEAST_SHARE, most / Math.max(1, timing.get())) : most);
    }

    private static void shrinks(Map<?, ?> known) {
        Iterator<?> eldest = known.values().iterator();
        for (long over = known.size() - HeapFloor.room(MOST); over > 0; over--) {
            eldest.next();
            eldest.remove();
        }
    }

    public synchronized void covers(FastWorld world, FastPlayer[] way) {
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (FastPlayer p : way) {
            double[] at = {p.posX, p.posY, p.posZ};
            for (int axis = 0; axis < 3; axis++) {
                double around = axis == 1 ? DEEP : WIDE + GRID;
                low[axis] = Math.min(low[axis], (int) Math.floor(at[axis] - around) - 1);
                high[axis] = Math.max(high[axis], (int) Math.floor(at[axis] + around) + GRID + 1);
            }
        }
        if (cover != null && cover.world == world && cover.holds(low, high)) {
            return;
        }
        Cover next = new Cover(world, low, high);
        cover = next;
        Thread maker = new Thread(() -> next.maps(way[0].copy()), "pkc-route-map");
        maker.setDaemon(true);
        maker.start();
    }

    HopScene around(FastWorld world, int[] low, int[] high, FastPlayer start) {
        Cover around = cover;
        HopScene shared = around == null ? null : around.region(new FastWorld[]{world}, low, high, start);
        return shared != null ? shared : apart(world, low, high, start);
    }

    HopScene apart(FastWorld world, int[] low, int[] high, FastPlayer start) {
        return new HopScene(this, made.getAndIncrement(), world, low, high, start);
    }

    int id(Object place) {
        return ids.computeIfAbsent(place, key -> next.getAndIncrement());
    }

    HopGuide guide(FastWorld[] worlds, FastPlayer start, HopGoal goal, Map<FastWorld, HopScene> used, int times, double past) {
        return guide(worlds, start, goal, used, times, past, HopSearch.MOST, null);
    }

    HopGuide guide(FastWorld[] worlds, FastPlayer start, HopGoal goal, Map<FastWorld, HopScene> used, int times, double past, int within, double[] reach) {
        double wide = times * WIDE;
        double deep = times * DEEP;
        int[] low = {even(Math.min(start.posX, goal.box[0]) - wide), (int) Math.floor(Math.min(start.posY, goal.height) - times * deep), even(Math.min(start.posZ, goal.box[2]) - wide)};
        int[] high = {even(Math.max(start.posX, goal.box[1]) + wide) + GRID, (int) Math.floor(Math.max(start.posY, goal.height) + deep), even(Math.max(start.posZ, goal.box[3]) + wide) + GRID};
        for (int axis = 0; axis < 3 && reach != null; axis++) {
            low[axis] = Math.min(low[axis], even(reach[2 * axis] - BESIDE));
            high[axis] = Math.max(high[axis], even(reach[2 * axis + 1] + BESIDE) + GRID);
        }
        low[1] = seesRare ? bounces(worlds, low, high) : low[1];
        List<Integer> place = Arrays.asList(low[0], low[1], low[2], high[0], high[1], high[2]);
        List<HopScene> all = new ArrayList<HopScene>();
        Cover around = cover;
        HopScene shared = around == null ? null : around.region(worlds, low, high, start);
        for (FastWorld world : worlds) {
            HopScene scene = used.containsKey(world) ? used.get(world) : shared != null ? shared : scene(place, world, low, high, start);
            used.put(world, scene);
            if (!all.contains(scene)) {
                all.add(scene);
            }
        }
        double jump = Movement189.jumpMotion(start.jumpBoost);
        double run = Movement189.sprintSpeed(start.speed, start.slowness);
        all.sort((a, b) -> Integer.compare(a.id, b.id));
        List<Object> key = new ArrayList<Object>(all);
        key.addAll(Arrays.<Object>asList(goal.climbs, goal.swims, goal.height, goal.rises, Arrays.toString(goal.box), jump, run, past, all.stream().anyMatch(HopScene::bounces) ? start.motionY : 0.0));
        boolean mapped = shared != null && all.size() == 1 && all.get(0) == shared;
        if (mapped) {
            key.addAll(Arrays.<Object>asList(place, within, Math.floor(start.posX), Math.floor(start.posZ)));
        }
        HopGuide out;
        synchronized (guides) {
            out = guides.get(key);
        }
        if (out == null) {
            out = mapped ? new HopGuide(around.map(shared, jump, run, past), goal, start, low, high, within) : new HopGuide(leaps, all, next.get(), goal, jump, run, high[1], start.motionY, past, this::goesOn);
            synchronized (guides) {
                guides.put(key, out);
                shrinks(guides);
            }
        }
        return new HopGuide(out);
    }

    private int bounces(FastWorld[] worlds, int[] low, int[] high) {
        List<Object> key = Arrays.<Object>asList(worlds[0], low[0], low[1], low[2], high[0], high[2]);
        Integer known;
        synchronized (pits) {
            known = pits.get(key);
        }
        if (known == null) {
            known = pit(worlds[0], low, high);
            synchronized (pits) {
                pits.put(key, known);
                shrinks(pits);
            }
        }
        return known;
    }

    private static int pit(FastWorld world, int[] low, int[] high) {
        for (int y = low[1] - FALL; y < low[1]; y++) {
            for (int x = low[0]; x <= high[0]; x++) {
                for (int z = low[2]; z <= high[2]; z++) {
                    if (world.at(x, y, z).has(BlockKind.SLIME)) {
                        return y - 1;
                    }
                }
            }
        }
        return low[1];
    }

    private static int even(double at) {
        return Math.floorDiv((int) Math.floor(at), GRID) * GRID;
    }

    private HopScene scene(List<Integer> place, FastWorld world, int[] low, int[] high, FastPlayer start) {
        List<HopScene> known;
        synchronized (scenes) {
            known = new ArrayList<HopScene>(scenes.computeIfAbsent(place, key -> new ArrayList<HopScene>()));
        }
        for (HopScene scene : known) {
            if (scene.shows(world) && !scene.around(start)) {
                return scene;
            }
        }
        HopScene out = new HopScene(this, made.getAndIncrement(), world, low, high, start);
        synchronized (scenes) {
            if (!out.opened) {
                scenes.computeIfAbsent(place, key -> new ArrayList<HopScene>()).add(out);
                shrinks(scenes);
            }
        }
        return out;
    }
}
