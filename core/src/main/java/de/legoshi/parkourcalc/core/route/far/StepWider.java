package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.RouteEngine;

final class StepWider {

    private static final long LOOK_MILLIS = 50L;

    interface Maker {
        StepBoard board(RouteEngine.Task task, StepScope scope, StepLand than);
    }

    private final RouteEngine.Task task;
    private final Maker maker;
    private volatile StepBoard now;
    private volatile StepBoard wider;
    private volatile boolean over;

    StepWider(RouteEngine.Task task, Maker maker) {
        this.task = task;
        this.maker = maker;
    }

    StepBoard next(StepBoard old) {
        StepBoard next = old == null ? maker.board(task.until(() -> wider != null), StepScope.FIRST, null) : wider;
        if (old != null && next != null) {
            next.takesOver(old);
        }
        wider = null;
        over = false;
        now = next;
        return next;
    }

    void looks() {
        for (StepScope scope = now.widens ? now.map.scope.widest() : now.map.scope.wider(); scope != null; scope = scope.wider()) {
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
            StepBoard next = over ? null : maker.board(task.until(() -> over || wider != null), scope, now.map);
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
