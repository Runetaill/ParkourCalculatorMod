package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;

public final class WildWaves {

    private static final double ROUND = 1.0e4;
    private static final int MOST_TICKS = 60;

    private final WildCard.Asks asks;
    private final SplittableRandom random;
    private final Deque<WildWave> idle = new ArrayDeque<WildWave>();
    private Map<List<Object>, WildWave.Stretch> known = new HashMap<List<Object>, WildWave.Stretch>();
    private List<WildWave.Stretch> stretches = new ArrayList<WildWave.Stretch>();
    private WildCourse course;

    public WildWaves(WildCard.Asks asks, long seed) {
        this.asks = asks;
        random = new SplittableRandom(seed);
    }

    public boolean step() {
        WildCourse now = asks.course();
        if (now == null) {
            return false;
        }
        WildWave.Stretch stretch;
        WildWave wave;
        int index;
        synchronized (this) {
            if (now != course) {
                reads(now);
            }
            stretch = next();
            if (stretch == null) {
                return false;
            }
            stretch.played = true;
            index = stretch.index;
            wave = idle.isEmpty() ? new WildWave(now.world, random.split()) : idle.pop();
        }
        List<WildCard.Find> finds = new ArrayList<WildCard.Find>();
        wave.plays(stretch, (keys, yaws) -> finds.add(new WildCard.Find(index, keys, yaws, wave.off(stretch, keys, yaws))) && false);
        synchronized (this) {
            stretch.rounds++;
            stretch.played = false;
            idle.push(wave);
        }
        if (!finds.isEmpty()) {
            asks.finds(now, finds);
        }
        return true;
    }

    public synchronized int rounds() {
        int least = Integer.MAX_VALUE;
        for (WildWave.Stretch stretch : stretches) {
            least = Math.min(least, stretch.rounds);
        }
        return least;
    }

    private WildWave.Stretch next() {
        WildWave.Stretch first = null;
        for (WildWave.Stretch stretch : stretches) {
            if (!stretch.played && (first == null || stretch.rounds < first.rounds || stretch.rounds == first.rounds && stretch.size < first.size)) {
                first = stretch;
            }
        }
        return first;
    }

    private void reads(WildCourse now) {
        Map<List<Object>, WildWave.Stretch> next = new HashMap<List<Object>, WildWave.Stretch>();
        stretches = new ArrayList<WildWave.Stretch>();
        for (int i = 0; i < now.windows.size(); i++) {
            WildCourse.Window window = now.windows.get(i);
            if (window.to - window.from < 2 || window.to - window.from > MOST_TICKS) {
                continue;
            }
            List<Object> name = name(now, window);
            WildWave.Stretch stretch = new WildWave.Stretch(now, i);
            if (known.containsKey(name)) {
                stretch.rounds = known.get(name).rounds;
            }
            next.put(name, stretch);
            stretches.add(stretch);
        }
        known = next;
        course = now;
    }

    private static List<Object> name(WildCourse course, WildCourse.Window window) {
        FastPlayer p = course.states[window.from];
        return Arrays.<Object>asList(window.to - window.from, round(p.posX), round(p.posY), round(p.posZ), round(p.motionX), round(p.motionZ), Arrays.hashCode(Arrays.copyOfRange(course.keys, window.from, window.to)));
    }

    private static long round(double value) {
        return Math.round(value * ROUND);
    }
}
