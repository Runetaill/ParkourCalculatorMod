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
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepOrderTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);

    private StepBoard board() {
        for (int x = -8; x <= 8; x += 2) {
            for (int z = -8; z <= 8; z += 2) {
                world.set(x, 0, z, STONE);
                world.set(x + 1, -3, z + 1, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 8.0, 9.0, true, true),
                Constraint.range(Constraint.Field.Z, 8.0, 9.0, true, true)), 1.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start.following(), goal, 1, () -> 0, () -> false, Thread::new);
        StepLand map = new StepLand(world, null, task.origin(), goal.region(), StepScope.FIRST, StepDoors.in(world, new ArrayList<>()), StepCrew.ALONE, () -> false);
        return new StepBoard(task, (keys, yaws) -> false, map, null, StepSearch.MOST_LEVELS, 1);
    }

    @Test(timeout = 60000)
    public void theJumpsFromAPlaceAreSortedWhileOtherThreadsLearnWhatTheyCost() throws InterruptedException {
        StepBoard board = board();
        StepArrival from = StepArrival.guess(board.start.node, board.start.player, 0);
        List<StepMap.Step> all = new ArrayList<StepMap.Step>(board.steps.from(from.node));
        assertTrue("only " + all.size() + " jumps", all.size() >= 40);
        AtomicBoolean over = new AtomicBoolean();
        Thread learns = new Thread(() -> {
            for (int i = 0; !over.get(); i++) {
                StepMap.Step step = all.get(i * 7 % all.size());
                step.lands(step.ticks + i % 90);
                if (i % 5 == 0) {
                    board.steps.forgets();
                }
            }
        });
        learns.start();
        try {
            for (int i = 0; i < 20000; i++) {
                assertEquals(all.size(), board.leading(from.node).size());
                board.leading(from);
            }
        } finally {
            over.set(true);
            learns.join();
        }
    }
}
