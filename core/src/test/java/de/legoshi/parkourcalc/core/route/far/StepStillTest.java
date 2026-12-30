package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;

public class StepStillTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int CLICKED = 3;

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);

    private static final class Presser implements StepPresser {
        private FastPlayer from;
        private List<List<PressedBlocks>> doors;
        private Guide guide;

        @Override
        public Leg press(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, HopGoal goal, int most, Guide guide, int patience, BooleanSupplier stopped) {
            this.from = from;
            this.doors = doors;
            this.guide = guide;
            return new Leg(guide.keys, guide.yaws, Collections.singletonList(new Click(doors.get(0).get(0), CLICKED)), from.copy(), worlds);
        }

        @Override
        public FastWorld[] opened(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most) {
            return worlds;
        }

        @Override
        public FastWorld[] around(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most) {
            return worlds;
        }

        @Override
        public RoutePresser.Pressed joined(FastPlayer start, FastWorld[] worlds, int[] keys, float[] yaws, List<Click> clicks, float pitch, boolean goesOn) {
            return null;
        }
    }

    private FastPlayer stands(double x) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, x, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        out.onGround = true;
        return out;
    }

    @Test(timeout = 60000)
    public void aJumpWithAButtonIsPressedAgainFromTheSpotWhereItLanded() {
        for (int x = -3; x <= 1; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(0, 1, -1, STONE);
        world.set(0, 2, -1, STONE);
        world.set(1, 2, -1, BlockKind.of("minecraft:wooden_button", 1, 0.6F, new double[0]));
        world.set(0, 2, 0, BlockKind.of("minecraft:iron_trapdoor", 1, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 0.0, 1.0, true, true),
                Constraint.range(Constraint.Field.Z, 0.0, 1.0, true, true)), 2.1875);
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        RouteEngine.Task task = new RouteEngine.Task(world, null, stands(-2.0).following(), goal, 1, () -> 0, () -> false, Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, doors, StepCrew.ALONE, () -> false);
        StepBoard board = new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, 1);
        Presser presser = new Presser();
        board.presses = new StepPresses(board, presser, 0.0F, false, route -> true);
        StepMap.Step step = board.steps.from(map.start).stream().filter(one -> !one.doors.isEmpty()).findFirst().get();
        PressedBlocks pressed = map.doors.asks(step.from, step.to, step.doors, world).get(0).get(0).get(0);

        StepArrival root = StepArrival.guess(map.start, stands(-0.5), 0);
        StepArrival landed = new StepArrival(root, step.to, stands(-0.5), new int[]{1, 2, 3, 4, 5}, new float[5]);
        landed.clicks = Collections.singletonList(new StepPresser.Click(pressed, 4));
        StepStill still = new StepStill(board, board.start, landed, step);
        StepArrival again = still.lands(Double.NEGATIVE_INFINITY);

        assertNotNull(again);
        assertSame(still.rest(), again.before);
        assertEquals(-0.5, presser.from.posX, 0.2);
        assertEquals(0.0, presser.from.motionX, 0.006);
        assertSame(landed.keys, presser.guide.keys);
        assertSame(pressed, presser.doors.get(0).get(0));
        assertEquals(still.rest().tick + CLICKED, again.clicks.get(0).tick);
    }
}
