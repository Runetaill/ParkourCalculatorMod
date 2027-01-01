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
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepWeighTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double RESTS = -0.0784000015258789;

    @Test(timeout = 60000)
    public void aPlannedBounceThatNoLandingCanMakeLeavesThePlanBeforeItIsTried() {
        StepBoard board = overASlime(8, 6);
        StepMap.Step up = board.step(top(board, 3, 1.0), top(board, 8, 7.0));
        double least = up.weakest();
        assertTrue(up.carried(least + 0.01));
        assertTrue(board.back.weighs(bounces(board, up.from, least + 0.01), up.to, board.back.goal(board, up), null, 0.3, 24, 1, 25_000_000L) == 0);
        assertTrue(board.back.weighs(bounces(board, up.from, least + 0.4), up.to, board.back.goal(board, up), null, 0.3, 24, 1, 25_000_000L) > 0);
        up.weighed = up.weighed.with(Double.NEGATIVE_INFINITY, least + 0.02, StepMap.NEVER);
        assertFalse(up.carried(least + 0.01));
        assertTrue(up.carried(least + 0.4));
        assertTrue(up.weakest() > least + 0.02);
    }

    @Test(timeout = 60000)
    public void aBounceWithoutALandingInAFewTriesGetsDearerButStaysOpen() {
        StepBoard board = overASlime(8, 6);
        StepMap.Step up = board.step(top(board, 3, 1.0), top(board, 8, 7.0));
        double speed = up.weakest() + 0.005;
        double before = up.cost(speed);
        StepArrival bouncing = bounces(board, up.from, speed);
        assertFalse(board.weigh.unseen(up, bouncing));
        assertFalse(board.weigh.closes(up, bouncing));
        assertTrue(board.weigh.unseen(up, bouncing));
        assertTrue(up.carried(speed));
        assertTrue(up.cost(speed) > before);
    }

    @Test(timeout = 60000)
    public void aBounceNoFallBeforeItLandsRightForGetsDearerOnlyAtThatStrength() {
        StepBoard board = overASlime(8, 6);
        StepMap.Step up = board.step(top(board, 3, 1.0), top(board, 8, 7.0));
        double speed = up.weakest() + 0.05;
        double before = up.cost(speed + 0.1);
        StepArrival bouncing = bounces(board, up.from, speed);
        board.weigh.misses(up, bouncing);
        assertTrue(board.weigh.unseen(up, bouncing));
        assertTrue(up.carried(speed));
        assertFalse(board.weigh.unseen(up, bounces(board, up.from, speed + 0.1)));
        assertEquals(before, up.cost(speed + 0.1), 0.0);
    }

    @Test(timeout = 60000)
    public void aSlimeThatComesBackLaterWithoutAClickIsWeighedInTheWorldThatHasIt() {
        FastWorld later = slimeWorld(8, 6);
        FastWorld now = later.copy();
        now.set(3, 0, 0, BlockKind.EMPTY);
        FastWorld[] timeline = new FastWorld[100];
        Arrays.fill(timeline, later);
        Arrays.fill(timeline, 0, 5, now);
        StepBoard board = board(now, timeline, 8, 7.0);
        StepMap.Step up = board.step(top(board, 3, 1.0), top(board, 8, 7.0));
        assertTrue(up.from.moved());
        double speed = up.weakest() + 0.4;
        StepArrival early = StepScout.springs(board, up.from, speed, 2);
        StepArrival late = StepScout.springs(board, up.from, speed, 50);
        assertTrue(board.worlds(early).at(2) == later);
        assertTrue(board.worlds(late).at(50) == later);
        assertFalse(board.weigh.closes(up, early));
        assertFalse(board.weigh.closes(up, late));
    }

    @Test
    public void aFallAcrossTheSlimeCannotLeaveItSideways() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(3, 8, -6, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(9, 3, 0, STONE);
        StepBoard board = board(world, 9, 4.0);
        StepLand.Node slime = top(board, 3, 1.0);
        StepLand.Node high = board.map.nodes.stream().filter(node -> node.stands() && node.height == 9.0).findFirst().get();
        StepFall fall = StepFall.onto(high, slime, 1.0);
        FastPlayer across = bounces(board, slime, 0.9).player;
        across.motionX = 0.0;
        across.motionZ = 0.25;
        FastPlayer sideways = across.copy();
        sideways.motionX = 0.25;
        sideways.motionZ = 0.0;
        assertTrue(fall.gives(across));
        assertFalse(fall.gives(sideways));
        assertTrue(StepFall.onto(slime, slime, 1.0) == null);
    }

    @Test
    public void aBounceOutOfReachAfterOneFallStaysCheapAfterAnother() {
        StepBoard board = overASlime(8, 6);
        StepMap.Step up = board.step(top(board, 3, 1.0), top(board, 8, 7.0));
        double speed = up.weakest() + 0.4;
        StepArrival bouncing = bounces(board, up.from, speed);
        assertFalse(board.weigh.closes(up, bouncing));
        assertFalse(board.weigh.unseen(up, bouncing));
    }

    @Test
    public void aBounceThatIsOnlyTooStrongLeavesTheWeakerOnesOpen() {
        StepBoard board = overASlime(6, 3);
        StepMap.Step up = board.step(top(board, 3, 1.0), top(board, 6, 4.0));
        double least = up.weakest();
        double cost = up.cost(1.0);
        up.weighed = up.weighed.with(0.98, 1.01, StepMap.NEVER).with(0.88, 0.92, 60.0);
        assertFalse(up.carried(1.0));
        assertTrue(up.carried(0.9));
        assertEquals(least, up.weakest(), 0.0);
        assertEquals(cost + 60.0, up.cost(0.9), 0.0);
        assertEquals(cost, up.cost(0.8), 0.0);
    }

    @Test
    public void aSlimeReachedFromASlimeBouncesAsHighAsTheBestLandingBelowTheStrongestBounce() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 2, 0, SLIME);
        world.set(9, 3, 0, STONE);
        StepBoard board = board(world, 9, 4.0);
        StepLand.Node low = top(board, 3, 1.0);
        double best = 0.0;
        for (double up = StepLand.JUMP; up <= low.bounce; up += 0.001) {
            best = StepFlight.apex(up, board.map.cut) < 2.0 ? best : Math.max(best, StepBounces.strength(up, 2.0));
        }
        assertTrue(top(board, 6, 3.0).bounce >= best - 0.002);
    }

    @Test(timeout = 20000)
    public void oneLookTellsWhichBlocksABounceReaches() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 24, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        world.set(3, 3, 5, STONE);
        world.set(0, 6, 0, STONE);
        StepBoard board = board(world, 6, 4.0);
        StepLand.Node slime = top(board, 3, 1.0);
        StepLand.Node near = top(board, 6, 4.0);
        StepLand.Node beside = board.map.nodes.stream().filter(node -> node.stands() && node.height == 4.0 && node.region[2] >= 4.0).findFirst().get();
        StepLand.Node high = top(board, 0, 7.0);
        assertEquals(new HashSet<StepLand.Node>(Arrays.asList(near, beside)), sprays(board, slime, 0.9, near, beside, high));
        assertEquals(new HashSet<StepLand.Node>(Arrays.asList(near, beside, high)), sprays(board, slime, 1.25, near, beside, high));
    }

    private static Set<StepLand.Node> sprays(StepBoard board, StepLand.Node slime, double up, StepLand.Node... exits) {
        return new StepSpray(board.worlds, 0, slime, up).lands(bounces(board, slime, up).player, Arrays.asList(exits), 300, () -> false);
    }

    private static StepArrival bounces(StepBoard board, StepLand.Node slime, double up) {
        FastPlayer p = board.start.player.copy();
        Movement189.on(board.task.world).reset(p, slime.x, slime.height, slime.z, 0.0, up, 0.0, -90.0F);
        p.onGround = true;
        return StepArrival.guess(slime, p, 0);
    }

    private static StepLand.Node top(StepBoard board, int x, double height) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.height == height && node.region[0] <= x + 0.5 && node.region[1] >= x + 0.5).findFirst().get();
    }

    private static StepBoard overASlime(int far, int up) {
        return board(slimeWorld(far, up), far, up + 1.0);
    }

    private static FastWorld slimeWorld(int far, int up) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 24, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(far, up, 0, STONE);
        return world;
    }

    private static StepBoard board(FastWorld world, int x, double height) {
        return board(world, null, x, height);
    }

    private static StepBoard board(FastWorld world, FastWorld[] timeline, int x, double height) {
        FastPlayer start = new FastPlayer();
        int y = world.at(0, 24, 0) == STONE ? 25 : 10;
        Movement189.on(world).reset(start, 0.5, y, 0.5, 0.0, RESTS, 0.0, -90.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), height);
        return RouteSteps.board(new RouteEngine.Task(world, timeline, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }
}
