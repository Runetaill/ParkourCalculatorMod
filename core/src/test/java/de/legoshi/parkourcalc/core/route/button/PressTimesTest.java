package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.SlowSolverTests;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@Category(SlowSolverTests.class)
public class PressTimesTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);
    private static final BlockKind HATCH = BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1});
    private static final BlockKind BUTTON = BlockKind.of("minecraft:wooden_button", 2, 0.6F, new double[0]);
    private static final BlockKind LADDER_WEST = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER_SOUTH = BlockKind.of("minecraft:ladder", 3, 0.6F, new double[]{0, 0, 0, 1, 1, 0.125});
    private static final BlockKind BOARD = BlockKind.of("minecraft:trapdoor", 10, 0.6F, new double[]{0, 0.8125, 0, 1, 1, 1});
    private static final int MOST = 110;
    private static final int WAITS = 16;
    private static final int RUN = 80;
    private static final int REFUSED = 60;
    private static final long SECONDS = 90L;
    private static final long ALONE_MILLIS = 13_000L;

    private final FastWorld world = new FastWorld(-35, -5, -10, 45, 20, 20);

    private PressWay climb(PressWay from, ConstraintGoal goal, int limit) {
        return climb(from, goal, limit, new int[]{3, 0, 3});
    }

    private PressWay climb(PressWay from, ConstraintGoal goal, int limit, int[] low) {
        long until = System.nanoTime() + SECONDS * 1_000_000_000L;
        AtomicReference<PressWay> found = new AtomicReference<PressWay>();
        List<PressedBlocks> near = PressedBlocks.findSwitches(world, low, new int[]{6, 8, 6});
        PressTimes times = new PressTimes(from, goal, near, () -> limit, true, way -> found.compareAndSet(null, way));
        assertTrue(from.presses() > 0 || times.helps());
        times.run(() -> found.get() != null || System.nanoTime() >= until, () -> 2, 2, Thread::new);
        return found.get();
    }

    private FastPlayer hatch() {
        for (int y = 0; y <= 3; y++) {
            for (int z = 3; z <= 6; z++) {
                world.set(6, y, z, STONE);
            }
        }
        world.set(5, 2, 4, HATCH);
        world.set(5, 2, 5, BUTTON);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, 5.5, 2.1875, 4.5);
        start.motionY = -0.0784000015258789;
        start.onGround = true;
        return start;
    }

    private static ConstraintGoal around(double x, double z, double near, double y) {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - near, x + near, true, true),
                Constraint.range(Constraint.Field.Z, z - near, z + near, true, true)), y);
    }

    @Test
    public void aPartOfALongWayIsSearchedAgainWithItsClicks() {
        FastPlayer start = hatch();
        for (int x = -30; x <= 3; x++) {
            world.set(x, 1, 4, STONE);
            world.set(x, 1, 5, STONE);
        }
        FastWorld[] worlds = new FastWorld[2 * MOST + 1];
        Arrays.fill(worlds, world);
        PressWay whole = new PressWay(start, worlds);
        PressWay climbed = climb(whole.walk(new int[WAITS], new float[WAITS]), new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 5.6, true, true), Constraint.range(Constraint.Field.Z, 3.7, 5.3, true, true)), 3.0), MOST);
        assertNotNull(climbed);
        AtomicReference<PressWay> down = new AtomicReference<PressWay>();
        RouteEngine.Task leg = new RouteEngine.Task(world, climbed.worlds, climbed.player, around(2.5, 5.0, 0.3, 2.0), 1, () -> MOST, () -> down.get() != null, Thread::new);
        new RouteHops().search(leg, (keys, yaws) -> down.compareAndSet(null, climbed.walk(keys, yaws)));
        assertNotNull(down.get());
        int[] keys = new int[RUN];
        float[] yaws = new float[RUN];
        Arrays.fill(keys, Movement189.W | Movement189.SPRINT);
        Arrays.fill(yaws, 90.0F);
        PressWay way = down.get().walk(keys, yaws);
        assertTrue(way.player.onGround && way.keys.length > MOST);
        ConstraintGoal goal = around(way.player.posX, way.player.posZ, 0.4, 2.0);

        RouteEngine.Task task = new RouteEngine.Task(world, worlds, start, goal, 2, () -> way.keys.length, () -> false, Thread::new);
        AtomicReference<PressWay> found = new AtomicReference<PressWay>();
        PressShorten parts = new PressShorten(task, whole, () -> way, shorter -> found.compareAndSet(null, shorter));
        PressShorten.Span span = parts.timed(way).values().stream().filter(part -> part.left() < climbed.keys.length + 2).max(Comparator.comparingInt(PressShorten.Span::clicks).thenComparingInt(PressShorten.Span::left)).get();
        assertEquals(climbed.presses(), span.clicks());
        AtomicReference<PressWay> stands = new AtomicReference<PressWay>();
        long until = System.nanoTime() + SECONDS * 1_000_000_000L;
        parts.times(span, () -> span, (at, player) -> PressedBlocks.findSwitches(at, new int[]{3, 0, 3}, new int[]{6, 8, 6}), stands::set)
                .run(() -> found.get() != null || stands.get() != null || System.nanoTime() >= until, () -> 2, 2, Thread::new);

        PressWay sooner = found.get() != null ? found.get() : stands.get();
        assertNotNull(sooner);
        assertTrue(sooner.keys.length < (found.get() != null ? way.keys.length : span.left()));
        assertTrue(found.get() != null || !parts.onward(way, sooner).isEmpty());
    }

    @Test
    public void aTrapdoorOpenedByHandOnAFlightIsShutAgainAlthoughAnotherBlockChangesLater() {
        for (int y = 0; y <= 2; y++) {
            for (int x = 1; x <= 3; x++) {
                for (int z = 0; z <= 2; z++) {
                    world.set(x, y, z, STONE);
                }
            }
        }
        world.set(0, 0, 0, LADDER_WEST);
        world.set(1, 1, 3, LADDER_SOUTH);
        world.set(0, 2, 2, BOARD);
        FastWorld later = world.copy();
        later.set(-4, 2, 7, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, 0.5945699204385, 1.03083509620073, 0.386930652952);
        start.motionX = 0.017835999030560212;
        start.motionY = -0.042288957922058;
        start.motionZ = -0.06778035429481453;
        start.yaw = 2430.0303F;
        start.sprinting = true;
        start.jumpMovementFactor = 0.025999999F;
        start.prevMoveForward = 1.0F;
        FastWorld[] worlds = new FastWorld[2 * MOST + 1];
        Arrays.fill(worlds, 0, MOST, world);
        Arrays.fill(worlds, MOST, worlds.length, later);
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 1.7, 3.3, true, true),
                Constraint.range(Constraint.Field.Z, 1.7, 3.3, true, true)), 3.0);
        AtomicReference<RoutePresser.Pressed> found = new AtomicReference<RoutePresser.Pressed>();
        long until = System.nanoTime() + SECONDS * 1_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, worlds, start, goal, 2, () -> MOST, () -> found.get() != null || System.nanoTime() >= until, Thread::new);
        new PressSearch(2, Collections.<ButtonHint>emptyList()).search(task, 0.0F, false, null, way -> found.compareAndSet(null, way));

        RoutePresser.Pressed way = found.get();
        assertNotNull(way);
        FastPlayer[] played = ModelReplay.states(way.worlds.on(worlds, 0), 0, start, way.keys, way.yaws);
        assertTrue(GoalReach.of(goal).reached(played[way.keys.length]));
        assertTrue(way.clicks.length >= 1);
    }

    @Test
    public void aSpentButtonSearchGivesItsThreadsBack() throws InterruptedException {
        hatch();
        world.set(0, 0, 0, STONE);
        world.set(20, 5, 0, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, 0.5, 1.0, 0.5);
        start.motionY = -0.0784000015258789;
        start.onGround = true;
        ConstraintGoal goal = around(20.5, 0.5, 0.8, 6.0);
        AtomicBoolean over = new AtomicBoolean();
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, over::get, Thread::new);
        PressSearch search = new PressSearch(2, Collections.<ButtonHint>emptyList());
        Thread run = new Thread(() -> search.search(task, 0.0F, false, null, way -> false));
        run.start();
        run.join(ALONE_MILLIS);
        boolean needsAll = search.needsAll();
        boolean runs = run.isAlive();
        over.set(true);
        run.join();
        assertTrue(runs);
        assertFalse(needsAll);
    }

    @Test
    public void twoButtonsLiftThePlayerOverTheEdgeOfAnOpenTrapdoorBesideCobwebs() {
        twoHatches();
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, 5.5, 2.1875, 4.5);
        start.motionY = -0.0784000015258789;
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 5.0, 6.0, true, true),
                Constraint.range(Constraint.Field.Z, 4.0, 5.0, true, true)), 4.1875);
        FastWorld[] worlds = new FastWorld[MOST + 1];
        Arrays.fill(worlds, world);
        PressWay whole = new PressWay(start, worlds);

        PressWay way = climb(whole, goal, MOST);

        assertNotNull(way);
        assertEquals(2, way.presses());
        assertTrue(way.keys.length <= 60);
        assertTrue(GoalReach.of(goal).reached(way.player));

        PressWay clicked = way.cut(whole, way.done.get(0).click + 1);
        PressWay rest = climb(clicked, goal, MOST);

        assertNotNull(rest);
        assertEquals(way.done.get(0).click, rest.done.get(0).click);
        assertTrue(rest.keys.length <= 60);
        assertTrue(GoalReach.of(goal).reached(rest.player));
    }

    @Test
    public void searchesThatShareTheirScenesFindTheWayInEveryCopyOfTheWorld() {
        twoHatches();
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, 5.5, 2.1875, 4.5);
        start.motionY = -0.0784000015258789;
        start.onGround = true;
        ConstraintGoal goal = around(5.5, 4.5, 0.5, 4.1875);
        HopScenes scenes = new HopScenes();
        for (FastWorld copy : new FastWorld[]{world, world.copy(), world.copy()}) {
            FastWorld[] worlds = new FastWorld[MOST + 1];
            Arrays.fill(worlds, copy);
            long until = System.nanoTime() + SECONDS * 1_000_000_000L;
            AtomicInteger refused = new AtomicInteger();
            AtomicReference<PressWay> found = new AtomicReference<PressWay>();
            PressTimes times = new PressTimes(new PressWay(start, worlds), goal, PressedBlocks.findSwitches(copy, new int[]{3, 0, 3}, new int[]{6, 8, 6}), () -> MOST, true, way -> refused.incrementAndGet() > REFUSED && found.compareAndSet(null, way)).on(scenes);
            times.run(() -> found.get() != null || System.nanoTime() >= until, () -> 1, 1, Thread::new);
            assertNotNull(found.get());
        }
    }

    private void twoHatches() {
        for (int y = 0; y <= 8; y++) {
            for (int z = 3; z <= 6; z++) {
                world.set(6, y, z, STONE);
            }
        }
        world.set(5, 2, 4, HATCH);
        world.set(5, 2, 5, BUTTON);
        world.set(5, 4, 4, HATCH);
        world.set(5, 4, 5, BUTTON);
        world.set(4, 4, 3, WEB);
        world.set(5, 4, 3, WEB);
        world.set(4, 4, 4, WEB);
    }

    @Test
    public void aTrapdoorWhoseButtonIsStillPressedOnLandingIsOpenedAgainLater() {
        twoHatches();
        FastPlayer start = new FastPlayer();
        Movement189.on(world).setPosition(start, 5.5, 2.1875, 4.5);
        start.motionY = -0.0784000015258789;
        start.onGround = true;
        for (int x = 0; x <= 2; x++) {
            world.set(x, 5, 4, STONE);
        }
        ConstraintGoal goal = around(1.5, 4.5, 0.8, 6.0);
        long until = System.nanoTime() + SECONDS * 1_000_000_000L;
        List<RoutePresser.Pressed> seen = new CopyOnWriteArrayList<RoutePresser.Pressed>();
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 2, () -> 0, () -> !seen.isEmpty() || System.nanoTime() >= until, Thread::new);

        assertTrue(new PressSearch().search(task, 0.0F, false, null, seen::add));

        RoutePresser.Pressed way = seen.get(0);
        assertTrue(way.clicks.length >= 3);
        FastWorld[] plain = new FastWorld[way.keys.length];
        Arrays.fill(plain, world);
        assertTrue(GoalReach.of(goal).reached(ModelReplay.states(way.worlds.on(plain, 0), 0, start, way.keys, way.yaws)[way.keys.length]));
    }

    @Test
    public void theNearestButtonsCountWhenThereAreMany() {
        for (int x = -6; x <= -2; x += 4) {
            for (int z = -7; z <= 1; z += 4) {
                world.set(x + 1, 1, z, STONE);
                world.set(x + 1, 1, z + 1, STONE);
                world.set(x, 1, z, BUTTON);
                world.set(x, 1, z + 1, HATCH);
            }
        }
        FastPlayer start = hatch();
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 5.6, true, true),
                Constraint.range(Constraint.Field.Z, 3.7, 5.3, true, true)), 3.0);
        FastWorld[] worlds = new FastWorld[MOST + 1];
        Arrays.fill(worlds, world);
        assertTrue(PressedBlocks.findSwitches(world, new int[]{-10, 0, -10}, new int[]{6, 8, 6}).size() > 5);

        PressWay way = climb(new PressWay(start, worlds), goal, MOST, new int[]{-10, 0, -10});

        assertNotNull(way);
        assertEquals(1, way.presses());
        assertTrue(GoalReach.of(goal).reached(way.player));
    }
}
