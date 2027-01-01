package de.legoshi.parkourcalc.core.route.model;

import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

public final class Skips {

    private static final int MOST = 1000;
    private static final int MOST_TOLD = 5;

    private final AtomicInteger skipped = new AtomicInteger();

    public void adds(RuntimeException e) {
        int now = skipped.incrementAndGet();
        if (e instanceof CancellationException || now > MOST) {
            throw e;
        }
        if (now <= MOST_TOLD) {
            System.out.println("[PKC-ROUTE] one try failed, the search goes on without it");
            e.printStackTrace();
        }
    }
}
