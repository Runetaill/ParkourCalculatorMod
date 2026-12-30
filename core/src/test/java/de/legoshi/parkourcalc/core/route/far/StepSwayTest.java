package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepSwayTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 5, 0.6F, new double[]{0, 0, 0, 0.125, 1, 1});
    private static final int AHEAD = FastMovement.W | FastMovement.SPRINT;
    private static final double TOP = 9.0;
    private static final double RUNG = 5.0;
    private static final long NANOS = 20_000_000_000L;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
    private StepBoard board;
    private StepLand.Node slime;
    private StepLand.Node ladder;

    @Before
    public void aHighFloorASlimeBelowItAndALadderBehindTheSlime() {
        for (int x = 6; x <= 7; x++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, 8, z, STONE);
            }
        }
        world.set(0, 0, 0, SLIME);
        world.set(-6, 5, 0, STONE);
        world.set(-5, 5, 0, LADDER);
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 7.0, TOP, 0.5, 0.0, -0.0784000015258789, 0.0, 90.0F);
        start.onGround = true;
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -6.3, -4.7, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 6.0)), 6.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
        board = new StepBoard(task, (keys, yaws) -> true, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, 1);
        slime = board.map.nodes.stream().filter(StepBounces::springs).findFirst().get();
        ladder = board.map.nodes.stream().filter(node -> node.hangs() && node.height == RUNG).findFirst().get();
    }

    @Test(timeout = 60000)
    public void theWayOntoTheSlimeChangesUntilTheBounceReachesTheLadder() {
        StepArrival slow = slowly();
        assertNotNull(slow);

        List<StepArrival> landings = new StepSway(board, slow, 1, ladder, 1).lands(NANOS);

        assertEquals(2, landings.size());
        assertSame(slime, landings.get(0).node);
        assertSame(ladder, landings.get(1).node);
        assertSame(landings.get(0), landings.get(1).before);
        assertFalse(Arrays.equals(slow.yaws, landings.get(0).yaws) && Arrays.equals(slow.keys, landings.get(0).keys));
        assertTrue(board.worlds(landings.get(1)).holds(landings.get(1).player, landings.get(1).tick));
    }

    private StepArrival slowly() {
        for (int runs = 0; runs < 8; runs++) {
            for (int pushes = 1; pushes < 25; pushes++) {
                StepArrival at = falls(runs, pushes);
                if (at != null) {
                    return at;
                }
            }
        }
        return null;
    }

    private StepArrival falls(int runs, int pushes) {
        int[] keys = new int[60];
        float[] yaws = new float[60];
        Arrays.fill(yaws, 90.0F);
        Arrays.fill(keys, 0, runs + pushes, AHEAD);
        keys[runs] |= FastMovement.JUMP;
        FastPlayer p = board.start.player.copy();
        for (int tick = 0; tick < keys.length; tick++) {
            board.worlds(board.start).tick(Movement189.on(world), p, tick, keys[tick], yaws[tick]);
            if (p.onGround && p.motionY > 0.0 && board.ground.under(p, world) == slime) {
                return new StepArrival(board.start, slime, p, Arrays.copyOf(keys, tick + 1), Arrays.copyOf(yaws, tick + 1));
            }
        }
        return null;
    }
}
