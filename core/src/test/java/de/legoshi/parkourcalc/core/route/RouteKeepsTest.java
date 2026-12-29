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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RouteKeepsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final long BUDGET_NANOS = 6_000_000_000L;
    private static final long LATE_MILLIS = 5_000L;
    private static final int LAST = 19;

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FastWorld world = new FastWorld(-24, -24, -24, 60, 24, 28);

    private List<Integer> press(Path file) {
        RouteAsk ask = new RouteAsk();
        ask.threads = 2;
        ask.budget = BUDGET_NANOS;
        ask.template = new InputRow();
        ask.start = RouteAsk.State.stands(new Vec3dCore(0.5, 1.0, 0.5), -90.0F);
        ask.goal = Arrays.asList(Constraint.range(Constraint.Field.X, LAST - 0.3, LAST + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0));
        ask.surface = 1.0;
        ask.ways = file.toString();
        RouteJob.Worlds worlds = new RouteJob.Worlds();
        worlds.search = new RouteWorld(world);
        List<Integer> sizes = new ArrayList<Integer>();
        new RouteJob(ask, worlds, new RouteJob.Told() {
            @Override
            public void route(RouteAsk.Route route) {
                sizes.add(route.rows.size());
            }

            @Override
            public void progress(RouteAsk.Progress progress) {
            }

            @Override
            public void sight(RouteSight sight) {
            }
        }).run();
        return sizes;
    }

    @Test
    public void theSecondPressBeginsWithTheRouteOfTheFirst() throws Exception {
        for (int x = 0; x <= LAST; x += x == 0 ? 4 : 3) {
            world.set(x, 0, 0, STONE);
        }
        Path file = KnownWays.file(folder.getRoot().toPath(), "course");
        List<Integer> first = press(file);
        assertFalse(first.isEmpty());
        long late = System.currentTimeMillis() + LATE_MILLIS;
        while (!Files.exists(file) && System.currentTimeMillis() < late) {
            Thread.sleep(5L);
        }
        assertTrue(Files.exists(file));
        List<Integer> second = press(file);
        assertEquals(first.get(first.size() - 1), second.get(0));
        world.set(10, 0, 0, BlockKind.EMPTY);
        assertTrue(press(file).isEmpty());
    }
}
