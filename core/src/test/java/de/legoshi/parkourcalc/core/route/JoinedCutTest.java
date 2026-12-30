package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertTrue;

public class JoinedCutTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final int HOPS = 60;
    private static final int TURNS = 400;
    private static final long MOST_NANOS = 20_000_000_000L;

    @Test
    public void aLongRunBetweenTwoLandingsStillGetsShorter() {
        getsShorter(180, 0, false);
    }

    @Test
    public void aRunLongerThanTheSearchCanHoldStillGetsShorter() {
        getsShorter(300, 0, false);
    }

    @Test
    public void aBlockThatChangesOnTheWayDoesNotEndTheSearch() {
        getsShorter(180, 50, false);
    }

    @Test
    public void aStretchThatEndsBeforeTheGoalComesBackOntoTheOldRows() {
        getsShorter(60, 0, true);
    }

    private static void getsShorter(int run, int change, boolean keepsEnd) {
        FastWorld world = new FastWorld(-5, -5, -5, 140, 10, 5);
        for (int x = -3; x <= 138; x++) {
            for (int z = -3; z <= 3; z++) {
                world.set(x, -1, z, STONE);
            }
        }
        FastWorld[] worlds = new FastWorld[change + 1];
        Arrays.fill(worlds, world);
        worlds[change] = world.copy();
        worlds[change].set(0, 5, 0, STONE);
        FastPlayer start = RouteAsk.State.stands(new Vec3dCore(0.5, 0.0, 0.5), -90.0F).player(world, new InputRow()).following();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 2 * HOPS + run; i++) {
            InputRow row = new InputRow();
            row.setKeyActive(InputRow.Key.W, true);
            row.setKeyActive(InputRow.Key.SPRINT, keepsEnd);
            row.setKeyActive(InputRow.Key.JUMP, i < HOPS || i >= HOPS + run);
            rows.add(row);
        }
        RouteRows.Played way = RouteRows.play(rows, start, worlds);
        while (!way.states[rows.size()].onGround) {
            rows.remove(rows.size() - 1);
            way = RouteRows.play(rows, start, worlds);
        }
        RouteRows.Played old = way;
        FastPlayer end = way.states[rows.size()];
        ConstraintGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, end.posX - 0.3, end.posX + 0.7, true, true),
                Constraint.range(Constraint.Field.Z, -0.3, 1.3, true, true), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, end.posY)), end.posY);
        int[] best = {rows.size()};
        long until = System.nanoTime() + MOST_NANOS;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], worlds, start, goal, 1, () -> best[0], () -> System.nanoTime() > until, Thread::new);
        JoinedCut cut = new JoinedCut(new HopScenes(), worlds, goal, keepsEnd);
        for (int i = 0; i < TURNS && best[0] == rows.size(); i++) {
            cut.next(() -> old, task, (keys, yaws) -> {
                best[0] = Math.min(best[0], keys.length);
                return true;
            });
        }
        assertTrue(best[0] + " of " + rows.size(), best[0] < rows.size());
    }
}
