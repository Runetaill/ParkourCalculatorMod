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
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepCornerTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 5, 0.6F, new double[]{0, 0, 0, 0.125, 1, 1});
    private static final BlockKind PANE = BlockKind.of("minecraft:stained_glass_pane", 0, 0.6F, new double[]{0.4375, 0, 0.4375, 0.5625, 1, 0.5625});
    private static final BlockKind SOUTH_LADDER = BlockKind.of("minecraft:ladder", 3, 0.6F, new double[]{0, 0, 0, 1, 1, 0.125});
    private static final int CATCHES = 8;
    private static final long SLICE_NANOS = 100_000_000L;
    private static final int SLICES = 200;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);

    @Test
    public void aLadderOnTheFarSideOfItsWallIsCaughtFromBeside() {
        for (int x = -4; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int y = 0; y <= 5; y++) {
            world.set(3, y, 0, STONE);
            world.set(4, y, 0, LADDER);
        }
        StepBoard board = board(-1.5, 1.0, 4, 3.0);
        StepLand.Node ladder = board.map.nodes.stream().filter(node -> node.hangs() && node.x > 4.0 && node.height == 1.0).findFirst().get();
        StepArrival got = sliced(board, Collections.<StepLand.Node>emptyList(), ladder);
        assertTrue(got.node.hangs());
        assertSame(ladder.group, got.node.group);
        replays(board, got);
    }

    @Test
    public void aFallOntoSlimeIsAimedSoThatTheBounceGetsUpBehindIt() {
        world.set(-1, 9, 0, STONE);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(5, 4, 2, STONE);
        StepBoard board = board(-0.5, 10.0, 5, 5.0);
        StepLand.Node slime = board.map.nodes.stream().filter(node -> node.slime).findFirst().get();
        StepLand.Node up = board.map.nodes.stream().filter(node -> node.stands() && node.height == 5.0).findFirst().get();
        StepArrival got = sliced(board, Collections.singletonList(slime), up);
        assertSame(up, got.node);
        replays(board, got);
    }

    @Test
    public void aBounceOntoTheGoalIsLandedTogetherWithTheFallBeforeIt() {
        world.set(-1, 9, 0, STONE);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(5, 4, 2, STONE);
        StepBoard board = board(-0.5, 10.0, 5, 5.0);
        StepLand.Node slime = board.map.nodes.stream().filter(node -> node.slime).findFirst().get();
        StepLand.Node up = board.map.nodes.stream().filter(node -> node.aim).findFirst().get();
        FastPlayer far = board.start.player.copy();
        Movement189.on(world).reset(far, 2.8, 1.0, 0.2, -0.1, 0.98, -0.1, -90.0F);
        far.onGround = true;
        StepArrival via = new StepArrival(board.start, slime, far, new int[20], new float[20]);
        StepMap.Step step = board.step(slime, up);
        assertTrue(StepCorners.asks(via, step));
        StepArrival got = null;
        for (int i = 0; i < 20 && got == null; i++) {
            got = board.corners.lands(via, step, 0);
        }
        assertSame(up, got.node);
        assertSame(slime, got.before.node);
        StepArrival first = got;
        while (first.before != null) {
            first = first.before;
        }
        assertSame(board.start, first);
        replays(board, got);
        assertTrue(board.takes(got));
    }

    @Test
    public void theWayAroundAWallIsLongerThanTheStraightLineAndTheOpenOneIsNot() {
        for (int z = -2; z <= 2; z++) {
            for (int y = 0; y <= 5; y++) {
                world.set(3, y, z, STONE);
            }
        }
        StepAround around = new StepAround(world, new double[][]{{4.3, 4.7, 0.3, 0.7}}, 1.0, 3.0, false);
        FastPlayer behind = new FastPlayer();
        Movement189.on(world).setPosition(behind, 2.0, 1.0, 0.5);
        FastPlayer beside = new FastPlayer();
        Movement189.on(world).setPosition(beside, 6.0, 1.0, 0.5);
        assertTrue(around.left(behind, 2.3) > 4.0);
        assertEquals(1.3, around.left(beside, 1.3), 1.0e-9);
    }

    @Test
    public void aLadderCaughtOneRungLowerCountsForThatRung() {
        StepBoard board = lowCatch();
        StepArrival via = pane(board);
        StepMap.Step low = rung(board, via, 1);
        StepMap.Step high = rung(board, via, 2);
        StepSearch steps = new StepSearch(board);
        for (int i = 0; i < CATCHES && !low.landed(); i++) {
            assertFalse(steps.corners(via, high, 1));
        }
        assertTrue(low.landed());
        assertFalse(board.there(low.to).isEmpty());
        assertFalse(high.landed());
        assertTrue(board.there(high.to).isEmpty());
    }

    @Test
    public void theLookAheadNotesACatchAtTheRungWhereThePlayerHangs() {
        StepBoard board = lowCatch();
        StepArrival via = pane(board);
        StepMap.Step low = rung(board, via, 1);
        StepMap.Step high = rung(board, via, 2);
        StepScout scout = new StepScout(board);
        high.look = new StepScout.Look();
        low.look = new StepScout.Look();
        StepSearch steps = new StepSearch(board);
        for (int i = 0; i < CATCHES && !low.landed(); i++) {
            scout.search(steps, new StepScout.Ahead(high, via, high.look, StepScout.LEAP_LEVELS, false));
        }
        assertTrue(low.landed());
        assertFalse(low.look.lands.isEmpty());
        assertTrue(low.look.lands.stream().allMatch(landing -> landing.node == low.to));
        assertTrue(high.look.lands.stream().allMatch(landing -> landing.node == high.to));
    }

    @Test
    public void aBlockTooFarForAStepOffTheLadderIsReachedByClimbingOffItWithSpeed() {
        climbsOff(-1, 0.35);
    }

    @Test
    public void theWayOffTheLadderIsFoundFromItsFarEdgeToo() {
        climbsOff(1, 0.137);
    }

    private void climbsOff(int side, double z) {
        for (int y = 0; y <= 3; y++) {
            world.set(-1, y, 0, STONE);
            world.set(0, y, 0, LADDER);
            world.set(0, y, side, STONE);
        }
        world.set(3, 0, 1, STONE);
        StepBoard board = board(0.5, 5.0, 3, 1.0);
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.741, 3.068, z, 0.042, 0.04, -0.003, 90.0F);
        StepLand.Node ladder = board.map.nodes.stream().filter(node -> node.hangs() && node.height == 3.0).findFirst().get();
        StepArrival via = new StepArrival(board.start, ladder, player, new int[1], new float[1]);
        StepLand.Node block = board.map.nodes.stream().filter(node -> node.stands() && node.height == 1.0).findFirst().get();
        StepMap.Step step = board.steps.from(ladder).stream().filter(one -> one.to == block && !one.beside).findFirst().get();
        assertTrue(StepCorners.asks(via, step));
        StepCorner corner = new StepCorner(board, via, Collections.<StepLand.Node>emptyList(), block, Collections.singleton(block), 0, Double.NEGATIVE_INFINITY, 7L);
        StepArrival got = sliced(corner);
        assertSame(block, got.node);
        replays(board, got);
    }

    @Test
    public void theQuickCheckAsksTheClimbOffALadderBeforeItDoubtsTheJump() {
        for (int y = 0; y <= 3; y++) {
            world.set(-1, y, 0, STONE);
            world.set(0, y, 0, LADDER);
        }
        world.set(3, 0, 0, STONE);
        StepBoard board = board(0.5, 5.0, 3, 1.0);
        StepLand.Node ladder = board.map.nodes.stream().filter(node -> node.hangs() && node.height == 2.0).findFirst().get();
        StepMap.Step step = board.steps.from(ladder).stream().filter(one -> one.to.stands() && one.to.height == 1.0 && one.to.x > 2.0 && !one.beside).findFirst().get();
        for (int y = 0; y <= 6; y++) {
            for (int z = -6; z <= 6; z++) {
                world.set(2, y, z, STONE);
            }
        }
        List<StepArrival> from = new ArrayList<StepArrival>();
        assertNotEquals(StepAsks.Answer.YES, checks(new StepAsks(world, board.start.player, () -> false), step));
        assertEquals(StepAsks.Answer.YES, checks(new StepAsks(world, board.start.player, () -> false).turning((via, run, nanos, ends) -> from.add(via)), step));
        assertTrue(from.get(0).node.hangs());
        assertTrue(StepCorners.asks(from.get(0), step));
    }

    @Test
    public void theQuickCheckAlsoJumpsFromLandingsThatWentPastTheEdgeInMotion() {
        for (int x = -4; x <= 4; x += 4) {
            world.set(x, 0, 0, STONE);
        }
        StepBoard board = board(-3.5, 1.0, 4, 1.0);
        StepLand.Node middle = board.map.nodes.stream().filter(node -> node.stands() && node.x > 0.0 && node.x < 1.0).findFirst().get();
        StepMap.Step step = board.steps.from(middle).stream().filter(one -> one.to.x > 3.0 && !one.beside).findFirst().get();
        for (int y = 0; y <= 6; y++) {
            for (int z = -6; z <= 6; z++) {
                world.set(2, y, z, STONE);
            }
        }
        List<StepArrival> from = new ArrayList<StepArrival>();
        StepAsks asks = new StepAsks(world, board.start.player, () -> false).turning((via, run, nanos, ends) -> {
            if (from.size() < 1000) {
                from.add(via);
            }
            return false;
        }).into(node -> board.steps.into(node));
        assertNotEquals(StepAsks.Answer.YES, checks(asks, step));
        double edge = middle.rects[0][1];
        assertTrue(from.stream().anyMatch(via -> via.player.posX > edge + 0.1 && Math.hypot(via.player.motionX, via.player.motionZ) >= 0.2));
        assertTrue(from.stream().allMatch(via -> via.player.posX <= edge + 0.3));
    }

    private static StepAsks.Answer checks(StepAsks asks, StepMap.Step step) {
        StepAsks.Answer first = asks.lands(Collections.singletonList(step));
        return first == StepAsks.Answer.MAYBE ? asks.lands(Collections.singletonList(step)) : first;
    }

    private StepBoard lowCatch() {
        world.set(0, 0, 0, PANE);
        world.set(3, 1, 2, SOUTH_LADDER);
        world.set(3, 2, 2, SOUTH_LADDER);
        world.set(3, 2, 1, STONE);
        return board(0.5, 1.0, 3, 3.0);
    }

    private StepArrival pane(StepBoard board) {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.360, 1.0, 0.455, 0.128, -0.0784000015258789, -0.029, -90.0F);
        player.onGround = true;
        player.sprinting = true;
        StepLand.Node pane = board.map.nodes.stream().filter(node -> node.stands() && node.height == 1.0).findFirst().get();
        return new StepArrival(board.start, pane, player, new int[0], new float[0]);
    }

    private static StepMap.Step rung(StepBoard board, StepArrival via, int height) {
        return board.steps.from(via.node).stream().filter(step -> step.to.hangs() && step.to.height == height && !step.beside).findFirst().get();
    }

    private StepArrival sliced(StepBoard board, List<StepLand.Node> between, StepLand.Node to) {
        return sliced(new StepCorner(board, board.start, between, to, Collections.singleton(to), 0, Double.NEGATIVE_INFINITY, 7L));
    }

    private static StepArrival sliced(StepCorner corner) {
        List<StepArrival> landings = new ArrayList<StepArrival>();
        for (int i = 0; i < SLICES && landings.isEmpty(); i++) {
            long end = System.nanoTime() + SLICE_NANOS;
            corner.lands(() -> System.nanoTime() > end, 1, landings);
        }
        assertFalse(landings.isEmpty());
        return landings.get(0);
    }

    private void replays(StepBoard board, StepArrival got) {
        FastPlayer p = board.worlds(got.before).plays(got.before, got.keys, got.yaws);
        assertEquals(got.player.posX, p.posX, 0.0);
        assertEquals(got.player.posY, p.posY, 0.0);
        assertEquals(got.player.posZ, p.posZ, 0.0);
    }

    private StepBoard board(double startX, double startY, int far, double height) {
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, far - 0.3, far + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 3.3, true, true)), height);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, startX, startY, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }
}
