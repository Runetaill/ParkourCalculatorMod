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
        return board(2.5, 7);
    }

    private StepBoard board(double start, int far) {
        return board(start, 0.5, far);
    }

    private StepBoard board(double startX, double startZ, int far) {
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, far - 0.3, far + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, stands(startX, startZ), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    private StepLand.Node top(StepBoard board, int x, int z) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.region[0] < x + 0.5 && node.region[1] > x + 0.5 && node.region[2] < z + 0.5 && node.region[3] > z + 0.5).findFirst().get();
    }

    private StepLand.Node top(StepBoard board, int x) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.region[0] < x + 0.5 && node.region[1] > x + 0.5).findFirst().get();
    }

    private FastPlayer stands(double x, double z) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, x, 1.0, z, 0.0, -0.0784000015258789, 0.0, -90.0F);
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

    private void replays(StepBoard board, StepArrival last) {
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
        replays(board, last);
        assertTrue(last.player.posX + " " + last.player.posZ, last.player.posX >= 6.7 && last.player.posX <= 8.3 && last.player.posZ >= -0.3 && last.player.posZ <= 1.3);
    }

    @Test(timeout = 60000)
    public void aJumpThatNeedsSpeedTakesItsRunUpFromTheBlocksBehind() {
        for (int x = -8; x <= -2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(2, 0, 0, STONE);
        world.set(6, 0, 0, STONE);
        world.set(11, 0, 0, STONE);
        StepBoard board = board(-5.5, 11);
        StepLand.Node takeoff = top(board, 6);
        StepLand.Node far = top(board, 11);
        StepMap.Step step = board.step(takeoff, far);
        assertNotNull(step);
        List<StepBack.Way> ways = StepBack.ways(board, top(board, -6), takeoff, far);
        StepBack.Way way = ways.stream().filter(one -> one.over.size() == 2).findFirst().get();
        assertSame(board.start, way.from);
        assertEquals(Arrays.asList(top(board, 2), takeoff), way.over);
        StepBack.Answer got = board.back.along(board, way, step);
        assertTrue(got.lands());
        assertSame(board.start, got.from);
        assertEquals(3, got.landings.size());
        assertSame(top(board, 2), got.landings.get(0).node);
        assertSame(takeoff, got.landings.get(1).node);
        StepArrival last = got.landings.get(2);
        assertSame(far, last.node);
        replays(board, last);
        assertTrue(last.player.posX + " " + last.player.posZ, last.player.posX >= 10.7 && last.player.posX <= 12.3 && last.player.posZ >= -0.3 && last.player.posZ <= 1.3);
    }

    @Test(timeout = 60000)
    public void aRunUpBlockNobodyStandsOnYetIsLandedOnFirst() {
        for (int x = 0; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(1, 0, -3, STONE);
        world.set(6, 0, 0, STONE);
        world.set(10, 0, 0, STONE);
        StepBoard board = board(1.5, -2.5, 10);
        StepLand.Node side = top(board, 1, -3);
        StepLand.Node run = top(board, 1, 0);
        StepLand.Node takeoff = top(board, 6, 0);
        StepLand.Node far = top(board, 10, 0);
        StepMap.Step step = board.step(takeoff, far);
        assertNotNull(step);
        List<StepBack.Way> ways = StepBack.ways(board, side, takeoff, far);
        StepBack.Way way = ways.stream().filter(one -> one.landsFirst).findFirst().get();
        assertSame(board.start, way.from);
        assertEquals(Arrays.asList(run, takeoff), way.over);
        StepBack.Answer got = board.back.along(board, way, step);
        assertTrue(got.lands());
        assertSame(board.start, got.from);
        assertEquals(3, got.landings.size());
        assertSame(run, got.landings.get(0).node);
        assertSame(takeoff, got.landings.get(1).node);
        StepArrival last = got.landings.get(2);
        assertSame(far, last.node);
        replays(board, last);
    }
}
