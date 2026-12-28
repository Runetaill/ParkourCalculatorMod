package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;

import java.util.SplittableRandom;

final class StepEdit {

    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;
    private static final int[] PRESSES = {
            RUNS, RUNS, RUNS, FastMovement.W, 0, FastMovement.S, RUNS | FastMovement.SNEAK, RUNS | FastMovement.JUMP,
            RUNS | FastMovement.A, RUNS | FastMovement.D, FastMovement.A, FastMovement.D, FastMovement.JUMP
    };
    private static final int MOST = 3;
    private static final int SPARE = 6;
    private static final double WIDEST = 40.0;
    private static final double NARROWER = 8.0;
    private static final double NARROW = 0.1;

    private final SplittableRandom random;
    private final int longest;
    final int[] keys;
    final float[] yaws;
    int ticks;

    StepEdit(SplittableRandom random, int longest) {
        this.random = random;
        this.longest = longest - SPARE;
        this.keys = new int[longest];
        this.yaws = new float[longest];
    }

    void of(int[] pressed, float[] turned) {
        ticks = Math.min(pressed.length, longest);
        System.arraycopy(pressed, 0, keys, 0, ticks);
        System.arraycopy(turned, 0, yaws, 0, ticks);
        double wide = random.nextBoolean() ? 1.0 : NARROW;
        for (int n = 1 + random.nextInt(MOST); n > 0; n--) {
            changes(wide);
        }
    }

    private void changes(double wide) {
        double by = wide * WIDEST * Math.exp(-NARROWER * random.nextDouble()) * StepDart.gauss(random);
        int one = random.nextInt(ticks);
        int other = random.nextInt(ticks);
        int from = Math.min(one, other);
        int to = Math.max(one, other);
        switch (random.nextInt(12)) {
            case 0:
            case 1:
                turns(from, ticks - 1, by);
                break;
            case 2:
            case 3:
                turns(from, to, by);
                break;
            case 4:
                turns(0, ticks - 1, by);
                break;
            case 5:
                bulges(from, to, by);
                break;
            case 6:
                evens(from, to);
                break;
            case 7:
                cuts(from);
                break;
            case 8:
                doubles(from);
                break;
            case 9:
                presses(from, random.nextBoolean() ? Math.min(ticks - 1, from + random.nextInt(3)) : to);
                break;
            case 10:
                if (random.nextInt(3) == 0) {
                    faces(from, to, random.nextInt(360) - 180);
                } else {
                    yaws[from] += by;
                }
                break;
            default:
                keys[from] = keys[random.nextInt(ticks)] ^ (random.nextBoolean() ? FastMovement.JUMP : 0);
        }
    }

    private void turns(int from, int to, double by) {
        for (int t = from; t <= to; t++) {
            yaws[t] += by;
        }
    }

    private void bulges(int from, int to, double by) {
        int mid = (from + to) / 2;
        for (int t = from; t <= to; t++) {
            yaws[t] += by * (1.0 - Math.abs(t - mid) / (1.0 + (to - from) / 2.0));
        }
    }

    private void evens(int from, int to) {
        float first = yaws[from];
        double turn = yaws[to] - first;
        turn -= 360.0 * Math.rint(turn / 360.0);
        for (int t = from; t <= to; t++) {
            yaws[t] = (float) (first + turn * (t - from) / Math.max(1, to - from));
        }
    }

    private void faces(int from, int to, float yaw) {
        for (int t = from; t <= to; t++) {
            yaws[t] = yaw;
        }
    }

    private void cuts(int at) {
        if (ticks > 2) {
            System.arraycopy(keys, at + 1, keys, at, ticks - at - 1);
            System.arraycopy(yaws, at + 1, yaws, at, ticks - at - 1);
            ticks--;
        }
    }

    private void doubles(int at) {
        if (ticks < longest) {
            System.arraycopy(keys, at, keys, at + 1, ticks - at);
            System.arraycopy(yaws, at, yaws, at + 1, ticks - at);
            ticks++;
        }
    }

    private void presses(int from, int to) {
        int pressed = PRESSES[random.nextInt(PRESSES.length)];
        for (int t = from; t <= to; t++) {
            keys[t] = pressed;
        }
    }
}
