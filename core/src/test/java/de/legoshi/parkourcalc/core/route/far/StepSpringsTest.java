package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepSpringsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind POST = BlockKind.of("minecraft:fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 0.625});
    private static final double SLIME_TOP = 1.0;
    private static final double GOAL_TOP = 3.0;
    private static final long NANOS = 4_000_000_000L;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 20, 20);
    private StepBoard board;
    private StepMap.Step down;
    private StepMap.Step up;

    @Before
    public void aSlimeWithAFenceOnIt() {
        for (int x = -3; x <= 0; x++) {
            world.set(x, 3, 0, STONE);
        }
        world.set(3, 0, 0, SLIME);
        world.set(3, 1, 0, POST);
        world.set(6, 2, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -2.5, 4.0, 0.5);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 5.7, 7.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, GOAL_TOP)), GOAL_TOP);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        board = new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        down = board.steps.from(board.start.node).stream().filter(step -> !step.beside && StepBounces.springs(step.to) && step.to.height == SLIME_TOP).findFirst().get();
        up = board.steps.known(down.to).stream().filter(step -> step.to.height == GOAL_TOP).findFirst().get();
    }

    @Test
    public void theNextBounceOnlyWorksBesideTheFence() {
        StepWorlds worlds = board.worlds(board.start);
        double[][] lands = StepLeaps.pads(up.to);
        double[][] pads = new StepSprings(board).pads(worlds, 0, down, up, lands, StepScout.bounces(down, 0.0));
        assertTrue(pads.length > 0);
        for (double[] pad : pads) {
            assertTrue(pad[1] < 3.12 || pad[0] > 3.88 || pad[3] < 0.12 || pad[2] > 0.88);
        }
        assertEquals(0.0, StepSprings.off(pads, pads[0][0], pads[0][2]), 0.0);
        assertTrue(StepSprings.off(pads, pads[0][0], -9.0) > 1.0);
    }

    @Test
    public void theNextBounceOnlyWorksUnderTheGapInTheRoof() {
        FastWorld high = new FastWorld(-20, -10, -20, 30, 50, 20);
        high.set(-1, 29, 0, STONE);
        high.set(3, 0, 0, SLIME);
        high.set(6, 9, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(high).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(5.7, 10.0, -0.3), new Vec3dCore(7.3, 10.0, 1.3));
        StepLand land = new StepLand(high, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepMap.Step fall = land.nodes.stream().filter(node -> node.height == 30.0).flatMap(node -> map.from(node).stream()).filter(step -> !step.beside && step.to.height == SLIME_TOP).findFirst().get();
        StepMap.Step bounce = map.from(fall.to).stream().filter(step -> step.to.height == 10.0).findFirst().get();
        for (int x = -3; x <= 9; x++) {
            for (int z = -4; z <= 4; z++) {
                high.set(x, 5, z, STONE);
            }
        }
        high.set(3, 5, 0, BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 0.25, 1, 1}));
        high.set(4, 5, 0, BlockKind.of("minecraft:stone_slab", 1, 0.6F, new double[]{0.1, 0, 0, 1, 1, 1}));
        double[][] pads = new StepSprings(board).pads(new StepWorlds(high, null, 0), 0, fall, bounce, StepLeaps.pads(bounce.to), 1.6);
        assertTrue(pads.length > 0);
        for (double[] pad : pads) {
            assertTrue(pad[0] > 3.2 && pad[1] < 3.8);
        }
    }

    @Test
    public void aBounceNoSpotOfTheSlimeMakesGetsDearer() {
        double bounce = StepScout.bounces(down, 0.0);
        new StepSprings(board).pads(board.worlds(board.start), 0, down, up, StepLeaps.pads(up.to), bounce);
        assertFalse(board.weigh.unseen(up, bouncing(bounce)));
        aWallBehindTheSlime();
        StepSprings springs = new StepSprings(board);
        for (int asked = 0; asked < 2; asked++) {
            springs.pads(board.worlds(board.start), 0, down, up, StepLeaps.pads(up.to), bounce);
            assertTrue(board.weigh.unseen(up, bouncing(bounce)));
        }
    }

    @Test
    public void aFallOntoTheSlimeAimsForABounceThatLeavesIt() {
        StepScout scout = new StepScout(board);
        scout.plan().addAll(Arrays.asList(down, up));
        assertSame(up, scout.onward(down, board.start));
        aSlimeWithAFenceOnIt();
        aWallBehindTheSlime();
        scout = new StepScout(board);
        scout.plan().addAll(Arrays.asList(down, up));
        assertFalse(board.leaps.leads(board.start, down, up));
        assertTrue(board.leaps.leads(board.start, down, scout.onward(down, board.start)));
    }

    private void aWallBehindTheSlime() {
        for (int y = 1; y <= 10; y++) {
            for (int z = -10; z <= 10; z++) {
                world.set(5, y, z, STONE);
            }
        }
    }

    @Test
    public void aLandingOnTheSlimeIsOneFromWhichTheNextBounceLands() {
        List<StepArrival> landings = board.leaps.solves(board.start, down, up, NANOS);
        assertFalse(landings.isEmpty());
        for (StepArrival landing : landings) {
            FastPlayer end = ModelReplay.states(new FastWorld[]{world}, 0, board.start.player, landing.keys, landing.yaws)[landing.keys.length];
            assertEquals(landing.player.posX, end.posX, 0.0);
            assertEquals(landing.player.posZ, end.posZ, 0.0);
            assertEquals(SLIME_TOP, end.posY, 0.0);
            assertTrue(StepSprings.goesOn(board.worlds(landing), landing.tick, landing.player, up, StepLeaps.pads(up.to), () -> false));
        }
    }

    @Test
    public void aJumpAndItsBounceAreSolvedOneAfterTheOther() {
        List<StepArrival> landings = board.leaps.together(board.start, Arrays.asList(down, up), null, Double.NEGATIVE_INFINITY, NANOS);
        assertFalse(landings.isEmpty());
        assertEquals(GOAL_TOP, landings.get(0).player.posY, 0.0);
        assertEquals(down.to.id, landings.get(0).before.node.id);
    }

    @Test
    public void aStrongerBounceIsKeptOnceTheJumpBehindFailedFromTheWeakOne() {
        StepArrival weak = bouncing(0.95);
        StepArrival strong = bouncing(1.1);
        assertFalse(board.bouncesFurther(strong, weak));
        up.doubts(1.0, weak.player.motionY);
        assertTrue(board.bouncesFurther(strong, weak));
        up.doubts(1.0, strong.player.motionY);
        assertFalse(board.bouncesFurther(strong, weak));
    }

    private StepArrival bouncing(double up) {
        FastPlayer player = new FastPlayer();
        new Movement189(world).setPosition(player, 3.0, SLIME_TOP, 0.5);
        player.motionY = up;
        return new StepArrival(board.start, down.to, player, new int[1], new float[1]);
    }
}
