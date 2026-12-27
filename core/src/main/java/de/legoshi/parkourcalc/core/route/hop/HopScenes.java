package de.legoshi.parkourcalc.core.route.hop;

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
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class HopScenes {

    private static final double WIDE = 6.0;
    private static final double DEEP = 3.0;
    private static final int GRID = 2;
    private static final double BESIDE = 2.0;
    private static final int LEAST_SHARE = 6;
    private static final int MOST = 400;
    private static final int MOST_LEAPS = 2000;
    private static final double NOWHERE = -1000.0;

    private final AtomicInteger made = new AtomicInteger();
    private final Map<Object, Integer> ids = new ConcurrentHashMap<Object, Integer>();
    private final AtomicInteger next = new AtomicInteger();
    private final AtomicInteger timing = new AtomicInteger();
    private volatile boolean shared;
    private final Map<Object, List<HopScene>> scenes = recent(MOST);
    private final Map<Object, HopGuide> guides = recent(MOST);
    private final Map<Object, Map<Object, Integer>> leaps = Collections.synchronizedMap(HopScenes.<Map<Object, Integer>>recent(MOST_LEAPS));

    private final Map<Object, HopGuide> maps = new ConcurrentHashMap<Object, HopGuide>();
    private FastWorld ground;
    private int[] lowest;
    private int[] highest;
    private HopScene whole;
    private volatile boolean mapped = true;

    private static <T> Map<Object, T> recent(int most) {
        return new LinkedHashMap<Object, T>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Object, T> eldest) {
                return size() > most;
            }
        };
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

    public void covers(FastWorld world, FastPlayer[] way) {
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
        ground = world;
        lowest = low;
        highest = high;
        mapped = false;
        Thread maker = new Thread(() -> maps(way[0].copy()), "pkc-route-map");
        maker.setDaemon(true);
        maker.start();
    }

    private void maps(FastPlayer first) {
        double jump = Movement189.jumpMotion(first.jumpBoost);
        double run = Movement189.sprintSpeed(first.speed, first.slowness);
        first.posY = NOWHERE;
        whole = new HopScene(this, made.getAndIncrement(), ground, lowest, highest, first);
        map(jump, run, HopRunup.PAST);
        map(jump, run, 0.0);
        mapped = true;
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
        List<Integer> place = Arrays.asList(low[0], low[1], low[2], high[0], high[1], high[2]);
        List<HopScene> all = new ArrayList<HopScene>();
        HopScene shared = Arrays.stream(worlds).allMatch(world -> world == ground) ? region(low, high, start) : null;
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
        boolean mapped = all.size() == 1 && all.get(0) == whole;
        if (mapped) {
            key.addAll(Arrays.<Object>asList(place, within, Math.floor(start.posX), Math.floor(start.posZ)));
        }
        HopGuide out;
        synchronized (guides) {
            out = guides.get(key);
        }
        if (out == null) {
            out = mapped ? new HopGuide(map(jump, run, past), whole, goal, start, low, high, within) : new HopGuide(leaps, all, next.get(), goal, jump, run, high[1], start.motionY, past);
            synchronized (guides) {
                guides.put(key, out);
                shrinks(guides);
            }
        }
        return new HopGuide(out);
    }

    private static int even(double at) {
        return Math.floorDiv((int) Math.floor(at), GRID) * GRID;
    }

    private HopGuide map(double jump, double run, double past) {
        return maps.computeIfAbsent(Arrays.<Object>asList(jump, run, past), key -> new HopGuide(leaps, Collections.singletonList(whole), next.get(), HopGoal.NOWHERE, jump, run, highest[1], 0.0, past));
    }

    private HopScene region(int[] low, int[] high, FastPlayer start) {
        if (!mapped) {
            return null;
        }
        for (int axis = 0; axis < 3; axis++) {
            if (low[axis] < lowest[axis] || high[axis] > highest[axis]) {
                return null;
            }
        }
        return whole.around(start) ? null : whole;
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
