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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepOnTheRunTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-40, -10, -40, 40, 40, 40);

    private StepBoard board(int on) {
        for (int x = -4; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(5, 0, 0, STONE);
        world.set(10, 0, 3, STONE);
        for (int x = 13; x <= on; x += 3) {
            world.set(x, 0, 0, STONE);
        }
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, on - 0.3, on + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, stands(0.5), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    private FastPlayer stands(double x) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, x, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        out.onGround = true;
        return out.following();
    }

    private StepLand.Node top(StepBoard board, int x) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.region[0] < x + 0.5 && node.region[1] > x + 0.5).findFirst().get();
    }

    @Test
    public void aJumpThatNeedsTheSpeedOfTheOneBeforeLandsFromThePlaceBefore() {
        StepBoard board = board(10);
        StepMap.Step step = board.step(top(board, 5), top(board, 10));
        List<StepArrival> landings = new ArrayList<>();
        assertTrue(new StepSearch(board).onTheRun(StepArrival.guess(top(board, 0), stands(0.5), 0), Arrays.asList(step.from), step, board.back.goal(step.to), 5_000_000_000L, landings));
        assertSame(step.to, landings.get(0).node);
        assertSame(step.from, landings.get(0).before.node);
    }

    @Test
    public void lookingAheadStartsTheRunAwayFromTheEdge() {
        StepBoard board = board(37);
        StepMap.Step step = board.step(top(board, 5), top(board, 10));
        StepArrival edge = StepArrival.guess(top(board, 0), stands(3.29), 0);
        StepArrival via = new StepArrival(edge, step.from, stands(5.5), new int[0], new float[0]);
        List<StepArrival> landings = new ArrayList<>();
        assertTrue(board.scout.runs(new StepSearch(board), via, step, landings));
        assertEquals(-0.5, landings.get(0).before.before.player.posX, 1.0);
    }

    @Test
    public void onlyTheFirstLooksFromStandstillStopAtAJumpTheQuickCheckDoubts() {
        StepBoard board = board(37);
        StepMap.Step step = board.step(top(board, 5), top(board, 10));
        StepArrival rests = StepArrival.guess(step.from, stands(5.5), 0);
        StepArrival real = new StepArrival(rests, step.from, stands(5.5), new int[0], new float[0]);
        board.probed.put(StepProbe.key(step), 1);
        assertFalse(board.scout.refuses(step, rests, 0));
        assertTrue(board.scout.refuses(step, rests, 1));
        assertTrue(board.scout.refuses(step, rests, 2));
        assertFalse(board.scout.refuses(step, rests, 3));
        assertFalse(board.scout.refuses(step, real, 1));
        board.probed.put(StepProbe.key(step), StepProbe.LANDED);
        assertFalse(board.scout.refuses(step, rests, 1));
    }

    @Test
    public void aSecondThreadDoesNotRepeatTheLookFromStandstillThatRuns() {
        StepBoard board = board(37);
        assertTrue(board.scout.next() != null);
        board.scout.plan().stream().filter(step -> step.look != null).forEach(step -> step.look.level = 1);
        List<StepMap.Step> looked = new ArrayList<>();
        for (StepScout.Ahead ahead = board.scout.next(); ahead != null && looked.size() < 60; ahead = board.scout.next()) {
            if (ahead.step.from != board.map.start) {
                looked.add(ahead.step);
            }
        }
        assertFalse(looked.isEmpty());
        assertEquals(looked.size(), looked.stream().distinct().count());
    }

    @Test
    public void aFallOntoSlimeAndTheBounceBehindItLandTogether() {
        for (int x = -1; x <= 1; x++) {
            world.set(x, 20, 0, STONE);
        }
        world.set(5, 6, 0, SLIME);
        world.set(1, 13, 5, STONE);
        for (int x = 1; x >= -34; x -= 3) {
            world.set(x, 13, 5, STONE);
        }
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -32.3, -30.7, true, true),
                Constraint.range(Constraint.Field.Z, 4.7, 6.3, true, true)), 14.0);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 21.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        StepLand.Node slime = board.map.nodes.stream().filter(node -> node.slime).findFirst().get();
        StepLand.Node ledge = board.map.nodes.stream().filter(node -> node.stands() && node.height == 14.0 && node.region[1] > 1.5).findFirst().get();
        StepMap.Step fall = board.step(board.map.start, slime);
        StepArrival from = StepArrival.guess(board.map.start, start.following(), 0);
        List<StepArrival> falls = board.leaps.solves(from, fall, Double.NEGATIVE_INFINITY, 2_000_000_000L);
        List<StepArrival> landings = new ArrayList<>();
        assertTrue(board.scout.runs(new StepSearch(board), falls.get(0), board.step(slime, ledge), landings));
        assertSame(ledge, landings.get(0).node);
        assertSame(slime, landings.get(0).before.node);
    }

    @Test
    public void aFallOntoSlimeMayGoOverThePlaceBeside() {
        world.set(0, 20, 0, STONE);
        world.set(2, 20, 0, STONE);
        world.set(0, 20, 9, STONE);
        world.set(5, 6, 0, SLIME);
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 6.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 7.0);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 21.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        StepLand.Node slime = board.map.nodes.stream().filter(node -> node.slime).findFirst().get();
        List<StepLand.Node> beside = StepBack.stepsAside(board, board.map.start, slime);
        assertEquals(1, beside.size());
        assertEquals(2.5, beside.get(0).x, 0.01);
    }
}
