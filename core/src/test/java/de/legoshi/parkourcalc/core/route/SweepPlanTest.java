package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.Medium;
import de.legoshi.parkourcalc.core.route.SweepPlan.Part;
import de.legoshi.parkourcalc.core.sim.TickState;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntPredicate;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SweepPlanTest {

    private static final int HOP = 12;

    private final int last = 400;
    private final boolean[] clicks = new boolean[last + 1];
    private IntPredicate ground = row -> row % HOP == 0;
    private IntPredicate wall = row -> false;
    private int otherStretch = -1;
    private IntPredicate water = row -> false;

    private SweepPlan plan() {
        return new SweepPlan(new SweepPlan.Rows() {
            @Override
            public int last() {
                return last;
            }

            @Override
            public TickState stateAt(int row) {
                return new TickState(Vec3dCore.ZERO, ground.test(row), false, wall.test(row), 0.0F, null, new Vec3dCore(wall.test(row) ? 0.0 : 0.2, 0.0, 0.2), false, Double.NaN,
                        false, Float.NaN, Float.NaN, water.test(row) ? Medium.WATER : Medium.NONE, Double.NaN, 0);
            }

            @Override
            public boolean endsAt(int row) {
                return ground.test(row);
            }

            @Override
            public boolean isOtherStretch(int row) {
                return row == otherStretch;
            }
        }, clicks, clicks, 80, 0.5);
    }

    private List<Part> parts() {
        List<Part> out = new ArrayList<Part>();
        SweepPlan plan = plan();
        for (Part part = plan.next(0); part != null; part = plan.next(part.next)) out.add(part);
        assertEquals(out.size(), plan.count(0));
        return out;
    }

    @Test
    public void windowsEndOnTheGroundAndHalfOverlap() {
        List<Part> parts = parts();
        for (int i = 0; i < parts.size(); i++) {
            Part part = parts.get(i);
            assertTrue("window " + i + " ends on the ground", ground.test(part.end));
            boolean closes = i == parts.size() - 1;
            if (!closes) assertEquals(80, part.end - part.first, 20);
            if (i > 0) assertEquals(0.5, (parts.get(i - 1).end - part.first) / (double) (parts.get(i - 1).end - parts.get(i - 1).first), 0.05);
        }
        assertTrue(parts.get(parts.size() - 1).end >= last - 40);
    }

    @Test
    public void noWindowTouchesAClick() {
        clicks[96] = clicks[250] = true;
        for (Part part : parts()) {
            for (int row = part.first; row < part.end; row++) assertFalse("row " + row, clicks[row]);
            assertFalse("End " + part.end, clicks[part.end]);
        }
    }

    @Test
    public void otherEffectsStartAnotherWindow() {
        otherStretch = 133;
        for (Part part : parts()) assertFalse(part.first + " " + part.end, part.first < 133 && part.end > 133);
    }

    @Test
    public void anEndRightBeforeAWallWins() {
        wall = row -> row == 74;
        assertEquals(72, plan().next(0).end);
        wall = row -> row == 86;
        assertEquals(84, plan().next(0).end);
    }

    @Test
    public void anEndRightBeforeAClickLosesToOneWithFreeRowsBehind() {
        clicks[86] = true;
        assertTrue(plan().next(0).end <= 72);
    }

    private static String text(Part part) {
        return part == null ? "none" : part.first + " to " + part.end;
    }

    @Test
    public void waterDoesNotChangeTheWindowsButGetsACloseUpAfterThem() {
        List<Part> dry = parts();
        water = row -> row >= 200 && row < 210;
        SweepPlan plan = plan();
        int count = 0;
        int closeUps = 0;
        int seen = 0;
        int at = 0;
        for (Part part = plan.next(0); part != null; part = plan.next(at)) {
            assertEquals(text(dry.get(count++)), text(part));
            at = part.next;
            Part close = plan.closeUp(seen, at);
            if (close == null) continue;
            closeUps++;
            seen = close.next;
            assertTrue("after the last window that has the water", at >= 210 && part.first < 210);
            assertTrue(text(close), close.first >= 188 && close.first <= 200 && close.end >= 210 && close.end - close.first <= 40);
        }
        assertEquals(1, closeUps);
        assertEquals("the budget counts it", dry.size() + 1, plan.count(0));
    }

    @Test
    public void waterNextToAClickKeepsTheClickOut() {
        water = row -> row >= 200 && row < 210;
        clicks[195] = clicks[230] = true;
        Part close = plan().closeUp(0, last);
        assertEquals("196 to 216", text(close));
    }

    @Test
    public void aLongSwimWithoutGroundGetsNoCloseUp() {
        water = row -> row >= 100 && row < 300;
        ground = row -> row % HOP == 0 && !water.test(row);
        assertNull(plan().closeUp(0, last));
    }

    @Test
    public void aLongSwimWithGroundGetsSeveral() {
        water = row -> row >= 100 && row < 300;
        int count = 0;
        int reached = 0;
        for (Part part = plan().closeUp(0, last); part != null; part = plan().closeUp(part.next, last)) {
            count++;
            reached = part.end;
            assertTrue(text(part), part.end - part.first <= 50);
        }
        assertTrue(count + " up to " + reached, count >= 4 && reached >= 290);
    }

    @Test
    public void aLongFallMakesTheWindowLonger() {
        ground = row -> row == 0 || row == 170 || row == 400;
        assertEquals(170, plan().next(0).end);
    }

    @Test
    public void withoutGroundThereIsNoWindow() {
        ground = row -> false;
        assertNull(plan().next(0));
    }
}
