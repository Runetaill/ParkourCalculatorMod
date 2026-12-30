package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class StepGlideTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);
    private static final long MOST_NANOS = 10_000_000_000L;

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 30);

    private StepBoard board() {
        fill(STONE, 2, 8, 9);
        return board(7.7);
    }

    private StepBoard board(double goalZ) {
        fill(STONE, 5, 0, 3);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 6.0, 1.5, 0.0, -0.0784000015258789, 0.0, 0.0F);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -0.3, 1.3, true, true),
                Constraint.range(Constraint.Field.Z, goalZ, goalZ + 2.6, true, true)), 3.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }

    private void fill(BlockKind kind, int y, int z, int toZ) {
        for (int i = z; i <= toZ; i++) {
            world.set(0, y, i, kind);
        }
    }

    private static StepLand.Node far(StepBoard board) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.z > 8.0).findFirst().get();
    }

    @Test
    public void aLongGlideThroughACobwebEndsOnTheBlockBehindIt() {
        for (String version : new String[]{"1.8.9", "1.12.2", "1.20.4", "1.21.3", "26.3"}) {
            world.play(MovementRules.forVersion(version));
            for (int y = 3; y <= 5; y++) {
                fill(WEB, y, 6, 7);
            }
            StepBoard board = board();
            StepArrival start = board.start;
            StepLand.Node to = far(board);
            assertTrue(version, StepGlide.asks(start, to, board.worlds(start)));
            StepArrival landed = new StepGlide(board.worlds(start), start, to, 1L).lands(MOST_NANOS, () -> false);
            assertNotNull(version, landed);
            FastPlayer played = board.worlds(start).plays(start, landed.keys, landed.yaws);
            assertTrue(version, landed.exact(played) && played.onGround);
            assertEquals(version, 3.0, played.posY, 1.0e-6);
            assertTrue(version + " takes " + landed.keys.length + " ticks", landed.keys.length > 60);
        }
    }

    @Test
    public void aJumpWithoutACobwebIsLeftAlone() {
        StepBoard board = board();
        assertFalse(StepGlide.asks(board.start, far(board), board.worlds(board.start)));
    }

    @Test
    public void aGlideOntoSlimeOnlyCountsWithABounce() {
        for (int y = 3; y <= 7; y++) {
            for (int x = -4; x <= 4; x++) {
                world.set(x, y, 6, WEB);
                world.set(x, y, 7, WEB);
            }
        }
        fill(WEB, 3, 8, 8);
        fill(SLIME, 2, 8, 9);
        fill(STONE, 2, 12, 13);
        StepBoard board = board(11.7);
        StepLand.Node slime = board.map.nodes.stream().filter(StepBounces::springs).findFirst().get();
        StepMap.Step step = board.step(board.start.node, slime);
        StepSearch search = new StepSearch(board);
        for (int i = 0; i < 3; i++) {
            StepArrival landed = search.glides(board.start, step);
            assertTrue(landed == null || landed.player.motionY > 0.3);
        }
    }
}
