package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.List;

final class StepAims {

    private static final double SPACING = 0.25;
    private static final int MOST_CELLS = 9;
    private static final double[] TURNS = {0.0, Math.PI / 8.0, -Math.PI / 8.0};
    static final int MOST = 4;
    private static final long LOOK_NANOS = 25_000_000L;
    private static final long ALL_NANOS = 1_500_000_000L;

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
        for (int x = 0; x < wide; x++) {
            for (int z = 0; z < deep; z++) {
                works[x][z] = works(x, z);
            }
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

    private int works(int x, int z) {
        int out = 0;
        for (double turn : TURNS) {
            out += !board.task.over() && StepClock.nanos() < until && lands(at(0, wide, x + 0.5), at(2, deep, z + 0.5), turn) ? 1 : 0;
        }
        return out;
    }

    private boolean lands(double x, double z, double turn) {
        FastPlayer p = landed.player.copy();
        Movement189.on(board.worlds(landed).at(landed.tick)).setPosition(p, x, p.posY, z);
        double vx = p.motionX;
        double vz = p.motionZ;
        p.motionX = vx * Math.cos(turn) - vz * Math.sin(turn);
        p.motionZ = vz * Math.cos(turn) + vx * Math.sin(turn);
        boolean[] lands = {false};
        long most = StepClock.nanos() + LOOK_NANOS;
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
