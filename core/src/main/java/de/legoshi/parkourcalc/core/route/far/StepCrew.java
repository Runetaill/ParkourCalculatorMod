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
        List<Thread> beside = helps(takes, Math.min(hands(), count / EACH));
        takes.run();
        waits(beside);
        if (!beside.isEmpty()) {
            task.over();
        }
    }

    List<Thread> helps(Runnable work) {
        return helps(work, hands());
    }

    private List<Thread> helps(Runnable work, int hands) {
        List<Thread> out = new ArrayList<Thread>();
        for (int i = hands; i > 1; i--) {
            out.add(task.beside(() -> {
                try (RouteTimes.Span span = RouteTimes.span("helps with the map")) {
                    work.run();
                }
            }));
        }
        return out;
    }

    void waits(List<Thread> helpers) {
        boolean interrupted = false;
        for (int i = 0; i < helpers.size(); ) {
            try {
                helpers.get(i).join();
                i++;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
