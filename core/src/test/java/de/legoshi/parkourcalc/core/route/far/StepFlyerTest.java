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

    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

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

    @Test(timeout = 60000)
    public void aWeakBounceAtTheStartOnlyTriesWhatItCanReach() {
        int[][] turn = {{3, 0}, {5, 0}, {5, 2}, {3, 2}};
        world.set(0, 0, 0, SLIME);
        for (int i = 0; i < 13; i++) {
            world.set(turn[i % 4][0], i, turn[i % 4][1], STONE);
        }
        world.set(-3, 6, 0, STONE);
        StepBoard board = board(-3, 7.0, 0.5);
        StepMap.Step high = board.map.nodes.stream().filter(StepBounces::springs).flatMap(node -> board.steps.from(node).stream()).filter(step -> step.to.height == 7.0 && step.to.x < 0.0).findFirst().get();
        assertFalse(high.carried(0.5));
        StepFlyer flyer = new StepFlyer(board, () -> false);
        flyer.flies();
        assertFalse(flyer.tried(high));
    }

    @Test
    public void onlyAStartThatStillGoesUpCountsAsABounce() {
        world.set(0, 0, 0, SLIME);
        world.set(3, 0, 0, STONE);
        assertTrue(StepBounces.springs(board(3, 1.0, 0.5).start.node));
        assertFalse(StepBounces.springs(board(3, 1.0, -0.0784000015258789).start.node));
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
        return board(goal, 1.0, -0.0784000015258789);
    }

    private StepBoard board(int goal, double height, double up) {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, up, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal there = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, goal - 0.3, goal + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), height);
        return RouteSteps.board(new RouteEngine.Task(world, null, player, there, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
    }
}
