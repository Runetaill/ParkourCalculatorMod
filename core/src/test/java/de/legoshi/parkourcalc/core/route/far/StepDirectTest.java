package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepDirectTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double TOP = 1.0;
    private static final int LAST = 65;

    private final FastWorld world = new FastWorld(-20, -10, -20, 80, 20, 20);

    @Test
    public void aRefusedJumpIsStillRefusedOnTheNextBoard() {
        StepBoard board = board();
        for (StepMap.Step step : jumps(board)) {
            board.direct.proves(step);
        }
        List<StepMap.Step> shut = jumps(board).stream().filter(board.direct::isShut).collect(Collectors.toList());
        assertFalse(shut.isEmpty());
        StepBoard next = board();
        assertTrue(jumps(next).stream().noneMatch(next.direct::isShut));
        next.direct.takesOver(board.direct);
        List<StepMap.Step> again = jumps(next).stream().filter(next.direct::isShut).collect(Collectors.toList());
        assertEquals(shut.size(), again.size());
        double before = again.get(0).cost();
        next.direct.closes(again.get(0));
        assertTrue(again.get(0).cost() > before + 1000.0);
    }

    private static List<StepMap.Step> jumps(StepBoard board) {
        return board.map.nodes.stream().filter(StepLand.Node::stands).flatMap(node -> board.steps.from(node).stream()).filter(step -> StepDirect.asks(step.from, step)).collect(Collectors.toList());
    }

    private StepBoard board() {
        world.set(0, 0, 0, STONE);
        for (int x = 5; x <= LAST; x += 4) {
            world.set(x, 0, 0, STONE);
        }
        for (int y = 0; y <= 4; y++) {
            for (int z = -1; z <= 1; z++) {
                world.set(3, y, z, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, TOP, 0.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, LAST - 0.3, LAST + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, TOP)), TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        return new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
    }
}
