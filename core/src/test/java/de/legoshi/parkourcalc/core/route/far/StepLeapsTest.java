package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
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

public class StepLeapsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final BlockKind NORTH_LADDER = BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1});
    private static final BlockKind FENCE = BlockKind.of("minecraft:nether_brick_fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final long NANOS = 3_000_000_000L;
    private static final long SHORT_NANOS = 30_000_000L;
    private static final int ROUNDS = 100;
    private static final double GAP = 2.0;
    private static final int ASKS = 20;
    private static final int MOST_ASKS = 18;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 20, 20);

    private StepBoard board(double x, double west) {
        return board(x, west, 0.5);
    }

    private StepBoard board(double x, double west, double z) {
        return board(x, 1.0, west, 1.0, z);
    }

    private StepBoard board(double x, double y, double west, double height) {
        return board(x, y, west, height, 0.5);
    }

    private StepBoard board(double x, double y, double west, double height, double z) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, x, y, z);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, west - 0.3, west + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, height)), height);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        return new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
    }

    private static StepMap.Step step(StepBoard board, StepLand.Node from, double x, boolean pool) {
        return board.steps.from(from).stream().filter(step -> !step.beside && step.to.boosts() == pool && !step.to.dips() && Math.abs(step.to.x - x) < 0.6).findFirst().get();
    }

    private void replays(StepArrival from, StepArrival landing) {
        FastPlayer player = from.player.copy();
        for (int i = 0; i < landing.keys.length; i++) {
            player.yaw = landing.yaws[i];
            Movement189.on(world).tick(player, landing.keys[i]);
        }
        assertEquals(landing.player.posX, player.posX, 0.0);
        assertEquals(landing.player.posY, player.posY, 0.0);
        assertEquals(landing.player.posZ, player.posZ, 0.0);
        assertEquals(landing.player.motionY, player.motionY, 0.0);
    }

    @Test
    public void aJumpAroundAFenceThatMissesAtFirstIsAskedLongerBeforeItGetsDear() {
        world.set(3, 0, 0, NORTH_LADDER);
        world.set(3, 0, 1, STONE);
        world.set(2, 1, 0, FENCE);
        world.set(2, 2, 0, FENCE);
        world.set(2, 1, 1, STONE);
        world.set(0, 1, 0, NORTH_LADDER);
        world.set(0, 1, 1, STONE);
        int landed = 0;
        for (int i = 0; i < ASKS; i++) {
            StepBoard board = board(3.5, 1.0, 0.0, 2.0, 0.627);
            FastPlayer player = new FastPlayer();
            Movement189.on(world).reset(player, 3.025, 1.0, 0.627, -0.038, -0.0784000015258789, 0.033, 90.0F);
            player.onGround = true;
            player.sprinting = true;
            StepLand.Node top = board.map.nodes.stream().filter(node -> node.stands() && node.height == 1.0 && node.x > 2.9).findFirst().get();
            StepArrival from = new StepArrival(board.start, top, player, new int[0], new float[0]);
            StepMap.Step across = board.steps.from(top).stream().filter(step -> step.to.hangs() && step.to.x < 1.0 && !step.beside).findFirst().get();
            across.look = new StepScout.Look();
            new StepScout(board).search(new StepSearch(board), new StepScout.Ahead(across, from, across.look, 0, false));
            landed += across.landed() ? 1 : 0;
        }
        assertTrue(landed + " landed", landed >= MOST_ASKS);
    }

    @Test
    public void aJumpIntoFloatingWaterKicksOffItsWall() {
        for (int x = -2; x <= 9; x++) {
            for (int y = -1; y <= 5; y++) {
                world.set(x, y, -1, x >= 3 ? STONE : BlockKind.EMPTY);
            }
            world.set(x, 0, 0, x <= 0 || x == 9 ? STONE : BlockKind.EMPTY);
        }
        world.set(3, 1, 0, WATER);
        world.set(6, 1, 0, WATER);
        StepBoard board = board(-1.5, 9.0);
        StepMap.Step into = step(board, board.start.node, 3.5, true);
        assertTrue(StepLeaps.asks(into));
        List<StepArrival> landings = board.leaps.lands(board.start, into, Double.NEGATIVE_INFINITY, NANOS);
        assertFalse(landings.isEmpty());
        replays(board.start, landings.get(0));
        assertEquals(0.3F, landings.get(0).player.motionY, 0.0);
    }

    @Test
    public void aJumpLandsOnSlimeUnderWaterAndBouncesOutOfIt() {
        world.set(-2, 10, 0, STONE);
        world.set(-1, 10, 0, STONE);
        for (int x = 1; x <= 3; x++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, 0, z, SLIME);
                world.set(x, 1, z, WATER);
            }
        }
        for (int x = 5; x <= 7; x++) {
            world.set(x, 3, 0, STONE);
        }
        StepBoard board = board(-1.5, 11.0, 7.0, 4.0);
        StepMap.Step into = board.steps.from(board.start.node).stream().filter(step -> !step.beside && StepBounces.springs(step.to)).findFirst().get();
        StepMap.Step out = board.steps.known(into.to).stream().filter(step -> step.to.height == 4.0).findFirst().get();
        List<StepArrival> landings = board.leaps.together(board.start, new StepMap.Step[]{into, out}, Double.NEGATIVE_INFINITY, NANOS);
        assertFalse(landings.isEmpty());
        replays(board.start, landings.get(0).before);
        replays(landings.get(0).before, landings.get(0));
        assertEquals(4.0, landings.get(0).player.posY, 0.0);
    }

    @Test
    public void aRunUpCarriesOverAKickIntoTheNextWater() {
        for (int x = -4; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int x = 4; x <= 7; x += 3) {
            for (int y = 0; y <= 5; y++) {
                world.set(x, y, -1, STONE);
            }
            world.set(x, 1, 0, WATER);
        }
        world.set(9, 0, 0, STONE);
        StepBoard board = board(-3.5, 9.0);
        StepMap.Step into = step(board, board.start.node, 4.5, true);
        StepMap.Step onward = board.steps.known(into.to).stream().filter(step -> step.to.dips() && Math.abs(step.to.x - 7.5) < 0.6).findFirst().get();
        assertTrue(StepLeaps.asks(onward));
        List<StepArrival> landings = board.leaps.together(board.start, new StepMap.Step[]{into, onward}, Double.NEGATIVE_INFINITY, NANOS);
        assertFalse(landings.isEmpty());
        assertSame(board.start, landings.get(0).before.before);
        replays(board.start, landings.get(0).before);
        replays(landings.get(0).before, landings.get(0));
        assertTrue(landings.get(0).player.inWater);
    }

    @Test
    public void aKickAsksForTheSpeedThatReachesTheNextWaterBeforeSinkingThrough() {
        for (int x = 0; x <= 4; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int y = 0; y <= 5; y++) {
            world.set(7, y, -1, STONE);
        }
        world.set(7, 1, 0, WATER);
        world.set(9, 0, 0, STONE);
        StepLand.Node pool = board(0.5, 9.0).map.nodes.stream().filter(node -> node.x == 7.5 && node.boosts()).findFirst().get();
        double pace = StepLeap.pace(GAP, pool, 1.2);
        assertTrue(stays(pace + 0.03));
        assertFalse(stays(pace - 0.02));
    }

    private boolean stays(double speed) {
        FastPlayer player = new FastPlayer();
        Movement189 movement = Movement189.on(world);
        movement.setPosition(player, 6.7 - GAP, 1.2, 0.5);
        player.motionX = speed;
        player.motionY = 0.3;
        player.yaw = -90.0F;
        for (int i = 0; i < 25; i++) {
            movement.tick(player, player.inWater ? FastMovement.JUMP : FastMovement.W | FastMovement.SPRINT);
        }
        return player.inWater;
    }

    @Test
    public void theCoveredPartOfTheGoalIsNoNearMiss() {
        for (int x = -8; x <= -2; x++) {
            world.set(x, 0, 1, STONE);
        }
        for (int x = -8; x <= 2; x++) {
            for (int y = 1; y <= 5; y++) {
                world.set(x, y, 0, STONE);
            }
        }
        world.set(3, 0, 0, STONE);
        StepBoard board = board(-6.5, 3.0, 1.5);
        StepMap.Step over = step(board, board.start.node, 3.5, false);
        assertTrue(board.leaps.lands(board.start, over, Double.NEGATIVE_INFINITY, NANOS / 10L).isEmpty());
        assertTrue("closest " + board.leaps.closest(), board.leaps.closest() > 0.1);
    }

    @Test
    public void hopsOnTheOwnBlockAreOneJumpWithTheNext() {
        for (int x = -4; x <= 0; x++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        world.set(4, 0, 0, STONE);
        StepBoard board = board(-3.5, 4.0);
        StepMap.Step over = step(board, board.start.node, 4.5, false);
        List<StepArrival> landings = board.leaps.hops(board.start, over, Double.NEGATIVE_INFINITY, NANOS);
        assertFalse(landings.isEmpty());
        assertSame(board.start, landings.get(0).before);
        replays(board.start, landings.get(0));
        assertTrue(landings.get(0).player.onGround);
    }

    @Test
    public void aCloseMissIsSolvedExactlyAfterAHopOnTheOwnBlock() {
        world.set(0, 0, 0, STONE);
        world.set(4, 0, 0, STONE);
        world.set(4, 1, 3, STONE);
        StepBoard board = board(0.5, 4.0);
        StepMap.Step up = board.steps.known(board.start.node).stream().filter(step -> step.to.height == 2.0).findFirst().get();
        List<StepArrival> landings = new ArrayList<StepArrival>();
        for (int round = 0; round < ROUNDS && landings.isEmpty(); round++) {
            landings = board.leaps.solves(board.start, up, Double.NEGATIVE_INFINITY, SHORT_NANOS);
        }
        assertFalse(landings.isEmpty());
        replays(board.start, landings.get(0));
        assertEquals(2.0, landings.get(0).player.posY, 0.0);
    }

    @Test
    public void aLadderCaughtAtItsOpenEdgeIsClimbed() {
        world.set(-3, 0, 0, STONE);
        world.set(-4, 0, 0, STONE);
        for (int y = 1; y <= 3; y++) {
            world.set(0, y, 0, LADDER);
            world.set(1, y, 0, STONE);
        }
        StepBoard board = board(-2.5, 1.0, 1.0, 4.0);
        StepLand.Node low = rung(board, 1);
        StepLand.Node high = rung(board, 2);
        StepMap.Step climb = board.steps.from(low).stream().filter(step -> step.to == high && !step.beside).findFirst().get();
        for (double[] caught : new double[][]{{0.431, 0.994, -0.087, -0.152}, {0.437, 0.976, -0.090, -0.153}}) {
            FastPlayer player = new FastPlayer();
            new Movement189(world).reset(player, caught[0], 1.055, caught[1], caught[2], -0.45, caught[3], 0.0F);
            StepArrival from = StepArrival.guess(low, player, 0);
            for (int round = 0; round < ROUNDS; round++) {
                List<StepArrival> landed = board.leaps.solves(from, climb, Double.NEGATIVE_INFINITY, SHORT_NANOS);
                assertFalse("round " + round, landed.isEmpty());
                replays(from, landed.get(0));
            }
        }
    }

    private static StepLand.Node rung(StepBoard board, int height) {
        return board.map.nodes.stream().filter(node -> node.hangs() && node.height == height && Math.floor(node.x) == 0.0).findFirst().get();
    }
}
