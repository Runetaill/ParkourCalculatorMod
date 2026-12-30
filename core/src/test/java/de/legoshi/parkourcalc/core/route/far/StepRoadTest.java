package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepRoadTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int STONES = 36;
    private static final int APART = 4;
    private static final long LONGEST = 40_000_000_000L;

    private final FastWorld world = new FastWorld(-20, -10, -20, APART * STONES + 20, 30, 20);
    private int slime = -1;
    private double from = 0.5;
    private int[] keys;
    private float[] yaws;

    @Test
    public void aLongWayIsJoinedFromPiecesAndReplaysToTheGoal() {
        StepBoard board = board(3);
        assertTrue(runs(new StepRoad(board, null, true), board));
        replays(board);
    }

    @Test
    public void whatTheOrdinarySearchReachedCountsForThePiecesToo() {
        StepBoard board = board(3);
        RouteSteps.runs(board, () -> board.arrivals().size() > 12);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        double before = road.least(road.realStart());
        road.hears();
        assertTrue(road.least(road.realStart()) < before - 20.0);
        assertTrue(runs(road, board));
        replays(board);
    }

    @Test
    public void thePreviewFollowsTheWayThatThePiecesReachWhileTheyStillSearch() {
        StepBoard board = board(3);
        board.road = new StepRoad(board, null, true);
        StepSight look = new StepSight(board);
        List<RouteSight> seen = new ArrayList<RouteSight>();
        Thread searches = board.task.beside(() -> runs(board.road, board));
        while (board.best() == Integer.MAX_VALUE && searches.isAlive()) {
            RouteSight sight = new RouteSight();
            look.accept(sight);
            seen.add(sight);
        }
        assertTrue(seen.stream().anyMatch(sight -> sight.way.length > 30 && sight.reached > 5 && sight.pads.size() > 3));
        RouteSight last = new RouteSight();
        look.accept(last);
        assertEquals(from, last.way[0], 0.0);
        for (int i = 3; i < last.way.length; i += 3) {
            assertTrue(Math.hypot(last.way[i] - last.way[i - 3], last.way[i + 2] - last.way[i - 1]) < 0.7);
        }
        assertTrue(last.way[last.way.length - 3] > APART * (STONES - 3));
    }

    private void replays(StepBoard board) {
        FastPlayer player = board.task.origin();
        Movement189 movement = new Movement189(world);
        for (int i = 0; i < keys.length; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
        }
        assertTrue(player.onGround);
        assertEquals(1.0, player.posY, 0.0);
        assertEquals(APART * (STONES - 1) + 0.5, player.posX, 0.8);
    }

    @Test
    public void aStuckJumpIsAskedAsAChainAlsoWhenItsLandingIsTheGoalOfThePiece() {
        from = APART * (STONES - 3) + 0.5;
        StepBoard board = board(1);
        List<StepLand.Node> chain = new ArrayList<StepLand.Node>();
        for (int stone = STONES - 2; stone < STONES; stone++) {
            double x = APART * stone + 0.5;
            chain.add(board.map.nodes.stream().filter(node -> node != board.map.start && node.stands() && Math.abs(node.x - x) < 0.6).findFirst().get());
        }
        assertTrue(chain.get(1).aim);
        assertTrue(new StepFlyer(board, () -> false).chains(chain, 12_000_000_000L));
        assertNotNull(keys);
    }

    @Test
    public void aMapCutOutOfALargeOneKeepsTheHopsBetweenItsPlaces() {
        StepLand whole = board(1).map;
        StepLand part = new StepLand(whole, stands(10 * APART + 0.5), goal(14).region(), node -> node.x > 9 * APART && node.x < 15 * APART, () -> false);
        assertTrue(part.leads());
        int checked = 0;
        for (StepLand.Node node : part.nodes) {
            StepLand.Node like = whole.nodes.stream().filter(one -> one != whole.start && one.part == node.part && one.x == node.x && one.z == node.z).findFirst().orElse(null);
            if (node == part.start || like == null) {
                continue;
            }
            List<Double> kept = like.hops.values().stream().filter(hop -> part.nodes.stream().anyMatch(one -> one != part.start && one.part == hop.to.part)).map(hop -> (double) hop.by.ticks).sorted().collect(Collectors.toList());
            assertEquals(kept, node.hops.values().stream().map(hop -> (double) hop.by.ticks).sorted().collect(Collectors.toList()));
            checked += kept.size();
        }
        assertTrue(checked > 5);
    }

    @Test
    public void aMovingPlayerStopsExactlyOnTheSpot() {
        FastPlayer spot = stands(0.5);
        FastPlayer from = stands(0.2);
        from.motionX = 0.12;
        from.motionZ = -0.05;
        StepBoard board = board(1);
        StepArrival at = new StepArrival(board.map.start, from);
        StepWorlds worlds = new StepWorlds(board.task);
        StepPark.Stop stop = StepPark.onto(worlds, at, spot);
        assertNotNull(stop);
        FastPlayer ends = worlds.plays(at, stop.keys, stop.yaws);
        assertEquals(spot.posX, ends.posX, 1.0e-4);
        assertEquals(spot.posZ, ends.posZ, 1.0e-4);
        assertEquals(0.0, Math.hypot(ends.motionX, ends.motionZ), 0.0);
        assertTrue(ends.onGround);
    }

    @Test
    public void aPlayerWhoWouldSlideOffTheBlockStillStops() {
        FastPlayer from = stands(0.95);
        from.motionX = 0.25;
        stopsAt(from, stands(0.5));
    }

    @Test
    public void aSpotBehindAWallCornerAndAGapIsReached() {
        world.set(1, 0, 1, STONE);
        world.set(0, 1, 1, STONE);
        world.set(0, 2, 1, STONE);
        FastPlayer from = stands(1.5);
        Movement189.on(world).setPosition(from, 1.5, 1.0, 1.5);
        stopsAt(from, stands(0.5));
    }

    @Test
    public void aSpotAtTheVeryEdgeIsReachedWithoutFallingOff() {
        for (int i = 0; i < 12; i++) {
            FastPlayer from = stands(0.1 * i - 0.1);
            from.motionX = 0.2 * Math.cos(i);
            from.motionZ = 0.2 * Math.sin(i);
            stopsAt(from, stands(i % 2 == 0 ? 1.259 : -0.259), 1.0e-3);
        }
    }

    @Test
    public void aStopOneMillimetreFromTheEdgeDoesNotFall() {
        for (int i = 0; i < 24; i++) {
            FastPlayer from = stands(0.3 + 0.03 * i);
            from.motionX = 0.1 * Math.cos(i);
            from.motionZ = 0.1 * Math.sin(i);
            stopsAt(from, stands(1.299));
            stopsAt(from, stands(-0.299));
        }
    }

    @Test
    public void aPlayerStopsExactlyOnASpotBesideTheEdge() {
        for (double x : new double[]{-0.259, 0.35, 1.259}) {
            for (double z : new double[]{-0.259, 1.259}) {
                FastPlayer from = stands(0.4);
                from.motionX = 0.1;
                from.motionZ = 0.12;
                FastPlayer spot = stands(0.5);
                Movement189.on(world).setPosition(spot, x, 1.0, z);
                stopsAt(from, spot);
            }
        }
    }

    private void stopsAt(FastPlayer from, FastPlayer spot) {
        stopsAt(from, spot, 1.0e-4);
    }

    private void stopsAt(FastPlayer from, FastPlayer spot, double off) {
        StepBoard board = board(1);
        StepArrival at = new StepArrival(board.map.start, from);
        StepWorlds worlds = new StepWorlds(board.task);
        StepPark.Stop stop = StepPark.onto(worlds, at, spot);
        assertNotNull(stop);
        FastPlayer ends = worlds.plays(at, stop.keys, stop.yaws);
        assertEquals(0.0, Math.hypot(ends.posX - spot.posX, ends.posZ - spot.posZ), off);
        assertTrue(StepPark.rests(ends));
    }

    @Test
    public void aPieceAlsoSearchesWithAimedJumps() {
        StepBoard board = board(1);
        long until = System.nanoTime() + LONGEST;
        RouteSteps.runs(board, () -> board.hears != null || System.nanoTime() > until);
        assertNotNull(board.hears);
    }

    @Test
    public void aJumpBesideATrapdoorThatAButtonOpensGetsTimeForItsClick() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepRoad.Start start = road.real.starts.get(0);
        StepRoad.Job job = road.target(new StepRoad.Place(start, new StepArrival(board.map.start, board.task.origin()), 0.0));
        assertFalse(job.runsUp);
        assertTrue(new StepRoadPiece(road, job, start).patience < 1_000_000_000L);
        job.runsUp = true;
        assertEquals(3_000_000_000L, new StepRoadPiece(road, job, start).patience);
        job.from.fails = 4;
        assertEquals(3_000_000_000L, new StepRoadPiece(road, job, start).patience);
    }

    @Test
    public void aPieceEndsWhereAnotherPieceGoesOnInsteadOfPastItsFarEnd() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepRoad.Start ahead = road.recalls(stands(APART + 0.5), stone(board, 1));
        road.recalls(ahead, new StepArrival(stone(board, 25), stands(25 * APART + 0.5)), false);
        road.renews();
        StepRoad.Job job = road.target(new StepRoad.Place(road.real.starts.get(0), new StepArrival(board.map.start, board.task.origin()), 0.0));
        assertEquals(APART + 0.5, job.to.x, 0.5);
        for (int i = 1; i < job.line.size(); i++) {
            assertTrue(job.line.get(i).x - job.line.get(i - 1).x < 3 * APART);
        }
    }

    @Test
    public void aPartWhoseWayOnlyGoesBackOverItsOwnPlacesRestsAfterTwoVainLandings() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepLand.Node far = stone(board, 6);
        StepRoad.Start root = road.recalls(stands(5 * APART + 0.5), stone(board, 5));
        road.recalls(root, new StepArrival(far, stands(6 * APART + 0.5)), false);
        road.renews();
        StepRoad.Place back = root.isle.places.get(root.node.part);
        root.isle.places.get(far.part).busy = true;
        assertSame(back, road.leads(root.isle));
        back.fails = 2;
        assertNull(road.leads(root.isle));
        root.isle.places.get(far.part).busy = false;
        assertSame(root.isle.places.get(far.part), road.leads(root.isle));
    }

    @Test
    public void aBounceThatFailedWithLittleHeightIsStillTriedAfterAStrongerFall() {
        slime = 2;
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepRoad.Start start = road.real.starts.get(0);
        StepLand.Node on = stone(board, slime);
        StepMap.Step next = board.steps.from(on).stream().filter(step -> step.to.x > on.x + 2.0).findFirst().get();
        road.lands(start, bounces(on, 0.6));
        road.lands(start, bounces(on, 0.9));
        assertEquals(0.6, road.real.places.get(on.part).at.player.motionY, 0.0);
        assertTrue(road.bouncesTooWeakly(road.real.places.get(on.part).at, next));
        assertFalse(road.bouncesTooWeakly(road.real.places.get(on.part).at, next));
        road.renews();
        road.lands(start, bounces(on, 0.61));
        assertEquals(0.6, road.real.places.get(on.part).at.player.motionY, 0.0);
        road.lands(start, bounces(on, 0.9));
        assertEquals(0.9, road.real.places.get(on.part).at.player.motionY, 0.0);
        assertTrue(road.prices().isEmpty());
    }

    @Test
    public void anErrorInAPieceLeavesTheWayToTheOrdinarySearch() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.real.starts.clear();
        road.real.places.values().forEach(place -> place.at = null);
        road.helps(false);
        assertNotNull(road.failure);
        assertTrue(road.over());
        road.ends();
    }

    @Test
    public void aPieceStoppedBecauseItsTargetIsAlreadyReachedDoesNotCountAsMissed() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepRoad.Start start = road.real.starts.get(0);
        road.lands(start, waits(board, 4, 10));
        road.lands(start, waits(board, 5, 20));
        StepRoad.Place from = road.real.places.get(stone(board, 5).part);
        StepRoad.Job job = road.target(from);
        StepRoad.Start other = new StepRoad.Start(stands(job.to.x), job.to, false);
        other.isle = road.real;
        road.real.starts.add(other);
        road.lands(other, new StepArrival(job.to, stands(job.to.x)));
        assertTrue(road.passes(job));
        road.works(job);
        assertEquals(1, from.fails);
        assertNull(road.again());
        assertTrue(road.prices().isEmpty());
    }

    @Test
    public void aJumpThatWasLandedOnceIsNotPricedAsDoubtfulLater() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepMap.Step hop = board.steps.from(stone(board, 3)).get(0);
        StepMap.Step other = board.steps.from(stone(board, 5)).get(0);
        road.answers(Collections.singletonList(hop), StepAsks.Answer.YES, 0.0, System.nanoTime());
        road.closes(hop, 600.0);
        road.answers(Collections.singletonList(hop), StepAsks.Answer.UNKNOWN, 0.0, System.nanoTime());
        assertTrue(road.prices().isEmpty());
        road.closes(other, 600.0);
        assertEquals(Collections.singleton(StepRoad.key(other)), road.prices().keySet());
        road.closes(hop, 3000.0);
        assertEquals(2, road.prices().size());
    }

    @Test
    public void aJumpThatTwiceLandsOnlyFromOtherTakeoffsLosesItsQuickYes() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepMap.Step hop = board.steps.from(stone(board, 3)).get(0);
        road.answers(Collections.singletonList(hop), StepAsks.Answer.YES, 0.0, System.nanoTime());
        road.landsOnlyFromBeside(hop);
        road.closes(hop, 600.0);
        assertTrue(road.prices().isEmpty());
        road.landsOnlyFromBeside(hop);
        road.closes(hop, 600.0);
        assertEquals(Collections.singleton(StepRoad.key(hop)), road.prices().keySet());
    }

    @Test
    public void aWaterJumpThatDrownsGetsDearerWithEachMissUpToALimit() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        long hop = StepRoad.key(board.steps.from(stone(board, 3)).get(0));
        road.drowns(Collections.singletonMap(hop, 1));
        assertEquals(200.0, road.prices().get(hop), 0.0);
        road.drowns(Collections.singletonMap(hop, 1));
        assertEquals(400.0, road.prices().get(hop), 0.0);
        road.drowns(Collections.singletonMap(hop, 5));
        assertEquals(600.0, road.prices().get(hop), 0.0);
    }

    @Test
    public void aPlaceThatTwoWaysMissedFromIsLeftAloneUntilOneLands() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepLand.Node from = stone(board, 3);
        StepMap.Step hop = board.steps.from(from).stream().filter(step -> step.to.part != from.part).findFirst().get();
        double before = road.price(hop);
        road.leaves(from, stone(board, 4), false);
        road.leaves(from, stone(board, 4), false);
        assertEquals(before, road.price(hop), 0.0);
        road.leaves(from, stone(board, 5), false);
        assertEquals(before + 200.0, road.price(hop), 0.0);
        road.leaves(from, stone(board, 5), true);
        assertEquals(before, road.price(hop), 0.0);
        road.leaves(from, stone(board, 6), false);
        assertEquals(before, road.price(hop), 0.0);
    }

    @Test
    public void aDoubtfulJumpThatNeedsAFastRunCostsMoreThanAnotherDoubtfulJump() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepMap.Step running = board.steps.from(stone(board, 3)).get(0);
        StepMap.Step standing = board.steps.from(stone(board, 5)).get(0);
        road.answers(Collections.singletonList(running), StepAsks.Answer.MAYBE, 600.0, System.nanoTime());
        road.answers(Collections.singletonList(standing), StepAsks.Answer.MAYBE, 0.0, System.nanoTime());
        assertEquals(600.0, road.prices().get(StepRoad.key(running)), 0.0);
        assertEquals(100.0, road.prices().get(StepRoad.key(standing)), 0.0);
    }

    private StepArrival waits(StepBoard board, int stone, int ticks) {
        StepLand.Node node = stone(board, stone);
        return new StepArrival(new StepArrival(board.map.start, board.task.origin()), node, stands(node.x), new int[ticks], new float[ticks]);
    }

    @Test
    public void aLandingThatDoesNotPlayInTheWholeWorldIsRefused() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        StepRoad.Start start = road.real.starts.get(0);
        StepArrival from = new StepArrival(start.node, start.player);
        int[] keys = new int[3];
        float[] yaws = new float[3];
        FastPlayer real = board.worlds.plays(from, keys, yaws);
        assertNotNull(road.plays(start, new StepArrival(from, start.node, real, keys, yaws)));
        FastPlayer wrong = real.copy();
        wrong.posX += 1.0;
        assertNull(road.plays(start, new StepArrival(from, start.node, wrong, keys, yaws)));
    }

    @Test
    public void nobodyFallsPastTheBlocksThatAPieceDoesNotRead() {
        FastWorld world = new FastWorld(0, 0, 0, 40, 40, 12).play(MovementRules.forVersion("1.12.2"));
        for (int z = 0; z <= 12; z++) {
            for (int x = 0; x <= 13; x++) {
                world.set(x, 10, z, STONE);
            }
            for (int y = 0; y <= 40; y++) {
                world.set(15, y, z, STONE);
            }
        }
        double[] at = {4.5, 11.0, 6.5};
        FastWorld cut = StepRoadPiece.cut(world, at, at, 10);
        assertEquals(world.rules(), cut.rules());
        assertEquals(world.at(0, 10, 6), cut.at(0, 10, 6));
        FastPlayer player = new FastPlayer();
        Movement189.on(cut).setPosition(player, at[0], at[1], at[2]);
        int[] keys = new int[80];
        float[] yaws = new float[80];
        Arrays.fill(keys, FastMovement.W);
        Arrays.fill(yaws, -90.0F);
        FastPlayer out = new StepWorlds(cut, null, 0).plays(new StepArrival(null, player), keys, yaws);
        assertTrue(out.posX < 14.0);
    }

    @Test
    public void aRefusedJumpIsForgivenOnlyOnce() {
        StepRoad road = new StepRoad(board(1), null, true);
        road.renews();
        road.knows(7L, 3000.0);
        road.forgets();
        assertEquals(1500.0, road.prices().get(7L), 0.0);
        road.knows(7L, 3000.0);
        road.knows(8L, 600.0);
        road.forgets();
        assertEquals(3000.0, road.prices().get(7L), 0.0);
        assertEquals(300.0, road.prices().get(8L), 0.0);
    }

    @Test
    public void aPartWhoseEntryIsNeverReachedIsEnteredWhereverItRestsFurtherAlong() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepRoad.Start root = road.recalls(stands(3 * APART + 0.5), stone(board, 3));
        StepRoad.Isle isle = root.isle;
        StepRoad.Start one = behind(board, road, root, 8);
        StepRoad.Start two = behind(board, road, root, 11);
        StepRoad.Start far = behind(board, road, one, 9);
        road.recalls(far, new StepArrival(stone(board, 10), stands(10 * APART + 0.5)), false);
        road.recalls(two, new StepArrival(stone(board, 12), stands(12 * APART + 0.5)), false);
        assertEquals(2, road.scatters(isle));
        assertSame(one.isle, far.isle);
        assertEquals(3, one.isle.places.size());
        assertEquals(2, two.isle.places.size());
        assertTrue(one.isle != isle && two.isle != isle && one.isle != two.isle);
        assertSame(one, one.isle.starts.get(0));
        assertSame(two, two.isle.starts.get(0));
    }

    @Test
    public void aLandingThatCannotStopOnAPartsSpotIsKeptAndNotFlownAgainForThatPart() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepRoad.Start start = road.real.starts.get(0);
        StepLand.Node far = stone(board, 5);
        StepRoad.Start entry = road.recalls(stands(5 * APART + 0.5), far);
        road.lands(start, waits(board, 5, 20));
        StepRoad.Place landed = road.real.places.get(far.part);
        road.refuses(entry.isle, landed, true);
        assertSame(landed, road.real.places.get(far.part));
        assertFalse(road.hasIsle(far));
        StepRoad.Start next = road.recalls(stands(5 * APART + 0.5), far);
        road.refuses(next.isle, landed, false);
        assertNull(road.real.places.get(far.part));
        assertTrue(road.hasIsle(far));
    }

    @Test
    public void aSolvedPartInsideAnotherIsFreedOnceTheWayStandsAtItsStart() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepRoad.Start root = road.recalls(stands(3 * APART + 0.5), stone(board, 3));
        StepRoad.Isle isle = root.isle;
        StepRoad.Start one = behind(board, road, root, 6);
        StepRoad.Start far = behind(board, road, one, 7);
        road.recalls(far, new StepArrival(stone(board, 8), stands(8 * APART + 0.5)), false);
        StepRoad.Place own = isle.places.put(stone(board, 6).part, new StepRoad.Place(one, new StepArrival(stone(board, 6), stands(6 * APART + 0.5)), 0.0));
        road.lands(road.real.starts.get(0), waits(board, 6, 10));
        assertSame(own, isle.places.get(stone(board, 6).part));
        assertTrue(one.isle != isle);
        assertSame(one, one.isle.starts.get(0));
        assertSame(one.isle, far.isle);
        assertEquals(3, one.isle.places.size());
        assertEquals(2, isle.places.size());
    }

    private StepRoad.Start behind(StepBoard board, StepRoad road, StepRoad.Start from, int stone) {
        StepLand.Node node = stone(board, stone);
        road.recalls(from, new StepArrival(node, stands(stone * APART + 0.5)), false);
        StepRoad.Start out = new StepRoad.Start(stands(stone * APART + 0.5), node, false);
        out.isle = from.isle;
        out.before = from.isle.places.get(node.part);
        out.before.start = out;
        from.isle.starts.add(out);
        return out;
    }

    private StepArrival bounces(StepLand.Node slime, double up) {
        FastPlayer out = stands(slime.x);
        out.motionY = up;
        return new StepArrival(slime, out);
    }

    static boolean runs(StepRoad road, StepBoard board) {
        List<Thread> threads = new ArrayList<Thread>();
        for (int i = 0; i < board.workers; i++) {
            threads.add(board.task.beside(() -> road.helps(false)));
        }
        for (Thread thread : threads) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                throw new AssertionError(e);
            }
        }
        road.ends();
        return board.best() < Integer.MAX_VALUE;
    }

    private static StepLand.Node stone(StepBoard board, int stone) {
        return board.map.nodes.stream().filter(node -> node != board.map.start && Math.abs(node.x - APART * stone - 0.5) < 0.5).findFirst().get();
    }

    @Test
    public void eachMissMakesAJumpDearerAndAHardJumpMoreThanAnEasyOne() {
        world.set(5 * APART + 2, 0, 2, STONE);
        StepBoard board = board(1);
        StepLand.Node onto = stone(board, 5);
        StepLand.Node near = board.map.nodes.stream().filter(node -> node.z > 2.0).findFirst().get();
        StepMap.Step hard = jump(board, stone(board, 4), onto);
        StepMap.Step easy = jump(board, near, onto);
        for (int times = 1; times < 6; times++) {
            assertTrue(StepOdds.missed(hard, times) > StepOdds.missed(easy, times));
            assertTrue(StepOdds.missed(hard, times) >= StepOdds.missed(hard, times - 1));
        }
    }

    @Test
    public void threeSecondsOfTriesFromStandstillWithoutALandingCountAsOneMiss() {
        StepBoard board = board(1);
        StepRoad road = new StepRoad(board, null, true);
        road.renews();
        StepMap.Step jump = jump(board, stone(board, 4), stone(board, 5));
        road.strikes(jump, 1_600_000_000L);
        assertEquals(0.0, road.prices().getOrDefault(StepRoad.key(jump), 0.0), 0.0);
        road.strikes(jump, 1_600_000_000L);
        assertEquals(StepOdds.missed(jump, 1), road.prices().getOrDefault(StepRoad.key(jump), 0.0), 1.0e-9);
    }

    private static StepMap.Step jump(StepBoard board, StepLand.Node from, StepLand.Node to) {
        return board.steps.from(from).stream().filter(step -> step.to.part == to.part).findFirst().get();
    }

    private StepBoard board(int threads) {
        for (int i = 0; i < STONES; i++) {
            world.set(APART * i, 0, 0, i == slime ? SLIME : STONE);
        }
        RouteGoal goal = goal(STONES - 1);
        FastPlayer start = stands(from);
        long until = System.nanoTime() + LONGEST;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, threads, () -> 0, () -> System.nanoTime() > until, Thread::new).with(() -> threads);
        return new StepBoard(task, (keys, yaws) -> {
            this.keys = keys.clone();
            this.yaws = yaws.clone();
            return true;
        }, new StepLand(world, null, start, goal.region(), task::over), null, StepSearch.MOST_LEVELS, threads);
    }

    private FastPlayer stands(double x) {
        FastPlayer out = new FastPlayer();
        new Movement189(world).setPosition(out, x, 1.0, 0.5);
        out.onGround = true;
        out.motionY = -0.0784000015258789;
        return out;
    }

    private static RouteGoal goal(int stone) {
        double x = APART * stone;
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, false, false),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, false, false), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0)), 1.0);
    }
}
