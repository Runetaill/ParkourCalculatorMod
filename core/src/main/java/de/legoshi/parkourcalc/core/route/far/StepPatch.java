package de.legoshi.parkourcalc.core.route.far;

import java.util.Arrays;

final class StepPatch {

    static final double SIZE = 0.2;
    private static final double EDGE = 1.0e-6;
    private static final int ROOM = 12;

    static final class Grid {
        private final double west;
        private final double north;
        private final int rows;
        private final int words;

        Grid(double west, double east, double north, double south) {
            this.west = west;
            this.north = north;
            this.rows = (int) Math.ceil((south - north) / SIZE);
            this.words = ((int) Math.ceil((east - west) / SIZE) + 63) / 64;
        }
    }

    private static final long[] NOTHING = new long[0];

    private final Grid grid;
    private long[] bits = NOTHING;
    private long[] spare;
    private int row;
    private int word;
    private int rows;
    private int words;
    private int top;
    private int bottom = -1;
    private int left;
    private int right = -1;

    StepPatch(Grid grid) {
        this.grid = grid;
        this.top = grid.rows;
        this.left = grid.words;
    }

    StepPatch packed() {
        StepPatch out = new StepPatch(grid);
        if (!empty()) {
            out.takes(this, 0);
        }
        return out;
    }

    StepPatch copy() {
        StepPatch out = new StepPatch(grid);
        if (top <= bottom) {
            out.takes(this, ROOM);
        }
        return out;
    }

    private void takes(StepPatch from, int room) {
        window(from.top, from.bottom, from.left, from.right, room);
        from.into(this, bits);
        top = from.top;
        bottom = from.bottom;
        left = from.left;
        right = from.right;
    }

    private void window(int top, int bottom, int left, int right, int room) {
        row = Math.max(0, top - room);
        rows = Math.min(grid.rows - 1, bottom + room) - row + 1;
        word = room == 0 ? left : Math.max(0, left - 1);
        words = (room == 0 ? right : Math.min(grid.words - 1, right + 1)) - word + 1;
        bits = new long[rows * words];
        spare = null;
    }

    private void into(StepPatch out, long[] to) {
        for (int y = top; y <= bottom; y++) {
            System.arraycopy(bits, at(y, left), to, out.at(y, left), right - left + 1);
        }
    }

    private void holds(int north, int south, int west, int east) {
        if (north >= row && south < row + rows && west >= word && east < word + words) {
            return;
        }
        if (top > bottom) {
            window(north, south, west, east, ROOM);
            return;
        }
        StepPatch old = new StepPatch(grid);
        old.bits = bits;
        old.row = row;
        old.word = word;
        old.rows = rows;
        old.words = words;
        old.top = top;
        old.bottom = bottom;
        old.left = left;
        old.right = right;
        window(Math.min(north, top), Math.max(south, bottom), Math.min(west, left), Math.max(east, right), ROOM);
        old.into(this, bits);
    }

    private int at(int y, int x) {
        return (y - row) * words + x - word;
    }

    private long mask(int word, int from, int to) {
        return -1L << Math.max(0, from - word * 64) & -1L >>> 63 - Math.min(63, to - word * 64);
    }

    StepPatch add(double[] rect, boolean whole) {
        int[] box = box(rect, whole);
        if (box[0] > box[1] || box[2] > box[3]) {
            return this;
        }
        int west = box[0] >> 6;
        int east = box[1] >> 6;
        holds(box[2], box[3], west, east);
        for (int y = box[2]; y <= box[3]; y++) {
            for (int x = west; x <= east; x++) {
                bits[at(y, x)] |= mask(x, box[0], box[1]);
            }
        }
        spans(box[2], box[3], west, east);
        return this;
    }

    private void spans(int north, int south, int west, int east) {
        top = Math.min(top, north);
        bottom = Math.max(bottom, south);
        left = Math.min(left, west);
        right = Math.max(right, east);
    }

    private int[] box(double[] rect, boolean whole) {
        int west = first(rect[0], grid.west, whole);
        int north = first(rect[2], grid.north, whole);
        return new int[]{Math.max(0, west), Math.min(grid.words * 64 - 1, last(rect[1], grid.west, whole, west)),
                Math.max(0, north), Math.min(grid.rows - 1, last(rect[3], grid.north, whole, north))};
    }

    private static int first(double from, double origin, boolean whole) {
        double at = (from - origin) / SIZE;
        return (int) (whole ? Math.ceil(at - EDGE) : Math.floor(at + EDGE));
    }

    private static int last(double to, double origin, boolean whole, int first) {
        double at = (to - origin) / SIZE;
        return whole ? (int) Math.floor(at + EDGE) - 1 : Math.max(first, (int) Math.ceil(at - EDGE) - 1);
    }

    boolean meets(double[] rect) {
        int[] box = box(rect, false);
        int west = Math.max(left, box[0] >> 6);
        int east = Math.min(right, box[1] >> 6);
        for (int y = Math.max(top, box[2]); y <= Math.min(bottom, box[3]) && box[0] <= box[1]; y++) {
            for (int x = west; x <= east; x++) {
                if ((bits[at(y, x)] & mask(x, box[0], box[1])) != 0L) {
                    return true;
                }
            }
        }
        return false;
    }

    boolean meets(StepPatch other) {
        int west = Math.max(left, other.left);
        int east = Math.min(right, other.right);
        for (int y = Math.max(top, other.top); y <= Math.min(bottom, other.bottom); y++) {
            int here = at(y, west);
            int there = other.at(y, west);
            for (int i = 0; i <= east - west; i++) {
                if ((bits[here + i] & other.bits[there + i]) != 0L) {
                    return true;
                }
            }
        }
        return false;
    }

    StepPatch add(StepPatch other) {
        if (other.top > other.bottom) {
            return this;
        }
        holds(other.top, other.bottom, other.left, other.right);
        for (int y = other.top; y <= other.bottom; y++) {
            int here = at(y, other.left);
            int there = other.at(y, other.left);
            for (int i = 0; i <= other.right - other.left; i++) {
                bits[here + i] |= other.bits[there + i];
            }
        }
        spans(other.top, other.bottom, other.left, other.right);
        return this;
    }

    StepPatch keep(StepPatch other) {
        for (int y = top; y <= bottom; y++) {
            boolean beside = y < other.top || y > other.bottom;
            for (int x = left; x <= right; x++) {
                bits[at(y, x)] &= beside || x < other.left || x > other.right ? 0L : other.bits[other.at(y, x)];
            }
        }
        return this;
    }

    StepPatch drop(StepPatch other) {
        int west = Math.max(left, other.left);
        int east = Math.min(right, other.right);
        for (int y = Math.max(top, other.top); y <= Math.min(bottom, other.bottom); y++) {
            int here = at(y, west);
            int there = other.at(y, west);
            for (int i = 0; i <= east - west; i++) {
                bits[here + i] &= ~other.bits[there + i];
            }
        }
        return this;
    }

    void drop(double[] rect) {
        int[] box = box(rect, false);
        int west = Math.max(left, box[0] >> 6);
        int east = Math.min(right, box[1] >> 6);
        for (int y = Math.max(top, box[2]); y <= Math.min(bottom, box[3]) && box[0] <= box[1]; y++) {
            for (int x = west; x <= east; x++) {
                bits[at(y, x)] &= ~mask(x, box[0], box[1]);
            }
        }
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

    private boolean blank(int y) {
        int from = at(y, left);
        for (int i = from; i <= from + right - left; i++) {
            if (bits[i] != 0L) {
                return false;
            }
        }
        return true;
    }

    void widen(boolean corners, StepPatch walls) {
        if (top > bottom) {
            return;
        }
        int first = Math.max(0, top - 1);
        int last = Math.min(grid.rows - 1, bottom + 1);
        long low = 0L;
        long high = 0L;
        for (int y = top; y <= bottom; y++) {
            low |= bits[at(y, left)];
            high |= bits[at(y, right)];
        }
        int west = left > 0 && (low & 1L) != 0L ? left - 1 : left;
        int east = right + 1 < grid.words && high < 0L ? right + 1 : right;
        holds(first, last, west, east);
        if (spare == null) {
            spare = new long[bits.length];
        }
        for (int y = first; y <= last; y++) {
            Arrays.fill(spare, at(y, west), at(y, east) + 1, 0L);
        }
        for (int y = top; y <= bottom; y++) {
            int from = at(y, west);
            for (int i = from; i <= from + east - west; i++) {
                int x = west + i - from;
                long here = x < left || x > right ? 0L : bits[i];
                long wide = here | here << 1 | here >>> 1 | (x > left ? bits[i - 1] >>> 63 : 0L) | (x < right ? bits[i + 1] << 63 : 0L);
                if (wide == 0L) {
                    continue;
                }
                spare[i] |= wide;
                long beside = corners ? wide : here;
                if (y > 0) {
                    spare[i - words] |= beside;
                }
                if (y + 1 < grid.rows) {
                    spare[i + words] |= beside;
                }
            }
        }
        long[] old = bits;
        bits = spare;
        spare = old;
        top = first;
        bottom = last;
        left = west;
        right = east;
        if (walls != null) {
            drop(walls);
        }
    }
}
