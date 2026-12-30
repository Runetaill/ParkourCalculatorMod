package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class RouteKeepsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long BUDGET_NANOS = 6_000_000_000L;
    private static final long CLICKS_NANOS = 15_000_000_000L;
    private static final long SHORT_NANOS = 2_000_000_000L;
    private static final long LATE_MILLIS = 5_000L;
    private static final int LAST = 19;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FastWorld world = new FastWorld(-24, -24, -24, 60, 24, 28);

    private RouteAsk ask() {
        RouteAsk ask = new RouteAsk();
        ask.threads = 2;
        ask.budget = BUDGET_NANOS;
        ask.template = new InputRow();
        ask.start = RouteAsk.State.stands(new Vec3dCore(0.5, 1.0, 0.5), -90.0F);
        ask.goal = Arrays.asList(Constraint.range(Constraint.Field.X, LAST - 0.3, LAST + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0));
        ask.surface = 1.0;
        return ask;
    }

    private List<Integer> press(Path file) {
        List<Integer> sizes = new ArrayList<Integer>();
        press(ask(), file).forEach(route -> sizes.add(route.rows.size()));
        return sizes;
    }

    private List<RouteAsk.Route> press(RouteAsk ask, Path file) {
        ask.ways = file.toString();
        RouteJob.Worlds worlds = new RouteJob.Worlds();
        worlds.search = new RouteWorld(world);
        List<RouteAsk.Route> routes = new ArrayList<RouteAsk.Route>();
        new RouteJob(ask, worlds, new RouteJob.Told() {
            @Override
            public void route(RouteAsk.Route route) {
                routes.add(route);
            }

            @Override
            public void progress(RouteAsk.Progress progress) {
            }

            @Override
            public void sight(RouteSight sight) {
            }
        }).run();
        return routes;
    }

    @Test
    public void theSecondPressBeginsWithTheRouteOfTheFirst() throws Exception {
        for (int x = 0; x <= LAST; x += x == 0 ? 4 : 3) {
            world.set(x, 0, 0, STONE);
        }
        Path file = KnownWays.file(folder.getRoot().toPath(), "course");
        List<Integer> first = press(file);
        assertFalse(first.isEmpty());
        written(file);
        List<Integer> second = press(file);
        assertEquals(first.get(first.size() - 1), second.get(0));
        world.set(10, 0, 0, BlockKind.EMPTY);
        assertTrue(press(file).isEmpty());
    }

    @Test
    public void aRouteWithClicksIsPressedAgainFirst() throws Exception {
        for (int x = -1; x <= 1; x++) {
            for (int z = -1; z <= 2; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        for (int y = 0; y <= 6; y++) {
            for (int z = 0; z <= 2; z++) {
                world.set(5, y, z, STONE);
            }
        }
        world.set(4, 1, 0, BlockKind.of("minecraft:iron_trapdoor", 2, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        world.set(4, 2, 0, BlockKind.of("minecraft:lever", 2, 0.6F, new double[0]));
        world.set(4, 3, 2, BlockKind.of("minecraft:iron_trapdoor", 6, 0.6F, new double[]{0.8125, 0, 0, 1, 1, 1}));
        world.set(4, 4, 2, BlockKind.of("minecraft:lever", 10, 0.6F, new double[0]));
        RouteAsk ask = ask();
        ask.budget = CLICKS_NANOS;
        ask.presses = true;
        ask.goal = Arrays.asList(Constraint.range(Constraint.Field.X, 4.5125, 4.7, true, true),
                Constraint.range(Constraint.Field.Z, 1.7, 3.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 4.0));
        ask.surface = 4.0;
        Path file = KnownWays.file(folder.getRoot().toPath(), "levers");
        List<RouteAsk.Route> first = press(ask, file);
        assertFalse(first.isEmpty());
        RouteAsk.Route last = first.get(first.size() - 1);
        assertTrue(last.clicks.length > 0);
        written(file);
        ask.budget = SHORT_NANOS;
        RouteAsk.Route again = press(ask, file).get(0);
        assertEquals(last.rows.size(), again.rows.size());
        assertArrayEquals(last.clicks, again.clicks);
    }

    @Test
    public void aRouteStaysWhenTheMemoryRunsOutAfterIt() throws Exception {
        for (int x = 0; x <= LAST; x += x == 0 ? 4 : 3) {
            world.set(x, 0, 0, STONE);
        }
        Path file = KnownWays.file(folder.getRoot().toPath(), "full");
        assertFalse(press(file).isEmpty());
        written(file);
        RouteAsk ask = ask();
        ask.ways = file.toString();
        RouteJob.Worlds worlds = new RouteJob.Worlds();
        worlds.search = new RouteWorld(world);
        AtomicInteger routes = new AtomicInteger();
        AtomicReference<RouteAsk.Progress> last = new AtomicReference<RouteAsk.Progress>();
        new RouteJob(ask, worlds, new RouteJob.Told() {
            @Override
            public void route(RouteAsk.Route route) {
                if (routes.incrementAndGet() == 1) throw new OutOfMemoryError();
            }

            @Override
            public void progress(RouteAsk.Progress progress) {
                last.set(progress);
            }

            @Override
            public void sight(RouteSight sight) {
            }
        }).run();
        assertTrue(routes.get() > 0);
        assertTrue(last.get().over);
        assertNull(last.get().failure);
    }

    private static void written(Path file) throws InterruptedException {
        long late = System.currentTimeMillis() + LATE_MILLIS;
        while (!Files.exists(file) && System.currentTimeMillis() < late) {
            Thread.sleep(5L);
        }
        assertTrue(Files.exists(file));
    }
}
