package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PistonMove;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class PressSearchTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private static final int IDLE = 10;

    private final FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);

    private FastPlayer start() {
        FastPlayer p = new FastPlayer();
        new Movement189(world).setPosition(p, 0.5, 1.0, 0.5);
        p.motionY = -0.0784000015258789;
        p.onGround = true;
        p.yaw = -90.0F;
        return p;
    }

    private static BlockKind lever(boolean on) {
        return BlockKind.of("minecraft:lever", on ? 10 : 2, 0.6F, new double[0]);
    }

    private ConstraintGoal tower() {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 2; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int y = 0; y <= 6; y++) {
            for (int z = 0; z <= 2; z++) {
                world.set(5, y, z, STONE);
            }
        }
        world.set(4, 1, 0, BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        world.set(4, 2, 0, lever(false));
        world.set(4, 3, 2, BlockKind.of("minecraft:iron_trapdoor", 6, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1}));
        world.set(4, 4, 2, lever(true));
        List<Constraint> goal = new ArrayList<Constraint>();
        goal.add(Constraint.range(Constraint.Field.X, 4.5125, 4.7, true, true));
        goal.add(Constraint.range(Constraint.Field.Z, 1.7, 3.3, true, true));
        goal.add(Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 4.0));
        return new ConstraintGoal(goal, 4.0);
    }

    @Test
    public void threeFlicksOfTwoLeversClimbTwoTrapdoors() {
        climbsTwoTrapdoors(new PressSearch());
    }

    @Test
    public void pausedSearchesThatAreForgottenStartAgain() {
        climbsTwoTrapdoors(new PressSearch(0L));
    }

    @Test
    public void aWayFoundWhenTheSearchTimeIsUpIsStillSmoothed() {
        ConstraintGoal goal = tower();
        FastPlayer from = start();
        List<RoutePresser.Pressed> seen = new ArrayList<RoutePresser.Pressed>();
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 1, () -> 0, () -> !seen.isEmpty() || System.nanoTime() > until, Thread::new);
        PressSearch search = new PressSearch();
        assertTrue(search.search(task, 0.0F, false, null, seen::add));
        RoutePresser.Pressed found = seen.get(seen.size() - 1);
        search.calm(new RouteEngine.Task(world, null, from, goal, 1, () -> 0, () -> false, Thread::new));
        RoutePresser.Pressed calm = seen.get(seen.size() - 1);
        assertTrue(turning(calm.yaws) < turning(found.yaws));
        assertArrayEquals(found.clicks, calm.clicks);
        FastWorld[] plain = new FastWorld[calm.keys.length];
        Arrays.fill(plain, world);
        assertTrue(GoalReach.of(goal).reached(ModelReplay.states(calm.worlds.on(plain, 0), 0, from, calm.keys, calm.yaws)[calm.keys.length]));
    }

    private static double turning(float[] yaws) {
        double sum = 0.0;
        for (int i = 1; i < yaws.length; i++) {
            sum += Math.abs(Math.IEEEremainder(yaws[i] - yaws[i - 1], 360.0));
        }
        return sum;
    }

    @Test
    public void aWayLongerThanTheOldRowsIsNotHandedOut() {
        List<RoutePresser.Pressed> seen = Collections.synchronizedList(new ArrayList<RoutePresser.Pressed>());
        long until = System.nanoTime() + 6_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), tower(), 3, () -> 20, () -> System.nanoTime() > until, Thread::new);
        assertTrue(new PressSearch(2, Collections.<ButtonHint>emptyList()).search(task, 0.0F, false, null, seen::add));
        assertTrue(seen.isEmpty());
    }

    private void climbsTwoTrapdoors(PressSearch search) {
        ConstraintGoal goal = tower();
        FastPlayer from = start();
        List<RoutePresser.Pressed> seen = new ArrayList<RoutePresser.Pressed>();
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 1, () -> 0, () -> !seen.isEmpty() || System.nanoTime() > until, Thread::new);
        assertTrue(search.search(task, 0.0F, false, null, seen::add));
        RoutePresser.Pressed route = seen.get(0);
        assertEquals(3, route.clicks.length);
        assertTrue(route.keys.length <= 60);
        FastWorld[] plain = new FastWorld[route.keys.length];
        Arrays.fill(plain, world);
        FastWorld[] timeline = route.worlds.on(plain, 0);
        FastPlayer[] played = ModelReplay.states(timeline, 0, from, route.keys, route.yaws);
        assertTrue(GoalReach.of(goal).reached(played[route.keys.length]));
        assertTrue(ButtonRay.hits(world, played[route.clicks[0]], route.yaws[route.clicks[0]], route.pitches[route.clicks[0]], new int[]{4, 2, 0}));
        assertEquals(6, timeline[route.clicks[0]].at(4, 3, 2).meta);
        assertEquals(6, timeline[route.clicks[1]].at(4, 3, 2).meta);
        assertEquals(2, timeline[route.clicks[1] + 1].at(4, 3, 2).meta);
        assertEquals(2, timeline[route.clicks[2]].at(4, 3, 2).meta);
        assertEquals(6, timeline[route.clicks[2] + 1].at(4, 3, 2).meta);
    }

    private void hang(int x, int y, int z) {
        world.set(x, y, z, BlockKind.of("minecraft:trapdoor", 6, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1}));
    }

    private static PressWay flick(PressWay from, int... at) {
        PressedBlocks press = PressedBlocks.findByHand(from.worlds[0], at, at).get(0);
        PressLook.Start look = PressLook.atOnce(from.worlds, press, from.player).get(0);
        return from.press(press, look.click, look.keys, look.yaws);
    }

    @Test
    public void aTrapdoorThatShutsInTheTickOfTheClickIsInTheWay() {
        hang(3, 1, 0);
        FastWorld shut = world.copy();
        for (int y = 1; y <= 3; y++) {
            shut.set(2, y, 0, STONE);
        }
        PressedBlocks press = PressedBlocks.findByHand(world, new int[]{3, 1, 0}, new int[]{3, 1, 0}).get(0);
        FastWorld[] worlds = new FastWorld[12];
        Arrays.fill(worlds, 0, 6, world);
        Arrays.fill(worlds, 6, 12, shut);
        FastPlayer[] still = new FastPlayer[12];
        Arrays.fill(still, start());
        float[] yaws = new float[12];
        Arrays.fill(yaws, -90.0F);
        assertFalse(Double.isNaN(PressLook.pitch(worlds, press, still, yaws, 5)));
        assertTrue(Double.isNaN(PressLook.pitch(worlds, press, still, yaws, 6)));
        Arrays.fill(worlds, 0, 6, shut);
        Arrays.fill(worlds, 6, 12, world);
        assertTrue(Double.isNaN(PressLook.pitch(worlds, press, still, yaws, 6)));
        assertFalse(Double.isNaN(PressLook.pitch(worlds, press, still, yaws, 7)));
    }

    @Test
    public void onlyTheFlickThatHoldsThePlayerStays() {
        for (int y = 0; y <= 4; y++) {
            for (int z = -2; z <= 2; z++) {
                world.set(3, y, z, STONE);
            }
        }
        world.set(0, 0, 0, STONE);
        hang(2, 0, 0);
        hang(2, 1, 2);
        hang(2, 1, -2);
        FastWorld[] plain = new FastWorld[40];
        Arrays.fill(plain, world);
        PressWay start = new PressWay(start(), plain);
        PressWay way = flick(flick(flick(start, 2, 1, 2), 2, 0, 0), 2, 1, 2);
        int[] keys = new int[12];
        float[] yaws = new float[12];
        Arrays.fill(keys, FastMovement.W);
        Arrays.fill(yaws, -90.0F);
        way = way.walk(keys, yaws);
        assertEquals(0.1875, way.player.posY, 1.0e-6);
        PressWay needed = way.needed(start, one -> Math.abs(one.player.posY - 0.1875) < 1.0e-6 && one.player.onGround);
        assertEquals(1, needed.presses());
        assertArrayEquals(new int[]{2, 0, 0}, needed.done.get(0).blocks.button);
        assertArrayEquals(way.keys, needed.keys);
        assertEquals(0, way.needed(start, one -> true).presses());
    }

    @Test
    public void aFlickedLeverCanBeFlickedBack() {
        tower();
        PressedBlocks press = PressedBlocks.findSwitches(world, new int[]{4, 2, 0}, new int[]{4, 2, 0}).get(0);
        FastWorld[] after = press.flicked(press.timeline(new FastWorld[]{world, world}, 0));
        PressedBlocks back = PressedBlocks.findSwitches(after[1], new int[]{4, 2, 0}, new int[]{4, 2, 0}).get(0);
        assertTrue(press.opens());
        assertFalse(back.opens());
        assertEquals(world.at(4, 1, 0).meta, back.opened(after[1]).at(4, 1, 0).meta);
    }

    @Test
    public void aButtonOpensItsTrapdoorOneTickAfterTheClickAndAHandAtOnce() {
        world.set(5, 0, 0, STONE);
        world.set(5, 1, 0, STONE);
        world.set(4, 0, 0, BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        world.set(4, 1, 0, BlockKind.of("minecraft:wooden_button", 2, 0.6F, new double[0]));
        hang(2, 1, 2);
        FastWorld[] plain = new FastWorld[40];
        Arrays.fill(plain, world);
        int[] low = {-5, 0, -5};
        int[] high = {8, 4, 8};
        FastWorld[] button = PressedBlocks.findSwitches(world, low, high).get(0).timeline(plain, 5);
        assertSame(world, button[5]);
        assertEquals(6, button[6].at(4, 0, 0).meta);
        assertEquals(6, button[34].at(4, 0, 0).meta);
        assertSame(world, button[35]);
        FastWorld[] hand = PressedBlocks.findByHand(world, low, high).get(0).timeline(plain, 5);
        assertSame(world, hand[4]);
        assertEquals(2, hand[5].at(2, 1, 2).meta);
    }

    @Test
    public void aBlockInFrontHidesTheButton() {
        world.set(4, 1, 0, STONE);
        world.set(4, 1, -1, BlockKind.of("minecraft:stone_button", 4, 0.6F, new double[0]));
        FastPlayer p = start();
        new Movement189(world).setPosition(p, 3.5, 1.0, -1.5);
        int[] button = {4, 1, -1};
        float yaw = (float) Math.toDegrees(Math.atan2(-(4.5 - 3.5), -0.06 + 1.5));
        assertFalse(Double.isNaN(ButtonRay.pitch(world, p, button, yaw, yaw)));
        assertTrue(Double.isNaN(ButtonRay.pitch(world, p, button, yaw + 90.0F, yaw)));
        for (int y = 1; y <= 2; y++) {
            world.set(4, y, -2, STONE);
            world.set(3, y, -1, STONE);
        }
        world.set(4, 2, -1, STONE);
        assertTrue(Double.isNaN(ButtonRay.pitch(world, p, button, yaw, yaw)));
    }

    @Test
    public void aButtonFoldsAHangingTrapdoorUpOnlyWhenItComesBack() {
        world.set(5, 0, 0, STONE);
        world.set(5, 1, 0, STONE);
        world.set(4, 0, 0, BlockKind.of("minecraft:iron_trapdoor", 14, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1}));
        world.set(4, 1, 0, BlockKind.of("minecraft:stone_button", 2, 0.6F, new double[0]));
        List<PressedBlocks> found = PressedBlocks.findReleases(world, new int[]{-5, 0, -5}, new int[]{8, 4, 8});
        assertEquals(1, found.size());
        assertTrue(PressedBlocks.findByHand(world, new int[]{-5, 0, -5}, new int[]{8, 4, 8}).isEmpty());
        FastWorld[] plain = new FastWorld[40];
        Arrays.fill(plain, world);
        FastWorld[] timeline = found.get(0).timeline(plain, 5);
        assertSame(world, timeline[24]);
        assertArrayEquals(new double[]{0, 0.8125, 0, 1, 1, 1}, timeline[25].at(4, 0, 0).boxes, 0.0);
        assertArrayEquals(new double[]{0, 0.8125, 0, 1, 1, 1}, timeline[39].at(4, 0, 0).boxes, 0.0);
    }

    @Test
    public void aPistonBecomesTheStepOntoAWall() {
        for (int x = -3; x <= 4; x++) {
            for (int z = -3; z <= 5; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int y = 0; y <= 2; y++) {
            for (int z = -3; z <= 5; z++) {
                world.set(5, y, z, STONE);
            }
        }
        world.set(5, 1, 1, BlockKind.of("minecraft:piston", 4, 0.6F, new double[]{0, 0, 0, 1, 1, 1}));
        world.set(4, 2, 1, BlockKind.of("minecraft:stone_button", 2, 0.6F, new double[0]));
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.71, 6.29, true, true), Constraint.range(Constraint.Field.Z, -3.29, 6.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 3.0)), 3.0);
        FastPlayer from = start();
        List<RoutePresser.Pressed> seen = new ArrayList<RoutePresser.Pressed>();
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 1, () -> 0, () -> !seen.isEmpty() || System.nanoTime() > until, Thread::new);
        assertTrue(new PressSearch().search(task, 0.0F, false, null, seen::add));
        RoutePresser.Pressed route = seen.get(0);
        assertEquals(1, route.clicks.length);
        FastWorld[] plain = new FastWorld[route.keys.length];
        Arrays.fill(plain, world);
        FastWorld[] timeline = route.worlds.on(plain, 0);
        FastPlayer[] played = ModelReplay.states(timeline, 0, from, route.keys, route.yaws);
        assertTrue(GoalReach.of(goal).reached(played[played.length - 1]));
        for (int t = 0; t + 1 < played.length; t++) {
            assertFalse(PistonMove.touches(timeline[Math.min(t, timeline.length - 1)], played[t], played[t + 1]));
        }
    }

    @Test
    public void twoSlimeCannonsThrowThePlayerOntoATower() {
        for (int x = -4; x <= 9; x++) {
            for (int z = -4; z <= 4; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        cannon(4, 0, 0, 5);
        cannon(8, 4, 0, 7);
        for (int z = -1; z <= 1; z++) {
            world.set(4, 9, z, STONE);
        }
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 3.71, 5.29, true, true), Constraint.range(Constraint.Field.Z, -1.29, 2.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 10.0)), 10.0);
        FastPlayer from = start();
        List<RoutePresser.Pressed> seen = new ArrayList<RoutePresser.Pressed>();
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 2, () -> 0, () -> !seen.isEmpty() || System.nanoTime() > until, Thread::new);
        assertTrue(new PressSearch().search(task, 0.0F, false, null, seen::add));
        RoutePresser.Pressed route = seen.get(0);
        assertEquals(2, route.clicks.length);
        FastWorld[] plain = new FastWorld[route.keys.length];
        Arrays.fill(plain, world);
        FastPlayer[] played = ModelReplay.states(route.worlds.on(plain, 0), 0, from, route.keys, route.yaws);
        assertTrue(GoalReach.of(goal).reached(played[played.length - 1]));
        assertEquals(2L, Arrays.stream(played).filter(p -> p.motionY == 1.0).count());
    }

    @Test
    public void aSlimeCannonThatPushesSidewaysThrowsThePlayerOverAWideGap() throws InterruptedException {
        for (int x = -3; x <= 2; x++) {
            for (int z = -2; z <= 2; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        world.set(1, 0, -1, BlockKind.EMPTY);
        world.set(1, 3, -1, STONE);
        world.set(0, 1, -1, BlockKind.of("minecraft:sticky_piston", 5, 0.6F, new double[]{0, 0, 0, 1, 1, 1}));
        world.set(1, 1, -1, BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1}));
        world.set(0, 1, -2, STONE);
        world.set(1, 1, -2, BlockKind.of("minecraft:stone_button", 1, 0.6F, new double[0]));
        for (int z = -2; z <= 0; z++) {
            world.set(9, 0, z, STONE);
        }
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 8.71, 10.29, true, true), Constraint.range(Constraint.Field.Z, -2.29, 1.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0)), 1.0);
        FastPlayer from = start();
        FastWorld[] plain = new FastWorld[100];
        Arrays.fill(plain, world);
        List<PressWay> seen = new ArrayList<PressWay>();
        long until = System.nanoTime() + 20_000_000_000L;
        PressCannons cannons = new PressCannons(new PressWay(from, plain), goal, PressedBlocks.findSwitches(world, new int[]{-3, 0, -3}, new int[]{3, 3, 3}), HopScenes.withClicks(), () -> plain.length - 1, seen::add);
        cannons.run(() -> !seen.isEmpty() || System.nanoTime() > until);
        PressWay way = seen.get(0);
        assertEquals(1, way.presses());
        FastPlayer[] played = ModelReplay.states(way.over(plain, 0), 0, from, way.keys, way.yaws);
        assertTrue(GoalReach.of(goal).reached(played[played.length - 1]));
        assertTrue(Arrays.stream(played).anyMatch(p -> p.motionX == 1.0));
    }

    private void cannon(int x, int y, int z, int beside) {
        world.set(x, y, z, BlockKind.of("minecraft:sticky_piston", 1, 0.6F, new double[]{0, 0, 0, 1, 1, 1}));
        world.set(x, y + 1, z, BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1}));
        world.set(beside, y, z, STONE);
        world.set(beside, y + 1, z, BlockKind.of("minecraft:stone_button", 5, 0.6F, new double[0]));
    }

    @Test
    public void aHintSaysWhichButtonMovesTheStep() {
        for (int x = -3; x <= 4; x++) {
            for (int z = -5; z <= 5; z++) world.set(x, 0, z, STONE);
        }
        for (int y = 0; y <= 2; y++) {
            for (int z = -5; z <= 5; z++) world.set(5, y, z, STONE);
        }
        world.set(4, 1, -2, BlockKind.of("minecraft:stone_button", 2, 0.6F, new double[0]));
        BlockOverride row = new BlockOverride(1, 20, 4, 1, 3, "minecraft:stone", BlockOverride.AIR).withButton(new int[]{4, 1, -2}).startingAt(BlockOverride.WAITS);
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.71, 6.29, true, true), Constraint.range(Constraint.Field.Z, -5.29, 6.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 3.0)), 3.0);
        FastPlayer from = start();
        List<RoutePresser.Pressed> seen = new ArrayList<RoutePresser.Pressed>();
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 1, () -> 0, () -> !seen.isEmpty() || System.nanoTime() > until, Thread::new);
        assertTrue(new PressSearch(0, Collections.singletonList(new ButtonHint(row, STONE))).search(task, 0.0F, false, null, seen::add));
        RoutePresser.Pressed route = seen.get(0);
        assertEquals(1, route.clicks.length);
        FastWorld[] plain = new FastWorld[route.keys.length];
        Arrays.fill(plain, world);
        FastWorld[] timeline = route.worlds.on(plain, 0);
        assertTrue(GoalReach.of(goal).reached(ModelReplay.states(timeline, 0, from, route.keys, route.yaws)[route.keys.length]));
        int click = route.clicks[0];
        assertEquals(BlockKind.EMPTY, timeline[click - 1].at(4, 1, 3));
        assertEquals(STONE, timeline[click].at(4, 1, 3));
        assertEquals(STONE, timeline[Math.min(click + 19, timeline.length - 1)].at(4, 1, 3));
        BlockOverride pressed = new ButtonHint(row, STONE).row(click);
        assertFalse(pressed.waits());
        assertTrue(pressed.activeAtRow(click) && !pressed.activeAtRow(click - 1));
        assertEquals(20, pressed.ticks());
        assertTrue(pressed.sameChange(row));
    }

    @Test
    public void aKnownWayThroughATrapdoorThatShutsAgainLosesItsIdleTicks() {
        for (int x = -3; x <= 4; x++) {
            for (int z = -3; z <= 5; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int x = 3; x <= 4; x++) {
            for (int z = -1; z <= 1; z++) {
                world.set(x, 4, z, x == 4 && z == 0 ? BlockKind.EMPTY : BlockKind.of("minecraft:stone_slab", 8, 0.6F, new double[]{0, 0.5, 0, 1, 1, 1}));
            }
        }
        world.set(3, 1, 0, BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1}));
        world.set(4, 2, 0, BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1}));
        world.set(4, 3, 0, BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        world.set(4, 3, 1, BlockKind.of("minecraft:wooden_button", 2, 0.6F, new double[0]));
        world.set(5, 3, 0, STONE);
        world.set(5, 3, 1, STONE);
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.71, 6.29, true, true), Constraint.range(Constraint.Field.Z, -0.29, 2.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 4.0)), 4.0);
        FastPlayer from = start();
        FastWorld[] plain = new FastWorld[111];
        Arrays.fill(plain, world);
        float[] still = new float[IDLE];
        Arrays.fill(still, from.yaw);
        PressWay way = new PressWay(from, plain).walk(new int[IDLE], still);
        PressedBlocks press = PressedBlocks.findSwitches(world, new int[]{4, 3, 1}, new int[]{4, 3, 1}).get(0);
        PressLook.Start look = PressLook.atOnce(way.worlds, press, way.player).get(0);
        PressWay pressed = way.press(press, look.click, look.keys, look.yaws);
        PressWay[] whole = {null};
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task rest = new RouteEngine.Task(pressed.worlds[0], pressed.worlds, pressed.player, goal, 1, () -> 0, () -> whole[0] != null || System.nanoTime() > until, Thread::new);
        new RouteHops().search(rest, (keys, yaws) -> {
            whole[0] = whole[0] == null ? pressed.walk(keys, yaws) : whole[0];
            return true;
        });
        PressWay old = whole[0];
        double[] pitches = new double[old.keys.length];
        Arrays.fill(pitches, old.done.get(0).pitch);
        RoutePresser.Known known = new RoutePresser.Known(old.keys, old.yaws, pitches, new int[]{old.done.get(0).click});
        RoutePresser.Pressed[] best = {null};
        RouteEngine.Task task = new RouteEngine.Task(world, null, from, goal, 1, () -> best[0] == null ? old.keys.length : best[0].keys.length,
                () -> best[0] != null && best[0].keys.length <= old.keys.length - IDLE + 2 || System.nanoTime() > until, Thread::new);
        assertTrue(new PressSearch().search(task, 0.0F, false, known, found -> {
            best[0] = found;
            return true;
        }));
        assertTrue(best[0] != null && best[0].keys.length <= old.keys.length - IDLE + 2);
        FastPlayer[] played = ModelReplay.states(best[0].worlds.on(plain, 0), 0, from, best[0].keys, best[0].yaws);
        assertTrue(GoalReach.of(goal).reached(played[best[0].keys.length]));
        int click = best[0].clicks[0];
        assertEquals(1, best[0].clicks.length);
        assertTrue(ButtonRay.hits(world, played[click], best[0].yaws[click], best[0].pitches[click], press.button));
    }
}
