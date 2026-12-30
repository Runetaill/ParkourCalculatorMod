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

import java.util.Arrays;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepFlyerTest {

    private static final long LONG = 20_000_000_000L;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-40, -10, -40, 40, 40, 40);

    @Test(timeout = 60000)
    public void aStuckJumpOntoTheGoalItselfIsAskedFromThePlaceBefore() {
        StepBoard board = board(8);
        assertTrue(place(board, 8.5).aim);
        assertTrue(new StepFlyer(board, () -> false).chains(Arrays.asList(seen(5.5), seen(8.5)), LONG));
        assertTrue(board.arrivals().stream().anyMatch(at -> at.player.posX > 7.7));
    }

    @Test(timeout = 60000)
    public void aStuckJumpBeforeTheGoalIsAskedFromThePlaceBefore() {
        world.set(11, 0, 0, STONE);
        StepBoard board = board(11);
        assertFalse(place(board, 8.5).aim);
        assertTrue(new StepFlyer(board, () -> false).chains(Arrays.asList(seen(5.5), seen(8.5)), LONG));
        assertTrue(board.arrivals().stream().anyMatch(at -> at.player.posX > 7.7));
    }

    private StepLand.Node seen(double x) {
        return place(board(-3), x);
    }

    private static StepLand.Node place(StepBoard board, double x) {
        return board.map.nodes.stream().filter(node -> node.stands() && Math.abs(node.x - x) < 0.1).findFirst().get();
    }

    private StepBoard board(int goal) {
        for (int x : new int[]{-3, -1, 0, 5, 8}) {
            world.set(x, 0, 0, STONE);
        }
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal there = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, goal - 0.3, goal + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, player, there, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
    }
}
