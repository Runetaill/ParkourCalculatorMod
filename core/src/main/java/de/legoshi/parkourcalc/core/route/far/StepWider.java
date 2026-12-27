package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.RouteEngine;

final class StepWider {

    private static final long LOOK_MILLIS = 50L;

    private final RouteEngine.Task task;
    private final RouteEngine.Found found;
    private volatile StepBoard now;
    private volatile StepBoard wider;
    private volatile boolean over;

    StepWider(RouteEngine.Task task, RouteEngine.Found found) {
        this.task = task;
        this.found = found;
    }

    StepBoard next(StepBoard old) {
        StepBoard next = old == null ? RouteSteps.board(task.until(() -> wider != null), found) : wider;
        if (old != null && next != null) {
            next.takesOver(old);
        }
        wider = null;
        over = false;
        now = next;
        return next;
    }

    void looks() {
        for (StepScope scope = now.map.scope.wider(); scope != null; scope = scope.wider()) {
            while (!now.stuck()) {
                if (over || task.over()) {
                    return;
                }
                try {
                    Thread.sleep(LOOK_MILLIS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            StepBoard next = over ? null : RouteSteps.board(task.until(() -> over || wider != null), found, scope, now.map);
            if (over) {
                return;
            }
            if (next != null) {
                wider = next;
                return;
            }
        }
    }

    void ends(Thread looks) {
        over = wider == null;
        try {
            looks.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
