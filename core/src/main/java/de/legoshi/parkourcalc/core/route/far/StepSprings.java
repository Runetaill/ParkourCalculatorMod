package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

final class StepSprings {

    private static final double[][] ANYWHERE = {};
    private static final double[][] NOWHERE = {};
    private static final double CELL = 0.06;
    private static final int MOST_CELLS = 24;
    private static final int LOOKS = 5;
    private static final double FAST = 0.24;
    private static final double SLOW = 0.12;
    private static final double SAME_BOUNCE = 0.02;
    private static final long NANOS = 400_000_000L;

    private final StepBoard board;
    private final Map<List<Object>, double[][]> known = new ConcurrentHashMap<List<Object>, double[][]>();

    StepSprings(StepBoard board) {
        this.board = board;
    }

    double[][] pads(StepWorlds worlds, int tick, StepMap.Step into, StepMap.Step next, double[][] lands, double bounce) {
        List<Object> key = Arrays.<Object>asList(into.from.id, into.to.id, next.to.id, Math.round(bounce / SAME_BOUNCE), System.identityHashCode(worlds.at(tick)));
        double[][] pads = known.computeIfAbsent(key, asked -> new Look(worlds, tick, into, next, lands, bounce).pads());
        if (pads == NOWHERE) {
            board.weigh.misses(next, bounce);
        }
        return pads;
    }

    static boolean nowhere(double[][] pads) {
        return pads == NOWHERE;
    }

    static double off(double[][] pads, double x, double z) {
        double least = pads.length == 0 ? 0.0 : Double.MAX_VALUE;
        for (double[] pad : pads) {
            least = Math.min(least, Math.hypot(Math.max(0.0, Math.max(pad[0] - x, x - pad[1])), Math.max(0.0, Math.max(pad[2] - z, z - pad[3]))));
        }
        return least;
    }

    static boolean goesOn(StepWorlds worlds, int tick, FastPlayer p, StepMap.Step next, double[][] lands, BooleanSupplier stop) {
        StepReach reach = new StepReach(worlds, tick, next.to, lands);
        StepReach.Landing there = there(next, lands);
        boolean[] found = {reach.glides(p, there)};
        if (!found[0]) {
            reach.lands(p, StepReach.COARSE, 1, () -> found[0] || stop.getAsBoolean(), (at, ticks) -> {
                found[0] |= there.lacks(at, ticks) < StepReach.REFUSED;
                return StepReach.REFUSED;
            });
        }
        return found[0];
    }

    private static StepReach.Landing there(StepMap.Step next, double[][] lands) {
        return (at, ticks) -> (next.to.hangs() || at.posY == next.to.height) && off(lands, at.posX, at.posZ) == 0.0 ? 0.0 : StepReach.REFUSED;
    }

    static double[] way(StepMap.Step step) {
        return unit(step.to.x - step.from.x, step.to.z - step.from.z);
    }

    private static double[] unit(double x, double z) {
        double length = Math.max(1.0e-9, Math.hypot(x, z));
        return new double[]{x / length, z / length};
    }

    private final class Look {
        private final StepWorlds worlds;
        private final int tick;
        private final StepMap.Step next;
        private final double[][] lands;
        private final double bounce;
        private final double[] region;
        private final double[][] speeds;
        private final Movement189 movement;
        private final StepClock until = StepClock.after(NANOS);
        private final FastPlayer p = new FastPlayer();
        private final FastPlayer flown = new FastPlayer();
        private final List<StepReach.Path> ways = new ArrayList<StepReach.Path>();

        private Look(StepWorlds worlds, int tick, StepMap.Step into, StepMap.Step next, double[][] lands, double bounce) {
            this.worlds = worlds;
            this.tick = tick;
            this.next = next;
            this.lands = lands;
            this.bounce = bounce;
            this.region = into.to.region;
            this.movement = Movement189.on(worlds.at(tick));
            double[] in = way(into);
            double[] on = way(next);
            double[] between = unit(in[0] + on[0], in[1] + on[1]);
            this.speeds = new double[][]{{in[0] * FAST, in[1] * FAST}, {between[0] * FAST, between[1] * FAST}, {in[0] * SLOW, in[1] * SLOW}};
        }

        private double[][] pads() {
            if (everywhere()) {
                return ANYWHERE;
            }
            int wide = cells(0);
            int deep = cells(2);
            Boolean[][] works = new Boolean[deep][wide];
            for (int apart = Integer.highestOneBit(Math.max(wide, deep)); apart > 0; apart /= 2) {
                for (int row = 0; row < deep; row += apart) {
                    for (int i = 0; i < wide; i += apart) {
                        if (works[row][i] == null && !until.over()) {
                            works[row][i] = works((at(0, i, wide) + at(0, i + 1, wide)) / 2.0, (at(2, row, deep) + at(2, row + 1, deep)) / 2.0);
                        }
                    }
                }
            }
            List<double[]> out = new ArrayList<double[]>();
            for (int row = 0; row < deep; row++) {
                for (int i = 0; i < wide; i++) {
                    int first = i;
                    while (i < wide && nearest(works, row, i)) {
                        i++;
                    }
                    if (i > first) {
                        adds(out, new double[]{at(0, first, wide), at(0, i, wide), at(2, row, deep), at(2, row + 1, deep)});
                    }
                }
            }
            return !out.isEmpty() ? out.toArray(ANYWHERE) : until.over() ? ANYWHERE : NOWHERE;
        }

        private boolean nearest(Boolean[][] works, int row, int i) {
            boolean nearest = true;
            int least = Integer.MAX_VALUE;
            for (int r = 0; r < works.length; r++) {
                for (int k = 0; k < works[r].length; k++) {
                    int apart = (r - row) * (r - row) + (k - i) * (k - i);
                    if (works[r][k] != null && apart < least) {
                        least = apart;
                        nearest = works[r][k];
                    }
                }
            }
            return nearest;
        }

        private boolean everywhere() {
            for (int i = 0; i < LOOKS * LOOKS; i++) {
                double x = (at(0, i % LOOKS, LOOKS) + at(0, i % LOOKS + 1, LOOKS)) / 2.0;
                double z = (at(2, i / LOOKS, LOOKS) + at(2, i / LOOKS + 1, LOOKS)) / 2.0;
                if (!works(x, z)) {
                    return false;
                }
            }
            return true;
        }

        private int cells(int axis) {
            return Math.max(1, Math.min(MOST_CELLS, (int) Math.ceil((region[axis + 1] - region[axis]) / CELL)));
        }

        private double at(int axis, int i, int cells) {
            return region[axis] + (region[axis + 1] - region[axis]) * i / cells;
        }

        private void adds(List<double[]> out, double[] pad) {
            for (double[] one : out) {
                if (one[0] == pad[0] && one[1] == pad[1] && one[3] == pad[2]) {
                    one[3] = pad[3];
                    return;
                }
            }
            out.add(pad);
        }

        private boolean works(double x, double z) {
            for (double[] speed : speeds) {
                movement.setPosition(p, x, next.from.height, z);
                p.motionX = speed[0];
                p.motionY = bounce;
                p.motionZ = speed[1];
                p.onGround = true;
                p.sprinting = true;
                if (!movement.fits(p)) {
                    return false;
                }
                if (until.over() || StepGoals.lacks(next, p, board.map.pace) <= 0.0 && goesOn()) {
                    return true;
                }
            }
            return false;
        }

        private boolean goesOn() {
            StepReach.Landing there = there(next, lands);
            for (StepReach.Path way : ways) {
                if (flown(way, there)) {
                    return true;
                }
            }
            StepReach reach = new StepReach(worlds, tick, next.to, lands);
            if (reach.glides(p, there)) {
                return true;
            }
            boolean[] found = {false};
            List<StepReach.Path> landed = reach.lands(p, StepReach.COARSE, 1, () -> found[0] || until.over(), (at, ticks) -> {
                double lacks = there.lacks(at, ticks);
                found[0] |= lacks < StepReach.REFUSED;
                return lacks;
            });
            ways.addAll(0, landed);
            return found[0];
        }

        private boolean flown(StepReach.Path way, StepReach.Landing there) {
            flown.copyFrom(p);
            for (int t = 0; t < way.keys.length; t++) {
                worlds.tick(movement, flown, tick + t, way.keys[t], way.yaws[t]);
                if (flown.onGround && t < way.keys.length - 1) {
                    return false;
                }
            }
            return (next.to.hangs() || flown.onGround) && there.lacks(flown, way.keys.length) < StepReach.REFUSED;
        }
    }
}
