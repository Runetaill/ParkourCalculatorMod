package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.SlowSolverTests;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.TickState;
import de.legoshi.parkourcalc.core.ui.InputRow;
import de.legoshi.parkourcalc.core.anglesolver.Medium;
import de.legoshi.parkourcalc.core.route.RouteSpan.Run;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.List;
import java.util.concurrent.locks.LockSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@Category(SlowSolverTests.class)
public class RouteSweepTest extends RouteBench {

    private static final int ROWS = 170;
    private static final int CLICK = 90;

    private boolean lastLandingBreaks;
    private boolean wet;

    @Override
    public TickState stateAt(int row) {
        TickState at = super.stateAt(row);
        if (!wet || at == null || row < 30 || row > 36) return at;
        return new TickState(at.position, at.onGround, false, false, at.yaw, null, at.velocity, false, Double.NaN, false, Float.NaN, Float.NaN, Medium.WATER, Double.NaN, 0);
    }

    @Override
    public void simulateTo(int row) {
        super.simulateTo(row);
        if (lastLandingBreaks) floatsAtTheEnd = false;
    }

    /** Rounds on the floor with a shaking camera: several full turns, slack everywhere, one click. */
    private void rounds() {
        search.setPlaceAt(row -> row > inputs.size() ? null : stateAt(row).position);
        inputs.clear();
        for (int i = 0; i < ROWS; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, true);
            row.setKeyActive(InputRow.Key.JUMP, i % 40 > 15);
            row.setYaw(8.0F + (i % 2 == 0 ? 24.0F : -24.0F));
            inputs.getRows().add(row);
        }
        inputs.get(CLICK).setKeyActive(InputRow.Key.RIGHT_CLICK, true);
        settings.routeBudgetMs = 5000;
        settings.routeSweepSeconds = settings.routeSweepSmoothSeconds = 12;
        settings.routeSweepTicks = 40;
    }

    private void sweepToTheEnd(Run... stages) {
        now += 10 * SECOND;
        keys.sweep(stages);
        assertTrue(lastSaid(), keys.isBusy());
        long late = System.currentTimeMillis() + 60_000L;
        while (keys.sweep().isRunning() && System.currentTimeMillis() < late) {
            search.poll();
            keys.poll();
            LockSupport.parkNanos(1_000_000L);
        }
        assertFalse(keys.sweep().isRunning());
        assertFalse(search.isBusy());
    }

    private static void assertSame(TickState was, TickState now) {
        assertSame(was, now, 1.0e-4);
    }

    private static void assertSame(TickState was, TickState now, double within) {
        assertEquals(was.position.x, now.position.x, within);
        assertEquals(was.position.z, now.position.z, within);
        assertEquals("the angle keeps its full turns", was.yaw, now.yaw, 0.01);
    }

    private int clicked() {
        int at = -1;
        for (int i = 0; i < inputs.size(); i++) {
            if (!inputs.get(i).isKeyActive(InputRow.Key.RIGHT_CLICK)) continue;
            assertEquals("one click", -1, at);
            at = i;
        }
        return at;
    }

    private double turns() {
        double all = 0.0;
        for (int i = 0; i < inputs.size(); i++) all += Math.abs(stateAt(i + 1).yaw - stateAt(i).yaw);
        return all;
    }

    @Test
    public void smoothGloballyKeepsTheTicksTheClickAndTheAngles() {
        rounds();
        InputRow clickRow = inputs.get(CLICK).copy();
        TickState click = stateAt(CLICK);
        TickState after = stateAt(CLICK + 1);
        double turns = turns();
        sweepToTheEnd(Run.SMOOTH);
        assertEquals(ROWS, inputs.size());
        assertEquals(CLICK, clicked());
        assertTrue("the click row is untouched", RouteRows.same(clickRow, inputs.get(CLICK)));
        assertSame(click, stateAt(CLICK));
        assertSame(after, stateAt(CLICK + 1));
        assertTrue(box(), turns() < 0.8 * turns);
        assertEquals("one undo step", 1, stored);
    }

    @Test
    public void improveGloballyTakesTicksOutAndArrivesAtTheClickTheSameWay() {
        rounds();
        InputRow clickRow = inputs.get(CLICK).copy();
        TickState click = stateAt(CLICK);
        sweepToTheEnd(Run.IMPROVE);
        assertTrue(box(), inputs.size() < ROWS);
        assertSame(click, stateAt(clicked()));
        assertTrue("the click row is untouched", RouteRows.same(clickRow, inputs.get(clicked())));
        assertEquals("one undo step", 1, stored);
    }

    @Test
    public void aWindowWhoseRowsBehindCannotBeReadIsLeftOut() {
        rounds();
        search.setPlaceAt(row -> null);
        List<InputRow> before = RouteRows.copies(inputs.getRows().subList(0, CLICK));
        sweepToTheEnd(Run.IMPROVE);
        for (int i = 0; i < CLICK; i++) assertTrue("row " + i, RouteRows.same(before.get(i), inputs.get(i)));
    }

    @Test
    public void aWindowTakenBackLeavesRowsAndConstraintsAsTheyWere() {
        rounds();
        state.tickConstraints(10).getConstraints().add(x(1.0));
        List<InputRow> before = RouteRows.copies(inputs.getRows());
        span.sweeps(Run.IMPROVE, 0, 40, 3 * SECOND);
        ArrayWorldAccess.untilDone(search);
        assertTrue(search.failure(), search.foundTicks() > 0);
        assertTrue(inputs.size() < ROWS);
        search.takeBack();
        assertEquals(ROWS, inputs.size());
        for (int i = 0; i < ROWS; i++) assertTrue("row " + i, RouteRows.same(before.get(i), inputs.get(i)));
        assertEquals(1, state.tickConstraints(10).getConstraints().size());
    }

    @Test
    public void rowsWaitingForAClickedBlockStayWhenTicksGoAway() {
        rounds();
        inputs.getBlockOverrides().add(new BlockOverride(CLICK + 1, CLICK + 30, 5, 0, 5, "minecraft:stone", "minecraft:air"));
        boolean[] timed = search.fixedRows(true);
        boolean[] clicks = search.fixedRows(false);
        for (int i = 0; i < ROWS; i++) {
            assertEquals("click " + i, i == CLICK, clicks[i]);
            assertEquals("timer " + i, i >= CLICK && i <= CLICK + 30, timed[i]);
        }
    }

    @Test
    public void stopKeepsTheWindowsThatWereDone() {
        rounds();
        span.setSpan(3, 20);
        now += 10 * SECOND;
        keys.sweep(Run.SMOOTH);
        now += 10 * SECOND;
        keys.press();
        assertTrue(keys.isStopping());
        long late = System.currentTimeMillis() + 20_000L;
        while (keys.sweep().isRunning() && System.currentTimeMillis() < late) {
            search.poll();
            keys.poll();
        }
        assertFalse(search.isBusy());
        assertTrue(box(), box().contains("Stopped"));
        assertEquals(3, span.start());
        assertEquals(20, span.end());
    }

    @Test
    public void anEditEndsTheSweep() {
        rounds();
        now += 10 * SECOND;
        keys.sweep(Run.SMOOTH);
        inputs.getRows().add(new InputRow());
        search.poll();
        keys.poll();
        assertFalse(keys.sweep().isRunning());
        assertTrue(box(), box().contains("the TAS changed"));
    }

    @Test
    public void smoothOnASpanKeepsItsTicks() {
        rounds();
        TickState behind = stateAt(CLICK);
        span.setSpan(0, 40);
        double turns = turns();
        now += 10 * SECOND;
        keys.click(Run.SMOOTH);
        untilDone();
        assertEquals(ROWS, inputs.size());
        assertTrue(box(), box().startsWith("Smoothed · "));
        assertTrue(turns() < turns);
        assertSame(behind, stateAt(CLICK), 2.0e-3);
    }

    @Test
    public void anEndInTheAirMovesToTheGround() {
        rounds();
        int air = 20;
        while (stateAt(air).onGround) air++;
        air += 2;
        assertFalse(stateAt(air).onGround);
        span.setSpan(0, air);
        span.begin(Run.IMPROVE);
        assertTrue(box(), search.isRunning());
        assertTrue(stateAt(span.end()).onGround);
        assertTrue(said.toString(), said.toString().contains("T" + (air + 1) + " is in the air · End is now T" + (span.end() + 1)));
        search.cancel();
        untilDone();
    }

    @Test
    public void smoothKeepsThePitchOfTheRows() {
        rounds();
        for (int i = 0; i < 40; i++) inputs.get(i).setPitch(0.5F);
        span.setSpan(0, 40);
        now += 10 * SECOND;
        keys.click(Run.SMOOTH);
        untilDone();
        List<InputRow> rows = inputs.getRows();
        for (int i = 0; i < 40; i++) assertEquals("row " + i, 0.5F, rows.get(i).getPitch(), 0.0F);
    }

    @Test
    public void aWindowThatChangesALaterLandingIsUndone() {
        rounds();
        List<InputRow> before = RouteRows.copies(inputs.getRows());
        settings.routeSweepTicks = 80;
        settings.routeSweepSmoothSeconds = 6;
        now += 10 * SECOND;
        keys.sweep(Run.SMOOTH);
        lastLandingBreaks = true;
        floatsAtTheEnd = true;
        long late = System.currentTimeMillis() + 40_000L;
        while (keys.sweep().isRunning() && System.currentTimeMillis() < late) {
            search.poll();
            keys.poll();
            floatsAtTheEnd = true;
        }
        assertTrue(box(), box().contains("Undone") && box().contains("Nothing smoother found"));
        for (int i = 0; i < ROWS; i++) assertTrue("row " + i, RouteRows.same(before.get(i), inputs.get(i)));
    }

    @Test
    public void improveThenSmoothRunsBothForTheirOwnTime() {
        rounds();
        InputRow clickRow = inputs.get(CLICK).copy();
        TickState click = stateAt(CLICK);
        settings.routeSweepSeconds = 10;
        settings.routeSweepSmoothSeconds = 14;
        sweepToTheEnd(Run.IMPROVE, Run.SMOOTH);
        assertTrue(box(), inputs.size() < ROWS);
        assertTrue(box(), box().contains("fewer, smoothed"));
        assertSame(click, stateAt(clicked()));
        assertTrue("the click row is untouched", RouteRows.same(clickRow, inputs.get(clicked())));
        assertEquals("one undo step", 1, stored);
    }

    @Test
    public void waterGetsACloseUpInTheSweep() {
        rounds();
        wet = true;
        TickState click = stateAt(CLICK);
        now += 10 * SECOND;
        keys.sweep(Run.IMPROVE);
        boolean closeUp = false;
        long late = System.currentTimeMillis() + 60_000L;
        while (keys.sweep().isRunning() && System.currentTimeMillis() < late) {
            search.poll();
            keys.poll();
            if (!closeUp && keys.sweep().isRunning()) closeUp = box().contains("close-up");
            LockSupport.parkNanos(1_000_000L);
        }
        assertFalse(keys.sweep().isRunning());
        assertTrue(closeUp);
        assertSame(click, stateAt(clicked()));
    }
}
