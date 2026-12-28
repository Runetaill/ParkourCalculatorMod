package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;

final class RowsUnspun {

    private static final int[] CELLS = {0, -1, 1, -2, 2, -4, 4, -9, 9};
    private static final double AHEAD = 6.0;
    private static final int LEAD = 30;
    private static final int TRIES = 40;
    private static final double LEAST = 3.0e-6;
    private static final double PAST = 1.5;

    private final FastPlayer origin;
    private final int[] keys;
    private final float[] yaws;
    private final FastWorld[] worlds;
    private final Movement189 movement;
    private final FastPlayer[] old;
    private final FastPlayer[] now;
    private final float[] out;
    private final double[][] aim;

    private RowsUnspun(FastPlayer origin, int[] keys, float[] yaws, FastWorld[] worlds) {
        this.origin = origin.copy();
        this.origin.follows = false;
        this.keys = keys;
        this.yaws = yaws;
        this.worlds = worlds;
        movement = Movement189.on(worlds[0]);
        old = ModelReplay.states(worlds, 0, this.origin, keys, yaws);
        now = new FastPlayer[old.length];
        out = new float[yaws.length];
        aim = new double[2][old.length];
        now[0] = this.origin;
    }

    static float[] laid(FastPlayer origin, int[] keys, float[] yaws, FastWorld[] worlds) {
        RowsUnspun way = new RowsUnspun(origin, keys, yaws, worlds);
        return way.lays() ? way.out : null;
    }

    private boolean lays() {
        int tries = 0;
        for (int i = 0; i < out.length; i++) {
            step(i);
            if (isLike(now[i + 1], old[i + 1])) continue;
            if (++tries > TRIES) return false;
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

    private static double past(double off) {
        return off == 0.0 ? 0.0 : Math.copySign(Math.max(LEAST, Math.min(PAST * Math.abs(off), 1.0e-4)), off);
    }

    private void step(int i) {
        movement.world(ModelReplay.at(worlds, i));
        float near = FacingTurn.follow(i == 0 ? origin.yaw : out[i - 1], yaws[i]);
        double least = Double.POSITIVE_INFINITY;
        for (int cell : CELLS) {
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
