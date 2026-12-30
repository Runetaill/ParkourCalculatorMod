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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepWadeTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final int GOAL = 9;

    private int routes;
    private final FastWorld world = new FastWorld(-20, -20, -20, 30, 20, 20);

    @Test(timeout = 60000)
    public void hangingWaterAlongAWallIsCrossedInOneFlight() {
        StepBoard board = waters();
        new StepFlyer(board, () -> routes > 0).flies();
        assertTrue(routes > 0);
    }

    @Test(timeout = 60000)
    public void theSwimIsHandedOverWaterByWaterAndPlaysTheSame() {
        StepBoard board = waters();
        List<StepLand.Node> way = Arrays.asList(water(board, 4), water(board, 8), board.map.nodes.stream().filter(node -> node.stands() && node.x > GOAL).findFirst().get());
        StepWade wade = new StepWade(board.worlds(board.start), way, 1L);
        long end = System.nanoTime() + 20_000_000_000L;
        assertTrue(wade.lands(board.start.player, 0, () -> System.nanoTime() > end));
        List<StepArrival> found = wade.arrivals(board.start, way);
        assertEquals(3, found.size());
        FastPlayer player = board.start.player.copy();
        Movement189 movement = Movement189.on(world);
        for (StepArrival at : found) {
            for (int i = 0; i < at.keys.length; i++) {
                player.yaw = at.yaws[i];
                movement.tick(player, at.keys[i]);
            }
            assertEquals(at.player.posX, player.posX, 0.0);
            assertEquals(at.player.posY, player.posY, 0.0);
        }
        assertTrue(player.onGround && player.posX > GOAL - 0.3);
    }

    private static StepLand.Node water(StepBoard board, int x) {
        return board.map.nodes.stream().filter(node -> node.swims() && Math.abs(node.x - x - 0.5) < 0.1).findFirst().get();
    }

    private StepBoard waters() {
        for (int x = -7; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int x : new int[]{4, 8}) {
            world.set(x, 1, 0, WATER);
            for (int y = -1; y <= 3; y++) {
                world.set(x, y, 1, STONE);
            }
        }
        world.set(GOAL, -1, 1, STONE);
        world.set(GOAL + 1, -1, 1, STONE);
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, -5.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal there = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, GOAL - 0.3, GOAL + 2.3, true, true),
                Constraint.range(Constraint.Field.Z, 0.7, 2.3, true, true)), 0.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, player, there, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> ++routes > 0);
    }
}
