package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepPairTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    @Test(timeout = 60000)
    public void aJumpPastAPillarIsLandedFromAnotherLandingOfTheJumpBefore() {
        StepBoard board = alongAPillar();
        StepLand.Node edge = at(board.map, 3.0);
        StepLand.Node behind = at(board.map, -1.0);
        StepMap.Step past = board.steps.from(edge).stream().filter(step -> step.to == behind).findFirst().get();
        FastPlayer landed = board.start.player.copy();
        Movement189.on(board.task.world).reset(landed, 3.882, 1.0, -0.273, -0.231, -0.0784000015258789, -0.008, 90.0F);
        landed.onGround = true;
        landed.sprinting = true;
        StepArrival first = new StepArrival(board.start, edge, landed, new int[13], new float[13]);
        assertTrue(board.leaps.solves(first, past, Double.NEGATIVE_INFINITY, 400_000_000L).isEmpty());
        List<StepArrival> landings = new ArrayList<StepArrival>();
        for (int i = 0; i < 20 && !new StepSearch(board).landsAnew(first, past, landings); i++) {
            board.start.notes().vainBefore.clear();
        }
        assertFalse(landings.isEmpty());
        StepArrival last = landings.get(0);
        assertSame(behind, last.node);
        assertSame(edge, last.before.node);
        FastPlayer at = board.start.player.copy();
        for (StepArrival leg : Arrays.asList(last.before, last)) {
            at = ModelReplay.states(new FastWorld[]{board.task.world}, 0, at, leg.keys, leg.yaws)[leg.keys.length];
            assertEquals(leg.player.posX, at.posX, 0.0);
            assertEquals(leg.player.posZ, at.posZ, 0.0);
        }
        assertEquals(1.0, at.posY, 0.0);
    }

    private static StepLand.Node at(StepLand land, double cell) {
        return land.nodes.stream().filter(node -> node.stands() && node.height == 1.0 && node.region[0] <= cell + 0.5 && node.region[1] >= cell + 0.5 && node.part != land.start.part).findFirst().get();
    }

    private static StepBoard alongAPillar() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        for (int z = 0; z <= 2; z++) {
            world.set(3, 0, z, STONE);
            world.set(-1, 0, z, STONE);
            world.set(5, 0, z, STONE);
            world.set(6, 0, z, STONE);
            for (int x = 0; x <= 2; x++) {
                for (int y = 0; y <= 4; y++) {
                    world.set(x, y, z, STONE);
                }
            }
        }
        for (int x = 0; x <= 3; x++) {
            for (int y = 0; y <= 4; y++) {
                world.set(x, y, 3, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 6.388, 1.0, 0.704, 0.026, -0.0784000015258789, 0.004, 126.0F);
        start.onGround = true;
        start.sprinting = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -1.3, -0.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 0.7, true, true)), 1.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }
}
