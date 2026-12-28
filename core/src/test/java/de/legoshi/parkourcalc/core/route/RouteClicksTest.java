package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RouteClicksTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind HATCH = BlockKind.of("minecraft:trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1});
    private static final int TICKS = 101;
    private static final int CLICK = 1;
    private static final float PITCH = -40.0F;
    private static final double HALF = 0.3;
    private static final double ROOM = 1.0e-5;

    @Test
    public void improveWithClicksTakesOverAWayWithABigTurn() {
        double reached = played(floor(60), 0.5).states[TICKS - 1].posZ - HALF;
        int edge = (int) Math.ceil(reached);
        FastWorld world = floor(edge);
        double start = 0.5 + edge - ROOM - reached;
        FastPlayer end = played(world, start).end();
        assertTrue(end.onGround);

        RouteAsk ask = new RouteAsk();
        ask.presses = true;
        ask.alone = true;
        ask.threads = 2;
        ask.budget = 4_000_000_000L;
        ask.template = new InputRow();
        ask.start = state(start);
        ask.old = rows();
        ask.most = TICKS - 1;
        ask.surface = end.posY;
        ask.goal = Arrays.asList(Constraint.range(Constraint.Field.X, end.posX - HALF, end.posX + HALF, true, true),
                Constraint.range(Constraint.Field.Z, end.posZ - HALF, end.posZ + HALF, true, true));
        ask.blocks = new ArrayList<BlockOverride>();
        RouteJob.Worlds worlds = new RouteJob.Worlds();
        worlds.search = new RouteWorld(world);
        List<RouteAsk.Route> found = new ArrayList<RouteAsk.Route>();
        new RouteJob(ask, worlds, new RouteJob.Told() {
            @Override
            public void route(RouteAsk.Route route) {
                found.add(route);
            }

            @Override
            public void progress(RouteAsk.Progress progress) {
            }

            @Override
            public void sight(RouteSight sight) {
            }
        }).run();
        assertFalse(found.isEmpty());
        assertArrayEquals(new int[]{CLICK}, found.get(0).clicks);
        assertTrue(found.get(0).ticks() < TICKS);
    }

    private static RouteAsk.State state(double start) {
        return RouteAsk.State.stands(new Vec3dCore(0.5, 1.0, start), -1120.0f);
    }

    private static RouteRows.Played played(FastWorld world, double start) {
        return RouteRows.play(rows(), state(start).player(world, new InputRow()), new FastWorld[]{world});
    }

    private static List<InputRow> rows() {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < TICKS; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, true);
            row.setKeyActive(InputRow.Key.SPRINT, true);
            row.setKeyActive(InputRow.Key.RIGHT_CLICK, i == CLICK);
            row.setYawLocked(true);
            row.setYaw((i < 10 ? -1125.0f : -45.0f) + 30.0f * (float) StrictMath.sin(i / 9.0));
            row.setPitchLocked(true);
            row.setPitch(PITCH);
            rows.add(row);
        }
        return rows;
    }

    private static FastWorld floor(int edge) {
        FastWorld world = new FastWorld(-10, 0, -10, 70, 10, 70);
        for (int x = -10; x <= 70; x++) {
            for (int z = -10; z < edge; z++) world.set(x, 0, z, STONE);
        }
        world.set(1, 4, 1, HATCH);
        world.set(2, 4, 1, HATCH);
        world.set(1, 4, 2, HATCH);
        world.set(2, 4, 2, HATCH);
        return world;
    }
}
