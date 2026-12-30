package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.Arrays;

public final class ButtonRay {

    public static final double NO = Double.NaN;
    private static final double REACH = 4.45;
    private static final double EYE = 1.62;
    private static final double SNEAK = 1.54;
    private static final int SAMPLES = 24;
    private static final double SURE = 0.15;
    private static final double SIDE = 0.1;

    private ButtonRay() {
    }

    public static boolean near(FastPlayer p, int[] button, double room) {
        return near(p.posX, p.posY, p.posZ, button, room);
    }

    static boolean near(double x, double y, double z, int[] button, double room) {
        double dx = x - button[0] - 0.5;
        double dy = y + EYE - button[1] - 0.5;
        double dz = z - button[2] - 0.5;
        double far = REACH + 0.6 + room;
        return dx * dx + dy * dy + dz * dz < far * far;
    }

    public static double pitch(FastWorld world, FastPlayer p, int[] button, float before, float now) {
        return near(p, button, 0.0) ? new Eye(world, p, button).pitch(before, now) : NO;
    }

    public static boolean hits(FastWorld world, FastPlayer p, float yaw, double pitch, int[] button) {
        return new Eye(world, p, button).hits(yaw, pitch);
    }

    static double[] facing(FastWorld world, FastPlayer p, int[] button) {
        double[] shape = world.at(button[0], button[1], button[2]).sight;
        double middle = Math.toDegrees(Math.atan2(-(button[0] + 0.5 - p.posX), button[2] + 0.5 - p.posZ));
        double low = 0.0;
        double high = 0.0;
        for (int corner = 0; corner < 4; corner++) {
            double dx = button[0] + shape[(corner & 1) == 0 ? 0 : 3] - p.posX;
            double dz = button[2] + shape[(corner & 2) == 0 ? 2 : 5] - p.posZ;
            double off = Math.IEEEremainder(Math.toDegrees(Math.atan2(-dx, dz)) - middle, 360.0);
            low = Math.min(low, off);
            high = Math.max(high, off);
        }
        return new double[]{middle + low, middle + high};
    }

    private static double[] eye(FastPlayer p) {
        return new double[]{p.posX, p.posY + (p.sneaking ? SNEAK : EYE), p.posZ};
    }

    static int[] first(FastWorld world, FastPlayer p, float yaw, double pitch) {
        double[] eye = eye(p);
        double[] way = way(yaw, pitch);
        int[] at = new int[4];
        double in = nearest(world, eye, way, at);
        if (!(in <= REACH)) {
            return null;
        }
        double[] boxes = world.at(at[0], at[1], at[2]).sight;
        for (int i = 0; i < boxes.length; i++) {
            int axis = i % 3;
            boolean low = i % 6 < 3;
            if (way[axis] != 0.0 && low == way[axis] > 0.0 && enter(eye, way, at[0], at[1], at[2], boxes, i / 6 * 6) == in && (at[axis] - eye[axis] + boxes[i]) / way[axis] == in) {
                at[3] = i % 6;
            }
        }
        return at;
    }

    private static double[] way(double yaw, double pitch) {
        double a = Math.toRadians(yaw);
        double b = Math.toRadians(pitch);
        return new double[]{-Math.sin(a) * Math.cos(b), -Math.sin(b), Math.cos(a) * Math.cos(b)};
    }

    private static double nearest(FastWorld world, double[] eye, double[] way, int[] at) {
        double least = Double.POSITIVE_INFINITY;
        for (int x = low(eye[0], REACH * way[0]); x <= high(eye[0], REACH * way[0]); x++) {
            for (int y = low(eye[1], REACH * way[1]); y <= high(eye[1], REACH * way[1]); y++) {
                for (int z = low(eye[2], REACH * way[2]); z <= high(eye[2], REACH * way[2]); z++) {
                    double in = enter(eye, way, x, y, z, world.at(x, y, z).sight);
                    if (in < least) {
                        least = in;
                        at[0] = x;
                        at[1] = y;
                        at[2] = z;
                    }
                }
            }
        }
        return least;
    }

    private static int low(double from, double way) {
        return (int) Math.floor(Math.min(from, from + way));
    }

    private static int high(double from, double way) {
        return (int) Math.floor(Math.max(from, from + way));
    }

    private static double enter(double[] eye, double[] way, int x, int y, int z, double[] boxes) {
        double least = Double.POSITIVE_INFINITY;
        for (int i = 0; i + 5 < boxes.length; i += 6) {
            least = Math.min(least, enter(eye, way, x, y, z, boxes, i));
        }
        return least;
    }

    private static double enter(double[] eye, double[] way, int x, int y, int z, double[] b, int i) {
        double in = 0.0;
        double out = REACH;
        for (int a = 0; a < 3; a++) {
            double cell = (a == 0 ? x : a == 1 ? y : z) - eye[a];
            double lo = cell + b[i + a];
            double hi = cell + b[i + 3 + a];
            if (Math.abs(way[a]) < 1.0e-12) {
                if (lo > 0.0 || hi < 0.0) {
                    return Double.POSITIVE_INFINITY;
                }
                continue;
            }
            double p = lo / way[a];
            double q = hi / way[a];
            in = Math.max(in, Math.min(p, q));
            out = Math.min(out, Math.max(p, q));
        }
        return in <= out ? in : Double.POSITIVE_INFINITY;
    }

    static final class Eye {
        private static final double TOUCH = 1.0e-6;

        private final double[] eye;
        private final int[] button;
        private final double[] own;
        private int[] cells = new int[0];
        private double[][] near = new double[0][];

        Eye(FastWorld world, FastPlayer p, int[] button) {
            this.eye = eye(p);
            this.button = button;
            this.own = world.at(button[0], button[1], button[2]).sight;
            int[] low = new int[3];
            int[] high = new int[3];
            for (int a = 0; a < 3; a++) {
                double least = eye[a];
                double most = eye[a];
                for (int i = a; i < own.length; i += 3) {
                    least = Math.min(least, button[a] + own[i]);
                    most = Math.max(most, button[a] + own[i]);
                }
                low[a] = (int) Math.floor(least - TOUCH);
                high[a] = (int) Math.floor(most + TOUCH);
            }
            for (int x = low[0]; x <= high[0]; x++) {
                for (int y = low[1]; y <= high[1]; y++) {
                    for (int z = low[2]; z <= high[2]; z++) {
                        double[] boxes = world.at(x, y, z).sight;
                        if (boxes.length >= 6 && !(x == button[0] && y == button[1] && z == button[2])) {
                            near = Arrays.copyOf(near, near.length + 1);
                            near[near.length - 1] = boxes;
                            cells = Arrays.copyOf(cells, cells.length + 3);
                            cells[cells.length - 3] = x;
                            cells[cells.length - 2] = y;
                            cells[cells.length - 1] = z;
                        }
                    }
                }
            }
        }

        boolean hits(double yaw, double pitch) {
            return hits(way(yaw, pitch));
        }

        private boolean hits(double[] way) {
            double most = enter(eye, way, button[0], button[1], button[2], own);
            if (!(most <= REACH)) {
                return false;
            }
            for (int i = 0; i < near.length; i++) {
                int x = cells[3 * i];
                int y = cells[3 * i + 1];
                int z = cells[3 * i + 2];
                if (enter(eye, way, x, y, z, near[i]) <= most && passes(0, x, most * way[0]) && passes(1, y, most * way[1]) && passes(2, z, most * way[2])) {
                    return false;
                }
            }
            return true;
        }

        private boolean passes(int axis, int cell, double way) {
            return cell >= low(eye[axis], way) && cell <= high(eye[axis], way);
        }

        double pitch(float before, float now) {
            Fan fan = new Fan(before, now);
            double best = NO;
            int most = 0;
            int run = 0;
            for (int i = 0; i <= SAMPLES && fan.open(); i++) {
                run = fan.hits(i) ? run + 1 : 0;
                if (run > most) {
                    most = run;
                    best = fan.pitch(i) - (run - 1) * fan.step / 2.0;
                }
            }
            return (most - 1) * fan.step > SURE ? best : NO;
        }

        boolean sees(float yaw) {
            Fan fan = new Fan(yaw, yaw);
            int wanted = 1;
            while (fan.open() && (wanted - 1) * fan.step <= SURE) {
                wanted++;
            }
            for (int last = wanted - 1; last <= SAMPLES && fan.open(); ) {
                int i = last;
                while (i > last - wanted && fan.hits(i)) {
                    i--;
                }
                if (i == last - wanted) {
                    return true;
                }
                last = i + wanted;
            }
            return false;
        }

        private final class Fan {
            private final double[][] yaws;
            private final double low;
            private final double step;
            private final double span;

            private Fan(float before, float now) {
                double[] all = before == now ? new double[]{now - SIDE, now + SIDE} : new double[]{before - SIDE, before + SIDE, now - SIDE, now + SIDE};
                yaws = new double[all.length][];
                double least = -90.0;
                double most = 90.0;
                for (int k = 0; k < all.length && least < most; k++) {
                    double yaw = Math.toRadians(all[k]);
                    yaws[k] = new double[]{Math.sin(yaw), Math.cos(yaw)};
                    double[] seen = range(-yaws[k][0], yaws[k][1]);
                    least = seen == null ? most : Math.max(least, seen[0]);
                    most = seen == null ? least : Math.min(most, seen[1]);
                }
                low = least;
                span = most - least;
                step = span / SAMPLES;
            }

            private boolean open() {
                return span > SURE;
            }

            private double pitch(int i) {
                return low + i * step;
            }

            private boolean hits(int i) {
                double pitch = Math.toRadians(pitch(i));
                double up = Math.sin(pitch);
                double flat = Math.cos(pitch);
                for (double[] yaw : yaws) {
                    if (!Eye.this.hits(new double[]{-yaw[0] * flat, -up, yaw[1] * flat})) {
                        return false;
                    }
                }
                return true;
            }
        }

        private double[] range(double wx, double wz) {
            double in = 0.0;
            double out = REACH;
            for (int i = 0; i < 3; i += 2) {
                double way = i == 0 ? wx : wz;
                double lo = button[i] + own[i] - eye[i];
                double hi = button[i] + own[i + 3] - eye[i];
                if (Math.abs(way) < 1.0e-12) {
                    if (lo > 0.0 || hi < 0.0) {
                        return null;
                    }
                    continue;
                }
                in = Math.max(in, Math.min(lo / way, hi / way));
                out = Math.min(out, Math.max(lo / way, hi / way));
            }
            if (in >= out) {
                return null;
            }
            double low = 90.0;
            double high = -90.0;
            for (int corner = 0; corner < 4; corner++) {
                double pitch = -Math.toDegrees(Math.atan2(button[1] + own[(corner & 1) == 0 ? 1 : 4] - eye[1], (corner & 2) == 0 ? in : out));
                low = Math.min(low, pitch);
                high = Math.max(high, pitch);
            }
            return new double[]{low, high};
        }
    }
}
