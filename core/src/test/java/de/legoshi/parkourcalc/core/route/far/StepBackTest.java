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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepBackTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long SLICE_NANOS = 200_000_000L;
    private static final int SLICES = 100;

    private final FastWorld world = new FastWorld(-40, -10, -40, 40, 40, 40);

    private StepBoard board() {
        for (int x = -4; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(7, 0, 0, STONE);
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 6.7, 8.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, stands(2.5), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    private FastPlayer stands(double x) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, x, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        out.onGround = true;
        return out.following();
    }

    private StepBack.Answer asked(StepBoard board, StepMap.Step step) {
        StepBack.Answer got = board.back.lands(board, board.start, step, SLICE_NANOS);
        for (int i = 1; i < SLICES && !got.lands(); i++) {
            got = board.back.lands(board, board.start, step, SLICE_NANOS);
        }
        return got;
    }

    @Test(timeout = 60000)
    public void aJumpOverFourBlocksLandsFromAStandstillAtTheEdge() {
        StepBoard board = board();
        StepLand.Node far = board.map.nodes.stream().filter(node -> node.stands() && node.x > 6.0).findFirst().get();
        StepMap.Step step = board.step(board.start.node, far);
        assertNotNull(step);
        StepBack.Answer got = asked(board, step);
        assertTrue(got.lands());
        StepArrival last = got.landings.get(got.landings.size() - 1);
        assertSame(far, last.node);
        List<StepArrival> legs = new ArrayList<StepArrival>();
        for (StepArrival leg = last; leg != board.start; leg = leg.before) {
            assertNotNull(leg);
            legs.add(0, leg);
        }
        FastPlayer at = board.start.player.copy();
        for (StepArrival leg : legs) {
            FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, at, leg.keys, leg.yaws);
            at = states[leg.keys.length];
            assertEquals(leg.player.posX, at.posX, 0.0);
            assertEquals(leg.player.posZ, at.posZ, 0.0);
        }
        assertTrue(at.onGround);
        assertEquals(1.0, at.posY, 0.0);
        assertTrue(at.posX + " " + at.posZ, at.posX >= 6.7 && at.posX <= 8.3 && at.posZ >= -0.3 && at.posZ <= 1.3);
    }
}
