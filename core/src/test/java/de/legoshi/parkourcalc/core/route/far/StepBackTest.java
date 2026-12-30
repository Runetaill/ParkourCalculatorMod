package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepBackTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int WIDE_TURNS = 48;
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind POST = BlockKind.of("minecraft:fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 0.625});
    private static final long SLICE_NANOS = 200_000_000L;
    private static final int SLICES = 100;

    private final FastWorld world = new FastWorld(-40, -10, -40, 40, 40, 40);

    private StepBoard board() {
        for (int x = -4; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(7, 0, 0, STONE);
        return board(2.5, 7);
    }

    private StepBoard board(double start, int far) {
        return board(start, 0.5, far);
    }

    private StepBoard board(double startX, double startZ, int far) {
        return board(startX, 1.0, startZ, far, 1.0);
    }

    private StepBoard board(double startX, double startY, double startZ, int far, double height) {
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, far - 0.3, far + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), height);
        RouteEngine.Task task = new RouteEngine.Task(world, null, stands(startX, startY, startZ), goal, 1, () -> 0, () -> false, Thread::new);
        return RouteSteps.board(task, (keys, yaws) -> true);
    }

    private StepLand.Node top(StepBoard board, int x, int z) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.region[0] < x + 0.5 && node.region[1] > x + 0.5 && node.region[2] < z + 0.5 && node.region[3] > z + 0.5).findFirst().get();
    }

    private StepLand.Node top(StepBoard board, int x) {
        return board.map.nodes.stream().filter(node -> node.stands() && node.region[0] < x + 0.5 && node.region[1] > x + 0.5).findFirst().get();
    }

    private FastPlayer stands(double x, double z) {
        return stands(x, 1.0, z);
    }

    private FastPlayer stands(double x, double y, double z) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).reset(out, x, y, z, 0.0, -0.0784000015258789, 0.0, -90.0F);
        out.onGround = true;
        return out.following();
    }

    private StepBack.Answer asked(StepBoard board, StepMap.Step step) {
        StepBack.Answer got = board.back.lands(board, board.start, step, SLICE_NANOS);
        for (int i = 1; i < SLICES && !got.lands(); i++) {
            got = board.back.lands(board, board.start, step, SLICE_NANOS);
        }
        return got;
    }

    private void replays(StepBoard board, StepArrival last) {
        replays(board, last, 1.0);
    }

    private void replays(StepBoard board, StepArrival last, double height) {
        List<StepArrival> legs = new ArrayList<StepArrival>();
        for (StepArrival leg = last; leg != board.start; leg = leg.before) {
            assertNotNull(leg);
            legs.add(0, leg);
        }
        FastPlayer at = board.start.player.copy();
        for (StepArrival leg : legs) {
            FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, at, leg.keys, leg.yaws);
            at = states[leg.keys.length];
            assertEquals(leg.player.posX, at.posX, 0.0);
            assertEquals(leg.player.posZ, at.posZ, 0.0);
        }
        assertTrue(at.onGround);
        assertEquals(height, at.posY, 0.0);
    }

    @Test(timeout = 60000)
    public void aJumpOverFourBlocksLandsFromAStandstillAtTheEdge() {
        StepBoard board = board();
        StepLand.Node far = board.map.nodes.stream().filter(node -> node.stands() && node.x > 6.0).findFirst().get();
        StepMap.Step step = board.step(board.start.node, far);
        assertNotNull(step);
        StepBack.Answer got = asked(board, step);
        assertTrue(got.lands());
        StepArrival last = got.landings.get(got.landings.size() - 1);
        assertSame(far, last.node);
        replays(board, last);
        assertTrue(last.player.posX + " " + last.player.posZ, last.player.posX >= 6.7 && last.player.posX <= 8.3 && last.player.posZ >= -0.3 && last.player.posZ <= 1.3);
    }

    @Test(timeout = 60000)
    public void aJumpThatNeedsSpeedTakesItsRunUpFromTheBlocksBehind() {
        for (int x = -8; x <= -2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(2, 0, 0, STONE);
        world.set(6, 0, 0, STONE);
        world.set(11, 0, 0, STONE);
        StepBoard board = board(-5.5, 11);
        StepLand.Node takeoff = top(board, 6);
        StepLand.Node far = top(board, 11);
        StepMap.Step step = board.step(takeoff, far);
        assertNotNull(step);
        List<StepBack.Way> ways = StepBack.ways(board, top(board, -6), takeoff, far);
        StepBack.Way way = ways.stream().filter(one -> one.over.size() == 2).findFirst().get();
        assertSame(board.start, way.from);
        assertEquals(Arrays.asList(top(board, 2), takeoff), way.over);
        StepBack.Answer got = board.back.along(board, way, step);
        assertTrue(got.lands());
        assertSame(board.start, got.from);
        assertEquals(3, got.landings.size());
        assertSame(top(board, 2), got.landings.get(0).node);
        assertSame(takeoff, got.landings.get(1).node);
        StepArrival last = got.landings.get(2);
        assertSame(far, last.node);
        replays(board, last);
        assertTrue(last.player.posX + " " + last.player.posZ, last.player.posX >= 10.7 && last.player.posX <= 12.3 && last.player.posZ >= -0.3 && last.player.posZ <= 1.3);
    }

    @Test(timeout = 60000)
    public void aJumpTheDirectCheckFoundTooSlowGetsItsRunUpOnTheNextTry() {
        for (int x = -8; x <= -2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(2, 0, 0, STONE);
        world.set(6, 0, 0, STONE);
        world.set(11, 0, 0, STONE);
        StepBoard board = board(-5.5, 11);
        StepLand.Node takeoff = top(board, 6);
        StepMap.Step step = board.step(takeoff, top(board, 11));
        assertNotNull(step);
        StepArrival slow = new StepArrival(board.start, takeoff, stands(6.5, 0.5), new int[20], new float[20]);
        int slot = board.slot(step);
        slow.notes().direct.put(slot, true);
        assertTrue(board.direct.refuses(slow, step, 1));
        StepSearch search = new StepSearch(board);
        for (int i = 0; i < SLICES && !step.landed(); i++) {
            slow.notes().levels.put(slot, 1);
            search.search(slow, step);
        }
        assertTrue(step.landed());
    }

    @Test(timeout = 60000)
    public void aJumpThatNeedsSpeedUnderALowCeilingJumpsOnItsOwnFloorFirst() {
        for (int x = -3; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        for (int x = -3; x <= 1; x++) {
            world.set(x, 3, 0, STONE);
        }
        world.set(6, 1, 0, STONE);
        StepBoard board = board(-2.5, 1.0, 0.5, 6, 2.0);
        StepLand.Node takeoff = top(board, 0);
        StepLand.Node far = top(board, 6);
        StepMap.Step step = board.step(takeoff, far);
        assertNotNull(step);
        List<StepBack.Way> ways = StepBack.ways(board, takeoff, takeoff, far, board.start);
        StepBack.Way way = ways.get(0);
        assertSame(board.start, way.from);
        assertEquals(Arrays.asList(takeoff), way.over);
        StepBack.Answer got = board.back.along(board, way, step);
        assertTrue(got.lands());
        assertEquals(2, got.landings.size());
        assertSame(takeoff, got.landings.get(0).node);
        StepArrival last = got.landings.get(1);
        assertSame(far, last.node);
        replays(board, last, 2.0);
        assertTrue(last.keys.length + " ticks", got.landings.get(0).tick + last.keys.length > 12);
    }

    @Test(timeout = 60000)
    public void aJumpOffASingleBlockTakesItsRunUpOverThePostBesideIt() {
        world.set(0, 1, 0, STONE);
        world.set(0, 0, 1, POST);
        world.set(5, 2, 0, SLAB);
        StepBoard board = board(0.648, 2.0, 1.1, 5, 2.5);
        StepLand.Node takeoff = top(board, 0, 0);
        StepLand.Node post = board.map.nodes.stream().filter(node -> node.stands() && node.height == 1.5).findFirst().get();
        StepLand.Node far = top(board, 5);
        StepMap.Step step = board.step(takeoff, far);
        assertNotNull(step);
        assertTrue(StepBack.ways(board, takeoff, takeoff, far, board.start).stream().anyMatch(way -> way.from == board.start && way.over.equals(Arrays.asList(post, takeoff))));
        StepBack.Answer got = board.back.lands(board, board.start, step, SLICE_NANOS);
        got = got.lands() ? got : board.back.lands(board, board.start, step, SLICE_NANOS);
        got = got.lands() ? got : board.back.lands(board, board.start, step, SLICE_NANOS);
        assertTrue(got.lands());
        assertSame(post, got.landings.get(0).node);
        assertSame(takeoff, got.landings.get(1).node);
        replays(board, got.landings.get(2), 2.5);
    }

    @Test(timeout = 60000)
    public void aRunUpBlockNobodyStandsOnYetIsLandedOnFirst() {
        for (int x = 0; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(1, 0, -3, STONE);
        world.set(6, 0, 0, STONE);
        world.set(10, 0, 0, STONE);
        StepBoard board = board(1.5, -2.5, 10);
        StepLand.Node side = top(board, 1, -3);
        StepLand.Node run = top(board, 1, 0);
        StepLand.Node takeoff = top(board, 6, 0);
        StepLand.Node far = top(board, 10, 0);
        StepMap.Step step = board.step(takeoff, far);
        assertNotNull(step);
        List<StepBack.Way> ways = StepBack.ways(board, side, takeoff, far);
        StepBack.Way way = ways.stream().filter(one -> one.landsFirst).findFirst().get();
        assertSame(board.start, way.from);
        assertEquals(Arrays.asList(run, takeoff), way.over);
        StepBack.Answer got = board.back.along(board, way, step);
        assertTrue(got.lands());
        assertSame(board.start, got.from);
        assertEquals(3, got.landings.size());
        assertSame(run, got.landings.get(0).node);
        assertSame(takeoff, got.landings.get(1).node);
        StepArrival last = got.landings.get(2);
        assertSame(far, last.node);
        replays(board, last);
    }
    @Test(timeout = 60000)
    public void lookingAheadAlsoTakesTheRunUpOverABlockBeside() {
        for (int x = 0; x <= 2; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(1, 0, -3, STONE);
        world.set(1, 0, -6, STONE);
        world.set(6, 0, 0, STONE);
        world.set(10, 0, 0, STONE);
        StepBoard board = board(1.5, -5.5, 10);
        StepLand.Node side = top(board, 1, -3);
        StepLand.Node takeoff = top(board, 6, 0);
        StepLand.Node far = top(board, 10, 0);
        StepMap.Step step = board.step(takeoff, far);
        assertNotNull(step);
        StepArrival planned = StepScout.springs(board, side, -0.0784000015258789, 0);
        StepArrival via = new StepArrival(planned, takeoff, stands(6.5, 0.5), new int[0], new float[0]);
        assertTrue(via.guessed);
        List<StepBack.Way> ways = StepBack.ways(board, top(board, 1, -6), takeoff, far, via);
        StepBack.Way way = ways.stream().filter(one -> one.landsFirst && one.from == planned).findFirst().get();
        assertEquals(Arrays.asList(top(board, 1, 0), takeoff), way.over);
        StepBack.Answer got = board.back.along(board, way, step);
        assertTrue(got.lands());
        assertSame(planned, got.from);
        assertSame(far, got.landings.get(2).node);
        assertTrue(got.landings.get(2).guessed);
    }

    @Test(timeout = 60000)
    public void aBounceThatFallsShortIsLandedFromAnotherLandingOnTheSlime() {
        world.set(0, 3, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 6, 4.0);
        StepLand.Node slime = top(board, 3, 0);
        StepLand.Node far = top(board, 6, 0);
        StepArrival via = stopsOn(board, slime);
        assertTrue(String.valueOf(via.player.motionY), via.player.motionY > 0.65);
        HopGoal goal = HopGoal.stand(5.7, 7.3, -0.3, 1.3, 4.0);
        StepBack.Answer got = board.back.sprung(via, far, goal);
        for (int i = 1; i < 8 && !got.lands(); i++) {
            got = board.back.sprung(via, far, goal);
        }
        assertTrue(got.lands());
        assertSame(board.start, got.from);
        assertEquals(2, got.landings.size());
        assertSame(slime, got.landings.get(0).node);
        assertTrue(got.landings.get(0).player.motionY > 0.6);
        StepArrival last = got.landings.get(1);
        assertSame(far, last.node);
        replays(board, last, 4.0);
    }

    @Test(timeout = 60000)
    public void aBounceBesideAFencePostOnTheSlimeIsLandedFromTheRimAroundThePost() {
        world.set(0, 5, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(3, 1, 0, POST);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 6.0, 0.5, 6, 4.0);
        StepLand.Node slime = top(board, 3, 0);
        StepLand.Node far = top(board, 6, 0);
        StepArrival via = stopsOn(board, slime);
        HopGoal goal = HopGoal.stand(5.7, 7.3, -0.3, 1.3, 4.0);
        StepBack.Answer got = board.back.sprung(via, far, goal);
        for (int i = 1; i < 8 && !got.lands(); i++) {
            got = board.back.sprung(via, far, goal);
        }
        assertFalse(board.back.barren(via, far));
        assertTrue(got.lands());
        assertSame(slime, got.landings.get(0).node);
        replays(board, got.landings.get(1), 4.0);
    }

    @Test(timeout = 60000)
    public void aSearchTakesTheLandingsOfABounceThatFallsShortOnlyWhileItsBlockIsUnreached() {
        world.set(0, 3, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 6, 4.0);
        StepLand.Node slime = top(board, 3, 0);
        StepLand.Node far = top(board, 6, 0);
        StepArrival via = stopsOn(board, slime);
        StepSearch search = new StepSearch(board);
        List<StepArrival> landings = new ArrayList<StepArrival>();
        for (int i = 0; i < 8 && !search.sprung(via, board.step(slime, far), landings); i++) {
            assertTrue(landings.isEmpty());
        }
        assertEquals(1, landings.size());
        assertSame(far, landings.get(0).node);
        replays(board, landings.get(0), 4.0);
        landings.get(0).asks(landings.get(0).before, board.step(slime, far));
        board.takes(landings.get(0));
        assertFalse(search.sprung(via, board.step(slime, far), new ArrayList<StepArrival>()));
    }

    @Test(timeout = 60000)
    public void aBounceIsAskedBeforeTheWideTurnsAreSampled() {
        world.set(0, 3, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 6, 4.0);
        StepLand.Node slime = top(board, 3, 0);
        StepLand.Node far = top(board, 6, 0);
        StepArrival via = stopsOn(board, slime);
        HopGoal goal = HopGoal.stand(5.7, 7.3, -0.3, 1.3, 4.0);
        StepBack.Answer got = board.back.sprungSoon(via, far, goal);
        for (int i = 1; i < 8 && !got.lands(); i++) {
            got = board.back.sprung(via, far, goal);
        }
        assertTrue(got.lands());
        assertSame(far, got.landings.get(got.landings.size() - 1).node);
        assertTrue(String.valueOf(board.back.sampled(via, far)), board.back.sampled(via, far) < WIDE_TURNS);
    }

    @Test(timeout = 60000)
    public void aBounceThatNeedsAFasterLandingOnTheSlimeBeforeAsksTheJumpOntoThatSlimeForIt() {
        for (int x = -5; x <= 0; x++) {
            world.set(x, 7, 0, STONE);
        }
        world.set(6, 3, 0, SLIME);
        world.set(12, 0, 0, SLIME);
        world.set(16, 4, 0, STONE);
        StepBoard board = board(-4.5, 8.0, 0.5, 16, 5.0);
        StepLand.Node first = top(board, 6, 0);
        StepLand.Node second = top(board, 12, 0);
        StepLand.Node far = top(board, 16, 0);
        FastPlayer slow = rising(board, 0.75);
        Movement189.on(world).setPosition(slow, 6.2, 4.0, 0.5);
        slow.motionX = 0.1;
        StepArrival slowly = new StepArrival(board.start, first, slow, new int[0], new float[0]);
        assertTrue(board.takes(slowly));
        FastPlayer onward = rising(board, StepBounces.strength(0.75, second.height - first.height));
        Movement189.on(world).setPosition(onward, 12.2, 1.0, 0.5);
        StepArrival via = new StepArrival(slowly, second, onward, new int[0], new float[0]);
        HopGoal goal = HopGoal.stand(15.7, 17.3, -0.3, 1.3, 5.0);
        StepBack.Answer got = board.back.sprungSoon(via, far, goal);
        for (int i = 1; i < 4 && !got.lands(); i++) {
            got = board.back.sprung(via, far, goal);
        }
        assertTrue(got.lands());
        assertSame(far, got.landings.get(got.landings.size() - 1).node);
        assertSame(first, got.landings.get(0).node);
        assertSame(board.start, got.landings.get(0).before);
    }

    private StepArrival stopsOn(StepBoard board, StepLand.Node slime) {
        int[][] keys = {null};
        float[][] yaws = {null};
        HopSearch search = new HopSearch(new FastWorld[]{world}, board.start.player.copy(), HopGoal.stand(2.7, 4.3, -0.3, 1.3, 1.0).rising(0.65), () -> keys[0] != null, (pressed, turned, end) -> {
            keys[0] = pressed.clone();
            yaws[0] = turned.clone();
            return true;
        });
        search.run(() -> keys[0] != null);
        assertNotNull(keys[0]);
        FastPlayer landed = ModelReplay.states(new FastWorld[]{world}, 0, board.start.player.copy(), keys[0], yaws[0])[keys[0].length];
        landed.motionX = 0.0;
        landed.motionZ = 0.0;
        return new StepArrival(board.start, slime, landed, keys[0], yaws[0]);
    }

    @Test(timeout = 60000)
    public void aBounceMissedOutOfOneBlockIsLandedOutOfAnotherBlockAlreadyReached() {
        world.set(0, 3, 0, STONE);
        world.set(3, 3, -3, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 6, 4.0);
        StepLand.Node slime = top(board, 3, 0);
        StepLand.Node far = top(board, 6, 0);
        FastPlayer beside = board.start.player.copy();
        Movement189.on(world).reset(beside, 3.5, 4.0, -2.5, 0.0, -0.0784000015258789, 0.0, 0.0F);
        beside.onGround = true;
        StepArrival side = new StepArrival(null, top(board, 3, -3), beside, new int[0], new float[0]);
        FastPlayer sideways = rising(board, 0.65);
        sideways.posX = 3.5;
        sideways.posY = 1.0;
        sideways.posZ = 0.5;
        sideways.motionX = 0.0;
        sideways.motionZ = 0.2;
        StepArrival via = new StepArrival(side, slime, sideways, new int[0], new float[0]);
        List<StepArrival> got = new ArrayList<StepArrival>();
        for (int i = 0; i < 8 && got.isEmpty(); i++) {
            got = board.back.around(via, far, HopGoal.stand(5.7, 7.3, -0.3, 1.3, 4.0));
        }
        assertFalse(got.isEmpty());
        assertSame(board.start, got.get(0).before);
        assertSame(slime, got.get(got.size() - 2).node);
        assertSame(far, got.get(got.size() - 1).node);
        replays(board, got.get(got.size() - 1), 4.0);
    }

    @Test(timeout = 60000)
    public void aBounceThatLandsByItselfIsLeftAlone() {
        world.set(0, 3, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 0, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 6, 1.0);
        StepLand.Node slime = top(board, 3, 0);
        StepLand.Node far = top(board, 6, 0);
        int[][] keys = {null};
        float[][] yaws = {null};
        HopSearch search = new HopSearch(new FastWorld[]{world}, board.start.player.copy(), HopGoal.stand(2.7, 4.3, -0.3, 1.3, 1.0).rising(0.65), () -> keys[0] != null, (pressed, turned, end) -> {
            keys[0] = pressed.clone();
            yaws[0] = turned.clone();
            return true;
        });
        search.run(() -> keys[0] != null);
        assertNotNull(keys[0]);
        FastPlayer landed = ModelReplay.states(new FastWorld[]{world}, 0, board.start.player.copy(), keys[0], yaws[0])[keys[0].length];
        StepArrival via = new StepArrival(board.start, slime, landed, keys[0], yaws[0]);
        HopGoal goal = HopGoal.stand(5.7, 7.3, -0.3, 1.3, 1.0);
        for (int i = 0; i < 4; i++) {
            assertFalse(board.back.sprung(via, far, goal).lands());
        }
    }

    @Test(timeout = 60000)
    public void aBounceNoLandingSpotMakesIsNotSampledAgainAtAWeakerStrength() {
        world.set(0, 3, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 9, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 6, 10.0);
        StepLand.Node slime = top(board, 3, 0);
        StepLand.Node far = top(board, 6, 0);
        int[][] keys = {null};
        float[][] yaws = {null};
        HopSearch search = new HopSearch(new FastWorld[]{world}, board.start.player.copy(), HopGoal.stand(2.7, 4.3, -0.3, 1.3, 1.0).rising(0.65), () -> keys[0] != null, (pressed, turned, end) -> {
            keys[0] = pressed.clone();
            yaws[0] = turned.clone();
            return true;
        });
        search.run(() -> keys[0] != null);
        assertNotNull(keys[0]);
        FastPlayer landed = ModelReplay.states(new FastWorld[]{world}, 0, board.start.player.copy(), keys[0], yaws[0])[keys[0].length];
        FastPlayer weaker = landed.copy();
        weaker.motionY = landed.motionY - 0.1;
        StepArrival strong = new StepArrival(board.start, slime, landed, keys[0], yaws[0]);
        StepArrival weak = new StepArrival(board.start, slime, weaker, keys[0], yaws[0]);
        HopGoal goal = HopGoal.stand(5.7, 7.3, -0.3, 1.3, 10.0);
        for (int i = 0; i < 6 && !board.back.barren(strong, far); i++) {
            assertFalse(board.back.sprung(strong, far, goal).lands());
        }
        assertTrue(board.back.barren(strong, far));
        assertEquals(1, board.back.strengths(strong, far));
        assertFalse(board.back.sprung(weak, far, goal).lands());
        assertEquals(1, board.back.strengths(weak, far));
    }

    @Test(timeout = 60000)
    public void aStartThatCannotGiveTheBounceOrWouldHaveToTurnBackIsNotAsked() {
        world.set(0, 3, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 6, 4.0);
        StepLand.Node slime = top(board, 3, 0);
        double jumped = StepBounces.strength(StepLand.JUMP, -3.0);
        StepArrival soft = new StepArrival(board.start, slime, rising(board, jumped), new int[0], new float[0]);
        StepArrival strong = new StepArrival(board.start, slime, rising(board, 0.95), new int[0], new float[0]);
        StepArrival softer = new StepArrival(board.start, slime, rising(board, jumped - 0.05), new int[0], new float[0]);
        assertTrue(StepBack.befores(board, slime, soft, new double[]{1.0, 0.0}).contains(board.start));
        assertFalse(StepBack.befores(board, slime, soft, new double[]{-1.0, 0.0}).contains(board.start));
        assertFalse(StepBack.befores(board, slime, strong, new double[]{1.0, 0.0}).contains(board.start));
        assertFalse(StepBack.befores(board, slime, softer, new double[]{1.0, 0.0}).contains(board.start));
    }

    @Test(timeout = 60000)
    public void aStartOnASlimeWhoseBounceEndsTooWeakIsNotAsked() {
        world.set(0, 0, 0, SLIME);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 1.0, 0.5, 6, 4.0);
        StepLand.Node first = top(board, 0, 0);
        StepLand.Node second = top(board, 3, 0);
        StepArrival high = new StepArrival(board.start, first, rising(board, 0.9), new int[0], new float[0]);
        StepArrival low = new StepArrival(board.start, first, rising(board, 0.3), new int[0], new float[0]);
        double bounced = StepBounces.strength(0.9, 0.0);
        assertTrue(StepBack.befores(board, second, new StepArrival(high, second, rising(board, bounced), new int[0], new float[0]), new double[]{1.0, 0.0}).contains(high));
        assertFalse(StepBack.befores(board, second, new StepArrival(low, second, rising(board, bounced), new int[0], new float[0]), new double[]{1.0, 0.0}).contains(low));
    }

    @Test(timeout = 60000)
    public void aStartFarAboveTheSlimeIsAskedWhateverItsDirection() {
        world.set(0, 13, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 14.0, 0.5, 6, 4.0);
        StepLand.Node slime = top(board, 3, 0);
        StepArrival other = new StepArrival(board.start, slime, rising(board, 0.5), new int[0], new float[0]);
        StepArrival via = new StepArrival(other, slime, rising(board, StepBounces.strength(StepLand.JUMP, -13.0)), new int[0], new float[0]);
        assertTrue(StepBack.befores(board, slime, via, new double[]{0.0, 1.0}).contains(board.start));
    }

    @Test(timeout = 60000)
    public void theBounceFromTheSlimeBeforeIsOfferedAsAStrength() {
        world.set(0, 3, 0, SLIME);
        world.set(4, 0, 0, SLIME);
        world.set(7, 3, 0, STONE);
        StepBoard board = board(0.5, 4.0, 0.5, 7, 4.0);
        StepLand.Node first = top(board, 0, 0);
        StepLand.Node second = top(board, 4, 0);
        StepArrival high = new StepArrival(board.start, first, rising(board, 0.75), new int[0], new float[0]);
        assertTrue(board.takes(high));
        StepArrival via = new StepArrival(high, second, rising(board, 0.6), new int[0], new float[0]);
        double bounced = StepBounces.strength(0.75, second.height - first.height);
        assertTrue(bounced > 0.8);
        assertTrue(StepBack.alike(board, second, via).stream().anyMatch(at -> Math.abs(at.player.motionY - bounced) < 1.0e-9));
    }

    @Test(timeout = 60000)
    public void theFastestArrivalOnTheSlimeBeforeIsAskedFirst() {
        world.set(0, 0, 0, SLIME);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        StepBoard board = board(0.5, 1.0, 0.5, 6, 4.0);
        StepLand.Node first = top(board, 0, 0);
        StepLand.Node second = top(board, 3, 0);
        FastPlayer slow = rising(board, 0.9);
        slow.motionX = 0.1;
        FastPlayer fast = rising(board, 0.9);
        fast.motionX = 0.26;
        fast.posZ += 0.2;
        StepArrival slowly = new StepArrival(board.start, first, slow, new int[0], new float[0]);
        StepArrival quickly = new StepArrival(board.start, first, fast, new int[0], new float[0]);
        assertTrue(board.takes(slowly));
        assertTrue(board.takes(quickly));
        StepArrival via = new StepArrival(board.start, second, rising(board, StepBounces.strength(0.9, 0.0)), new int[0], new float[0]);
        List<StepArrival> asked = StepBack.befores(board, second, via, new double[]{1.0, 0.0});
        assertTrue(asked.contains(slowly));
        assertTrue(asked.indexOf(quickly) >= 0 && asked.indexOf(quickly) < asked.indexOf(slowly));
    }

    private static FastPlayer rising(StepBoard board, double up) {
        FastPlayer player = board.start.player.copy();
        player.motionY = up;
        return player;
    }
}
