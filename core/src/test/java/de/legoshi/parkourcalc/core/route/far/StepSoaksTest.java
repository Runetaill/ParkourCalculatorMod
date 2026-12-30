package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class StepSoaksTest {

    private static final BlockKind SHUT = BlockKind.of("minecraft:iron_trapdoor", 1, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1});
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);

    @Test
    public void waterThatOnlyAPlayerWithSpeedReachesIsDearOnASmallFloor() {
        assertEquals(StepSoaks.NEEDS_SPEED, overAFloor(1), 0.0);
        assertEquals(0.0, overAFloor(12), 0.0);
    }

    private static double overAFloor(int length) {
        FastWorld world = pool(5, 5, length, false, false);
        world.set(5, 1, 0, STONE);
        StepLand map = map(world, 5, 3.0);
        return price(map, water(map, 5));
    }

    @Test
    public void hangingWaterThePlayerOnlyFallsThroughIsDearFromAnyFloor() {
        assertEquals(StepSoaks.NEEDS_SPEED, price(5, 5, 12, false, false), 0.0);
        assertEquals(0.0, price(5, 5, 12, false, false, true), 0.0);
    }

    @Test
    public void aPoolFarBelowDoesNotMakeTheWaterAboveItCheap() {
        FastWorld world = pool(5, 5, 12, false, true);
        world.set(3, -6, 0, STONE);
        world.set(3, -5, 0, WATER);
        StepLand map = map(world, 5, 3.0);
        assertTrue(at(map, 0.5, 1.0, 0.5).hops.keySet().stream().anyMatch(node -> (node.swims() || node.dips()) && node.height < 0.0));
        assertEquals(StepSoaks.OUT_OF_REACH, price(map, water(map, 5)), 0.0);
    }

    @Test
    public void anAnswerThatRanOutOfTimeIsAskedAgain() {
        StepLand map = map(pool(5, 5, 12, false, true), 5, 3.0);
        StepLand.Node pool = water(map, 5);
        assertTrue(Double.isNaN(map.soaks.price(at(map, 0.5, 1.0, 0.5), pool, map.nodes, 0L)));
        assertEquals(StepSoaks.OUT_OF_REACH, price(map, pool), 0.0);
    }

    @Test
    public void aPlayerFloatsInHangingWaterOnlyWhenNotFallingTooFast() {
        assertTrue(StepFlight.floats(0.0, -0.2, -0.6));
        assertFalse(StepFlight.floats(0.0, -0.45, -0.6));
        assertTrue(StepFlight.floats(0.0, -0.45, -1.6));
    }

    @Test
    public void waterOnTopOfAWallHigherThanAnyJumpIsOutOfReach() {
        assertEquals(StepSoaks.OUT_OF_REACH, price(5, 5, 1, true, true), 0.0);
        assertEquals(StepSoaks.OUT_OF_REACH, price(5, 5, 12, false, true), 0.0);
    }

    @Test
    public void waterBehindOtherWaterCostsWhatTheFirstWaterCosts() {
        assertEquals(StepSoaks.NEEDS_SPEED, price(5, 6, 1, true, false), 0.0);
    }

    @Test
    public void aJumpIntoWaterIsPricedWhenAPlanHoldsItAndNotWhileTheMapIsMade() {
        StepLand map = map(pool(5, 5, 1, false, false), 5, 3.0);
        StepMap.Step dive = new StepMap(map, goal(5, 3.0).region()).known(at(map, 0.5, 1.0, 0.5)).stream().filter(step -> step.swims).findFirst().get();
        assertTrue(dive.cost() < StepSoaks.NEEDS_SPEED);
        assertTrue(dive.needsSpeed());
        assertTrue(dive.cost() >= StepSoaks.NEEDS_SPEED);
        assertFalse(dive.needsSpeed());
    }

    @Test
    public void aJumpIntoWaterBehindATrapdoorIsPricedAsWell() {
        FastWorld world = pool(5, 5, 1, false, true);
        for (int y = 1; y < 6; y++) {
            world.set(1, y, -1, STONE);
            world.set(1, y, 1, STONE);
        }
        world.set(0, 3, -1, BlockKind.of("minecraft:wooden_button", 2, 0.6F, new double[0]));
        world.set(1, 3, 0, SHUT);
        StepLand map = new StepLand(world, null, start(world), goal(5, 3.0).region(), StepScope.FIRST, StepDoors.in(world, new ArrayList<>()), StepCrew.ALONE, () -> false);
        List<StepMap.Step> behind = new StepMap(map, goal(5, 3.0).region()).known(at(map, 0.5, 1.0, 0.5)).stream().filter(step -> !step.doors.isEmpty() && (step.to.swims() || step.to.dips())).collect(Collectors.toList());
        assertFalse(behind.isEmpty());
        behind.forEach(step -> assertTrue(IntStream.range(0, 4).anyMatch(i -> step.needsSpeed())));
        behind.forEach(step -> assertTrue(step.cost() >= StepSoaks.NEEDS_SPEED));
    }

    @Test
    public void waterCloseByCostsNothingMore() {
        assertEquals(0.0, price(3, 3, 1, false, true), 0.0);
    }

    @Test
    public void aDryJumpThatNeedsSpeedIsDearOnlyOnASmallFloor() {
        StepMap.Step small = over(4, 1, 3, 1);
        assertTrue(small.rushed);
        assertTrue(small.needsSpeed());
        assertTrue(small.cost() >= StepSoaks.NEEDS_SPEED);
        assertFalse(small.needsSpeed());
        assertFalse(over(4, 1, 3, 12).needsSpeed());
        assertFalse(over(4, 1, 0, 1).needsSpeed());
    }

    @Test
    public void aJumpIsPricedOutOnlyWhenItEndsMoreThanABlockShort() {
        assertTrue(shortTwice(0.9) < StepSoaks.NEEDS_SPEED);
        assertTrue(shortTwice(1.4) >= StepSoaks.OUT_OF_REACH);
    }

    private static double shortTwice(double off) {
        StepMap.Step step = over(4, 1, 0, 1);
        step.fallsShort(off, true);
        step.fallsShort(off, false);
        return step.cost();
    }

    private static StepMap.Step over(int gap, int up, int side, int length) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        for (int i = 0; i <= length; i++) {
            world.set(-i, 0, 0, STONE);
        }
        for (int i = 5; i < 15 && length < 5; i++) {
            world.set(-i, 0, 0, STONE);
        }
        world.set(gap + 1, up, side, STONE);
        StepLand map = map(world, gap + 1, up + 1.0);
        return new StepMap(map, goal(gap + 1, up + 1.0).region()).known(at(map, 0.5, 1.0, 0.5)).stream().filter(step -> step.to == at(map, gap + 1.5, up + 1.0, side + 0.5)).findFirst().get();
    }

    private static StepLand.Node at(StepLand map, double x, double height, double z) {
        return map.nodes.stream().filter(node -> node.stands() && node.region[0] <= x && node.region[1] >= x && node.height == height && node.region[2] <= z && node.region[3] >= z).findFirst().get();
    }

    private static StepLand map(FastWorld world, int to, double height) {
        return new StepLand(world, null, start(world), goal(to, height).region(), () -> false);
    }

    private static FastPlayer start(FastWorld world) {
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        start.onGround = true;
        return start;
    }

    private static RouteGoal goal(int to, double height) {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, to - 0.3, to + 1.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), height);
    }

    private static FastWorld pool(int x, int to, int length, boolean hasRunIn, boolean onAWall) {
        return pool(x, to, length, hasRunIn, onAWall, false);
    }

    private static FastWorld pool(int x, int to, int length, boolean hasRunIn, boolean onAWall, boolean isDeep) {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        for (int i = 0; i <= length; i++) {
            world.set(-i, 0, 0, STONE);
        }
        for (int i = 5; i < 15 && hasRunIn; i++) {
            world.set(-i, 0, 0, STONE);
        }
        for (int i = x; i <= to; i++) {
            world.set(i, 3, 0, WATER);
            world.set(i, 2, 0, isDeep ? WATER : onAWall ? STONE : BlockKind.EMPTY);
        }
        return world;
    }

    private static double price(int x, int to, int length, boolean hasRunIn, boolean onAWall) {
        return price(x, to, length, hasRunIn, onAWall, false);
    }

    private static double price(int x, int to, int length, boolean hasRunIn, boolean onAWall, boolean isDeep) {
        StepLand map = map(pool(x, to, length, hasRunIn, onAWall, isDeep), to, 3.0);
        return price(map, water(map, to));
    }

    private static StepLand.Node water(StepLand map, int x) {
        StepLand.Node pool = map.nodes.stream().filter(node -> (node.swims() || node.dips()) && (int) Math.floor(node.x) == x).findFirst().orElse(null);
        assertNotNull(pool);
        return pool;
    }

    private static double price(StepLand map, StepLand.Node pool) {
        return IntStream.range(0, 4).mapToDouble(i -> map.soaks.price(at(map, 0.5, 1.0, 0.5), pool, map.nodes)).filter(price -> !Double.isNaN(price)).findFirst().orElse(-1.0);
    }
}
