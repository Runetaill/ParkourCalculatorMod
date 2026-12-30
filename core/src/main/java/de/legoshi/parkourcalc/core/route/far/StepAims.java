package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.List;

final class StepAims {

    private static final double SPACING = 0.25;
    private static final int MOST_CELLS = 9;
    private static final double[] TURNS = {0.0, Math.PI / 8.0, -Math.PI / 8.0};
    private static final double FASTER = 0.06;
    static final int MOST = 4;
    private static final long LOOK_NANOS = 25_000_000L;
    private static final long ALL_NANOS = 1_500_000_000L;
    private static final long LONG_LOOK_NANOS = 200_000_000L;
    private static final long LONG_NANOS = 3_000_000_000L;

    private final StepBoard board;
    private final StepMap.Step next;
    private final HopGoal goal;
    private final StepArrival landed;
    private final double[] pad;
    private final int wide;
    private final int deep;
    private final long until = StepClock.nanos() + ALL_NANOS;

    private StepAims(StepBoard board, StepMap.Step next, HopGoal goal, StepArrival landed) {
        this.board = board;
        this.next = next;
        this.goal = goal;
        this.landed = landed;
        this.pad = next.from.region;
        this.wide = cells(pad[1] - pad[0]);
        this.deep = cells(pad[3] - pad[2]);
    }

    static double[] box(StepBoard board, StepMap.Step next, HopGoal goal, List<StepArrival> landings) {
        double strongest = landings.stream().mapToDouble(landing -> landing.player.motionY).max().orElse(0.0);
        StepArrival latest = landings.stream().filter(landing -> landing.player.motionY > strongest - StepMap.STRONGER).reduce((a, b) -> b).orElse(null);
        return latest == null ? null : new StepAims(board, next, goal, latest).box(landings);
    }

    private static int cells(double span) {
        return Math.max(1, Math.min(MOST_CELLS, (int) Math.round(span / SPACING)));
    }

    private double[] box(List<StepArrival> landings) {
        int[][] works = new int[wide][deep];
        for (double turn : TURNS) {
            works(works, turn, LOOK_NANOS, until);
        }
        if (next.to.stands() && Arrays.stream(works).flatMapToInt(Arrays::stream).sum() == 0) {
            works(works, 0.0, LONG_LOOK_NANOS, StepClock.nanos() + LONG_NANOS);
        }
        for (StepArrival landing : landings) {
            if (board.tried(landing, next)) {
                works[cell(0, wide, landing.player.posX)][cell(2, deep, landing.player.posZ)] = 0;
            }
        }
        int[] most = null;
        for (int least = TURNS.length; most == null && least > 0; least--) {
            most = largest(works, least);
        }
        return most == null ? null : new double[]{at(0, wide, most[0]), at(0, wide, most[1] + 1), at(2, deep, most[2]), at(2, deep, most[3] + 1)};
    }

    private int cell(int side, int cells, double at) {
        return Math.max(0, Math.min(cells - 1, (int) Math.floor((at - pad[side]) * cells / (pad[side + 1] - pad[side]))));
    }

    private double at(int side, int cells, double cell) {
        return pad[side] + (pad[side + 1] - pad[side]) * cell / cells;
    }

    private void works(int[][] works, double turn, long look, long ends) {
        for (int cell = 0; cell < wide * deep && !board.task.over() && StepClock.nanos() < ends; cell++) {
            works[cell / deep][cell % deep] += lands(at(0, wide, cell / deep + 0.5), at(2, deep, cell % deep + 0.5), turn, look) ? 1 : 0;
        }
    }

    private boolean lands(double x, double z, double turn, long look) {
        FastPlayer p = landed.player.copy();
        Movement189 model = Movement189.on(board.worlds(landed).at(landed.tick));
        model.setPosition(p, x, p.posY, z);
        if (!model.free(p)) {
            return false;
        }
        double vx = p.motionX + FASTER * (x - landed.player.posX);
        double vz = p.motionZ + FASTER * (z - landed.player.posZ);
        p.motionX = vx * Math.cos(turn) - vz * Math.sin(turn);
        p.motionZ = vz * Math.cos(turn) + vx * Math.sin(turn);
        boolean[] lands = {false};
        long most = StepClock.nanos() + look;
        HopSearch search = new HopSearch(board.scenes, true, board.worlds(landed).from(landed.tick), p, goal, () -> lands[0] || StepClock.nanos() > most || board.task.over(), (keys, yaws, end) -> lands[0] = true);
        search.shorterThan(StepGoals.flies(next, p.motionY) + StepGoals.LANDING + 1);
        search.run(() -> lands[0] || StepClock.nanos() > most || board.task.over());
        return lands[0];
    }

    private static int[] largest(int[][] works, int least) {
        int[] out = null;
        int most = 0;
        for (int west = 0; west < works.length; west++) {
            for (int north = 0; north < works[0].length; north++) {
                int south = works[0].length;
                for (int east = west; east < works.length; east++) {
                    int free = north;
                    while (free < south && works[east][free] >= least) {
                        free++;
                    }
                    south = free;
                    if ((east - west + 1) * (south - north) > most) {
                        most = (east - west + 1) * (south - north);
                        out = new int[]{west, east, north, south - 1};
                    }
                }
            }
        }
        return out;
    }
}
