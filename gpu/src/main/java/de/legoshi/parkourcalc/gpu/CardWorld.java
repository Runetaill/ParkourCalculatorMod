package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.anglesolver.solver.McSineTable;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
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

    private static final int SHOWN = BlockKind.LADDER | BlockKind.WEB | BlockKind.SOUL_SAND | BlockKind.WATER | BlockKind.LAVA;
    private static final int NEAR_HATCH = 1 << 3;
    private static final int NEAR_BOXED = 1 << 11;
    private static final int TALL = 1 << 12;
    private static final int RUNGS = 1 << 25;
    private static final int MOST_KINDS = 1 << 16;
    private static final int SPEEDS = 516;

    final cl_mem[] parts;

    CardWorld(RouteCard card, FastWorld w) {
        int sx = w.maxX() - w.minX() + 1, sy = w.maxY() - w.minY() + 1, sz = w.maxZ() - w.minZ() + 1;
        int cells = sx * sy * sz;
        List<BlockKind> kinds = new ArrayList<>();
        Map<BlockKind, Integer> ids = new IdentityHashMap<>();
        kinds.add(BlockKind.EMPTY);
        ids.put(BlockKind.EMPTY, 0);
        short[] cell = new short[cells];
        int[] marks = new int[cells];
        for (int y = 0, c = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, c++) {
                    BlockKind k = w.at(w.minX() + x, w.minY() + y, w.minZ() + z);
                    Integer id = ids.get(k);
                    if (id == null) {
                        id = kinds.size();
                        kinds.add(k);
                        ids.put(k, id);
                    }
                    cell[c] = (short) (int) id;
                    marks[c] = marks(k);
                }
            }
        }
        if (kinds.size() > MOST_KINDS) throw new IllegalStateException("too many kinds of blocks: " + kinds.size());

        int n = kinds.size();
        int[] flags = new int[n], meta = new int[n], box = new int[n];
        float[] slip = new float[n];
        int count = 0;
        for (BlockKind k : kinds) count += k.boxCount;
        double[] boxes = new double[Math.max(1, count) * 6];
        int at = 0;
        for (int i = 0; i < n; i++) {
            BlockKind k = kinds.get(i);
            flags[i] = k.flags | (k.id.endsWith("ladder") ? RUNGS : 0);
            meta[i] = k.meta;
            slip[i] = k.slipperiness;
            box[i] = at << 8 | k.boxCount;
            System.arraycopy(k.boxes, 0, boxes, at * 6, k.boxCount * 6);
            at += k.boxCount;
        }
        int[] dims = {w.minX(), w.minY(), w.minZ(), sx, sy, sz, w.overhanging() ? 1 : 0};
        parts = new cl_mem[]{
                card.buffer(4L * dims.length, Pointer.to(dims)),
                card.buffer(2L * cells, Pointer.to(cell)),
                card.buffer(2L * cells, Pointer.to(near(marks, sx, sy, sz))),
                card.buffer(4L * n, Pointer.to(flags)),
                card.buffer(4L * n, Pointer.to(meta)),
                card.buffer(4L * n, Pointer.to(slip)),
                card.buffer(4L * n, Pointer.to(box)),
                card.buffer(8L * boxes.length, Pointer.to(boxes)),
                card.buffer(4L * McSineTable.TABLE.length, Pointer.to(McSineTable.TABLE)),
                card.buffer(4L * SPEEDS, Pointer.to(speeds()))
        };
    }

    private static int marks(BlockKind k) {
        int out = k.flags & SHOWN | (k.has(BlockKind.HATCH) ? NEAR_HATCH : 0) | (k.boxCount > 0 ? NEAR_BOXED : 0);
        for (int b = 0; b < k.boxCount; b++) {
            if (k.boxes[b * 6 + 4] > 1.0D) out |= TALL;
        }
        return out;
    }

    private static short[] near(int[] marks, int sx, int sy, int sz) {
        short[] out = new short[marks.length];
        for (int y = 0, c = 0; y < sy; y++) {
            for (int z = 0; z < sz; z++) {
                for (int x = 0; x < sx; x++, c++) {
                    int all = 0;
                    for (int b = Math.max(0, y - 1); b <= Math.min(sy - 1, y + 4); b++) {
                        for (int d = z; d <= Math.min(sz - 1, z + 2); d++) {
                            for (int e = x; e <= Math.min(sx - 1, x + 2); e++) {
                                int v = marks[(b * sz + d) * sx + e];
                                all |= b >= y ? v & (TALL - 1) : (v & TALL) != 0 ? NEAR_BOXED : 0;
                            }
                        }
                    }
                    out[c] = (short) all;
                }
            }
        }
        return out;
    }

    private static float[] speeds() {
        float[] out = new float[SPEEDS];
        for (int i = 0; i < 512; i++) out[i] = Movement189.attributeSpeed(i >= 256, i >> 4 & 15, i & 15);
        out[512] = MovementRules.SPRINT_AIR_PUSH;
        return out;
    }

    void release(RouteCard card) {
        for (cl_mem m : parts) card.release(m);
    }
}
