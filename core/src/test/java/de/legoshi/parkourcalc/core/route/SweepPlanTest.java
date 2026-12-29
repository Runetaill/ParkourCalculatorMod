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

    @Test
    public void waterGetsATightWindowOfItsOwn() {
        water = row -> row >= 200 && row < 210;
        ground = row -> row % HOP == 0 && !water.test(row);
        int tight = 0;
        boolean[] covered = new boolean[last + 1];
        for (Part part : parts()) {
            for (int row = part.first; row < part.end; row++) covered[row] = true;
            if (part.end <= 200 || part.first >= 210) continue;
            tight++;
            assertTrue(part.first + " to " + part.end, part.first >= 180 && part.end >= 210 && part.end - part.first <= 40);
        }
        assertEquals("one window has the water", 1, tight);
        for (int row = 0; row < last - 40; row++) assertTrue("row " + row, covered[row]);
    }

    @Test
    public void aLongSwimIsCutIntoShortWindows() {
        water = row -> row >= 100 && row < 300;
        for (Part part : parts()) if (part.end > 100 && part.first < 300) assertTrue(part.first + " to " + part.end, part.end - part.first <= 50);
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
