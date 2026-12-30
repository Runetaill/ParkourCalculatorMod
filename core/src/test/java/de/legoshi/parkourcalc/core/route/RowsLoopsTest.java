package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RowsLoopsTest {

    private static final int BEFORE = 20;
    private static final int ROUND = 72;
    private static final int BEHIND = 50;
    private static final int LEFT_OVER = 20;
    private static final int OUT = 40;
    private static final double SAME = 1.0e-3;

    @Test
    public void aWayThatComesBackToTheSameSpotGoesStraightOnFromThere() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(80)};
        FastPlayer start = standing(worlds[0]);
        Played way = RouteRows.play(looped(), start, worlds);
        FastPlayer end = way.end();
        int[] size = {way.keys.length};
        assertTrue(new RowsLoops(worlds[0], () -> false, (keys, yaws) -> {
            FastPlayer last = new Played(keys, yaws, start, worlds).end();
            assertEquals(end.posX, last.posX, SAME);
            assertEquals(end.posZ, last.posZ, SAME);
            assertEquals(end.motionX, last.motionX, SAME);
            assertEquals(end.motionZ, last.motionZ, SAME);
            size[0] = keys.length;
            return true;
        }).cuts(way));
        assertTrue("still " + size[0], size[0] <= BEFORE + BEHIND + LEFT_OVER);
    }

    @Test
    public void aWayThatComesBackAndStandsStillIsJoinedByAShortSearch() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(80)};
        FastPlayer start = standing(worlds[0]);
        start.motionX = 0.1;
        Played way = RouteRows.play(outAndBack(), start, worlds);
        FastPlayer end = way.end();
        int[] size = {way.keys.length};
        assertTrue(new RowsLoops(worlds[0], () -> false, (keys, yaws) -> {
            FastPlayer last = new Played(keys, yaws, start, worlds).end();
            assertEquals(end.posX, last.posX, SAME);
            assertEquals(end.posZ, last.posZ, SAME);
            size[0] = keys.length;
            return true;
        }).hops(way));
        assertTrue("still " + size[0], size[0] <= BEHIND + LEFT_OVER);
    }

    @Test
    public void aLoopWithAChangeOfTheWorldInsideIsLeftAlone() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(80)};
        Played way = RouteRows.play(looped(), standing(worlds[0]), worlds);
        TreeSet<Integer> events = new TreeSet<Integer>();
        assertFalse(RowsLoops.longest(way.states, events).isEmpty());
        events.add(BEFORE + ROUND / 2);
        assertTrue(RowsLoops.longest(way.states, events).isEmpty());
    }

    private static List<InputRow> looped() {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < BEFORE + ROUND + BEHIND; i++) {
            rows.add(row(i == 0 ? -90.0F : i >= BEFORE && i < BEFORE + ROUND ? 360.0F / ROUND : 0.0F, i > BEFORE + ROUND + 10 && i % 13 == 0));
        }
        return rows;
    }

    private static List<InputRow> outAndBack() {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 2 * OUT + BEHIND; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, i % OUT < OUT / 2);
            row.setKeyActive(InputRow.Key.SPRINT, i % OUT < OUT / 2);
            row.setKeyActive(InputRow.Key.JUMP, i > 2 * OUT && i % 13 == 0);
            if (i == OUT) row.setYaw(180.0F);
            if (i > 2 * OUT && i % 13 == 0) row.setYaw(i % 26 == 0 ? 70.0F : -70.0F);
            rows.add(row);
        }
        return rows;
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
