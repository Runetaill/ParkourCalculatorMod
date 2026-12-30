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
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepSlowTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    @Test(timeout = 60000)
    public void aSlimeLandingTooSlowForTheNextBlockIsLandedAgainAtOnce() {
        StepBoard board = overASlimeAndOn();
        StepArrival slow = bounce(board, 2.8, -0.1, 0.9);
        StepMap.Step up = board.step(slow.node, top(board, 6, 4.0));
        new StepSearch(board).search(slow, up);
        List<StepArrival> there = board.there(up.to);
        assertFalse(there.isEmpty());
        assertSame(slow.node, there.get(0).before.node);
        assertTrue(there.get(0).before != slow);
    }

    @Test(timeout = 60000)
    public void aBounceNoLandingCanMakeIsNotPlannedAgain() {
        StepBoard board = overASlime(6);
        StepArrival weak = bounce(board, 3.5, 0.1, 0.62);
        StepLand.Node far = top(board, 6, 4.0);
        assertFalse(board.back.barren(weak, far));
        for (int i = 0; i < 10 && !board.back.barren(weak, far); i++) {
            board.back.sprung(weak, far, board.back.goal(far));
        }
        assertTrue(board.back.barren(weak, far));
        assertFalse(board.back.barren(bounce(board, 3.5, 0.1, 0.95), far));
    }

    @Test(timeout = 60000)
    public void aHigherBounceIsAskedForOnceTheJumpTheWeakOneReachesGotDear() {
        StepBoard board = betweenALowAndAHighBlock();
        StepArrival weak = bounce(board, 3.5, 0.1, 0.7);
        StepMap.Step low = board.step(weak.node, top(board, 6, 4.0));
        StepSearch search = new StepSearch(board);
        search.stronger(weak, low, false);
        assertTrue(higher(board).isEmpty());
        low.spends(60_000_000_000L);
        for (int i = 0; i < 10 && higher(board).isEmpty(); i++) {
            search.stronger(weak, low, false);
        }
        assertFalse(higher(board).isEmpty());
        assertTrue(higher(board).get(0).before.player.motionY > 0.75);
    }

    private static StepBoard betweenALowAndAHighBlock() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        world.set(3, 4, 2, STONE);
        world.set(6, 4, 3, STONE);
        world.set(10, 4, 1, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 10.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        return board(world, start, 10, 5.0);
    }

    private static List<StepArrival> higher(StepBoard board) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.height == 5.0).flatMap(node -> board.there(node).stream()).collect(Collectors.toList());
    }

    private static StepArrival bounce(StepBoard board, double x, double speed, double up) {
        FastPlayer landed = board.start.player.copy();
        Movement189.on(board.task.world).reset(landed, x, 1.0, 0.5, speed, up, 0.0, -90.0F);
        landed.onGround = true;
        return new StepArrival(board.start, top(board, 3, 1.0), landed, new int[20], new float[20]);
    }

    private static StepLand.Node top(StepBoard board, int x, double height) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.height == height && node.region[0] <= x + 0.5 && node.region[1] >= x + 0.5).findFirst().get();
    }

    private static StepBoard overASlimeAndOn() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        world.set(9, 3, 0, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 10.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        return board(world, start, 9, 4.0);
    }

    private static StepBoard overASlime(int far) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(far, 3, 0, STONE);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 10.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        return board(world, start, far, 4.0);
    }

    private static StepBoard board(FastWorld world, FastPlayer start, int x, double height) {
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 2.3, true, true)), height);
        return RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }
}
