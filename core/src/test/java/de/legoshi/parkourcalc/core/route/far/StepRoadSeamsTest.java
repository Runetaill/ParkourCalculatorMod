package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepRoadSeamsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int LONG = 30;
    private static final double OFF = 0.01;
    private static final float EAST = -90.0F;

    private final FastWorld world = new FastWorld(-5, -5, -5, LONG + 5, 10, 5);
    private RouteEngine.Task task;
    private StepLand.Node node;
    private StepRoad.Start root;
    private StepRoad.Start later;
    private StepRoad.Place middle;
    private StepRoad.Place far;
    private StepRoad.Place before;
    private Set<StepRoad.Place> all;
    private List<StepRoad.Start> starts;

    @Before
    public void aWayOfTwoPartsBehindAJoint() {
        for (int x = 0; x < LONG; x++) {
            world.set(x, 0, 0, STONE);
        }
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, LONG - 1.3, LONG + 0.3, false, false),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, false, false), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0)), 1.0);
        task = new RouteEngine.Task(world, null, stands(1.5), goal, 1, () -> 0, () -> false, Thread::new);
        node = new StepLand(world, null, task.origin(), goal.region(), () -> false).start;
        root = new StepRoad.Start(stands(1.5), node, false);
        middle = walks(root, 1.5, 5);
        later = new StepRoad.Start(middle.at.player.copy(), node, true);
        later.before = middle;
        far = new StepRoad.Place(later, arrival(later.player, 7), 0.0);
        before = new StepRoad.Place(new StepRoad.Start(stands(1.5 + OFF), node, false), new StepArrival(node, stands(1.5 + OFF)), 0.0);
        all = new HashSet<StepRoad.Place>(Arrays.asList(middle, far));
        starts = Arrays.asList(root, later);
    }

    @Test
    public void nothingChangesBeforeTheJointIsTaken() {
        FastPlayer player = root.player;
        StepArrival at = middle.at;
        StepArrival end = far.at;
        StepRoadSeams seams = renewed();
        assertSame(player, root.player);
        assertSame(at, middle.at);
        assertSame(end, far.at);
        assertFalse(later.renewed);
        assertTrue(seams.fits(all, starts));
        seams.applies();
        assertNotSame(player, root.player);
        assertTrue(root.renewed && later.renewed);
        assertEquals(at.player.posX + OFF, middle.at.player.posX, 1.0e-6);
        assertEquals(end.player.posX + OFF, far.at.player.posX, 1.0e-6);
        assertEquals(middle.at.player.posX, later.player.posX, 0.0);
    }

    @Test
    public void aPlaceReachedMeanwhileIsPlayedFromTheNewStart() {
        StepRoadSeams seams = renewed();
        StepRoad.Place fits = walks(root, 1.5, 9);
        StepRoad.Place misses = walks(root, 1.8, 9);
        double old = fits.at.player.posX;
        all.add(fits);
        all.add(misses);
        assertTrue(seams.fits(all, starts));
        seams.applies();
        assertTrue(seams.held.containsAll(Arrays.asList(middle, far, fits)));
        assertFalse(seams.held.contains(misses));
        assertEquals(old + OFF, fits.at.player.posX, 1.0e-6);
    }

    @Test
    public void aStartThatChangedMeanwhileNeedsANewLook() {
        StepRoadSeams seams = renewed();
        later.player = later.player.copy();
        assertFalse(seams.fits(all, starts));
        seams = renewed();
        middle.at = arrival(root.player, 5);
        assertFalse(seams.fits(all, starts));
        seams = renewed();
        assertFalse(seams.fits(all, Arrays.asList(root, later, new StepRoad.Start(stands(3.5), node, false))));
    }

    @Test
    public void aWayThatBreaksAtTheJointIsSolvedAgainFromWhereThePlayerReallyStands() {
        StepRoad.Place breaks = walks(root, 1.8, 9);
        all.add(breaks);
        FastPlayer[] stood = {null};
        StepRoadSeams seams = new StepRoadSeams(task, all, starts, null);
        seams.joins(root, before, null, Collections.<StepPresser.Click>emptyList());
        seams.mender = (from, planned, real, at) -> {
            stood[0] = real;
            return arrival(real, 11);
        };
        seams.renews(root, null);
        assertTrue(seams.fits(all, starts));
        seams.applies();
        assertSame(root.player, stood[0]);
        assertTrue(seams.held.contains(breaks));
        assertEquals(11, breaks.at.keys.length);
    }

    @Test
    public void aWayThatJustMissesTheEdgeFromTheNewStartIsBentBackOntoIt() {
        new Movement189(world).setPosition(before.at.player, 1.5, 1.0, 0.5 + OFF);
        before.at.player.motionZ = OFF;
        StepWorlds worlds = new StepWorlds(task);
        StepRoad.Place edge = null;
        for (float yaw = EAST; edge == null; yaw += 0.01F) {
            int[] keys = new int[LONG / 3];
            float[] yaws = new float[keys.length];
            Arrays.fill(keys, FastMovement.W);
            Arrays.fill(yaws, yaw);
            StepArrival from = new StepArrival(node, root.player);
            FastPlayer end = worlds.plays(from, keys, yaws);
            assertTrue(end.onGround);
            edge = worlds.plays(before.at, keys, yaws).onGround ? null : new StepRoad.Place(root, new StepArrival(from, node, end, keys, yaws), 0.0);
        }
        all.add(edge);
        StepRoadSeams seams = renewed();
        assertEquals(1, seams.bent);
        assertTrue(seams.held.contains(edge));
        assertTrue(seams.fits(all, starts));
        seams.applies();
        assertTrue(edge.at.player.onGround);
        assertEquals(1.0, edge.at.player.posY, 0.0);
    }

    private StepRoadSeams renewed() {
        StepRoadSeams out = new StepRoadSeams(task, all, starts, null);
        out.joins(root, before, null, Collections.<StepPresser.Click>emptyList());
        out.renews(root, null);
        return out;
    }

    private StepRoad.Place walks(StepRoad.Start from, double x, int ticks) {
        return new StepRoad.Place(from, arrival(stands(x), ticks), 0.0);
    }

    private StepArrival arrival(FastPlayer player, int ticks) {
        StepArrival from = new StepArrival(node, player);
        int[] keys = new int[ticks];
        float[] yaws = new float[ticks];
        Arrays.fill(keys, FastMovement.W);
        Arrays.fill(yaws, EAST);
        return new StepArrival(from, node, new StepWorlds(task).plays(from, keys, yaws), keys, yaws);
    }

    private FastPlayer stands(double x) {
        FastPlayer out = new FastPlayer();
        new Movement189(world).setPosition(out, x, 1.0, 0.5);
        out.onGround = true;
        out.motionY = -0.0784000015258789;
        return out;
    }
}
