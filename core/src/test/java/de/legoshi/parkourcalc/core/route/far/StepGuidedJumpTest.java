package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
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
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class StepGuidedJumpTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind RUNG = BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, -10, -20, 40, 40, 20);
    private final FastPlayer player = new FastPlayer();

    @Test(timeout = 60000)
    public void aLongFallAroundAWallLands() {
        runUp(20);
        for (int y = 5; y < 25; y++) {
            world.set(3, y, 0, STONE);
            world.set(3, y, 1, STONE);
        }
        world.set(6, 3, 0, STONE);
        assertEquals(0.0, climbs(60, new double[]{6.5, 4.0}), 0.0);
    }

    @Test(timeout = 60000)
    public void aBounceBetweenTwoBlocksLandsInOneGo() {
        runUp(12);
        world.set(4, 0, 0, SLIME);
        world.set(8, 3, 0, STONE);
        assertEquals(0.0, climbs(80, new double[]{4.5, 1.0}, new double[]{8.5, 4.0}), 0.0);
    }

    @Test(timeout = 60000)
    public void aJumpThatIsTooFarStaysShort() {
        runUp(0);
        world.set(6, 1, 0, STONE);
        double miss = climbs(45, new double[]{6.5, 2.0});
        assertTrue("miss " + miss, miss > 0.8 && miss < StepClimb.FAR);
    }

    @Test(timeout = 60000)
    public void aJumpWithNothingToSpareLandsAfterAHopOnTheSpot() {
        world.set(0, 0, 0, RUNG);
        for (int z = 1; z <= 2; z++) {
            for (int y = 0; y <= 4; y++) {
                world.set(0, y, z, STONE);
            }
        }
        for (int y = 0; y <= 4; y++) {
            for (int z = -2; z <= 3; z++) {
                world.set(1, y, z, STONE);
            }
            for (int x = -3; x <= 1; x++) {
                world.set(x, y, 4, STONE);
            }
        }
        world.set(0, 1, 3, SLAB);
        Movement189.on(world).reset(player, 0.6, 1.0, 0.6, 0.0, -0.0784000015258789, 0.0, 0.0F);
        player.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -0.3, 1.0, true, true), Constraint.range(Constraint.Field.Z, 2.7, 4.0, true, true)), 1.5);
        assertEquals(0.0, climbs(34, goal, new double[]{0.2, 1.5}), 0.0);
    }

    @Test(timeout = 60000)
    public void aFloorBehindAPillarIsReachedOverTheEdgeOfTheFirstFloor() {
        for (int x = 0; x <= 6; x++) {
            for (int z = -2; z <= 10; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int y = 1; y <= 4; y++) {
            for (int[] at : new int[][]{{1, 0}, {2, 1}, {1, 2}, {0, 3}, {1, 3}, {2, 3}, {0, 4}, {1, 4}, {1, 5}}) {
                world.set(at[0], y, at[1], STONE);
            }
            for (int x = 2; x <= 6; x++) {
                world.set(x, y, 5, STONE);
            }
        }
        Movement189.on(world).reset(player, 3.096, 1.0, 8.217, -0.239, -0.0784000015258789, -0.151, 0.0F);
        player.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 0.0, 1.0, true, true), Constraint.range(Constraint.Field.Z, 0.0, 2.7, true, true)), 1.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, player, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        StepLand.Node floor = floor(board, 3.5, 8.5);
        StepLand.Node behind = floor(board, 0.5, 1.5);
        assertNotEquals(floor.part, behind.part);
        List<double[]> spots = StepClimb.spots(world, player, floor, behind, 1);
        assertEquals(1, spots.size());
        assertEquals(0.0, StepClimb.around(world, player, floor, behind, spots.get(0), 45, 1L).climbs(3_000_000, () -> false, (keys, yaws) -> true), 0.0);
    }

    private static StepLand.Node floor(StepBoard board, double x, double z) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.height == 1.0 && Arrays.stream(node.rects).anyMatch(rect -> x >= rect[0] - 0.3 && x <= rect[1] + 0.3 && z >= rect[2] - 0.3 && z <= rect[3] + 0.3)).findFirst().get();
    }

    private void runUp(int height) {
        for (int x = -4; x <= 0; x++) {
            world.set(x, height, 0, STONE);
        }
        Movement189.on(world).reset(player, 0.5, height + 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
    }

    private double climbs(int ticks, double[]... places) {
        double[] last = places[places.length - 1];
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, last[0] - 0.8, last[0] + 0.8, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), last[1]);
        return climbs(ticks, goal, places);
    }

    private double climbs(int ticks, ConstraintGoal goal, double[]... places) {
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, player, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        List<StepLand.Node> way = new ArrayList<StepLand.Node>();
        for (double[] place : places) {
            way.add(board.map.nodes.stream().filter(node -> node.stands() && Math.abs(node.x - place[0]) < 0.1 && node.height == place[1]).findFirst().get());
        }
        return new StepClimb(world, player, way, ticks, 1L).climbs(1_500_000, () -> false, (keys, yaws) -> true);
    }
}
