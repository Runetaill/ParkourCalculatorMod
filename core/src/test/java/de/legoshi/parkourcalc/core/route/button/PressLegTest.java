package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.far.RouteSteps;
import de.legoshi.parkourcalc.core.route.far.StepPresser;
import de.legoshi.parkourcalc.core.route.far.StepWorlds;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class PressLegTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int END = 36;
    private static final int DEEP = -5;

    private final FastWorld world = new FastWorld(-10, -12, -10, END + 10, 12, 10);

    private void halls(boolean hatch) {
        for (int x = -3; x <= END + 1; x++) {
            for (int y = DEEP; y <= 5; y++) {
                for (int z = -2; z <= 2; z++) {
                    if (x == -3 || x == END + 1 || Math.abs(z) == 2 || y == DEEP || y == 0 || y == 5) {
                        world.set(x, y, z, STONE);
                    }
                }
            }
        }
        if (hatch) {
            world.set(END, 0, 0, BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
            world.set(END, 1, 1, STONE);
            world.set(END, 1, 0, BlockKind.of("minecraft:lever", 4, 0.6F, new double[0]));
        }
    }

    private void door(int x) {
        for (int y = 1; y < 5; y++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, y, z, STONE);
            }
        }
        double[] panel = {0, 0, 0, 0.1875, 1, 1};
        world.set(x, 1, 0, BlockKind.of("minecraft:wooden_door", 0, 0.6F, panel));
        world.set(x, 2, 0, BlockKind.of("minecraft:wooden_door", 8, 0.6F, panel));
    }

    private static ConstraintGoal goal(double x, double height) {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x, x + 1.0, true, true), Constraint.range(Constraint.Field.Z, 0.0, 1.0, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, height)), height);
    }

    private ConstraintGoal goal = goal(5.0, DEEP + 1.0);

    private boolean searches(List<RoutePresser.Pressed> seen) {
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), goal, 2, () -> 0, () -> !seen.isEmpty() || System.nanoTime() > until, Thread::new);
        RouteSteps.Doors doors = RouteSteps.doors(task, new PressLeg(new HopScenes()), Collections.<ButtonHint>emptyList(), 0.0F, false, null, seen::add);
        if (doors != null) {
            doors.run();
        }
        return doors != null;
    }

    private FastPlayer start() {
        FastPlayer p = new FastPlayer();
        new Movement189(world).setPosition(p, 0.5, 1.0, 0.5);
        p.motionY = -0.0784000015258789;
        p.onGround = true;
        p.yaw = -90.0F;
        return p;
    }

    @Test
    public void aLowTunnelIsRunUpToFromATrapdoorThatAButtonOpens() {
        for (int x = 3; x <= 10; x++) {
            for (int y = 0; y <= 3; y++) {
                world.set(x, y, -1, STONE);
                world.set(x, y, 1, STONE);
            }
        }
        for (int x = 1; x <= 10; x++) {
            world.set(x, 3, 0, STONE);
        }
        for (int x : new int[]{3, 4, 7, 8, 9, 12, 13, 16, 17, 20, 21, 24, 25}) {
            world.set(x, 0, 0, STONE);
        }
        world.set(2, 0, 0, BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        world.set(2, 0, -1, STONE);
        world.set(2, 1, -1, BlockKind.of("minecraft:stone_button", 5, 0.6F, new double[0]));
        goal = goal(25.0, 1.0);
        FastPlayer from = start();
        new Movement189(world).setPosition(from, 3.5, 1.0, 0.5);
        long until = System.nanoTime() + 40_000_000_000L;
        List<RoutePresser.Pressed> seen = new ArrayList<RoutePresser.Pressed>();
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 2, () -> 0, () -> !seen.isEmpty() || System.nanoTime() > until, Thread::new);
        RouteSteps.doors(task, new PressLeg(new HopScenes()), Collections.<ButtonHint>emptyList(), 0.0F, false, null, seen::add).run();
        assertFalse(seen.isEmpty());
    }

    @Test
    public void aFlightWithTheJumpKeyHeldLandsReadyForTheNextJump() {
        halls(false);
        for (int x = 2; x < 8; x++) {
            world.set(x, 1, 0, STONE);
        }
        int[] keys = new int[20];
        float[] yaws = new float[20];
        Arrays.fill(keys, FastMovement.W | FastMovement.SPRINT | FastMovement.JUMP);
        Arrays.fill(yaws, -90.0F);
        FastWorld[] worlds = {world};
        FastPlayer[] held = ModelReplay.states(worlds, 0, start(), keys, yaws);
        int lands = 2;
        while (!held[lands].onGround) {
            lands++;
        }
        FastPlayer out = new PressWay(start(), worlds).walk(Arrays.copyOf(keys, lands), Arrays.copyOf(yaws, lands)).player;
        assertEquals(2, held[lands].jumpTicks);
        assertEquals(0, out.jumpTicks);
        assertTrue(out.onGround);
        assertEquals(held[lands].posX, out.posX, 0.0);
        assertEquals(held[lands].motionX, out.motionX, 0.0);
    }

    @Test
    public void aLongWayGoesThroughAShutHatchWithItsClick() {
        halls(true);
        landsWithOneClick();
    }

    @Test
    public void aShutDoorOnALevelFloorIsClickedOpen() {
        halls(false);
        door(END / 2);
        goal = goal(END - 2, 1.0);
        landsWithOneClick();
    }

    @Test
    public void anOpenHatchAboveALadderIsClosedAroundThePlayerToStandOnIt() {
        halls(false);
        for (int y = 1; y < 5; y++) {
            world.set(END, y, 1, STONE);
            world.set(END, y, 0, BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1}));
        }
        world.set(END, 5, 0, BlockKind.of("minecraft:trapdoor", 4, 0.6F, new double[]{0, 0, 0.8125, 1, 1, 1}));
        goal = goal(END - 6, 6.0);
        landsWithOneClick();
    }

    @Test
    public void theWayEndsWithItsFirstLandingOnAGoalThatAPistonMakes() {
        halls(false);
        for (int y = 2; y < 5; y++) {
            world.set(END, y, 0, STONE);
        }
        world.set(END, 1, 0, BlockKind.of("minecraft:piston", 4, 0.6F, new double[]{0, 0, 0, 1, 1, 1}));
        world.set(END, 1, 1, BlockKind.of("minecraft:stone_button", 4, 0.6F, new double[0]));
        goal = goal(END - 1, 2.0);
        FastPlayer[] played = landsWithOneClick();
        assertFalse(GoalReach.of(goal).reached(played[played.length - 2]));
    }

    @Test
    public void anOpenHatchInTheWayIsClosedAroundThePlayerToGetThrough() {
        halls(false);
        for (int y = 1; y < 5; y++) {
            for (int z = -1; z <= 1; z++) {
                world.set(4, y, z, z == 0 && y < 3 ? BlockKind.EMPTY : STONE);
            }
        }
        world.set(4, 2, 0, BlockKind.of("minecraft:trapdoor", 6, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1}));
        int[] at = {4, 2, 0};
        FastWorld[] plain = new FastWorld[60];
        Arrays.fill(plain, world);
        long until = System.nanoTime() + 5_000_000_000L;
        StepPresser.Leg leg = new PressLeg(new HopScenes()).press(start(), plain, Collections.singletonList(PressedBlocks.findByHand(world, at, at)), HopGoal.stand(6.0, 7.0, 0.0, 1.0, 1.0), 60, null, 4, () -> System.nanoTime() > until);
        assertNotNull(leg);
        assertEquals(1, leg.clicks.size());
        assertTrue(leg.player.posX > 5.7);
    }

    @Test
    public void aWayAroundAnOpenHatchIsPlannedWithTheHatchThereUntilItsClick() {
        for (int x = 0; x < 4; x++) {
            for (int y = 0; y < 4; y++) {
                world.set(x, y, 2, STONE);
            }
        }
        world.set(3, 0, 1, BlockKind.of("minecraft:stained_glass_pane", 14, 0.6F, new double[]{0.4375, 0, 0.5, 0.5625, 1, 1}));
        world.set(3, 0, 3, BlockKind.of("minecraft:ladder", 3, 0.6F, new double[]{0, 0, 0, 1, 1, 0.125}));
        world.set(4, 2, 2, BlockKind.of("minecraft:trapdoor", 15, 0.6F, new double[]{0, 0, 0, 0.1875, 1, 1}));
        FastPlayer from = start();
        new Movement189(world).setPosition(from, 3.845, 1.0, 3.423);
        int[] at = {4, 2, 2};
        FastWorld[] plain = new FastWorld[90];
        Arrays.fill(plain, world);
        long until = System.nanoTime() + 5_000_000_000L;
        StepPresser.Leg leg = new PressLeg(new HopScenes()).press(from, plain, Collections.singletonList(PressedBlocks.findByHand(world, at, at)), HopGoal.stand(3.4375, 3.5625, 1.5, 2.0, 1.0), 90, null, 4, () -> System.nanoTime() > until);
        assertNotNull(leg);
        assertEquals(1, leg.clicks.size());
        assertTrue(leg.clicks.get(0).tick > 0);
    }

    private FastPlayer[] landsWithOneClick() {
        List<RoutePresser.Pressed> seen = Collections.synchronizedList(new ArrayList<RoutePresser.Pressed>());
        assertTrue(searches(seen));
        assertFalse(seen.isEmpty());
        RoutePresser.Pressed route = seen.get(0);
        assertEquals(1, route.clicks.length);
        FastWorld[] plain = new FastWorld[route.keys.length];
        Arrays.fill(plain, world);
        FastPlayer from = start();
        FastPlayer[] played = ModelReplay.states(route.worlds.on(plain, 0), 0, from, route.keys, route.yaws);
        assertTrue(GoalReach.of(goal).reached(played[route.keys.length]));
        assertFalse(GoalReach.of(goal).reached(ModelReplay.states(plain, 0, from, route.keys, route.yaws)[route.keys.length]));
        return played;
    }

    @Test
    public void aLadderBehindAShutDoorIsReachedWhereThePlayerCanHoldOn() {
        halls(false);
        door(3);
        for (int x = 5; x < 12; x++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, 0, z, BlockKind.EMPTY);
            }
        }
        world.set(7, 1, 0, STONE);
        world.set(7, 1, 1, BlockKind.of("minecraft:ladder", 3, 0.6F, new double[]{0, 0, 0, 1, 1, 0.125}));
        FastWorld[] worlds = {world};
        List<List<PressedBlocks>> doors = Collections.singletonList(PressedBlocks.findByHand(world, new int[]{3, 1, 0}, new int[]{3, 1, 0}));
        StepPresser.Leg leg = new PressLeg(new HopScenes()).press(start(), worlds, doors, HopGoal.ladder(7, 1, 1), 60, null, 60, () -> false);
        assertNotNull(leg);
        assertTrue(StepWorlds.holds(leg.worlds, leg.player));
    }

    @Test
    public void withoutAnyDoorThePlainSearchKeepsTheJob() {
        halls(false);
        assertFalse(searches(new ArrayList<RoutePresser.Pressed>()));
    }
}
