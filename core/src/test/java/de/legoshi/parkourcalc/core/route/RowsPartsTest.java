package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowsPartsTest {

    private static final int LEG = 39;
    private static final int CLICK = 2 * LEG;
    private static final double NEAR = 0.01;

    private static FastPlayer standing(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
    }

    private static InputRow row(float turn, boolean jumps) {
        InputRow row = new InputRow();
        row.setKeyActive(InputRow.Key.W, true);
        row.setKeyActive(InputRow.Key.SPRINT, true);
        row.setKeyActive(InputRow.Key.JUMP, jumps);
        if (turn != 0.0F) row.setYaw(turn);
        return row;
    }

    @Test
    public void bothSidesOfAClickGetShorterAndTheClickKeepsItsPlace() {
        FastWorld[] worlds = {new FastWorld(-22, -4, -12, 22, 10, 80)};
        ArrayWorldAccess.fill(worlds[0], -20, -1, -10, 20, 0, 78);
        FastPlayer start = standing(worlds[0]);
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 4 * LEG; i++) {
            int at = i % LEG;
            rows.add(row(at == 0 ? -60.0F : at == 12 ? 120.0F : at == 25 ? -60.0F : 0.0F, at % 13 == 0));
        }
        Played way = RouteRows.play(rows, start, worlds);
        FastPlayer end = way.end();
        assertTrue(end.onGround);
        FastPlayer pressing = way.states[CLICK];
        int[][] now = {{rows.size(), CLICK}};
        long until = System.nanoTime() + 5_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(end.posX, end.posY, end.posZ, 0.3), 2, () -> now[0][0], () -> System.nanoTime() > until, Thread::new);
        new RowsParts(new RowsParts.Whole(rows, start, new int[]{CLICK}, worlds), task.goal, (keys, yaws, clicks) -> {
            Played next = new Played(keys, yaws, start, worlds[0]);
            FastPlayer click = next.states[clicks[0]];
            assertTrue(keys.length < now[0][0]);
            assertEquals(pressing.posX, click.posX, NEAR);
            assertEquals(pressing.posZ, click.posZ, NEAR);
            assertEquals(end.posX, next.end().posX, 0.3);
            assertEquals(end.posZ, next.end().posZ, 0.3);
            now[0] = new int[]{keys.length, clicks[0]};
            List<InputRow> out = new ArrayList<InputRow>();
            for (int i = 0; i < keys.length; i++) {
                float facing = i == 0 ? start.yaw : yaws[i - 1];
                InputRow one = new InputRow();
                RouteRows.press(one, keys[i]);
                one.setYaw(yaws[i] - facing);
                out.add(one);
            }
            return new RowsParts.Whole(out, start, clicks, worlds);
        }, () -> null).shorten(task);
        assertTrue("click still at " + now[0][1], now[0][1] < CLICK);
        assertTrue("still " + now[0][0], now[0][0] - now[0][1] < rows.size() - CLICK);
    }
}
