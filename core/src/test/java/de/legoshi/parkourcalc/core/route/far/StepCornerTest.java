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
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepCornerTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 5, 0.6F, new double[]{0, 0, 0, 0.125, 1, 1});
    private static final long SLICE_NANOS = 100_000_000L;
    private static final int SLICES = 200;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);

    @Test
    public void aLadderOnTheFarSideOfItsWallIsCaughtFromBeside() {
        for (int x = -4; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int y = 0; y <= 5; y++) {
            world.set(3, y, 0, STONE);
            world.set(4, y, 0, LADDER);
        }
        StepBoard board = board(-1.5, 1.0, 4, 3.0);
        StepLand.Node ladder = board.map.nodes.stream().filter(node -> node.hangs() && node.x > 4.0 && node.height == 1.0).findFirst().get();
        StepArrival got = sliced(board, Collections.<StepLand.Node>emptyList(), ladder);
        assertTrue(got.node.hangs());
        assertSame(ladder.group, got.node.group);
        replays(board, got);
    }

    @Test
    public void aFallOntoSlimeIsAimedSoThatTheBounceGetsUpBehindIt() {
        world.set(-1, 9, 0, STONE);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(5, 4, 2, STONE);
        StepBoard board = board(-0.5, 10.0, 5, 5.0);
        StepLand.Node slime = board.map.nodes.stream().filter(node -> node.slime).findFirst().get();
        StepLand.Node up = board.map.nodes.stream().filter(node -> node.stands() && node.height == 5.0).findFirst().get();
        StepArrival got = sliced(board, Collections.singletonList(slime), up);
        assertSame(up, got.node);
        replays(board, got);
    }

    @Test
    public void theWayAroundAWallIsLongerThanTheStraightLineAndTheOpenOneIsNot() {
        for (int z = -2; z <= 2; z++) {
            for (int y = 0; y <= 5; y++) {
                world.set(3, y, z, STONE);
            }
        }
        StepAround around = new StepAround(world, new double[][]{{4.3, 4.7, 0.3, 0.7}}, 1.0, 3.0, false);
        FastPlayer behind = new FastPlayer();
        Movement189.on(world).setPosition(behind, 2.0, 1.0, 0.5);
        FastPlayer beside = new FastPlayer();
        Movement189.on(world).setPosition(beside, 6.0, 1.0, 0.5);
        assertTrue(around.left(behind, 2.3) > 4.0);
        assertEquals(1.3, around.left(beside, 1.3), 1.0e-9);
    }

    private StepArrival sliced(StepBoard board, List<StepLand.Node> between, StepLand.Node to) {
        StepCorner corner = new StepCorner(board, board.start, between, to, Collections.singleton(to), 0, Double.NEGATIVE_INFINITY, 7L);
        List<StepArrival> landings = new ArrayList<StepArrival>();
        for (int i = 0; i < SLICES && landings.isEmpty(); i++) {
            long end = System.nanoTime() + SLICE_NANOS;
            corner.lands(() -> System.nanoTime() > end, 1, landings);
        }
        assertFalse(landings.isEmpty());
        return landings.get(0);
    }

    private void replays(StepBoard board, StepArrival got) {
        FastPlayer p = board.worlds(got.before).plays(got.before, got.keys, got.yaws);
        assertEquals(got.player.posX, p.posX, 0.0);
        assertEquals(got.player.posY, p.posY, 0.0);
        assertEquals(got.player.posZ, p.posZ, 0.0);
    }

    private StepBoard board(double startX, double startY, int far, double height) {
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, far - 0.3, far + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 3.3, true, true)), height);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, startX, startY, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }
}
