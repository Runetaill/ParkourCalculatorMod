package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.button.PressLeg;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepDoorsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind SHUT = BlockKind.of("minecraft:iron_trapdoor", 1, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1});

    @Test
    public void aTrapdoorAButtonOpenedIsWaitedForAndNotPressedAgainToStandOnIt() {
        assertTrue(asked("minecraft:wooden_button", true).isEmpty());
    }

    @Test
    public void aTrapdoorALeverOpenedIsShutWithTheLeverToStandOnIt() {
        assertFalse(asked("minecraft:lever", true).isEmpty());
    }

    @Test
    public void aShutTrapdoorIsStoodOnWithoutAPress() {
        assertTrue(asked("minecraft:wooden_button", false).isEmpty());
    }

    @Test
    public void aTrapdoorUnderAnotherShutOneIsStoodOnOnlyWhereTheButtonOfThatOneIsInReach() {
        assertTrue(standsOnTheLowOne(0));
        assertTrue(standsOnTheLowOne(1));
        assertFalse(standsOnTheLowOne(9));
    }

    @Test
    public void aShutTrapdoorLevelWithTheTakeoffAndBesideItCanGiveTheRunUp() {
        assertEquals(1, runUpsFrom(1).size());
        assertTrue(runUpsFrom(6).isEmpty());
    }

    @Test
    public void aLowTunnelIsRunUpToWithTheButtonRightAfterTheFlights() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        for (int x = 3; x <= 10; x++) {
            for (int y = 0; y <= 3; y++) {
                world.set(x, y, -1, STONE);
                world.set(x, y, 1, STONE);
            }
        }
        for (int x = 1; x <= 10; x++) {
            world.set(x, 3, 0, STONE);
        }
        for (int x : new int[]{3, 4, 7, 8}) {
            world.set(x, 0, 0, STONE);
        }
        world.set(1, 0, 0, BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1}));
        world.set(2, 0, 0, BlockKind.of("minecraft:iron_trapdoor", 3, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        world.set(3, 1, 0, BlockKind.of("minecraft:stone_button", 5, 0.6F, new double[0]));
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 3.5, 1.0, 0.5);
        start.onGround = true;
        start.motionY = -0.0784000015258789;
        long until = System.nanoTime() + 20_000_000_000L;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 7.0, 8.0, true, true), Constraint.range(Constraint.Field.Z, 0.0, 1.0, true, true)), 1.0);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> System.nanoTime() > until, Thread::new);
        StepLand land = new StepLand(world, null, start, goal.region(), StepScope.FIRST, doors, StepCrew.ALONE, () -> false);
        StepBoard board = new StepBoard(task, (keys, yaws) -> true, land, null, StepSearch.MOST_LEVELS, 1);
        List<Integer> clicks = new ArrayList<Integer>();
        board.presses = new StepPresses(board, new PressLeg(new HopScenes()), 0.0F, false, route -> clicks.add(route.clicks.length));
        board.presses.runsUpOnPlan(board.arrivals());
        assertTrue(!clicks.isEmpty() || board.arrivals().stream().anyMatch(at -> !at.clicks.isEmpty() && at.player.posX > 6.7));
    }

    private static List<StepDoors.Door> runUpsFrom(int away) {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        world.set(0, 0, 1, STONE);
        world.set(0, 1, 1, STONE);
        world.set(0, 1, 0, BlockKind.of("minecraft:stone_button", 4, 0.6F, new double[0]));
        world.set(0, 0, 0, BlockKind.of("minecraft:iron_trapdoor", 0, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        world.set(away, 0, 0, STONE);
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        assertEquals(1, doors.all.size());
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, away + 0.5, 1.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(-0.3, 4.0, -1.3), new Vec3dCore(1.3, 4.0, 0.3)), StepScope.FIRST, doors, StepCrew.ALONE, () -> false);
        return doors.runUps(land.nodes.stream().filter(node -> node.stands() && node.height == 1.0 && node.x == away + 0.5).findFirst().get(), world);
    }

    private static boolean standsOnTheLowOne(int another) {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        world.set(0, 0, 0, STONE);
        for (int y = 1; y < 4; y++) {
            world.set(0, y, -1, STONE);
        }
        world.set(1, 2, -1, BlockKind.of("minecraft:wooden_button", 1, 0.6F, new double[0]));
        world.set(0, 2, 0, SHUT);
        List<ButtonHint> hints = new ArrayList<>();
        if (another > 0) {
            world.set(another, 3, -1, BlockKind.of("minecraft:wooden_button", 1, 0.6F, new double[0]));
            world.set(another - 1, 3, -1, STONE);
            world.set(0, 3, 0, SHUT);
            hints.add(new ButtonHint(new BlockOverride(1, 30, 0, 3, 0, "minecraft:air", "minecraft:trapdoor").withButton(new int[]{another, 3, -1}), BlockKind.EMPTY));
        }
        StepDoors doors = StepDoors.in(world, hints);
        assertEquals(another > 0 ? 2 : 1, doors.all.size());
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(-0.3, 4.0, -1.3), new Vec3dCore(1.3, 4.0, 0.3)), StepScope.FIRST.wider().wider(), doors, StepCrew.ALONE, () -> false);
        return land.nodes.stream().anyMatch(node -> node.stands() && node.height == 2.1875);
    }

    private static List<List<PressedBlocks>> asked(String press, boolean open) {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        world.set(0, 0, 0, STONE);
        world.set(0, 1, -1, STONE);
        world.set(0, 2, -1, STONE);
        world.set(1, 2, -1, BlockKind.of(press, 1, 0.6F, new double[0]));
        world.set(0, 2, 0, SHUT);
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        assertEquals(1, doors.all.size());
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        StepLand land = new StepLand(world, null, start, new AABB(new Vec3dCore(-0.3, 2.1875, -0.3), new Vec3dCore(1.3, 2.1875, 1.3)), StepScope.FIRST.wider().wider(), doors, StepCrew.ALONE, () -> false);
        StepLand.Node top = land.nodes.stream().filter(node -> node.stands() && node.height == 2.1875).findFirst().get();
        return doors.asks(land.start, top, Collections.singletonList(doors.all.get(0)), open ? doors.moved : world).get(0);
    }
}
