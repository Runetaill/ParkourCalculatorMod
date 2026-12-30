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
import java.util.function.Predicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepPlungeTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1});
    private static final long NANOS = 10_000_000_000L;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 20, 20);

    private StepBoard board() {
        for (int x = 3; x <= 9; x++) {
            for (int y = -1; y <= 5; y++) {
                world.set(x, y, -1, STONE);
            }
        }
        world.set(3, 1, 0, WATER);
        world.set(6, 1, 0, WATER);
        world.set(9, 0, 0, STONE);
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 8.7, 10.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, -3.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    private static StepLand.Node node(StepBoard board, double x, Predicate<StepLand.Node> kind) {
        return board.map.nodes.stream().filter(kind).filter(node -> node.region[0] < x && node.region[1] > x).findFirst().get();
    }

    private void lands(StepBoard board, StepLand.Node ledge) {
        StepLand.Node pool = node(board, 3.5, StepLand.Node::boosts);
        StepLand.Node next = node(board, 6.5, StepLand.Node::dips);
        assertTrue(StepPlunge.asks(pool, next));
        List<StepArrival> all = new StepPlunge(board, board.start, ledge, pool, next, 0).lands(NANOS);
        assertEquals(ledge == null ? 2 : 3, all.size());
        FastPlayer p = board.start.player.copy();
        StepArrival before = board.start;
        for (StepArrival at : all) {
            assertSame(before, at.before);
            for (int i = 0; i < at.keys.length; i++) {
                p.yaw = at.yaws[i];
                Movement189.on(world).tick(p, at.keys[i]);
            }
            assertEquals(p.posX, at.player.posX, 0.0);
            assertEquals(p.posY, at.player.posY, 0.0);
            assertEquals(p.posZ, at.player.posZ, 0.0);
            before = at;
        }
        assertEquals(0.3, all.get(all.size() - 2).player.motionY, 1.0e-3);
        assertSame(next, before.node);
        assertTrue(StepAsks.goal(next).soaks(p, world));
    }

    @Test(timeout = 60000)
    public void aJumpIsKickedOutOfFloatingWaterIntoTheNext() {
        for (int x = -4; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        lands(board(), null);
    }

    @Test(timeout = 60000)
    public void theJumpOntoTheLedgeBeforeTheWaterIsSearchedToo() {
        for (int x = -6; x <= -3; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(0, 0, 0, STONE);
        StepBoard board = board();
        lands(board, node(board, 0.5, StepLand.Node::stands));
    }

    @Test(timeout = 60000)
    public void aPlayerWhoSlipsOffTheLadderOnlyGoesDownFromIt() {
        for (int y = 1; y <= 4; y++) {
            world.set(1, y, 0, LADDER);
            world.set(2, y, 0, STONE);
        }
        for (int x = -4; x <= 1; x++) {
            world.set(x, 0, 0, STONE);
        }
        StepBoard board = board();
        StepLand.Node rung = board.map.nodes.stream().filter(node -> node.hangs() && node.height == 2.0).findFirst().get();
        StepMap.Step up = board.steps.from(rung).stream().filter(step -> step.to.height > 2.0).findFirst().get();
        StepMap.Step down = board.steps.from(rung).stream().filter(step -> step.to.height < 2.0).findFirst().get();
        StepArrival at = new StepArrival(board.start, rung, board.start.player.copy(), new int[1], new float[1]);
        assertFalse(StepScout.slips(at, up));
        at.slips = true;
        assertTrue(StepScout.slips(at, up));
        assertFalse(StepScout.slips(at, down));
    }
}
