package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowsSwapTest {

    private static final double NEAR = 0.3;
    private static final int OPEN = 76;

    @Test
    public void aDetourIsSwappedAndTheRestIsKept() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(60)};
        FastPlayer start = standing(worlds[0]);
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 39; i++) rows.add(row(i == 0 ? -60.0F : i == 12 ? 120.0F : i == 25 ? -60.0F : 0.0F, i % 13 == 0));
        Played way = RouteRows.play(rows, start, worlds);
        FastPlayer end = way.end();
        NearGoal goal = new NearGoal(end.posX, end.posY, end.posZ, NEAR);
        int[] size = {rows.size()};
        new RowsSwap(worlds, goal, new HashSet<Long>(), () -> false, (keys, yaws) -> {
            assertTrue(keys.length < size[0]);
            assertEquals(keys.length, yaws.length);
            size[0] = keys.length;
            FastPlayer p = start.copy();
            Movement189 movement = Movement189.on(worlds[0]);
            for (int i = 0; i < keys.length; i++) {
                p.yaw = yaws[i];
                movement.tick(p, keys[i]);
            }
            assertTrue(p.onGround);
            assertEquals(end.posX, p.posX, NEAR);
            assertEquals(end.posZ, p.posZ, NEAR);
            return true;
        }).swap(way);
        assertTrue("still " + size[0], size[0] < rows.size());
    }

    @Test
    public void aLongRunOverAnOpenFloorBecomesJumpsInARow() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(60)};
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 90; i++) rows.add(row(i == 0 ? -90.0F : 0.0F, i == 78));
        Played way = RouteRows.play(rows, standing(worlds[0]), worlds);
        FastPlayer end = way.end();
        int[] size = {rows.size()};
        new RowsSwap(worlds, new NearGoal(end.posX, end.posY, end.posZ, NEAR), new HashSet<Long>(), () -> false, (keys, yaws) -> {
            size[0] = keys.length;
            return true;
        }).swap(way);
        assertTrue("still " + size[0], size[0] <= OPEN);
    }

    @Test
    public void aRefusedSwapLeavesTheRouteAsItWas() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(60)};
        FastPlayer start = standing(worlds[0]);
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 26; i++) rows.add(row(i == 0 ? -60.0F : i == 13 ? 120.0F : 0.0F, i % 13 == 0));
        Played way = RouteRows.play(rows, start, worlds);
        FastPlayer end = way.end();
        int[] keys = way.keys.clone();
        int[] calls = {0};
        new RowsSwap(worlds, new NearGoal(end.posX, end.posY, end.posZ, NEAR), new HashSet<Long>(), () -> false, (k, y) -> {
            assertTrue(k.length < rows.size());
            calls[0]++;
            return false;
        }).swap(way);
        assertTrue(calls[0] > 1);
        assertArrayEquals(keys, way.keys);
    }

    private static FastPlayer standing(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
    }

    private static InputRow row(float turn, boolean jumps) {
        InputRow row = new InputRow();
        row.setKeyActive(InputRow.Key.W, true);
        row.setKeyActive(InputRow.Key.SPRINT, true);
        row.setKeyActive(InputRow.Key.JUMP, jumps);
        if (turn != 0.0F) row.setYaw(turn);
        return row;
    }
}
