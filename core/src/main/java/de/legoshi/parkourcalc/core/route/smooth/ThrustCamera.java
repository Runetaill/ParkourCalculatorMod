package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.anglesolver.solver.Angles;

import java.util.Arrays;

final class ThrustCamera {

    private static final Grid WIDE = new Grid(144, new int[]{1, 2, 3, 4, 5, 6, 8, 10, 13, 16, 20, 24});
    private static final int AGES = 6;
    private static final int SETS = PlanCalmModel.SETS.length;
    private static final int REST = 1;
    private static final int TURN = REST + 2 * AGES;
    private static final double CALM = 15.0;
    private static final double START = 0.6;
    private static final double BACK = 1.5;
    private static final double BACK_FULL = 14.0;
    private static final double FAR = 1.0e9;
    private static final double ALIVE = 4.0;
    private static final double ALIVE_ROUGH = 9.0;
    private static final int SPOTS = 16;
    private static final long SPOT = (1L << SPOTS) - 1L;
    private static final double UNIT = 1 << 28;
    private static final long NEVER = 1L << 62;
    private static final double OPEN = 9.0;
    private static final int MOST_ROWS = 60;
    private static final int ROUGH_ROWS = 22;
    private static final int ALL_ROWS = 1200;
    private static final int BINS = 256;
    private static final int WIDEST = 64;
    private static final int BEFORE = 10;

    static final class Grid {
        final int around;
        final double size;
        final int flick;
        final int back;
        final int states;
        final int[] step;
        final long[][] into;
        final int[] plain;
        final int[] all;
        final int[] older;
        final long[][] near;

        Grid(int around, int[] levels) {
            this.around = around;
            size = 360.0 / around;
            flick = TURN + 2 * levels.length;
            back = flick + 2;
            states = back + 2;
            step = new int[states];
            into = new long[states][states];
            for (int s = TURN; s < states; s++) {
                step[s] = way(s) * (s >= flick ? around / 8 : levels[(s - TURN) / 2]);
            }
            for (int from = 0; from < states; from++) {
                for (int to = 0; to < states; to++) {
                    double worth = pass(from, to);
                    into[to][from] = worth < FAR ? units(worth) : NEVER;
                }
            }
            all = new int[states - TURN + 3];
            plain = new int[all.length - 2];
            int kept = 0;
            for (int s = 0; s < states; s++) {
                if (s < TURN ? s == 0 || (s - REST) % AGES == 0 : s < flick || s >= back) {
                    plain[kept++] = s;
                }
            }
            System.arraycopy(plain, 0, all, 0, kept);
            all[kept] = flick;
            all[kept + 1] = flick + 1;
            near = new long[around][3];
            for (int a = 0; a < around; a++) {
                for (int by : step) {
                    int next = ((a + by) % around + around) % around;
                    near[a][next >> 6] |= 1L << next;
                }
            }
            older = new int[TURN];
            for (int s = REST; s < TURN; s++) {
                older[s] = (s - REST) % AGES == AGES - 1 ? s : s + 1;
            }
        }

        private int way(int s) {
            return s < TURN ? s == 0 ? 0 : s - REST < AGES ? 1 : -1 : (s - TURN) % 2 == 0 ? 1 : -1;
        }

        private double pass(int from, int to) {
            boolean out = to >= flick && to < back;
            double was = from >= flick ? 0.0 : step[from] * size;
            double now = to >= flick ? 0.0 : step[to] * size;
            if (from >= flick && from < back) {
                return to >= back && way(to) != way(from) ? 0.0 : FAR;
            }
            if (to >= back) {
                return FAR;
            }
            if (out) {
                return Math.abs(was) <= CALM ? 0.4 : FAR;
            }
            if (from >= back && Math.abs(now) > CALM) {
                return FAR;
            }
            double change = from >= back ? 0.0 : Math.abs(now - was);
            double cost = RouteStyle.JERK * change * change + RouteStyle.CHANGE * change;
            boolean free = from == 0 || from >= back;
            if (to == 0) {
                return free ? cost : FAR;
            }
            int age = from >= REST && from < TURN ? (from - REST) % AGES + 1 : 0;
            if (to < TURN) {
                return !free && way(from) == way(to) && (to - REST) % AGES == Math.min(AGES - 1, age) ? cost : FAR;
            }
            double turn = Math.abs(now);
            cost += (turn < 4.0 ? 0.15 : 0.0) + RouteStyle.SQUARE * turn * turn + RouteStyle.TRAVEL * turn + RouteStyle.HEAVY_WORTH * Math.max(0.0, turn - RouteStyle.HEAVY);
            if (free || way(from) == way(to)) {
                return cost + (free || age >= AGES ? START : 0.0);
            }
            return cost + START + (age < AGES ? 1.0 : 0.4) + BACK * (1.0 - age / 12.0) * Math.min(1.0, Math.max(turn, Math.abs(was)) / BACK_FULL + 0.3);
        }
    }

    static final class Desk {
        private final int[][] angle;
        private final int[][] set;
        private final int[][] first;
        private final long[][] slow;
        private final long[][] fast;
        private final int[][] parent;
        private final int[][] state;
        private final int[][] begins;
        private final int[][] mode;
        private final long[][] worth;
        private int[] cell = new int[0];
        private int[] cellMode = new int[0];
        private long[] later = new long[0];

        Desk(int n) {
            angle = new int[n][];
            set = new int[n][];
            first = new int[n][];
            slow = new long[n][];
            fast = new long[n][];
            parent = new int[n][];
            state = new int[n][];
            begins = new int[n][];
            mode = new int[n][];
            worth = new long[n][];
        }
    }

    private final Grid grid = WIDE;
    private final int around;
    private final int states;
    private final double[] sines;
    private final double[] cosines;
    private final boolean[] flicks;
    private final PlanCalmModel model;
    private final int n;
    private double start;
    private int from;
    private int to;
    private boolean sprints;
    private final double[][][] push;
    private final int[] kind;
    private final double[][][] thrustX;
    private final double[][][] thrustZ;
    private final double[] middle;
    private final double[][] away;
    private final boolean[] ready;
    private final long[][] swaps = new long[SETS][SETS];
    private final int[][] angle;
    private final int[][] set;
    private final int[] count;
    private final int[][] parent;
    private final int[][] state;
    private final int[][] begins;
    private final int[][] mode;
    private final long[][] worth;
    private final Desk desk;
    private final int[] goes;
    private final int[] ends;
    private final long[] lows;
    private final int[] spot;
    private final int[] spotLow;
    private final int[] spotRow;
    private final double[][] rowPrice;
    private final double[] price;
    private final int[] cells;
    private final long[][] worths = new long[SETS][];
    private final int[] bins = new int[BINS + 1];
    private final int[][] first;
    private final long[][] slow;
    private final long[][] fast;
    private final long[] reached = new long[3];
    private final long[] open = new long[3];

    final double[] yaw;
    final int[] keys;
    final double[][] thrust;
    double after = Double.NaN;
    private final int[] wide;
    private int done;
    private boolean rough;

    ThrustCamera(PlanCalmModel model, double start, double[][] place, double[][] came, Desk desk) {
        this.desk = desk;
        around = grid.around;
        states = grid.states;
        sines = new double[around];
        cosines = new double[around];
        price = new double[around * SETS];
        cells = new int[around * SETS + 1];
        rowPrice = new double[2 * SETS][around];
        this.model = model;
        n = model.n;
        push = new double[n][2 * SETS][];
        angle = desk.angle;
        set = desk.set;
        count = new int[n];
        goes = new int[states];
        ends = new int[states];
        lows = new long[states];
        spot = new int[states * SETS];
        spotLow = new int[states * SETS];
        spotRow = new int[states * SETS];
        first = desk.first;
        slow = desk.slow;
        fast = desk.fast;
        parent = desk.parent;
        begins = desk.begins;
        mode = desk.mode;
        worth = desk.worth;
        state = desk.state;
        away = new double[n][];
        ready = new boolean[n];
        kind = new int[n];
        thrustX = new double[n][][];
        thrustZ = new double[n][][];
        wide = new int[n];
        yaw = new double[n];
        keys = new int[n];
        thrust = new double[2][n];
        middle = new double[n];
        flicks = new boolean[n];
        double[] out = new double[2];
        for (int t = 0; t < n; t++) {
            for (int k = 0; k < SETS; k++) {
                for (int fast = 0; fast < 2; fast++) {
                    model.thrust(t, 0.0, k, fast == 1, out);
                    push[t][2 * k + fast] = out.clone();
                }
            }
            kind[t] = t;
            for (int same = 0; same < t && kind[t] == t; same++) {
                kind[t] = kind[same] == same && Arrays.deepEquals(push[same], push[t]) ? same : t;
            }
            middle[t] = RouteStyle.heading(place, t);
            flicks[t] = model.jumps[t] && RouteStyle.straightens(place, t, came);
        }
        for (int a = 0; a < SETS; a++) {
            for (int b = 0; b < SETS; b++) {
                swaps[a][b] = units(a == b ? 0.0 : RouteStyle.switches(PlanCalmModel.SETS[a], PlanCalmModel.SETS[b]));
            }
        }
        window(0, n, start, model.sprintsAtStart, Double.NaN, false);
    }

    private static long units(double worth) {
        return (long) (worth * UNIT + 0.5) << SPOTS;
    }

    void window(int from, int to, double start, boolean sprints, double after, boolean rough) {
        this.rough = rough;
        this.from = from;
        this.to = to;
        this.start = start;
        this.sprints = sprints;
        this.after = after;
        for (int a = 0; a < around; a++) {
            sines[a] = StrictMath.sin(Angles.rad(start + a * grid.size));
            cosines[a] = StrictMath.cos(Angles.rad(start + a * grid.size));
        }
        Arrays.fill(ready, false);
    }

    private void turn(int t) {
        if (!ready[kind[t]]) {
            ready[kind[t]] = true;
            turnThrust(kind[t]);
        }
        if (away[t] == null) {
            away[t] = new double[around];
        }
        for (int a = 0; a < around; a++) {
            away[t][a] = Double.isNaN(middle[t]) ? 0.0 : Math.max(0.0, Math.abs(RouteStyle.wrap(start + a * grid.size - middle[t])) - RouteStyle.AWAY) * RouteStyle.AWAY_WORTH;
        }
    }

    private void turnThrust(int t) {
        if (thrustX[t] == null) {
            thrustX[t] = new double[2 * SETS][around];
            thrustZ[t] = new double[2 * SETS][around];
        }
        for (int k = 0; k < 2 * SETS; k++) {
            double x = push[t][k][0];
            double z = push[t][k][1];
            for (int a = 0; a < around; a++) {
                thrustX[t][k][a] = cosines[a] * x - sines[a] * z;
                thrustZ[t][k][a] = cosines[a] * z + sines[a] * x;
            }
        }
    }

    private static void rate(double[] out, double[] x, double[] z, double[] away, double px, double pz, double wx, double wz, double ax, double az) {
        for (int a = 0; a < out.length; a++) {
            double dx = x[a] - ax;
            double dz = z[a] - az;
            out[a] = px * x[a] + pz * z[a] + wx * dx * dx + wz * dz * dz + away[a];
        }
    }

    private void list(int t, double[][] pull, double[][] aim, double[][] weight, double stiff) {
        double wx = aim == null ? 0.0 : stiff * weight[0][t];
        double wz = aim == null ? 0.0 : stiff * weight[1][t];
        double ax = aim == null ? 0.0 : aim[0][t];
        double az = aim == null ? 0.0 : aim[1][t];
        for (int k = 0; k < 2 * SETS; k++) {
            rate(rowPrice[k], thrustX[kind[t]][k], thrustZ[kind[t]][k], away[t], pull[0][t], pull[1][t], wx, wz, ax, az);
        }
        double least = Double.MAX_VALUE;
        for (int k = 0; k < SETS; k++) {
            double[] slow = rowPrice[2 * k];
            double[] fast = rowPrice[2 * k + 1];
            double low = Double.MAX_VALUE;
            for (int a = 0, at = k; a < slow.length; a++, at += SETS) {
                double both = slow[a] < fast[a] ? slow[a] : fast[a];
                price[at] = both;
                low = both < low ? both : low;
            }
            least = low < least ? low : least;
        }
        double open = OPEN * wide[t];
        int near = near(least + open);
        Arrays.fill(bins, 0);
        for (int c = 0; c < near; c++) {
            bins[(int) (BINS * Math.sqrt((price[cells[c]] - least) / open))]++;
        }
        int kept = bins[0];
        int bin = 1;
        while (bin < BINS && kept + bins[bin] <= Math.min(ALL_ROWS, (rough ? ROUGH_ROWS : MOST_ROWS) * wide[t])) {
            kept += bins[bin++];
        }
        near = near(least + open * bin * bin / (BINS * BINS));
        if (angle[t] == null || angle[t].length < near) {
            angle[t] = new int[near + 32];
            set[t] = new int[near + 32];
            slow[t] = new long[near + 32];
            fast[t] = new long[near + 32];
            first[t] = new int[around + 1];
        }
        int rows = Math.min(near, ALL_ROWS);
        int next = 0;
        for (int r = 0; r < rows; r++) {
            int a = cells[r] / SETS;
            int k = cells[r] - a * SETS;
            while (next <= a) {
                first[t][next++] = r;
            }
            angle[t][r] = a;
            set[t][r] = k;
            slow[t][r] = units(rowPrice[2 * k][a] - least);
            fast[t][r] = units(rowPrice[2 * k + 1][a] - least);
        }
        while (next <= around) {
            first[t][next++] = rows;
        }
        count[t] = rows;
    }

    private int near(double bar) {
        int kept = 0;
        for (int c = 0; c < price.length; c++) {
            cells[kept] = c;
            kept += price[c] < bar ? 1 : 0;
        }
        return kept;
    }

    private boolean reaches(int t) {
        Arrays.fill(open, 0L);
        if (t == from) {
            Arrays.fill(reached, 0L);
            reached[0] = 1L;
        }
        for (int r = 0; r < count[t]; r++) {
            open[angle[t][r] >> 6] |= 1L << angle[t][r];
        }
        long low = 0L;
        long middle = 0L;
        long high = 0L;
        for (int a = 0; a < around; a++) {
            if ((reached[a >> 6] >>> a & 1L) != 0L) {
                long[] near = grid.near[a];
                low |= near[0];
                middle |= near[1];
                high |= near[2];
            }
        }
        reached[0] = low & open[0];
        reached[1] = middle & open[1];
        reached[2] = high & open[2];
        return (reached[0] | reached[1] | reached[2]) != 0L;
    }

    boolean plan(double[][] pull, double[][] aim, double[][] weight, double stiff) {
        for (int t = from; t < to; t++) {
            turn(t);
        }
        Arrays.fill(wide, 1);
        for (int t = from; t < to; t++) {
            list(t, pull, aim, weight, stiff);
        }
        done = from;
        while (true) {
            int stuck = search();
            if (stuck < 0) {
                return trail();
            }
            if (wide[stuck] == WIDEST) {
                return false;
            }
            int more = 4 * wide[stuck];
            for (int t = Math.min(to, stuck + 2) - 1; t >= Math.max(from, stuck - BEFORE); t--) {
                if (wide[t] < more) {
                    wide[t] = more;
                    list(t, pull, aim, weight, stiff);
                    done = Math.min(done, t);
                }
            }
        }
    }

    private int search() {
        for (int t = from; t < to; t++) {
            if (!reaches(t)) {
                return t;
            }
        }
        for (int t = done; t < to; t++, done++) {
            int size = count[t] * states;
            desk.later = desk.later.length < size ? new long[size + 64 * states] : desk.later;
            Arrays.fill(desk.later, 0, size, NEVER);
            if (t == from) {
                begin(t);
            } else {
                grow(t);
            }
            if (t == to - 1 && !Double.isNaN(after)) {
                seam();
            }
            if (!keep(t)) {
                return t;
            }
        }
        return -1;
    }

    private void begin(int t) {
        long[] later = desk.later;
        for (int s = 0; s < states; s++) {
            long low = s >= grid.flick && s < grid.back && !flicks[t] ? NEVER : grid.into[s][0];
            int a = grid.step[s] < 0 ? grid.step[s] + around : grid.step[s];
            for (int r = first[t][a]; r < first[t][a + 1] && low < NEVER; r++) {
                later[r * states + s] = low + (sprints ? fast : slow)[t][r];
            }
        }
    }

    private void grow(int t) {
        for (int k = 0; k < SETS; k++) {
            worths[k] = worths[k] == null || worths[k].length < count[t] ? new long[count[t] + 32] : worths[k];
            long[] prices = (model.sprintsAfter(t - 1, k, true) ? fast : slow)[t];
            for (int r = 0; r < count[t]; r++) {
                worths[k][r] = swaps[k][set[t][r]] + prices[r];
            }
        }
        int[] targets = flicks[t] ? grid.all : grid.plain;
        int[] from = angle[t - 1];
        int[] begins = this.begins[t - 1];
        int[] mode = this.mode[t - 1];
        long[] worth = this.worth[t - 1];
        for (int p = 0, until; p < count[t - 1]; p = until) {
            until = p + 1;
            while (until < count[t - 1] && from[until] == from[p]) {
                until++;
            }
            if (begins[p] == begins[until]) {
                continue;
            }
            int most = targets(from[p], targets, first[t]);
            int spots = spots(most, first[t]);
            for (int q = p; q < until; q++) {
                if (begins[q] < begins[q + 1]) {
                    rest(from[q], first[t], worths[set[t - 1][q]], worth, mode, begins[q], begins[q + 1]);
                    for (int i = 0; i < most; i++) {
                        lows[i] = cheapest(grid.into[goes[i]], worth, mode, begins[q], begins[q + 1]);
                    }
                    push(worths[set[t - 1][q]], spots);
                }
            }
        }
    }

    private int targets(int at, int[] targets, int[] first) {
        int kept = 0;
        for (int s : targets) {
            int a = at + grid.step[s];
            a += around & a >> 31;
            a -= around & around - 1 - a >> 31;
            goes[kept] = s;
            ends[kept] = a;
            kept += first[a] - first[a + 1] >>> 31;
        }
        return kept;
    }

    private int spots(int most, int[] first) {
        int kept = 0;
        for (int i = 0; i < most; i++) {
            for (int r = first[ends[i]]; r < first[ends[i] + 1]; r++) {
                spotRow[kept] = r;
                spotLow[kept] = i;
                spot[kept++] = r * states + goes[i];
            }
        }
        return kept;
    }

    private void push(long[] more, int spots) {
        long[] later = desk.later;
        for (int j = 0; j < spots; j++) {
            long now = lows[spotLow[j]] + more[spotRow[j]];
            int at = spot[j];
            later[at] = now < later[at] ? now : later[at];
        }
    }

    private void rest(int a, int[] first, long[] more, long[] worth, int[] mode, int begin, int end) {
        long[] later = desk.later;
        for (int e = begin; e < end && mode[e] < TURN; e++) {
            for (int r = first[a]; r < first[a + 1] && mode[e] > 0; r++) {
                int at = r * states + grid.older[mode[e]];
                later[at] = Math.min(later[at], worth[e] + more[r]);
            }
        }
    }

    private static long cheapest(long[] into, long[] worth, int[] mode, int begin, int end) {
        long low = NEVER;
        for (int e = begin; e < end; e++) {
            long now = worth[e] + into[mode[e]];
            low = now < low ? now : low;
        }
        return low;
    }

    private void seam() {
        long[] later = desk.later;
        for (int r = 0; r < count[to - 1]; r++) {
            double turn = RouteStyle.wrap(after - start - angle[to - 1][r] * grid.size);
            for (int s = 0; s < states; s++) {
                if (later[r * states + s] < NEVER) {
                    double change = Math.abs(turn - (s >= grid.flick ? 0.0 : grid.step[s] * grid.size));
                    later[r * states + s] += units(RouteStyle.JERK * change * change + RouteStyle.CHANGE * change + RouteStyle.SQUARE * turn * turn + RouteStyle.TRAVEL * Math.abs(turn));
                }
            }
        }
    }

    private boolean keep(int t) {
        long[] later = desk.later;
        int size = count[t] * states;
        long least = NEVER;
        for (int at = 0; at < size; at++) {
            least = later[at] < least ? later[at] : least;
        }
        if (least >= NEVER) {
            return false;
        }
        if (desk.cell.length <= size) {
            desk.cell = new int[size + 64 * states];
            desk.cellMode = new int[desk.cell.length];
        }
        int[] cell = desk.cell;
        int[] cellMode = desk.cellMode;
        if (begins[t] == null || begins[t].length <= count[t]) {
            begins[t] = new int[count[t] + 33];
        }
        long bar = (least | SPOT) + units((rough ? ALIVE_ROUGH : ALIVE) * wide[t]);
        int kept = 0;
        for (int r = 0, at = 0; r < count[t]; r++) {
            begins[t][r] = kept;
            for (int s = 0; s < states; s++, at++) {
                cell[kept] = at;
                cellMode[kept] = s;
                kept += later[at] - bar - 1L >>> 63;
            }
        }
        begins[t][count[t]] = kept;
        if (worth[t] == null || worth[t].length < kept) {
            worth[t] = new long[kept + kept / 4 + 64];
            mode[t] = new int[worth[t].length];
            state[t] = new int[worth[t].length];
            parent[t] = new int[worth[t].length];
        }
        System.arraycopy(cellMode, 0, mode[t], 0, kept);
        System.arraycopy(cell, 0, state[t], 0, kept);
        for (int e = 0; e < kept; e++) {
            long now = later[cell[e]];
            worth[t][e] = now & ~SPOT | e;
            parent[t][e] = (int) (now & SPOT);
        }
        return true;
    }

    private boolean trail() {
        int at = 0;
        long[] ends = worth[to - 1];
        for (int e = 1; e < begins[to - 1][count[to - 1]]; e++) {
            at = ends[e] >> SPOTS < ends[at] >> SPOTS ? e : at;
        }
        double[] turn = new double[n];
        for (int t = to - 1; t >= from; t--) {
            keys[t] = set[t][state[t][at] / states];
            turn[t] = grid.step[state[t][at] % states] * grid.size;
            at = parent[t][at];
        }
        double facing = start;
        boolean fast = sprints;
        for (int t = from; t < to; t++) {
            facing += turn[t];
            yaw[t] = facing;
            int a = (int) Math.round((facing - start) / grid.size) % around;
            a = a < 0 ? a + around : a;
            double[] p = push[t][2 * keys[t] + (fast ? 1 : 0)];
            thrust[0][t] = cosines[a] * p[0] - sines[a] * p[1];
            thrust[1][t] = cosines[a] * p[1] + sines[a] * p[0];
            fast = model.sprintsAfter(t, keys[t], fast);
        }
        return true;
    }
}
