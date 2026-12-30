package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.Arrays;
import java.util.SplittableRandom;

final class WildTurns {

    private static final double DEGREE = Math.PI / 180.0;
    private static final double MOST_TURN = 40.0;
    private static final double LEAST_TURN = 1.0e-4;
    private static final double STIFF = 1.0e-9;

    private final WildBlips blips;
    private final WildBend effects;
    private final double[][] by = new double[WildTops.AXES][WildWay.MOST];
    private final double[] ends = new double[WildTops.AXES];
    private final double[] off = new double[WildTops.AXES];
    private final double[] low = new double[WildTops.AXES];
    private final double[] high = new double[WildTops.AXES];
    private final double[] lacks = new double[WildTops.AXES];
    private final boolean[] held = new boolean[WildTops.AXES];
    private final double[] turn = new double[WildWay.MOST];
    private boolean known;

    WildTurns(WildBlips blips, WildBend effects) {
        this.blips = blips;
        this.effects = effects;
    }

    void forgets() {
        known = false;
    }

    int turns(WildBlip aim, FastPlayer[] at, WildWay way, WildWay next, SplittableRandom random) {
        if (!known) {
            follows(aim, at, way);
            known = true;
        }
        int from = random.nextInt(2) == 0 ? 0 : random.nextInt(way.size);
        double size = random.nextInt(2) == 0 ? 1.0 : 1.5 * random.nextDouble();
        Arrays.fill(held, false);
        Arrays.fill(turn, 0, way.size, 0.0);
        for (int round = 0; round < WildTops.AXES; round++) {
            boolean more = false;
            for (int a = 0; a < WildTops.AXES; a++) {
                double to = ends[a];
                for (int i = from; i < way.size; i++) {
                    to += by[a][i] * turn[i];
                }
                if (!held[a] && (to < low[a] || to > high[a])) {
                    held[a] = more = true;
                    lacks[a] = (to < low[a] ? low[a] : high[a]) - ends[a];
                }
            }
            if (!more) {
                break;
            }
            solves(from, way.size);
        }
        int since = -1;
        for (int i = from; i < way.size; i++) {
            double bend = Math.max(-MOST_TURN, Math.min(MOST_TURN, turn[i] * size));
            if (Math.abs(bend) > LEAST_TURN) {
                next.yaws[i] += (float) bend;
                since = since < 0 ? i : since;
            }
        }
        return since;
    }

    private void solves(int from, int size) {
        double[][] sums = new double[WildTops.AXES][WildTops.AXES];
        double[] pulls = new double[WildTops.AXES];
        for (int a = 0; a < WildTops.AXES; a++) {
            for (int b = 0; b <= a && held[a]; b++) {
                for (int i = from; i < size && held[b]; i++) {
                    sums[a][b] += by[a][i] * by[b][i];
                }
            }
            sums[a][a] += held[a] ? STIFF : 1.0;
            pulls[a] = held[a] ? lacks[a] : 0.0;
        }
        WildRuns.solves(sums, pulls);
        for (int i = from; i < size; i++) {
            turn[i] = 0.0;
            for (int a = 0; a < WildTops.AXES; a++) {
                turn[i] += by[a][i] * pulls[a];
            }
        }
    }

    private void follows(WildBlip aim, FastPlayer[] at, WildWay way) {
        int last = way.size - 1;
        FastPlayer from = at[last];
        FastPlayer free = blips.free(from, way.yaws[last], way.keys[last]);
        aim.misses(ends, off, from.posX, from.posZ, at[way.size], free);
        effects.follows(at, last);
        for (int a = 0; a < WildTops.AXES; a++) {
            low[a] = aim.low(a);
            high[a] = aim.high(a);
        }
        for (int i = 0; i < last; i++) {
            by[0][i] = effects.placeX[i];
            by[1][i] = effects.placeZ[i];
            by[2][i] = effects.placeX[i] + effects.speedX[i];
            by[3][i] = effects.placeZ[i] + effects.speedZ[i];
        }
        by[0][last] = by[1][last] = 0.0;
        by[2][last] = -(free.posZ - from.posZ - from.motionZ) * DEGREE;
        by[3][last] = (free.posX - from.posX - from.motionX) * DEGREE;
    }
}
