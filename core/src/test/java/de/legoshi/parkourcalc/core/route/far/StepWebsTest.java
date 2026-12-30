package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.SlowSolverTests;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@Category(SlowSolverTests.class)
public class StepWebsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);
    private static final String[] VERSIONS = {"1.8.9", "1.12.2", "1.20.4", "1.21.3", "26.3"};
    private static final long SECONDS = 20L;
    private static final int CALM = 6;

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 30);
    private final FastPlayer start = new FastPlayer();

    private void stands(double x, double y, double z, boolean ground) {
        Movement189.on(world).setPosition(start, x, y, z);
        start.onGround = ground;
    }

    private void fill(BlockKind kind, int x, int y, int z, int toX, int toY, int toZ) {
        for (int i = x; i <= toX; i++) {
            for (int j = y; j <= toY; j++) {
                for (int k = z; k <= toZ; k++) {
                    world.set(i, j, k, kind);
                }
            }
        }
    }

    private void lands(int x, int z, double top, int most) {
        for (String version : VERSIONS) {
            world.play(MovementRules.forVersion(version));
            lands(version, x, z, top, most);
        }
    }

    private void lands(String version, int x, int z, double top, int most) {
        ConstraintGoal goal = goal(x, z, top);
        long end = System.nanoTime() + SECONDS * 1_000_000_000L;
        int[][] keys = {new int[0]};
        float[][] yaws = {null};
        RouteEngine.Task task = new RouteEngine.Task(world, null, start, goal, 2, () -> keys[0].length,
                () -> keys[0].length > 0 && keys[0].length <= most || System.nanoTime() > end, Thread::new);
        new RouteSteps().search(task, (k, y) -> {
            keys[0] = k;
            yaws[0] = y;
            return true;
        });
        assertTrue(version + " finds no route", keys[0].length > 0);
        assertTrue(version + " takes " + keys[0].length + " ticks", keys[0].length <= most);
        FastPlayer player = start.copy();
        staysCalm(version, player, keys[0], yaws[0]);
        assertTrue(version + " misses", player.onGround);
        assertEquals(version, top, player.posY, 1.0e-6);
    }

    private void staysCalm(String version, FastPlayer player, int[] keys, float[] yaws) {
        int turns = 0;
        int inside = 0;
        int stays = 0;
        boolean was = false;
        for (int i = 0; i < keys.length; i++) {
            inside += player.inWeb ? 1 : 0;
            stays += player.inWeb && !was ? 1 : 0;
            was = player.inWeb;
            turns += player.inWeb && i > 0 && yaws[i] != yaws[i - 1] ? 1 : 0;
            player.yaw = yaws[i];
            Movement189.on(world).tick(player, keys[i]);
        }
        assertTrue(version + " turns " + turns + " times in " + inside + " ticks and " + stays + " stays inside of the cobweb", turns <= Math.max(Math.max(3, stays), inside / CALM));
    }

    @Test
    public void aStartInsideOfACobwebLeavesItOnTheShortSide() {
        fill(WEB, 0, 3, 0, 0, 3, 0);
        fill(STONE, 0, 0, 1, 0, 0, 2);
        stands(0.5, 3.4, 0.5, false);
        lands(0, 1, 1.0, 140);
    }

    @Test
    public void aCobwebOnTheFloorIsWalkedThrough() {
        fill(STONE, 0, 0, 0, 0, 0, 9);
        fill(STONE, -1, 0, 0, -1, 4, 9);
        fill(STONE, 1, 0, 0, 1, 4, 9);
        fill(WEB, 0, 1, 3, 0, 2, 5);
        stands(0.5, 1.0, 0.5, true);
        lands(0, 8, 1.0, 140);
    }

    @Test
    public void aCobwebOverAGapIsLeftOnItsFarSide() {
        fill(STONE, 0, 0, 0, 0, 0, 2);
        fill(WEB, 0, 1, 5, 0, 4, 5);
        fill(STONE, 0, 0, 6, 0, 0, 7);
        fill(STONE, -1, 0, 5, -1, 6, 7);
        fill(STONE, 1, 0, 5, 1, 6, 7);
        stands(0.5, 1.0, 0.5, true);
        lands(0, 6, 1.0, 400);
    }

    private static BlockKind part(double low, double high) {
        return BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, low, 0, 1, high, 1});
    }

    @Test
    public void aCobwebIsEnteredHighEnoughToReachTheSlabBesideIt() {
        fill(STONE, -2, 0, -4, 2, 0, 2);
        fill(part(0, 0.0625), -2, 1, -4, 2, 1, 2);
        fill(WEB, 0, 1, 4, 0, 1, 4);
        fill(part(0, 0.625), 0, 1, 5, 0, 1, 5);
        fill(part(0.8125, 1), 0, 3, 4, 0, 3, 5);
        fill(STONE, -1, 1, 4, -1, 5, 5);
        fill(STONE, 1, 1, 4, 1, 5, 5);
        fill(STONE, 0, 1, 6, 0, 5, 6);
        stands(-0.5, 1.0625, -2.5, true);
        world.play(MovementRules.V1_8_9);
        lands("1.8.9", 0, 5, 1.625, 200);
    }

    @Test
    public void aCobwebHighOverAGapIsEnteredHighEnoughToCreepAroundTheCorner() {
        corner();
        lands(1, 7, 1.0, 400);
    }

    @Test
    public void aStayInsideOfACobwebIsCreptWithTwoHeadings() {
        corner();
        world.play(MovementRules.forVersion("1.20.4"));
        int[][] keys = {null};
        float[][] yaws = {null};
        StepBoard board = RouteSteps.board(task(goal(1, 7, 1.0)), (k, y) -> {
            keys[0] = k;
            yaws[0] = y;
            return true;
        });
        StepArrival first = board.there(board.map.start).get(0);
        int[] walks = {FastMovement.W | FastMovement.SPRINT, FastMovement.W | FastMovement.SPRINT};
        float[] facings = {-177.77765F, -177.77765F};
        StepArrival from = new StepArrival(first, first.node, board.worlds(first).plays(first, walks, facings), walks, facings);
        for (int i = 0; i < 2; i++) {
            new StepWebs(board).search(from);
            board.drifted(from);
        }
        assertTrue("finds no route", keys[0] != null);
        FastPlayer player = start.copy();
        staysCalm("1.20.4", player, keys[0], yaws[0]);
        assertTrue(player.onGround);
    }

    private void corner() {
        fill(STONE, 0, 4, -7, 1, 4, 0);
        fill(STONE, -1, 0, 1, -1, 7, 9);
        fill(STONE, 2, 0, 1, 2, 7, 9);
        fill(WEB, 0, 3, 6, 0, 3, 6);
        fill(STONE, 0, 5, 6, 1, 7, 8);
        fill(STONE, 0, 0, 7, 0, 4, 7);
        fill(STONE, 1, 0, 7, 1, 0, 7);
        stands(1.0, 5.0, -1.5, true);
    }

    @Test
    public void aCobwebOverAHoleIsReachedWithTheSpeedOfTwoJumps() {
        fill(STONE, 0, 0, 0, 0, 0, 2);
        fill(STONE, 0, 0, 4, 0, 0, 7);
        fill(STONE, 0, 1, -1, 0, 2, -1);
        fill(STONE, -1, 0, -1, -1, 3, 7);
        fill(STONE, 1, 0, -1, 1, 3, 7);
        fill(STONE, 0, 3, -1, 0, 3, 7);
        fill(WEB, 0, 1, 3, 0, 2, 3);
        stands(0.5, 1.0, 0.33, true);
        for (String version : VERSIONS) {
            world.play(MovementRules.forVersion(version));
            StepBoard board = RouteSteps.board(task(goal(0, 6, 1.0)), (keys, yaws) -> false);
            StepArrival from = board.there(board.map.start).get(0);
            for (int i = 0; i < 2; i++) {
                new StepWebs(board).search(from);
                board.drifted(from);
            }
            double furthest = 0.0;
            for (StepLand.Node node : board.map.nodes) {
                for (StepArrival there : board.there(node)) {
                    furthest = Math.max(furthest, there.player.posZ);
                }
            }
            assertTrue(version + " gets to z " + furthest, furthest > 3.7);
        }
    }

    private static ConstraintGoal goal(int x, int z, double top) {
        List<Constraint> box = new ArrayList<Constraint>();
        box.add(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true));
        box.add(Constraint.range(Constraint.Field.Z, z - 0.3, z + 1.3, true, true));
        box.add(Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, top));
        return new ConstraintGoal(box, top);
    }

    private RouteEngine.Task task(ConstraintGoal goal) {
        return new RouteEngine.Task(world, null, start, goal, 1, () -> 0, () -> false, Thread::new);
    }
}
