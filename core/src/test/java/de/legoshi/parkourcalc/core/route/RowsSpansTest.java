package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RowsSpansTest {

    private static final int TICKS = 150;
    private static final int LONG = 20;
    private static final long PLANNED_NANOS = 3_000_000_000L;

    private final FastWorld[] worlds = {floor()};
    private final RouteRows.Played way = jumps(worlds[0]);

    @Test
    public void anEarlyLandingThatNeverFitsLeavesMostOfTheTimeToTheRest() {
        RowsSpans spans = new RowsSpans(worlds);
        spans.keepsEnd = true;
        long all = 0L;
        long behind = 0L;
        while (all < PLANNED_NANOS) {
            RowsSpans.Span span = spans.next(way);
            all += span.nanos;
            behind += span.lead == null ? 0L : span.nanos;
            spans.ends(span, false, span.lead == null && behind == 0L && span.to - span.from > LONG ? early(way, span) : Collections.<RowsCut.Arrival>emptyList(), 0);
        }
        assertTrue(behind > 0L);
        assertTrue(behind + " of " + all, behind < all / 2);
    }

    @Test
    public void theNextRoundGoesOnWhereTheLastOneStopped() {
        Map<List<Object>, RowsSpans.Known> known = new ConcurrentHashMap<List<Object>, RowsSpans.Known>();
        Set<List<Object>> first = asked(known);
        Set<List<Object>> second = asked(known);
        assertFalse(first.isEmpty());
        assertFalse(second.isEmpty());
        assertTrue(Collections.disjoint(first, second));
    }

    private Set<List<Object>> asked(Map<List<Object>, RowsSpans.Known> known) {
        RowsSpans spans = new RowsSpans(worlds);
        spans.keepsEnd = true;
        spans.knows(known);
        Set<List<Object>> out = new HashSet<List<Object>>();
        for (long all = 0L; all < PLANNED_NANOS; ) {
            RowsSpans.Span span = spans.next(way);
            all += span.nanos;
            if (!span.isWild()) out.add(Arrays.<Object>asList(span.from, span.to, span.nanos));
            spans.ends(span, false, Collections.<RowsCut.Arrival>emptyList(), 0);
        }
        spans.closes();
        return out;
    }

    private static FastWorld floor() {
        FastWorld floor = new FastWorld(-12, -4, -12, 82, 12, 12);
        ArrayWorldAccess.fill(floor, -10, -1, -10, 80, 0, 10);
        return floor;
    }

    private static RouteRows.Played jumps(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(-8.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        int[] keys = new int[TICKS];
        Arrays.fill(keys, FastMovement.W | FastMovement.JUMP);
        float[] yaws = new float[TICKS];
        Arrays.fill(yaws, -90.0F);
        return new RouteRows.Played(keys, yaws, game.player().copy(), world);
    }

    private static List<RowsCut.Arrival> early(RouteRows.Played way, RowsSpans.Span span) {
        int ticks = (span.to - span.from) / 2;
        FastPlayer end = way.states[span.to].copy();
        return Collections.singletonList(new RowsCut.Arrival(new int[ticks], new float[ticks], end));
    }
}
