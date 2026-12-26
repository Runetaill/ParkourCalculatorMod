package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.SplittableRandom;

public final class RouteShake implements RouteSmoother {

    private static final int A = FastMovement.A;
    private static final int D = FastMovement.D;
    private static final int[] SIDES = {0, A, D};
    private static final float SIDE_TURN = 45.0F;
    private static final int SIDE_TICKS = 12;
    private static final double HOT = 3.0;
    private static final double WARM = 0.05;
    private static final double COLD = 0.02;
    private static final int LOOKS = 64;

    private final SplittableRandom random;
    private Task task;
    private int n;
    private float first;
    private Movement189 movement;
    private int[] keys;
    private float[] yaws;
    private int[] nextKeys;
    private float[] nextYaws;
    private FastPlayer[] at;
    private FastPlayer[] next;
    private FastPlayer[] seen;

    public RouteShake(long seed) {
        random = new SplittableRandom(seed);
    }

    @Override
    public void smooth(Task task, Better better) {
        this.task = task;
        n = task.ticks();
        keys = task.keys();
        yaws = task.yaws();
        if (n == 0 || !task.lands(keys, yaws)) {
            return;
        }
        first = task.origin().yaw;
        for (int t = 0; t < n; t++) {
            float before = t == 0 ? first : yaws[t - 1];
            yaws[t] = (float) (before + RouteStyle.wrap(yaws[t] - before));
        }
        if (!task.lands(keys, yaws)) {
            yaws = task.yaws();
        }
        nextKeys = keys.clone();
        nextYaws = yaws.clone();
        at = task.play(keys, yaws);
        next = task.play(keys, yaws);
        seen = new FastPlayer[n + 1];
        movement = Movement189.on(task.worldAt(0));
        shake(better);
    }

    private void shake(Better better) {
        double given = task.worth(keys, yaws);
        double now = given;
        double best = given;
        int[] bestKeys = keys.clone();
        float[] bestYaws = yaws.clone();
        double hot = Math.max(COLD, Math.min(HOT, WARM * given));
        double heat = hot;
        for (int look = 0; ; look++) {
            if (look % LOOKS == 0) {
                if (task.over()) {
                    break;
                }
                heat = hot * Math.pow(COLD / hot, Math.min(1.0, task.spentNanos() / (double) task.coreNanos));
            }
            System.arraycopy(keys, 0, nextKeys, 0, n);
            System.arraycopy(yaws, 0, nextYaws, 0, n);
            int from = random.nextInt(2) == 0 ? change() : Math.min(change(), change());
            if (!plays(from)) {
                continue;
            }
            double worth = RouteStyle.whole(at[0], nextYaws, nextKeys, seen);
            if (worth >= now && random.nextDouble() >= Math.exp((now - worth) / heat)) {
                continue;
            }
            now = worth;
            swaps(from);
            if (worth < best) {
                best = worth;
                System.arraycopy(keys, 0, bestKeys, 0, n);
                System.arraycopy(yaws, 0, bestYaws, 0, n);
            }
        }
        if (best < given && task.lands(bestKeys, bestYaws)) {
            better.take(bestKeys, bestYaws);
        }
    }

    private boolean plays(int from) {
        System.arraycopy(at, 0, seen, 0, from + 1);
        System.arraycopy(next, from + 1, seen, from + 1, n - from);
        for (int t = from; t < n; t++) {
            FastPlayer p = seen[t + 1];
            p.copyFrom(seen[t]);
            p.yaw = nextYaws[t];
            movement.world(task.worldAt(t));
            movement.tick(p, nextKeys[t]);
        }
        return task.goal.reached(seen[n]) && (task.via == null || Task.within(seen[task.viaTick], task.via)) && task.holds(seen, nextYaws);
    }

    private void swaps(int from) {
        int[] oldKeys = keys;
        float[] oldYaws = yaws;
        keys = nextKeys;
        yaws = nextYaws;
        nextKeys = oldKeys;
        nextYaws = oldYaws;
        for (int t = from + 1; t <= n; t++) {
            FastPlayer old = at[t];
            at[t] = next[t];
            next[t] = old;
        }
    }

    private int change() {
        int from = random.nextInt(n);
        int to = Math.min(n, from + 1 + (int) Math.pow(1 + random.nextInt(n), random.nextDouble()));
        float before = from == 0 ? first : nextYaws[from - 1];
        float after = nextYaws[to < n ? to : n - 1];
        double turn = (random.nextDouble() * 2.0 - 1.0) * Math.pow(10.0, random.nextDouble() * 4.0 - 2.0);
        switch (random.nextInt(12)) {
            case 0:
            case 1:
                bends(from, to, turn, 0.0);
                break;
            case 2:
            case 3:
                bends(from, to, turn, 1.0);
                break;
            case 4:
            case 5:
            case 6:
                double by = random.nextInt(3) == 0 ? random.nextDouble() : 1.0;
                for (int t = from; t < to; t++) {
                    nextYaws[t] += (float) (by * (before + (after - before) * (t - from + 1.0) / (to - from + 1.0) - nextYaws[t]));
                }
                break;
            case 7:
                float held = random.nextInt(2) == 0 ? after : before;
                for (int t = from; t < to; t++) {
                    nextYaws[t] = held;
                }
                break;
            case 8:
                int pressed = nextKeys[random.nextInt(2) == 0 && to < n ? to : Math.max(0, from - 1)] & ~FastMovement.JUMP;
                for (int t = from; t < to; t++) {
                    nextKeys[t] = nextKeys[t] & FastMovement.JUMP | pressed;
                }
                break;
            case 9:
                strafes(from, Math.min(to, from + SIDE_TICKS), SIDES[random.nextInt(SIDES.length)]);
                break;
            case 10:
                bends(from, n, turn, 0.0);
                break;
            default:
                for (int t = from; t < to; t++) {
                    nextYaws[t] = (float) (before + turn * (t - from + 1));
                }
        }
        return from;
    }

    private void bends(int from, int to, double turn, double round) {
        double middle = (to - from + 1) / 2.0;
        for (int t = from; t < to; t++) {
            nextYaws[t] += (float) (turn * (1.0 - round * Math.abs(t - from + 1 - middle) / middle));
        }
    }

    private void strafes(int from, int to, int side) {
        for (int t = from; t < to; t++) {
            if ((nextKeys[t] & FastMovement.W) != 0) {
                nextYaws[t] += leans(side) - leans(nextKeys[t]);
                nextKeys[t] = nextKeys[t] & ~(A | D) | side;
            }
        }
    }

    private static float leans(int keys) {
        return (keys & A) != 0 ? SIDE_TURN : (keys & D) != 0 ? -SIDE_TURN : 0.0F;
    }
}
