package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.SlowSolverTests;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.render.ConstraintShapes;
import de.legoshi.parkourcalc.core.route.RouteSpan.Run;
import de.legoshi.parkourcalc.core.route.button.ButtonRay;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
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

    private static final int[][] BUTTONS = {{3, 1, 2}, {5, 2, 2}};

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
        assertTrue(box(), box().contains("Tick 22 has a click, so it can't be End. Set End before or after it"));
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

    private int[] seenAt(int row) {
        FastPlayer p = new FastPlayer();
        TickState at = stateAt(row);
        Movement189.on(world).setPosition(p, at.position.x, at.position.y, at.position.z);
        int[] seen = null;
        for (int[] button : BUTTONS) {
            boolean hits = ButtonRay.hits(world, p, stateAt(row + 1).yaw, RouteRows.pitchAfter(0.0, inputs.getRows().subList(0, row + 1)), button);
            seen = hits && ButtonRay.hits(world, p, at.yaw, RouteRows.pitchAfter(0.0, inputs.getRows().subList(0, row + 1)), button) ? button : seen;
        }
        return seen;
    }

    private void clickAt(int row, int[] button) {
        TickState at = stateAt(row);
        double x = button[0] + 0.5 - at.position.x;
        double z = button[2] + 0.94 - at.position.z;
        double y = button[1] + 0.5 - at.position.y - 1.62;
        InputRow before = inputs.get(row - 1);
        float yaw = (float) Math.toDegrees(Math.atan2(-x, z));
        before.setYaw((before.getYaw() == null ? 0f : before.getYaw()) + yaw - at.yaw);
        inputs.get(row).setYaw(null);
        inputs.get(row).setPitchLocked(true);
        inputs.get(row).setPitch((float) -Math.toDegrees(Math.atan2(y, Math.hypot(x, z))));
        inputs.get(row).setKeyActive(InputRow.Key.RIGHT_CLICK, true);
        InputRow next = inputs.get(row + 1);
        next.setYaw((next.getYaw() == null ? 0f : next.getYaw()) + at.yaw - yaw);
    }

    @Test
    public void smoothKeepsEveryClickOnItsButton() {
        for (int[] at : BUTTONS) {
            ArrayWorldAccess.fill(world, at[0], at[1], at[2] + 1, at[0] + 1, at[1] + 1, at[2] + 2);
            world.set(at[0], at[1], at[2], BlockKind.of("minecraft:stone_button", 4, 0.6F, new double[0]));
        }
        wobble(40);
        walk(60);
        clickAt(9, BUTTONS[0]);
        clickAt(18, BUTTONS[1]);
        inputs.getBlockOverrides().add(new BlockOverride(10, 29, 9, 5, 0, "minecraft:iron_trapdoor[facing=west,half=top,open=true]", "minecraft:iron_trapdoor[facing=west,half=top,open=false]"));
        List<BlockOverride> blocks = new ArrayList<BlockOverride>(inputs.getBlockOverrides().all());
        assertArrayEquals(BUTTONS[0], seenAt(9));
        assertArrayEquals(BUTTONS[1], seenAt(18));
        double before = turning(2, 30);
        List<Vec3dCore> places = new ArrayList<Vec3dCore>();
        for (int i = 0; i <= 60; i++) places.add(stateAt(i).position);
        span.setSpan(2, 30);
        span.setBudgetMs(10000);
        click(Run.SMOOTH);
        assertTrue(box(), search.isRunning());
        untilDone();
        assertTrue(box(), box().startsWith("Smoothed · 28 ticks"));
        assertTrue(before + " to " + turning(2, 30), turning(2, 30) < 0.8 * before);
        for (int row = 0; row < 60; row++) assertEquals("row " + row, row == 9 || row == 18, inputs.get(row).isKeyActive(InputRow.Key.RIGHT_CLICK));
        assertArrayEquals(BUTTONS[0], seenAt(9));
        assertArrayEquals(BUTTONS[1], seenAt(18));
        assertEquals(blocks, inputs.getBlockOverrides().all());
        for (int i = 30 + search.shown().back; i <= 60; i++) {
            assertEquals("tick " + i + " after " + box(), places.get(i).x, stateAt(i).position.x, 0.005);
            assertEquals("tick " + i + " after " + box(), places.get(i).z, stateAt(i).position.z, 0.005);
        }
    }

    @Test
    public void smoothRefusesAClickThatHitsNoBlock() {
        wobble(24);
        walk(40);
        inputs.get(9).setKeyActive(InputRow.Key.RIGHT_CLICK, true);
        List<InputRow> rows = RouteRows.copies(inputs.getRows());
        span.setSpan(2, 20);
        click(Run.SMOOTH);
        untilDone();
        assertTrue(box(), box().contains("Tick 10 clicks no block"));
        for (int i = 0; i < rows.size(); i++) assertTrue("row " + i, RouteRows.same(rows.get(i), inputs.get(i)));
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
    public void theFirstGainOfAPressHasToBeOneYouCanSee() {
        assertFalse(RouteJob.isCalmer(74.70, 74.75, 80, true));
        assertTrue(RouteJob.isCalmer(74.70, 74.75, 80, false));
        assertFalse(RouteJob.isCalmer(74.75, 74.75, 80, false));
        assertTrue(RouteJob.isCalmer(64.9, 74.75, 80, true));
        assertFalse(RouteJob.isCalmer(214.4, 216.2, 80, true));
        assertTrue(RouteJob.isCalmer(214.4, 216.2, 389, true));
        assertFalse(RouteJob.isCalmer(216.1, 216.2, 389, true));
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
        assertTrue(keys.status(), keys.status().matches("Trying jumps [0-9]+s · closest [0-9.]+b|Searching blocks [0-9]+s · [0-9]+ blocks? reached( · a jump keeps failing| · no known way, trying other jumps)?"));
        assertTrue(keys.panel().clock, keys.panel().clock.endsWith(" / 4s"));
        untilDone();
        double took = (System.nanoTime() - began) / 1.0e9;
        assertTrue(took + " s", took < 8.0);
        assertTrue(box(), box().matches("(?s)No route found\n(Reached: [0-9]+ blocks?\n)?Closest: [0-9.]+b from the goal\nLast gain: [0-9]+s ago\nRuntime: .*"));
        assertNotNull(span.endHint());
        assertEquals(Run.SEARCH, span.primary());
    }

    @Test
    public void aFailedSearchSaysThatClicksAreOffWhereSomethingCanBeClicked() {
        settings.routeBudgetMs = 1500;
        world.set(3, 1, 8, BlockKind.of("minecraft:trapdoor", 0, 0.6F, new double[]{0.0, 0.0, 0.0, 1.0, 0.1875, 1.0}));
        markOutOfReach();
        for (boolean clicks : new boolean[]{false, true}) {
            span.setPressesButtons(clicks);
            click(Run.SEARCH);
            untilDone();
            assertTrue(box(), box().startsWith("No route found\n"));
            assertEquals(box(), !clicks, box().contains("Clicks is None"));
        }
    }

    @Test
    public void aLongRangeGetsAWarningAndTheSameBudget() {
        rows(520);
        span.setSpan(0, 517);
        assertEquals("Ready\n517 ticks now.\nRoute rarely finds anything shorter above 150 ticks.", box());
    }
}
