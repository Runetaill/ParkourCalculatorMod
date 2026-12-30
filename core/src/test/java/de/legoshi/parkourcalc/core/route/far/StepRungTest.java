package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class StepRungTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind VINE = BlockKind.of("minecraft:vine", 1, 0.6F, new double[0]);

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);

    private StepBoard board() {
        for (int x = -1; x <= 1; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int y = 0; y <= 2; y++) {
            world.set(5, y, 1, STONE);
            world.set(5, y, 0, VINE);
        }
        world.set(5, 2, 1, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 5.0, 6.0, true, true),
                Constraint.range(Constraint.Field.Z, 1.0, 2.0, true, true)), 3.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, StepDoors.in(world, new ArrayList<>()), StepCrew.ALONE, () -> false);
        return new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, 1);
    }

    @Test(timeout = 60000)
    public void aRungOutOfReachIsTakenOneLowerWhereThePlayerHoldsOn() {
        StepBoard board = board();
        StepLand.Node ledge = board.map.nodes.stream().filter(node -> node.stands() && node.height == 1.0 && node.x < 2.0).findFirst().get();
        StepArrival from = StepArrival.guess(ledge, board.start.player, 0);
        StepMap.Step highest = board.steps.from(ledge).stream().filter(step -> step.to.hangs() && !step.beside).max(Comparator.comparingDouble(step -> step.to.height)).get();
        StepArrival landing = new StepSearch(board).rung(from, highest, 2);

        assertNotNull(landing);
        assertTrue(landing.node.hangs());
        assertEquals(highest.to.x, landing.node.x, 0.0);
        assertTrue(landing.node.height <= highest.to.height);
        assertTrue(board.worlds(landing).holds(landing.player, landing.tick));
    }
}
