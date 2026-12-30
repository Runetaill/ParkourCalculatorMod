package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class StepRoom {

    private static final int MOST_RESTS = 8;
    private static final long LOOK_NANOS = 1_000_000_000L;
    private static final long PEEK_NANOS = 20_000_000L;
    private static final long PAUSED_NANOS = 3L * LOOK_NANOS;
    private static final double CHOKED = 0.5;
    private static final double TIGHT = 0.25;
    private static final double LOOSE = 0.08;
    private static final double FULL = 0.8;
    private static final double ROOMY = 0.65;
    private static final int LEAST_SHARE = 4;
    private static final int GROWS = 8;

    private final HeapFloor heap = new HeapFloor();
    private final Map<Thread, StepTrial> running = new HashMap<Thread, StepTrial>();
    private final int workers;
    private int crew;
    private int rests = MOST_RESTS;
    private long lookedAt = System.nanoTime();
    private volatile long peeks = lookedAt;
    private long cleaned = HeapFloor.cleaning();

    StepRoom(int workers) {
        this.workers = workers;
        this.crew = workers;
    }

    synchronized int crew() {
        looks();
        return crew;
    }

    synchronized int rests() {
        looks();
        return rests;
    }

    synchronized void enters(StepTrial trial) {
        running.put(Thread.currentThread(), trial);
    }

    synchronized void leaves() {
        running.remove(Thread.currentThread());
    }

    void looks() {
        long now = System.nanoTime();
        if (now - peeks >= 0L) {
            peeks = now + PEEK_NANOS;
            looks(now);
        }
    }

    private synchronized void looks(long now) {
        double full = heap.share();
        if (now - lookedAt < LOOK_NANOS) {
            return;
        }
        long total = HeapFloor.cleaning();
        int before = crew;
        double share = now - lookedAt > PAUSED_NANOS ? 0.0 : (total - cleaned) * 1.0e6 / (now - lookedAt);
        if (share > CHOKED && full > ROOMY) {
            rests = 0;
            crew = Math.max(Math.max(1, workers / LEAST_SHARE), Math.min(crew, running.size()) / 2);
            drops(running.size() - crew);
        } else if (share > TIGHT && full > ROOMY && rests > 0) {
            rests /= 2;
        } else if (share > TIGHT && full > ROOMY) {
            crew = Math.max(1, crew * 3 / 4);
        } else if (share < LOOSE && crew < workers) {
            crew = Math.min(workers, crew + Math.max(1, workers / GROWS));
            rests = full > FULL ? rests / 2 : rests;
        } else if (full > FULL) {
            rests = Math.max(Math.min(1, rests), rests / 2);
        } else if (full < ROOMY && crew < workers) {
            crew = Math.min(workers, crew + Math.max(1, workers / GROWS));
        } else if (share < LOOSE && full < ROOMY) {
            rests = Math.min(MOST_RESTS, Math.max(1, rests * 2));
        }
        if (crew != before && RouteWhy.on()) {
            RouteWhy.says("MEMORY %d of %d threads work, %.2f of the heap in use, cleaning %.2f of the time", crew, workers, full, share);
        }
        cleaned = total;
        lookedAt = now;
    }

    private void drops(int count) {
        List<StepTrial> longest = new ArrayList<StepTrial>(running.values());
        longest.sort(Comparator.comparingLong(StepTrial::spent).reversed());
        for (int i = 0; i < count; i++) {
            longest.get(i).drops();
        }
    }
}
