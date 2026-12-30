package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class WebCreep {

    public static final double STEP = 0.25 * MovementRules.SPRINT_AIR_PUSH;
    private static final double AHEAD = STEP / (0.05 * MovementRules.GRAVITY * MovementRules.FALL_DRAG);
    private static final double SKIN = 1.0e-6;
    private static final double BESIDE = 5.0e-4;
    private static final double WIDE = 2.0;
    private static final double TURNS = 5.0;
    private static final int ABOVE = 3;
    private static final int LOWEST = 2;

    private static final class Corners {
        private final List<double[]> walls;
        private final double[][] at;

        private Corners(List<double[]> walls, double[][] at) {
            this.walls = walls;
            this.at = at;
        }
    }

    public static final class Course {
        private final WebCreep creep;
        private final double inside;
        private double[] to;
        private float yaw;

        private Course(WebCreep creep, double inside) {
            this.creep = creep;
            this.inside = inside;
        }

        public boolean arrived(FastPlayer p) {
            return creep.arrived(p.posX, p.posZ, inside);
        }

        public float yaw(FastPlayer p) {
            if (to == null || p.collidedHorizontally || Far.of(to[0] - p.posX, to[1] - p.posZ) < STEP) {
                double[] next = creep.next(p.posX, p.posZ, p.posY, inside);
                float toward = (float) Math.toDegrees(Math.atan2(p.posX - next[0], next[1] - p.posZ));
                boolean turns = to == null || next[0] != to[0] || next[1] != to[1] || Math.abs(Math.IEEEremainder(toward - yaw, 360.0)) > TURNS;
                yaw = turns ? toward : yaw;
                to = next;
            }
            return yaw;
        }
    }

    private final double height;
    private final double[][] rects;
    private final List<double[]> walls = new ArrayList<double[]>();
    private final List<double[]> webs = new ArrayList<double[]>();
    private final double[] tops;
    private final Corners[] corners;

    public WebCreep(FastWorld world, double[][] rects, double height) {
        this.height = height;
        this.rects = rects;
        double[] hull = HopRects.hull(rects);
        double wide = WIDE + MovementRules.HALF_WIDTH;
        for (int x = (int) Math.floor(hull[0] - wide); x <= Math.floor(hull[1] + wide); x++) {
            for (int z = (int) Math.floor(hull[2] - wide); z <= Math.floor(hull[3] + wide); z++) {
                for (int y = (int) Math.floor(height) - LOWEST; y <= Math.floor(height) + ABOVE; y++) {
                    adds(world.at(x, y, z), x, y, z);
                }
            }
        }
        tops = walls.stream().mapToDouble(wall -> wall[4]).distinct().sorted().toArray();
        corners = new Corners[tops.length + 1];
    }

    private void adds(BlockKind kind, int x, int y, int z) {
        if (kind.has(BlockKind.WEB) && y + 1.0 > height) {
            double half = MovementRules.HALF_WIDTH;
            webs.add(new double[]{x - half, x + 1.0 + half, z - half, z + 1.0 + half, y, y + 1.0});
        }
        for (int box = 0; box < kind.boxCount; box++) {
            double top = y + kind.boxes[box * 6 + 4];
            if (top > height + SKIN && y + kind.boxes[box * 6 + 1] < height + MovementRules.HEIGHT - SKIN) {
                double[] wall = Arrays.copyOf(kind.grown(box, x, z), 5);
                wall[4] = top;
                walls.add(wall);
            }
        }
    }

    public static boolean leads(FastWorld world, double[][] rects, double height) {
        double half = MovementRules.HALF_WIDTH;
        double[] hull = HopRects.hull(rects);
        for (int x = (int) Math.floor(hull[0] - half); x <= Math.floor(hull[1] + half); x++) {
            for (int z = (int) Math.floor(hull[2] - half); z <= Math.floor(hull[3] + half); z++) {
                for (int y = (int) Math.floor(height); y < height + MovementRules.HEIGHT; y++) {
                    double[] web = world.at(x, y, z).has(BlockKind.WEB) ? new double[]{x - half, x + 1.0 + half, z - half, z + 1.0 + half} : null;
                    if (web != null && Arrays.stream(rects).anyMatch(rect -> HopRects.touch(rect, web))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public Course course(double inside) {
        return new Course(this, inside);
    }

    public double way(double x, double z, double y) {
        return next(x, z, y, 0.0)[2];
    }

    public double lacks(double x, double z, double y) {
        double out = Double.POSITIVE_INFINITY;
        for (double[] web : webs) {
            if (web[5] > y && web[4] < y + MovementRules.HEIGHT) {
                out = Math.min(out, Far.of(Math.max(0.0, Math.max(web[0] - x, x - web[1])), Math.max(0.0, Math.max(web[2] - z, z - web[3]))));
            }
        }
        return out == Double.POSITIVE_INFINITY ? out : out + missing(x, z, y);
    }

    public double missing(double x, double z, double y) {
        return Math.max(0.0, way(x, z, y) - AHEAD * (y - height));
    }

    private boolean arrived(double x, double z, double inside) {
        return Arrays.stream(rects).anyMatch(rect -> within(x, rect[0], rect[1], inside) == x && within(z, rect[2], rect[3], inside) == z);
    }

    private double[] next(double x, double z, double y, double inside) {
        Corners now = corners(y);
        double[] out = ends(now.walls, x, z, inside);
        for (double[] corner : now.at) {
            double way = Far.of(corner[0] - x, corner[1] - z);
            if ((out == null || way + corner[2] < out[2]) && isFree(now.walls, x, z, corner[0], corner[1])) {
                out = new double[]{corner[0], corner[1], way + corner[2]};
            }
        }
        return out != null ? out : ends(new ArrayList<double[]>(), x, z, inside);
    }

    private double[] ends(List<double[]> walls, double x, double z, double inside) {
        double[] out = null;
        for (double[] rect : rects) {
            double toX = within(x, rect[0], rect[1], inside);
            double toZ = within(z, rect[2], rect[3], inside);
            double way = Far.of(within(x, rect[0], rect[1], 0.0) - x, within(z, rect[2], rect[3], 0.0) - z);
            if ((out == null || way < out[2]) && isFree(walls, x, z, toX, toZ)) {
                out = new double[]{toX, toZ, way};
            }
        }
        return out;
    }

    private static double within(double at, double low, double high, double inside) {
        double wide = Math.min((high - low) / 2.0, BESIDE + inside * (high - low) / 2.0);
        return Math.max(low + wide, Math.min(high - wide, at));
    }

    private Corners corners(double y) {
        int level = 0;
        while (level < tops.length && tops[level] <= y) {
            level++;
        }
        synchronized (corners) {
            if (corners[level] == null) {
                corners[level] = corners(level);
            }
            return corners[level];
        }
    }

    private Corners corners(int level) {
        List<double[]> closed = new ArrayList<double[]>();
        for (double[] wall : walls) {
            if (level < tops.length && wall[4] >= tops[level]) {
                closed.add(wall);
            }
        }
        List<double[]> open = new ArrayList<double[]>();
        for (double[] wall : closed) {
            for (int i = 0; i < 4; i++) {
                double x = i < 2 ? wall[0] - BESIDE : wall[1] + BESIDE;
                double z = i % 2 == 0 ? wall[2] - BESIDE : wall[3] + BESIDE;
                if (HopRects.holding(webs.toArray(new double[0][]), x, z) != null && isFree(closed, x, z, x, z)) {
                    double[] end = ends(closed, x, z, 0.0);
                    open.add(new double[]{x, z, end == null ? Double.POSITIVE_INFINITY : end[2]});
                }
            }
        }
        List<double[]> known = new ArrayList<double[]>();
        while (!open.isEmpty()) {
            double[] least = open.get(0);
            for (double[] one : open) {
                least = one[2] < least[2] ? one : least;
            }
            if (least[2] == Double.POSITIVE_INFINITY) {
                break;
            }
            open.remove(least);
            known.add(least);
            for (double[] one : open) {
                double way = least[2] + Far.of(one[0] - least[0], one[1] - least[1]);
                if (way < one[2] && isFree(closed, one[0], one[1], least[0], least[1])) {
                    one[2] = way;
                }
            }
        }
        return new Corners(closed, known.toArray(new double[0][]));
    }

    private static boolean isFree(List<double[]> walls, double x, double z, double toX, double toZ) {
        for (double[] wall : walls) {
            double from = 0.0;
            double to = 1.0;
            for (int side = 0; side < 4 && from <= to; side += 2) {
                double at = side == 0 ? x : z;
                double way = (side == 0 ? toX : toZ) - at;
                double low = wall[side] + SKIN - at;
                double high = wall[side + 1] - SKIN - at;
                if (way == 0.0) {
                    to = low < 0.0 && high > 0.0 ? to : -1.0;
                } else {
                    from = Math.max(from, Math.min(low / way, high / way));
                    to = Math.min(to, Math.max(low / way, high / way));
                }
            }
            if (from <= to) {
                return false;
            }
        }
        return true;
    }
}
