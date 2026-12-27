package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class HopScenesTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int END = 50;
    private static final int POSTS = 14;
    private static final int MOVES = 4;
    private static final long MOST_MILLIS = 20_000L;

    private final FastWorld ground = world(false);
    private final FastWorld moved = world(true);
    private final HopScenes known = new HopScenes();

    @Test(timeout = MOST_MILLIS)
    public void blocksFarAwayAreNotNewWhenABlockBesideTheWayMoves() {
        maps();
        Map<FastWorld, HopScene> used = used(ground, moved);
        HopNode node = new HopTree(goal(5.0), start()).root(used.get(moved));
        assertNotSame(used.get(ground), used.get(moved));
        assertEquals(0, used.get(ground).closed(used.get(moved), node).size());
        assertEquals(0, whole().closed(used.get(moved), node).size());
    }

    @Test(timeout = MOST_MILLIS)
    public void aWayPastABlockThatMovesIsFoundBesideManyOthers() {
        maps();
        FastWorld[] worlds = new FastWorld[40];
        Arrays.fill(worlds, ground);
        Arrays.fill(worlds, 0, MOVES, moved);
        boolean[] landed = {false};
        RouteEngine.Task task = new RouteEngine.Task(moved, worlds, start(), new NearGoal(5.0, 1.0, 0.5, 0.3), 1, () -> 0, () -> landed[0], Thread::new);
        new RouteHops(known).search(task, (keys, yaws) -> landed[0] = true);
        assertTrue(landed[0]);
    }

    @Test
    public void onlyTheWidestRectsThatTouchTheBoxCount() {
        double[] far = {10.0, 11.0, 10.0, 11.0};
        double[] wide = {0.0, 2.0, 0.0, 2.0};
        double[] within = {0.5, 1.0, 0.5, 1.0};
        double[] beside = {1.5, 4.0, 0.0, 4.0};
        List<double[]> out = HopRects.around(new double[][]{far, within, wide, beside}, new double[]{0.0, 3.0, 0.0, 3.0});
        assertEquals(2, out.size());
        assertSame(wide, out.get(0));
        assertSame(beside, out.get(1));
    }

    private void maps() {
        known.covers(ground, new FastPlayer[]{start(), at(END)});
        while (used(ground).get(ground) != whole()) {
            LockSupport.parkNanos(1_000_000L);
        }
    }

    private HopScene whole() {
        Map<FastWorld, HopScene> used = new HashMap<FastWorld, HopScene>();
        known.guide(new FastWorld[]{ground}, start(), goal(8.0), used, 1, 0.0);
        return used.get(ground);
    }

    private Map<FastWorld, HopScene> used(FastWorld... worlds) {
        Map<FastWorld, HopScene> used = new HashMap<FastWorld, HopScene>();
        known.guide(worlds, start(), goal(5.0), used, 1, 0.0);
        return used;
    }

    private static HopGoal goal(double x) {
        return HopGoal.stand(x - 0.3, x + 0.3, 0.2, 0.8, 1.0);
    }

    private static FastPlayer start() {
        return at(0);
    }

    private static FastPlayer at(int x) {
        FastPlayer out = new FastPlayer();
        new Movement189(new FastWorld(-12, -5, -12, END + 12, 12, 12)).setPosition(out, x + 0.5, 1.0, 0.5);
        out.onGround = true;
        return out;
    }

    private static FastWorld world(boolean moved) {
        FastWorld out = new FastWorld(-12, -5, -12, END + 12, 12, 12);
        for (int x = -10; x < END + 10; x++) {
            for (int z = -10; z < 10; z++) {
                out.set(x, 0, z, STONE);
                if (x >= POSTS && x % 2 == 0 && z % 2 == 0) {
                    out.set(x, 1, z, STONE);
                }
            }
        }
        out.set(moved ? 3 : 2, 1, 4, STONE);
        return out;
    }
}
