package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteStyleTest {

    private static double style(double lead, double[] yaws, double[][] place) {
        return RouteStyle.near(0.0, lead, yaws, new int[yaws.length], place, null, null, null);
    }

    private static double style(double lead, double... yaws) {
        return style(lead, yaws, new double[2][yaws.length + 1]);
    }

    private static double turns(double... turns) {
        return RouteWobble.price(turns);
    }

    @Test
    public void degreesFollowTheArcTangent() {
        for (int i = 0; i < 100_000; i++) {
            double way = i * 0.00006283 - Math.PI;
            double far = 1.0e-3 + i * 1.0e-4;
            double y = far * Math.sin(way);
            double x = far * Math.cos(way);
            assertEquals(Math.toDegrees(Math.atan2(y, x)), RouteStyle.degrees(y, x), 1.0e-9);
        }
        assertEquals(0.0, RouteStyle.degrees(0.0, 0.0), 0.0);
    }

    @Test
    public void aTurnThatStopsAndGoesCostsMoreThanASteadyOne() {
        assertTrue(turns(5.4, 5.4, 5.4, 5.4, 5.4) < turns(14, 0, 4, 0, 9));
        assertTrue(turns(1, 4, 6, 19) < turns(5, 3, 10, 12));
        assertTrue(style(0.0, 5, 10, 15, 20, 25) < style(0.0, 13, 13, 17, 17, 25));
    }

    @Test
    public void turningBackByAHairCostsLessThanAWideTurnBackButNeverNothing() {
        double none = turns(4, 5, 9, 0, 0, 5);
        assertTrue(turns(4, 5, 9, -0.0005, 0, 5) > none);
        assertTrue(turns(4, 5, 9, -0.04, 0, 5) > none);
        assertTrue(turns(4, 5, 9, -3, 0, 5) > turns(4, 5, 9, -0.04, 0, 5));
        assertTrue(turns(0, 0, 0.001, -0.0002, 0.001, 0) > turns(0, 0, 0, 0, 0, 0));
    }

    @Test
    public void ofTwoEvenTurnsTheSmallerOneWins() {
        double[] wide = new double[10];
        double[] small = new double[10];
        for (int t = 0; t < 10; t++) {
            wide[t] = 9.0 * (t + 1);
            small[t] = 4.0 * (t + 1);
        }
        assertTrue(style(9.0, wide) > style(4.0, small));
    }

    @Test
    public void driftingOnALadderIsNoDirectionToLookInto() {
        double[][] climb = {new double[13], new double[13]};
        for (int t = 1; t <= 12; t++) {
            climb[1][t] = climb[1][t - 1] + (t <= 6 ? 0.2 : -0.05);
        }
        double[] turned = new double[12];
        for (int t = 6; t < 12; t++) {
            turned[t] = 25.0 * (t - 5);
        }
        assertEquals(0.0, style(0.0, new double[12], climb), 1.0e-9);
        assertTrue(style(0.0, turned, climb) > 0.0);
    }

    @Test
    public void theFirstTurnGoesOnFromTheTurnBeforeTheStart() {
        assertTrue(style(-7.0, -6, -11, -15, -18) - style(0.0, -6, -11, -15, -18) < style(-7.0, 1, 2, 3, 4) - style(0.0, 1, 2, 3, 4));
    }

    @Test
    public void aTurnBackAfterALongRestIsNoTurnBack() {
        double[] late = new double[24];
        double[] soon = new double[24];
        Arrays.fill(late, 20, 24, 5.0);
        Arrays.fill(soon, 2, 24, 5.0);
        assertTrue(style(-7.0, late) < style(-7.0, soon));
    }

    @Test
    public void theLeanOfABendIsItsSlope() {
        double[][] place = new double[2][30];
        for (int t = 1; t < 30; t++) {
            place[0][t] = place[0][t - 1] + 0.2;
            place[1][t] = place[1][t - 1] + 0.01 * t;
        }
        int[] at = RouteStyle.bends(29, 14, null);
        double[][] leans = RouteStyle.leans(place, at, null);
        for (int i = 0; i < 2; i++) {
            for (int k = 0; k < 3; k++) {
                double before = RouteStyle.bent(place, 14, null);
                place[i][at[k]] += 1.0e-6;
                assertEquals((RouteStyle.bent(place, 14, null) - before) / 1.0e-6, leans[i][k], 1.0e-4);
                place[i][at[k]] -= 1.0e-6;
            }
        }
    }

    @Test
    public void aFlickCostsMoreTheMoreTheCourseBendsThere() {
        double straight = flicked(0.0, null);
        assertEquals(straight, flicked(12.0, null), 0.5);
        assertTrue(flicked(17.0, null) > straight + 10.0);
        assertTrue(flicked(18.0, null) > flicked(17.0, null) + 0.5);
        assertEquals(flicked(18.0, null), flicked(21.0, null), 1.0);
        assertTrue(flicked(24.0, null) > flicked(21.0, null) + 2.0);
        double[] bent = new double[1];
        flicked(18.0, bent);
        assertTrue(bent[0] > 0.0);
    }

    @Test
    public void aFlickInTheMiddleOfATurnCostsMoreThanOneBeforeOrAfterIt() {
        double before = turningFlick(6, 11);
        double after = turningFlick(20, 25);
        double through = turningFlick(9, 14) + turningFlick(16, 21) - turningFlick(0, 0);
        assertEquals(turningFlick(2, 7), before, 0.5);
        assertEquals(turningFlick(22, 27), after, 0.5);
        assertTrue(turned(9, 14, 16, 21) > through + 1.0);
    }

    private static double turningFlick(int from, int to) {
        return turned(from, to, 0, 0);
    }

    private static double turned(int from, int to, int again, int until) {
        double[] yaws = new double[30];
        int[] keys = new int[30];
        double yaw = 0.0;
        for (int t = 0; t < 30; t++) {
            yaw += t >= from && t < to || t >= again && t < until ? 6.0 : 0.0;
            yaws[t] = yaw + (t == 14 ? 45.0 : 0.0);
        }
        keys[14] = FastMovement.JUMP;
        double[][] place = new double[2][31];
        for (int t = 1; t <= 30; t++) {
            place[1][t] = place[1][t - 1] + 0.2;
        }
        return RouteStyle.near(0.0, 0.0, yaws, keys, place, null, null, null);
    }

    @Test
    public void aFlickRightAfterTheStartKnowsWhereThePlayerCameFrom() {
        assertEquals(early(0.0), early(Double.NaN), 1.0e-9);
        assertTrue(early(180.0) > early(0.0) + 5.0);
    }

    @Test
    public void theBendOfAnEarlyJumpLeansOnThePlacesBeforeTheStart() {
        double[][] place = straight();
        double[][] came = {{-1.5, -1.0, -0.5}, {-0.6, -0.4, -0.2}};
        int[] at = RouteStyle.bends(29, 2, came);
        assertArrayEquals(new int[]{-3, 2, 11}, at);
        double[][] leans = RouteStyle.leans(place, at, came);
        for (int i = 0; i < 2; i++) {
            for (int k = 1; k < 3; k++) {
                double before = RouteStyle.bent(place, 2, came);
                place[i][at[k]] += 1.0e-6;
                assertEquals((RouteStyle.bent(place, 2, came) - before) / 1.0e-6, leans[i][k], 1.0e-4);
                place[i][at[k]] -= 1.0e-6;
            }
        }
    }

    private static double[][] straight() {
        double[][] place = new double[2][31];
        for (int t = 1; t <= 30; t++) {
            place[1][t] = place[1][t - 1] + 0.2;
        }
        return place;
    }

    private static double early(double turnedAround) {
        double[] yaws = new double[30];
        int[] keys = new int[30];
        yaws[2] = 45.0;
        keys[2] = FastMovement.JUMP;
        double[][] came = new double[2][8];
        double way = Math.toRadians(turnedAround);
        for (int t = 0; t < 8; t++) {
            came[0][t] = 0.2 * (8 - t) * Math.sin(way);
            came[1][t] = -0.2 * (8 - t) * Math.cos(way);
        }
        return RouteStyle.near(0.0, 0.0, yaws, keys, straight(), null, null, Double.isNaN(turnedAround) ? null : came);
    }

    private static double flicked(double bends, double[] bent) {
        double[] yaws = new double[30];
        int[] keys = new int[30];
        yaws[14] = 45.0;
        keys[14] = FastMovement.JUMP;
        double[][] place = new double[2][31];
        for (int t = 1; t <= 30; t++) {
            double way = t <= 14 ? 0.0 : Math.toRadians(bends);
            place[0][t] = place[0][t - 1] - 0.2 * Math.sin(way);
            place[1][t] = place[1][t - 1] + 0.2 * Math.cos(way);
        }
        return RouteStyle.near(0.0, 0.0, yaws, keys, place, bent, null, null);
    }
}
