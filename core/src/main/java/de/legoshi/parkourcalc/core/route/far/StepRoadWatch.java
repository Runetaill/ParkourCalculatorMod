package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.Arrays;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;

final class StepRoadWatch {

    private static final long LOOKS_NANOS = 1_000_000_000L;
    private static final long STANDS_NANOS = 5_000_000_000L;
    private static final int MOST_TOLD = 3;
    private static final int MOST_LINES = 25;
    private static final String OWN = "de.legoshi.parkourcalc";

    private final BooleanSupplier over;
    private volatile long turned = System.nanoTime();

    StepRoadWatch(BooleanSupplier over) {
        this.over = over;
    }

    void begins() {
        if (!RouteWhy.on()) {
            return;
        }
        turned = System.nanoTime();
        Thread out = new Thread(this::watches, "pkc-route-watch");
        out.setDaemon(true);
        out.start();
    }

    void turns() {
        turned = System.nanoTime();
    }

    private void watches() {
        for (int told = 0; !over.getAsBoolean() && told < MOST_TOLD; ) {
            LockSupport.parkNanos(LOOKS_NANOS);
            long stands = System.nanoTime() - turned;
            if (stands > STANDS_NANOS * (told + 1)) {
                told++;
                RouteWhy.says("ROAD STANDS STILL for %.1f s", stands / 1.0e9);
                tells();
            }
        }
    }

    private static void tells() {
        for (ThreadInfo info : ManagementFactory.getThreadMXBean().dumpAllThreads(true, false)) {
            boolean own = Arrays.stream(info.getStackTrace()).anyMatch(at -> at.getClassName().startsWith(OWN) && !at.getClassName().endsWith("StepRoadWatch"));
            if (!own) {
                continue;
            }
            RouteWhy.says("ROAD THREAD %s %s waits for %s held by %s", info.getThreadName(), info.getThreadState(), info.getLockName(), info.getLockOwnerName());
            Arrays.stream(info.getStackTrace()).limit(MOST_LINES).forEach(at -> RouteWhy.says("  AT %s", at));
        }
    }
}
