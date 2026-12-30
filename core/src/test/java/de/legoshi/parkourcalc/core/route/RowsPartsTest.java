package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.button.PressSearch;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.IntStream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RowsPartsTest {

    private static final int LEG = 39;
    private static final int CLICK = 2 * LEG;
    private static final double NEAR = 0.01;
    private static final int IDLE = 240;
    private static final int LONGEST = 400;
    private static final int STANDS = 60;

    private static FastPlayer standing(FastWorld world) {
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
    }

    private static InputRow row(float turn, boolean jumps) {
        InputRow row = new InputRow();
        row.setKeyActive(InputRow.Key.W, true);
        row.setKeyActive(InputRow.Key.SPRINT, true);
        row.setKeyActive(InputRow.Key.JUMP, jumps);
        if (turn != 0.0F) row.setYaw(turn);
        return row;
    }

    @Test
    public void bothSidesOfAClickGetShorterAndTheClickKeepsItsPlace() {
        FastWorld[] worlds = {new FastWorld(-22, -4, -12, 22, 10, 80)};
        ArrayWorldAccess.fill(worlds[0], -20, -1, -10, 20, 0, 78);
        FastPlayer start = standing(worlds[0]);
        List<InputRow> rows = zigzag();
        Played way = RouteRows.play(rows, start, worlds);
        FastPlayer end = way.end();
        assertTrue(end.onGround);
        FastPlayer pressing = way.states[CLICK];
        int[][] now = {{rows.size(), CLICK}};
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(end.posX, end.posY, end.posZ, 0.3), 2, () -> now[0][0], () -> now[0][1] < CLICK && now[0][0] - now[0][1] < rows.size() - CLICK || System.nanoTime() > until, Thread::new);
        new RowsParts(new RowsParts.Whole(rows, start, new int[]{CLICK}, worlds), task.goal, Collections.<ButtonHint>emptyList(), (keys, yaws, clicks) -> {
            Played next = new Played(keys, yaws, start, worlds[0]);
            FastPlayer click = next.states[clicks[0]];
            assertTrue(keys.length < now[0][0]);
            assertEquals(pressing.posX, click.posX, NEAR);
            assertEquals(pressing.posZ, click.posZ, NEAR);
            assertEquals(end.posX, next.end().posX, 0.3);
            assertEquals(end.posZ, next.end().posZ, 0.3);
            now[0] = new int[]{keys.length, clicks[0]};
            List<InputRow> out = new ArrayList<InputRow>();
            for (int i = 0; i < keys.length; i++) {
                float facing = i == 0 ? start.yaw : yaws[i - 1];
                InputRow one = new InputRow();
                RouteRows.press(one, keys[i]);
                one.setYaw(yaws[i] - facing);
                out.add(one);
            }
            return new RowsParts.Whole(out, start, clicks, worlds);
        }).shorten(task);
        assertTrue("click still at " + now[0][1], now[0][1] < CLICK);
        assertTrue("still " + now[0][0], now[0][0] - now[0][1] < rows.size() - CLICK);
    }

    @Test
    public void rowsBehindAClickGetShorterWhenTheViewOfTheClickHasToStay() {
        FastWorld[] worlds = {new FastWorld(-22, -4, -12, 22, 10, 80)};
        ArrayWorldAccess.fill(worlds[0], -20, -1, -10, 20, 0, 78);
        FastPlayer start = standing(worlds[0]);
        List<InputRow> rows = zigzag();
        Played way = RouteRows.play(rows, start, worlds);
        FastPlayer end = way.end();
        int[][] now = {{rows.size(), CLICK}};
        long until = System.nanoTime() + 20_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(end.posX, end.posY, end.posZ, 0.3), 2, () -> now[0][0], () -> now[0][0] - now[0][1] < rows.size() - CLICK || System.nanoTime() > until, Thread::new);
        new RowsParts(new RowsParts.Whole(rows, start, new int[]{CLICK}, worlds), task.goal, Collections.<ButtonHint>emptyList(), (keys, yaws, clicks) -> {
            if (Math.abs(Math.IEEEremainder(yaws[clicks[0]] - way.yaws[CLICK], 360.0)) > NEAR) return null;
            now[0] = new int[]{keys.length, clicks[0]};
            return whole(keys, yaws, start, worlds, clicks);
        }).shorten(task);
        assertTrue("still " + now[0][0], now[0][0] - now[0][1] < rows.size() - CLICK);
    }

    private static List<InputRow> zigzag() {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < 4 * LEG; i++) {
            int at = i % LEG;
            rows.add(row(at == 0 ? -60.0F : at == 12 ? 120.0F : at == 25 ? -60.0F : 0.0F, at % 13 == 0));
        }
        return rows;
    }

    private static RowsParts.Whole whole(int[] keys, float[] yaws, FastPlayer start, FastWorld[] worlds, int... clicks) {
        List<InputRow> out = new ArrayList<InputRow>();
        for (int i = 0; i < keys.length; i++) {
            InputRow one = new InputRow();
            RouteRows.press(one, keys[i]);
            one.setYaw(yaws[i] - (i == 0 ? start.yaw : yaws[i - 1]));
            out.add(one);
        }
        return new RowsParts.Whole(out, start, clicks, worlds);
    }

    @Test
    public void aShorterWayFoundElsewhereIsShortenedFromThenOn() {
        FastWorld[] worlds = {new FastWorld(-22, -4, -12, 22, 10, 80)};
        ArrayWorldAccess.fill(worlds[0], -20, -1, -10, 20, 0, 78);
        FastPlayer start = standing(worlds[0]);
        List<InputRow> quick = zigzag();
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < IDLE; i++) rows.add(new InputRow());
        rows.addAll(quick);
        FastPlayer end = RouteRows.play(rows, start, worlds).end();
        int[] best = {rows.size()};
        int[] refused = {0};
        long until = System.nanoTime() + 40_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(worlds[0], null, start, new NearGoal(end.posX, end.posY, end.posZ, 0.3), 2, () -> best[0], () -> best[0] < quick.size() || System.nanoTime() > until, Thread::new);
        boolean[] told = {false};
        new RowsParts(new RowsParts.Whole(rows, start, new int[0], worlds), task.goal, Collections.<ButtonHint>emptyList(), (keys, yaws, clicks) -> {
            if (refused[0] == 0) best[0] = quick.size();
            if (keys.length >= best[0] || refused[0] == 0) {
                refused[0]++;
                return null;
            }
            best[0] = keys.length;
            return whole(keys, yaws, start, worlds);
        }, () -> {
            if (refused[0] == 0 || told[0]) return null;
            told[0] = true;
            return new RowsParts.Whole(quick, start, new int[0], worlds);
        }).shorten(task);
        assertTrue("still " + best[0], best[0] < quick.size());
        assertTrue(refused[0] + " refused", refused[0] <= 3);
    }

    @Test
    public void aStretchWhereThePlayerHardlyMovesIsLookedAtTwice() {
        FastWorld[] worlds = {new FastWorld(-22, -4, -12, 22, 10, 80)};
        ArrayWorldAccess.fill(worlds[0], -20, -1, -10, 20, 0, 78);
        List<InputRow> rows = zigzag();
        int stands = 2 * LEG + 1;
        for (int i = 0; i < STANDS; i++) rows.add(stands, new InputRow());
        RowsParts parts = new RowsParts(new RowsParts.Whole(rows, standing(worlds[0]), new int[0], worlds), new NearGoal(0.0, 0.0, 0.0, 0.3), Collections.<ButtonHint>emptyList(), (keys, yaws, clicks) -> null);
        for (int look = 0; look < 2; look++) {
            List<RowsParts.Part> slow = parts.crawls();
            assertEquals(1, slow.size());
            assertTrue(slow.get(0).from() < stands - LEG / 2);
            assertTrue(slow.get(0).from() + slow.get(0).size() > stands + STANDS);
        }
        assertEquals(0, parts.crawls().size());
        assertEquals(0, new RowsParts(new RowsParts.Whole(zigzag(), standing(worlds[0]), new int[0], worlds), new NearGoal(0.0, 0.0, 0.0, 0.3), Collections.<ButtonHint>emptyList(), (keys, yaws, clicks) -> null).crawls().size());
    }

    @Test
    public void aCobwebIsCrossedSoonerAlsoWithAClickBehindIt() {
        FastWorld[] worlds = {new FastWorld(-22, -4, -12, 22, 10, 80)};
        ArrayWorldAccess.fill(worlds[0], -20, -1, -10, 20, 0, 78);
        for (int x = -20; x < 20; x++) worlds[0].set(x, 0, 12, block("minecraft:web", 0));
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 0; i < IDLE; i++) rows.add(row(0.0F, false));
        RowsParts.Whole plain = new RowsParts.Whole(rows, standing(worlds[0]), new int[0], worlds);
        FastPlayer[] states = RouteRows.play(rows, standing(worlds[0]), worlds).states;
        int last = IntStream.range(0, states.length).filter(i -> states[i].inWeb).max().getAsInt() + 1;
        assertEquals(1, new RowsParts(plain, new NearGoal(0.0, 0.0, 0.0, 0.3), Collections.<ButtonHint>emptyList(), (keys, yaws, clicks) -> null).webs().size());
        int click = last + 5;
        List<RowsParts.Part> webs = new RowsParts(new RowsParts.Whole(rows, standing(worlds[0]), new int[]{click}, worlds), new NearGoal(0.0, 0.0, 0.0, 0.3), Collections.<ButtonHint>emptyList(), (keys, yaws, clicks) -> null).webs();
        assertEquals(1, webs.size());
        assertEquals(click, webs.get(0).from() + webs.get(0).size());
    }

    private static BlockKind block(String id, int meta, double... box) {
        return BlockKind.of(id, meta, 0.6F, box);
    }

    private static FastWorld hatch() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        ArrayWorldAccess.fill(world, -3, 0, -3, 5, 1, 6);
        for (int x = 3; x <= 4; x++) {
            for (int z = -1; z <= 1; z++) {
                if (x != 4 || z != 0) world.set(x, 4, z, block("minecraft:stone_slab", 8, 0, 0.5, 0, 1, 1, 1));
            }
        }
        world.set(3, 1, 0, block("minecraft:stone_slab", 0, 0, 0, 0, 1, 0.5, 1));
        world.set(4, 2, 0, block("minecraft:stone_slab", 0, 0, 0, 0, 1, 0.5, 1));
        world.set(4, 3, 0, block("minecraft:iron_trapdoor", 2, 0, 0, 0, 1, 0.1875, 1));
        world.set(4, 3, 1, block("minecraft:wooden_button", 2));
        ArrayWorldAccess.fill(world, 5, 3, 0, 6, 4, 2);
        return world;
    }

    private static FastPlayer standing(FastWorld world, double y) {
        FastPlayer p = new FastPlayer();
        Movement189.on(world).setPosition(p, 0.5, y, 0.5);
        p.motionY = Vec3dCore.GROUND_REST_VELOCITY.y;
        p.onGround = true;
        p.yaw = -90.0F;
        return p;
    }

    private static RowsParts.Whole whole(RoutePresser.Pressed way, FastPlayer start, FastWorld[] plain) {
        List<InputRow> out = new ArrayList<InputRow>();
        for (int i = 0; i < way.keys.length; i++) {
            InputRow one = new InputRow();
            RouteRows.press(one, way.keys[i]);
            one.setYaw(way.yaws[i] - (i == 0 ? start.yaw : way.yaws[i - 1]));
            if (way.pitches[i] != null) {
                one.setPitchLocked(true);
                one.setPitch(way.pitches[i]);
            }
            out.add(one);
        }
        return new RowsParts.Whole(out, start, way.clicks, way.worlds.on(plain, 0));
    }

    private static int[] later(int[] keys, int by) {
        int[] out = new int[keys.length + by];
        System.arraycopy(keys, 0, out, by, keys.length);
        return out;
    }

    @Test
    public void aButtonOfALongWayIsPressedSoonerWhenThePlayerIdlesInFrontOfIt() {
        FastWorld world = hatch();
        FastWorld[] plain = new FastWorld[LONGEST + 1];
        Arrays.fill(plain, world);
        FastPlayer start = standing(world, 1.0);
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.71, 6.29, true, true), Constraint.range(Constraint.Field.Z, -0.29, 2.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 4.0)), 4.0);
        long until = System.nanoTime() + 30_000_000_000L;
        RoutePresser.Pressed[] now = {null};
        RouteEngine.Task first = new RouteEngine.Task(world, plain, start, goal, 2, () -> 0, () -> now[0] != null || System.nanoTime() > until, Thread::new);
        new PressSearch().search(first, 0.0F, false, null, found -> {
            now[0] = found;
            return true;
        });
        RoutePresser.Pressed quick = now[0];
        float[] yaws = new float[quick.yaws.length + IDLE];
        Arrays.fill(yaws, start.yaw);
        System.arraycopy(quick.yaws, 0, yaws, IDLE, quick.yaws.length);
        double[] pitches = new double[yaws.length];
        for (int i = 0; i < quick.pitches.length; i++) pitches[i + IDLE] = quick.pitches[i] == null ? 0.0 : quick.pitches[i];
        int[] clicks = Arrays.stream(quick.clicks).map(click -> click + IDLE).toArray();
        RouteEngine.Task task = new RouteEngine.Task(world, plain, start, goal, 2, () -> now[0].keys.length, () -> now[0].keys.length < quick.keys.length + IDLE / 2 || System.nanoTime() > until, Thread::new);
        now[0] = new PressSearch().pressed(task, 0.0F, false, new RoutePresser.Known(later(quick.keys, IDLE), yaws, pitches, clicks));
        new RowsParts(whole(now[0], start, plain), goal, Collections.<ButtonHint>emptyList(), (keys, turns, pressed) -> {
            RoutePresser.Pressed next = now[0].worlds.moved(start, plain, keys, turns, pressed);
            if (next == null) return null;
            now[0] = next;
            return whole(next, start, plain);
        }).shorten(task);
        assertTrue(quick.keys.length + " with idle ticks still " + now[0].keys.length, now[0].keys.length < quick.keys.length + IDLE / 2);
        assertTrue(now[0].clicks[0] < clicks[0]);
        assertTrue(GoalReach.of(goal).reached(new Played(now[0].keys, now[0].yaws, start, now[0].worlds.on(plain, 0)).end()));
    }

    @Test
    public void nothingRunsOnOnceTheTimeIsUp() throws InterruptedException {
        FastWorld world = hatch();
        FastWorld[] plain = new FastWorld[LONGEST + 1];
        Arrays.fill(plain, world);
        FastPlayer start = standing(world, 1.0);
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 4.71, 6.29, true, true), Constraint.range(Constraint.Field.Z, -0.29, 2.29, true, true),
                Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 4.0)), 4.0);
        long until = System.nanoTime() + 30_000_000_000L;
        RoutePresser.Pressed[] now = {null};
        RouteEngine.Task first = new RouteEngine.Task(world, plain, start, goal, 2, () -> 0, () -> now[0] != null || System.nanoTime() > until, Thread::new);
        new PressSearch().search(first, 0.0F, false, null, found -> {
            now[0] = found;
            return true;
        });
        RoutePresser.Pressed quick = now[0];
        float[] yaws = new float[quick.yaws.length + IDLE];
        Arrays.fill(yaws, start.yaw);
        System.arraycopy(quick.yaws, 0, yaws, IDLE, quick.yaws.length);
        double[] pitches = new double[yaws.length];
        for (int i = 0; i < quick.pitches.length; i++) pitches[i + IDLE] = quick.pitches[i] == null ? 0.0 : quick.pitches[i];
        int[] clicks = Arrays.stream(quick.clicks).map(click -> click + IDLE).toArray();
        List<Thread> crew = Collections.synchronizedList(new ArrayList<Thread>());
        long ends = System.nanoTime() + 6_000_000_000L;
        RouteEngine.Task task = new RouteEngine.Task(world, plain, start, goal, 2, () -> now[0].keys.length, () -> System.nanoTime() > ends, work -> {
            Thread t = new Thread(work);
            crew.add(t);
            return t;
        });
        now[0] = new PressSearch().pressed(task, 0.0F, false, new RoutePresser.Known(later(quick.keys, IDLE), yaws, pitches, clicks));
        new RowsParts(whole(now[0], start, plain), goal, Collections.<ButtonHint>emptyList(), (keys, turns, pressed) -> {
            RoutePresser.Pressed next = now[0].worlds.moved(start, plain, keys, turns, pressed);
            if (next == null) return null;
            now[0] = next;
            return whole(next, start, plain);
        }).shorten(task);
        long most = System.nanoTime() + 3_000_000_000L;
        for (Thread t : new ArrayList<Thread>(crew)) t.join(Math.max(1L, (most - System.nanoTime()) / 1_000_000L));
        assertEquals(0L, crew.stream().filter(Thread::isAlive).count());
    }
}
