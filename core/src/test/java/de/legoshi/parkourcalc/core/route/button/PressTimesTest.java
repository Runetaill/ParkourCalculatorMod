package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.SlowSolverTests;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@Category(SlowSolverTests.class)
public class PressTimesTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);
    private static final BlockKind HATCH = BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1});
    private static final BlockKind BUTTON = BlockKind.of("minecraft:wooden_button", 2, 0.6F, new double[0]);
    private static final int MOST = 110;
    private static final long SECONDS = 90L;

    private final FastWorld world = new FastWorld(-10, -5, -10, 20, 20, 20);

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

    @Test
    public void twoButtonsLiftThePlayerOverTheEdgeOfAnOpenTrapdoorBesideCobwebs() {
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
    public void theNearestButtonsCountWhenThereAreMany() {
        for (int x = -6; x <= -2; x += 4) {
            for (int z = -7; z <= 1; z += 4) {
                world.set(x + 1, 1, z, STONE);
                world.set(x + 1, 1, z + 1, STONE);
                world.set(x, 1, z, BUTTON);
                world.set(x, 1, z + 1, HATCH);
            }
        }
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
