package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.anglesolver.solver.Constants;
import de.legoshi.parkourcalc.core.anglesolver.solver.McSineTable;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

final class CardWorld {

    private static final int NEAR_LADDER = 1 << 22;
    private static final int NEAR_WEB = 1 << 23;
    private static final int NEAR_SOUL_SAND = 1 << 24;
    private static final int NEAR_WATER = 1 << 25;
    private static final int NEAR_LAVA = 1 << 26;
    private static final int NEAR_SPRING = 1 << 27;
    private static final int NEAR_SLIP = 1 << 28;
    private static final int NEAR_OUT_OF_CELL = 1 << 29;
    private static final int NEAR_HATCH = 1 << 30;
    private static final int NEAR_TALL = 1 << 31;
    private static final int BOXED = 1;
    private static final int TALL = 1 << 1;
    private static final int FULL = 1 << 2;
    private static final int SHAPES = BOXED | TALL | FULL;
    private static final int LAYERS = 6;
    private static final int COLUMNS = 9;
    private static final float PLAIN_SLIP = 0.6F;
    private static final double GRAINS = 64.0D;
    private static final int MOST_GRAIN = 255;
    private static final int MOST_BOXES = 16;
    private static final int RUNGS = 1 << 25;
    private static final int CUBE = 1 << 26;
    private static final int MOST_SHAPES = 1 << 12;
    private static final long MOST_CELLS = 1L << 22;
    private static final int SPEEDS = 516;

    static final class Unfit extends RuntimeException {
        Unfit(String why) {
            super(why);
        }
    }

    static final class Box {
        private static final int SIDE = 9;
        private static final int BELOW = 16;
        private static final int ABOVE = 12;

        final int minX, minY, minZ, maxX, maxY, maxZ;

        Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {
            this.minX = minX;
            this.minY = minY;
            this.minZ = minZ;
            this.maxX = maxX;
            this.maxY = maxY;
            this.maxZ = maxZ;
        }

        static Box around(FastWorld w, Iterable<FastPlayer> way) {
            double minX = Double.MAX_VALUE, minY = minX, minZ = minX, maxX = -minX, maxY = maxX, maxZ = maxX;
            for (FastPlayer p : way) {
                minX = Math.min(minX, p.posX);
                minY = Math.min(minY, p.minY);
                minZ = Math.min(minZ, p.posZ);
                maxX = Math.max(maxX, p.posX);
                maxY = Math.max(maxY, p.minY);
                maxZ = Math.max(maxZ, p.posZ);
            }
            if (minX > maxX) throw new IllegalArgumentException("no way to cut the world around");
            return new Box(Math.max(w.minX(), low(minX) - SIDE), Math.max(w.minY(), low(minY) - BELOW), Math.max(w.minZ(), low(minZ) - SIDE),
                    Math.min(w.maxX(), low(maxX) + SIDE), Math.min(w.maxY(), low(maxY) + ABOVE), Math.min(w.maxZ(), low(maxZ) + SIDE));
        }

        private static int low(double v) {
            return (int) Math.floor(v);
        }

        boolean holds(Box other) {
            return other.minX >= minX && other.minY >= minY && other.minZ >= minZ && other.maxX <= maxX && other.maxY <= maxY && other.maxZ <= maxZ;
        }

        int[] dims() {
            return new int[]{minX, minY, minZ, maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1};
        }

        long cells() {
            return maxX < minX || maxY < minY || maxZ < minZ ? 0L : (maxX - minX + 1L) * (maxY - minY + 1L) * (maxZ - minZ + 1L);
        }
    }

    final cl_mem[] parts;

    CardWorld(RouteCard card, FastWorld w, Box part) {
        if (part.cells() == 0L || part.cells() > MOST_CELLS) throw new Unfit(part.cells() + " blocks for the card");
        int sx = part.maxX - part.minX + 1, sy = part.maxY - part.minY + 1, sz = part.maxZ - part.minZ + 1;
        int cells = sx * sy * sz;
        List<BlockKind> kinds = new ArrayList<>();
        Map<BlockKind, Integer> ids = new IdentityHashMap<>();
        kinds.add(BlockKind.EMPTY);
        ids.put(BlockKind.EMPTY, 0);
        short[] cell = new short[cells];
        for (int y = 0, c = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, c++) {
                    BlockKind k = w.at(part.minX + x, part.minY + y, part.minZ + z);
                    Integer id = ids.get(k);
                    if (id == null) {
                        id = kinds.size();
                        kinds.add(k);
                        ids.put(k, id);
                    }
                    cell[c] = (short) (int) id;
                }
            }
        }

        int n = kinds.size();
        int[] flags = new int[n], meta = new int[n];
        float[] slip = new float[n];
        for (int i = 0; i < n; i++) {
            BlockKind k = kinds.get(i);
            flags[i] = k.flags | (k.id.endsWith("ladder") ? RUNGS : 0) | (w.rules().longAxisFirst && isFull(k) ? CUBE : 0);
            meta[i] = k.meta;
            slip[i] = k.slipperiness;
        }
        long[] shapes = shapes(kinds), near = near(kinds, cell, sx, sy, sz);
        int[] dims = {part.minX, part.minY, part.minZ, sx, sy, sz, w.overhanging() ? 1 : 0};
        float[] sine = w.rules() == MovementRules.V26_3 ? McSineTable.TABLE_262 : McSineTable.TABLE;
        parts = new cl_mem[]{
                card.buffer(4L * dims.length, Pointer.to(dims)),
                card.buffer(2L * cells, Pointer.to(cell)),
                card.buffer(8L * near.length, Pointer.to(near)),
                card.buffer(4L * n, Pointer.to(flags)),
                card.buffer(4L * n, Pointer.to(meta)),
                card.buffer(4L * n, Pointer.to(slip)),
                card.buffer(8L * shapes.length, Pointer.to(shapes)),
                card.buffer(8L * 6, Pointer.to(new double[6])),
                card.buffer(4L * sine.length, Pointer.to(sine)),
                card.buffer(4L * SPEEDS, Pointer.to(speeds(w.rules())))
        };
    }

    private static long[] shapes(List<BlockKind> kinds) {
        int size = kinds.size();
        for (BlockKind k : kinds) size += Math.max(0, k.boxCount - 1);
        if (size > MOST_SHAPES) throw new Unfit(size + " shapes for the card");
        long[] out = new long[size];
        int more = kinds.size();
        for (int i = 0; i < kinds.size(); i++) {
            BlockKind k = kinds.get(i);
            if (k.boxCount == 0) continue;
            if (k.boxCount > MOST_BOXES) throw new Unfit(k.id + " has " + k.boxCount + " boxes");
            out[i] = shape(k, 0) | (long) (k.boxCount - 1) << 48 | (long) more << 52;
            for (int b = 1; b < k.boxCount; b++) out[more++] = shape(k, b);
        }
        return out;
    }

    private static long shape(BlockKind k, int box) {
        long out = 0L;
        for (int e = 0; e < 6; e++) {
            double grains = (k.boxes[box * 6 + e] + 1.0D) * GRAINS;
            int whole = (int) grains;
            if (whole != grains || whole < 0 || whole > MOST_GRAIN) throw new Unfit(k.id + " has an edge between two grains");
            out |= (long) whole << 8 * e;
        }
        return out;
    }

    private static int around(BlockKind k) {
        return (k.has(BlockKind.SLIME | BlockKind.BED) ? NEAR_SPRING : 0) | (k.slipperiness != PLAIN_SLIP ? NEAR_SLIP : 0)
                | (reachesOut(k) ? NEAR_OUT_OF_CELL : 0) | (k.boxCount > 0 ? BOXED : 0) | (isTall(k) ? TALL | NEAR_TALL : 0) | (isFull(k) ? FULL : 0);
    }

    private static int inside(BlockKind k) {
        return (k.has(BlockKind.LADDER) ? NEAR_LADDER : 0) | (k.has(BlockKind.WEB) ? NEAR_WEB : 0) | (k.has(BlockKind.SOUL_SAND) ? NEAR_SOUL_SAND : 0)
                | (k.has(BlockKind.WATER) ? NEAR_WATER : 0) | (k.has(BlockKind.LAVA) ? NEAR_LAVA : 0) | (k.has(BlockKind.HATCH) ? NEAR_HATCH : 0);
    }

    private static boolean isTall(BlockKind k) {
        for (int b = 0; b < k.boxCount; b++) {
            if (k.boxes[b * 6 + 4] > 1.0D) return true;
        }
        return false;
    }

    private static boolean isFull(BlockKind k) {
        for (int e = 0; e < 6; e++) {
            if (k.boxCount != 1 || k.boxes[e] != (e < 3 ? 0.0D : 1.0D)) return false;
        }
        return true;
    }

    private static boolean reachesOut(BlockKind k) {
        for (int b = 0; b < k.boxCount; b++) {
            int at = b * 6;
            if (k.boxes[at] < 0.0D || k.boxes[at + 1] < 0.0D || k.boxes[at + 2] < 0.0D || k.boxes[at + 3] > 1.0D || k.boxes[at + 5] > 1.0D) return true;
        }
        return false;
    }

    private static long[] near(List<BlockKind> kinds, short[] cell, int sx, int sy, int sz) {
        int[] around = new int[kinds.size()], inside = new int[kinds.size()];
        for (int i = 0; i < around.length; i++) {
            around[i] = around(kinds.get(i));
            inside[i] = inside(kinds.get(i));
        }
        int mx = sx + 2, my = sy + LAYERS - 1, mz = sz + 2;
        long[] out = new long[2 * mx * my * mz];
        for (int y = 0, c = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, c++) {
                    int all = around[cell[c]], own = inside[cell[c]];
                    if ((all | own) == 0) continue;
                    for (int l = 0; l < LAYERS; l++) {
                        long marks = all & ~SHAPES | (l > 0 ? own : 0);
                        long boxed = (all & (l > 0 ? BOXED : TALL)) != 0 ? 1L : 0L, full = (all & FULL) != 0 ? 1L : 0L;
                        if (marks == 0L && boxed == 0L && full == 0L) continue;
                        for (int q = 0; q < COLUMNS; q++) {
                            int to = 2 * (((y - l + LAYERS - 1) * mz + z - q / 3 + 2) * mx + x - q % 3 + 2);
                            int bit = l * COLUMNS + q;
                            out[to] |= boxed << bit | marks << 32;
                            out[to + 1] |= full << bit;
                        }
                    }
                }
            }
        }
        return out;
    }

    private static float[] speeds(MovementRules rules) {
        float[] out = new float[SPEEDS];
        for (int i = 0; i < 512; i++) {
            boolean sprints = i >= 256;
            int speed = i >> 4 & 15, slowness = i & 15;
            out[i] = rules.longAxisFirst ? Constants.attrValueF(speed, slowness, sprints) : Movement189.attributeSpeed(sprints, speed, slowness);
        }
        out[512] = rules.longAxisFirst ? Constants.AIR_SPEED_F : MovementRules.SPRINT_AIR_PUSH;
        return out;
    }

    void release(RouteCard card) {
        for (cl_mem m : parts) card.release(m);
    }
}
