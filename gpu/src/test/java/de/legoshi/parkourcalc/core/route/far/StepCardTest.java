package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildMap;
import org.junit.Assume;
import org.junit.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class StepCardTest {

    private static final int BLOCKS = 6;
    private static final int GAP = 4;
    private static final double HALF = 0.3F;
    private static final double[] CUBE = {0, 0, 0, 1, 1, 1};
    private static final long MOST_NANOS = 60_000_000_000L;

    private static int xOf(int block) {
        return block % 3 - 1;
    }

    private static FastWorld stones() {
        FastWorld w = new FastWorld(-8, 50, -8, 8, 76, GAP * BLOCKS + 8);
        for (int i = 0; i < BLOCKS; i++) w.set(xOf(i), 63, GAP * i, BlockKind.of("stone", 0, 0.6F, CUBE));
        return w;
    }

    private static FastPlayer standing(FastWorld w) {
        FastPlayer p = new FastPlayer();
        Movement189.on(w).reset(p, xOf(0) + 0.5, 64.0, 0.5, 0.0, -0.0784, 0.0, 0.0F);
        p.onGround = true;
        return p;
    }

    private static WildMap map(FastWorld[] worlds, FastPlayer start, List<int[]> keys, List<float[]> yaws, long until) {
        RouteGoal goal = new NearGoal(xOf(BLOCKS - 1) + 0.5, 64.0, GAP * (BLOCKS - 1) + 0.5, 0.5 + HALF);
        StepLand land = new StepLand(worlds[0], null, start, goal.region(), () -> false);
        StepMap map = new StepMap(land, goal.region());
        for (StepLand.Node node : land.nodes) if (map.left(node) < StepMap.NEVER) map.from(node);
        return StepCard.map(worlds, start, goal, land, map, () -> keys.isEmpty() ? 0 : keys.get(keys.size() - 1).length, () -> System.nanoTime() > until || keys.size() > 1, (k, y) -> {
            yaws.add(y);
            keys.add(k);
        });
    }

    @Test
    public void findsAWayThatReachesTheGoal() throws Exception {
        System.setProperty("pkc.route.cardAny", "true");
        FastWorld w = stones();
        FastPlayer start = standing(w);
        List<int[]> keys = new CopyOnWriteArrayList<int[]>();
        List<float[]> yaws = new CopyOnWriteArrayList<float[]>();
        long until = System.nanoTime() + MOST_NANOS;
        assertTrue(StepCard.searches(map(new FastWorld[]{w}, start, keys, yaws, until)));
        while (keys.isEmpty() && System.nanoTime() < until) {
            Assume.assumeFalse(WildCard.status(), WildCard.status().contains("no graphics card"));
            assertFalse(WildCard.status(), WildCard.status().startsWith("off"));
            Thread.sleep(10L);
        }
        assertFalse("no way", keys.isEmpty());
        FastPlayer p = start.copy();
        Movement189 movement = Movement189.on(w);
        for (int t = 0; t < keys.get(0).length; t++) {
            p.yaw = yaws.get(0)[t];
            movement.tick(p, keys.get(0)[t]);
        }
        assertTrue(p.onGround);
        assertEquals(64.0, p.posY, 0.0);
        assertTrue(p.maxZ > GAP * (BLOCKS - 1));
    }

    @Test
    public void leavesOutBlocksThatChange() {
        FastWorld w = stones();
        assertNull(map(new FastWorld[]{w, stones()}, standing(w), new CopyOnWriteArrayList<int[]>(), new CopyOnWriteArrayList<float[]>(), 0L));
    }
}
