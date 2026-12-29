package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteWindingTest {

    private static List<InputRow> rows(float... turns) {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (float turn : turns) {
            InputRow row = new InputRow();
            if (turn != 0.0F) row.setYaw(turn);
            rows.add(row);
        }
        return rows;
    }

    private static float[] facings(List<InputRow> rows, float from) {
        float[] out = new float[rows.size()];
        float facing = from;
        for (int i = 0; i < out.length; i++) {
            Float yaw = rows.get(i).getYaw();
            facing = yaw == null ? facing : rows.get(i).isYawLocked() ? yaw : facing + yaw;
            out[i] = facing;
        }
        return out;
    }

    private static void levels(float most, float... turns) {
        List<InputRow> rows = rows(turns);
        float[] before = facings(rows, -37.3F);
        float end = before[before.length - 1];
        assertEquals(RouteWinding.Result.TURNED, RouteWinding.level(rows, -37.3F, rows.size() - 1, end, 0.0, RouteWinding.MOST));
        float[] after = facings(rows, -37.3F);
        for (int i = 0; i < after.length; i++) assertEquals("row " + i, 0.0, Math.IEEEremainder(before[i] - after[i], 360.0), 3.0 * FacingTurn.CELL);
        assertEquals("the same angle, not one a full turn away", end, after[after.length - 1], 1.0e-4F);
        assertEquals(most, RouteWinding.largest(rows, -37.3F, 0, rows.size()), 0.02);
    }

    @Test
    public void aFullTurnTooManyIsTakenOutOfTheWidestTurn() {
        levels(190.0F, 20.0F, 170.0F, 90.0F, 80.0F, -360.0F);
        levels(190.0F, -20.0F, -170.0F, -90.0F, -80.0F, 360.0F);
    }

    @Test
    public void twoFullTurnsTakeTwoRows() {
        levels(185.0F, 175.0F, 170.0F, 175.0F, 100.0F, 100.0F, -720.0F);
    }

    @Test
    public void aSlowSpinHasNoTurnThatCouldGoTheOtherWay() {
        assertEquals(RouteWinding.Result.IMPOSSIBLE, RouteWinding.level(rows(90.0F, 90.0F, 90.0F, 90.0F, -360.0F), 0.0F, 4, 0.0F, 0.0, RouteWinding.MOST));
    }

    @Test
    public void rowsWithoutAFullTurnStayAsTheyAre() {
        List<InputRow> rows = rows(170.0F, -20.0F, 40.0F);
        assertEquals(RouteWinding.Result.KEPT, RouteWinding.level(rows, 0.0F, 2, 190.0F, 0.0, RouteWinding.MOST));
        assertEquals(170.0F, rows.get(0).getYaw(), 0.0F);
    }

    @Test
    public void aLockedAngleGoesToTheNewFacing() {
        List<InputRow> rows = rows(170.0F, 100.0F, 90.0F, -360.0F);
        rows.get(1).setYawLocked(true);
        rows.get(1).setYaw(270.0F);
        assertEquals(RouteWinding.Result.TURNED, RouteWinding.level(rows, 0.0F, 3, 0.0F, 0.0, RouteWinding.MOST));
        assertEquals(-90.0F, rows.get(1).getYaw(), 1.0e-3F);
        assertEquals(0.0F, facings(rows, 0.0F)[3], 1.0e-3F);
    }

    @Test
    public void aSpinThatWasAlwaysThereStays() {
        List<InputRow> rows = rows(20.0F, 720.0F, 30.0F, 360.0F);
        assertEquals(RouteWinding.Result.KEPT, RouteWinding.level(rows, 0.0F, 3, 1130.0F, 360.0, 720.0));
        assertEquals(720.0F, rows.get(1).getYaw(), 0.0F);
        assertEquals(360.0F, rows.get(3).getYaw(), 0.0F);
    }
}
