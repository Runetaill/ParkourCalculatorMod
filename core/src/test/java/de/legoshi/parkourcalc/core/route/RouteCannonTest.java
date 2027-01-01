package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.AngleSolverState;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputData;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteCannonTest {

    private static final double[] WHOLE = {0, 0, 0, 1, 1, 1};
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, WHOLE);
    private static final int CLICK = 10;
    private static final int OUT = 5;
    private static final int[] BUTTON = {1, 1, -2};

    @Test
    public void aSearchThatStartsRightAfterTheClickIsThrownByTheSlime() {
        FastWorld world = world();
        PressedBlocks press = PressedBlocks.findSwitches(world, BUTTON, BUTTON).get(0);
        FastWorld[] still = new FastWorld[60];
        Arrays.fill(still, world);
        RouteAsk ask = new RouteAsk();
        ask.presses = true;
        ask.threads = 2;
        ask.budget = 6_000_000_000L;
        ask.template = new InputRow();
        ask.start = RouteAsk.State.stands(new Vec3dCore(2.4, 1.0, -0.5), -90.0F);
        ask.surface = 1.0;
        ask.goal = Arrays.asList(Constraint.range(Constraint.Field.X, 8.71, 10.29, true, true), Constraint.range(Constraint.Field.Z, -2.29, 1.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0));
        ask.blocks = press.pistons.get(0).rows(-1, press.ticks);
        int last = ask.blocks.stream().mapToInt(o -> o.endTick).filter(tick -> tick != BlockOverride.NO_END).max().orElse(0);
        RouteJob.Worlds worlds = new RouteJob.Worlds();
        worlds.search = new RouteWorld(world);
        worlds.search.changes.add(new ArrayList<FastWorld>());
        worlds.search.changes.add(Collections.singletonList(press.timeline(still, CLICK)[CLICK + OUT + 1]));
        worlds.search.changes.add(Collections.singletonList(world));
        worlds.search.changeAt = new int[RouteAsk.MOST_TICKS];
        Arrays.fill(worlds.search.changeAt, OUT - 1, last, 1);
        Arrays.fill(worlds.search.changeAt, last, RouteAsk.MOST_TICKS, 2);
        List<RouteAsk.Route> found = Collections.synchronizedList(new ArrayList<RouteAsk.Route>());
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
        assertTrue(found.stream().anyMatch(route -> route.clicks.length == 0 && route.ticks() < last));
    }

    @Test
    public void theBlocksOfAClickBeforeStartKeepTheirTicks() {
        InputData inputs = new InputData();
        for (int i = 0; i < 40; i++) inputs.getRows().add(new InputRow());
        inputs.get(CLICK).setKeyActive(InputRow.Key.RIGHT_CLICK, true);
        List<BlockOverride> rows = PressedBlocks.findSwitches(world(), BUTTON, BUTTON).get(0).pistons.get(0).rows(CLICK, 20);
        inputs.getBlockOverrides().replaceAll(rows);
        assertEquals(CLICK + 1 + OUT, rows.get(0).startTick);
        for (int start = CLICK + 1; start < 30; start++) {
            RouteAsk ask = new RouteTas(inputs, new AngleSolverState(), null).read(start, start, false, tick -> null);
            assertEquals(inputs.getBlockOverrides().all(), ask.blocks);
        }
    }

    private static FastWorld world() {
        FastWorld world = new FastWorld(-10, -10, -10, 20, 12, 10);
        for (int z = -2; z <= 2; z++) {
            for (int x = -3; x <= 2; x++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int z = -2; z <= 0; z++) {
            world.set(9, 0, z, STONE);
        }
        world.set(1, 0, -1, BlockKind.EMPTY);
        world.set(0, 1, -1, BlockKind.of("minecraft:sticky_piston", 5, 0.6F, WHOLE));
        world.set(1, 1, -1, BlockKind.of("minecraft:slime", 0, 0.8F, WHOLE));
        world.set(0, 1, -2, STONE);
        world.set(BUTTON[0], BUTTON[1], BUTTON[2], BlockKind.of("minecraft:stone_button", 1, 0.6F, new double[0]));
        return world;
    }
}
