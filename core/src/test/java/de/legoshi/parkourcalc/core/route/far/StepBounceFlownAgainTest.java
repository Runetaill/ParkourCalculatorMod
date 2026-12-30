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
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepBounceFlownAgainTest {

    private static final double FALLS = -0.0784000015258789;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind CARPET = BlockKind.of("minecraft:carpet", 0, 0.6F, new double[]{0, 0, 0, 1, 0.0625, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-10, -10, -10, 40, 50, 40);

    private StepBoard board() {
        world.set(14, 19, 5, SLAB);
        world.set(14, 15, 11, SLIME);
        world.set(15, 9, 18, SLIME);
        world.set(12, 14, 20, STONE);
        world.set(12, 15, 20, CARPET);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 14.254, 19.5, 6.059, -0.035, FALLS, 0.129, 0.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 12.0, 13.0, true, true),
                Constraint.range(Constraint.Field.Z, 20.0, 21.0, true, true)), 15.0625);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, StepDoors.in(world, new ArrayList<>()), StepCrew.ALONE, () -> false);
        return new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, 1);
    }

    private static StepLand.Node top(StepBoard board, double height) {
        return board.map.nodes.stream().filter(node -> node.stands() && !node.aim && Math.abs(node.height - height) < 1.0e-6).findFirst().get();
    }

    @Test(timeout = 60000)
    public void aBounceTooWeakForTheNextJumpIsFlownAgainFromOneLandingEarlier() {
        StepBoard board = board();
        StepLand.Node first = top(board, 16.0);
        StepLand.Node second = top(board, 10.0);
        StepMap.Step step = board.step(first, second);
        StepMap.Step onward = board.steps.from(second).stream().filter(next -> Math.abs(next.to.height - 15.0625) < 1.0e-6).findFirst().get();
        StepArrival before = StepArrival.guess(top(board, 19.5), board.start.player, 0);
        FastPlayer tooFarBack = board.start.player.copy();
        Movement189.on(world).reset(tooFarBack, 14.576, 16.0, 11.008, -0.003, 0.687, 0.258, 0.0F);
        tooFarBack.onGround = true;
        StepArrival from = new StepArrival(before, first, tooFarBack, new int[17], new float[17]);
        List<StepArrival> landings = new ArrayList<StepArrival>();

        assertTrue(new StepSearch(board).strongly(from, step, onward, landings));
        assertEquals(1, landings.size());
        assertSame(second, landings.get(0).node);
        assertSame(first, landings.get(0).before.node);
        assertTrue(landings.get(0).player.motionY >= onward.weakest());
        assertTrue(onward.weakest() > StepLand.JUMP);
    }
}
