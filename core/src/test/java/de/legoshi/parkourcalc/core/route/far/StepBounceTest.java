package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepBounceTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind PLATE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 0.4, 1});
    private static final BlockKind HALF = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final AABB STAIR_TOP = new AABB(new Vec3dCore(34.7, 18.4, -0.3), new Vec3dCore(36.3, 18.4, 1.3));
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind POST = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.25, 0, 0.25, 0.75, 1.5, 0.75});
    private static final BlockKind CHEST = BlockKind.of("minecraft:chest", 0, 0.6F, new double[]{0.0625, 0, 0.0625, 0.9375, 0.875, 0.9375});
    private static final BlockKind BUTTON = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.875, 0.375, 0.3125, 1, 0.625, 0.6875});
    private static final double WEAK = 0.68;
    private static final double HARD = 3000.0;
    private static final double RESTS = -0.0784000015258789;
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});

    @Test
    public void onlyThePartOfASlimeThatBouncesCountsAsSlime() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-4, 5, 0, STONE);
        world.set(0, 0, 0, SLIME);
        world.set(0, 1, 1, CHEST);
        world.set(1, 1, 1, CHEST);
        world.set(-1, 1, 0, BUTTON);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -3.5, 6.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(-0.3, 1.0, -0.3), new Vec3dCore(1.3, 1.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        List<StepLand.Node> beside = new ArrayList<StepLand.Node>();
        for (StepLand.Node node : land.nodes) {
            if (node.stands() && node.height == 1.0 && node.cells != null && node.id > 0) {
                boolean bounces = Arrays.stream(node.rects).anyMatch(rect -> HopRects.meet(rect, new double[]{0.0, 1.0, 0.0, 1.0}) != null);
                assertEquals(bounces, node.slime);
                beside.add(node);
            }
        }
        assertEquals(2, beside.size());
        assertEquals(1, beside.stream().filter(node -> node.slime).count());
    }

    @Test
    public void aWeakerBounceThatReachesStaysOnTheMapBesideAStrongerOne() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(-1, 10, 1, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(4, 5, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(3.7, 6.0, -0.3), new Vec3dCore(5.3, 6.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepLand.Node ledge = at(land, 11.0);
        StepLand.Node slime = at(land, 1.0);
        StepMap.Step down = step(map, ledge, slime);
        StepMap.Step up = step(map, slime, at(land, 6.0));
        assertTrue(slime.bounce > down.bounce + 0.3);
        assertTrue(up.carried(down.bounce));
        assertTrue(map.left(ledge) < StepMap.NEVER);
    }

    @Test
    public void aBounceThatIsTooWeakForTheWallInBetweenDoesNotReachALowerBlockBehindIt() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(5, -4, 0, STONE);
        for (int y = -10; y <= 5; y++) {
            for (int z = -20; z <= 20; z++) {
                world.set(3, y, z, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(4.7, -3.0, -0.3), new Vec3dCore(6.3, -3.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepLand.Node slime = at(land, 1.0);
        StepMap.Step over = step(new StepMap(land, goal), slime, at(land, -3.0));
        assertTrue(StepFlight.apex(slime.bounce) > 6.0);
        assertTrue(over.carried(slime.bounce));
        assertFalse(over.carried(StepLand.JUMP));
        assertFalse(over.carried(0.7));
    }

    @Test
    public void aBounceThatIsTooWeakForTheWallInBetweenDoesNotReachTheWaterBehindIt() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(5, 0, 0, WATER);
        for (int y = -10; y <= 5; y++) {
            for (int z = -20; z <= 20; z++) {
                world.set(3, y, z, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(5.0, 0.0, 0.0), new Vec3dCore(6.0, 1.0, 1.0));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepLand.Node slime = at(land, 1.0);
        StepMap.Step over = new StepMap(land, goal).from(slime).stream().filter(step -> step.swims).findFirst().get();
        assertTrue(over.carried(slime.bounce));
        assertFalse(over.carried(StepLand.JUMP));
        assertFalse(over.carried(0.7));
    }

    @Test
    public void aBounceAfterALongFallCarriesNoFurtherThanTheSpeedThatIsLeft() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(10, 8, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(9.7, 9.0, -0.3), new Vec3dCore(11.3, 9.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap.Step up = step(new StepMap(land, goal), at(land, 1.0), at(land, 9.0));
        assertTrue(up.carried(1.6));
        assertFalse(up.carried(1.4));
    }

    @Test
    public void aJumpOntoASlimeThreeLowerBouncesBackUpToTheSameHeight() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 3, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(5, 3, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 4.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(4.7, 4.0, -0.3), new Vec3dCore(6.3, 4.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        assertTrue(map.left(at(land, 1.0)) < StepMap.NEVER);
    }

    @Test
    public void theLeastSpeedOfABounceIsKnownToAFewThousandths() {
        for (int rise = 2; rise <= 5; rise++) {
            FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
            world.set(-1, 29, 0, STONE);
            world.set(1, 0, 0, SLIME);
            world.set(3, rise, 0, STONE);
            FastPlayer start = new FastPlayer();
            new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
            start.onGround = true;
            AABB goal = new AABB(new Vec3dCore(2.7, 1.0 + rise, -0.3), new Vec3dCore(4.3, 1.0 + rise, 1.3));
            StepLand land = new StepLand(world, null, start, goal, () -> false);
            StepMap.Step up = step(new StepMap(land, goal), at(land, 1.0), at(land, 1.0 + rise));
            assertFalse(up.carried(up.weakest() - 0.001));
            assertTrue(up.carried(up.weakest() + 0.005));
        }
    }

    @Test
    public void theStrengthOfABounceIsTheOneTheGameGives() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 0, 0, SLIME);
        Movement189 movement = new Movement189(world);
        for (int drop = 0; drop <= 18; drop += 6) {
            for (double speed = StepLand.JUMP; speed < 1.6; speed += 0.0037) {
                FastPlayer p = new FastPlayer();
                movement.setPosition(p, 0.5, 1.0 + drop, 0.5);
                p.motionY = speed;
                for (boolean falls = false; !falls || p.motionY < 0.0; falls |= p.motionY < 0.0) {
                    movement.tick(p, 0);
                }
                assertEquals(p.motionY, StepBounces.strength(speed, -drop), 1.0e-9);
            }
        }
    }

    @Test
    public void aWeakArrivalStaysWeakThroughAChainOfSlimes() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(-1, 10, 1, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(4, 0, 0, SLIME);
        world.set(7, 8, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(6.7, 9.0, -0.3), new Vec3dCore(8.3, 9.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        assertTrue(map.left(at(land, 30.0)) < StepMap.NEVER);
        assertTrue(map.left(at(land, 11.0)) >= StepMap.NEVER);
    }

    @Test
    public void aJumpMissedWithAWeakBounceIsNotCountedOnBehindTheSlimeBefore() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(4, 0, 0, SLIME);
        world.set(7, 1, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(6.7, 2.0, -0.3), new Vec3dCore(8.3, 2.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepLand.Node second = land.nodes.stream().filter(node -> node.x > 4.0 && node.x < 5.0).findFirst().get();
        StepMap.Step over = map.known(second).stream().filter(step -> step.to.height == 2.0).findFirst().get();
        StepMap.Step into = map.known(at(land, 1.0)).stream().filter(step -> step.to == second).findFirst().get();
        double weak = 1.0;
        double weaker = StepBounces.strength(weak, 0.0);
        assertTrue(over.carried(weaker));
        double before = map.ends(into, map.reach(step -> 0.0, null, 0.0), weak);
        over.misses(0, 0, weaker);
        over.doubts(1000.0, weaker);
        map.respread();
        StepSpread.Reach after = map.reach(step -> 0.0, null, 0.0);
        assertTrue(map.ends(into, after, weak) > before + 10.0);
        assertEquals(before, map.ends(into, after, into.from.bounce), 1.0);
    }

    @Test
    public void aBounceWeighedAsTooWeakKeepsTheWayOpenForAStrongerOneBehindTheSlimeBefore() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(4, 0, 0, SLIME);
        world.set(7, 1, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(6.7, 2.0, -0.3), new Vec3dCore(8.3, 2.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepLand.Node second = land.nodes.stream().filter(node -> node.x > 4.0 && node.x < 5.0).findFirst().get();
        StepMap.Step over = map.known(second).stream().filter(step -> step.to.height == 2.0).findFirst().get();
        StepMap.Step into = map.known(at(land, 1.0)).stream().filter(step -> step.to == second).findFirst().get();
        double weak = 1.0;
        double weaker = StepBounces.strength(weak, 0.0);
        assertTrue(over.carried(weaker));
        double before = map.ends(into, map.reach(step -> 0.0, null, 0.0), weak);
        over.weighed = over.weighed.with(Double.NEGATIVE_INFINITY, weaker + StepMap.STRONGER, 600.0);
        map.respread();
        StepSpread.Reach after = map.reach(step -> 0.0, null, 0.0);
        assertTrue(map.ends(into, after, weak) > before + 10.0);
        assertEquals(before, map.ends(into, after, into.from.bounce), 1.0);
    }

    @Test
    public void aPlanWithoutThePricesOfTheTriesIsTheOneOfANewMap() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 29, 0, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(4, 0, 0, SLIME);
        world.set(7, 1, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 30.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(6.7, 2.0, -0.3), new Vec3dCore(8.3, 2.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        for (StepLand.Node node : land.nodes) {
            for (StepMap.Step step : map.known(node)) {
                step.misses(0, 0, 1.0);
                step.doubts(1000.0, 1.0);
                step.spends(5_000_000_000L);
            }
        }
        StepMap untouched = new StepMap(land, goal);
        double[] left = untouched.reach(step -> 0.0, null, 0.0).left;
        assertArrayEquals(left, map.untried(step -> 0.0, null).left, 0.0);
        assertTrue(map.reach(step -> 0.0, null, 0.0).left[land.start.id] > left[land.start.id]);
    }

    @Test
    public void aSlimeLandingThatFallsShortIsAskedForWithMoreSpeed() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 9, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 3, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 10.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(5.7, 4.0, -0.3), new Vec3dCore(7.3, 4.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepMap.Step up = step(map, at(land, 1.0), at(land, 4.0));
        double[] pad = {5.7, 7.3, -0.3, 1.3};
        assertNotNull(StepGoals.carry(up, pad, Collections.singletonList(falls(2.8, 0.0)), 1.0, 0));
        assertNull(StepGoals.carry(up, pad, Arrays.asList(falls(2.8, 0.0), falls(3.8, 0.3)), 1.0, 0));
        assertTrue(StepGoals.tooSlow(up, falls(2.8, -0.1), 1.0));
        assertFalse(StepGoals.tooSlow(up, falls(3.8, 0.3), 1.0));
    }

    @Test
    public void aBounceIntoWaterIsAskedForWithThePoolItself() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 0, 0, STONE);
        world.set(3, 0, 0, SLIME);
        for (int y = 1; y < 4; y++) {
            world.set(5, y, 0, BlockKind.of("minecraft:water", 0, 0.6F, new double[0]));
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(5.0, 3.0, 0.0), new Vec3dCore(6.0, 3.0, 1.0)), () -> false);
        StepLand.Node pool = land.nodes.stream().filter(StepLand.Node::swims).findFirst().get();
        assertSame(pool.region, StepTrial.pad(null, pool));
    }

    @Test
    public void aSlowBounceDoesNotReachWaterFarAbove() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(-1, 19, 0, STONE);
        world.set(1, 0, 0, SLIME);
        world.set(5, 8, 0, BlockKind.of("minecraft:water", 0, 0.6F, new double[0]));
        world.set(5, 7, 0, STONE);
        world.set(7, 8, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, -0.5, 20.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(6.7, 9.0, -0.3), new Vec3dCore(8.3, 9.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepLand.Node slime = at(land, 1.0);
        StepMap.Step into = map.from(slime).stream().filter(step -> step.to.swims() || step.to.dips()).findFirst().get();
        assertFalse(into.carried(0.8));
        assertTrue(into.carried(slime.bounce));
        assertTrue(map.from(slime).stream().filter(step -> step.swims).noneMatch(step -> step.carried(0.8)));
    }

    private static FastPlayer falls(double x, double speed) {
        FastPlayer out = new FastPlayer();
        out.posX = x;
        out.posZ = 0.5;
        out.motionX = speed;
        out.motionY = 0.9;
        return out;
    }

    @Test
    public void aLandingIsAskedForTowardsTheNextPlace() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        world.set(0, 0, 0, STONE);
        world.set(3, 0, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(2.7, 1.0, -0.3), new Vec3dCore(4.3, 1.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepLand.Node first = land.nodes.stream().filter(node -> node.stands() && node.x < 1.0).findFirst().get();
        StepLand.Node next = land.nodes.stream().filter(node -> node.stands() && node.x > 3.0).findFirst().get();
        FastPlayer landed = new FastPlayer();
        landed.posX = 0.5;
        landed.posZ = 0.5;
        AABB far = StepGoals.further(first, next, Collections.singletonList(landed), 0).region();
        assertEquals(0.9, far.min.x, 1.0e-6);
        assertTrue(far.max.x >= 1.3);
    }

    @Test
    public void aRunUpIsAskedForAwayFromTheNextPlace() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        for (int x = -6; x <= 0; x++) {
            world.set(x, 0, 0, STONE);
        }
        world.set(4, 0, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        AABB goal = new AABB(new Vec3dCore(3.7, 1.0, -0.3), new Vec3dCore(5.3, 1.0, 1.3));
        StepLand land = new StepLand(world, null, start, goal, () -> false);
        StepLand.Node next = land.nodes.stream().filter(node -> node.stands() && node.x > 3.0).findFirst().get();
        StepLand.Node floor = land.nodes.stream().filter(node -> node.stands() && node != next).max(Comparator.comparingDouble(node -> node.region[1] - node.region[0])).get();
        double west = Math.max(floor.region[0], HopRects.hull(floor.rects)[0]);
        FastPlayer landed = new FastPlayer();
        landed.posX = west + 2.0;
        landed.posZ = 0.5;
        assertEquals(west + 1.4, StepGoals.runUp(floor, next, Collections.singletonList(landed)).region().max.x, 1.0e-6);
        landed.posX = west + 0.4;
        assertEquals(west + 0.2, StepGoals.runUp(floor, next, Collections.singletonList(landed)).region().max.x, 1.0e-6);
        landed.posX = west + 0.05;
        assertNull(StepGoals.runUp(floor, next, Collections.singletonList(landed)));
    }

    @Test
    public void aSlimeIsLeftForTheOneThatStillLeadsToTheGoal() {
        FastWorld world = slimes();
        StepLand land = new StepLand(world, null, above(world), STAIR_TOP, () -> false);
        StepMap map = new StepMap(land, STAIR_TOP);
        StepBounces bounces = new StepBounces(map, 1.0);
        StepBounces.Way strong = bounces.way(at(land, 24.0), 1.09);
        assertEquals(11.0, strong.next.to.height, 0.0);
        assertTrue(strong.left < 200.0);
        assertNull(bounces.way(at(land, 17.0), 0.36).next);
    }

    @Test(timeout = 60000)
    public void oneBouncePerSlimeReachesTheGoal() {
        FastWorld world = slimes();
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, STAIR_TOP.min.x, STAIR_TOP.max.x, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 18.4);
        AtomicBoolean found = new AtomicBoolean();
        long until = System.nanoTime() + 50_000_000_000L;
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, above(world), goal, 2, () -> 0, () -> found.get() || System.nanoTime() > until, Thread::new), (keys, yaws) -> {
            found.set(true);
            return true;
        });
        long began = System.nanoTime();
        assertTrue(RouteSteps.run(board));
        System.out.println("STAIR " + board.best() + " after " + (System.nanoTime() - began) / 1_000_000L + " ms");
    }

    @Test
    public void aSlimeBesideAWallIsAskedForOnTheSideThatLeadsOn() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 40, 20);
        world.set(0, 0, 0, SLIME);
        world.set(-4, 3, 2, STONE);
        world.set(3, 8, 0, STONE);
        for (int x = -5; x <= -3; x++) {
            for (int y = 1; y <= 6; y++) {
                for (int z = -3; z <= 1; z++) {
                    world.set(x, y, z, STONE);
                }
            }
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 3.5, 9.0, 0.5);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -3.8, -3.2, true, true), Constraint.range(Constraint.Field.Z, 2.3, 2.7, true, true)), 4.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
        StepLand.Node slime = at(board.map, 1.0);
        StepMap.Step up = step(board.steps, slime, at(board.map, 4.0));
        FastPlayer landed = start.copy();
        new Movement189(world).setPosition(landed, 0.8, 1.0, 0.08);
        landed.motionX = -0.21;
        landed.motionY = 0.96;
        landed.motionZ = 0.07;
        landed.sprinting = true;
        double[] box = StepAims.box(board, up, StepTrial.on(goal, up.to), Collections.singletonList(new StepArrival(board.start, slime, landed, new int[30], new float[30])));
        assertTrue(box[2] > 0.0);
        assertTrue(box[3] > 0.9);
    }

    @Test
    public void aLandingIsNeverAskedForInsideAPostOnTheSlime() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 40, 20);
        world.set(0, 0, 0, SLIME);
        world.set(1, 0, 0, SLIME);
        world.set(0, 1, 0, POST);
        world.set(0, 0, 4, STONE);
        world.set(0, 8, -3, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 9.0, -2.5);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 0.2, 0.8, true, true), Constraint.range(Constraint.Field.Z, 4.2, 4.8, true, true)), 1.0);
        StepBoard board = RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
        StepLand.Node slime = board.map.nodes.stream().filter(node -> node.slime).findFirst().get();
        StepLand.Node flat = board.map.nodes.stream().filter(node -> node.stands() && node.z > 3.0).findFirst().get();
        StepMap.Step on = step(board.steps, slime, flat);
        FastPlayer landed = start.copy();
        new Movement189(world).setPosition(landed, 1.2, 1.0, 0.5);
        landed.motionY = 0.9;
        landed.motionZ = 0.2;
        landed.sprinting = true;
        double[] box = StepAims.box(board, on, StepTrial.on(goal, on.to), Collections.singletonList(new StepArrival(board.start, slime, landed, new int[30], new float[30])));
        new Movement189(world).setPosition(landed, (box[0] + box[1]) / 2.0, 1.0, (box[2] + box[3]) / 2.0);
        assertTrue(new Movement189(world).free(landed));
    }

    @Test
    public void aSlimeCountsAsReachedOnlyByABounceOfTheSameStrength() {
        StepBoard board = stairs();
        StepLand.Node low = at(board.map, 11.0);
        StepLand.Node high = at(board.map, 24.0);
        StepArrival from = lands(board.start, high, 50, high.bounce);
        StepMap.Step down = step(board.steps, from.node, low);
        double strength = StepBounces.strength(high.bounce, -13.0);
        int flies = StepGoals.flies(down, high.bounce);
        board.takes(lands(from, low, flies, strength + 0.03));
        assertEquals(Integer.MAX_VALUE, board.soonest(from, down));
        StepArrival same = lands(from, low, flies, strength);
        same.further = true;
        board.takes(same);
        assertEquals(50 + flies, board.soonest(from, down));
    }

    @Test
    public void noStepLeadsOverAnotherSlime() {
        StepBoard board = stairs();
        StepLand.Node slime = at(board.map, 24.0);
        assertTrue(board.steps.from(slime).stream().noneMatch(step -> step.to == at(board.map, 14.0)));
    }

    @Test
    public void aSlimeArrivalTooSlowForTheNextBounceIsHopeless() {
        StepBoard board = stairs();
        StepLand.Node high = at(board.map, 24.0);
        StepLand.Node low = at(board.map, 11.0);
        StepMap.Step into = step(board.steps, high, low);
        StepMap.Step next = step(board.steps, low, at(board.map, 14.0));
        StepArrival before = lands(board.start, high, 40, high.bounce);
        assertTrue(StepGoals.hopeless(lands(before, low, 30, 0.0), into, next, 1.0));
        StepArrival strong = lands(before, low, 30, low.bounce);
        strong.player.motionX = 0.3;
        assertFalse(StepGoals.hopeless(strong, into, next, 1.0));
    }

    @Test
    public void afterAMissedBounceTheSlimeIsLandedOnAgainFirst() {
        StepBoard board = stairs();
        StepLand.Node slime = at(board.map, 24.0);
        StepArrival before = lands(board.start, at(board.map, 30.0), 30, 1.0);
        board.takes(before);
        StepArrival landing = lands(before, slime, 30, 1.09);
        board.takes(landing);
        board.relands(landing, step(board.steps, slime, at(board.map, 11.0)));
        StepBoard.Job job = board.next();
        assertSame(before, job.from);
        assertSame(slime, job.step.to);
    }

    @Test
    public void aBounceThatMissedIsAskedNextFromAnotherLandingOnTheSlime() {
        StepBoard board = stairs();
        StepLand.Node slime = at(board.map, 24.0);
        StepMap.Step step = step(board.steps, slime, at(board.map, 11.0));
        StepArrival before = lands(board.start, at(board.map, 30.0), 30, 1.0);
        List<StepArrival> known = Arrays.asList(lands(before, slime, 30, 1.09), lands(before, slime, 31, 1.09), lands(before, slime, 32, 1.09));
        board.scout.next();
        StepScout.Look look = board.scout.look(step);
        Set<StepArrival> asked = new HashSet<StepArrival>();
        for (int miss = 0; miss < known.size(); miss++) {
            StepArrival next = board.scout.leastAsked(look, step, known);
            look.asks(next);
            asked.add(next);
        }
        assertEquals(known.size(), asked.size());
    }

    @Test
    public void aLandingTooSlowAfterADoubleJumpIsLandedAnewThoughItWasMissedBefore() {
        StepBoard board = stairs();
        StepLand.Node slime = at(board.map, 17.0);
        StepMap.Step last = board.steps.from(slime).stream().filter(board::ends).findFirst().get();
        StepArrival before = lands(lands(board.start, at(board.map, 24.0), 40, 1.07), at(board.map, 11.0), 40, 1.402);
        StepArrival via = lands(before, slime, 50, 0.467);
        Movement189.on(slimes()).setPosition(via.player, 32.122, 17.0, 0.168);
        via.player.motionX = 0.255;
        via.player.motionZ = 0.0;
        via.player.onGround = true;
        board.scout.next();
        StepScout.Look look = board.scout.look(last);
        via.notes().vain.add(last.to.id);
        board.scout.search(new StepSearch(board), new StepScout.Ahead(last, via, look, 1, false));
        assertTrue(board.back.strengths(via, last.to) > 0);
    }

    @Test
    public void aJumpOutOfReachDoesNotReplaceTheMissedOneThatCanBeReached() {
        StepBoard board = stairs();
        StepLand.Node slime = at(board.map, 24.0);
        StepMap.Step near = step(board.steps, slime, at(board.map, 11.0));
        StepMap.Step far = step(board.steps, slime, at(board.map, 30.0));
        StepArrival before = lands(board.start, at(board.map, 30.0), 30, 1.0);
        board.needsParts(lands(before, slime, 30, 1.09), near);
        assertSame(near, before.missed(slime));
        board.needsParts(lands(before, slime, 32, 0.0), far);
        assertSame(near, before.missed(slime));
        assertNull(before.missed(at(board.map, 11.0)));
    }

    @Test
    public void theLowestRungInReachIsTheEasiest() {
        StepBoard board = besideALadder();
        StepLand.Node slime = at(board.map, 2.0);
        StepMap.Step high = step(board.steps, slime, rung(board.map, 5.0));
        StepMap.Step low = step(board.steps, slime, rung(board.map, 4.0));
        assertTrue(StepGoals.reaches(low, 0.926, 1.0));
        assertSame(low, StepGoals.easiest(board.steps, high, 0.926, 1.0));
        assertFalse(StepGoals.reaches(low, 0.809, 1.0));
        assertSame(high, StepGoals.easiest(board.steps, high, 0.809, 1.0));
    }

    @Test(timeout = 60000)
    public void aSlimeIsLandedOnAgainWhenNothingGoesOnFromTheFirstSpot() {
        StepBoard board = aroundAPillar();
        StepLand.Node slime = at(board.map, 1.0);
        StepLand.Node pane = board.map.nodes.stream().filter(node -> node.stands() && node.height == 3.0 && node.x > 2.0).findFirst().get();
        StepMap.Step on = step(board.steps, slime, pane);
        FastPlayer landed = board.start.player.copy();
        new Movement189(board.task.world).setPosition(landed, 0.004, 1.0, 0.988);
        landed.motionX = 0.135;
        landed.motionY = 0.6897;
        landed.motionZ = -0.185;
        landed.onGround = true;
        StepArrival first = new StepArrival(board.start, slime, landed, new int[20], new float[20]);
        assertTrue(board.leaps.solves(first, on, Double.NEGATIVE_INFINITY, 400_000_000L).isEmpty());
        List<StepArrival> landings = new ArrayList<StepArrival>();
        for (int i = 0; i < 20 && !new StepSearch(board).landsAnew(first, on, landings); i++) {
            board.start.notes().vainBefore.clear();
        }
        assertFalse(landings.isEmpty());
        StepArrival last = landings.get(0);
        assertSame(pane, last.node);
        assertSame(slime, last.before.node);
        FastPlayer at = board.start.player.copy();
        for (StepArrival leg : Arrays.asList(last.before, last)) {
            at = ModelReplay.states(new FastWorld[]{board.task.world}, 0, at, leg.keys, leg.yaws)[leg.keys.length];
            assertEquals(leg.player.posX, at.posX, 0.0);
            assertEquals(leg.player.posZ, at.posZ, 0.0);
        }
        assertEquals(3.0, at.posY, 0.0);
    }

    private static StepBoard aroundAPillar() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 40, 20);
        world.set(0, 0, 0, SLIME);
        world.set(0, 4, 5, HALF);
        for (int y = 2; y <= 5; y++) {
            world.set(0, y, 3, STONE);
            world.set(-1, y, 3, BlockKind.of("minecraft:stained_glass_pane", 0, 0.6F, new double[]{0.5, 0, 0.4375, 1, 1, 0.5625}));
            world.set(1, y, 3, BlockKind.of("minecraft:stained_glass_pane", 0, 0.6F, new double[]{0, 0, 0.4375, 0.5, 1, 0.5625}));
        }
        for (int y = 1; y <= 5; y++) {
            world.set(-1, y, -2, STONE);
            world.set(1, y, -2, STONE);
        }
        world.set(2, 2, -2, BlockKind.of("minecraft:stained_glass_pane", 0, 0.6F, new double[]{0, 0, 0.4375, 0.5, 1, 0.5625}));
        FastPlayer start = new FastPlayer();
        Movement189.on(world).reset(start, -0.258, 4.5, 5.983, 0.007, -0.0784000015258789, -0.283, 180.0F);
        start.onGround = true;
        start.sprinting = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 2.0, 2.8, true, true), Constraint.range(Constraint.Field.Z, -1.85, -1.15, true, true)), 3.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }

    private static StepLand.Node rung(StepLand land, double height) {
        return land.nodes.stream().filter(node -> node.hangs() && node.height == height).findFirst().get();
    }

    private static StepBoard besideALadder() {
        FastWorld world = new FastWorld(-20, -10, -20, 40, 40, 20);
        world.set(0, 8, 0, STONE);
        world.set(0, 8, -1, STONE);
        world.set(7, 1, 0, SLIME);
        for (int y = 4; y <= 6; y++) {
            world.set(13, y, -2, LADDER);
            world.set(14, y, -2, STONE);
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 9.0, 0.5);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 13.7, 15.3, true, true), Constraint.range(Constraint.Field.Z, -2.3, -0.7, true, true)), 7.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }

    private static StepBoard stairs() {
        FastWorld world = slimes();
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, STAIR_TOP.min.x, STAIR_TOP.max.x, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 18.4);
        return RouteSteps.board(new RouteEngine.Task(world, null, above(world), goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }

    private static StepArrival lands(StepArrival from, StepLand.Node node, int ticks, double speed) {
        FastPlayer player = from.player.copy();
        player.posX = node.x;
        player.posY = node.height;
        player.motionY = speed;
        return new StepArrival(from, node, player, new int[ticks], new float[ticks]);
    }

    private static FastPlayer above(FastWorld world) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 38.0, 0.5);
        start.onGround = true;
        return start;
    }

    private static FastWorld slimes() {
        FastWorld world = new FastWorld(-20, -10, -20, 60, 60, 20);
        for (int x = -2; x <= 2; x++) {
            world.set(x, 37, 0, STONE);
        }
        int[][] tops = {{6, 30}, {12, 24}, {19, 11}, {26, 14}, {32, 17}};
        for (int[] top : tops) {
            world.set(top[0], top[1] - 1, 0, SLIME);
        }
        world.set(35, 18, 0, PLATE);
        return world;
    }

    @Test
    public void aPlanLeavesTheCircleOverASlimeWhoseBounceIsTooWeak() {
        StepBoard board = aroundTheSlime();
        StepLand.Node slime = top(board.map, 5, 0);
        assertTrue(plans(board).stream().anyMatch(step -> step.to == slime));
        StepArrival at = lands(board.start, top(board.map, 0, 0), 12, RESTS);
        board.takes(at);
        at = jumps(board, at, slime, WEAK);
        for (int[] block : new int[][]{{5, -3}, {3, -5}, {1, -3}, {0, 0}}) {
            at = jumps(board, at, top(board.map, block[0], block[1]), RESTS);
        }
        StepMap.Step hard = step(board.steps, top(board.map, 13, 4), top(board.map, 9, 0));
        misses(board, hard, HARD);
        board.map.nodes.stream().flatMap(node -> board.steps.known(node).stream()).filter(step -> step.to == slime && !step.landed()).forEach(step -> misses(board, step, 3.0 * HARD));
        List<StepMap.Step> plan = plans(board);
        assertTrue(plan.get(plan.size() - 1).to.aim);
        assertTrue(plan.contains(hard));
    }

    @Test
    public void aBlockBeforeASlimeIsAsFarFromTheGoalAsTheBounceItReallyGets() {
        StepBoard board = aroundTheSlime();
        StepLand.Node slime = top(board.map, 5, 0);
        StepArrival before = lands(board.start, top(board.map, 0, 0), 12, RESTS);
        board.takes(before);
        StepMap.Step down = step(board.steps, before.node, slime);
        double real = down.bounce - 0.04;
        StepArrival low = jumps(board, before, slime, real);
        down.look.level = 1;
        down.springs(0.0, 0.0);
        misses(board, step(board.steps, top(board.map, 13, 4), top(board.map, 9, 0)), HARD);
        step(board.steps, slime, top(board.map, 9, 0)).doubts(HARD, real - 0.03);
        board.map.nodes.stream().flatMap(node -> board.steps.known(node).stream()).filter(step -> step.to == slime && step != down).forEach(step -> misses(board, step, 3.0 * HARD));
        plans(board);
        assertTrue(board.scout.ends(down, RESTS) + " ticks over the slime, " + board.scout.left(low) + " from it", board.scout.ends(down, RESTS) >= Math.min(HARD, board.scout.left(low)));
    }

    @Test
    public void aHardBounceWaitsWhileAnEasierOneBesideItHasNoTry() {
        FastWorld world = new FastWorld(-60, -10, -20, 40, 50, 60);
        for (int x = -36; x <= 0; x += 4) {
            world.set(x, 8, 0, STONE);
        }
        world.set(5, 3, 0, SLIME);
        world.set(9, 7, 0, STONE);
        world.set(8, 5, 3, STONE);
        world.set(11, 6, 3, STONE);
        StepBoard board = overTheSlime(world, -35.5);
        StepMap.Step hard = step(board.steps, top(board.map, 5, 0), top(board.map, 9, 0));
        StepMap.Step easy = step(board.steps, top(board.map, 5, 0), top(board.map, 8, 3));
        StepArrival before = lands(board.start, top(board.map, 0, 0), 12, RESTS);
        board.takes(before);
        StepArrival low = lands(before, top(board.map, 5, 0), 12, step(board.steps, top(board.map, 0, 0), top(board.map, 5, 0)).bounce);
        assertTrue(board.scout.hasAnother(low, hard));
        misses(board, easy, HARD);
        assertFalse(board.scout.hasAnother(low, hard));
    }

    private static StepArrival jumps(StepBoard board, StepArrival from, StepLand.Node to, double speed) {
        StepMap.Step step = step(board.steps, from.node, to);
        StepArrival out = lands(from, to, 12, speed);
        out.player.posZ = to.z;
        out.player.onGround = !StepBounces.springs(to);
        board.takes(out);
        board.scout.walks(step);
        step.look.lands.add(out);
        step.look.level = 5;
        step.lands(12);
        return out;
    }

    private static void misses(StepBoard board, StepMap.Step step, double cost) {
        board.scout.walks(step);
        step.look.level = 5;
        step.doubts(cost, RESTS);
    }

    private static List<StepMap.Step> plans(StepBoard board) {
        board.scout.takesOver(board.scout);
        board.scout.next();
        return board.scout.plan();
    }

    private static StepLand.Node top(StepLand land, int x, int z) {
        return land.nodes.stream().filter(node -> node.stands() && Math.abs(node.x - x - 0.5) < 0.6 && Math.abs(node.z - z - 0.5) < 0.6).findFirst().get();
    }

    private static StepBoard aroundTheSlime() {
        FastWorld world = new FastWorld(-60, -10, -20, 40, 50, 60);
        for (int x = -36; x <= 0; x += 4) {
            world.set(x, 8, 0, STONE);
        }
        world.set(5, 3, 0, SLIME);
        world.set(5, 5, -3, STONE);
        world.set(3, 6, -5, STONE);
        world.set(1, 7, -3, STONE);
        for (int x = -4; x <= 12; x += 4) {
            world.set(x, 8, 12, STONE);
        }
        for (int z = 4; z <= 8; z += 4) {
            world.set(-4, 8, z, STONE);
            world.set(13, 8, z, STONE);
        }
        world.set(9, 7, 0, STONE);
        return overTheSlime(world, -35.5);
    }

    private static StepBoard overTheSlime(FastWorld world, double from) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, from, 9.0, 0.5);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 8.7, 10.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 8.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }

    @Test
    public void thePreviewShowsTheStrongestFallOntoASlime() {
        StepBoard board = aboveASlime();
        board.takes(falls(board, 40, 1.0));
        board.takes(falls(board, 20, 0.3));
        RouteSight sight = new RouteSight();
        new StepSight(board).accept(sight);
        assertEquals(41 * 3, sight.way.length);
    }

    @Test
    public void aLateLandingThatBouncesFurtherStaysBesideAnEarlyWeakOne() {
        FastWorld world = aboveSlime();
        world.set(3, 1, 3, STONE);
        world.set(6, 2, 4, STONE);
        world.set(9, 3, 3, STONE);
        StepBoard board = aboveASlime(world);
        StepArrival weak = falls(board, 20, 0.6);
        StepArrival late = falls(board, 300, 1.0);
        assertTrue(board.takes(weak));
        assertTrue(board.takes(late));
        assertFalse(board.takes(falls(board, 301, 0.6)));
        assertEquals(Arrays.asList(weak, late), board.there(weak.node));
    }

    private static StepBoard aboveASlime() {
        return aboveASlime(aboveSlime());
    }

    private static FastWorld aboveSlime() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 50, 20);
        world.set(0, 10, 0, STONE);
        world.set(3, 0, 0, SLIME);
        world.set(6, 4, 0, STONE);
        return world;
    }

    private static StepBoard aboveASlime(FastWorld world) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 11.0, 0.5);
        start.onGround = true;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 5.7, 7.3, true, true), Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true)), 5.0);
        return RouteSteps.board(new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new), (keys, yaws) -> false);
    }

    private static StepArrival falls(StepBoard board, int ticks, double speed) {
        FastPlayer player = board.start.player.copy();
        player.posX = 3.5;
        player.posY = 1.0;
        player.motionY = speed;
        return new StepArrival(board.start, at(board.map, 1.0), player, new int[ticks], new float[ticks]);
    }

    private static StepLand.Node at(StepLand land, double height) {
        return land.nodes.stream().filter(node -> node.stands() && node.height == height).findFirst().get();
    }

    private static StepMap.Step step(StepMap map, StepLand.Node from, StepLand.Node to) {
        return map.from(from).stream().filter(step -> step.to == to).findFirst().get();
    }
}
