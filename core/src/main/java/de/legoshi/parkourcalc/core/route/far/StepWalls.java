package de.legoshi.parkourcalc.core.route.far;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReferenceArray;

final class StepWalls {

    private static final int TILE = 64;
    private static final int MOST_TILES = 1 << 20;
    private static final long SHARE = 8L;
    private static final double TALLEST = 2.0;
    private static final long[] EMPTY = new long[0];

    static final class Box {
        final int y;
        final double low;
        final double high;
        final double[] rect;
        private final int west;
        private final int east;
        private final int north;
        private final int south;
        final int door;
        final int[] seen;

        Box(int y, double low, double high, double[] rect, StepPatch.Grid grid, int door) {
            this.door = door;
            this.y = y;
            this.low = low;
            this.high = high;
            this.rect = rect;
            this.seen = StepPatch.box(grid, rect);
            this.west = Math.max(0, StepPatch.first(rect[0], grid.west, true));
            this.east = Math.min(grid.words * 64 - 1, StepPatch.last(rect[0], rect[1], grid.west, true));
            this.north = Math.max(0, StepPatch.first(rect[2], grid.north, true));
            this.south = Math.min(grid.rows - 1, StepPatch.last(rect[2], rect[3], grid.north, true));
        }

        Box(int y, double low, double high, Box same, int door) {
            this.door = door;
            this.y = y;
            this.low = low;
            this.high = high;
            this.rect = same.rect;
            this.seen = same.seen;
            this.west = same.west;
            this.east = same.east;
            this.north = same.north;
            this.south = same.south;
        }

        boolean stands(double from, double to) {
            return high > from && low < to;
        }
    }

    static final class Index {
        private final StepPatch.Grid grid;
        private final int deep;
        private final Box[][] boxes;
        private final long[][] outside;
        private final AtomicInteger made = new AtomicInteger();
        private final int most = (int) Math.max(MOST_TILES / 16, Math.min(MOST_TILES, Runtime.getRuntime().maxMemory() / SHARE / (8L * TILE)));

        Index(StepPatch.Grid grid, List<Box> all) {
            this.grid = grid;
            this.deep = (grid.rows + TILE - 1) / TILE;
            List<List<Box>> parts = new ArrayList<List<Box>>();
            for (int i = 0; i < grid.words * deep; i++) {
                parts.add(null);
            }
            all.sort(Comparator.comparingDouble(box -> box.low));
            for (Box box : all) {
                for (int word = box.west >> 6; word <= box.east >> 6 && box.west <= box.east && box.north <= box.south; word++) {
                    for (int part = box.north / TILE; part <= box.south / TILE; part++) {
                        int at = word * deep + part;
                        if (parts.get(at) == null) {
                            parts.set(at, new ArrayList<Box>());
                        }
                        parts.get(at).add(box);
                    }
                }
            }
            this.outside = new long[grid.words * deep][];
            for (int i = 0; i < outside.length; i++) {
                outside[i] = outside(i / deep, i % deep * TILE);
            }
            this.boxes = parts.stream().map(part -> part == null ? null : part.toArray(new Box[0])).toArray(Box[][]::new);
        }

        boolean full() {
            return made.get() > most;
        }

        void forgets() {
            made.set(0);
        }

        private long[] outside(int word, int first) {
            long[] out = new long[TILE];
            long all = 0L;
            long inside = word * 64 + 63 < grid.rim || word * 64 >= grid.columns - grid.rim ? 0L : StepPatch.mask(word, grid.rim, grid.columns - grid.rim - 1);
            for (int row = 0; row < TILE; row++) {
                boolean within = first + row >= grid.rim && first + row < grid.rows - grid.rim;
                out[row] = within ? ~inside : -1L;
                all |= out[row];
            }
            return all == 0L ? EMPTY : out;
        }
    }

    private final Index index;
    private final double from;
    private final double to;
    private final AtomicReferenceArray<long[]> tiles;
    private final int door;

    StepWalls(Index index, double from, double to, int door) {
        this.door = door;
        this.index = index;
        this.from = from;
        this.to = to;
        this.tiles = new AtomicReferenceArray<long[]>(index.boxes.length);
    }

    long[] tile(int word, int row) {
        int at = word * index.deep + row / TILE;
        long[] out = tiles.get(at);
        if (out == null) {
            out = made(at, word, row / TILE * TILE);
            tiles.lazySet(at, out);
        }
        return out;
    }

    private long[] made(int at, int word, int first) {
        Box[] all = index.boxes[at];
        long[] out = index.outside[at];
        boolean own = false;
        if (all != null) {
            int low = 0;
            int high = all.length;
            while (low < high) {
                int middle = low + high >>> 1;
                if (all[middle].low < from - TALLEST) {
                    low = middle + 1;
                } else {
                    high = middle;
                }
            }
            for (int i = low; i < all.length && all[i].low < to; i++) {
                Box box = all[i];
                if (box.high > from && (box.door == StepDoors.NONE || door == StepDoors.ALL || box.door == door)) {
                    if (!own) {
                        out = out == EMPTY ? new long[TILE] : out.clone();
                        index.made.incrementAndGet();
                    }
                    own = true;
                    long mask = StepPatch.mask(word, box.west, box.east);
                    for (int row = Math.max(0, box.north - first); row <= Math.min(TILE - 1, box.south - first); row++) {
                        out[row] |= mask;
                    }
                }
            }
        }
        return out;
    }

    boolean meets(double[] rect) {
        return !new StepPatch(index.grid).add(rect, false).keep(this).empty();
    }
}
