package de.legoshi.parkourcalc.core.route.smooth;

import java.util.Arrays;

final class ThrustFlow {

    private static final double IDLE_WEIGHT = 0.15;
    private static final int SWEEPS = 60;
    private static final int LOOK_ALL = 6;
    private static final double SETTLED = 1.0e-7;
    private static final double SURE = 1.0 + 1.0e-9;
    private static final double CLEAR = 1.0e-9;

    final int n;
    final double[][] weight;
    final boolean[][] keeps;
    final boolean[][] clamped;
    private final int[] rows = new int[2];
    private final int[][] from = new int[2][];
    private final double[] gain;
    private double drawn;
    private final double[][] bound = new double[2][];
    private final double[][] length = new double[2][];
    private final double[][][] line = new double[2][][];
    private final double[][] pull = new double[2][];
    private final double[][] reach = new double[2][];
    private final double[][] peak = new double[2][];
    private double[] slack = new double[0];
    private int[] live = new int[0];
    private final int[][] model = new int[2][];

    private final boolean through;
    private final double[] firm;

    ThrustFlow(PlanCalmModel model, PlanCalmModel.Path path, boolean through) {
        this(model, path, through, null);
    }

    ThrustFlow(PlanCalmModel model, PlanCalmModel.Path path, boolean through, double[] firm) {
        this.through = through;
        this.firm = firm;
        n = model.n;
        gain = new double[n];
        weight = new double[2][n];
        keeps = new boolean[2][n];
        clamped = new boolean[2][n];
        lean(model, path);
    }

    void lean(PlanCalmModel model, PlanCalmModel.Path path) {
        for (int i = 0; i < 2; i++) {
            System.arraycopy(path.keeps[i], 0, keeps[i], 0, n);
            System.arraycopy(path.clamped[i], 0, clamped[i], 0, n);
            rows[i] = 0;
            weights(model, path, i);
            gather(model, path, i);
        }
    }

    private void weights(PlanCalmModel model, PlanCalmModel.Path path, int i) {
        double later = 1.0;
        for (int t = n - 1; t >= 0; t--) {
            double gain;
            if (model.hit[i][t] != 0) {
                gain = 0.0;
                weight[i][t] = IDLE_WEIGHT;
            } else {
                double on = t + 1 < n && (through || path.keeps[i][t + 1]) ? model.drag[t] * later : 0.0;
                gain = path.clamped[i][t] ? 0.0 : model.slows[t] * (1.0 + on);
                weight[i][t] = Math.max(IDLE_WEIGHT, gain * gain);
            }
            weight[i][t] *= firm == null ? 1.0 : firm[t];
            later = gain;
        }
    }

    private void gather(PlanCalmModel model, PlanCalmModel.Path path, int i) {
        int most = 0;
        for (int k = 0; k < model.count; k++) {
            most += model.axis[k] == i ? 1 : 0;
        }
        if (from[i] == null || from[i].length < most) {
            from[i] = new int[most];
            bound[i] = new double[most];
            length[i] = new double[most];
            line[i] = new double[most][];
            pull[i] = new double[most];
            reach[i] = new double[most];
            peak[i] = new double[most];
            this.model[i] = new int[most];
        }
        Arrays.fill(pull[i], 0.0);
        for (int k = 0; k < model.count; k++) {
            if (model.axis[k] != i) {
                continue;
            }
            int row = rows[i]++;
            this.model[i][row] = k;
            if (row > 0 && this.model[i][row - 1] == k - 1 && opposite(model, k - 1, k)) {
                turned(i, row, path.miss[k]);
            } else {
                gather(model, path, i, row, k);
            }
        }
    }

    private static boolean opposite(PlanCalmModel model, int j, int k) {
        return model.kind[j] == model.kind[k] && model.tick[j] == model.tick[k] && model.sign[j] == -model.sign[k];
    }

    private void turned(int i, int row, double miss) {
        double[] other = line[i][row - 1];
        double[] own = new double[other.length];
        for (int t = 0; t < own.length; t++) {
            own[t] = -other[t];
        }
        line[i][row] = own;
        drawn = -drawn;
        from[i][row] = from[i][row - 1];
        bound[i][row] = drawn - miss;
        length[i][row] = length[i][row - 1];
        reach[i][row] = reach[i][row - 1];
        peak[i][row] = peak[i][row - 1];
    }

    private void gather(PlanCalmModel model, PlanCalmModel.Path path, int i, int row, int k) {
        int until = model.end(k);
        int first = gains(model, path, through, k, i, gain, 0);
        double[] own = new double[until - first];
        double[] heavy = weight[i];
        double[] thrust = path.thrust[i];
        double sign = model.sign[k];
        double sum = 0.0;
        double at = 0.0;
        double wide = 0.0;
        double high = 0.0;
        for (int t = first; t < until; t++) {
            double g = gain[t] * sign;
            double size = Math.abs(g);
            own[t - first] = g;
            wide += size;
            high = Math.max(high, size / heavy[t]);
            sum += g * g / heavy[t];
            at += g * thrust[t];
        }
        drawn = at;
        from[i][row] = first;
        line[i][row] = own;
        bound[i][row] = at - path.miss[k];
        length[i][row] = Math.max(1.0e-12, sum);
        reach[i][row] = wide * SURE;
        peak[i][row] = high * SURE;
    }

    static int gains(PlanCalmModel model, PlanCalmModel.Path path, boolean through, int k, int i, double[] gain, int least) {
        int what = model.kind[k];
        double position = what == PlanCalmModel.MOVE ? 0.0 : 1.0;
        double moving = 0.0;
        int t = model.tick[k] - 1;
        if (what == PlanCalmModel.REACH) {
            t = model.tick[k];
            moving = 1.0;
        } else if (what != PlanCalmModel.PLACE) {
            t = model.tick[k];
            double own = what == PlanCalmModel.RAW ? path.clamped[i][t] ? 0.0 : model.slows[t] : 1.0;
            gain[t] = own;
            moving = through || path.keeps[i][t] ? own : 0.0;
            t--;
        }
        for (; t >= least && model.hit[i][t] == 0; t--) {
            double own = path.clamped[i][t] ? 0.0 : model.slows[t] * ((model.stuck[i][t] ? 0.0 : position) + model.drag[t] * moving);
            gain[t] = own;
            moving = through || path.keeps[i][t] ? own : 0.0;
        }
        return t + 1;
    }

    double nearest(double[][] want, double[][] out) {
        double far = 0.0;
        for (int i = 0; i < 2; i++) {
            far = Math.max(far, nearest(i, want[i], out[i]));
        }
        return far;
    }

    int row(int i, int row) {
        return model[i][row];
    }

    int rows(int i) {
        return rows[i];
    }

    double[] line(int i, int row) {
        return line[i][row];
    }

    int from(int i, int row) {
        return from[i][row];
    }

    void pullOf(double[] known, double[][] out) {
        for (int i = 0; i < 2; i++) {
            Arrays.fill(out[i], 0.0);
            for (int row = 0; row < rows[i]; row++) {
                double by = known[model[i][row]];
                if (by == 0.0) {
                    continue;
                }
                double[] gain = line[i][row];
                for (int t = 0; t < gain.length; t++) {
                    out[i][from[i][row] + t] += by * gain[t];
                }
            }
        }
    }

    void forget() {
        Arrays.fill(pull[0], 0.0);
        Arrays.fill(pull[1], 0.0);
    }

    private double nearest(int i, double[] want, double[] out) {
        System.arraycopy(want, 0, out, 0, n);
        double[] pulls = pull[i];
        double[] heavy = weight[i];
        for (int k = 0; k < rows[i]; k++) {
            if (pulls[k] > 0.0) {
                shift(i, k, pulls[k], out, heavy);
            }
        }
        if (live.length < rows[i]) {
            live = new int[rows[i] + 32];
            slack = new double[rows[i] + 32];
        }
        Arrays.fill(slack, 0, rows[i], Double.MAX_VALUE);
        double moved = 0.0;
        double worst = 0.0;
        int alive = 0;
        for (int sweep = 0; sweep < SWEEPS; sweep++) {
            boolean all = sweep % LOOK_ALL == 0;
            worst = 0.0;
            int looks = all ? rows[i] : alive;
            alive = all ? 0 : alive;
            for (int look = 0; look < looks; look++) {
                int k = all ? look : live[look];
                if (pulls[k] == 0.0 && (!all || slack[k] + reach[i][k] * moved < -CLEAR)) {
                    continue;
                }
                double[] gain = line[i][k];
                int first = from[i][k];
                double at = -bound[i][k];
                for (int t = 0; t < gain.length; t++) {
                    at += gain[t] * out[first + t];
                }
                slack[k] = at - reach[i][k] * moved;
                double next = Math.max(0.0, pulls[k] + at / length[i][k]);
                double step = next - pulls[k];
                if (step != 0.0) {
                    pulls[k] = next;
                    shift(i, k, step, out, heavy);
                    moved += Math.abs(step) * peak[i][k];
                    worst = Math.max(worst, Math.abs(step) * length[i][k]);
                }
                if (all && next > 0.0) {
                    live[alive++] = k;
                }
            }
            if (worst < SETTLED && all) {
                break;
            }
        }
        return worst;
    }

    private void shift(int i, int k, double by, double[] out, double[] heavy) {
        double[] gain = line[i][k];
        int first = from[i][k];
        for (int t = 0; t < gain.length; t++) {
            out[first + t] -= by * gain[t] / heavy[first + t];
        }
    }
}
