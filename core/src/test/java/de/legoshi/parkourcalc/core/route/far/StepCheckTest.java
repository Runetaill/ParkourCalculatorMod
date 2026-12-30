package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepCheckTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-40, -10, -40, 90, 40, 40);
    private boolean over;

    private StepBoard board(int far) {
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, far - 0.3, far + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, -3.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> over, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    private StepLand.Node top(StepBoard board, int x) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.region[0] < x + 0.5 && node.region[1] > x + 0.5).findFirst().get();
    }

    private StepMap.Step hop(StepBoard board, int far) {
        StepLand.Node to = top(board, far);
        return board.map.nodes.stream().filter(node -> node.region[1] < 3.5).flatMap(node -> board.steps.from(node).stream()).filter(step -> step.to == to).findFirst().get();
    }

    private StepBoard gap(BlockKind takeoff, int far) {
        return gap(takeoff, far, far);
    }

    private StepBoard gap(BlockKind takeoff, int far, int goal) {
        for (int x = -4; x <= 1; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(2, 0, 0, takeoff);
        world.set(far, 0, 0, STONE);
        return board(goal);
    }

    @Test(timeout = 60000)
    public void aJumpOverFourBlocksIsSaidToLand() {
        StepBoard board = gap(STONE, 7);
        StepProbe probe = new StepProbe(board);
        StepMap.Step step = hop(board, 7);
        assertTrue(probe.asks(step));
        assertTrue(probe.lands(step));
        assertFalse(probe.fails(step));
        assertFalse(probe.asks(step));
        assertSame(step.to, step.sure().node);
        assertTrue(step.sure().player.onGround);
        assertEquals(1.0, step.sure().player.posY, 0.0);
    }

    @Test(timeout = 60000)
    public void aJumpAroundAWideWallIsAskedASecondTimeBeforeItCounts() {
        for (int z = -1; z <= 1; z++) {
            for (int y = -3; y <= 8; y++) {
                world.set(5, y, z, STONE);
            }
        }
        StepBoard board = gap(STONE, 7);
        StepProbe probe = new StepProbe(board);
        StepMap.Step step = hop(board, 7);
        assertFalse(probe.lands(step));
        assertTrue(probe.fails(step));
        assertTrue(probe.asks(step));
        assertEquals(StepProbe.UNKNOWN, probe.price(step), 0.0);
        assertFalse(probe.lands(step));
        assertFalse(probe.asks(step));
    }

    @Test(timeout = 60000)
    public void aJumpTheQuickCheckLandedCountsWhenTheLookAheadMissesIt() {
        StepBoard board = row();
        StepMap.Step missed = missed(board, true);
        assertTrue(missed.landed());
        assertSame(missed.sure(), missed.look.lands.get(0));
        assertTrue(StepScout.sure(missed));
        for (int i = 0; i < 3; i++) {
            assertTrue(missed.landed());
            board.scout.misses(board.start, missed);
            assertFalse(StepScout.sure(missed));
        }
        assertFalse(missed.landed());
        assertTrue(missed.look.lands.isEmpty());
    }

    @Test(timeout = 60000)
    public void aJumpTheLookAheadMissedCountsAsSoonAsTheQuickCheckLandsIt() {
        StepBoard board = row();
        StepMap.Step missed = missed(board, false);
        assertFalse(missed.landed());
        assertFalse(board.scout.trusts(missed));
        assertTrue(new StepProbe(board).lands(missed));
        assertTrue(board.scout.trusts(missed));
        assertTrue(missed.landed());
    }

    @Test(timeout = 60000)
    public void theQuickCheckIsNoLongerTrustedAfterThreeMissesOfTheLookAheadFromRealLandings() {
        StepBoard board = row();
        StepMap.Step missed = missed(board, true);
        over = true;
        for (int i = 0; i < 3; i++) {
            assertTrue(missed.landed());
            board.scout.search(new StepSearch(board), new StepScout.Ahead(missed, board.start, missed.look, 1, i == 1));
        }
        assertFalse(missed.landed());
    }

    @Test(timeout = 60000)
    public void theQuickCheckIsNoLongerTrustedAfterThreeMissesOnAMapMadeAnew() {
        StepBoard board = row();
        StepMap.Step missed = missed(board, true);
        AABB goal = new AABB(new Vec3dCore(78.7, 1.0, -0.3), new Vec3dCore(80.3, 1.0, 1.3));
        distrusts(board, same(new StepMap(board.map, goal, board.steps).known(missed.from), missed));
    }

    @Test(timeout = 60000)
    public void theQuickCheckIsNoLongerTrustedAfterThreeMissesInTheNextSearch() {
        StepBoard board = row();
        StepMap.Step missed = missed(board, true);
        StepBoard next = board(79);
        next.scout.takesOver(board.scout);
        StepLand.Node from = next.map.nodes.stream().filter(node -> node.x == missed.from.x && node.height == missed.from.height).findFirst().get();
        distrusts(next, same(next.steps.known(from), missed));
    }

    private static StepMap.Step same(List<StepMap.Step> steps, StepMap.Step known) {
        return steps.stream().filter(step -> step.to.x == known.to.x && step.ticks == known.ticks && step.beside == known.beside && step.doors.isEmpty()).findFirst().get();
    }

    private static void distrusts(StepBoard board, StepMap.Step step) {
        for (int i = 0; i < 3; i++) {
            assertTrue(step.landed());
            board.scout.misses(board.start, step);
        }
        assertFalse(step.landed());
    }

    private StepBoard row() {
        for (int x = 11; x <= 80; x += 4) {
            world.set(x, 0, 0, STONE);
        }
        return gap(STONE, 7, 79);
    }

    private StepMap.Step missed(StepBoard board, boolean checked) {
        StepSearch steps = new StepSearch(board);
        StepMap.Step missed = null;
        for (int i = 0; i < 20 && missed == null; i++) {
            StepBoard.Job job = board.next();
            if (job.ahead != null) {
                missed = job.ahead.step;
                assertTrue(!checked || new StepProbe(board).lands(missed));
                over = true;
                board.scout.search(steps, job.ahead);
                over = false;
            }
            board.done(job);
        }
        return missed;
    }

    @Test(timeout = 60000)
    public void aJumpOffSlimeIsNotJudged() {
        StepBoard board = gap(SLIME, 5);
        StepProbe probe = new StepProbe(board);
        assertTrue(board.map.nodes.stream().flatMap(node -> board.steps.from(node).stream()).filter(step -> step.edge.slime).noneMatch(probe::asks));
    }
}
