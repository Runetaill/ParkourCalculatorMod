package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepRoadKeptTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long MOST_NANOS = 40_000_000_000L;
    private static final int LAST = 64;
    private static final int GAP = 34;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FastWorld world = new FastWorld(-20, -20, -20, LAST + 20, 20, 20);
    private KnownWays ways;

    @Before
    public void findsAWay() {
        for (int x = -2; x <= 1; x++) {
            for (int z = -2; z <= 2; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int x = 4; x <= LAST; x += 3) {
            world.set(x, 0, 0, STONE);
        }
        ways = KnownWays.open(KnownWays.file(folder.getRoot().toPath(), "road"), world, start(0.5));
        assertTrue(runs(0.5, MOST_NANOS));
    }

    private FastPlayer start(double x) {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, x, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        return player.following();
    }

    private boolean runs(double x, long nanos) {
        StepBoard board = board(x, nanos);
        return StepRoadTest.runs(new StepRoad(board, ways, true), board);
    }

    private StepBoard board(double x, long nanos) {
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, LAST - 0.3, LAST + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        AtomicLong until = new AtomicLong(Long.MAX_VALUE);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(x), goal, 2, () -> 0, () -> System.nanoTime() > until.get(), Thread::new);
        StepBoard board = RouteSteps.board(task, (keys, yaws) -> true);
        until.set(System.nanoTime() + nanos);
        return board;
    }

    @Test
    public void theNextPressHasTheWholeWayWithoutASearch() {
        assertTrue(runs(0.5, 0L));
    }

    @Test
    public void aSecondPressAddsNothingTwice() {
        assertTrue(ways.all().size() > 5);
        assertTrue(runs(0.5, 0L));
        int size = ways.all().size();
        for (int i = 0; i < 5; i++) {
            assertTrue(runs(0.5, 0L));
        }
        assertEquals(size, ways.all().size());
    }

    @Test
    public void anotherStartGoesOnWithTheKeptPieces() {
        assertTrue(runs(-0.7, MOST_NANOS));
    }

    @Test
    public void aMissingBlockStopsTheKeptWayThere() {
        world.set(GAP, 0, 0, BlockKind.EMPTY);
        assertFalse(runs(0.5, 0L));
    }

    private StepAsks.Answer checked(StepAsks.Answer[] says) {
        StepBoard board = board(0.5, 0L);
        List<StepMap.Step> run = board.map.nodes.stream().flatMap(to -> board.steps.into(to).stream())
                .filter(step -> step.from.stands() && step.to.stands() && step.from.part != step.to.part && step.to.x > step.from.x + 1.0 && Math.abs(step.to.x - GAP - 0.5) < 1.0).limit(1).collect(Collectors.toList());
        StepRoadKept kept = new StepRoadKept(new StepRoad(board, ways, true), ways);
        for (StepAsks.Answer one : says) {
            kept.checks(run, one);
        }
        return kept.checked(run);
    }

    @Test
    public void aQuickCheckIsNotAskedAgainUntilABlockThereChanges() {
        ways = KnownWays.open(KnownWays.file(folder.getRoot().toPath(), "checks"), world, start(0.5));
        assertNull(checked(new StepAsks.Answer[0]));
        for (StepAsks.Answer says : StepAsks.Answer.values()) {
            StepAsks.Answer known = says == StepAsks.Answer.MAYBE ? checked(new StepAsks.Answer[0]) : says == StepAsks.Answer.NEVER ? StepAsks.Answer.NO : says;
            assertEquals(known, checked(new StepAsks.Answer[]{says}));
            assertEquals(known, checked(new StepAsks.Answer[0]));
        }
        world.set(GAP - 1, 1, 0, STONE);
        assertNull(checked(new StepAsks.Answer[0]));
    }
}
