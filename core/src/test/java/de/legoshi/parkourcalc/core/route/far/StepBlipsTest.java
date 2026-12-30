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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepBlipsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind CARPET = BlockKind.of("minecraft:carpet", 0, 0.6F, new double[]{0, 0, 0, 1, 0.0625, 1});
    private static final long NANOS = 10_000_000_000L;
    private static final long SHORT_NANOS = 300_000_000L;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 20, 20);

    private StepBoard board(BlockKind edge) {
        for (int x = 0; x <= 3; x++) {
            world.set(x, 0, 0, STONE);
            world.set(x, 0, -1, STONE);
            for (int y = 0; y <= 5; y++) {
                world.set(x, y, 1, STONE);
            }
        }
        for (int x = 1; x <= 3; x++) {
            world.set(x, 1, -1, edge);
        }
        world.set(0, 2, 0, SLAB);
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -0.3, 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 2.5);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 2.5, edge == CARPET ? 1.0625 : 1.0, -0.5, 0.0, -0.0784000015258789, 0.0, 0.0F);
        start.onGround = true;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    private static StepLand.Node slab(StepBoard board) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.height == 2.5).findFirst().get();
    }

    private static StepArrival start(StepBoard board) {
        return new StepArrival(board.ground.under(board.start.player, board.task.world), board.start.player);
    }

    @Test(timeout = 60000)
    public void aSlabHigherThanAJumpIsReachedByBlipsOffACarpet() {
        StepBoard board = board(CARPET);
        StepArrival from = start(board);
        StepLand.Node slab = slab(board);
        assertTrue(slab.height - from.node.height > 1.3);
        assertTrue(StepBlips.asks(from, slab));
        StepArrival landing = new StepBlips(board.worlds(from), from, slab, 0L).lands(NANOS);
        assertNotNull(landing);
        FastPlayer p = from.player.copy();
        for (int i = 0; i < landing.keys.length; i++) {
            p.yaw = landing.yaws[i];
            Movement189.on(world).tick(p, landing.keys[i]);
        }
        assertEquals(2.5, p.posY, 0.0);
        assertTrue(p.onGround);
        assertEquals(p.posX, landing.player.posX, 0.0);
        assertEquals(p.posZ, landing.player.posZ, 0.0);
    }

    @Test(timeout = 60000)
    public void withoutAnEdgeToBlipOffTheSlabStaysOutOfReach() {
        StepBoard board = board(BlockKind.EMPTY);
        StepArrival from = start(board);
        assertTrue(StepBlips.asks(from, slab(board)));
        assertNull(new StepBlips(board.worlds(from), from, slab(board), 0L).lands(SHORT_NANOS));
    }

    @Test
    public void aStepWithinAJumpIsNotAskedForBlips() {
        StepBoard board = board(CARPET);
        StepArrival from = start(board);
        assertFalse(StepBlips.asks(new StepArrival(slab(board), from.player), slab(board)));
    }
}
