package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class StepGoesOnTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final double FIRST_BOUNCE = 0.7486;
    private static final double WEAK_BOUNCE = 0.7;
    private static final long NANOS = 6_000_000_000L;

    private final FastWorld world = new FastWorld(-20, 0, -20, 30, 40, 20);
    private StepBoard board;
    private StepArrival takeoff;
    private StepArrival bounced;
    private StepMap.Step bounce;
    private StepMap.Step next;

    @Before
    public void twoSlimesAndALedgeAtTheVeryEndOfTheSecondBounce() {
        for (int x = -9; x <= -5; x++) {
            world.set(x, 20, 0, STONE);
        }
        world.set(0, 16, 0, SLIME);
        world.set(6, 13, 2, SLIME);
        world.set(10, 17, 3, STONE);
        FastPlayer start = player(-4.2, 21.0, 0.5, 0.25, -0.0784000015258789);
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 9.7, 11.3, true, true),
                Constraint.range(Constraint.Field.Z, 2.7, 4.3, true, true)), 18.0);
        board = RouteSteps.board(new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        StepLand.Node first = slime(17.0);
        StepLand.Node second = slime(14.0);
        bounce = board.step(first, second);
        next = board.steps.from(second).stream().filter(step -> step.to.height == 18.0).findFirst().get();
        takeoff = StepArrival.guess(board.map.start, start.following(), 0);
        bounced = new StepArrival(takeoff, first, player(0.5, 17.0, 0.5, 0.25, FIRST_BOUNCE), new int[0], new float[0]);
    }

    private FastPlayer player(double x, double y, double z, double east, double up) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, x, y, z, east, up, 0.0, -90.0F);
        out.onGround = true;
        return out;
    }

    private StepLand.Node slime(double height) {
        return board.map.nodes.stream().filter(node -> node.slime && node.height == height).findFirst().get();
    }

    @Test
    public void aFallAndItsBounceLandWhereTheNextJumpWorks() {
        HopGoal works = board.leaps.works(bounced, bounce, next);
        assertNotNull(works);
        List<StepArrival> landings = new ArrayList<>();
        assertTrue(new StepSearch(board).onTheRun(takeoff, Collections.singletonList(bounce.from), bounce, works, NANOS, landings));
        assertFalse(board.leaps.solves(landings.get(0), next, Double.NEGATIVE_INFINITY, NANOS).isEmpty());
    }

    @Test
    public void aFallAndItsBounceLandWithTheStrengthTheFallGives() {
        List<StepArrival> landings = new ArrayList<>();
        assertTrue(new StepScout(board).runs(new StepSearch(board), bounced, bounce, landings));
        assertTrue("" + landings.get(0).player.motionY, landings.get(0).player.motionY > WEAK_BOUNCE);
    }
}
