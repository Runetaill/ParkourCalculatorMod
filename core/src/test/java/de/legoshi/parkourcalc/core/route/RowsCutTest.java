package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.far.RouteSteps;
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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RowsCutTest {

    private static final long SLOW_NANOS = 700_000_000L;
    private static final long MOST_NANOS = 10_000_000_000L;
    private static final int HOPS = 5;
    private static final int JUMP = 13;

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
    public void everyBetterAnswerOfOneSearchIsTaken() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(60)};
        FastPlayer start = standing(worlds[0]);
        RouteRows.Played old = RouteRows.play(hops(JUMP, 0.0F), start, worlds);
        FastPlayer landing = old.states[JUMP + JUMP - 1];
        float aims = (float) Math.toDegrees(Math.atan2(start.posX - landing.posX, landing.posZ - start.posZ));
        AtomicReference<RouteRows.Played> now = new AtomicReference<RouteRows.Played>(old);
        AtomicInteger most = new AtomicInteger();
        AtomicBoolean offers = new AtomicBoolean();
        NearGoal goal = new NearGoal(old.end().posX, old.end().posY, old.end().posZ, 0.1);
        RouteHops engine = new RouteHops() {
            @Override
            public boolean search(Task task, Found found) {
                int taken = 0;
                for (int waits = JUMP - 1; waits > 0 && task.goal != goal && task.origin().isAt(start) && Math.abs(task.goal.region().min.z - landing.posZ) < 1.0; waits--) {
                    RouteRows.Played way = RouteRows.play(hops(waits, aims).subList(0, waits + JUMP - 1), start, worlds);
                    offers.set(true);
                    taken += found.take(way.keys, way.yaws) ? 1 : 0;
                    offers.set(false);
                }
                most.accumulateAndGet(taken, Math::max);
                return taken > 0;
            }
        };
        RowsCut cut = new RowsCut(hops(JUMP, 0.0F), Collections.<InputRow>emptyList(), start, worlds, worlds, new HopScenes(), () -> engine);
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, goal, 1, () -> now.get().keys.length, () -> most.get() > 0 || System.nanoTime() > until, Thread::new);
        cut.spans(now::get, task, (keys, yaws) -> {
            if (!offers.get() || keys.length >= now.get().keys.length) return false;
            now.set(new RouteRows.Played(keys, yaws, start, worlds));
            return true;
        }, () -> { });
        assertEquals(JUMP - 1, most.get());
    }

    private static List<InputRow> hops(int waits, float yaw) {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < waits + HOPS * JUMP; i++) {
            InputRow row = new InputRow();
            int hop = i - waits;
            boolean left = waits == JUMP && i == 3;
            boolean right = waits == JUMP && i == 5;
            row.setKeyActive(InputRow.Key.W, hop >= 0);
            row.setKeyActive(InputRow.Key.A, left);
            row.setKeyActive(InputRow.Key.D, right);
            row.setKeyActive(InputRow.Key.SNEAK, left || right);
            row.setKeyActive(InputRow.Key.SPRINT, hop >= 0);
            row.setKeyActive(InputRow.Key.JUMP, hop >= 0 && hop % JUMP == 0);
            if (hop == 0) row.setYaw(yaw);
            if (hop > 0 && hop % JUMP == 0) row.setYaw((hop / JUMP % 2 == 0 ? 60.0F : -60.0F) - (hop == JUMP ? yaw : 0.0F));
            rows.add(row);
        }
        return rows;
    }

    private static FastPlayer standing(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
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
    public void oneFailedTryStopsNoThread() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(30)};
        FastPlayer start = standing(worlds[0]);
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 20; i++) rows.add(new InputRow());
        AtomicInteger calls = new AtomicInteger();
        RouteHops engine = new RouteHops() {
            @Override
            public boolean search(Task task, Found found) {
                if (calls.incrementAndGet() <= 3) throw new IllegalStateException("made up in a test");
                return false;
            }
        };
        RowsCut cut = new RowsCut(rows, Collections.<InputRow>emptyList(), start, worlds, worlds, new HopScenes(), () -> engine);
        RouteRows.Played way = RouteRows.play(rows, start, worlds);
        Queue<Throwable> thrown = new ConcurrentLinkedQueue<Throwable>();
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(5.0, 0.0, 5.0, 0.1), 2, () -> rows.size(), () -> calls.get() > 3 || System.nanoTime() > until, work -> {
            Thread t = new Thread(work);
            t.setUncaughtExceptionHandler((thread, e) -> thrown.add(e));
            return t;
        });
        cut.spans(() -> way, task, (keys, yaws) -> false, () -> { });
        assertTrue(thrown.isEmpty());
        assertTrue(calls.get() > 3);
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

    private static FastWorld blocks(int[]... blocks) {
        FastWorld world = new FastWorld(-6, -4, -8, 22, 12, 18);
        ArrayWorldAccess.fill(world, -1, 0, 0, 2, 1, 1);
        for (int[] block : blocks) ArrayWorldAccess.fill(world, block[0], 0, block[1], block[0] + 1, 1, block[1] + 1);
        return world;
    }

    private static List<InputRow> rows(int[] keys, float[] yaws, FastPlayer start) {
        List<InputRow> out = new ArrayList<InputRow>();
        for (int i = 0; i < keys.length; i++) {
            InputRow row = new InputRow();
            RouteRows.press(row, keys[i]);
            row.setYaw(yaws[i] - (i == 0 ? start.yaw : yaws[i - 1]));
            out.add(row);
        }
        return out;
    }

    @Test
    public void otherBlocksAreTriedAfterThePiecesHaveUsedTheirTime() {
        FastWorld slow = blocks(new int[]{0, 4}, new int[]{1, 8}, new int[]{5, 10}, new int[]{9, 8}, new int[]{12, 5}, new int[]{12, 1});
        FastWorld[] worlds = {blocks(new int[]{0, 4}, new int[]{1, 8}, new int[]{5, 10}, new int[]{9, 8}, new int[]{12, 5}, new int[]{12, 1}, new int[]{4, 1}, new int[]{8, 0})};
        FastSimulator game = new FastSimulator(Movement189.on(slow));
        game.setStartPosition(new Vec3dCore(0.5, 1.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        FastPlayer start = game.player().copy();
        start.onGround = true;
        NearGoal goal = new NearGoal(12.5, 1.0, 1.5, 0.75);
        long until = System.nanoTime() + 3L * MOST_NANOS;
        AtomicReference<RouteRows.Played> way = new AtomicReference<RouteRows.Played>();
        RouteEngine.Task around = new RouteEngine.Task(slow, null, start, goal, 2, () -> 0, () -> way.get() != null || System.nanoTime() > until, Thread::new);
        new RouteSteps().search(around, (keys, yaws) -> way.compareAndSet(null, new RouteRows.Played(keys, yaws, start, slow)));
        RouteRows.Played first = way.get();
        RowsCut cut = new RowsCut(rows(first.keys, first.yaws, start), Collections.<InputRow>emptyList(), start, worlds, worlds);
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, goal, 2, () -> way.get().keys.length, () -> way.get().keys.length < first.keys.length - 15 || System.nanoTime() > until, Thread::new);
        RouteEngine.Found found = (keys, yaws) -> {
            RouteRows.Played next = new RouteRows.Played(keys, yaws, start, worlds[0]);
            return way.getAndUpdate(was -> keys.length < was.keys.length ? next : was).keys.length > keys.length;
        };
        cut.waysUntil(task);
        cut.ways(way::get, task.until(() -> true), found);
        cut.ways(way::get, task, found);
        assertTrue(first.keys.length + " ticks, now " + way.get().keys.length, way.get().keys.length < first.keys.length - 15);
    }
}
