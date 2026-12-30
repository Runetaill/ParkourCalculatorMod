package de.legoshi.parkourcalc.core.route.model;

import com.sun.management.GcInfo;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.util.ArrayList;
import java.util.Arrays;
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
    private static final double STRAINED = 0.2;
    private static final long EASES_AFTER_NANOS = 10_000_000_000L;
    private static final int MOST_CHOKED = 2;
    private static final int MOST_EASED = 4;
    private static final double ROOMY = 0.5;
    private static final double UNCLEANED = 0.6;
    private static final double SUSPECT = 0.82;
    private static final int WINDOWS = 3;
    private static final com.sun.management.GarbageCollectorMXBean FULLY = fully();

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
    private boolean strained;
    private long easedAt = since;
    private double share;
    private final double[] lately = new double[WINDOWS];
    private int windows;

    public synchronized double share() {
        Runtime runtime = Runtime.getRuntime();
        long now = System.nanoTime();
        least = Math.min(least, runtime.totalMemory() - runtime.freeMemory());
        if (now - since >= WINDOW_NANOS) {
            long total = cleaning();
            lately[windows++ % WINDOWS] = (double) least / runtime.maxMemory();
            share = suspects(share(least, held(), runtime.maxMemory()), lately);
            double cleaning = (total - cleaned) * 1.0e6 / (now - since);
            choked = share > FULL && cleaning > CHOKED ? choked + 1 : 0;
            strained = share > TIGHT && cleaning > STRAINED && now - easedAt > EASES_AFTER_NANOS;
            eased = share < ROOMY ? 0 : eased;
            cleaned = total;
            least = Long.MAX_VALUE;
            since = now;
        }
        return share;
    }

    static double suspects(double share, double... lately) {
        return Arrays.stream(lately).min().orElse(0.0) > TIGHT ? Math.max(share, SUSPECT) : share;
    }

    static double share(long least, long held, long most) {
        double used = (double) least / most;
        return held < 0L ? used : Math.min(used, held == 0L ? UNCLEANED : (double) held / most);
    }

    private static long held() {
        GcInfo last = FULLY == null ? null : FULLY.getLastGcInfo();
        return FULLY == null ? -1L : last == null ? 0L : last.getMemoryUsageAfterGc().values().stream().mapToLong(MemoryUsage::getUsed).sum();
    }

    private static com.sun.management.GarbageCollectorMXBean fully() {
        return ManagementFactory.getGarbageCollectorMXBeans().stream().filter(bean -> bean instanceof com.sun.management.GarbageCollectorMXBean && (bean.getName().contains("Old") || bean.getName().contains("MarkSweep")))
                .map(bean -> (com.sun.management.GarbageCollectorMXBean) bean).findFirst().orElse(null);
    }

    public static long room(long most) {
        return tight ? most / TIGHT_SHARE : most;
    }

    public synchronized boolean isFull() {
        tight = share() > TIGHT;
        boolean chokes = choked >= MOST_CHOKED;
        if (chokes && ++eased > MOST_EASED) {
            return true;
        }
        if (chokes || strained) {
            choked = 0;
            strained = false;
            easedAt = System.nanoTime();
            RouteWhy.says("MEMORY %.2f of the heap in use, kept arrivals and paused jumps are thrown away", share);
            eases();
        }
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
