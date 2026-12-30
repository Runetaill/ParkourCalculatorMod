package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.locks.LockSupport;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class WayLinesTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int SHAFT = 6;
    private static final int COLD = 20;

    private static FastWorld shaft() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        world.set(0, 8, 0, STONE);
        for (int x = SHAFT - 1; x <= SHAFT + 1; x++) {
            for (int z = -1; z <= 1; z++) {
                for (int y = 0; y < 6; y++) {
                    if (y == 0 || x != SHAFT || z != 0) {
                        world.set(x, y, z, STONE);
                    }
                }
            }
        }
        return world;
    }

    private static FastWorld stones() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        for (int x = 0; x <= 6; x += 3) {
            world.set(x, 8, 0, STONE);
        }
        return world;
    }

    private static FastPlayer stands(FastWorld world) {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 9.0, 0.5);
        start.onGround = true;
        return start;
    }

    private static StepLand land(FastWorld world) {
        return new StepLand(world, null, stands(world), new AABB(new Vec3dCore(SHAFT + 0.3, 1.0, 0.3), new Vec3dCore(SHAFT + 0.7, 1.0, 0.7)), () -> false);
    }

    private static StepLand.Node at(StepLand land, double height) {
        return land.nodes.stream().filter(node -> node.stands() && node.height == height && Math.abs(node.z - 0.5) < 0.3).findFirst().get();
    }

    private static StepLand.Node beside(StepLand land) {
        return land.nodes.stream().filter(node -> !node.aim && node != at(land, 9.0)).findFirst().get();
    }

    @Test
    public void aDropThatOnlyLandsFarTooLateIsGuessedFromPastTheEdge() {
        FastWorld world = shaft();
        StepLand land = land(world);
        StepGround ground = new StepGround(land, true);
        WayLines lines = new WayLines(world, new HopScenes(), node -> StepTrial.on(ground.goal(node), node), () -> false, new KeptLines());
        WayEdge edge = null;
        for (int i = 0; i < COLD && (edge == null || edge.shape().shown.isEmpty()); i++) {
            edge = new WayEdge(at(land, 9.0), at(land, 1.0), 20, new WayShapes());
            assertFalse(edge.falls());
            edge.takes(50);
            lines.falls(edge, stands(world));
        }
        assertFalse(edge.shape().shown.isEmpty());
        assertFalse(edge.falls());
    }

    @Test
    public void timeSpentWaitingDoesNotUseUpTheTimeOfAGuess() {
        FastWorld world = shaft();
        for (int x = -8; x <= 0; x++) {
            for (int z = -8; z <= 8; z++) {
                world.set(x, 8, z, STONE);
            }
        }
        StepLand land = land(world);
        StepGround ground = new StepGround(land, true);
        StepLand.Node pad = at(land, 1.0);
        WayAsk ask = new WayAsk(world, new HopScenes(), new StepArrival(land.nodes.get(0), stands(world)), pad, StepTrial.on(ground.goal(pad), pad), 100, () -> {
            LockSupport.parkNanos(4_000_000L);
            return false;
        });
        long before = StepClock.nanos();
        boolean ended = ask.works(0.03);
        double worked = (StepClock.nanos() - before) / 1.0e9;
        assertTrue("stopped after " + worked + " s of work", ended || !ask.all.isEmpty() || worked >= 0.03);
    }

    @Test
    public void aLandingThatSlidesOffTheEdgeInTheSameTickCounts() {
        FastWorld world = shaft();
        StepLand land = land(world);
        StepGround ground = new StepGround(land, true);
        StepLand.Node pad = at(land, 1.0);
        FastPlayer before = stands(world);
        new Movement189(world).setPosition(before, SHAFT + 0.5, 1.4, 0.5);
        before.onGround = false;
        FastPlayer after = before.copy();
        new Movement189(world).setPosition(after, SHAFT + 2.5, 1.0, 0.5);
        after.onGround = true;
        assertNull(ground.under(after, world));
        assertSame(pad, ground.touched(before, after, world));
        after.onGround = false;
        assertNull(ground.touched(before, after, world));
    }

    @Test
    public void aJumpLearnedOnOneMapIsKnownOnTheNext() {
        FastWorld world = shaft();
        WayShapes shapes = new WayShapes();
        StepLand first = land(world);
        StepLand second = land(world);
        WayEdge before = new WayEdge(at(second, 9.0), beside(second), 20, shapes);
        WayEdge learned = new WayEdge(at(first, 9.0), beside(first), 20, shapes);
        assertFalse(before.isKnown());
        learned.takes(12);
        assertFalse(before.isKnown());
        for (WayShape shape : shapes.since(0)) {
            before.learns(shape);
        }
        assertEquals(12.0, before.cost(), 0.0);
        assertEquals(12.0, new WayEdge(at(second, 9.0), beside(second), 20, shapes).cost(), 0.0);
    }

    @Test
    public void aJumpThatWasMissedIsGuessedAgainUntilALineIsKnown() {
        FastWorld world = shaft();
        StepLand land = land(world);
        WayEdge edge = new WayEdge(at(land, 9.0), at(land, 1.0), 20, new WayShapes());
        assertEquals(0, edge.guesses());
        assertEquals(1, edge.guesses());
        edge.shows(Collections.singletonList(new StepArrival(new StepArrival(edge.from, stands(world)), edge.to, stands(world), new int[1], new float[1])));
        assertTrue(edge.guesses() > 100);
    }

    @Test
    public void aLineThatRestedIsBuiltAgainAndLandsTheSame() {
        FastWorld world = stones();
        StepLand land = new StepLand(world, null, stands(world), new AABB(new Vec3dCore(6.3, 9.0, 0.3), new Vec3dCore(6.7, 9.0, 0.7)), () -> false);
        StepLand.Node from = land.nodes.stream().filter(node -> !node.aim && node.x < 1.5).findFirst().get();
        StepLand.Node to = land.nodes.stream().filter(node -> !node.aim && node.x > 1.5 && node.x < 4.5).findFirst().get();
        StepGround ground = new StepGround(land, true);
        KeptLines kept = new KeptLines();
        WayLines lines = new WayLines(world, new HopScenes(), node -> StepTrial.on(ground.goal(node), node), () -> false, kept);
        WayAsk ask = new WayAsk(world, new HopScenes(), new StepArrival(from, stands(world)), to, StepTrial.on(ground.goal(to), to), 40, () -> false);
        ask.run(5.0);
        assertFalse(ask.all.isEmpty());
        WayEdge edge = new WayEdge(from, to, 20, new WayShapes());
        edge.shows(ask.all.subList(0, 1));
        StepArrival before = lines.like(new StepArrival(from, stands(world)), edge, 40);
        assertEquals(1, edge.shape().lines.size());
        assertEquals(1, kept.size());
        kept.eases();
        assertEquals(0, kept.size());
        assertNull(edge.shape().lines.get(0).line);
        StepArrival after = lines.like(new StepArrival(from, stands(world)), edge, 40);
        assertEquals(1, kept.size());
        assertArrayEquals(before.keys, after.keys);
        assertArrayEquals(before.yaws, after.yaws, 0.0F);
    }

    @Test
    public void onlyTheLinesUsedLastAreKept() {
        FastWorld world = stones();
        HopGoal goal = HopGoal.stand(2.7, 4.3, -0.3, 1.3, 9.0);
        FastPlayer[][] states = {null};
        new HopSearch(new HopScenes(), true, new FastWorld[]{world}, stands(world), goal, () -> false, (keys, yaws, end) -> {
            states[0] = ModelReplay.states(new FastWorld[]{world}, 0, stands(world), keys, yaws);
            return true;
        }).run(() -> false);
        KeptLines kept = new KeptLines(40L);
        List<HopLine> lines = new ArrayList<HopLine>();
        Set<Integer> rested = new HashSet<Integer>();
        List<KeptLines.Owner> owners = new ArrayList<KeptLines.Owner>();
        for (int i = 0; i < 60; i++) {
            int at = i;
            lines.add(HopLine.of(world, states[0], goal, null, () -> false));
            owners.add(() -> rested.add(at));
            assertNotNull(lines.get(i));
            kept.uses(owners.get(i), lines.get(i));
            kept.uses(owners.get(0), lines.get(0));
        }
        assertTrue(kept.size() <= 40);
        assertEquals(60 - kept.size(), rested.size());
        assertFalse(rested.contains(0));
        assertTrue(rested.contains(1));
        assertFalse(rested.contains(59));
    }
}
