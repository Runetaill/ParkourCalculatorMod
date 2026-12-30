package de.legoshi.parkourcalc.core.sim;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class SlimePiston {

    private static final int EARLY_ROWS = MovingBlock.STAGES + 1;
    private static final List<String> FACING = Arrays.asList("down", "up", "north", "south", "west", "east");
    private static final int[][] WAYS = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};

    private final int firstRow;
    private final int facing;
    private final List<BlockOverride> moved;
    private final List<BlockPatch> patches = new ArrayList<BlockPatch>();
    private final Set<Long> cells = new HashSet<Long>();

    private SlimePiston(BlockOverride base, int facing, List<BlockOverride> moved) {
        this.firstRow = base.startTick - 1 - EARLY_ROWS;
        this.facing = facing;
        this.moved = moved;
        add(base);
        for (BlockOverride b : moved) add(b);
    }

    private void add(BlockOverride b) {
        BlockPatch patch = new BlockPatch(b.x, b.y, b.z, b.block, b.before);
        patches.add(patch);
        cells.add(patch.posKey());
    }

    static List<SlimePiston> find(List<BlockOverride> rows) {
        List<SlimePiston> out = new ArrayList<SlimePiston>();
        for (BlockOverride base : rows) {
            BlockOverride.Spec spec = base.spec();
            int facing = !spec.id.endsWith("piston") || base.waits() || !"true".equals(spec.properties.get("extended")) ? -1 : FACING.indexOf(spec.properties.get("facing"));
            if (facing < 0) continue;
            List<BlockOverride> moved = moved(rows, base, WAYS[facing]);
            boolean slime = false;
            for (int i = 1; i < moved.size(); i++) slime |= moved.get(i).spec().id.equals(MovingBlock.SLIME);
            if (slime) out.add(new SlimePiston(base, facing, moved));
        }
        return out;
    }

    private static List<BlockOverride> moved(List<BlockOverride> rows, BlockOverride base, int[] way) {
        List<BlockOverride> out = new ArrayList<BlockOverride>();
        for (int i = 1; ; i++) {
            BlockOverride next = null;
            for (BlockOverride b : rows) {
                if (b.startTick == base.startTick && b.x == base.x + i * way[0] && b.y == base.y + i * way[1] && b.z == base.z + i * way[2]) next = b;
            }
            if (next == null || i == 1 && !next.spec().id.endsWith("piston_head") || i > 1 && !next.spec().fits(out.get(i - 2).before)) return out;
            out.add(next);
        }
    }

    boolean isEarly(int row) {
        return row >= firstRow && row < firstRow + EARLY_ROWS;
    }

    void addChangeRows(Set<Integer> rows) {
        for (int i = 0; i < EARLY_ROWS; i++) rows.add(firstRow + i);
    }

    List<BlockPatch> without(List<BlockPatch> all) {
        List<BlockPatch> out = new ArrayList<BlockPatch>();
        for (BlockPatch patch : all) {
            if (!cells.contains(patch.posKey())) out.add(patch);
        }
        return out;
    }

    List<BlockPatch> replacing(List<BlockPatch> all) {
        List<BlockPatch> out = without(all);
        out.addAll(patches);
        return out;
    }

    List<MovingBlock> movingAtRow(int row) {
        int stage = row - firstRow;
        if (stage < 0 || stage >= MovingBlock.STAGES) return Collections.emptyList();
        List<MovingBlock> out = new ArrayList<MovingBlock>();
        for (int i = moved.size() - 1; i >= 0; i--) {
            BlockOverride b = moved.get(i);
            out.add(new MovingBlock(b.x, b.y, b.z, b.block, facing, stage));
        }
        return out;
    }
}
