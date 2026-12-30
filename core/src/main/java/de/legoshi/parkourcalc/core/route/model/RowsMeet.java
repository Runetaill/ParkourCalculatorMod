package de.legoshi.parkourcalc.core.route.model;

import java.util.Arrays;

final class RowsMeet {

    static final int TICKS = 4;
    static final int PARTS = 5;

    private static final int NONE = 0;
    private static final int AXES = 4;
    private static final int SIDE = 256;
    private static final double CELLS = 5.0e5;
    private static final double SHIFT = 64.0;
    private static final double SLACK = 1.0e-9;
    private static final double CALM = -0.01;
    private static final ThreadLocal<RowsMeet> OWN = ThreadLocal.withInitial(RowsMeet::new);

    private final long[] taken = new long[SIDE * SIDE / 64];
    private final short[] head = new short[SIDE * SIDE];

    private int moves;
    private int[] tick = new int[0];
    private double[][] move = new double[AXES][0];
    private double[][] held = new double[0][];
    private double[] room = new double[0];

    private int pairs;
    private final double[][] sum = new double[AXES][];
    private short[] next;
    private short[] first;
    private short[] second;

    private final double[] miss = new double[AXES];
    private final int[] parts = new int[PARTS];
    private double best;
    private int one;
    private int two;
    private int three;

    static RowsMeet own() {
        return OWN.get();
    }

    void begin(int most, int limits) {
        if (tick.length <= most) {
            int all = (most + 1) * (most + 2) / 2;
            tick = new int[most + 1];
            move = new double[AXES][most + 1];
            for (int j = 0; j < AXES; j++) sum[j] = new double[all];
            next = new short[all];
            first = new short[all];
            second = new short[all];
            held = new double[0][];
        }
        if (held.length < limits) held = new double[limits][tick.length];
        if (room.length < limits) room = new double[limits];
        for (int j = 0; j < AXES; j++) move[j][NONE] = 0.0;
        for (int j = 0; j < limits; j++) held[j][NONE] = 0.0;
        tick[NONE] = -1;
        moves = 1;
    }

    int add(int at, double[] by) {
        tick[moves] = at;
        for (int j = 0; j < AXES; j++) move[j][moves] = by[j];
        return moves++;
    }

    int tick(int move) {
        return tick[move];
    }

    void hold(int limit, int move, double toward) {
        held[limit][move] = toward;
    }

    void room(int limit, double free) {
        room[limit] = free;
    }

    int[] search(double[] away, int limits, double under, boolean wider) {
        order(away);
        best = under;
        if (off(0.0, 0.0, 0.0, 0.0) < best) return null;
        Arrays.fill(parts, NONE);
        parts[0] = -1;
        pairs = 0;
        Arrays.fill(taken, 0L);
        three = NONE;
        for (one = 0; one < moves; one++) {
            for (two = one == NONE ? NONE : one + 1; two < moves; two++) {
                if (one != NONE && tick[one] == tick[two] || !calm(limits)) continue;
                double x = move[0][one] + move[0][two];
                double z = move[1][one] + move[1][two];
                double u = move[2][one] + move[2][two];
                double w = move[3][one] + move[3][two];
                look(x, z, u, w);
                keep(x, z, u, w);
            }
        }
        if (wider && parts[0] < 0) triples(limits);
        return parts[0] < 0 ? null : parts;
    }

    private void triples(int limits) {
        for (one = 1; one < moves; one++) {
            for (two = one + 1; two < moves; two++) {
                if (tick[one] == tick[two]) continue;
                double x = move[0][one] + move[0][two];
                double z = move[1][one] + move[1][two];
                double u = move[2][one] + move[2][two];
                double w = move[3][one] + move[3][two];
                for (three = two + 1; three < moves; three++) {
                    if (tick[two] == tick[three] || !calm(limits)) continue;
                    look(x + move[0][three], z + move[1][three], u + move[2][three], w + move[3][three]);
                    if (parts[0] >= 0) return;
                }
            }
        }
    }

    private void order(double[] away) {
        double[] wide = new double[AXES];
        for (int j = 0; j < AXES; j++) {
            double tight = j < 2 ? 1.0 : 0.5;
            miss[j] = tight * away[j];
            for (int i = 1; i < moves; i++) {
                move[j][i] *= tight;
                wide[j] += Math.abs(move[j][i]);
            }
        }
        for (int j = 0; j < 2; j++) {
            int most = j;
            for (int i = j + 1; i < AXES; i++) if (wide[i] > wide[most]) most = i;
            double[] column = move[j];
            move[j] = move[most];
            move[most] = column;
            double value = miss[j];
            miss[j] = miss[most];
            miss[most] = value;
            wide[most] = wide[j];
        }
    }

    private boolean calm(int limits) {
        for (int j = 0; j < limits; j++) {
            double toward = held[j][one] + held[j][two] + held[j][three];
            if (toward >= room[j] || toward <= CALM) return false;
        }
        return true;
    }

    private void look(double x, double z, double u, double w) {
        double wantX = miss[0] - x + SHIFT;
        double wantZ = miss[1] - z + SHIFT;
        double wide = best + SLACK;
        int fromX = (int) ((wantX - wide) * CELLS);
        int lastX = (int) ((wantX + wide) * CELLS);
        int lastZ = (int) ((wantZ + wide) * CELLS);
        for (int cz = (int) ((wantZ - wide) * CELLS); cz <= lastZ; cz++) {
            for (int cx = fromX; cx <= lastX; cx++) {
                int at = place(cx, cz);
                if ((taken[at >>> 6] >>> at & 1L) != 0L) match(at, x, z, u, w);
            }
        }
    }

    private void match(int at, double x, double z, double u, double w) {
        for (int e = head[at]; e >= 0; e = next[e]) {
            double off = off(x + sum[0][e], z + sum[1][e], u + sum[2][e], w + sum[3][e]);
            if (off >= best || !apart(first[e], second[e])) continue;
            best = off;
            parts[0] = one;
            parts[1] = two;
            parts[2] = three;
            parts[3] = first[e];
            parts[4] = second[e];
        }
    }

    private void keep(double x, double z, double u, double w) {
        int n = pairs++;
        sum[0][n] = x;
        sum[1][n] = z;
        sum[2][n] = u;
        sum[3][n] = w;
        first[n] = (short) one;
        second[n] = (short) two;
        int at = place((int) ((x + SHIFT) * CELLS), (int) ((z + SHIFT) * CELLS));
        long bit = 1L << at;
        next[n] = (taken[at >>> 6] & bit) != 0L ? head[at] : -1;
        taken[at >>> 6] |= bit;
        head[at] = (short) n;
    }

    private double off(double x, double z, double u, double w) {
        return Math.max(Math.max(Math.abs(miss[0] - x), Math.abs(miss[1] - z)), Math.max(Math.abs(miss[2] - u), Math.abs(miss[3] - w)));
    }

    private boolean apart(int a, int b) {
        return apart(a) && apart(b);
    }

    private boolean apart(int a) {
        int t = tick[a];
        return a == NONE || t != tick[one] && t != tick[two] && t != tick[three];
    }

    private static int place(int x, int z) {
        return (z & SIDE - 1) * SIDE + (x & SIDE - 1);
    }
}
