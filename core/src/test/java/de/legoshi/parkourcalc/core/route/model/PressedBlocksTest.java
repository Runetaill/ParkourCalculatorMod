package de.legoshi.parkourcalc.core.route.model;

import de.legoshi.parkourcalc.core.sim.BlockOverride;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PressedBlocksTest {

    private static final double[] CUBE = {0.0, 0.0, 0.0, 1.0, 1.0, 1.0};

    private final FastWorld world = new FastWorld(-8, -8, -8, 8, 8, 8);

    private static BlockKind kind(String name, int meta, double... boxes) {
        return BlockKind.of("minecraft:" + name, meta, 0.6F, boxes);
    }

    private void set(int x, int y, int z, String name, int meta) {
        boolean none = name.endsWith("button") || name.equals("lever") || name.equals("redstone_wire");
        world.set(x, y, z, kind(name, meta, none ? new double[0] : name.endsWith("door") || name.endsWith("gate")
                ? PressedBlocks.box(kind(name, meta), false, (meta & 4) != 0) : CUBE));
    }

    private PressedBlocks at(int x, int y, int z) {
        List<PressedBlocks> found = PressedBlocks.findSwitches(world, new int[]{x, y, z}, new int[]{x, y, z});
        found.addAll(PressedBlocks.findByHand(world, new int[]{x, y, z}, new int[]{x, y, z}));
        assertEquals(1, found.size());
        return found.get(0);
    }

    private void hatch(int x, int y, int z, int meta) {
        int[][] behind = {{0, 1}, {0, -1}, {1, 0}, {-1, 0}};
        set(x, y, z, "iron_trapdoor", meta);
        set(x + behind[meta & 3][0], y, z + behind[meta & 3][1], "stone", 0);
    }

    private FastWorld[] forever() {
        FastWorld[] out = new FastWorld[60];
        Arrays.fill(out, world);
        return out;
    }

    @Test
    public void openTrapdoorBoxesOfTheGame() {
        double far = 0.8125;
        double[][] open = {{0, 0, far, 1, 1, 1}, {0, 0, 0, 1, 1, 0.1875}, {far, 0, 0, 1, 1, 1}, {0, 0, 0, 0.1875, 1, 1}};
        for (int meta = 0; meta < 16; meta++) {
            BlockKind k = kind("iron_trapdoor", meta);
            assertArrayEquals(open[meta & 3], PressedBlocks.box(k, false, true), 0.0);
            assertArrayEquals(meta >= 8 ? new double[]{0, far, 0, 1, 1, 1} : new double[]{0, 0, 0, 1, 0.1875, 1}, PressedBlocks.box(k, false, false), 0.0);
        }
        assertEquals("minecraft:trapdoor[facing=north,half=top,open=false]", PressedBlocks.spec(kind("trapdoor", 8), false));
        assertEquals("minecraft:trapdoor[facing=south,half=bottom,open=true]", PressedBlocks.spec(kind("trapdoor", 1), true));
        assertEquals("minecraft:trapdoor[facing=east,half=bottom,open=true]", PressedBlocks.spec(kind("trapdoor", 3), true));
    }

    @Test
    public void doorAndGateBoxesOfTheGame() {
        double far = 0.8125;
        double[] west = {0, 0, 0, 0.1875, 1, 1};
        double[] north = {0, 0, 0, 1, 1, 0.1875};
        double[] east = {far, 0, 0, 1, 1, 1};
        double[] south = {0, 0, far, 1, 1, 1};
        double[][] shut = {west, north, east, south};
        double[][] open = {north, east, south, west};
        double[][] hinged = {south, west, north, east};
        for (int meta = 0; meta < 4; meta++) {
            assertArrayEquals(shut[meta], PressedBlocks.box(kind("wooden_door", meta), false, false), 0.0);
            assertArrayEquals(shut[meta], PressedBlocks.box(kind("wooden_door", meta), true, false), 0.0);
            assertArrayEquals(open[meta], PressedBlocks.box(kind("wooden_door", meta), false, true), 0.0);
            assertArrayEquals(hinged[meta], PressedBlocks.box(kind("wooden_door", meta), true, true), 0.0);
        }
        assertArrayEquals(new double[]{0, 0, 0.375, 1, 1.5, 0.625}, PressedBlocks.box(kind("fence_gate", 2), false, false), 0.0);
        assertArrayEquals(new double[]{0.375, 0, 0, 0.625, 1.5, 1}, PressedBlocks.box(kind("fence_gate", 1), false, false), 0.0);
        assertEquals(0, PressedBlocks.box(kind("fence_gate", 1), false, true).length);
        assertEquals("minecraft:wooden_door[facing=east,half=lower,open=true]", PressedBlocks.spec(kind("wooden_door", 0), true));
        assertEquals("minecraft:fence_gate[facing=west,open=true]", PressedBlocks.spec(kind("fence_gate", 1), true));
    }

    @Test
    public void aLeverNamesItsWallAndItsState() {
        String[] facing = {"down_x", "east", "west", "south", "north", "up_z", "up_x", "down_z"};
        for (int meta = 0; meta < 16; meta++) {
            String spec = PressedBlocks.leverSpec(kind("lever", meta), meta >= 8);
            assertEquals("minecraft:lever[facing=" + facing[meta & 7] + ",powered=" + (meta >= 8) + "]", spec);
            assertTrue(PressedBlocks.isLever(spec));
        }
        assertFalse(PressedBlocks.isLever("minecraft:iron_trapdoor[open=true]"));
    }

    @Test
    public void aWoodenDoorIsClickedAtEitherHalf() {
        set(0, 0, 0, "wooden_door", 0);
        set(0, 1, 0, "wooden_door", 8);
        for (int y = 0; y < 2; y++) {
            PressedBlocks hand = at(0, y, 0);
            assertArrayEquals(new int[]{0, 0, 0}, hand.hatches.get(0));
            assertArrayEquals(new double[]{0, 0, 0, 1, 1, 0.1875}, hand.opened(world).at(0, 1, 0).boxes, 0.0);
        }
    }


    private List<String> pushes(String piston, int... pushed) {
        set(0, 0, 0, piston, 5);
        set(-1, 0, 0, "stone", 0);
        set(-1, 0, 1, "stone_button", 3);
        for (int i = 0; i < pushed.length; i++) {
            set(1 + i, 0, 0, "wool", pushed[i]);
        }
        PressedBlocks press = at(-1, 0, 1);
        FastWorld[] still = new FastWorld[60];
        Arrays.fill(still, world.copy());
        FastWorld[] line = press.timeline(still, 10);
        List<String> out = new ArrayList<String>();
        for (int t : new int[]{10, 11, 14, 15, 28, 29, 32, 33}) {
            StringBuilder cells = new StringBuilder();
            for (int x = 0; x < 4; x++) {
                BlockKind k = line[t].at(x, 0, 0);
                cells.append(k.id.endsWith("extension") ? "~" : k.id.endsWith("head") ? "H" : k.id.endsWith("wool") ? String.valueOf(k.meta) : k.has(BlockKind.AIR) ? "." : (k.meta & 8) != 0 ? "E" : "P");
            }
            out.add(cells.toString());
        }
        return out;
    }

    @Test
    public void aPistonMovesInItsOwnTimeAndPushesBlocks() {
        assertEquals(Arrays.asList("P...", "P~..", "P~..", "EH..", "EH..", "~~..", "~~..", "P..."), pushes("piston"));
        assertEquals(Arrays.asList("P5..", "P~~.", "P~~.", "EH5.", "EH5.", "~~5.", "~~5.", "P.5."), pushes("piston", 5));
        assertEquals(Arrays.asList("P57.", "P~~~", "P~~~", "EH57", "EH57", "~~57", "~~57", "P.57"), pushes("piston", 5, 7));
    }

    @Test
    public void aStickyPistonPullsTheNextBlockBack() {
        assertEquals(Arrays.asList("P5..", "P~~.", "P~~.", "EH5.", "EH5.", "~~~.", "~~~.", "P5.."), pushes("sticky_piston", 5));
        assertEquals(Arrays.asList("P57.", "P~~~", "P~~~", "EH57", "EH57", "~~~7", "~~~7", "P5.7"), pushes("sticky_piston", 5, 7));
    }

    @Test
    public void aStickyPistonPullsABlockItDidNotPush() {
        set(2, 0, 0, "wool", 3);
        assertEquals(Arrays.asList("P.3.", "P~3.", "P~3.", "EH3.", "EH3.", "~~~.", "~~~.", "P3.."), pushes("sticky_piston"));
    }

    @Test
    public void aPistonThatCannotPushStaysAndAnUnclearOneIsLeftAlone() {
        set(2, 0, 0, "obsidian", 0);
        set(0, 0, 0, "piston", 5);
        set(1, 0, 0, "wool", 0);
        set(-1, 0, 0, "stone", 0);
        set(-1, 0, 1, "stone_button", 3);
        assertTrue(PressedBlocks.findSwitches(world, new int[]{-1, 0, 1}, new int[]{-1, 0, 1}).isEmpty());
        world.set(2, 0, 0, BlockKind.EMPTY);
        set(1, 1, 0, "stone_button", 5);
        assertTrue(PressedBlocks.findSwitches(world, new int[]{-1, 0, 1}, new int[]{-1, 0, 1}).isEmpty());
    }

    private List<String> wired(int x, int y, int z) {
        List<String> out = new ArrayList<String>();
        for (PressedBlocks press : PressedBlocks.findSwitches(world, new int[]{x, y, z}, new int[]{x, y, z})) {
            press.pistons.forEach(piston -> out.add(Arrays.toString(piston.base)));
        }
        return out;
    }

    private void wire(int length) {
        set(-6, 1, 1, "stone_button", 3);
        set(-6, 1, 0, "stone", 0);
        for (int x = 0; x < length; x++) {
            set(x - 6, 0, 0, "redstone_wire", 0);
            set(x - 6, -1, 0, "stone", 0);
        }
    }

    @Test
    public void aButtonMovesThePistonAtTheEndOfItsWire() {
        wire(4);
        set(-2, 0, 0, "sticky_piston", 5);
        set(-1, 0, 0, "wool", 5);
        assertEquals(Arrays.asList("[-2, 0, 0]"), wired(-6, 1, 1));
        FastWorld[] line = at(-6, 1, 1).timeline(forever(), 10);
        assertEquals("minecraft:wool", line[15].at(0, 0, 0).id);
        assertEquals("minecraft:wool", line[33].at(-1, 0, 0).id);
        assertTrue(line[33].at(0, 0, 0).has(BlockKind.AIR));
    }

    @Test
    public void aWireOnlyMovesWhatItPointsAt() {
        wire(4);
        set(-4, 0, 1, "piston", 3);
        assertTrue(wired(-6, 1, 1).isEmpty());
        set(-4, 0, 1, "stone", 0);
        set(-4, -1, 0, "piston", 3);
        assertEquals(Arrays.asList("[-4, -1, 0]"), wired(-6, 1, 1));
        set(-4, -1, 0, "stone", 0);
        set(-4, -1, 1, "piston", 3);
        assertEquals(Arrays.asList("[-4, -1, 1]"), wired(-6, 1, 1));
    }

    @Test
    public void aWireRunsUpAndDownStepsUntilABlockCutsIt() {
        wire(3);
        set(-3, 0, 0, "stone", 0);
        set(-3, 1, 0, "redstone_wire", 0);
        set(-2, 1, 0, "piston", 5);
        assertEquals(Arrays.asList("[-2, 1, 0]"), wired(-6, 1, 1));
        set(-4, 1, 0, "stone", 0);
        assertTrue(wired(-6, 1, 1).isEmpty());
        world.set(-4, 1, 0, BlockKind.EMPTY);
        world.set(-3, 0, 0, BlockKind.EMPTY);
        world.set(-3, 1, 0, BlockKind.EMPTY);
        world.set(-2, 1, 0, BlockKind.EMPTY);
        set(-3, -1, 0, "redstone_wire", 0);
        set(-2, -1, 0, "piston", 5);
        assertEquals(Arrays.asList("[-2, -1, 0]"), wired(-6, 1, 1));
    }

    @Test
    public void theSignalOfAWireEndsAfterFifteenBlocks() {
        FastWorld small = new FastWorld(-1, -1, -1, 18, 2, 2);
        for (int length : new int[]{15, 16}) {
            small.set(0, 1, 1, kind("stone_button", 3));
            small.set(0, 1, 0, kind("stone", 0, CUBE));
            for (int x = 0; x < length; x++) {
                small.set(x, -1, 0, kind("stone", 0, CUBE));
                small.set(x, 0, 0, kind("redstone_wire", 0));
            }
            small.set(length, 0, 0, kind("piston", 1, CUBE));
            assertEquals(length == 15 ? 1 : 0, PressedBlocks.findSwitches(small, new int[]{0, 1, 1}, new int[]{0, 1, 1}).size());
        }
    }

    @Test
    public void rowsOfAPistonReplayWhatTheSearchSaw() {
        set(1, 0, 0, "wool", 5);
        set(0, 0, 0, "piston", 5);
        set(-1, 0, 0, "stone", 0);
        set(-1, 0, 1, "stone_button", 3);
        List<String> rows = new ArrayList<String>();
        for (BlockOverride o : at(-1, 0, 1).pistons.get(0).rows(10, 20)) {
            rows.add(o.startTick + " " + o.endTick + " " + o.x + " " + o.block + " " + o.before);
        }
        assertEquals(Arrays.asList("16 29 0 minecraft:piston[facing=east,extended=true] minecraft:piston[facing=east,extended=false]",
                "16 29 1 minecraft:piston_head[facing=east,short=false,type=normal] minecraft:wool[meta=5]", "30 0 1 minecraft:air minecraft:wool[meta=5]",
                "16 0 2 minecraft:wool[meta=5] minecraft:air"), rows);
    }

    private FastPlayer onTheSlime(FastWorld[] line, int ticks) {
        FastPlayer p = new FastPlayer();
        Movement189 movement = new Movement189(line[0]);
        movement.setPosition(p, 0.5, 2.0, 0.5);
        p.motionY = -0.0784000015258789;
        p.onGround = true;
        for (int t = 0; t < ticks; t++) {
            movement.world(ModelReplay.at(line, t));
            movement.tick(p, 0);
        }
        return p;
    }

    private PressedBlocks cannon(String piston, int side) {
        set(0, 0, 0, piston, side);
        int[] way = PressedBlocks.SIDES[side];
        world.set(way[0], way[1], way[2], BlockKind.of("minecraft:slime", 0, 0.8F, CUBE));
        int[] wall = side < 2 ? new int[]{-1, 0, 0} : new int[]{-way[0], 0, -way[2]};
        set(wall[0], wall[1], wall[2], "stone", 0);
        set(wall[0], 1, wall[2], "stone_button", 5);
        return at(wall[0], 1, wall[2]);
    }

    @Test
    public void slimeOnAPistonThrowsThePlayerUp() {
        FastWorld[] still = forever();
        Arrays.fill(still, world);
        PressedBlocks press = cannon("sticky_piston", 1);
        assertTrue(press.pistons.get(0).launches());
        FastWorld[] line = press.timeline(still, 10);
        assertEquals(2.0, onTheSlime(line, 11).posY, 0.0);
        FastPlayer thrown = onTheSlime(line, 12);
        assertEquals(1.0, thrown.motionY, 0.0);
        assertEquals(2.0, thrown.posY, 0.0);
        assertEquals(3.0, onTheSlime(line, 13).posY, 1.0E-9);
        assertFalse(PistonMove.touches(line[12], thrown, onTheSlime(line, 13)));
    }

    @Test
    public void slimeOnAPistonThrowsThePlayerSideways() {
        PressedBlocks press = cannon("piston", 5);
        FastWorld[] line = press.timeline(forever(), 10);
        FastPlayer p = new FastPlayer();
        new Movement189(world).setPosition(p, 2.35, 0.2, 0.5);
        SlimePush push = line[11].pushes()[0];
        assertTrue(push.touches(p));
        push.push(p);
        assertEquals(1.0, p.motionX, 0.0);
        assertEquals(0.0, p.motionY, 0.0);
        new Movement189(world).setPosition(p, 3.35, 0.2, 0.5);
        assertFalse(push.touches(p));
    }

    @Test
    public void slimeThatHoldsAnotherBlockIsLeftAlone() {
        cannon("piston", 1);
        set(1, 1, 0, "stone", 0);
        assertEquals(0, PressedBlocks.findSwitches(world, new int[]{-1, 1, 0}, new int[]{-1, 1, 0}).size());
    }

    @Test
    public void rowsOfACannonThrowThePlayerAsTheSearchSaw() {
        PressedBlocks press = cannon("sticky_piston", 1);
        FastWorld[] seen = press.timeline(forever(), 10);
        FastWorld out = seen[16];
        FastWorld[] rows = forever();
        for (int t = 15; t < 29; t++) {
            rows[t] = out;
        }
        FastWorld[] moving = PistonMove.moving(rows, press.pistons.get(0).rows(10, 20), 0);
        for (int ticks = 1; ticks < 28; ticks++) {
            FastPlayer a = onTheSlime(seen, ticks);
            FastPlayer b = onTheSlime(moving, ticks);
            assertEquals(a.posY, b.posY, 0.0);
            assertEquals(a.motionY, b.motionY, 0.0);
        }
        assertTrue(onTheSlime(moving, 20).posY > 5.0);
    }
}
