package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.HeapFloor;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

final class HopCrowd {

    private static final long MOST = Runtime.getRuntime().maxMemory() / 8_000L;
    private static final HopCrowd ALL = new HopCrowd(MOST);

    private final long most;
    private final AtomicLong nodes = new AtomicLong();
    private final AtomicInteger searches = new AtomicInteger();

    HopCrowd(long most) {
        this.most = most;
    }

    static Member member() {
        return ALL.joins();
    }

    Member joins() {
        return new Member();
    }

    final class Member {
        private long counted;
        private boolean runs;

        synchronized void runs(boolean runs) {
            if (this.runs != runs) {
                this.runs = runs;
                searches.addAndGet(runs ? 1 : -1);
                nodes.addAndGet(-counted);
                counted = 0L;
            }
        }

        synchronized boolean isTooLarge(long mine) {
            if (!runs) {
                return false;
            }
            long all = nodes.addAndGet(mine - counted);
            counted = mine;
            return all > HeapFloor.room(most) && mine >= all / searches.get();
        }
    }
}
