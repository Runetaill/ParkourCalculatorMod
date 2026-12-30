package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.function.BooleanSupplier;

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
    private BooleanSupplier elsewhere = () -> false;

    StepWider(RouteEngine.Task task, Maker maker) {
        this.task = task;
        this.maker = maker;
    }

    void leavesWidest(BooleanSupplier builds) {
        elsewhere = builds;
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
        while (scope.tight() && scope.wider() != null) {
            scope = scope.wider();
        }
        StepBoard next = scope == now.map.scope ? null : maker.board(task, scope, null);
        if (next != null) {
            next.takesOver(now);
            now = next;
        }
        return now;
    }

    void looks() {
        for (StepScope scope = now.map.scope.wider(now.map.leads()); scope != null && !(now.map.leads() && scope.everywhere()); scope = scope.wider(now.map.leads())) {
            while (!now.stuck() || now.road != null && now.road.isWhole() && !now.road.over() || scope.everywhere() && elsewhere.getAsBoolean()) {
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
