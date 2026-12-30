package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.Random;

final class RowsUnspun {

    private static final int[] CELLS = {0, -1, 1, -2, 2, -4, 4, -9, 9, -20, 20, -45, 45, -100, 100, -200, 200};
    private static final int NEAR = 9;
    private static final double NEAR_OFF = 1.0e-4;
    private static final double AHEAD = 6.0;
    private static final int LEAD = 30;
    private static final double LEAST = 3.0e-6;
    private static final double PAST = 1.5;
    private static final int STUCK = 6;
    private static final int[] WINDOWS = {60, 30, 100};
    private static final int CLIMBS = 20_000;
    private static final int TURNED = 3;
    private static final double FARTHEST = 9.0;
    private static final double CLOSE = 2.0e-5;
    private static final double MISSED = 1.0;
    private static final int ROUNDS = 8;
    private static final double TILT = 0.2;
    private static final double WIDEST = 2.0;

    private final FastPlayer origin;
    private final int[] keys;
    private final float[] yaws;
    private final FastWorld[] worlds;
    private final Movement189 movement;
    private final FastPlayer[] old;
    private final FastPlayer[] now;
    private final float[] out;
    private final double[][] aim;
    private final int widest;

    private RowsUnspun(FastPlayer origin, int[] keys, float[] yaws, FastPlayer[] old, FastWorld[] worlds, int widest) {
        this.origin = origin;
        this.old = old;
        this.keys = keys;
        this.yaws = yaws;
        this.worlds = worlds;
        movement = Movement189.on(worlds[0]);
        now = new FastPlayer[old.length];
        out = new float[yaws.length];
        aim = new double[2][old.length];
        now[0] = origin;
        this.widest = widest;
    }

    static float[] laid(FastPlayer origin, int[] keys, float[] yaws, FastWorld[] worlds, RouteGoal goal) {
        FastPlayer from = origin.copy();
        from.follows = false;
        FastPlayer[] old = ModelReplay.states(worlds, 0, from, keys, yaws);
        return goal.reached(GoalReach.probe(old[keys.length])) ? new RowsUnspun(from, keys, yaws, old, worlds, NEAR).line() : null;
    }

    static float[] beside(FastPlayer origin, int[] keys, float[] yaws, FastPlayer[] old, FastWorld[] worlds) {
        return new RowsUnspun(origin, keys, yaws, old, worlds, CELLS.length).line();
    }

    private float[] line() {
        return lays() ? out : null;
    }

    private boolean lays() {
        int[] at = new int[out.length];
        int climbed = -WINDOWS[0];
        for (int i = 0; i < out.length; i++) {
            step(i);
            if (isLike(now[i + 1], old[i + 1])) continue;
            if (++at[i] > STUCK || i < climbed + WINDOWS[0]) {
                int last = i;
                if (Arrays.stream(WINDOWS).noneMatch(window -> climbs(Math.max(0, last - window), last))) return false;
                climbed = i;
                for (double[] axis : aim) Arrays.fill(axis, 0.0);
                continue;
            }
            int from = Math.max(0, i - LEAD);
            double x = past(now[i + 1].posX - old[i + 1].posX);
            double z = past(now[i + 1].posZ - old[i + 1].posZ);
            for (int t = from + 1; t <= i + 1; t++) {
                aim[0][t] -= x;
                aim[1][t] -= z;
            }
            i = from - 1;
        }
        return true;
    }

    private boolean climbs(int from, int last) {
        Random random = new Random(last);
        int rounds = ROUNDS;
        while (rounds > 0 && nears(from, last)) rounds--;
        double best = worth(last);
        for (int k = 0; k < CLIMBS && best > CLOSE; k++) {
            float[] was = Arrays.copyOfRange(out, from, last + 1);
            FastPlayer[] had = Arrays.copyOfRange(now, from + 1, last + 2);
            int first = last;
            for (int i = random.nextInt(TURNED); i >= 0; i--) {
                int t = from + random.nextInt(last - from + 1);
                double cells = Math.pow(2.0, FARTHEST * random.nextDouble());
                out[t] = (float) (out[t] + (random.nextBoolean() ? cells : -cells) * FacingTurn.CELL);
                first = Math.min(first, t);
            }
            boolean holds = plays(first, last);
            if (holds) turn(last, out[last]);
            double off = holds ? worth(last) : Double.POSITIVE_INFINITY;
            if (off <= best) {
                best = off;
                continue;
            }
            restores(from, was, had);
        }
        return best < MISSED;
    }

    private boolean nears(int from, int last) {
        int n = last - from;
        double before = worth(last);
        double[] off = offs(now[last], old[last]);
        float[] was = Arrays.copyOfRange(out, from, last + 1);
        FastPlayer[] had = Arrays.copyOfRange(now, from + 1, last + 2);
        double[][] moves = new double[n][];
        for (int t = 0; t < n; t++) {
            out[from + t] = (float) (was[t] + TILT);
            moves[t] = plays(from + t, last) ? offs(now[last], had[n - 1]) : new double[off.length];
            restores(from, was, had);
        }
        double[][] square = new double[4][5];
        for (int a = 0; a < 4; a++) {
            for (int b = 0; b < 4; b++) {
                for (double[] move : moves) square[a][b] += move[a] * move[b];
            }
            square[a][a] += 1.0e-16;
            square[a][4] = -off[a];
        }
        double[] pull = solved(square);
        for (double share = 1.0; share > 0.1; share /= 2.0) {
            for (int t = 0; t < n; t++) {
                double turn = 0.0;
                for (int a = 0; a < 4; a++) turn += moves[t][a] * pull[a];
                out[from + t] = (float) (was[t] + Math.max(-WIDEST, Math.min(WIDEST, share * turn * TILT)));
            }
            if (plays(from, last)) {
                turn(last, out[last]);
                if (worth(last) < before) return true;
            }
            restores(from, was, had);
        }
        return false;
    }

    private boolean plays(int from, int last) {
        for (int t = from; t < last; t++) {
            turn(t, out[t]);
            if (!isLike(now[t + 1], old[t + 1])) return false;
        }
        return true;
    }

    private void restores(int from, float[] was, FastPlayer[] had) {
        System.arraycopy(was, 0, out, from, was.length);
        System.arraycopy(had, 0, now, from + 1, had.length);
    }

    private static double[] solved(double[][] m) {
        int n = m.length;
        for (int a = 0; a < n; a++) {
            for (int b = a + 1; b < n; b++) {
                double by = m[b][a] / m[a][a];
                for (int k = a; k <= n; k++) m[b][k] -= by * m[a][k];
            }
        }
        double[] out = new double[n];
        for (int a = n - 1; a >= 0; a--) {
            out[a] = m[a][n];
            for (int b = a + 1; b < n; b++) out[a] -= m[a][b] * out[b];
            out[a] /= m[a][a];
        }
        return out;
    }

    private static double[] offs(FastPlayer p, FastPlayer q) {
        return new double[]{p.posX - q.posX, p.posZ - q.posZ, p.motionX - q.motionX, p.motionZ - q.motionZ};
    }

    private double worth(int last) {
        return isLike(now[last + 1], old[last + 1]) ? astray(now[last + 1], last + 1) : MISSED + astray(now[last], last);
    }

    private void turn(int i, float yaw) {
        movement.world(ModelReplay.at(worlds, i));
        FastPlayer next = now[i].copy();
        next.yaw = yaw;
        movement.tick(next, keys[i]);
        now[i + 1] = next;
    }

    private double astray(FastPlayer p, int tick) {
        FastPlayer q = old[tick];
        return Math.abs(p.posX - q.posX) + Math.abs(p.posZ - q.posZ) + Math.abs(p.motionX - q.motionX) + Math.abs(p.motionZ - q.motionZ);
    }

    private static double past(double off) {
        return off == 0.0 ? 0.0 : Math.copySign(Math.max(LEAST, Math.min(PAST * Math.abs(off), 1.0e-4)), off);
    }

    private void step(int i) {
        movement.world(ModelReplay.at(worlds, i));
        float near = FacingTurn.follow(i == 0 ? origin.yaw : out[i - 1], yaws[i]);
        double least = Double.POSITIVE_INFINITY;
        for (int k = 0; k < widest && (k < NEAR || least > NEAR_OFF); k++) {
            int cell = CELLS[k];
            float yaw = cell == 0 ? near : (float) (near + cell * FacingTurn.CELL);
            FastPlayer next = now[i].copy();
            next.yaw = yaw;
            movement.tick(next, keys[i]);
            double off = off(next, i + 1);
            if (off >= least) continue;
            least = off;
            now[i + 1] = next;
            out[i] = yaw;
            if (off == 0.0) return;
        }
    }

    private double off(FastPlayer p, int tick) {
        FastPlayer q = old[tick];
        double x = p.posX - q.posX - aim[0][tick] + AHEAD * (p.motionX - q.motionX);
        double z = p.posZ - q.posZ - aim[1][tick] + AHEAD * (p.motionZ - q.motionZ);
        return Math.sqrt(x * x + z * z) + (isLike(p, q) ? 0.0 : 1.0);
    }

    private static boolean isLike(FastPlayer p, FastPlayer q) {
        return p.onGround == q.onGround && p.collidedHorizontally == q.collidedHorizontally && Math.abs(p.posY - q.posY) < 1.0e-3
                && Math.abs(p.posX - q.posX) < 1.0e-2 && Math.abs(p.posZ - q.posZ) < 1.0e-2;
    }
}
