package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.RowsStretches.Stretch;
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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class RowsStretchesTest {

    private static final int TICKS = 600;

    private final FastWorld world = ArrayWorldAccess.floor(60);
    private final RowsStretches stretches = new RowsStretches((stretch, sharers) -> null);

    @Test
    public void everyTickOfALongRouteLiesInAStretch() {
        List<Stretch> all = stretches.looks(jumps(TICKS, 0));
        int reached = 0;
        for (Stretch stretch : all) {
            assertTrue(stretch.place().from <= reached);
            assertTrue(stretch.place().to > reached);
            reached = stretch.place().to;
        }
        assertEquals(TICKS, reached);
        assertNull(all.get(all.size() - 1).last);
    }

    @Test
    public void aStretchThatAGainDidNotTouchGoesOnWhereItWas() {
        List<Stretch> before = stretches.looks(jumps(TICKS, 0));
        Played changed = jumps(TICKS, 300);
        List<Stretch> after = stretches.looks(changed);
        for (Stretch stretch : before) {
            if (stretch.last != null && stretch.place().to <= 300) {
                assertTrue(after.contains(stretch));
                assertSame(changed, stretch.place().way);
            } else {
                assertTrue(!after.contains(stretch));
            }
        }
        assertNotNull(after.get(after.size() - 1).part());
    }

    @Test
    public void aStretchStaysWhenTheRouteOnlyMovesByAHair() {
        List<Stretch> before = stretches.looks(jumps(TICKS, 0));
        Played moved = jumps(TICKS, 0, 1.0e-4);
        assertEquals(before, stretches.looks(moved));
        assertSame(moved, before.get(3).place().way);
        for (Stretch stretch : stretches.looks(jumps(TICKS, 0, 0.01))) {
            assertTrue(!before.contains(stretch));
        }
    }

    private Played jumps(int ticks, int turnsFrom) {
        return jumps(ticks, turnsFrom, 0.0);
    }

    private Played jumps(int ticks, int turnsFrom, double aside) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5 + aside, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        FastPlayer start = game.player().copy();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < ticks; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, true);
            row.setKeyActive(InputRow.Key.SPRINT, true);
            row.setKeyActive(InputRow.Key.JUMP, true);
            row.setYaw(turnsFrom > 0 && i >= turnsFrom ? 9.0f : 5.0f + i % 7);
            rows.add(row);
        }
        return RouteRows.play(rows, start, new FastWorld[] {world});
    }
}
