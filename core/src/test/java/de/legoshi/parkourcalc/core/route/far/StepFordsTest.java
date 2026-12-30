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
import static org.junit.Assert.assertTrue;

public class StepFordsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind OPEN = BlockKind.of("minecraft:iron_trapdoor", 6, 0.6F, new double[]{0, 0, 0.8125, 1, 1, 1});
    private static final long NANOS = 4_000_000_000L;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 20, 20);
    private StepBoard board;

    private void lays() {
        world.set(-3, 0, 0, STONE);
        world.set(0, 1, 0, STONE);
        for (int x : new int[]{4, 8}) {
            world.set(x, 2, 0, WATER);
            for (int y = 0; y <= 3; y++) {
                world.set(x, y, 1, STONE);
            }
        }
        world.set(8, 3, 0, OPEN);
        world.set(11, 0, 0, STONE);
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, -3.0, 1.0, 0.5, 0.25, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 10.7, 12.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        board = RouteSteps.board(new RouteEngine.Task(world, null, player, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
    }

    private StepLand.Node at(double x, double height) {
        return board.map.nodes.stream().filter(node -> !node.swims() && node.kind != StepLand.Kind.START && Math.abs(node.x - x) < 0.5 && Math.abs(node.z - 0.5) < 0.5 && Math.abs(node.height - height) < 0.2).findFirst().get();
    }

    private List<StepArrival> lands(StepLand.Node... line) {
        List<StepLand.Node> places = new ArrayList<StepLand.Node>(Arrays.asList(line)).subList(0, line.length - 1);
        assertTrue(StepFords.knows(board.start, places, line[line.length - 1]));
        return new StepFords(board, board.start, places, line[line.length - 1], 1L).lands(() -> false, NANOS);
    }

    @Test
    public void aFloatingWaterUnderATrapdoorIsReachedOffTheWallOfTheOneBefore() {
        lays();
        StepLand.Node to = at(8.5, 2.0);
        List<StepArrival> found = lands(at(0.5, 2.0), at(4.5, 2.0), to);
        assertFalse(found.isEmpty());
        for (StepArrival one : found) {
            FastPlayer played = board.worlds(one).plays(board.start, one.allKeys(), one.allYaws());
            assertEquals(one.player.posX, played.posX, 0.0);
            assertEquals(one.player.posY, played.posY, 0.0);
            assertTrue(StepTrial.dip(board.ground.goal(to), to).soaks(played, world));
        }
    }

    @Test
    public void aWaterWithoutAWallBesideItIsGivenUpAfterAQuarterOfTheTime() {
        lays();
        for (int y = 0; y <= 3; y++) {
            world.set(4, y, 1, BlockKind.EMPTY);
        }
        long began = StepClock.nanos();
        assertTrue(lands(at(0.5, 2.0), at(4.5, 2.0), at(8.5, 2.0)).isEmpty());
        assertTrue(StepClock.nanos() - began < NANOS / 2);
    }
}
