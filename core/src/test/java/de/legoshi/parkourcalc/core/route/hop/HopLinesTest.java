package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteCourseFile;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HopLinesTest {

    private static final long MOST_NANOS = 20_000_000_000L;
    private static final double SHARP = 1.0e-4;
    private static final double LANDS = 1.0e-5;
    private static final double NEARLY = 1.0e-3;
    private static final int COLD_STEPS = 1000;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind EDGE = BlockKind.of("minecraft:stone", 1, 0.6F, new double[]{0.65, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-6, -6, -6, 80, 12, 8);
    private final BooleanSupplier over = until(System.nanoTime() + MOST_NANOS);

    private static BooleanSupplier until(long end) {
        return () -> System.nanoTime() > end;
    }

    @Test
    public void aTickWithNothingBelowItIsCarriedOverByTheStepOntoTheNextBlock() {
        FastPlayer[] states = crossing(0);
        HopTail tail = tail(states, SHARP);
        int[] ticks = {0};
        new HopPath(tail.start, tail.goal, over).opens(tail.eased(0.0).end(), (keys, yaws, last) -> ticks[0] = keys.length);
        assertEquals(states.length - 1, ticks[0]);
    }

    @Test
    public void aLineOverSuchAGapGetsShorter() {
        shorter(crossing(1), SHARP);
    }

    @Test
    public void groundTicksAreMovedBetweenLandingsUntilOneIsLeftOver() {
        floor(-4, 60, 0);
        shorter(run(0.5, 200, 0, FastMovement.W, -90.0F, 30, 70, 110, 150), 0.3);
    }

    @Test
    public void aKnownWayOverALadderIsALineToo() {
        for (String name : Arrays.asList("ladder-front", "ladder-over", "ladder-side", "ladder-to-ladder")) {
            FastPlayer[] states = played(name);
            HopTail tail = known(name, states);
            HopLines lines = new HopLines(tail.eased(0.3), spots(states), -1, 12);
            assertTrue(name + " has no shape", lines.isQuick());
            lines.next(over);
            assertTrue(name + " does not fit", lines.isReady());
        }
    }

    @Test
    public void aLineThatMayGetLongerKnowsTheWallsItReachesThen() {
        floor(-1, 12, 0);
        world.set(6, 1, 0, STONE);
        world.set(6, 2, 0, STONE);
        HopTail tail = tail(run(0.5, 16, 0, FastMovement.W, -90.0F, 3), 0.3);
        assertEquals(0, walls(tail, 0));
        assertTrue(walls(tail, 6) > 0);
    }

    @Test
    public void aLineWhoseFirstJumpIsAtTheStartKnowsItsWalls() {
        floor(-1, 12, 0);
        FastPlayer[] states = run(0.5, 18, 0, FastMovement.W, -90.0F, 2);
        assertEquals(0, walls(tail(Arrays.copyOfRange(states, 2, states.length), 0.3), 0));
    }

    private static int walls(HopTail tail, int extra) {
        LineShape shape = LineShape.of(tail, landings(tail), extra);
        return Arrays.stream(shape.walls).mapToInt(walls -> walls == null ? 0 : walls.length).sum();
    }

    @Test
    public void theSolverFindsKnownWaysWithoutBeingShownThem() {
        findsKnownWays(false);
    }

    @Test
    public void theSolverFindsKnownWaysWhoseEndIsHeld() {
        findsKnownWays(true);
    }

    @Test
    public void aUsedDeskGivesItsMemoryBackAndSolvesLikeANewOne() {
        LineDesk used = new LineDesk();
        int most = 0;
        int solved = 0;
        for (String name : RouteCourseFile.names()) {
            HopTail tail = known(name, played(name));
            LineShape shape = tail == null || !tail.works() ? null : LineShape.of(tail, landings(tail), 0);
            if (shape != null) {
                int[] none = new int[landings(tail).size()];
                LineDesk.Fit fresh = new LineDesk().fit(shape, none, null, null, 1.0, COLD_STEPS);
                LineDesk.Fit again = used.fit(shape, none, null, null, 1.0, COLD_STEPS);
                assertEquals(name, fresh == null, again == null);
                if (fresh != null) {
                    assertEquals(name, fresh.miss, again.miss, 0.0);
                    assertArrayEquals(name, fresh.inputs, again.inputs, 0.0);
                }
                most = Math.max(most, used.spare() * shape.ticks(none));
                solved++;
            }
        }
        assertTrue("only " + solved + " ways have a shape", solved > 20);
        assertTrue("it holds places for " + most + " ticks", most <= 8_000);
    }

    private void findsKnownWays(boolean held) {
        List<String> missed = new ArrayList<String>();
        int solved = 0;
        for (String name : RouteCourseFile.names()) {
            FastPlayer[] states = played(name);
            HopTail whole = known(name, states);
            HopTail tail = whole != null && whole.works() && held ? whole.pinned(states) : whole;
            LineShape shape = tail == null || !tail.works() ? null : LineShape.of(tail, landings(tail), 0);
            if (shape != null) {
                LineDesk.Fit fit = new LineDesk().fit(shape, new int[landings(tail).size()], null, null, 1.0, COLD_STEPS);
                solved++;
                if (fit == null || fit.miss > NEARLY) {
                    missed.add(name + " " + (fit == null ? "refused" : fit.miss));
                }
            }
        }
        assertTrue("only " + solved + " ways have a shape", solved > 20);
        assertEquals(new ArrayList<String>(), missed);
    }

    private static FastPlayer[] played(String name) {
        RouteCourseFile course = RouteCourseFile.named(name);
        RouteEngine.Task task = course.task(() -> 0, () -> false);
        FastPlayer player = task.origin();
        player.follows = false;
        FastPlayer[] states = new FastPlayer[course.keys.length + 1];
        states[0] = player.copy();
        for (int i = 0; i < course.keys.length; i++) {
            player.yaw = course.yaws[i];
            Movement189.on(task.world).tick(player, course.keys[i]);
            states[i + 1] = player.copy();
        }
        return states;
    }

    private HopTail known(String name, FastPlayer[] states) {
        RouteEngine.Task task = RouteCourseFile.named(name).task(() -> 0, () -> false);
        AABB pad = task.goal.region();
        return HopTail.of(new HopScenes(), task.world, states, HopGoal.stand(pad.min.x, pad.max.x, pad.min.z, pad.max.z, pad.min.y), over);
    }

    private static List<Integer> landings(HopTail tail) {
        HopNode[] line = tail.end().line();
        return IntStream.range(0, line.length - 1).filter(i -> line[i].ground && (i == 0 || !line[i - 1].ground)).boxed().collect(Collectors.toList());
    }

    private static double[][] spots(FastPlayer[] states) {
        return new double[][]{Arrays.stream(states).mapToDouble(at -> at.posX).toArray(), Arrays.stream(states).mapToDouble(at -> at.posZ).toArray()};
    }

    private void floor(int from, int to, int y) {
        for (int x = from; x <= to; x++) {
            for (int z = -3; z <= 3; z++) {
                world.set(x, y, z, STONE);
            }
        }
    }

    private FastPlayer[] crossing(int still) {
        floor(-4, 2, 0);
        for (int z = -3; z <= 3; z++) {
            world.set(3, 0, z, z < 2 ? EDGE : STONE);
        }
        floor(4, 20, 0);
        for (double x = 0.0; x < 0.3; x += 1.0e-4) {
            FastPlayer[] out = run(x, 25, still, FastMovement.W | FastMovement.A, -45.0F);
            if (Arrays.stream(out).anyMatch(at -> at.posX > 3.3005 && at.posX < 3.3009)) {
                return out;
            }
        }
        throw new AssertionError("no run crosses the gap");
    }

    private FastPlayer[] run(double x, int ticks, int still, int keys, float yaw, int... jumps) {
        Movement189 movement = Movement189.on(world);
        FastPlayer player = new FastPlayer();
        movement.setPosition(player, x, 1.0, 0.5);
        player.onGround = true;
        player.yaw = yaw;
        FastPlayer[] out = new FastPlayer[ticks + 1];
        out[0] = player.copy();
        for (int i = 0; i < ticks; i++) {
            int now = i;
            boolean jump = Arrays.stream(jumps).anyMatch(at -> at == now);
            movement.tick(player, i < still ? 0 : keys | FastMovement.SPRINT | (jump ? FastMovement.JUMP : 0));
            out[i + 1] = player.copy();
        }
        return out;
    }

    private HopTail tail(FastPlayer[] states, double room) {
        FastPlayer end = states[states.length - 1];
        assertTrue("ends in the air", end.onGround);
        HopTail out = HopTail.of(new HopScenes(), world, states, HopGoal.stand(end.posX - room, end.posX + 0.5, 0.0, 1.0, 1.0), over);
        assertTrue("the way is not rebuilt, stuck at " + out.stuck(), out.works());
        return out;
    }

    private void shorter(FastPlayer[] states, double room) {
        HopTail tail = tail(states, room);
        HopLines lines = new HopLines(tail.eased(0.3), spots(states), -1, 12);
        assertTrue("the way has no shape", lines.isQuick());
        int[] ticks = {Integer.MAX_VALUE};
        while (lines.isReady() && ticks[0] == Integer.MAX_VALUE && !over.getAsBoolean()) {
            HopLines.Line line = lines.next(over);
            if (line != null && line.at.miss < LANDS) {
                new HopPath(line.tail.start, line.tail.goal, over).opens(line.tail.end(), (keys, yaws, last) -> ticks[0] = keys.length);
            }
        }
        assertTrue(ticks[0] + " of " + (states.length - 1), ticks[0] < states.length - 1);
    }
}
