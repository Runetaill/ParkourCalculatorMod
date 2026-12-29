package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.anglesolver.Medium;
import de.legoshi.parkourcalc.core.sim.TickState;

/** Chooses the windows of a sweep. Search is slow in water, lava, webs and on ladders, so those get tight windows of their own. Each ends on the ground where the rows behind it have the least to make up for. */
final class SweepPlan {

    interface Rows {
        int last();

        TickState stateAt(int row);

        boolean endsAt(int row);

        boolean isOtherStretch(int row);
    }

    static final class Part {
        final int first;
        final int end;
        final int next;

        private Part(int first, int end, int next) {
            this.first = first;
            this.end = end;
            this.next = next;
        }
    }

    static final int LEAST_TICKS = 8;
    private static final int MOST_TICKS = 900;
    private static final int SLACK_SHARE = 4;
    private static final int TIGHT_SHARE = 2;
    private static final int RUN_UP = 12;
    private static final int RUN_OUT = 12;
    private static final int SAME_SLOW = 10;
    private static final int ROOM = 40;
    private static final int WALL_BEFORE = 6;
    private static final int WALL_AFTER = 24;
    private static final double ROOM_WORTH = 2.0;
    private static final double WALL_WORTH = 1.0;
    private static final double GROUND_WORTH = 0.3;
    private static final double OFF_WORTH = 0.5;

    private final Rows rows;
    private final boolean[] fixed;
    private final boolean[] unbent;
    private final int ticks;
    private final double overlap;

    SweepPlan(Rows rows, boolean[] fixed, boolean[] unbent, int ticks, double overlap) {
        this.rows = rows;
        this.fixed = fixed;
        this.unbent = unbent;
        this.ticks = Math.max(2 * LEAST_TICKS, ticks);
        this.overlap = Math.max(0.0, Math.min(0.9, overlap));
    }

    Part next(int from) {
        int last = rows.last();
        int first = from;
        while (first < last) {
            if (fixed[first]) {
                first++;
                continue;
            }
            int limit = first + 1;
            while (limit < last && !fixed[limit] && !rows.isOtherStretch(limit)) limit++;
            Part part = part(first, limit);
            if (part != null) return part;
            first = limit;
        }
        return null;
    }

    private Part part(int first, int limit) {
        int slow = first;
        int seen = Math.min(limit, first + ticks + ticks / SLACK_SHARE + 1);
        while (slow < seen && !isSlow(slow)) slow++;
        if (slow == seen) return part(first, limit, ticks);
        if (slow - first >= RUN_UP + 2 * LEAST_TICKS) {
            int end = end(first, slow - 1, slow - 1 - first, false);
            if (end >= 0) return new Part(first, end, Math.max(first + 1, Math.min(end, slow - RUN_UP)));
        }
        int out = slow;
        for (int row = slow; row <= Math.min(limit, out + SAME_SLOW); row++) if (isSlow(row)) out = row;
        int most = Math.max(2 * LEAST_TICKS, ticks / TIGHT_SHARE);
        Part tight = part(first, limit, Math.min(Math.max(most, slow - first + LEAST_TICKS), out + RUN_OUT - first));
        return tight == null || tight.end <= out ? tight : new Part(first, tight.end, Math.max(tight.next, Math.min(tight.end, out + 1)));
    }

    private Part part(int first, int limit, int size) {
        int end = end(first, limit, size, true);
        if (end < 0) return null;
        return new Part(first, end, first + size >= limit ? limit : Math.max(first + 1, end - (int) Math.round(overlap * (end - first))));
    }

    private boolean isSlow(int row) {
        TickState at = rows.stateAt(row);
        return at != null && (at.inWater || at.medium == Medium.WATER || at.medium == Medium.LAVA || at.medium == Medium.LADDER || at.medium == Medium.COBWEB);
    }

    int count(int from) {
        int count = 0;
        for (Part part = next(from); part != null; part = next(part.next)) count++;
        return count;
    }

    private int end(int first, int limit, int size, boolean longer) {
        int least = first + LEAST_TICKS;
        int slack = Math.max(1, size / SLACK_SHARE);
        int wanted = Math.min(first + size, limit);
        int high = Math.min(limit, wanted + slack);
        int best = -1;
        double most = Double.NEGATIVE_INFINITY;
        for (int row = Math.max(least, wanted - slack); row <= high; row++) {
            if (!endsAt(row)) continue;
            double worth = worth(row) - OFF_WORTH * Math.abs(row - wanted) / slack;
            if (worth <= most) continue;
            most = worth;
            best = row;
        }
        if (best >= 0) return best;
        if (longer) for (int row = Math.max(least, high + 1); row <= Math.min(limit, first + MOST_TICKS); row++) if (endsAt(row)) return row;
        for (int row = Math.min(high, wanted - slack - 1); row >= least; row--) if (endsAt(row)) return row;
        return -1;
    }

    private boolean endsAt(int row) {
        return !unbent[row] && rows.endsAt(row);
    }

    /** A wall fixes the place and speed on its axis by itself, ground and free rows give the return room to steer. */
    double worth(int end) {
        int last = rows.last();
        if (end == last) return ROOM_WORTH + 2.0 * WALL_WORTH;
        int room = 0;
        int grounded = 0;
        while (room < ROOM && end + room <= last && !unbent[end + room] && (room == 0 || !rows.isOtherStretch(end + room))) {
            TickState at = rows.stateAt(end + room);
            if (room > 0 && isSlow(end + room)) break;
            if (at != null && at.onGround) grounded++;
            room++;
        }
        double wallX = 0.0;
        double wallZ = 0.0;
        for (int row = Math.max(1, end - WALL_BEFORE); row <= Math.min(last, end + Math.min(room, WALL_AFTER)); row++) {
            TickState at = rows.stateAt(row);
            if (at == null || !at.wallCollision) continue;
            double near = 1.0 - Math.abs(row - end) / (double) (WALL_AFTER + 1);
            if (at.velocity.x == 0.0) wallX = Math.max(wallX, near);
            if (at.velocity.z == 0.0) wallZ = Math.max(wallZ, near);
        }
        return ROOM_WORTH * room / ROOM + WALL_WORTH * (wallX + wallZ) + (room == 0 ? 0.0 : GROUND_WORTH * grounded / room);
    }
}
