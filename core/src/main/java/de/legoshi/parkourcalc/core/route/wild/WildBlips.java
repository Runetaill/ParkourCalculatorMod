package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;

final class WildBlips {

    private static final double LEAST = 0.02;
    private static final double SAME = 1.0e-6;
    private static final double AROUND = 1.5;
    private static final double QUICK = 0.4;
    private static final double QUICKER = 1.5;
    private static final int TRIED = 6;
    private static final int ON = 1;
    private static final int PAST = 2;

    private static final class Box {
        private final double[] rect;
        private final double high;

        private Box(double[] rect, double high) {
            this.rect = rect;
            this.high = high;
        }

        private boolean covers(double x, double z) {
            return x > rect[0] && x < rect[1] && z > rect[2] && z < rect[3];
        }
    }

    private static final class Guess {
        private final WildBlip blip;
        private final double off;

        private Guess(WildBlip blip, double off) {
            this.blip = blip;
            this.off = off;
        }
    }

    private final WildTops tops;
    private final Movement189 movement;
    private final Movement189 open;
    private final FastPlayer free = new FastPlayer();
    private final FastPlayer tried = new FastPlayer();
    private final double[] at = new double[WildTops.AXES];
    private final double[] off = new double[WildTops.AXES];

    WildBlips(WildTops tops, Movement189 movement) {
        this.tops = tops;
        this.movement = movement;
        this.open = Movement189.on(new FastWorld(0, 0, 0, 0, 0, 0).play(movement.rules()));
    }

    FastPlayer free(FastPlayer before, float yaw, int keys) {
        free.copyFrom(before);
        free.yaw = yaw;
        open.tick(free, keys);
        return free;
    }

    WildBlip nearest(WildTops.Top floor, FastPlayer before, float yaw, int keys) {
        double stand = before.posY;
        if (before.onGround || stand - floor.height < LEAST) {
            return null;
        }
        double roof = stand + MovementRules.STEP_HEIGHT + MovementRules.HEIGHT;
        List<Box> boxes = boxes(before, floor.height, roof);
        double most = tops.liftsBelow(floor, stand);
        FastPlayer to = free(before, yaw, keys);
        double[] xs = edges(boxes, floor.rect, 0, before.posX);
        double[] zs = edges(boxes, floor.rect, 2, before.posZ);
        int[][] kinds = new int[xs.length - 1][zs.length - 1];
        for (int i = 0; i < kinds.length; i++) {
            for (int k = 0; k < kinds[i].length; k++) {
                double x = (xs[i] + xs[i + 1]) / 2.0;
                double z = (zs[k] + zs[k + 1]) / 2.0;
                double top = top(boxes, x, z);
                boolean over = x > floor.rect[0] && x < floor.rect[1] && z > floor.rect[2] && z < floor.rect[3];
                kinds[i][k] = top == Double.NEGATIVE_INFINITY ? over ? ON : 0 : top < stand - LEAST && tops.lifts(top, most) ? PAST : 0;
            }
        }
        List<double[]> on = areas(kinds, ON, xs, zs);
        List<double[]> past = areas(kinds, PAST, xs, zs);
        List<Guess> guesses = new ArrayList<Guess>();
        for (double[] from : on) {
            for (double[] end : past) {
                WildBlip blip = new WildBlip(floor, stand, from, end);
                double misses = blip.misses(at, off, before.posX, before.posZ, before, to);
                if (misses < WildTops.NEAR) {
                    guesses.add(new Guess(blip, misses));
                }
            }
        }
        guesses.sort(Comparator.comparingDouble((Guess guess) -> guess.off));
        for (Guess guess : guesses.subList(0, Math.min(TRIED, guesses.size()))) {
            if (lifts(guess.blip, before, to, yaw, keys)) {
                return guess.blip;
            }
        }
        return null;
    }

    boolean mayLift(WildTops.Top floor, double x, double stand, double z) {
        if (stand - floor.height < LEAST || !tops.lifts(floor, stand)) {
            return false;
        }
        double most = tops.liftsBelow(floor, stand);
        double wide = AROUND + MovementRules.HALF_WIDTH;
        int x1 = floor(x + wide);
        int z1 = floor(z + wide);
        int y1 = floor(stand);
        for (int y = floor(floor.height) - 1; y <= y1; y++) {
            for (int bx = floor(x - wide); bx <= x1; bx++) {
                for (int bz = floor(z - wide); bz <= z1; bz++) {
                    BlockKind kind = movement.world().at(bx, y, bz);
                    for (int box = 0; box < kind.boxCount; box++) {
                        double high = y + kind.boxes[box * 6 + 4];
                        if (high > floor.height + SAME && high < stand - LEAST && tops.lifts(high, most)) {
                            return true;
                        }
                    }
                }
            }
        }
        return false;
    }

    private static int floor(double at) {
        int down = (int) at;
        return at < down ? down - 1 : down;
    }

    private boolean lifts(WildBlip blip, FastPlayer before, FastPlayer to, float yaw, int keys) {
        tried.copyFrom(before);
        movement.setPosition(tried, before.posX + blip.shift(before.posX, to.posX, 0), before.posY, before.posZ + blip.shift(before.posZ, to.posZ, 2));
        tried.motionX += blip.faster(before.posX, to.posX, 0);
        tried.motionZ += blip.faster(before.posZ, to.posZ, 2);
        if (Far.of(tried.motionX, tried.motionZ) > Math.max(QUICK, QUICKER * Far.of(before.motionX, before.motionZ))) {
            return false;
        }
        tried.yaw = yaw;
        movement.tick(tried, keys);
        return blip.holds(tried);
    }

    private static List<double[]> areas(int[][] kinds, int kind, double[] xs, double[] zs) {
        List<double[]> out = new ArrayList<double[]>();
        for (int i = 0; i < kinds.length; i++) {
            for (int k = 0; k < kinds[i].length; k++) {
                if (kinds[i][k] == kind) {
                    int[] area = {i, i, k, k};
                    for (int side = 0; side < 4; side++) {
                        while (widens(kinds, kind, area, side)) {
                            area[side] += side % 2 == 0 ? -1 : 1;
                        }
                    }
                    out.add(new double[]{xs[area[0]], xs[area[1] + 1], zs[area[2]], zs[area[3] + 1]});
                }
            }
        }
        return out;
    }

    private static boolean widens(int[][] kinds, int kind, int[] area, int side) {
        int next = area[side] + (side % 2 == 0 ? -1 : 1);
        if (next < 0 || next >= (side < 2 ? kinds.length : kinds[0].length)) {
            return false;
        }
        for (int i = area[side < 2 ? 2 : 0]; i <= area[side < 2 ? 3 : 1]; i++) {
            if ((side < 2 ? kinds[next][i] : kinds[i][next]) != kind) {
                return false;
            }
        }
        return true;
    }

    private static double top(List<Box> boxes, double x, double z) {
        double top = Double.NEGATIVE_INFINITY;
        for (Box box : boxes) {
            top = box.covers(x, z) ? Math.max(top, box.high) : top;
        }
        return top;
    }

    private static double[] edges(List<Box> boxes, double[] rect, int side, double at) {
        TreeSet<Double> out = new TreeSet<Double>();
        out.add(rect[side]);
        out.add(rect[side + 1]);
        for (Box box : boxes) {
            out.add(box.rect[side]);
            out.add(box.rect[side + 1]);
        }
        out.removeIf(edge -> Math.abs(edge - at) > AROUND);
        out.add(at - AROUND);
        out.add(at + AROUND);
        return out.stream().mapToDouble(Double::doubleValue).toArray();
    }

    private List<Box> boxes(FastPlayer at, double floor, double roof) {
        List<Box> out = new ArrayList<Box>();
        FastWorld world = movement.world();
        double wide = AROUND + MovementRules.HALF_WIDTH;
        for (int x = floor(at.posX - wide); x <= floor(at.posX + wide); x++) {
            for (int z = floor(at.posZ - wide); z <= floor(at.posZ + wide); z++) {
                for (int y = floor(floor) - 1; y <= floor(roof); y++) {
                    BlockKind kind = world.at(x, y, z);
                    for (int box = 0; box < kind.boxCount; box++) {
                        double high = y + kind.boxes[box * 6 + 4];
                        if (high > floor + SAME && y + kind.boxes[box * 6 + 1] < roof - SAME) {
                            out.add(new Box(kind.grown(box, x, z), high));
                        }
                    }
                }
            }
        }
        return out;
    }
}
