package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;

final class StepCrew {

    static final StepCrew ALONE = new StepCrew(null);

    private static final int EACH = 4;

    private final RouteEngine.Task task;

    StepCrew(RouteEngine.Task task) {
        this.task = task;
    }

    int hands() {
        return task == null ? 1 : Math.max(1, Math.min(task.threads, task.hands()));
    }

    void each(int count, IntConsumer work) {
        AtomicInteger next = new AtomicInteger();
        Runnable takes = () -> {
            for (int i = next.getAndIncrement(); i < count; i = next.getAndIncrement()) {
                work.accept(i);
            }
        };
        List<Thread> beside = new ArrayList<Thread>();
        for (int i = Math.min(hands(), count / EACH); i > 1; i--) {
            beside.add(task.beside(() -> {
                try (RouteTimes.Span span = RouteTimes.span("helps with the map")) {
                    takes.run();
                }
            }));
        }
        takes.run();
        for (Thread thread : beside) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }
}
