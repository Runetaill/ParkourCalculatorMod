package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.util.List;

/** The facing of a player never wraps, so rows behind a new route need its full turns to add up as before. */
final class RouteWinding {

    enum Result { KEPT, TURNED, IMPOSSIBLE }

    static final double MOST = 200.0;

    private RouteWinding() {
    }

    static Result level(List<InputRow> rows, float from, int last, float end, double turnWas, double most) {
        float[] seen = facings(rows, from, last + 1);
        seen[last] = end;
        double back = (double) end - (last == 0 ? from : seen[last - 1]);
        if (Math.abs(back) <= MOST) return Result.KEPT;
        double[] turns = new double[last + 1];
        double sum = 0.0;
        for (int i = 0; i <= last; i++) {
            turns[i] = i < last ? (double) seen[i] - (i == 0 ? from : seen[i - 1]) : Math.abs(turnWas) <= MOST ? FacingTurn.least(back) : turnWas + FacingTurn.least(back - turnWas);
            sum += turns[i];
        }
        double around = Math.rint((sum - ((double) end - from)) / 360.0);
        if (around == 0.0) return Result.KEPT;
        double way = Math.signum(around);
        for (int k = 0; k < Math.abs(around); k++) {
            int widest = 0;
            for (int i = 1; i <= last; i++) if (way * turns[i] > way * turns[widest]) widest = i;
            turns[widest] -= way * 360.0;
            if (Math.abs(turns[widest]) > most) return Result.IMPOSSIBLE;
        }
        double want = from;
        float facing = from;
        for (int i = 0; i <= last; i++) {
            InputRow row = rows.get(i);
            want += turns[i];
            float turn = (float) (want - facing);
            float goal = i == last ? end : (float) want;
            if (facing + turn != goal || !FacingTurn.pushesAlike(goal, seen[i])) turn = FacingTurn.toward(facing, seen[i], want);
            facing += turn;
            row.setYaw(row.isYawLocked() ? Float.valueOf(facing) : turn == 0.0F ? null : Float.valueOf(turn));
        }
        return Result.TURNED;
    }

    static double largest(List<InputRow> rows, float from, int first, int until) {
        float[] facings = facings(rows, from, until);
        double most = 0.0;
        for (int i = first; i < until; i++) most = Math.max(most, Math.abs((double) facings[i] - (i == 0 ? from : facings[i - 1])));
        return most;
    }

    private static float[] facings(List<InputRow> rows, float from, int count) {
        float[] out = new float[count];
        float facing = from;
        for (int i = 0; i < count; i++) {
            InputRow row = rows.get(i);
            if (row.getYaw() != null) facing = row.isYawLocked() ? row.getYaw() : facing + row.getYaw();
            out[i] = facing;
        }
        return out;
    }
}
