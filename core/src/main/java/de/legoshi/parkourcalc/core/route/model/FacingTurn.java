package de.legoshi.parkourcalc.core.route.model;

import java.util.stream.IntStream;

public final class FacingTurn {

    public static final double CELL = 360.0 / 65536.0;
    private static final int STEPS_PER_CELL = 8;
    private static final int REACH = 3 * STEPS_PER_CELL;
    private static final int NUDGES = 3;

    private FacingTurn() {
    }

    public static float to(float facing, float target) {
        if (pushesAlike(facing, target)) {
            return 0.0F;
        }
        double want = near(facing, target);
        float goal = (float) want;
        float delta = (float) (want - facing);
        float up = delta;
        float down = delta;
        for (int i = 0; i <= NUDGES; i++) {
            if (facing + up == goal && pushesAlike(goal, target)) {
                return up;
            }
            if (facing + down == goal && pushesAlike(goal, target)) {
                return down;
            }
            up = Math.nextUp(up);
            down = Math.nextAfter(down, Double.NEGATIVE_INFINITY);
        }
        float closest = delta;
        double least = Double.POSITIVE_INFINITY;
        for (int i = 0; i <= REACH; i++) {
            for (int side = -1; side <= 1; side += 2) {
                float tried = (float) (want + side * i * CELL / STEPS_PER_CELL - facing);
                double off = difference(facing + tried, target);
                if (off < least) {
                    least = off;
                    closest = tried;
                }
            }
            if (least == 0.0) {
                break;
            }
        }
        return closest;
    }

    public static float by(float facing, float want) {
        float turn = (float) ((double) want - facing);
        return facing + turn == want ? turn : whole(facing, want);
    }

    public static float[] turned(float facing, float[] yaws) {
        float[] out = new float[yaws.length];
        for (int i = 0; i < yaws.length; i++) out[i] = turned(i == 0 ? facing : out[i - 1], yaws[i]);
        return out;
    }

    public static float[] turned(float facing, float[] yaws, int[] spins, int size) {
        float[] out = followed(facing, yaws, spins, size);
        for (int i = 0; i < out.length; i++) {
            float before = i == 0 ? facing : out[i - 1];
            out[i] = isSpin(before, out[i]) ? before + by(before, out[i]) : pushing(before, follow(before, out[i]), yaws[i]);
        }
        return out;
    }

    public static float turned(float facing, float yaw) {
        return pushing(facing, follow(facing, yaw), yaw);
    }

    public static float[] played(float facing, float[] yaws) {
        float[] out = new float[yaws.length];
        for (int i = 0; i < yaws.length; i++) {
            float before = i == 0 ? facing : out[i - 1];
            out[i] = before + by(before, follow(before, yaws[i]));
        }
        return out;
    }

    private static float pushing(float facing, float want, float yaw) {
        return facing + (pushesAlike(want, yaw) ? by(facing, want) : to(facing, yaw));
    }

    public static float follow(float facing, float target) {
        float turn = target - facing;
        return turn >= -180.0F && turn <= 180.0F ? (float) ((double) facing + turn) : (float) near(facing, target);
    }

    public static float[] followed(float facing, float[] yaws) {
        float[] out = new float[yaws.length];
        for (int i = 0; i < out.length; i++) out[i] = follow(i == 0 ? facing : out[i - 1], yaws[i]);
        return out;
    }

    public static int[] spins(float facing, float[] yaws) {
        return IntStream.range(0, yaws.length).filter(i -> isSpin(i == 0 ? facing : yaws[i - 1], yaws[i])).toArray();
    }

    public static float[] followed(float facing, float[] yaws, int[] spins, int size) {
        float[] out = new float[yaws.length];
        int spun = 0;
        for (int i = 0; i < out.length; i++) {
            float before = i == 0 ? facing : out[i - 1];
            boolean keeps = spun < spins.length && spins[spun] <= i + size - out.length && isSpin(before, yaws[i]);
            spun += keeps ? 1 : 0;
            out[i] = keeps ? yaws[i] : follow(before, yaws[i]);
        }
        return out;
    }

    public static float whole(float facing, float target) {
        if (!isSpin(facing, target)) return to(facing, target);
        float turn = (float) ((double) target - facing);
        float up = turn;
        float down = turn;
        for (int i = 0; i <= NUDGES; i++) {
            if (pushesAlike(facing + up, target)) return up;
            if (pushesAlike(facing + down, target)) return down;
            up = Math.nextUp(up);
            down = Math.nextAfter(down, Double.NEGATIVE_INFINITY);
        }
        return turn;
    }

    public static boolean isSpin(float before, float yaw) {
        return Math.abs((double) yaw - before) > 180.0;
    }

    public static float[] unwound(float facing, float[] yaws) {
        float[] out = new float[yaws.length];
        for (int i = 0; i < out.length; i++) {
            float before = i == 0 ? facing : out[i - 1];
            out[i] = Math.abs((double) yaws[i] - before) <= 180.0 ? yaws[i] : before + to(before, yaws[i]);
        }
        return out;
    }

    public static double near(float facing, double target) {
        return facing + least(target - facing);
    }

    public static double least(double turn) {
        double size = Math.abs(turn);
        if (size <= 180.0) return turn;
        if (size < 540.0) return turn > 0.0 ? turn - 360.0 : -(size - 360.0);
        return Math.IEEEremainder(turn, 360.0);
    }

    public static boolean pushesAlike(float a, float b) {
        return difference(a, b) == 0.0;
    }

    private static double difference(float a, float b) {
        float walkA = a * (float) Math.PI / 180.0F;
        float walkB = b * (float) Math.PI / 180.0F;
        float jumpA = a * 0.017453292F;
        float jumpB = b * 0.017453292F;
        return Math.abs(sin(walkA) - sin(walkB)) + Math.abs(cos(walkA) - cos(walkB))
                + Math.abs(sin(jumpA) - sin(jumpB)) + Math.abs(cos(jumpA) - cos(jumpB));
    }

    private static float sin(float rad) {
        return Sines.sin(rad);
    }

    private static float cos(float rad) {
        return Sines.cos(rad);
    }
}
