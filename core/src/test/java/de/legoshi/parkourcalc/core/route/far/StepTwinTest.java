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
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepTwinTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    @Test(timeout = 60000)
    public void aJumpThatKeepsMissingLeavesMostOfItsTimeToItsFormWithAClick() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        for (int x : new int[]{-4, -3, 0, 3}) {
            world.set(x, 0, 0, STONE);
        }
        world.set(1, 3, -2, STONE);
        world.set(2, 3, -2, BlockKind.of("minecraft:wooden_button", 1, 0.6F, new double[0]));
        world.set(1, 3, -1, BlockKind.of("minecraft:iron_trapdoor", 1, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, -2.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 2.7, 4.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        RouteEngine.Task task = new RouteEngine.Task(world, null, player, goal, 1, () -> 0, () -> false, Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, doors, StepCrew.ALONE, () -> false);
        StepBoard board = new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, 1);
        StepLand.Node middle = board.steps.from(map.start).stream().filter(step -> step.to.x < 1.0).findFirst().get().to;
        StepMap.Step plain = board.steps.from(middle).stream().filter(step -> step.doors.isEmpty() && step.to.x > 3.0).findFirst().get();
        StepMap.Step clicked = board.steps.others(plain).get(0);
        assertFalse(clicked.doors.isEmpty());
        StepArrival from = StepArrival.guess(middle, player, 0);
        StepScout scout = new StepScout(board);
        scout.first(plain, null, 0);
        plain.look.busy = false;
        plain.spends(1_000L);
        assertTrue(new StepProbe(board).lands(plain));
        assertTrue(scout.trusts(plain));
        assertFalse(board.yields(from, plain));
        assertNull(scout.first(plain, null, 0));
        scout.misses(board.start, plain);
        assertTrue(board.yields(from, plain));
        assertSame(clicked, scout.first(plain, null, 0).step);
        scout.misses(board.start, plain);
        scout.misses(board.start, plain);
        assertFalse(plain.landed());
        assertFalse(board.yields(from, plain));
        plain.spends(2_000L);
        assertTrue(board.yields(from, plain));
        assertFalse(board.yields(from, clicked));
        clicked.spends(6_000L);
        assertTrue(board.yields(from, plain));
        clicked.spends(4_000L);
        assertFalse(board.yields(from, plain));
    }
}
