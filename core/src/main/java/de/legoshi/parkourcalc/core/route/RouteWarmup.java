package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.SplittableRandom;
import java.util.function.Consumer;

final class RouteWarmup {

    private static final long BUDGET_NANOS = 15_000_000_000L;
    private static final int MOST_THREADS = 4;
    private static final int SPARSE = 6;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final BlockKind SLAB = BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1});
    private static final BlockKind FENCE = BlockKind.of("minecraft:oak_fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 0.625});
    private static final BlockKind[] AROUND = {STONE, SLAB, FENCE, LADDER, BlockKind.of("minecraft:water", 0, 0.6F, new double[0]),
            BlockKind.of("minecraft:oak_stairs", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1, 0.5, 0.5, 0, 1, 1, 1}), BlockKind.of("minecraft:web", 0, 0.6F, new double[0]),
            BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1}), BlockKind.of("minecraft:ice", 0, 0.98F, new double[]{0, 0, 0, 1, 1, 1}),
            BlockKind.of("minecraft:soul_sand", 0, 0.6F, new double[]{0, 0, 0, 1, 0.875, 1}), BlockKind.of("minecraft:trapdoor", 0, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}),
            BlockKind.of("minecraft:skull", 1, 0.6F, new double[]{0.25, 0, 0.25, 0.75, 0.5, 0.75}),
            BlockKind.of("minecraft:glass_pane", 0, 0.6F, new double[]{0.4375, 0, 0, 0.5625, 1, 1, 0, 0, 0.4375, 1, 1, 0.5625})};
    private static final int[][] BLOCKS = {{0, 0, 0}, {4, 0, 1}, {8, 1, -1}, {12, 0, 1}, {15, 1, 4}, {19, 1, 3}, {23, 3, 2}, {27, 2, 3}, {30, 1, 0}, {34, 0, 1}};

    private final MovementRules rules;
    private final boolean card;
    private boolean over;
    volatile int routes;
    volatile RouteJob job;

    RouteWarmup(MovementRules rules, boolean card) {
        this.rules = rules;
        this.card = card;
    }

    void run() {
        try {
            practises();
        } catch (IOException e) {
            e.printStackTrace();
        } finally {
            job = null;
        }
    }

    private void practises() throws IOException {
        RouteAsk.Route[] found = new RouteAsk.Route[1];
        practises(ask(), world(false), route -> {
            found[0] = route;
            forgets();
        });
        if (found[0] == null) return;
        RouteAsk again = ask();
        again.shortens = true;
        again.old = found[0].rows;
        practises(again, world(true), route -> { });
    }

    synchronized void ends() {
        over = true;
        forgets();
    }

    private void forgets() {
        RouteJob now = job;
        if (now != null) now.forget();
    }

    private void practises(RouteAsk ask, RouteWorld world, Consumer<RouteAsk.Route> found) throws IOException {
        RouteJob next = job(ask, world, found);
        if (next != null) next.run();
    }

    private synchronized RouteJob job(RouteAsk ask, RouteWorld world, Consumer<RouteAsk.Route> found) throws IOException {
        if (over) return null;
        RouteJob.Worlds worlds = new RouteJob.Worlds();
        worlds.search = world;
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        RouteWire.press(new DataOutputStream(bytes), 0, ask, worlds);
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes.toByteArray()));
        in.readByte();
        in.readInt();
        RouteAsk read = RouteWire.read(RouteWire.text(in), RouteAsk.class);
        job = new RouteJob(read, RouteWire.worlds(in), new RouteJob.Told() {
            @Override
            public void route(RouteAsk.Route route) {
                routes++;
                found.accept(RouteWire.read(RouteWire.json(route), RouteAsk.Route.class));
            }

            @Override
            public void progress(RouteAsk.Progress progress) {
            }

            @Override
            public void sight(RouteSight sight) {
            }
        });
        return job;
    }

    private RouteAsk ask() {
        int[] end = BLOCKS[BLOCKS.length - 1];
        RouteAsk ask = new RouteAsk();
        ask.threads = Math.max(1, Math.min(MOST_THREADS, Runtime.getRuntime().availableProcessors() / 2));
        ask.budget = BUDGET_NANOS;
        ask.card = card;
        ask.template = new InputRow();
        ask.start = RouteAsk.State.stands(new Vec3dCore(0.5, 1.0, 0.5), -90.0F);
        ask.goal = Arrays.asList(Constraint.range(Constraint.Field.X, end[0] - 0.3, end[0] + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, end[2] - 0.3, end[2] + 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, end[1] + 1.0));
        ask.surface = end[1] + 1.0;
        return ask;
    }

    private RouteWorld world(boolean full) {
        FastWorld world = new FastWorld(-24, -24, -24, 60, 24, 28).play(rules);
        SplittableRandom random = new SplittableRandom(1L);
        for (int x = -4; full && x <= 38; x++) {
            for (int y = -4; y <= 6; y++) {
                for (int z = -8; z <= 11; z++) {
                    if (random.nextInt(SPARSE) == 0 && (y < -1 || z < -3 || z > 6)) {
                        world.set(x, y, z, AROUND[random.nextInt(AROUND.length)]);
                    }
                }
            }
        }
        for (int[] at : BLOCKS) {
            world.set(at[0], at[1], at[2], STONE);
        }
        world.set(8, 1, -1, SLAB);
        world.set(30, 1, 0, FENCE);
        for (int y = 1; y < 4; y++) {
            world.set(23, y, 2, STONE);
            world.set(22, y, 2, LADDER);
        }
        return new RouteWorld(world);
    }
}
