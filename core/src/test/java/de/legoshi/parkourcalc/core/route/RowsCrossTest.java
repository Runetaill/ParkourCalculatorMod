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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowsCrossTest {

    private static final int BEFORE = 10;
    private static final int LEG = 14;
    private static final int STRAIGHT = 24;
    private static final int BEHIND = 40;
    private static final float ASIDE = 30.0F;
    private static final int LEAST = 3;
    private static final double SAME = 1.0e-3;

    @Test
    public void theStretchWhereTheOtherWayIsShorterIsTakenFromIt() {
        FastWorld[] worlds = {ArrayWorldAccess.floor(32)};
        FastPlayer start = standing(worlds[0]);
        Played own = RouteRows.play(rows(true), start, worlds);
        Played other = RouteRows.play(rows(false), start, worlds);
        List<RowsCross.Match> matches = RowsCross.matches(own.states, 0, own.keys.length, other.states, 0, other.keys.length);
        List<RowsCross.Swap> swaps = RowsCross.swaps(matches, LEAST);
        assertEquals(1, swaps.size());
        FastPlayer end = own.end();
        int[] size = {own.keys.length};
        assertTrue(RowsCross.takes(worlds[0], own, 0, other, matches, swaps.get(0), () -> false, (keys, yaws) -> {
            FastPlayer last = new Played(keys, yaws, start, worlds).end();
            assertEquals(end.posX, last.posX, SAME);
            assertEquals(end.posZ, last.posZ, SAME);
            assertEquals(end.motionX, last.motionX, SAME);
            size[0] = keys.length;
            return true;
        }));
        assertTrue("still " + size[0], size[0] <= own.keys.length - LEAST);
    }

    private static List<InputRow> rows(boolean isAsideFirst) {
        List<InputRow> rows = new ArrayList<InputRow>();
        rows.add(row(-90.0F));
        goes(rows, BEFORE - 1);
        if (!isAsideFirst) goes(rows, STRAIGHT);
        rows.add(row(ASIDE));
        goes(rows, LEG - 1);
        rows.add(row(-2.0F * ASIDE));
        goes(rows, LEG - 1);
        rows.add(row(ASIDE));
        goes(rows, isAsideFirst ? STRAIGHT + BEHIND : BEHIND);
        return rows;
    }

    private static void goes(List<InputRow> rows, int ticks) {
        for (int i = 0; i < ticks; i++) rows.add(row(0.0F));
    }

    private static FastPlayer standing(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
    }

    private static InputRow row(float turn) {
        InputRow row = new InputRow();
        row.setKeyActive(InputRow.Key.W, true);
        row.setKeyActive(InputRow.Key.SPRINT, true);
        if (turn != 0.0F) row.setYaw(turn);
        return row;
    }
}
