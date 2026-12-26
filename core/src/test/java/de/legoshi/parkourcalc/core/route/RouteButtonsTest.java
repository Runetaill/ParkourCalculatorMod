package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.SlowSolverTests;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.render.ConstraintShapes;
import de.legoshi.parkourcalc.core.route.RouteSpan.Run;
import de.legoshi.parkourcalc.core.sim.TickState;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import de.legoshi.parkourcalc.core.ui.anglesolver.RouteWindow.Tone;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

@Category(SlowSolverTests.class)
public class RouteButtonsTest extends RouteBench {

    private void wobble(int count) {
        walk(count);
        for (int i = 2; i < count; i++) inputs.get(i).setYaw(i % 2 == 0 ? 24f : -24f);
    }

    private double turning(int from, int to) {
        double sum = 0.0;
        for (int i = from; i < to; i++) sum += Math.abs(stateAt(i + 1).yaw - stateAt(i).yaw);
        return sum;
    }

    private void click(Run run) {
        now += 10 * SECOND;
        keys.click(run);
    }

    private void until(long seconds, java.util.function.BooleanSupplier seen) throws InterruptedException {
        long end = System.nanoTime() + seconds * SECOND;
        while (!seen.getAsBoolean() && System.nanoTime() < end) {
            search.poll();
            keys.poll();
            Thread.sleep(5L);
        }
        assertTrue(seen.getAsBoolean());
    }

    @Test
    public void smoothOnlyCalmsTheTurnsOfTheRows() {
        wobble(24);
        walk(80);
        double before = turning(2, 20);
        List<Vec3dCore> places = new ArrayList<Vec3dCore>();
        for (int i = 0; i < 80; i++) places.add(stateAt(i).position);
        span.setSpan(2, 20);
        span.setBudgetMs(10000);
        click(Run.SMOOTH);
        assertTrue(box(), search.isRunning());
        assertTrue(keys.panel().header, keys.panel().header.equals("Running · Smooth"));
        untilDone();
        assertEquals(box(), Tone.OK, panel().tone);
        assertTrue(box(), box().startsWith("Smoothed · 18 ticks\nTurns: "));
        assertTrue(box(), box().contains("\nBefore: "));
        assertTrue(lastSaid(), lastSaid().equals("Route smoothed · 18 ticks"));
        assertTrue(before + " to " + turning(2, 20), turning(2, 20) < 0.5 * before);
        assertEquals(80, inputs.size());
        assertEquals(20, span.end());
        int back = 20 + search.shown().back;
        for (int i = back; i < 80; i++) {
            TickState at = stateAt(i);
            assertEquals("tick " + i + " after " + box(), places.get(i).x, at.position.x, 0.005);
            assertEquals("tick " + i + " after " + box(), places.get(i).z, at.position.z, 0.005);
            assertTrue(at.onGround);
        }
    }

    @Test
    public void smoothKeepsAClickBehindEndWhereItWas() {
        wobble(24);
        walk(40);
        inputs.get(21).setKeyActive(InputRow.Key.RIGHT_CLICK, true);
        TickState before = stateAt(21);
        span.setSpan(2, 21);
        span.setBudgetMs(10000);
        click(Run.SMOOTH);
        assertFalse(search.isRunning());
        assertTrue(box(), box().contains("Tick 22 has a click"));
        span.setSpan(2, 20);
        click(Run.SMOOTH);
        assertTrue(box(), search.isRunning());
        untilDone();
        assertTrue(box(), box().startsWith("Smoothed · 18 ticks"));
        TickState now = stateAt(21);
        assertEquals(before.position.x, now.position.x, 0.005);
        assertEquals(before.position.z, now.position.z, 0.005);
        assertTrue(inputs.get(21).isKeyActive(InputRow.Key.RIGHT_CLICK));
    }

    @Test
    public void smoothKeepsConstraintsBehindEndThatWereMet() {
        wobble(40);
        walk(60);
        double before = turning(2, 20);
        for (int row = 23; row < 60; row += 4) {
            Vec3dCore place = stateAt(row).position;
            state.tickConstraints(row).getConstraints().add(Constraint.range(Constraint.Field.X, place.x - 1.0e-4, place.x + 1.0e-4, true, true));
            state.tickConstraints(row).getConstraints().add(Constraint.range(Constraint.Field.Z, place.z - 1.0e-4, place.z + 1.0e-4, true, true));
        }
        span.setSpan(2, 20);
        span.setBudgetMs(10000);
        click(Run.SMOOTH);
        assertTrue(box(), search.isRunning());
        untilDone();
        assertTrue(before + " to " + turning(2, 20), turning(2, 20) < before);
        for (int row = 23; row < 60; row += 4) {
            for (Constraint c : state.tickConstraints(row).getConstraints()) assertTrue("tick " + row + " after " + box(), ConstraintShapes.satisfied(c, stateAt(row).position));
        }
    }

    @Test
    public void smoothLeavesRowsAloneThatAreSmoothAlready() {
        walk(30);
        List<InputRow> rows = RouteRows.copies(inputs.getRows());
        span.setSpan(2, 20);
        click(Run.SMOOTH);
        untilDone();
        assertTrue(box(), box().startsWith("Nothing smoother found\nYour 18 ticks are unchanged."));
        assertEquals(rows.size(), inputs.size());
        for (int i = 0; i < rows.size(); i++) assertTrue("row " + i, RouteRows.same(rows.get(i), inputs.get(i)));
    }

    @Test
    public void aStoppedRouteIsSmoothedAfterwards() throws InterruptedException {
        mark(9.0);
        click(Run.SEARCH);
        until(30, () -> search.foundTicks() > 0);
        now += SECOND;
        keys.click(Run.SEARCH);
        untilDone();
        assertTrue(box(), box().startsWith("Route found · ") && box().contains("\nSmoothing: Stopped\n"));
        int ticks = search.foundTicks();
        click(Run.SMOOTH);
        assertTrue(box(), search.isRunning());
        untilDone();
        assertEquals(ticks, span.end() - span.start());
        assertTrue(box(), box().startsWith("Smoothed · ") || box().startsWith("Nothing smoother found"));
    }

    @Test
    public void smoothEndsTheSearchThatHasARoute() throws InterruptedException {
        mark(9.0);
        click(Run.SEARCH);
        now += SECOND;
        assertFalse(keys.can(Run.SMOOTH));
        until(30, () -> keys.can(Run.SMOOTH));
        keys.click(Run.SMOOTH);
        assertTrue(search.isRunning());
        assertFalse("once is enough", keys.can(Run.SMOOTH));
        until(5, () -> !search.isRunning() || span.stage() == RouteSpan.SMOOTH);
        untilDone();
        assertEquals(box(), Tone.OK, panel().tone);
        assertFalse(box(), box().contains("Stopped"));
    }

    private void markOutOfReach() {
        int goal = mark(6.0);
        state.tickConstraints(goal).getConstraints().add(Constraint.range(Constraint.Field.Y, 3.0, 3.0, true, true));
    }

    @Test
    public void theBudgetEndsASearchAndTheBoxSaysHowCloseItGot() throws InterruptedException {
        settings.routeBudgetMs = 4000;
        markOutOfReach();
        long began = System.nanoTime();
        click(Run.SEARCH);
        until(4, () -> search.sight() != null && search.sight().way.length > 3);
        double[] way = search.sight().way;
        assertEquals(0, way.length % 3);
        assertArrayEquals(new double[]{stateAt(2).position.x, stateAt(2).position.y, stateAt(2).position.z}, new double[]{way[0], way[1], way[2]}, 1.0e-3);
        assertTrue(box(), box().matches("Running · Search\nFound: Nothing yet\n(Reached: [0-9]+ blocks?\n)?Closest: [0-9.]+b from the goal\nLast gain: [0-9]+s ago"));
        assertTrue(keys.status(), keys.status().matches("Trying jumps [0-9]+s · closest [0-9.]+b|Searching blocks [0-9]+s · [0-9]+ blocks? reached( · a jump keeps failing)?"));
        assertTrue(keys.panel().clock, keys.panel().clock.endsWith(" / 4s"));
        untilDone();
        double took = (System.nanoTime() - began) / 1.0e9;
        assertTrue(took + " s", took < 8.0);
        assertTrue(box(), box().matches("(?s)No route found\n(Reached: [0-9]+ blocks?\n)?Closest: [0-9.]+b from the goal\nLast gain: [0-9]+s ago\nRuntime: .*"));
        assertNotNull(span.endHint());
        assertEquals(Run.SEARCH, span.primary());
    }

    @Test
    public void aLongRangeGetsAWarningAndTheSameBudget() {
        rows(520);
        span.setSpan(0, 517);
        assertEquals("Ready\n517 ticks now.\nRoute rarely finds anything shorter above 150 ticks.", box());
    }
}
