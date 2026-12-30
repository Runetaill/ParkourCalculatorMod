package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepTurnsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});

    private static final float FAR = 3000.0F;

    private final FastWorld world = new FastWorld(-40, -10, -40, 40, 40, 40);

    private StepBoard board(int workers) {
        for (int x = -2; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(5, 0, 0, STONE);
        world.set(5, 0, 3, STONE);
        world.set(5, 0, -3, STONE);
        world.set(8, 0, 0, STONE);
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 7.7, 9.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, stands(0.5), goal, workers, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    @Test(timeout = 60000)
    public void aTryThatFailsIsSkippedAndTheSearchStillFindsTheWay() {
        AtomicInteger found = new AtomicInteger();
        StepBoard out = RouteSteps.board(board(1).task, (keys, yaws) -> {
            if (found.getAndIncrement() == 0) {
                throw new IllegalStateException();
            }
            return true;
        });
        assertTrue(RouteSteps.run(out));
        assertTrue(found.get() > 1);
    }

    private StepBoard finished() {
        StepBoard out = board(1);
        assertTrue(RouteSteps.run(out));
        return out;
    }

    @Test(timeout = 60000)
    public void aFinishedSearchLetsGoOfItsMapWhileItsThreadGoesOn() throws InterruptedException {
        WeakReference<StepBoard> board = new WeakReference<StepBoard>(finished());
        for (int i = 0; i < 100 && board.get() != null; i++) {
            System.gc();
            Thread.sleep(20L);
        }
        assertNull(board.get());
    }

    private StepBoard crowded(int workers) {
        StepBoard out = board(workers);
        for (int i = 0; i < workers; i++) {
            lands(out, stands(-1.5 + 0.4 * i), 5 + i);
        }
        return out;
    }

    private StepArrival lands(StepBoard board, FastPlayer player, int ticks) {
        StepArrival out = new StepArrival(board.start, board.start.node, player, new int[ticks], new float[ticks]);
        board.takes(out);
        return out;
    }

    private FastPlayer stands(double x) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, x, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        out.onGround = true;
        return out.following();
    }

    @Test
    public void aWayOfTwoLandingsPlaysExactlyAsItWasTaken() {
        Random random = new Random(3L);
        StepBoard board = board(1);
        for (int i = 0; i < 3000; i++) {
            StepArrival first = walks(board, board.start, random);
            StepArrival second = walks(board, first, random);
            board.takes(first);
            board.takes(second);
            FastPlayer played = board.worlds(second).plays(board.start, second.allKeys(), second.allYaws());
            assertEquals(second.player.posX, played.posX, 0.0);
            assertEquals(second.player.posZ, played.posZ, 0.0);
            assertEquals(second.player.motionX, played.motionX, 0.0);
            assertEquals(second.player.motionZ, played.motionZ, 0.0);
        }
    }

    @Test
    public void aLandingWithAClickIsCheckedInTheWorldsOfItsOwnFlight() {
        world.set(1, 1, 0, BlockKind.of("minecraft:trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        StepBoard board = board(1);
        int[] keys = new int[12];
        Arrays.fill(keys, FastMovement.W);
        float[] yaws = new float[keys.length];
        Arrays.fill(yaws, -90.0F);
        FastPlayer end = board.worlds.plays(board.start, keys, yaws);
        StepArrival next = new StepArrival(board.start, board.ground.under(end, world), end, keys, yaws);
        PressedBlocks hatch = PressedBlocks.findByHand(world, new int[]{1, 1, 0}, new int[]{1, 1, 0}).get(0);
        next.clicks = Collections.singletonList(new StepPresser.Click(hatch, keys.length - 1));
        FastWorld[] after = hatch.timeline(new FastWorld[]{world, world}, 0);
        next.worlds = new StepWorlds(after[1], after, next.tick);
        assertFalse(next.same(next.worlds.plays(board.start, keys, yaws)));
        board.start.moved = true;
        board.takes(next);
        assertTrue(next.laid);
        assertTrue(next.exact(end));
    }

    private StepArrival walks(StepBoard board, StepArrival from, Random random) {
        int[] keys = new int[3];
        float[] yaws = new float[keys.length];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = FastMovement.W;
            yaws[i] = FAR + random.nextFloat() * 360.0F;
        }
        float[] turned = FacingTurn.turned(from.player.yaw, yaws);
        yaws = from == board.start ? new float[]{yaws[0], yaws[1], turned[2]} : turned;
        return new StepArrival(from, board.start.node, board.worlds(from).plays(from, keys, yaws), keys, yaws);
    }

    @Test
    public void aJumpThatOnlyJustLandsIsKeptAsItWasPlayed() {
        Random random = new Random(5L);
        StepBoard board = board(1);
        int just = 0;
        for (int i = 0; i < 400_000 && just < 5; i++) {
            StepArrival next = leaps(board, random);
            if (!next.player.onGround || next.player.posY != 1.0 || next.same(board.worlds(next).plays(board.start, next.keys, FacingTurn.turned(board.start.player.yaw, next.yaws)))) {
                continue;
            }
            just++;
            double x = next.player.posX;
            double z = next.player.posZ;
            board.takes(next);
            assertTrue(next.laid);
            assertEquals(x, next.player.posX, 1.0e-6);
            assertEquals(z, next.player.posZ, 1.0e-6);
            assertTrue(next.exact(board.worlds(next).plays(board.start, next.keys, next.yaws)));
        }
        assertEquals(5, just);
    }

    private StepArrival leaps(StepBoard board, Random random) {
        int[] keys = new int[13];
        float[] yaws = new float[keys.length];
        for (int i = 0; i < keys.length; i++) {
            keys[i] = FastMovement.W | FastMovement.SPRINT | (i == 0 ? FastMovement.JUMP : 0);
            yaws[i] = FAR - 240.0F + random.nextFloat() * 60.0F;
        }
        return new StepArrival(board.start, board.start.node, board.worlds(board.start).plays(board.start, keys, yaws), keys, yaws);
    }

    @Test
    public void aLargerMapKeepsWhatWasReachedFromACopyOfTheStart() {
        StepBoard old = board(1);
        StepArrival copy = new StepArrival(old.start.node, old.start.player.copy());
        assertTrue(old.takes(new StepArrival(copy, old.start.node, stands(-1.0), new int[5], new float[5])));
        StepBoard next = board(1);
        int before = next.arrivals().size();
        next.takesOver(old);
        assertEquals(before + 1, next.arrivals().size());
        assertSame(next.start, next.arrivals().get(before).before);
    }

    @Test
    public void aLargerMapKeepsWhatWasReachedAfterAStopBesideTheBlock() {
        StepBoard old = board(1);
        StepArrival beside = new StepArrival(old.start, old.start.node, stands(-30.0), new int[5], new float[5]);
        assertTrue(old.takes(new StepArrival(beside, old.start.node, stands(-1.0), new int[5], new float[5])));
        StepBoard next = board(1);
        int before = next.arrivals().size();
        next.takesOver(old);
        assertEquals(before + 1, next.arrivals().size());
        assertSame(next.start.node, next.arrivals().get(before).before.node);
    }

    @Test
    public void runsInAllDirectionsStartOncePerBlock() {
        StepBoard board = board(1);
        assertTrue(board.fans(board.start.node));
        board.fanned(board.start.node, 1L);
        assertFalse(board.fans(board.start.node));
    }

    @Test
    public void jumpsNobodyTriedComeFirst() {
        StepBoard board = crowded(8);
        Set<StepMap.Alike> asked = new HashSet<StepMap.Alike>();
        for (int i = 0; i <= board.workers * 2 / 5; i++) {
            StepBoard.Job job = board.next();
            assertTrue(job.step.to.x + " " + job.step.to.z + " again", asked.add(job.step.alike));
        }
    }

    @Test
    public void onlyAQuarterOfTheThreadsWorksOnTheSameJump() {
        StepBoard board = crowded(8);
        Map<StepMap.Alike, Integer> busy = new HashMap<StepMap.Alike, Integer>();
        for (int i = 0; i < board.workers; i++) {
            busy.merge(board.next().step.alike, 1, Integer::sum);
        }
        assertTrue(busy.values().toString(), busy.values().stream().allMatch(count -> count <= 2));
    }

    @Test
    public void aLaterButFasterLandingDoesNotWaitForAllSlowerOnes() {
        assertTrue(waitsLess(board(8)));
    }

    @Test
    public void aStepSearchInsideASearchWithClicksKeepsItsOrder() {
        StepBoard board = board(8);
        board.spreads = false;
        assertFalse(waitsLess(board));
    }

    @Test
    public void oneThreadStillSearchesTheRealJumpsWhileTheRoadmapHasTheOthers() {
        assertTrue(realJumps(0) > 0);
        assertTrue(realJumps(2) > 0);
    }

    private static int realJumps(int lent) {
        FastWorld course = new FastWorld(-10, -10, -10, 90, 20, 10);
        for (int x = 0; x <= 80; x += 4) {
            course.set(x, 0, 0, STONE);
        }
        FastPlayer player = new FastPlayer();
        Movement189.on(course).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 79.7, 81.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(course, null, player.following(), goal, 4, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        board.lends(lent);
        int real = 0;
        for (int looks = 0, i = 0; i < 12 && looks < 4 - lent; i++) {
            StepBoard.Job job = board.next();
            if (job.ahead != null) {
                looks++;
            } else {
                real++;
                board.done(job);
            }
        }
        return real;
    }

    @Test
    public void theExactSearchTriesAStuckJumpWhileTheLookAheadStillFails() throws InterruptedException {
        FastWorld course = new FastWorld(-10, -10, -10, 90, 20, 10);
        for (int x = 0; x <= 80; x += 4) {
            course.set(x, 0, 0, STONE);
        }
        FastPlayer player = new FastPlayer();
        Movement189.on(course).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 79.7, 81.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        boolean[] over = new boolean[1];
        StepBoard board = RouteSteps.board(new RouteEngine.Task(course, null, player.following(), goal, 8, () -> 0, () -> over[0], Thread::new), (keys, yaws) -> true);
        StepSearch steps = new StepSearch(board);
        int looks = 0;
        boolean tried = false;
        for (int i = 0; i < 40 && !tried; i++) {
            StepBoard.Job job = board.next();
            if (job.ahead == null) {
                tried = job.runs() && !job.step.landed();
                if (job.step != null) {
                    job.from.notes().busy.remove(board.slot(job.step));
                }
                board.done(job);
            } else if (looks++ < 4) {
                over[0] = true;
                board.scout.search(steps, job.ahead);
                over[0] = false;
                board.done(job);
                Thread.sleep(50L);
            }
        }
        assertTrue(looks + " looks ahead", tried);
    }

    @Test(timeout = 60000)
    public void theRungIsTriedBeforeTheTopOfTheLadderAgain() {
        FastWorld course = new FastWorld(-10, -10, -10, 20, 20, 10);
        for (int x = -1; x <= 1; x++) {
            course.set(x, 1, 0, STONE);
        }
        course.set(5, 0, 0, STONE);
        course.set(5, 1, 0, STONE);
        course.set(4, 0, 0, LADDER);
        FastPlayer player = new FastPlayer();
        Movement189.on(course).reset(player, 0.5, 2.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 6.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 2.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(course, null, player, goal, 2, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        StepMap.Step top = board.steps.from(board.map.start).stream().filter(step -> step.to.stands() && step.to.height == 1.0).findFirst().get();
        StepMap.Step rung = board.steps.others(top).get(0);
        assertTrue(rung.to.hangs());
        StepArrival from = board.there(board.map.start).get(0);
        assertFalse(board.yields(from, top));
        top.spends(2_000L);
        assertTrue(board.yields(from, top));
        assertFalse(board.yields(from, rung));
        StepScout scout = new StepScout(board);
        assertSame(rung, looks(scout, top));
        rung.spends(2_000L);
        assertFalse(board.yields(from, top));
        assertSame(top, looks(scout, top));
        top.spends(2_000L);
        assertSame(rung, looks(scout, top));
        rung.lands(9.0);
        assertNull(scout.first(top, null, 0));
    }

    private static StepMap.Step looks(StepScout scout, StepMap.Step step) {
        StepScout.Ahead out = scout.first(step, null, 0);
        out.step.look.busy = false;
        return out.step;
    }

    @Test
    public void aTakeoffNearerThanAllThatMissedKeepsItsPrice() {
        for (int[] at : new int[][]{{0, 0}, {5, 3}, {5, -3}, {3, 0}, {5, 0}}) {
            world.set(at[0], 0, at[1], STONE);
        }
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 6.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, stands(0.5), goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        List<StepMap.Step> into = board.map.nodes.stream().flatMap(node -> board.steps.from(node).stream())
                .filter(step -> step.to.stands() && step.to.x == 5.5 && step.to.z == 0.5 && !step.beside).collect(Collectors.toList());
        StepMap.Step near = into.stream().filter(step -> step.from.x == 3.5).findFirst().get();
        List<StepMap.Step> far = into.stream().filter(step -> step.from.x != 3.5).collect(Collectors.toList());
        assertTrue(far.size() + " jumps from further away", far.size() >= 3);
        double before = near.cost();
        double other = far.get(2).cost();
        far.get(0).seeks(9_000_000_000L, false);
        far.get(1).seeks(9_000_000_000L, false);
        far.get(2).seeks(9_000_000_000L, false);
        assertEquals(before, near.cost(), 0.0);
        assertTrue(far.get(2).cost() > other + 100.0);
        near.seeks(1_000_000L, false);
        assertTrue(near.cost() > before + 100.0);
    }

    @Test
    public void aPlaceThatThreeJumpsMissedCostsMoreFromEverywhereUntilSomebodyLands() {
        for (int[] at : new int[][]{{0, 0}, {5, 0}, {2, 3}, {2, -3}, {2, 0}}) {
            world.set(at[0], 0, at[1], STONE);
        }
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.7, 6.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 1.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, stands(0.5), goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> true);
        List<StepMap.Step> into = board.map.nodes.stream().flatMap(node -> board.steps.from(node).stream())
                .filter(step -> step.to.stands() && step.to.x == 2.5 && step.to.z == 0.5 && !step.beside).collect(Collectors.toList());
        assertTrue(into.size() + " jumps", into.size() >= 4);
        StepMap.Step last = into.get(3);
        double before = last.cost();
        into.get(0).seeks(9_000_000_000L, false);
        into.get(1).seeks(9_000_000_000L, false);
        assertEquals(before, last.cost(), 0.0);
        into.get(2).seeks(2_000_000_000L, false);
        assertTrue(last.cost() > before + 100.0);
        into.get(0).seeks(1_000_000L, true);
        assertEquals(before, last.cost(), 0.0);
    }

    private boolean waitsLess(StepBoard board) {
        StepArrival last = null;
        for (int i = 0; i < 6; i++) {
            last = lands(board, stands(1.5 + 0.03 * i), 5);
        }
        FastPlayer fast = stands(1.5);
        fast.motionX = 0.25;
        return lands(board, fast, 9).crowd < last.crowd;
    }
}
