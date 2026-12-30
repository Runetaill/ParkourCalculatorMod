package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.Assert.assertTrue;

public class StepFallIntoLowOpeningTest {

    private static final double FALLS = -0.0784000015258789;
    private static final double FENCE_TOP = 17.5;
    private static final double PANE_TOP = 9.0;
    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind FENCE = BlockKind.of("minecraft:birch_fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 0.625});
    private static final BlockKind PANE = BlockKind.of("minecraft:stained_glass_pane", 0, 0.6F, new double[]{0.4375, 0, 0.4375, 0.5625, 1, 0.5625});

    private final FastWorld world = new FastWorld(-10, -10, -10, 40, 50, 40);

    private FastPlayer onTheFence() {
        world.set(14, 16, 15, FENCE);
        world.set(14, 8, 8, PANE);
        world.set(14, 12, 8, STONE);
        for (int y = 9; y < 12; y++) {
            world.set(13, y, 8, STONE);
            world.set(15, y, 8, STONE);
            world.set(14, y, 7, STONE);
        }
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 14.5, FENCE_TOP, 15.695, 0.0, FALLS, -0.209, 180.0F);
        start.onGround = true;
        return start;
    }

    @Test(timeout = 60000)
    public void aFallThatJustFitsUnderTheRoofOfAnOpeningIsOnTheMap() {
        FastPlayer start = onTheFence();
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 14.0, 15.0, true, true),
                Constraint.range(Constraint.Field.Z, 8.0, 9.0, true, true)), PANE_TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, StepDoors.in(world, new ArrayList<>()), StepCrew.ALONE, () -> false);
        StepLand.Node fence = top(map, FENCE_TOP);

        assertTrue(fence.hops.keySet().stream().anyMatch(node -> Math.abs(node.height - PANE_TOP) < 1.0e-6));
    }

    @Test(timeout = 60000)
    public void thePlayerLandsThatFall() {
        Movement189 movement = Movement189.on(world);
        FastPlayer start = onTheFence();
        int lands = 0;
        for (double z = 15.1; z < 15.9; z += 0.01) {
            FastPlayer player = start.copy();
            movement.setPosition(player, 14.5, FENCE_TOP, z);
            movement.tick(player, RUNS | FastMovement.JUMP);
            while (!player.onGround && player.posY > 0.0) {
                movement.tick(player, RUNS);
            }
            lands += player.posY == PANE_TOP ? 1 : 0;
        }

        assertTrue(lands > 0);
    }

    private static StepLand.Node top(StepLand map, double height) {
        return map.nodes.stream().filter(node -> node.stands() && !node.aim && Math.abs(node.height - height) < 1.0e-6).findFirst().get();
    }
}
