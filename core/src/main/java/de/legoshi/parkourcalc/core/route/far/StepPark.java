package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

final class StepPark {

    static final int AFTER = 5;
    private static final double EXACT = 1.5e-3;
    private static final int MOST = 700;
    private static final int STEERS = 200;
    private static final int TAPS = 460;
    private static final int SETTLES = 14;
    private static final int HEADINGS = 16;
    private static final int TAP_HEADINGS = 720;
    private static final int ROUNDS = 6;
    private static final int STANDS = 20;
    private static final int MOST_JUMPS = 60;
    private static final long JUMPS_NANOS = 300_000_000L;
    private static final double WITHIN = 0.2;
    private static final double MOST_FALL = 0.9;
    private static final double[] AROUND = {0.35, 0.8};
    private static final float FULL_TURN = 360.0F;
    private static final float LEAST_TURN = 0.004F;
    private static final int SPOTS = 3;
    private static final int STAYS = 20;
    private static final double OUT = 0.15;
    private static final double INSIDE = 1.0e-4;
    private static final double TALL = 1.8;
    private static final double SLIDES = 0.05;
    private static final double RESTING = -0.0784000015258789;
    private static final double NEAR = 0.12;
    private static final double CELL = 0.25;
    private static final int FAR = 160;
    private static final int TIGHT = 3;
    private static final double[] ROOMS = {0.12, 0.0};
    private static final double SOMEWHERE = 0.35;
    private static final double CLOSE = 1.0e-5;
    private static final double SAME_HEIGHT = 1.0e-6;
    private static final double FALLS = 100.0;
    private static final double WIDER = 1.0 + 1.0e-9;
    private static final int[][] TURNS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {-1, -1}, {1, -1}, {-1, 1}};

    static final class Stop {
        final int[] keys;
        final float[] yaws;
        final FastPlayer player;

        private Stop(int[] keys, float[] yaws, FastPlayer player) {
            this.keys = keys;
            this.yaws = yaws;
            this.player = player;
        }
    }

    private final StepWorlds worlds;
    private final int since;
    private final double x;
    private final double y;
    private final double z;
    private final int[] keys = new int[MOST];
    private final float[] yaws = new float[MOST];
    private final Movement189 movement;
    private final FastPlayer trial = new FastPlayer();
    private FastPlayer p;
    private int ticks;
    private final String from;

    private StepPark(StepWorlds worlds, StepArrival at, double x, double y, double z) {
        this.worlds = worlds;
        this.since = at.tick;
        this.x = x;
        this.y = y;
        this.z = z;
        this.p = at.player.copy();
        this.from = RouteWhy.on() ? p.describe() : "";
        this.movement = Movement189.on(worlds.at(at.tick));
    }

    static int[] both(int[] first, int[] then) {
        int[] out = Arrays.copyOf(first, first.length + then.length);
        System.arraycopy(then, 0, out, first.length, then.length);
        return out;
    }

    static float[] both(float[] first, float[] then) {
        float[] out = Arrays.copyOf(first, first.length + then.length);
        System.arraycopy(then, 0, out, first.length, then.length);
        return out;
    }

    static boolean rests(FastPlayer p) {
        return p.onGround && p.motionX == 0.0 && p.motionZ == 0.0;
    }

    static FastPlayer rests(FastWorld world, StepGround ground, StepLand.Node node, FastPlayer like) {
        return rests(world, ground, node, like, node, 0);
    }

    static FastPlayer rests(FastWorld world, StepGround ground, StepLand.Node node, FastPlayer like, StepLand.Node towards, int round) {
        List<double[]> spots = new ArrayList<double[]>();
        spots.add(new double[]{node.x, node.z});
        for (double[] rect : node.rects) {
            for (int i = 0; i < SPOTS * SPOTS; i++) {
                spots.add(new double[]{rect[0] - OUT + (rect[1] - rect[0] + 2.0 * OUT) * (i % SPOTS) / (SPOTS - 1), rect[2] - OUT + (rect[3] - rect[2] + 2.0 * OUT) * (i / SPOTS) / (SPOTS - 1)});
            }
        }
        if (round > 0) {
            Comparator<double[]> nearest = Comparator.comparingDouble(spot -> Math.hypot(spot[0] - towards.x, spot[1] - towards.z));
            spots.sort(round % 2 == 1 ? nearest : nearest.reversed());
        }
        for (double[] spot : spots) {
            FastPlayer p = rests(world, node, like, spot);
            StepLand.Node under = p == null ? null : ground.under(p, world);
            if (under != null && under.part == node.part) {
                return p;
            }
        }
        return null;
    }

    static FastPlayer rests(FastWorld world, StepLand.Node node, FastPlayer like, double[] spot) {
        if (!free(world, spot[0], node.height, spot[1])) {
            return null;
        }
        FastPlayer p = like.copy();
        Movement189 movement = Movement189.on(world);
        movement.setPosition(p, spot[0], node.height, spot[1]);
        p.motionX = 0.0;
        p.motionY = RESTING;
        p.motionZ = 0.0;
        p.onGround = true;
        p.inWeb = false;
        p.inWater = false;
        p.sprinting = false;
        p.sneaking = false;
        p.jumpTicks = 0;
        p.fallDistance = 0;
        for (int i = 0; i < STAYS; i++) {
            movement.tick(p, 0);
        }
        return rests(p) && !p.inWeb && !p.inWater && Math.hypot(p.posX - spot[0], p.posZ - spot[1]) < SLIDES ? p : null;
    }

    static boolean free(FastWorld world, double x, double y, double z) {
        double half = MovementRules.HALF_WIDTH - INSIDE;
        for (int bx = (int) Math.floor(x - half); bx <= Math.floor(x + half); bx++) {
            for (int by = (int) Math.floor(y) - 1; by <= Math.floor(y + TALL); by++) {
                for (int bz = (int) Math.floor(z - half); bz <= Math.floor(z + half); bz++) {
                    BlockKind kind = world.at(bx, by, bz);
                    double[] boxes = kind == null || kind.boxes == null ? new double[0] : kind.boxes;
                    for (int i = 0; i + 5 < boxes.length; i += 6) {
                        if (bx + boxes[i] < x + half && bx + boxes[i + 3] > x - half && by + boxes[i + 1] < y + TALL - INSIDE && by + boxes[i + 4] > y + INSIDE && bz + boxes[i + 2] < z + half && bz + boxes[i + 5] > z - half) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    static Stop stops(StepWorlds worlds, StepArrival at) {
        StepPark park = new StepPark(worlds, at, at.node.x, at.node.height, at.node.z);
        if (!park.settles()) {
            park.steers(SOMEWHERE, true);
        }
        return park.ends(false);
    }

    static Stop onto(StepWorlds worlds, StepArrival at, FastPlayer spot) {
        for (int i = -1; i < TURNS.length * AROUND.length; i++) {
            StepPark park = new StepPark(worlds, at, spot.posX, spot.posY, spot.posZ);
            if (i >= 0) {
                double off = AROUND[i / TURNS.length];
                StepPark first = new StepPark(worlds, at, spot.posX + off * TURNS[i % TURNS.length][0], spot.posY, spot.posZ + off * TURNS[i % TURNS.length][1]);
                if (!first.steers(NEAR, false)) {
                    continue;
                }
                park.goesOn(first);
            }
            if (park.steers(NEAR, false)) {
                return park.taps();
            }
            Stop round = i < 0 ? walks(worlds, at, spot) : null;
            if (round != null) {
                return round;
            }
        }
        return jumps(worlds, at, spot);
    }

    private static Stop walks(StepWorlds worlds, StepArrival at, FastPlayer spot) {
        for (double room : ROOMS) {
            Stop out = walks(worlds, at, spot, corners(worlds.at(at.tick), at, spot, room));
            if (out != null) {
                return out;
            }
        }
        return null;
    }

    private static Stop walks(StepWorlds worlds, StepArrival at, FastPlayer spot, List<double[]> corners) {
        StepPark park = null;
        for (int i = 0; i < corners.size(); i++) {
            StepPark next = new StepPark(worlds, at, corners.get(i)[0], spot.posY, corners.get(i)[1]);
            if (park != null) {
                next.goesOn(park);
            }
            if (!next.steers(NEAR, false)) {
                return null;
            }
            park = next;
        }
        return park == null ? null : park.taps();
    }

    static List<double[]> corners(FastWorld world, StepArrival at, FastPlayer spot, double room) {
        int side = 2 * FAR + 1;
        int first = FAR * side + FAR;
        int east = (int) Math.round((at.player.posX - spot.posX) / CELL);
        int south = (int) Math.round((at.player.posZ - spot.posZ) / CELL);
        List<double[]> out = new ArrayList<double[]>();
        if (Math.abs(at.player.posY - spot.posY) > SAME_HEIGHT || Math.max(Math.abs(east), Math.abs(south)) > FAR) {
            return out;
        }
        int start = first + east * side + south;
        int[] next = new int[side * side];
        next[first] = first + 1;
        next[start] = start == first ? next[first] : 0;
        ArrayDeque<Integer> open = new ArrayDeque<Integer>(Collections.singletonList(first));
        while (!open.isEmpty() && next[start] == 0) {
            int cell = open.poll();
            for (int[] turn : TURNS) {
                int toEast = cell / side + turn[0];
                int toSouth = cell % side + turn[1];
                int to = toEast * side + toSouth;
                if (toEast < 0 || toSouth < 0 || toEast >= side || toSouth >= side || next[to] != 0) {
                    continue;
                }
                next[to] = to == start || stands(world, at.node, spot, spot.posX + (toEast - FAR) * CELL, spot.posZ + (toSouth - FAR) * CELL, Math.min(apart(to, first, side), apart(to, start, side)) <= TIGHT ? 0.0 : room) ? cell + 1 : -1;
                if (next[to] > 0) {
                    open.add(to);
                }
            }
        }
        int cell = start;
        while (next[start] > 0 && cell != first) {
            int ahead = next[cell] - 1;
            for (int far = ahead; ahead != first && sees(next, side, cell, next[far] - 1); far = next[far] - 1) {
                ahead = next[far] - 1;
                if (ahead == first) {
                    break;
                }
            }
            cell = ahead;
            out.add(new double[]{spot.posX + (cell / side - FAR) * CELL, spot.posZ + (cell % side - FAR) * CELL});
        }
        return out;
    }

    private static int apart(int one, int other, int side) {
        return Math.max(Math.abs(one / side - other / side), Math.abs(one % side - other % side));
    }

    private static boolean sees(int[] next, int side, int from, int to) {
        int east = to / side - from / side;
        int south = to % side - from % side;
        int most = 2 * Math.max(Math.abs(east), Math.abs(south));
        for (int i = 1; i < most; i++) {
            if (next[(from / side + (int) Math.round((double) east * i / most)) * side + from % side + (int) Math.round((double) south * i / most)] <= 0) {
                return false;
            }
        }
        return true;
    }

    private static boolean stands(FastWorld world, StepLand.Node node, FastPlayer spot, double x, double z, double room) {
        if (room > 0.0 && !(free(world, x - room, spot.posY, z) && free(world, x + room, spot.posY, z) && free(world, x, spot.posY, z - room) && free(world, x, spot.posY, z + room))) {
            return false;
        }
        FastPlayer rest = rests(world, node, spot, new double[]{x, z});
        return rest != null && Math.abs(rest.posY - spot.posY) < SAME_HEIGHT;
    }

    private static Stop jumps(StepWorlds worlds, StepArrival at, FastPlayer spot) {
        StepPark park = new StepPark(worlds, at, spot.posX, spot.posY, spot.posZ);
        long until = System.nanoTime() + JUMPS_NANOS;
        boolean[] there = {false};
        BooleanSupplier ends = () -> there[0] || System.nanoTime() > until;
        HopSearch search = new HopSearch(HopScenes.narrow(), true, worlds.from(at.tick), at.player.copy(), HopGoal.stand(spot.posX - WITHIN, spot.posX + WITHIN, spot.posZ - WITHIN, spot.posZ + WITHIN, spot.posY), ends, (keys, yaws, line) -> {
            if (!there[0] && keys.length <= MOST_JUMPS) {
                for (int i = 0; i < keys.length; i++) {
                    park.tick(keys[i], yaws[i]);
                }
                there[0] = true;
            }
            return true;
        });
        search.shorterThan(MOST_JUMPS);
        search.run(ends);
        boolean near = there[0] && park.steers(NEAR, false);
        if (!near && RouteWhy.on()) {
            RouteWhy.says("PARK from %s never gets to %.4f %.2f %.4f, jump %b, ends %s", park.from, spot.posX, spot.posY, spot.posZ, there[0], park.p.describe());
        }
        return near ? park.taps() : null;
    }

    private void goesOn(StepPark before) {
        System.arraycopy(before.keys, 0, keys, 0, before.ticks);
        System.arraycopy(before.yaws, 0, yaws, 0, before.ticks);
        ticks = before.ticks;
        p = before.p;
    }

    private Stop taps() {
        for (int round = 0; round < ROUNDS && ticks < TAPS && off(p) > CLOSE; round++) {
            for (float yaw : pair()) {
                taps(p, ticks, yaw, true);
            }
        }
        return ends(true);
    }

    static Stop same(StepWorlds worlds, StepArrival at, FastPlayer spot, Stop before) {
        StepPark park = new StepPark(worlds, at, spot.posX, spot.posY, spot.posZ);
        for (int i = 0; i < before.keys.length; i++) {
            park.tick(before.keys[i], before.yaws[i]);
        }
        return park.ends(true);
    }

    static Stop again(StepWorlds worlds, StepArrival at, FastPlayer spot, Stop before, int side) {
        if (before.keys.length + 2 * SETTLES > TAPS) {
            return null;
        }
        double turn = Math.PI / 4.0 + Math.PI * side * 0.75;
        StepPark park = new StepPark(worlds, at, spot.posX + CLOSE * Math.cos(turn), spot.posY, spot.posZ + CLOSE * Math.sin(turn));
        System.arraycopy(before.keys, 0, park.keys, 0, before.keys.length);
        System.arraycopy(before.yaws, 0, park.yaws, 0, before.keys.length);
        park.ticks = before.keys.length;
        park.p = before.player.copy();
        for (float yaw : park.pair()) {
            park.taps(park.p, park.ticks, yaw, true);
        }
        return park.ends(true);
    }

    private Stop ends(boolean exact) {
        FastWorld[] later = worlds.later(since + ticks);
        int changes = 0;
        for (int i = 1; later != null && i < later.length; i++) {
            changes = later[i] != later[i - 1] ? i : changes;
        }
        while (changes-- > 0 && ticks < MOST) {
            tick(0, p.yaw);
        }
        boolean fits = rests(p) && Math.abs(p.posY - y) < SAME_HEIGHT && (!exact || off(p) < EXACT);
        if (!fits && RouteWhy.on()) {
            RouteWhy.says("PARK from %s misses %.4f %.2f %.4f by %.5f after %d ticks, ends %s", from, x, y, z, off(p), ticks, p.describe());
        }
        return fits ? new Stop(Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), p) : null;
    }

    private boolean settles() {
        FastPlayer q = p.copy();
        for (int i = 0; i < SETTLES; i++) {
            worlds.tick(movement, q, since + i, 0, p.yaw);
        }
        if (!rests(q) || Math.abs(q.posY - y) > SAME_HEIGHT) {
            return false;
        }
        Arrays.fill(yaws, 0, SETTLES, p.yaw);
        ticks = SETTLES;
        p = q;
        return true;
    }

    private boolean steers(double near, boolean anywhere) {
        double closest = Double.POSITIVE_INFINITY;
        double deepest = MOST_FALL + Math.abs(p.posY - y);
        int began = ticks;
        int gained = ticks;
        while (!(rests(p) && (anywhere && ticks > 0 && Math.abs(p.posY - y) < SAME_HEIGHT || off(p) < near))) {
            if (ticks - began >= STEERS || ticks >= TAPS || ticks - gained > STANDS || Math.abs(p.posY - y) > deepest) {
                return false;
            }
            double least = Double.POSITIVE_INFINITY;
            float yaw = p.yaw;
            int key = 0;
            for (int i = 0; i <= 3 * HEADINGS + 1; i++) {
                int held = i > 2 * HEADINGS ? FastMovement.SNEAK : 0;
                int one = i == 0 ? 0 : i <= HEADINGS ? FastMovement.W : i > 3 * HEADINGS ? FastMovement.SNEAK : FastMovement.W | FastMovement.SNEAK;
                float turn = i == 0 || i > 3 * HEADINGS ? p.yaw : FULL_TURN * (i % HEADINGS) / HEADINGS;
                trial.copyFrom(p);
                worlds.tick(movement, trial, since + ticks, one, turn);
                for (int later = 1; later < SETTLES; later++) {
                    worlds.tick(movement, trial, since + ticks + later, held, turn);
                }
                double off = off(trial) + FALLS * Math.abs(trial.posY - y);
                if (off < least - SAME_HEIGHT) {
                    least = off;
                    key = one;
                    yaw = turn;
                }
            }
            if (least < closest - EXACT) {
                closest = least;
                gained = ticks;
            }
            tick(key, yaw);
        }
        return true;
    }

    private void tick(int key, float yaw) {
        keys[ticks] = key;
        yaws[ticks] = yaw;
        worlds.tick(movement, p, since + ticks, key, yaw);
        ticks++;
    }

    private double off(FastPlayer at) {
        return Math.hypot(at.posX - x, at.posZ - z);
    }

    private void taps(FastPlayer at, int from, float yaw, boolean real) {
        for (int i = 0; i < SETTLES; i++) {
            int key = i == 0 ? FastMovement.W | FastMovement.SNEAK : i < SETTLES - 1 ? FastMovement.SNEAK : 0;
            if (real) {
                tick(key, yaw);
            } else {
                worlds.tick(movement, at, since + from + i, key, yaw);
            }
        }
    }

    private double off(float first, float second) {
        trial.copyFrom(p);
        taps(trial, ticks, first, false);
        taps(trial, ticks + SETTLES, second, false);
        return off(trial) + FALLS * Math.abs(trial.posY - y);
    }

    private float[] pair(double[] east, double[] south) {
        float[] out = {0.0F, 0.0F};
        double least = Double.POSITIVE_INFINITY;
        double most = Double.POSITIVE_INFINITY;
        for (int i = 0; i < TAP_HEADINGS; i++) {
            for (int k = i; k < TAP_HEADINGS; k++) {
                double offX = east[i] + east[k] - x + p.posX;
                double offZ = south[i] + south[k] - z + p.posZ;
                double off = offX * offX + offZ * offZ > most ? least : Math.hypot(offX, offZ);
                if (off < least) {
                    most = off * off * WIDER;
                    least = off;
                    out = new float[]{FULL_TURN * i / TAP_HEADINGS, FULL_TURN * k / TAP_HEADINGS};
                }
            }
        }
        return out;
    }

    private static double[] unheld(double[] east, double[] south, double[] side) {
        double[] out = new double[TAP_HEADINGS];
        for (int i = 0; i < TAP_HEADINGS; i++) {
            int back = (i + TAP_HEADINGS / 2) % TAP_HEADINGS;
            out[i] = Math.hypot(east[back], south[back]) > Math.hypot(east[i], south[i]) ? -side[back] : side[i];
        }
        return out;
    }

    private float[] pair() {
        double[] east = new double[TAP_HEADINGS];
        double[] south = new double[TAP_HEADINGS];
        for (int i = 0; i < TAP_HEADINGS; i++) {
            trial.copyFrom(p);
            taps(trial, ticks, FULL_TURN * i / TAP_HEADINGS, false);
            east[i] = trial.posX - p.posX;
            south[i] = trial.posZ - p.posZ;
        }
        float[] out = {0.0F, 0.0F};
        double least = Double.POSITIVE_INFINITY;
        for (boolean unheld : new boolean[]{false, true}) {
            float[] both = unheld ? pair(unheld(east, south, east), unheld(east, south, south)) : pair(east, south);
            for (float[] one : new float[][]{both, {both[1], both[0]}}) {
                double off = off(one[0], one[1]);
                if (off < least) {
                    least = off;
                    out = one;
                }
            }
        }
        for (float turn = FULL_TURN / TAP_HEADINGS; turn > LEAST_TURN; turn *= 0.5F) {
            for (int[] way : TURNS) {
                float[] next = {out[0] + turn * way[0], out[1] + turn * way[1]};
                double off = off(next[0], next[1]);
                if (off < least) {
                    least = off;
                    out = next;
                }
            }
        }
        return out;
    }
}
