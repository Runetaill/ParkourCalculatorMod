package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowsSpansTest {

    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final int TICKS = 60;
    private static final int JUMP = 14;
    private static final int ASKS = 2000;

    private static RouteRows.Played way(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < TICKS; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, true);
            row.setKeyActive(InputRow.Key.SPRINT, true);
            row.setKeyActive(InputRow.Key.JUMP, i % JUMP == 0);
            rows.add(row);
        }
        return RouteRows.play(rows, game.player().copy(), new FastWorld[]{world});
    }

    @Test
    public void aStretchThroughWaterIsAskedFromTheRandomRunsFirst() {
        FastWorld world = new FastWorld(-22, -4, -12, 22, 10, 80);
        ArrayWorldAccess.fill(world, -20, -1, -10, 20, 0, 78);
        for (int x = -20; x < 20; x++) {
            world.set(x, 0, 6, WATER);
            world.set(x, 0, 7, WATER);
        }
        RouteRows.Played way = way(world);
        RowsSpans spans = new RowsSpans(new FastWorld[]{world});
        Map<List<Integer>, Boolean> first = new HashMap<List<Integer>, Boolean>();
        int asks = 0;
        Set<List<Integer>> wild = new HashSet<List<Integer>>();
        for (RowsSpans.Span span = spans.next(way); span != null && asks++ < ASKS; span = spans.next(way)) {
            List<Integer> name = Arrays.asList(span.from, span.to);
            first.putIfAbsent(name, span.isWild());
            if (span.isWild()) wild.add(name);
            spans.ends(span, false, Collections.<RowsCut.Arrival>emptyList(), 0);
        }
        int wet = 0;
        for (List<Integer> name : wild) {
            boolean water = Arrays.stream(way.states, name.get(0), name.get(1)).anyMatch(p -> p.inWater);
            assertEquals(name + " through water " + water, water, first.get(name));
            wet += water ? 1 : 0;
        }
        assertTrue(wet + " of " + wild.size(), wet > 0 && wet < wild.size());
    }
}
