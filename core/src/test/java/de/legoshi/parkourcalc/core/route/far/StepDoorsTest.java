package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;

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

    @Test
    public void oneLookFindsTheSwitchesAndWhatIsOpenedByHand() {
        FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);
        for (int i = 0; i < 4; i++) {
            world.set(4 * i, 0, 1, STONE);
            world.set(4 * i, 1, 1, STONE);
            world.set(4 * i, 1, 0, BlockKind.of(i % 2 == 0 ? "minecraft:stone_button" : "minecraft:lever", 4, 0.6F, new double[0]));
            world.set(4 * i, 0, 0, BlockKind.of("minecraft:iron_trapdoor", 0, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
            world.set(4 * i, 0, 5, STONE);
            world.set(4 * i, 0, 4, BlockKind.of("minecraft:trapdoor", 0, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        }
        int[] low = {-20, -10, -20};
        int[] high = {20, 20, 20};
        List<PressedBlocks> all = PressedBlocks.findAll(world, low, high);
        assertEquals(8, all.size());
        assertEquals(places(PressedBlocks.findSwitches(world, low, high)), places(all.stream().filter(press -> PressedBlocks.isSwitch(world, press)).collect(Collectors.toList())));
        assertEquals(places(PressedBlocks.findByHand(world, low, high)), places(all.stream().filter(PressedBlocks::byHand).collect(Collectors.toList())));
        assertEquals(8, StepDoors.in(world, new ArrayList<ButtonHint>()).all.size());
    }

    private static List<String> places(List<PressedBlocks> all) {
        return all.stream().map(press -> Arrays.toString(press.button) + press.moved().size()).collect(Collectors.toList());
    }
}
