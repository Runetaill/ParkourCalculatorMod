package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.LockSupport;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RowsCutTest {

    private static final long SLOW_NANOS = 700_000_000L;
    private static final long MOST_NANOS = 10_000_000_000L;

    @Test
    public void nothingIsSettledWhileAPieceIsStillSearched() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(30)};
        FastSimulator game = new FastSimulator(Movement189.on(worlds[0]));
        game.setStartPosition(new Vec3dCore(-8.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        FastPlayer start = game.player().copy();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 6; i++) rows.add(new InputRow());
        AtomicInteger calls = new AtomicInteger();
        AtomicBoolean searching = new AtomicBoolean();
        AtomicBoolean early = new AtomicBoolean();
        AtomicReference<RowsCut> made = new AtomicReference<RowsCut>();
        RouteHops engine = new RouteHops() {
            @Override
            public boolean search(Task task, Found found) {
                if (calls.getAndIncrement() == 0) {
                    searching.set(true);
                    for (long until = System.nanoTime() + SLOW_NANOS; System.nanoTime() < until; LockSupport.parkNanos(1_000_000L)) early.compareAndSet(false, made.get().settled());
                    searching.set(false);
                }
                return false;
            }

            @Override
            public boolean isSpent() {
                return true;
            }
        };
        RowsCut cut = new RowsCut(rows, Collections.<InputRow>emptyList(), start, worlds, worlds, new HopScenes(), () -> engine);
        made.set(cut);
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(5.0, 0.0, 5.0, 0.1), 3, () -> rows.size(),
                () -> calls.get() > 0 && !searching.get() && cut.settled() || System.nanoTime() > until, Thread::new);
        cut.spans(() -> RouteRows.play(rows, start, worlds), task, (keys, yaws) -> false, () -> { });
        assertFalse(early.get());
        assertTrue(cut.settled());
        assertTrue(calls.get() > 0);
    }

    @Test
    public void aRouteWhosePiecesFindNothingForLongIsThrough() {
        endsWith(0);
    }

    @Test
    public void aPieceWithMuchRoomThatIsNeverAskedAgainHoldsNothingUp() {
        endsWith(1);
    }

    private static void endsWith(int proven) {
        FastWorld[] worlds = {ArrayWorldAccess.floor(30)};
        FastSimulator game = new FastSimulator(Movement189.on(worlds[0]));
        game.setStartPosition(new Vec3dCore(-8.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        FastPlayer start = game.player().copy();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 20; i++) rows.add(new InputRow());
        RouteHops engine = new RouteHops() {
            @Override
            public boolean search(Task task, Found found) {
                LockSupport.parkNanos(1_000_000L);
                return false;
            }

            @Override
            public boolean isSpent() {
                return false;
            }

            @Override
            public int provenTicks() {
                return proven;
            }
        };
        RowsCut cut = new RowsCut(rows, Collections.<InputRow>emptyList(), start, worlds, worlds, new HopScenes(), () -> engine);
        RouteRows.Played way = RouteRows.play(rows, start, worlds);
        assertFalse(cut.isThrough());
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(5.0, 0.0, 5.0, 0.1), 4, () -> rows.size(), () -> cut.isThrough() || System.nanoTime() > until, Thread::new);
        cut.spans(() -> way, task, (keys, yaws) -> false, () -> { });
        assertTrue(cut.isThrough());
    }

    @Test
    public void aSearchThatDoesNotStopIsLeftBehind() throws InterruptedException {
        FastWorld[] worlds = {ArrayWorldAccess.floor(30)};
        FastSimulator game = new FastSimulator(Movement189.on(worlds[0]));
        game.setStartPosition(new Vec3dCore(-8.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        FastPlayer start = game.player().copy();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 6; i++) rows.add(new InputRow());
        CountDownLatch goes = new CountDownLatch(1);
        CountDownLatch hangs = new CountDownLatch(1);
        RouteHops engine = new RouteHops() {
            @Override
            public boolean search(Task task, Found found) {
                hangs.countDown();
                while (goes.getCount() > 0) {
                    LockSupport.parkNanos(1_000_000L);
                }
                return false;
            }
        };
        RowsCut cut = new RowsCut(rows, Collections.<InputRow>emptyList(), start, worlds, worlds, new HopScenes(), () -> engine);
        RouteRows.Played way = RouteRows.play(rows, start, worlds);
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(5.0, 0.0, 5.0, 0.1), 3, () -> rows.size(), () -> hangs.getCount() == 0, Thread::new);
        Thread press = new Thread(() -> cut.spans(() -> way, task, (keys, yaws) -> false, () -> { }));
        press.start();
        press.join(MOST_NANOS / 1_000_000L);
        boolean left = !press.isAlive();
        goes.countDown();
        assertTrue(left);
    }

    @Test
    public void aRouteThatIsReplacedByOneWithClicksStopsNoThread() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(30)};
        FastSimulator game = new FastSimulator(Movement189.on(worlds[0]));
        game.setStartPosition(new Vec3dCore(-8.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        FastPlayer start = game.player().copy();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 6; i++) rows.add(new InputRow());
        RowsCut cut = new RowsCut(rows, Collections.<InputRow>emptyList(), start, worlds, worlds);
        Queue<Throwable> thrown = new ConcurrentLinkedQueue<Throwable>();
        long until = System.nanoTime() + SLOW_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(5.0, 0.0, 5.0, 0.1), 4, () -> rows.size(), () -> System.nanoTime() > until, work -> {
            Thread t = new Thread(work);
            t.setUncaughtExceptionHandler((thread, e) -> thrown.add(e));
            return t;
        });
        cut.spans(() -> null, task, (keys, yaws) -> false, () -> { });
        assertTrue(thrown.toString(), thrown.isEmpty());
    }
}
