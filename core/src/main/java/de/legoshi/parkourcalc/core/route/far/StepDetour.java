package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;

import java.util.Arrays;
import java.util.List;

final class StepDetour {

    private static final double CELL = 0.25;
    private static final double RISE = 0.5;
    private static final double WIDE = MovementRules.HALF_WIDTH - CELL / 2.0;
    private static final double SLACK = 0.3;
    private static final double SLANT = Math.sqrt(2.0);
    private static final double BENDS = 1.0 / Math.cos(Math.PI / 8.0);
    private static final double LOOSE = CELL * SLANT;

    private final List<FastWorld> worlds;

    StepDetour(List<FastWorld> worlds) {
        this.worlds = worlds;
    }

    boolean reaches(double[][] from, double height, double[][] to, double low, double top, double most) {
        return new Flood(from, to, level(low), Math.max(level(top), level(low)), (most + LOOSE) * BENDS).reaches(from, level(height), to);
    }

    private final class Flood {

        private final double[] goal;
        private final double allowed;
        private final int least;
        private final int i0;
        private final int j0;
        private final int wide;
        private final int deep;
        private final int levels;
        private final float[] best;
        private final byte[] free;
        private final int[][] due;
        private final int[] waiting;
        private int first;
        private int begins;

        private Flood(double[][] from, double[][] to, int least, int highest, double allowed) {
            double[] hull = HopRects.hull(from);
            this.goal = HopRects.hull(to);
            this.allowed = allowed;
            this.least = least;
            double aside = Math.max(0.0, allowed - HopRects.gap(hull, goal)) / 2.0 + CELL;
            i0 = cell(Math.min(hull[0], goal[0]) - aside);
            j0 = cell(Math.min(hull[2], goal[2]) - aside);
            wide = cell(Math.max(hull[1], goal[1]) + aside) - i0 + 1;
            deep = cell(Math.max(hull[3], goal[3]) + aside) - j0 + 1;
            levels = highest - least + 1;
            best = new float[wide * deep * levels];
            Arrays.fill(best, Float.POSITIVE_INFINITY);
            free = new byte[best.length];
            due = new int[(int) (allowed / CELL) + 1][];
            waiting = new int[due.length];
        }

        private boolean reaches(double[][] from, int height, double[][] to) {
            begins = Math.max(0, Math.min(levels - 1, height - least));
            for (int at = 0; at < wide * deep; at++) {
                if (inside(from, i0 + at % wide, j0 + at / wide)) {
                    offers(at % wide, at / wide, begins, 0.0);
                }
            }
            while (first < due.length) {
                if (waiting[first] == 0) {
                    first++;
                    continue;
                }
                int at = due[first][--waiting[first]];
                int i = at % wide;
                int j = at / wide % deep;
                int h = at / wide / deep;
                double far = best[at];
                if (h == 0 && inside(to, i0 + i, j0 + j)) {
                    return true;
                }
                offers(i, j, h - 1, far);
                if (h >= begins) {
                    offers(i, j, h + 1, far);
                }
                for (int d = 0; d < 9; d++) {
                    if (d != 4) {
                        offers(i + d % 3 - 1, j + d / 3 - 1, h, far + (d % 2 == 1 ? CELL : CELL * SLANT));
                    }
                }
            }
            return false;
        }

        private void offers(int i, int j, int h, double far) {
            if (i < 0 || j < 0 || h < 0 || i >= wide || j >= deep || h >= levels) {
                return;
            }
            int at = (h * deep + j) * wide + i;
            if (free[at] < 0 || (float) far >= best[at]) {
                return;
            }
            double x = (i0 + i + 0.5) * CELL;
            double z = (j0 + j + 0.5) * CELL;
            double off = far + Math.hypot(Math.max(0.0, Math.max(goal[0] - x, x - goal[1])), Math.max(0.0, Math.max(goal[2] - z, z - goal[3])));
            if (off > allowed) {
                return;
            }
            if (free[at] == 0) {
                free[at] = (byte) (fits(x, (least + h) * RISE, z) ? 1 : -1);
            }
            if (free[at] > 0) {
                best[at] = (float) far;
                puts(Math.max(first, (int) (off / CELL)), at);
            }
        }

        private void puts(int turn, int at) {
            if (due[turn] == null) {
                due[turn] = new int[64];
            } else if (waiting[turn] == due[turn].length) {
                due[turn] = Arrays.copyOf(due[turn], 2 * waiting[turn]);
            }
            due[turn][waiting[turn]++] = at;
        }
    }

    private boolean fits(double x, double y, double z) {
        for (FastWorld world : worlds) {
            if (fits(world, x, y, z)) {
                return true;
            }
        }
        return false;
    }

    private static boolean fits(FastWorld world, double x, double y, double z) {
        double low = y + SLACK;
        double high = y + MovementRules.HEIGHT - SLACK;
        for (int bx = (int) Math.floor(x - WIDE); bx <= Math.floor(x + WIDE); bx++) {
            for (int bz = (int) Math.floor(z - WIDE); bz <= Math.floor(z + WIDE); bz++) {
                for (int by = (int) Math.floor(low) - 1; by <= Math.floor(high); by++) {
                    BlockKind kind = world.at(bx, by, bz);
                    for (int i = 0; i < kind.boxCount * 6 && !PressedBlocks.isMoving(kind); i += 6) {
                        double[] box = kind.boxes;
                        if (x + WIDE > bx + box[i] && x - WIDE < bx + box[i + 3] && low < by + box[i + 4] && high > by + box[i + 1] && z + WIDE > bz + box[i + 2] && z - WIDE < bz + box[i + 5]) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    private static boolean inside(double[][] rects, int i, int j) {
        for (double[] rect : rects) {
            if (i >= cell(rect[0]) && i <= cell(rect[1]) && j >= cell(rect[2]) && j <= cell(rect[3])) {
                return true;
            }
        }
        return false;
    }

    private static int cell(double at) {
        return (int) Math.floor(at / CELL);
    }

    private static int level(double height) {
        return (int) Math.round(height / RISE);
    }
}
