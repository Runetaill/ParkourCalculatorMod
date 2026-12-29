package de.legoshi.parkourcalc.core.route.model;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;

public final class HeapFloor {

    private static final long WINDOW_NANOS = 2_000_000_000L;
    private static final double FULL = 0.85;
    private static final double TIGHT = 0.8;
    private static final int TIGHT_SHARE = 4;
    private static final double CHOKED = 0.5;
    private static final int MOST_CHOKED = 2;
    private static final int MOST_EASED = 4;
    private static final double ROOMY = 0.5;

    public interface Eased {
        void eases();
    }

    private static final Set<Eased> EASED = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<Eased, Boolean>()));
    private static volatile boolean tight;

    private long since = System.nanoTime();
    private long least = Long.MAX_VALUE;
    private long cleaned = cleaning();
    private int choked;
    private int eased;
    private double share;

    public synchronized double share() {
        Runtime runtime = Runtime.getRuntime();
        long now = System.nanoTime();
        least = Math.min(least, runtime.totalMemory() - runtime.freeMemory());
        if (now - since >= WINDOW_NANOS) {
            long total = cleaning();
            share = (double) least / runtime.maxMemory();
            choked = share > FULL && (total - cleaned) * 1.0e6 > CHOKED * (now - since) ? choked + 1 : 0;
            eased = share < ROOMY ? 0 : eased;
            cleaned = total;
            least = Long.MAX_VALUE;
            since = now;
        }
        return share;
    }

    public static long room(long most) {
        return tight ? most / TIGHT_SHARE : most;
    }

    public synchronized boolean isFull() {
        tight = share() > TIGHT;
        if (choked < MOST_CHOKED) {
            return false;
        }
        if (++eased > MOST_EASED) {
            return true;
        }
        choked = 0;
        eases();
        return false;
    }

    public static void eases(Eased one) {
        EASED.add(one);
    }

    public static long share(long most, Eased one) {
        synchronized (EASED) {
            return room(most) / Math.max(1L, EASED.stream().filter(other -> other.getClass() == one.getClass()).count());
        }
    }

    private static void eases() {
        List<Eased> all;
        synchronized (EASED) {
            all = new ArrayList<Eased>(EASED);
        }
        all.forEach(Eased::eases);
    }

    public static long cleaning() {
        long out = 0L;
        for (GarbageCollectorMXBean bean : ManagementFactory.getGarbageCollectorMXBeans()) {
            out += Math.max(0L, bean.getCollectionTime());
        }
        return out;
    }
}
