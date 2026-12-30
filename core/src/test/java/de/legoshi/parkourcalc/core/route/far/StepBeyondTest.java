package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepBeyondTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int BESIDE = 4;
    private static final int MOST = 12;
    private static final int TOO_FAR = 7;
    private static final int CORNER = 7;

    private static AABB goal(int x) {
        return new AABB(new Vec3dCore(x - 0.3, 1.0, -0.3), new Vec3dCore(x + 1.3, 1.0, 1.3));
    }

    private static StepLand land(int x) {
        return land(x, -21);
    }

    private static StepLand land(int x, int walled) {
        FastWorld world = new FastWorld(-20, -10, -20, 40, 50, 20);
        world.set(0, 0, 0, STONE);
        world.set(BESIDE, 0, 0, STONE);
        world.set(0, 0, 4, STONE);
        world.set(x, 0, 0, STONE);
        for (int z = -20; z <= walled; z++) {
            for (int y = -10; y < 6; y++) {
                world.set(6, y, z, STONE);
            }
        }
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        return new StepLand(world, null, start, goal(x), () -> false);
    }

    private static StepLand.Node at(StepLand land, double x, double z) {
        return land.nodes.stream().filter(node -> node.stands() && node != land.start && Math.abs(node.x - x) < 0.4 && Math.abs(node.z - z) < 0.4).findFirst().get();
    }

    private static StepMap.Step step(StepMap steps, StepLand.Node from, StepLand.Node to) {
        return steps.from(from).stream().filter(step -> step.to == to).findFirst().get();
    }

    @Test
    public void aMapWithoutAWayAimsAtEveryPlaceItReaches() {
        StepLand land = land(11);
        assertFalse(land.leads());
        assertTrue(land.isOpen());
        assertEquals(at(land, BESIDE + 0.5, 0.5), land.aims.get(0));
        assertTrue(land.aims.contains(at(land, 0.5, 4.5)));
        StepMap steps = new StepMap(land, goal(11));
        assertTrue(steps.left(at(land, 0.5, 4.5)) > steps.left(at(land, BESIDE + 0.5, 0.5)));
    }

    @Test
    public void aPlaceSeenOftenIsWorthLess() {
        StepLand land = land(11);
        StepLand.Node beside = at(land, BESIDE + 0.5, 0.5);
        double before = beside.off;
        land.sees(beside);
        assertTrue(beside.off > before);
    }

    @Test
    public void aJumpTheMapRefusedIsOfferedOnceNothingElseLeads() {
        StepLand land = land(CORNER, 2);
        StepLand.Node beside = at(land, BESIDE + 0.5, 0.5);
        StepLand.Node far = at(land, CORNER + 0.5, 0.5);
        assertNull(beside.hops.get(far));
        assertTrue(land.guesses(new HashSet<StepLand.Node>(Arrays.asList(land.start, beside)), MOST, node -> 0.0));
        assertTrue(beside.hops.get(far).by.guessed);
        assertNull(land.start.hops.get(far));
        land.joined(() -> false);
        assertTrue(land.leads());
        assertTrue(land.isOpen());
        assertTrue(new StepMap(land, goal(CORNER)).left(land.start) < StepMap.NEVER);
    }

    @Test
    public void aJumpThroughAClosedWallIsNeverOffered() {
        StepLand land = land(8, 20);
        HashSet<StepLand.Node> reached = new HashSet<StepLand.Node>(Arrays.asList(land.start, at(land, BESIDE + 0.5, 0.5)));
        assertFalse(land.guesses(reached, MOST, node -> 0.0));
        assertTrue(land(8).start.hops.size() > 0);
        assertFalse(at(land(8), BESIDE + 0.5, 0.5).hops.isEmpty());
    }

    @Test
    public void aWayThatKeepsFailingGetsOtherJumpsButKeepsItsGoal() {
        StepLand land = land(CORNER, 2);
        HashSet<StepLand.Node> reached = new HashSet<StepLand.Node>(Arrays.asList(land.start, at(land, BESIDE + 0.5, 0.5)));
        land.doubts();
        assertFalse(land.isOpen());
        assertTrue(land.isDoubted());
        assertFalse(land.guesses(reached, MOST, node -> StepMap.NEVER));
        assertTrue(land.guesses(reached, MOST, node -> 0.0));
        land.joined(() -> false);
        assertFalse(land.isOpen());
        assertTrue(land.aims.stream().allMatch(node -> node.aim));
    }

    @Test
    public void aMapMadeAnewReachesNoFurtherThanBefore() {
        FastWorld world = new FastWorld(-20, -10, -20, 40, 50, 20);
        world.set(0, 0, 0, STONE);
        int[][] corners = {{-3, 0}, {-6, 0}, {-6, 3}, {-3, 3}};
        for (int y = 0; y < 14; y++) {
            world.set(corners[y % 4][0], y, corners[y % 4][1], STONE);
        }
        world.set(BESIDE, 0, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, goal(BESIDE), () -> false);
        assertTrue(land.leads());
        long places = placesWithJumps(land);
        assertTrue(places < land.nodes.size());
        land.joined(() -> false);
        assertEquals(places, placesWithJumps(land));
    }

    private static long placesWithJumps(StepLand land) {
        return land.nodes.stream().filter(node -> !node.hops.isEmpty()).count();
    }

    @Test
    public void failedJumpsStayFailedWhenAJumpIsAdded() {
        StepLand land = land(11);
        StepLand.Node beside = at(land, BESIDE + 0.5, 0.5);
        StepMap before = new StepMap(land, goal(11));
        StepMap.Step failed = step(before, land.start, beside);
        failed.misses(0, 0, 0.0);
        land.joins(beside, at(land, 11.5, 0.5), 20);
        land.joined(() -> false);
        StepMap after = new StepMap(land, goal(11), before);
        assertEquals(1, step(after, land.start, beside).failures());
        failed.misses(0, 0, 0.0);
        assertEquals(2, step(after, land.start, beside).failures());
        failed.lands(15.0);
        assertTrue(step(after, land.start, beside).landed());
    }

    @Test
    public void failedJumpsStayFailedOnTheNextLargerMap() {
        StepLand land = land(11);
        StepMap before = new StepMap(land, goal(11));
        StepMap.Step failed = step(before, land.start, at(land, BESIDE + 0.5, 0.5));
        failed.misses(0, 0, 0.0);
        failed.misses(0, 0, 0.0);
        StepLand next = land(11);
        StepMap after = new StepMap(next, goal(11));
        StepMap.Step same = step(after, next.start, at(next, BESIDE + 0.5, 0.5));
        assertEquals(0, same.failures());
        after.takesOver(before);
        assertEquals(2, same.failures());
        assertEquals(failed.cost(), same.cost(), 0.0);
        failed.misses(0, 0, 0.0);
        assertEquals(3, same.failures());
    }

    @Test
    public void aLandedJumpIsNotMadeDearerByTheMapBefore() {
        StepLand land = land(11);
        StepMap before = new StepMap(land, goal(11));
        step(before, land.start, at(land, BESIDE + 0.5, 0.5)).misses(0, 0, 0.0);
        StepLand next = land(11);
        StepMap after = new StepMap(next, goal(11));
        StepMap.Step landed = step(after, next.start, at(next, BESIDE + 0.5, 0.5));
        landed.lands(15.0);
        after.takesOver(before);
        assertTrue(landed.landed());
        assertEquals(15.0, landed.cost(), 0.0);
    }

    @Test
    public void aJumpFarOutOfReachIsNotOffered() {
        StepLand land = land(14);
        assertFalse(land.guesses(new HashSet<StepLand.Node>(Collections.singletonList(at(land, BESIDE + 0.5, 0.5))), MOST, node -> 0.0));
    }

    @Test
    public void aLargerMapWithoutAWayIsTakenWhenItReachesMorePlaces() {
        FastWorld world = new FastWorld(-20, -10, -100, 100, 50, 20);
        for (int z = 0; z >= -80; z -= BESIDE) {
            world.set(0, 0, z, STONE);
        }
        world.set(60, 0, 0, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        StepScope widest = StepScope.FIRST;
        while (widest.wider() != null) {
            widest = widest.wider();
        }
        StepLand small = new StepLand(world, null, start, goal(60), StepScope.FIRST, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        StepLand large = new StepLand(world, null, start, goal(60), widest, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        assertFalse(small.leads());
        assertFalse(large.leads());
        assertTrue(large.leadsFurtherThan(small));
        assertFalse(small.leadsFurtherThan(large));
        assertFalse(large.leadsFurtherThan(large));
    }

    @Test
    public void aPlaceOfferedOftenMakesRoomForAnother() {
        FastWorld world = new FastWorld(-20, -10, -20, 60, 50, 20);
        for (int z = 0; z < 6; z += 2) {
            world.set(0, 0, z, STONE);
        }
        world.set(TOO_FAR, -1, 1, STONE);
        world.set(-TOO_FAR, -1, 1, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, goal(30), () -> false);
        HashSet<StepLand.Node> reached = new HashSet<StepLand.Node>(Arrays.asList(land.start, at(land, 0.5, 2.5), at(land, 0.5, 4.5)));
        assertTrue(land.guesses(reached, 1, node -> 0.0));
        assertFalse(at(land, TOO_FAR + 0.5, 1.5).back.isEmpty());
        assertTrue(at(land, 0.5 - TOO_FAR, 1.5).back.isEmpty());
        assertTrue(land.guesses(reached, 1, node -> 0.0));
        assertTrue(land.guesses(reached, 1, node -> 0.0));
        assertFalse(at(land, 0.5 - TOO_FAR, 1.5).back.isEmpty());
    }
}
