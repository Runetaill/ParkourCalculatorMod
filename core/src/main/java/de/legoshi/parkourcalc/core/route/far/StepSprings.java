package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

final class StepSprings {

    private static final double[][] ANYWHERE = {};
    private static final double CELL = 0.06;
    private static final int MOST_CELLS = 24;
    private static final int LOOKS = 5;
    private static final double FAST = 0.24;
    private static final double SLOW = 0.12;
    private static final double SAME_BOUNCE = 0.02;
    private static final double[][] TURNS = {{0.0, 1.0}, {0.0, 0.5}, {0.4, 1.0}, {-0.4, 1.0}, {0.8, 1.0}, {-0.8, 1.0}, {1.2, 1.0}, {-1.2, 1.0}, {1.6, 1.0}, {-1.6, 1.0}};
    private static final double RUNNING = 0.45;
    private static final int PLACE = 4;
    private static final int PLACES = 5;
    private static final int STRIDE = 7;
    private static final double EDGE = 0.01;
    private static final long NANOS = 400_000_000L;
    private static final long NOWHERE_NANOS = 1_000_000_000L;

    private final StepBoard board;
    private final Map<List<Object>, double[][]> known = new ConcurrentHashMap<List<Object>, double[][]>();

    private final Map<List<Object>, Map<Long, Double>> nowhere = new ConcurrentHashMap<List<Object>, Map<Long, Double>>();

    StepSprings(StepBoard board) {
        this.board = board;
    }

    double[][] pads(StepWorlds worlds, int tick, StepMap.Step into, StepMap.Step next, double[][] lands, double bounce) {
        List<Object> key = Arrays.<Object>asList(into.from.id, into.to.id, next.to.id, Math.round(bounce / SAME_BOUNCE), System.identityHashCode(worlds.at(tick)));
        return known.computeIfAbsent(key, asked -> new Look(worlds, tick, into, next, lands, bounce).pads());
    }

    boolean nowhere(StepWorlds worlds, int tick, StepMap.Step next, double[][] lands, double bounce) {
        return nowhere.computeIfAbsent(places(next), asked -> new ConcurrentHashMap<Long, Double>()).computeIfAbsent(Math.round(bounce / SAME_BOUNCE), asked -> new Look(worlds, tick, next, lands, bounce).nowhere() ? bounce : Double.NEGATIVE_INFINITY) > 0.0;
    }

    void takesOver(StepSprings old) {
        nowhere.putAll(old.nowhere);
        Set<List<Object>> slimes = nowhere.keySet().stream().map(places -> places.subList(0, PLACE)).collect(Collectors.toSet());
        for (StepLand.Node node : board.map.nodes) {
            if (StepBounces.springs(node) && slimes.contains(place(node))) {
                for (StepMap.Step step : board.steps.from(node)) {
                    nowhere.getOrDefault(places(step), Collections.<Long, Double>emptyMap()).values().stream().filter(bounce -> bounce > 0.0).forEach(step::refused);
                }
            }
        }
    }

    private static List<Object> places(StepMap.Step step) {
        List<Object> out = new ArrayList<Object>(place(step.from));
        out.addAll(place(step.to));
        return out;
    }

    private static List<Object> place(StepLand.Node node) {
        return Arrays.<Object>asList(node.kind, node.x, node.height, node.z);
    }

    static double off(double[][] pads, double x, double z) {
        double least = pads.length == 0 ? 0.0 : Double.MAX_VALUE;
        for (double[] pad : pads) {
            least = Math.min(least, Math.hypot(Math.max(0.0, Math.max(pad[0] - x, x - pad[1])), Math.max(0.0, Math.max(pad[2] - z, z - pad[3]))));
        }
        return least;
    }

    static boolean goesOn(StepWorlds worlds, int tick, FastPlayer p, StepMap.Step next, double[][] lands, BooleanSupplier stop) {
        StepReach reach = reach(worlds, tick, next, lands);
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

    private static boolean soaks(StepMap.Step next) {
        return !next.to.stands() && !next.to.hangs();
    }

    private static StepReach reach(StepWorlds worlds, int tick, StepMap.Step next, double[][] lands) {
        return new StepReach(worlds, tick, next.to, lands).dips(soaks(next));
    }

    private static StepReach.Landing there(StepMap.Step next, double[][] lands) {
        return (at, ticks) -> (soaks(next) ? at.inWater : (next.to.hangs() || at.posY == next.to.height) && off(lands, at.posX, at.posZ) == 0.0) ? 0.0 : StepReach.REFUSED;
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
        private final StepClock until;
        private final FastPlayer p = new FastPlayer();

        private Look(StepWorlds worlds, int tick, StepMap.Step into, StepMap.Step next, double[][] lands, double bounce) {
            this.worlds = worlds;
            this.tick = tick;
            this.next = next;
            this.lands = lands;
            this.bounce = bounce;
            this.region = into.to.region;
            this.until = StepClock.after(NANOS);
            this.movement = Movement189.on(worlds.at(tick));
            double[] in = way(into);
            double[] on = way(next);
            double[] between = unit(in[0] + on[0], in[1] + on[1]);
            this.speeds = new double[][]{{in[0] * FAST, in[1] * FAST}, {between[0] * FAST, between[1] * FAST}, {in[0] * SLOW, in[1] * SLOW}};
        }

        private Look(StepWorlds worlds, int tick, StepMap.Step next, double[][] lands, double bounce) {
            this.worlds = worlds;
            this.tick = tick;
            this.next = next;
            this.lands = lands;
            this.bounce = bounce;
            this.region = next.from.region;
            this.until = StepClock.after(NOWHERE_NANOS);
            this.movement = Movement189.on(worlds.at(tick));
            double fast = bounce <= StepLand.JUMP ? RUNNING * board.map.pace : StepGoals.fastest(bounce, board.map.pace);
            double way = Math.atan2(next.to.z - next.from.z, next.to.x - next.from.x);
            this.speeds = new double[TURNS.length][];
            for (int i = 0; i < TURNS.length; i++) {
                speeds[i] = new double[]{TURNS[i][1] * fast * Math.cos(way + TURNS[i][0]), TURNS[i][1] * fast * Math.sin(way + TURNS[i][0])};
            }
        }

        private boolean nowhere() {
            for (int i = 0; i < PLACES * PLACES; i++) {
                int at = i * STRIDE % (PLACES * PLACES);
                if (lands(edged(0, at % PLACES), edged(2, at / PLACES)) || until.over()) {
                    return false;
                }
            }
            return true;
        }

        private boolean lands(double x, double z) {
            List<FastPlayer> starts = new ArrayList<FastPlayer>();
            for (double[] speed : speeds) {
                if (fits(x, z, speed) && StepGoals.lacks(next, p, board.map.pace) <= 0.0) {
                    starts.add(p.copy());
                }
            }
            boolean[] found = {false};
            if (!starts.isEmpty()) {
                StepReach.Landing there = there(next, lands);
                reach(worlds, tick, next, lands).lands(starts, StepReach.COARSE, 1, () -> found[0] || until.over(), (at, ticks) -> {
                    found[0] |= there.lacks(at, ticks) < StepReach.REFUSED;
                    return StepReach.REFUSED;
                });
            }
            return found[0];
        }

        private double edged(int axis, int i) {
            double inside = Math.min(EDGE, (region[axis + 1] - region[axis]) / 2.0);
            return region[axis] + inside + (region[axis + 1] - region[axis] - 2.0 * inside) * i / (PLACES - 1);
        }

        private double[][] pads() {
            if (everywhere()) {
                return ANYWHERE;
            }
            int wide = cells(0);
            int deep = cells(2);
            List<double[]> out = new ArrayList<double[]>();
            for (int row = 0; row < deep; row++) {
                double[] z = {at(2, row, deep), at(2, row + 1, deep)};
                for (int i = 0; i < wide; i++) {
                    int first = i;
                    while (i < wide && works((at(0, i, wide) + at(0, i + 1, wide)) / 2.0, (z[0] + z[1]) / 2.0)) {
                        i++;
                    }
                    if (i > first) {
                        adds(out, new double[]{at(0, first, wide), at(0, i, wide), z[0], z[1]});
                    }
                }
            }
            return out.toArray(ANYWHERE);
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

        private boolean fits(double x, double z, double[] speed) {
            movement.setPosition(p, x, next.from.height, z);
            p.motionX = speed[0];
            p.motionY = bounce;
            p.motionZ = speed[1];
            p.onGround = true;
            p.sprinting = true;
            return movement.fits(p);
        }

        private boolean works(double x, double z) {
            for (double[] speed : speeds) {
                if (!fits(x, z, speed)) {
                    return false;
                }
                if (until.over() || StepGoals.lacks(next, p, board.map.pace) <= 0.0 && goesOn(worlds, tick, p, next, lands, until::over)) {
                    return true;
                }
            }
            return false;
        }
    }
}
