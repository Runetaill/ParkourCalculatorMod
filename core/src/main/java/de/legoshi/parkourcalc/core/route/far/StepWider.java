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

    StepBoard now() {
        return now;
    }

    boolean begins() {
        now = maker.board(task.until(() -> wider != null), StepScope.FIRST, null);
        return now != null;
    }

    boolean goesOn() {
        if (wider == null) {
            return false;
        }
        wider.takesOver(now);
        now = wider;
        wider = null;
        over = false;
        return true;
    }

    StepBoard widest() {
        StepScope scope = now.map.scope;
        while (scope.wider() != null && !(scope.wider().everything() && now.map.leads())) {
            scope = scope.wider();
        }
        StepBoard next = scope == now.map.scope ? null : maker.board(task, scope, null);
        now = next == null ? now : next;
        return now;
    }

    void looks() {
        for (StepScope scope = now.map.scope.wider(); scope != null; scope = scope.wider()) {
            if (scope.everything() && now.map.leads()) {
                return;
            }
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
