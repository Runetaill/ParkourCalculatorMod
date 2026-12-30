package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepWiderTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final long MOST_NANOS = 15_000_000_000L;

    private final FastWorld world = new FastWorld(-70, -24, -70, 110, 40, 80);

    private void fill(BlockKind kind, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int x = x0; x <= x1; x++) {
            for (int y = y0; y <= y1; y++) {
                for (int z = z0; z <= z1; z++) {
                    world.set(x, y, z, kind);
                }
            }
        }
    }

    private void block(int x, int y, int z) {
        world.set(x, y, z, STONE);
    }

    private FastPlayer start() {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        return player.following();
    }

    private static RouteGoal on(int x, int y, int z) {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, z - 0.3, z + 1.3, true, true)), y + 1.0);
    }

    private void lands(RouteGoal goal) {
        int[][] keys = new int[1][];
        long until = System.nanoTime() + MOST_NANOS;
        FastPlayer start = start();
        assertFalse(new StepLand(world, null, start, goal.region(), () -> false).leads());
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 2, () -> keys[0] == null ? 0 : keys[0].length, () -> keys[0] != null || System.nanoTime() > until, Thread::new);
        new RouteSteps().search(task, (found, yaws) -> {
            FastPlayer p = start.copy();
            Movement189 movement = Movement189.on(world);
            for (int i = 0; i < found.length; i++) {
                p.yaw = yaws[i];
                movement.tick(p, found[i]);
            }
            assertTrue(GoalReach.of(goal).reached(p));
            keys[0] = found;
            return true;
        });
        assertTrue(keys[0] != null);
    }

    @Test
    public void aCourseThatLeavesTheGoalFirstIsFound() {
        fill(STONE, -1, 0, -1, 1, 0, 1);
        for (int i = 1; i <= 8; i++) {
            block(1 + 3 * i, i, 0);
            block(25 - 3 * i, 8 + (i + 3) / 4, i == 1 ? 3 : 4);
        }
        lands(on(1, 10, 4));
    }

    @Test(timeout = 60000)
    public void theFirstMapIsLetGoOnceTheWiderOneTakesOver() {
        fill(STONE, -1, 0, -1, 1, 0, 1);
        for (int i = 1; i <= 8; i++) {
            block(1 + 3 * i, i, 0);
            block(25 - 3 * i, 8 + (i + 3) / 4, i == 1 ? 3 : 4);
        }
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), on(1, 10, 4), 2, () -> 0, () -> false, Thread::new);
        StepWider wider = new StepWider(task, (now, scope, than) -> RouteSteps.board(now, (keys, yaws) -> false, scope, than));
        assertTrue(wider.begins());
        WeakReference<StepBoard> first = new WeakReference<StepBoard>(wider.now());
        wider.looks();
        assertTrue(wider.goesOn());
        while (first.get() != null) {
            System.gc();
        }
        assertTrue(wider.now().map.leads());
    }

    @Test
    public void withButtonsTheSmallMapIsKeptWhileItLeadsToANearGoal() {
        fill(STONE, -1, 0, -1, 1, 0, 1);
        for (int x = 4; x <= 40; x += 3) {
            block(x, 0, 0);
        }
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), on(40, 0, 0), 2, () -> 0, () -> false, Thread::new);
        StepBoard board = RouteSteps.board(task, (keys, yaws) -> false, StepScope.FIRST, null);
        assertTrue(board.map.scope.tight() && board.map.leads());
        assertTrue(board.stuck());
        board.presses = new StepPresses(board, null, 0.0F, false, route -> true);
        assertFalse(board.stuck());
    }

    @Test
    public void aLongWalkOnOneFloorIsFound() {
        fill(STONE, -2, 0, -1, 30, 0, 1);
        fill(STONE, -2, 4, -1, 26, 4, 1);
        fill(STONE, -3, 1, -2, 30, 7, -2);
        fill(STONE, -3, 1, 2, 30, 7, 2);
        fill(STONE, -3, 1, -1, -3, 7, 1);
        fill(STONE, 30, 1, 0, 30, 4, 0);
        fill(LADDER, 29, 1, 0, 29, 4, 0);
        lands(on(0, 4, 0));
    }

    @Test(timeout = 60000)
    public void theLargestMapWaitsWhileAnotherOneIsBuiltAndNoRoomIsReadTwice() throws InterruptedException {
        fill(STONE, -1, 0, -1, 1, 0, 1);
        block(-1, 30, 0);
        AtomicBoolean builds = new AtomicBoolean(true);
        List<StepScope> asked = Collections.synchronizedList(new ArrayList<StepScope>());
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), on(-1, 30, 0), 1, () -> 0, () -> false, Thread::new);
        StepBoard first = RouteSteps.board(task, (keys, yaws) -> false, StepScope.FIRST, null);
        StepWider wider = new StepWider(task, (now, scope, than) -> {
            asked.add(scope);
            return than == null ? first : null;
        });
        wider.leavesWidest(builds::get);
        assertTrue(wider.begins());
        Thread looks = new Thread(wider::looks);
        looks.start();
        looks.join(3000L);
        assertTrue(looks.isAlive());
        assertFalse(asked.get(asked.size() - 1).everywhere());
        for (int i = 1; i < asked.size(); i++) {
            assertTrue(asked.get(i).room > asked.get(i - 1).room);
        }
        builds.set(false);
        looks.join();
        assertTrue(asked.get(asked.size() - 1).everywhere());
    }

    @Test
    public void aPausedSearchKnowsWhetherBlocksLeadToTheGoal() {
        fill(STONE, -1, 0, -1, 1, 0, 1);
        block(4, 0, 0);
        block(7, 0, 0);
        block(-1, 12, 0);
        int[][] keys = new int[1][];
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), on(7, 0, 0), 2, () -> 0, () -> keys[0] != null || System.nanoTime() > until, Thread::new);
        RouteSteps.Paused onward = RouteSteps.paused(task, () -> false, (found, yaws) -> (keys[0] = found) != null);
        assertTrue(onward.leads);
        onward.run(2);
        assertTrue(keys[0] != null);
        RouteEngine.Task above = new RouteEngine.Task(world, null, start(), on(-1, 12, 0), 2, () -> 0, () -> false, Thread::new);
        assertFalse(RouteSteps.paused(above, () -> false, (found, yaws) -> false).leads);
    }
}
