package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.known.KnownClick;
import de.legoshi.parkourcalc.core.route.known.KnownLeg;
import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.util.Arrays;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepKnownTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long MOST_NANOS = 15_000_000_000L;
    private static final int LAST = 22;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FastWorld world = new FastWorld(-70, -24, -70, 110, 40, 80);
    private KnownWays ways;

    @Before
    public void findsAWay() {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int x = 4; x <= LAST; x += 3) {
            world.set(x, 0, 0, STONE);
        }
        ways = KnownWays.open(KnownWays.file(folder.getRoot().toPath(), "course"), world, start());
        int[][] keys = new int[1][];
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), goal(), 2, () -> keys[0] == null ? 0 : keys[0].length, () -> keys[0] != null || System.nanoTime() > until, Thread::new);
        new RouteSteps(() -> false, () -> true, ways).search(task, (found, yaws) -> (keys[0] = found) != null);
        assertNotNull(keys[0]);
    }

    private FastPlayer start() {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        return player.following();
    }

    private static RouteGoal goal() {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, LAST - 0.3, LAST + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
    }

    private double furthest(int[][] found) {
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), goal(), 2, () -> 0, () -> false, Thread::new);
        StepBoard board = RouteSteps.board(task, (keys, yaws) -> (found[0] = keys) != null);
        assertNotNull(StepKnown.starts(ways, board));
        return board.arrivals().stream().mapToDouble(at -> at.node.x).max().orElse(0.0);
    }

    private StepBoard overAGap() {
        FastWorld gap = new FastWorld(-20, -20, -20, 30, 30, 30);
        gap.set(0, 0, 0, STONE);
        gap.set(5, 1, 3, STONE);
        return overAGap(gap);
    }

    private StepBoard overAGap(FastWorld gap) {
        FastPlayer player = new FastPlayer();
        Movement189.on(gap).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal onto = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 6.3, true, true),
                Constraint.range(Constraint.Field.Z, 2.7, 4.3, true, true)), 2.0);
        return RouteSteps.board(new RouteEngine.Task(gap, null, player.following(), onto, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }

    private static StepMap.Step jump(StepBoard board) {
        return board.map.nodes.stream().flatMap(to -> board.steps.into(to).stream()).filter(step -> step.to.height == 2.0 && StepDirect.asks(step.from, step)).findFirst().get();
    }

    @Test
    public void aJumpProvenImpossibleStaysSoUntilABlockThereChanges() {
        StepBoard first = overAGap();
        first.direct.proves(jump(first));
        assertTrue(first.direct.isShut(jump(first)));
        first.direct.keeps(ways, first.worlds.at(0));
        StepBoard second = overAGap();
        assertFalse(second.direct.isShut(jump(second)));
        StepKnown.starts(ways, second);
        assertTrue(second.direct.isShut(jump(second)));
        FastWorld changed = second.worlds.at(0).copy();
        changed.set(2, 0, 1, STONE);
        StepBoard third = overAGap(changed);
        StepKnown.starts(ways, third);
        assertFalse(third.direct.isShut(jump(third)));
    }

    @Test
    public void theNextPressHasTheRouteBeforeItSearches() {
        int[][] found = new int[1][];
        furthest(found);
        assertNotNull(found[0]);
    }

    @Test
    public void aMissingBlockTakesAwayOnlyWhatLiesBehindIt() {
        world.set(13, 0, 0, BlockKind.EMPTY);
        int[][] found = new int[1][];
        double furthest = furthest(found);
        assertEquals(10.5, furthest, 0.6);
        assertEquals(null, found[0]);
    }

    private RouteGoal besideTheOldLanding(double block) {
        RouteEngine.Task whole = new RouteEngine.Task(world, null, start(), goal(), 1, () -> 0, () -> false, Thread::new);
        StepKnown known = new StepKnown(ways, RouteSteps.board(whole, (keys, yaws) -> false));
        double landed = known.root(start()).ways().stream().filter(at -> at.node.x == block + 0.5).mapToDouble(at -> at.player.posX).max().getAsDouble();
        boolean front = landed > block + 0.5;
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, front ? block - 0.3 : landed + 0.05, front ? landed - 0.05 : block + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
    }

    @Test
    public void landingsBehindAnOldOneOnTheNewGoalBlockKeepTheirWholeWay() {
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), besideTheOldLanding(13), 1, () -> 0, () -> false, Thread::new);
        StepBoard board = RouteSteps.board(task, (keys, yaws) -> true);
        StepKnown.starts(ways, board);
        assertTrue(board.arrivals().stream().anyMatch(at -> at.node.x > 14.0));
        for (StepArrival at : board.arrivals()) {
            StepArrival first = at;
            while (first.before != null) {
                first = first.before;
            }
            assertSame(board.start, first);
            assertEquals(at.tick, at.allKeys().length);
        }
    }

    @Test
    public void aGoalOnABlockOldWaysCrossedIsStillFound() {
        int[][] found = new int[1][];
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), besideTheOldLanding(13), 2, () -> found[0] == null ? 0 : found[0].length, () -> found[0] != null || System.nanoTime() > until, Thread::new);
        new RouteSteps(() -> false, () -> true, ways).search(task, (keys, yaws) -> (found[0] = keys) != null);
        assertNotNull(found[0]);
    }

    @Test
    public void aSecondPressAddsNothingTwice() {
        int size = ways.all().size();
        assertTrue(size > 5);
        int[][] found = new int[1][];
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), goal(), 1, () -> 0, () -> found[0] != null, Thread::new);
        StepBoard board = RouteSteps.board(task, (keys, yaws) -> (found[0] = keys) != null);
        StepKnown.starts(ways, board).keeps(board);
        assertEquals(size, ways.all().size());
    }

    @Test
    public void aSecondClickOnTheSameTrapdoorShutsItAgain() {
        int[] at = {1, 1, 1};
        world.set(at[0], at[1], at[2], BlockKind.of("minecraft:trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        PressedBlocks opens = PressedBlocks.findByHand(world, at, at).get(0);
        FastWorld open = opens.timeline(new FastWorld[]{world, world}, 0)[1];
        PressedBlocks shuts = PressedBlocks.findByHand(open, at, at).get(0);
        FastPlayer waits = start();
        waits.yaw = 90.0F;
        float[] place = {StepLand.Kind.STAND.ordinal(), 0.5F, 1.0F, 0.5F, 0.0F};
        KnownLeg root = ways.root(waits, place);
        ways.after(root, new int[20], new float[20], Arrays.asList(new KnownClick(opens, 5), new KnownClick(shuts, 10)), waits, place);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), goal(), 1, () -> 0, () -> false, Thread::new);
        StepKnown known = new StepKnown(ways, RouteSteps.board(task, (keys, yaws) -> false));
        StepArrival after = known.roots.stream().flatMap(one -> one.ways().stream()).filter(way -> way.clicks.size() == 2).findFirst().get();
        assertFalse(sameKind(after, 7, at));
        assertTrue(sameKind(after, 15, at));
    }

    private boolean sameKind(StepArrival at, int tick, int[] block) {
        return world.at(block[0], block[1], block[2]) == at.worlds.at(tick).at(block[0], block[1], block[2]) || Arrays.equals(world.at(block[0], block[1], block[2]).boxes, at.worlds.at(tick).at(block[0], block[1], block[2]).boxes);
    }
}
