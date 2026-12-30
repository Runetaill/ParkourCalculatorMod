package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class RowsDetoursTest {

    private static final int JUMP = 13;
    private static final int THERE = 10;
    private static final int LONG = 900;
    private static final int LEAST_SHARED = 100;
    private static final int STRAIGHT = 125;
    private static final int SEAM = 52;
    private static final int IDLE = 10;
    private static final int TILTED = 10;
    private static final float TILT = 1.0F;
    private static final float WEAVE = 10.0F;
    private static final double BESIDE = 0.01;

    private static FastWorld floor() {
        FastWorld world = new FastWorld(-22, -4, -12, 22, 10, 80);
        ArrayWorldAccess.fill(world, -20, -1, -10, 20, 0, 78);
        return world;
    }

    private static FastPlayer standing(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
    }

    private static List<InputRow> thereAndBack(int ticks) {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < ticks; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, true);
            row.setKeyActive(InputRow.Key.SPRINT, true);
            row.setKeyActive(InputRow.Key.JUMP, i % JUMP == 0);
            if (i > 0 && i % (THERE * JUMP) == 0) row.setYaw(180.0F);
            rows.add(row);
        }
        return rows;
    }

    private static RowsParts.Part part(List<InputRow> rows, RowsParts.Whole whole, FastWorld world, int from, int to) {
        FastPlayer end = RouteRows.play(rows, standing(world), new FastWorld[]{world}).states[to];
        return new RowsParts.Part(whole, from, to, new NearGoal(end.posX, end.posY, end.posZ, 0.3));
    }

    @Test
    public void everyDetourUpToHalfAWindowLiesInOneWindowWhole() {
        FastWorld world = floor();
        List<InputRow> rows = thereAndBack(LONG);
        RowsParts.Whole whole = new RowsParts.Whole(rows, standing(world), new int[0], new FastWorld[]{world});
        RowsDetours detours = new RowsDetours();
        detours.looks(whole, Collections.singletonList(new int[]{0, LONG}), (from, to) -> part(rows, whole, world, from, to));
        List<RowsDetours.Window> windows = detours.windows();
        assertEquals(0, windows.get(0).part().from());
        assertEquals(LONG, windows.get(windows.size() - 1).part().from() + windows.get(windows.size() - 1).part().size());
        for (int i = 1; i < windows.size(); i++) {
            RowsParts.Part before = windows.get(i - 1).part();
            int shared = before.from() + before.size() - windows.get(i).part().from();
            assertTrue(shared + " shared", shared >= LEAST_SHARED);
        }
        detours.looks(whole, Collections.singletonList(new int[]{0, LONG}), (from, to) -> part(rows, whole, world, from, to));
        for (int i = 0; i < windows.size(); i++) assertSame(windows.get(i), detours.windows().get(i));
    }

    @Test
    public void aWayThereAndBackAgainGetsMuchShorter() {
        FastWorld world = floor();
        int ticks = 2 * THERE * JUMP;
        List<InputRow> rows = thereAndBack(ticks);
        RowsParts.Whole whole = new RowsParts.Whole(rows, standing(world), new int[0], new FastWorld[]{world});
        RowsDetours detours = new RowsDetours();
        detours.looks(whole, Collections.singletonList(new int[]{0, ticks}), (from, to) -> part(rows, whole, world, from, to));
        RowsParts.Part part = detours.windows().get(0).part();
        long until = System.nanoTime() + 20_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, null, standing(world), part.goal(), 1, () -> ticks, () -> part.way().ticks() < ticks / 2 || System.nanoTime() > until, Thread::new);
        detours.work(task, () -> true, task::over);
        assertTrue("still " + part.way().ticks(), part.way().ticks() < ticks / 2);
    }

    @Test
    public void aWindowLostByAnotherChangeStaysOutOfTheWay() {
        FastWorld world = floor();
        FastWorld[] worlds = {world};
        List<InputRow> rows = thereAndBack(LONG);
        RowsParts.Whole whole = new RowsParts.Whole(rows, standing(world), new int[0], worlds);
        RowsDetours detours = new RowsDetours();
        detours.looks(whole, Collections.singletonList(new int[]{0, LONG}), (from, to) -> part(rows, whole, world, from, to));
        RowsParts.Whole before = whole;
        for (int ticks = LONG - 2 * JUMP; ticks > 0; ticks -= 2 * JUMP) {
            List<InputRow> shorter = new ArrayList<InputRow>(thereAndBack(LONG).subList(0, ticks));
            RowsParts.Whole after = new RowsParts.Whole(shorter, standing(world), new int[0], worlds);
            detours.moves(before, after);
            before = after;
        }
        assertTrue(detours.windows().get(detours.windows().size() - 1).part().isLost());
        RowsParts.Whole last = before;
        detours.looks(last, Collections.<int[]>emptyList(), (from, to) -> part(rows, last, world, from, to));
        assertEquals(0, detours.windows().size());
    }

    @Test
    public void aWindowMayEndBesideItsOldEndWhenTheRowsBehindComeBack() {
        FastWorld world = floor();
        FastWorld[] worlds = {world};
        List<InputRow> rows = thereAndBack(STRAIGHT);
        for (int i = 0; i < IDLE; i++) rows.set(i, new InputRow());
        rows.get(SEAM + 3).setYaw(WEAVE);
        rows.get(SEAM + 15).setYaw(-2.0F * WEAVE);
        rows.get(SEAM + 27).setYaw(WEAVE);
        RouteRows.Played way = RouteRows.play(rows, standing(world), worlds);
        RowsParts.Whole whole = new RowsParts.Whole(rows, standing(world), new int[0], worlds);
        int[] keys = Arrays.copyOfRange(way.keys, IDLE / 2, SEAM);
        float[] yaws = Arrays.copyOfRange(way.yaws, IDLE / 2, SEAM);
        Arrays.fill(yaws, 0, TILTED, TILT);
        assertFalse(part(rows, whole, world, 0, SEAM).takes(keys, yaws));
        RowsParts.Part part = part(rows, whole, world, 0, SEAM).bends();
        assertTrue("the rows behind do not come back", part.takes(keys, yaws));
        FastPlayer old = way.states[SEAM];
        assertTrue("the end stayed where it was", Math.abs(new RouteRows.Played(keys, yaws, standing(world), world).end().posX - old.posX) > BESIDE);
    }
}
