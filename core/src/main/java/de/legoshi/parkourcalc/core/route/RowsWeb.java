package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.util.Arrays;
import java.util.Random;
import java.util.function.BooleanSupplier;

final class RowsWeb {

    static final int LEAST = 12;
    private static final int LANDINGS = 2;
    private static final int MISSES = 3;
    private static final int LONG = 40;
    private static final int LONGEST = 60;
    private static final int LATER = 24;
    private static final int TRIES = 40_000;
    private static final int CLIMBS = 3;
    private static final double SLOWS = 0.25;
    private static final double CREEPS = SLOWS * MovementRules.SPRINT_AIR_PUSH;
    private static final int ASIDE = 40;
    private static final int WAYS = 16;
    private static final int LATE = 4;
    private static final long SEED = 7L;
    private static final int FALLS = 20;
    private static final int DROPS = 6_000;
    private static final double LEVEL = 1.0e-4;
    private static final double TICK = 0.05;
    private static final double CARRY = 2.0;
    private static final double LOWER = 0.02;
    private static final double SAVES = 1.0;
    private static final double CLOSES = 0.1;
    private static final double BESIDE = 1.0;
    private static final double MISSED = 1000.0;
    private static final double CAUGHT = 100.0;
    private static final double DEEP = 0.01;
    private static final double HALF = 0.3;
    private static final double TALL = 1.8;
    private static final double[] TURNS = {40.0, 8.0, 1.0};
    private static final int RUN = FastMovement.W | FastMovement.SPRINT;
    private static final int[] RUNS = {RUN, RUN | FastMovement.A, RUN | FastMovement.D};
    private static final double[] HEADINGS = {0.0, -45.0, 45.0};

    private final FastWorld[] worlds;
    private final BooleanSupplier over;
    private final RouteEngine.Found found;
    private final Movement189 movement;
    private final Random random = new Random(SEED);
    private final FastPlayer player = new FastPlayer();
    private Played way;
    private FastPlayer out;
    private int start;
    private FastPlayer land;
    private double creep;
    private double sink;

    private static final class Entry {
        private final int[] keys;
        private final float[] yaws;
        private int size;
        private double ticks = Double.POSITIVE_INFINITY;
        private int caught;

        private Entry(int room) {
            keys = new int[room];
            yaws = new float[room];
        }

        private void copies(Entry other) {
            System.arraycopy(other.keys, 0, keys, 0, keys.length);
            System.arraycopy(other.yaws, 0, yaws, 0, yaws.length);
            size = other.size;
            ticks = other.ticks;
            caught = other.caught;
        }
    }

    RowsWeb(FastWorld[] worlds, BooleanSupplier over, RouteEngine.Found found) {
        this.worlds = worlds;
        this.over = over;
        this.found = found;
        movement = Movement189.on(worlds[0]);
    }

    void enters(Played from) {
        way = from;
        for (int misses = 0; misses < Math.min(MISSES, 1 + longest() / LONG) && !over.getAsBoolean(); ) misses = enters() ? 0 : misses + 1;
    }

    private int longest() {
        int most = 0;
        int size = 0;
        for (FastPlayer state : way.states) {
            size = state.inWeb ? size + 1 : 0;
            most = Math.max(most, size);
        }
        return most;
    }

    private boolean enters() {
        int n = way.keys.length;
        boolean isSteady = ModelReplay.steady(worlds, 0, n) != null;
        for (int in = 1; in < n && isSteady; in++) {
            if (!way.states[in].inWeb || way.states[in - 1].inWeb) continue;
            int last = in;
            while (last < n && way.states[last].inWeb) last++;
            if (over.getAsBoolean()) return false;
            if (last - in >= LEAST && last < n && sooner(in, last)) return true;
            in = last;
        }
        return false;
    }

    private boolean sooner(int in, int last) {
        out = way.states[last];
        FastPlayer middle = way.states[(in + last) / 2];
        FastPlayer next = way.states[(in + last) / 2 + 1];
        creep = Math.max(CREEPS, Far.of(next.posX - middle.posX, next.posZ - middle.posZ));
        sink = (way.states[in].posY - out.posY) / (last - in);
        int joint = last;
        while (joint < way.keys.length && joint - last < FALLS && !way.states[joint].onGround) joint++;
        return sooner(in, last, joint, false) || way.states[joint].onGround && sooner(in, last, joint, true);
    }

    private boolean sooner(int in, int last, int joint, boolean passes) {
        land = passes ? way.states[joint] : null;
        int from = in;
        for (int landings = 0; landings < LANDINGS && from > 0; landings++) {
            do from--; while (from > 0 && !(way.states[from].onGround && !way.states[from - 1].onGround));
            if (in - from > LONGEST) return false;
            start = from;
            Entry best = climbs(in);
            if (best.ticks < (passes ? joint : last) - from - SAVES && (passes ? passes(best, joint) : creeps(best, in, last))) return true;
        }
        return false;
    }

    private Entry climbs(int in) {
        int room = in - start + LATER;
        Entry first = new Entry(room);
        for (int i = 0; i < room; i++) {
            int at = Math.min(start + i, in - 1);
            first.keys[i] = way.keys[at];
            first.yaws[i] = way.yaws[at];
        }
        first.size = room;
        flies(first);
        Entry best = new Entry(room);
        best.copies(first);
        Entry now = new Entry(room);
        Entry next = new Entry(room);
        for (int climb = 0; climb < CLIMBS; climb++) {
            now.copies(climb == CLIMBS - 1 ? best : first);
            for (int i = 0; i < TRIES; i++) {
                if ((i & 255) == 0 && over.getAsBoolean()) return best;
                next.copies(now);
                changes(next);
                flies(next);
                double heat = 4.0 * Math.pow(1.0 - (double) i / TRIES, 2.0);
                if (next.ticks < now.ticks - heat * Math.log(1.0 - random.nextDouble()) * 0.5) now.copies(next);
                if (now.ticks < best.ticks) best.copies(now);
            }
        }
        return best;
    }

    private void changes(Entry entry) {
        int most = Math.min(entry.size, Math.max(2, entry.caught));
        for (int more = 1 + random.nextInt(3); more > 0; more--) {
            int a = random.nextInt(most);
            int b = random.nextInt(3) == 0 ? entry.size : Math.min(entry.size, a + 1 + random.nextInt(most));
            switch (random.nextInt(7)) {
                case 0:
                    System.arraycopy(entry.keys, a, entry.keys, a + 1, entry.size - a - 1);
                    System.arraycopy(entry.yaws, a, entry.yaws, a + 1, entry.size - a - 1);
                    entry.keys[a] &= ~FastMovement.JUMP;
                    break;
                case 1:
                    System.arraycopy(entry.keys, a + 1, entry.keys, a, entry.size - a - 1);
                    System.arraycopy(entry.yaws, a + 1, entry.yaws, a, entry.size - a - 1);
                    break;
                case 2:
                    int kind = random.nextInt(RUNS.length);
                    for (int i = a; i < b; i++) {
                        double heading = heading(entry, i);
                        entry.keys[i] = RUNS[kind] | entry.keys[i] & FastMovement.JUMP;
                        entry.yaws[i] = (float) (heading + HEADINGS[kind]);
                    }
                    break;
                case 3:
                    entry.keys[a] ^= FastMovement.JUMP;
                    break;
                default:
                    float turn = (float) (random.nextGaussian() * TURNS[random.nextInt(TURNS.length)]);
                    for (int i = a; i < b; i++) entry.yaws[i] += turn;
            }
        }
    }

    private static double heading(Entry entry, int at) {
        for (int i = 0; i < RUNS.length; i++) if ((entry.keys[at] & ~FastMovement.JUMP) == RUNS[i]) return entry.yaws[at] - HEADINGS[i];
        return entry.yaws[at];
    }

    private void flies(Entry entry) {
        player.copyFrom(way.states[start]);
        player.follows = false;
        entry.ticks = Double.POSITIVE_INFINITY;
        entry.caught = entry.size;
        double caught = 0.0;
        for (int i = 0; i < entry.size; i++) {
            step(player, entry.keys[i], entry.yaws[i], start + i);
            if (land != null) {
                if (lands(entry, i + 1, caught)) return;
                caught += player.inWeb ? CAUGHT + depth(ModelReplay.at(worlds, start + i)) / DEEP : 0.0;
                player.inWeb = false;
            }
            if (!player.inWeb) continue;
            double creeps = Far.of(out.posX - player.posX - SLOWS * player.motionX, out.posZ - player.posZ - SLOWS * player.motionZ) / creep;
            entry.caught = i + 1;
            if (player.posY - creeps * sink >= out.posY - LOWER) entry.ticks = i + 1 + creeps;
            return;
        }
    }

    private boolean lands(Entry entry, int ticks, double caught) {
        double off = Far.of(player.posX - land.posX, player.posZ - land.posZ);
        if (!player.onGround || Math.abs(player.posY - land.posY) > LEVEL || off > BESIDE) {
            entry.ticks = Math.min(entry.ticks, MISSED + caught + (off + Math.abs(player.posY - land.posY)) / CLOSES);
            return false;
        }
        entry.caught = ticks;
        entry.ticks = ticks + caught + (off + CARRY * Far.of(player.motionX - land.motionX, player.motionZ - land.motionZ)) / CLOSES;
        return true;
    }

    private double depth(FastWorld world) {
        double most = 0.0;
        for (int x = (int) Math.floor(player.posX - HALF); x <= (int) Math.floor(player.posX + HALF); x++) {
            for (int z = (int) Math.floor(player.posZ - HALF); z <= (int) Math.floor(player.posZ + HALF); z++) {
                for (int y = (int) Math.floor(player.posY); y <= (int) Math.floor(player.posY + TALL); y++) {
                    BlockKind kind = world.at(x, y, z);
                    if (kind == null || !kind.has(BlockKind.WEB)) continue;
                    double wide = Math.min(Math.min(player.posX + HALF - x, x + 1 - player.posX + HALF), Math.min(player.posZ + HALF - z, z + 1 - player.posZ + HALF));
                    most = Math.max(most, Math.min(wide, Math.min(player.posY + TALL - y, y + 1 - player.posY)));
                }
            }
        }
        return most;
    }

    private boolean passes(Entry best, int joint) {
        int most = joint - start;
        int[] keys = new int[most + LATE];
        float[] yaws = new float[most + LATE];
        FastPlayer p = way.states[start].copy();
        p.follows = false;
        for (int at = 0; at < best.caught; at++) {
            step(p, best.keys[at], best.yaws[at], start + at);
            keys[at] = best.keys[at];
            yaws[at] = p.yaw;
        }
        return best.caught < most && joins(p, keys, yaws, best.caught, joint);
    }

    private void step(FastPlayer p, int key, float yaw, int at) {
        p.yaw = FacingTurn.follow(p.yaw, yaw);
        movement.world(ModelReplay.at(worlds, at));
        movement.tick(p, key);
    }

    private boolean creeps(Entry best, int in, int last) {
        int most = last - start;
        int n = way.keys.length;
        int[] keys = new int[most + FALLS + LATE];
        float[] yaws = new float[most + FALLS + LATE];
        FastPlayer p = way.states[start].copy();
        p.follows = false;
        int at = 0;
        for (; at < best.caught; at++) {
            step(p, best.keys[at], best.yaws[at], start + at);
            keys[at] = best.keys[at];
            yaws[at] = p.yaw;
        }
        int middle = (in + last) / 2;
        FastPlayer a = way.states[middle];
        FastPlayer b = way.states[middle + 1];
        double lean = way.yaws[middle] - Math.toDegrees(Math.atan2(b.posZ - a.posZ, b.posX - a.posX));
        double aside = Double.NaN;
        while (p.inWeb && at < most) {
            if (Double.isNaN(aside) && Far.of(out.posX - p.posX, out.posZ - p.posZ) < creep) aside = aside(p, way.keys[middle], lean, start + at);
            float yaw = (float) (Double.isNaN(aside) ? Math.toDegrees(Math.atan2(out.posZ - p.posZ, out.posX - p.posX)) + lean : aside);
            step(p, way.keys[middle], yaw, start + at);
            keys[at] = way.keys[middle];
            yaws[at++] = p.yaw;
        }
        if (p.inWeb || at >= most) return false;
        int joint = last;
        if (Math.abs(p.posY - out.posY) > LEVEL) {
            while (joint < n && joint - last < FALLS && !way.states[joint].onGround) joint++;
            if (!way.states[joint].onGround) return false;
            at = falls(p, way.states[joint], keys, yaws, at);
            if (at < 0) return false;
            p = player.copy();
            p.follows = false;
        }
        return joins(p, keys, yaws, at, joint);
    }

    private boolean joins(FastPlayer p, int[] keys, float[] yaws, int at, int joint) {
        int n = way.keys.length;
        int[] oldKeys = Arrays.copyOfRange(way.keys, joint, n);
        float[] oldYaws = Arrays.copyOfRange(way.yaws, joint, n);
        FastPlayer[] states = Arrays.copyOfRange(way.states, joint, n + 1);
        FastWorld[] seen = new FastWorld[oldKeys.length + 1];
        Arrays.fill(seen, ModelReplay.at(worlds, n));
        RowsReturn.Result back = RowsReturn.after(seen, p, oldKeys, oldYaws, states, 0, over);
        for (int more = 0; back.keys == null && more < Math.min(LATE, oldKeys.length) && joint - start - at > 1; more++) {
            step(p, oldKeys[more], oldYaws[more], start + at);
            keys[at] = oldKeys[more];
            yaws[at++] = p.yaw;
            back = RowsReturn.after(seen, p, oldKeys, oldYaws, states, 0, over);
        }
        int saved = joint - start - at;
        if (back.keys == null || saved <= 0) return false;
        int size = n - saved;
        int[] allKeys = new int[size];
        float[] allYaws = new float[size];
        System.arraycopy(way.keys, 0, allKeys, 0, start);
        System.arraycopy(way.yaws, 0, allYaws, 0, start);
        System.arraycopy(keys, 0, allKeys, start, at);
        System.arraycopy(yaws, 0, allYaws, start, at);
        System.arraycopy(oldKeys, 0, allKeys, start + at, oldKeys.length);
        System.arraycopy(FacingTurn.turned(p.yaw, oldYaws), 0, allYaws, start + at, oldYaws.length);
        System.arraycopy(back.keys, 0, allKeys, start + at, back.keys.length);
        System.arraycopy(back.yaws, 0, allYaws, start + at, back.yaws.length);
        if (!found.take(allKeys, allYaws)) return false;
        way = new Played(allKeys, allYaws, way.states[0], worlds);
        return true;
    }

    private double aside(FastPlayer from, int key, double lean, int at) {
        double best = lean;
        int least = ASIDE;
        for (int i = 0; i < WAYS; i++) {
            double yaw = 360.0 * i / WAYS + lean;
            player.copyFrom(from);
            player.follows = false;
            int t = 0;
            while (player.inWeb && t < least) step(player, key, (float) yaw, at + t++);
            if (player.inWeb || t >= least) continue;
            least = t;
            best = yaw;
        }
        return best;
    }

    private int falls(FastPlayer from, FastPlayer to, int[] keys, float[] yaws, int at) {
        int[] pressed = new int[FALLS];
        float[] facings = new float[FALLS];
        int[] bestPressed = new int[FALLS];
        float[] bestFacings = new float[FALLS];
        double heading = Math.toDegrees(Math.atan2(to.posZ - from.posZ, to.posX - from.posX)) - 90.0;
        double least = Double.POSITIVE_INFINITY;
        int size = 0;
        for (int i = 0; i < DROPS; i++) {
            boolean near = i > DROPS / 2;
            for (int t = 0; t < FALLS; t++) {
                boolean changes = !near || random.nextInt(3) == 0;
                pressed[t] = near ? bestPressed[t] : random.nextInt(3) == 0 ? 0 : random.nextInt(3) == 0 ? FastMovement.W : RUN;
                facings[t] = near ? bestFacings[t] + (changes ? (float) (random.nextGaussian() * TURNS[random.nextInt(TURNS.length)]) : 0.0F) : (float) (heading + random.nextDouble() * 360.0);
            }
            int fell = falls(from, pressed, facings, at);
            double off = fell == 0 || Math.abs(player.posY - to.posY) > LEVEL ? Double.POSITIVE_INFINITY : fell * TICK + Far.of(player.posX - to.posX, player.posZ - to.posZ) + CARRY * Far.of(player.motionX - to.motionX, player.motionZ - to.motionZ);
            if (off >= least) continue;
            least = off;
            size = fell;
            System.arraycopy(pressed, 0, bestPressed, 0, FALLS);
            System.arraycopy(facings, 0, bestFacings, 0, FALLS);
        }
        if (size == 0) return -1;
        falls(from, bestPressed, bestFacings, at);
        float yaw = from.yaw;
        for (int t = 0; t < size; t++) {
            yaw = FacingTurn.follow(yaw, bestFacings[t]);
            keys[at + t] = bestPressed[t];
            yaws[at + t] = yaw;
        }
        return at + size;
    }

    private int falls(FastPlayer from, int[] pressed, float[] facings, int at) {
        player.copyFrom(from);
        player.follows = false;
        for (int t = 0; t < FALLS; t++) {
            step(player, pressed[t], facings[t], start + at + t);
            if (player.onGround) return t + 1;
        }
        return 0;
    }
}
