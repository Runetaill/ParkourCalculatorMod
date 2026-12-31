package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteSightTest {

    private static final double SEEN = 0.031;

    private static double[] swimAndFall(int swims, int falls) {
        double[] way = new double[3 * (swims + falls + 1)];
        for (int i = 1; i <= swims + falls; i++) {
            boolean wet = i <= swims;
            way[3 * i] = way[3 * i - 3] + (wet ? 0.02 : 0.25);
            way[3 * i + 1] = wet ? 0.3 * Math.sin(i * 0.2) : way[3 * i - 2] - 0.04 * (i - swims);
            way[3 * i + 2] = way[3 * i - 1] + (wet ? 0.0 : 0.1);
        }
        return way;
    }

    private static double off(double[] line, double[] way, int at) {
        double least = Double.POSITIVE_INFINITY;
        for (int k = 0; 3 * k + 5 < line.length; k++) {
            double along = 0.0;
            double length = 0.0;
            for (int axis = 0; axis < 3; axis++) {
                double step = line[3 * k + 3 + axis] - line[3 * k + axis];
                along += (way[3 * at + axis] - line[3 * k + axis]) * step;
                length += step * step;
            }
            double share = Math.max(0.0, Math.min(1.0, along / length));
            double sum = 0.0;
            for (int axis = 0; axis < 3; axis++) {
                double gap = line[3 * k + axis] + (line[3 * k + 3 + axis] - line[3 * k + axis]) * share - way[3 * at + axis];
                sum += gap * gap;
            }
            least = Math.min(least, Math.sqrt(sum));
        }
        return least;
    }

    @Test
    public void aLongSwimIsDrawnWithFewPiecesOnTheSameLine() {
        double[] way = swimAndFall(200, 40);
        double[] line = RouteSight.sparse(way);
        assertTrue(line.length + " of " + way.length, 3 * line.length < way.length);
        for (int i = 0; 3 * i < way.length; i++) assertTrue("point " + i, off(line, way, i) < SEEN);
    }

    @Test
    public void aLineKeepsBothEnds() {
        double[] way = swimAndFall(30, 20);
        double[] line = RouteSight.sparse(way);
        for (int axis = 0; axis < 3; axis++) {
            assertEquals(way[axis], line[axis], 0.0);
            assertEquals(way[way.length - 3 + axis], line[line.length - 3 + axis], 0.0);
        }
    }

    @Test
    public void aWayThatStandsStillIsOnePiece() {
        assertEquals(6, RouteSight.sparse(new double[3 * 50]).length);
        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, RouteSight.sparse(new double[]{1.0, 2.0, 3.0}), 0.0);
        assertEquals(0, RouteSight.sparse(new double[0]).length);
    }
}
