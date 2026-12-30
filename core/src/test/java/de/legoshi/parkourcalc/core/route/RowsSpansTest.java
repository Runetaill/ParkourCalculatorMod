package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class RowsSpansTest {

    private static final int TICKS = 60;
    private static final int ASKS = 6;

    private final FastWorld[] worlds = {ArrayWorldAccess.floor(40)};

    private Played run() {
        FastSimulator game = new FastSimulator(Movement189.on(worlds[0]));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < TICKS; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, true);
            row.setKeyActive(InputRow.Key.SPRINT, true);
            row.setKeyActive(InputRow.Key.JUMP, i % 13 == 0);
            rows.add(row);
        }
        FastPlayer start = game.player().copy();
        return RouteRows.play(rows, start, worlds);
    }

    private static List<RowsSpans.Span> asks(RowsSpans spans, Played way) {
        List<RowsSpans.Span> out = new ArrayList<RowsSpans.Span>();
        for (int i = 0; i < ASKS; i++) {
            RowsSpans.Span span = spans.next(way);
            assertNotNull(span);
            out.add(span);
            spans.ends(span, false, Collections.<RowsCut.Arrival>emptyList(), 0);
        }
        return out;
    }

    @Test
    public void aSecondRoundGoesOnWhereTheFirstStopped() {
        Played way = run();
        List<RowsSpans.Span> alone = asks(new RowsSpans(worlds), way);
        RowsSpans.Memory memory = new RowsSpans.Memory(true);
        List<RowsSpans.Span> first = asks(new RowsSpans(worlds, memory), way);
        memory.turns();
        List<RowsSpans.Span> second = asks(new RowsSpans(worlds, memory), way);
        for (int i = 0; i < ASKS; i++) {
            assertEquals(alone.get(i).from, first.get(i).from);
            assertEquals(alone.get(i).to, first.get(i).to);
        }
        assertTrue(second.get(0).from != first.get(0).from || second.get(0).to != first.get(0).to || second.get(0).nanos > first.get(0).nanos);
    }

    @Test
    public void anotherWindowOverTheSameRowsKeepsWhatIsKnown() {
        Played way = run();
        RowsSpans.Memory memory = new RowsSpans.Memory(true);
        RowsSpans.Span one = new RowsSpans(worlds, memory).next(way);
        RowsSpans before = new RowsSpans(worlds, memory);
        before.next(way);
        RowsSpans after = new RowsSpans(worlds, memory);
        for (RowsSpans.Span span : asks(after, way)) assertTrue(span.known != one.known);
        before.ends(one, false, Collections.<RowsCut.Arrival>emptyList(), 0);
        boolean again = false;
        for (int i = 0; i < 40 * ASKS && !again; i++) {
            RowsSpans.Span span = after.next(way);
            if (span == null) break;
            again = span.known == one.known;
            after.ends(span, false, Collections.<RowsCut.Arrival>emptyList(), 0);
        }
        assertTrue(again);
    }
}
