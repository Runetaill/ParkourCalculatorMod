package de.legoshi.parkourcalc.core.route.far;

import java.util.Arrays;

final class StepPatch {

    static final double SIZE = 0.2;
    private static final double EDGE = 1.0e-6;
    private static final long[] NOTHING = new long[0];
    private static final ThreadLocal<Shelf> SHELF = ThreadLocal.withInitial(Shelf::new);

    static final class Grid {
        final double west;
        final double north;
        final int rows;
        final int words;
        final int columns;
        final int rim;

        Grid(double west, double east, double north, double south, double rim) {
            this.rim = (int) Math.round(rim / SIZE);
            this.columns = (int) Math.ceil((east - west) / SIZE - EDGE);
            this.west = west;
            this.north = north;
            this.rows = (int) Math.ceil((south - north) / SIZE - EDGE);
            this.words = (columns + 63) / 64;
        }
    }

    private static final class Shelf {
        private static final int SMALLEST = 4;
        private static final int SIZES = 10;
        private static final int KEPT = 16;

        private final long[][][] free = new long[SIZES][KEPT][];
        private final int[] count = new int[SIZES];

        long[] take(int size) {
            int at = Math.max(0, 32 - Integer.numberOfLeadingZeros(size - 1) - SMALLEST);
            if (at >= SIZES) {
                return new long[size];
            }
            return count[at] > 0 ? free[at][--count[at]] : new long[1 << at + SMALLEST];
        }

        void gives(long[] bits) {
            int at = Integer.numberOfTrailingZeros(bits.length) - SMALLEST;
            if (at >= 0 && at < SIZES && bits.length == 1 << at + SMALLEST && count[at] < KEPT) {
                free[at][count[at]++] = bits;
            }
        }
    }

    private enum Way { CORNERS, SIDES, EAST, SOUTH }

    private final Grid grid;
    private long[] bits = NOTHING;
    private int firstRow;
    private int tall;
    private int firstWord;
    private int wide;
    private int top;
    private int bottom = -1;
    private int left;
    private int right = -1;

    StepPatch(Grid grid) {
        this.grid = grid;
        this.top = grid.rows;
        this.left = grid.words;
    }

    private int at(int row, int word) {
        return (row - firstRow) * wide + word - firstWord;
    }

    private boolean holds(int north, int south, int west, int east) {
        return north >= firstRow && south < firstRow + tall && west >= firstWord && east < firstWord + wide;
    }

    private void room(int north, int south, int west, int east) {
        if (holds(north, south, west, east)) {
            return;
        }
        int up = Math.min(north, top);
        int down = Math.max(south, bottom);
        int low = Math.min(west, left);
        int high = Math.max(east, right);
        Shelf shelf = SHELF.get();
        int size = (down - up + 1) * (high - low + 1);
        long[] out = shelf.take(size);
        Arrays.fill(out, 0, size, 0L);
        for (int row = top; row <= bottom; row++) {
            System.arraycopy(bits, at(row, left), out, (row - up) * (high - low + 1) + left - low, right - left + 1);
        }
        shelf.gives(bits);
        bits = out;
        lies(up, down, low, high);
    }

    private void lies(int north, int south, int west, int east) {
        firstRow = north;
        tall = south - north + 1;
        firstWord = west;
        wide = east - west + 1;
    }

    private void spans(int north, int south, int west, int east) {
        spans(SHELF.get().take((south - north + 1) * (east - west + 1)), north, south, west, east);
    }

    private void spans(long[] room, int north, int south, int west, int east) {
        bits = room;
        lies(north, south, west, east);
        bounds(north, south, west, east);
    }

    void ends() {
        SHELF.get().gives(bits);
        bits = NOTHING;
        lies(0, -1, 0, -1);
        bounds(grid.rows, -1, grid.words, -1);
    }

    StepPatch packed() {
        StepPatch out = new StepPatch(grid);
        if (!empty()) {
            out.spans(new long[(bottom - top + 1) * (right - left + 1)], top, bottom, left, right);
            out.fills(this);
        }
        return out;
    }

    StepPatch copy() {
        StepPatch out = new StepPatch(grid);
        if (top <= bottom) {
            out.spans(top, bottom, left, right);
            out.fills(this);
        }
        return out;
    }

    private void fills(StepPatch from) {
        for (int row = top; row <= bottom; row++) {
            System.arraycopy(from.bits, from.at(row, left), bits, (row - top) * wide, wide);
        }
    }

    StepPatch both(StepPatch other) {
        StepPatch out = new StepPatch(grid);
        int north = Math.max(top, other.top);
        int south = Math.min(bottom, other.bottom);
        int low = Math.max(left, other.left);
        int high = Math.min(right, other.right);
        if (north > south || low > high) {
            return out;
        }
        out.spans(north, south, low, high);
        for (int row = north; row <= south; row++) {
            int to = out.at(row, low);
            int here = at(row, low);
            int there = other.at(row, low);
            for (int word = low; word <= high; word++) {
                out.bits[to++] = bits[here++] & other.bits[there++];
            }
        }
        return out;
    }

    StepPatch around() {
        StepPatch out = new StepPatch(grid);
        if (top <= bottom) {
            int north = Math.max(0, top - 1);
            int south = Math.min(grid.rows - 1, bottom + 1);
            int low = Math.max(0, left - 1);
            int high = Math.min(grid.words - 1, right + 1);
            out.spans(north, south, low, high);
            Arrays.fill(out.bits, -1L);
        }
        return out;
    }

    private void bounds(int north, int south, int west, int east) {
        top = north;
        bottom = south;
        left = west;
        right = east;
    }

    static long mask(int word, int from, int to) {
        return -1L << Math.max(0, from - word * 64) & -1L >>> 63 - Math.min(63, to - word * 64);
    }

    StepPatch add(double[] rect, boolean whole) {
        int west = Math.max(0, first(rect[0], grid.west, whole));
        int north = Math.max(0, first(rect[2], grid.north, whole));
        int east = Math.min(grid.words * 64 - 1, last(rect[0], rect[1], grid.west, whole));
        int south = Math.min(grid.rows - 1, last(rect[2], rect[3], grid.north, whole));
        if (west > east || north > south) {
            return this;
        }
        room(north, south, west >> 6, east >> 6);
        for (int word = west >> 6; word <= east >> 6; word++) {
            long mask = mask(word, west, east);
            for (int i = at(north, word), end = at(south, word); i <= end; i += wide) {
                bits[i] |= mask;
            }
        }
        bounds(Math.min(top, north), Math.max(bottom, south), Math.min(left, west >> 6), Math.max(right, east >> 6));
        return this;
    }

    static int first(double from, double origin, boolean whole) {
        double at = (from - origin) / SIZE;
        return (int) (whole ? Math.ceil(at - EDGE) : Math.floor(at + EDGE));
    }

    static int last(double from, double to, double origin, boolean whole) {
        double at = (to - origin) / SIZE;
        return whole ? (int) Math.floor(at + EDGE) - 1 : Math.max(first(from, origin, false), (int) Math.ceil(at - EDGE) - 1);
    }

    static int[] box(Grid grid, double[] rect) {
        return new int[]{Math.max(0, first(rect[0], grid.west, false)), Math.min(grid.words * 64 - 1, last(rect[0], rect[1], grid.west, false)),
                first(rect[2], grid.north, false), last(rect[2], rect[3], grid.north, false)};
    }

    boolean meets(double[] rect) {
        return meets(box(grid, rect));
    }

    boolean meets(int[] box) {
        int west = box[0];
        int east = box[1];
        int north = Math.max(top, box[2]);
        int south = Math.min(bottom, box[3]);
        for (int word = Math.max(left, west >> 6); word <= Math.min(right, east >> 6) && west <= east && north <= south; word++) {
            long mask = mask(word, west, east);
            for (int i = at(north, word), end = at(south, word); i <= end; i += wide) {
                if ((bits[i] & mask) != 0L) {
                    return true;
                }
            }
        }
        return false;
    }

    void box(int[] out, int at) {
        out[at] = top;
        out[at + 1] = bottom;
        out[at + 2] = left;
        out[at + 3] = right;
    }

    boolean meetsAny(StepWalls.Box[][] boxes, double from, double to) {
        for (int word = Math.max(0, left); word <= Math.min(boxes.length - 1, right) && top <= bottom; word++) {
            for (StepWalls.Box box : boxes[word]) {
                if (box.seen[2] <= bottom && box.seen[3] >= top && box.stands(from, to) && meets(box.seen)) {
                    return true;
                }
            }
        }
        return false;
    }

    void lowers(StepLows lows, double height) {
        lows.lowers(top, bottom, left, right, height);
    }

    double lowest(StepLows lows, int grown) {
        int words = (grown + 63) / 64;
        return lows.lowest(top - grown, bottom + grown, left - words, right + words);
    }

    boolean near(int[] boxes, int i) {
        return boxes[4 * i] <= bottom && boxes[4 * i + 1] >= top && boxes[4 * i + 2] <= right && boxes[4 * i + 3] >= left;
    }

    boolean meets(StepPatch other) {
        int north = Math.max(top, other.top);
        int south = Math.min(bottom, other.bottom);
        for (int word = Math.max(left, other.left); word <= Math.min(right, other.right) && north <= south; word++) {
            int there = other.at(north, word);
            for (int i = at(north, word), end = at(south, word); i <= end; i += wide) {
                if ((bits[i] & other.bits[there]) != 0L) {
                    return true;
                }
                there += other.wide;
            }
        }
        return false;
    }

    StepPatch add(StepPatch other) {
        if (other.top > other.bottom) {
            return this;
        }
        room(other.top, other.bottom, other.left, other.right);
        for (int word = other.left; word <= other.right; word++) {
            int there = other.at(other.top, word);
            for (int i = at(other.top, word), end = at(other.bottom, word); i <= end; i += wide) {
                bits[i] |= other.bits[there];
                there += other.wide;
            }
        }
        bounds(Math.min(top, other.top), Math.max(bottom, other.bottom), Math.min(left, other.left), Math.max(right, other.right));
        return this;
    }

    StepPatch keep(StepPatch other) {
        for (int row = top; row <= bottom; row++) {
            boolean beside = row < other.top || row > other.bottom;
            for (int word = left; word <= right; word++) {
                bits[at(row, word)] &= beside || word < other.left || word > other.right ? 0L : other.bits[other.at(row, word)];
            }
        }
        return this;
    }

    StepPatch drop(StepPatch other) {
        int north = Math.max(top, other.top);
        int south = Math.min(bottom, other.bottom);
        for (int word = Math.max(left, other.left); word <= Math.min(right, other.right) && north <= south; word++) {
            int there = other.at(north, word);
            for (int i = at(north, word), end = at(south, word); i <= end; i += wide) {
                bits[i] &= ~other.bits[there];
                there += other.wide;
            }
        }
        return this;
    }

    void drop(double[] rect) {
        StepPatch cells = new StepPatch(grid).add(rect, false);
        drop(cells);
        cells.ends();
    }

    StepPatch drop(StepWalls walls) {
        return cut(walls, false);
    }

    StepPatch keep(StepWalls walls) {
        return cut(walls, true);
    }

    private StepPatch cut(StepWalls walls, boolean kept) {
        for (int word = left; word <= right; word++) {
            int i = at(top, word);
            for (int row = top; row <= bottom; ) {
                long[] tile = walls.tile(word, row);
                int end = Math.min(bottom, row | 63);
                if (tile.length > 0) {
                    for (; row <= end; row++) {
                        bits[i] &= kept ? tile[row & 63] : ~tile[row & 63];
                        i += wide;
                    }
                } else {
                    for (; row <= end && kept; row++) {
                        bits[i] = 0L;
                        i += wide;
                    }
                    i += (end + 1 - row) * wide;
                    row = end + 1;
                }
            }
        }
        return this;
    }

    boolean empty() {
        while (top <= bottom && blank(top)) {
            top++;
        }
        while (top <= bottom && blank(bottom)) {
            bottom--;
        }
        return top > bottom;
    }

    private boolean blank(int row) {
        for (int i = at(row, left), end = at(row, right); i <= end; i++) {
            if (bits[i] != 0L) {
                return false;
            }
        }
        return true;
    }

    void widen(boolean corners, StepWalls walls) {
        widen(corners ? Way.CORNERS : Way.SIDES, walls);
    }

    void slides(boolean east, StepWalls walls) {
        widen(east ? Way.EAST : Way.SOUTH, walls);
    }

    private void widen(Way way, StepWalls walls) {
        if (top > bottom) {
            return;
        }
        long west = 0L;
        long east = 0L;
        for (int i = at(top, left), end = at(bottom, left); i <= end; i += wide) {
            west |= bits[i];
            east |= bits[i + right - left];
        }
        int north = Math.max(0, top - 1);
        int south = Math.min(grid.rows - 1, bottom + 1);
        int low = left > 0 && (west & 1L) != 0L ? left - 1 : left;
        int high = right + 1 < grid.words && east < 0L ? right + 1 : right;
        int span = high - low + 1;
        Shelf shelf = SHELF.get();
        long[] out = shelf.take((south - north + 1) * span);
        for (int word = low; word <= high; word++) {
            column(out, word - low, span, north, south, word, way, walls);
        }
        shelf.gives(bits);
        bits = out;
        lies(north, south, low, high);
        bounds(north, south, low, high);
    }

    private void column(long[] out, int to, int span, int north, int south, int word, Way way, StepWalls walls) {
        boolean corners = way == Way.CORNERS;
        long[] from = bits;
        int step = wide;
        int next = at(top, word);
        boolean here = word >= left && word <= right;
        boolean before = word > left;
        boolean after = word < right;
        long last = 0L;
        long now = 0L;
        long beside = 0L;
        long[] tile = NOTHING;
        for (int row = top - 1; row <= south; row++) {
            long coming = 0L;
            long grown = 0L;
            if (row < bottom) {
                coming = here ? from[next] : 0L;
                grown = coming | coming << 1 | coming >>> 1 | (before ? from[next - 1] >>> 63 : 0L) | (after ? from[next + 1] << 63 : 0L);
                next += step;
            }
            if (row >= north) {
                if (walls != null && (row == north || (row & 63) == 0)) {
                    tile = walls.tile(word, row);
                }
                long all = way == Way.EAST ? now : way == Way.SOUTH ? last | beside | coming : last | now | (corners ? grown : coming);
                out[to] = tile.length == 0 ? all : all & ~tile[row & 63];
                to += span;
            }
            last = corners ? now : beside;
            beside = coming;
            now = grown;
        }
    }
}
