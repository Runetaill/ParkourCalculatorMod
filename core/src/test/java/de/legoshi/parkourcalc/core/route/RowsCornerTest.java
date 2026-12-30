package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowsCornerTest {

    private static final int RUNS = 12;
    private static final int HANGS = 20;
    private static final int LETS_GO = 30;
    private static final double NEAR = 0.3;

    private static FastWorld ladder() {
        FastWorld world = new FastWorld(-12, -4, -12, 12, 10, 20);
        ArrayWorldAccess.fill(world, -10, -1, -10, 10, 0, 18);
        ArrayWorldAccess.fill(world, -10, 0, 5, 10, 5, 6);
        for (int y = 0; y < 5; y++) world.set(0, y, 4, BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1}));
        return world;
    }

    private static Played hanging(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < RUNS + HANGS + LETS_GO; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, i < RUNS);
            row.setKeyActive(InputRow.Key.SPRINT, i < RUNS);
            row.setKeyActive(InputRow.Key.JUMP, i == 0);
            row.setKeyActive(InputRow.Key.SNEAK, i >= RUNS && i < RUNS + HANGS);
            rows.add(row);
        }
        return RouteRows.play(rows, game.player().copy(), new FastWorld[]{world});
    }

    @Test
    public void aStopOnALadderIsFoundOnce() {
        FastWorld world = ladder();
        Played way = hanging(world);
        List<RowsCorner.Span> spans = RowsCorner.spans(way, new FastWorld[]{world});
        assertEquals(1, spans.size());
        assertTrue(spans.get(0).still);
        assertTrue(way.states[spans.get(0).to].onGround);
        assertTrue("to " + spans.get(0).to, spans.get(0).to >= RUNS + HANGS);
    }

    @Test
    public void aStopOnALadderIsLeftSooner() {
        FastWorld world = ladder();
        Played way = hanging(world);
        RowsCorner.Span span = RowsCorner.spans(way, new FastWorld[]{world}).get(0);
        FastPlayer land = way.states[span.to];
        Played part = new Played(Arrays.copyOf(way.keys, span.to), Arrays.copyOf(way.yaws, span.to), way.states[0], world);
        Played[] best = {part};
        long until = System.nanoTime() + 20_000_000_000L;
        new RowsCorner(world, () -> best[0], () -> best[0].keys.length < span.to - HANGS / 2 || System.nanoTime() > until, (keys, yaws) -> {
            if (keys.length >= best[0].keys.length) return false;
            best[0] = new Played(keys, yaws, way.states[0], world);
            return true;
        }).turns(span);
        FastPlayer end = best[0].end();
        assertTrue("still " + best[0].keys.length + " of " + span.to, best[0].keys.length < span.to - HANGS / 2);
        assertTrue(end.isLevelWith(land));
        assertEquals(land.posX, end.posX, NEAR);
        assertEquals(land.posZ, end.posZ, NEAR);
    }

    @Test
    public void aLandingIsFoundAgainAfterTheRowsBeforeItGotShorter() {
        FastWorld world = ladder();
        Played way = hanging(world);
        int to = RowsCorner.spans(way, new FastWorld[]{world}).get(0).to;
        assertEquals(to, RowsCorner.land(way.states, 0, way.states[to]));
        FastPlayer elsewhere = way.states[to].copy();
        elsewhere.posX += 2.0;
        assertEquals(-1, RowsCorner.land(way.states, 0, elsewhere));
    }
}
