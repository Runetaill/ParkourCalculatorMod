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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepClimbTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind POST = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1, 0.625});
    private static final BlockKind VINE = BlockKind.of("minecraft:vine", 1, 0.6F, new double[0]);
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);

    @Test(timeout = 60000)
    public void aCatchThatCannotClimbIsLandedAnewTogetherWithTheLadderAbove() {
        StepBoard board = board();
        StepLand.Node ledge = board.map.nodes.stream().filter(node -> node.stands() && node.height == 0.0).findFirst().get();
        StepLand.Node vine = hangs(board, 1.0);
        StepMap.Step climb = board.steps.from(vine).stream().filter(step -> step.to == hangs(board, 2.0)).findFirst().get();
        FastPlayer caught = new FastPlayer();
        Movement189.on(world).reset(caught, 5.921, 1.249, 0.354, -0.175, -0.0784000015258789, -0.085, 0.0F);
        StepArrival stands = StepArrival.guess(ledge, board.start.player, 0);
        StepArrival hangs = new StepArrival(stands, vine, caught, new int[10], new float[10]);
        climb.look = new StepScout.Look();

        assertTrue(board.worlds(hangs).holds(hangs.player, hangs.tick));
        new StepScout(board).search(new StepSearch(board), new StepScout.Ahead(climb, hangs, climb.look, 0, false));

        assertFalse(climb.look.lands.isEmpty());
    }

    private static StepLand.Node hangs(StepBoard board, double height) {
        return board.map.nodes.stream().filter(node -> node.hangs() && node.height == height).findFirst().get();
    }

    private StepBoard board() {
        for (int x = 4; x <= 6; x++) {
            world.set(x, -1, 3, STONE);
            world.set(x, -1, 4, STONE);
            world.set(x, 2, 2, STONE);
        }
        world.set(5, -1, 2, STONE);
        world.set(5, -1, 1, STONE);
        for (int y = 0; y <= 1; y++) {
            world.set(4, y, 2, POST);
            world.set(6, y, 2, POST);
            world.set(5, y, 1, POST);
        }
        world.set(5, 1, 0, VINE);
        world.set(5, 2, 0, LADDER);
        world.set(5, 2, 1, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 5.999, 0.0, 3.99, -0.181, -0.0784000015258789, -0.188, 180.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 5.0, 6.0, true, true),
                Constraint.range(Constraint.Field.Z, 1.0, 2.0, true, true)), 3.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, StepDoors.in(world, new ArrayList<>()), StepCrew.ALONE, () -> false);
        return new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, 1);
    }
}
