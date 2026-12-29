package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepCorner {

    private static final int STARTS = 6;
    private static final int BEST = 12;
    private static final int LONGEST = 90;
    private static final double FLIGHT = 10.0;
    private static final int MOST_HOP = 40;
    private static final int MOST_RUN = 14;
    private static final int LEGS = 5;
    private static final double WIDE = 1.2;
    private static final double FRESH = 0.25;
    private static final double BELOW = 0.1;
    private static final double CLOSE = 0.6;
    private static final double SMALLER = 0.8;
    private static final long MEND_NANOS = 60_000_000L;

    private static final class Flight {
        private final double[] headings = new double[LEGS];
        private final int[] ticks = new int[LEGS];

        private Flight() {
        }

        private Flight(Flight of) {
            System.arraycopy(of.headings, 0, headings, 0, LEGS);
            System.arraycopy(of.ticks, 0, ticks, 0, LEGS);
        }
    }

    private static final class Throw {
        private final Flight[] flights;
        private boolean hops;
        private int before;
        private double start;
        private double hop;
        private double miss = StepMap.NEVER;

        private Throw(int flights) {
            this.flights = new Flight[flights];
        }
    }

    private static final class Start {
        private final StepArrival at;
        private final List<Throw> best = new ArrayList<Throw>();
        private double nearest = StepMap.NEVER;
        private double mended = StepMap.NEVER;

        private Start(StepArrival at) {
            this.at = at;
        }
    }

    private final StepBoard board;
    private final Collection<StepLand.Node> targets;
    private final StepLand.Node to;
    private final List<StepLand.Node> between;
    private final StepWorlds worlds;
    private final SplittableRandom luck;
    private final double springs;
    private final List<Start> starts = new ArrayList<Start>();
    private final FastPlayer p = new FastPlayer();
    private final int longest;
    private final int[] keys;
    private final float[] yaws;
    private StepLand.Node landed;
    private int used;
    int thrown;
    int mended;
    int mendedOn;

    StepCorner(StepBoard board, StepArrival from, List<StepLand.Node> between, StepLand.Node to, Collection<StepLand.Node> targets, int skipped, double springs, long seed) {
        this.springs = springs;
        this.board = board;
        this.to = to;
        this.between = between;
        this.longest = LONGEST * (1 + between.size());
        this.keys = new int[longest];
        this.yaws = new float[longest];
        this.targets = targets;
        this.worlds = board.worlds(from);
        this.luck = new SplittableRandom(seed);
        starts.add(new Start(from));
        if (from.springs()) {
            return;
        }
        List<Map.Entry<StepLand.Node, double[]>> spots = StepStroll.spots(from.node, between.isEmpty() ? targets : Collections.singleton(between.get(0)));
        for (int i = 0; i < Math.min(STARTS, spots.size()); i++) {
            Map.Entry<StepLand.Node, double[]> spot = spots.get((i + skipped) % spots.size());
            List<StepArrival> there = new ArrayList<StepArrival>();
            new StepStroll(board, from, spot.getKey(), spot.getValue(), luck.nextLong()).lands(there, 1);
            for (StepArrival at : there) {
                starts.add(new Start(at));
            }
        }
    }

    void lands(BooleanSupplier over, int most, List<StepArrival> landings) {
        while (landings.size() < most && !over.getAsBoolean()) {
            Start start = starts.get(luck.nextInt(starts.size()));
            Throw next = start.best.isEmpty() || luck.nextDouble() < FRESH ? fresh(start) : changed(start.best.get(luck.nextInt(start.best.size())));
            int ticks = flies(start.at, next);
            thrown++;
            if (ticks == 0) {
                continue;
            }
            if (landed != null) {
                landings.add(new StepArrival(start.at, landed, p.copy(), Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks)));
                continue;
            }
            if (next.miss < Math.min(CLOSE, SMALLER * start.mended)) {
                start.mended = next.miss;
                mends(start.at, Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), over, landings);
            }
            start.nearest = Math.min(start.nearest, next.miss);
            if (start.best.size() < BEST) {
                start.best.add(next);
            } else {
                Throw worst = start.best.stream().max((a, b) -> Double.compare(a.miss, b.miss)).get();
                if (next.miss < worst.miss) {
                    start.best.set(start.best.indexOf(worst), next);
                }
            }
        }
    }

    private void mends(StepArrival from, int[] pressed, float[] turned, BooleanSupplier over, List<StepArrival> landings) {
        StepLand.Node near = targets.stream().min((a, b) -> Double.compare(off(a, p.posX, p.posZ), off(b, p.posX, p.posZ))).get();
        long end = System.nanoTime() + MEND_NANOS;
        mended++;
        new StepMend(worlds.at(from.tick)).lands(from.player, pressed, turned, new int[0], near, StepTrial.on(board.ground.goal(near), near), () -> System.nanoTime() > end || over.getAsBoolean(), (found, facing, cuts) -> {
            FastPlayer on = worlds.plays(from, found, facing);
            StepLand.Node node = board.ground.under(on, worlds.at(from.tick + found.length - 1));
            if (node == null || node.part != to.part || on.motionY < springs) {
                return false;
            }
            mendedOn++;
            landings.add(new StepArrival(from, node, on, found, facing));
            return true;
        });
    }

    double nearest() {
        return starts.stream().flatMap(start -> start.best.stream()).mapToDouble(one -> one.miss).min().orElse(StepMap.NEVER);
    }

    private Throw fresh(Start start) {
        Throw out = new Throw(between.size() + 1);
        double x = start.at.player.posX;
        double z = start.at.player.posZ;
        for (int k = 0; k < out.flights.length; k++) {
            StepLand.Node next = k < between.size() ? between.get(k) : to;
            double heading = Math.atan2(x - next.x, next.z - z);
            Flight flight = new Flight();
            for (int i = 0; i < LEGS; i++) {
                flight.headings[i] = heading + WIDE * gauss();
                flight.ticks[i] = i > 0 ? 1 + luck.nextInt(8) : k > 0 ? luck.nextInt(3) : luck.nextInt(MOST_RUN);
            }
            if (k == 0) {
                out.hops = !start.at.springs() && luck.nextBoolean();
                out.before = luck.nextInt(MOST_RUN);
                out.start = heading + WIDE * gauss();
                out.hop = out.start + 0.3 * gauss();
                flight.ticks[0] = out.hops ? luck.nextInt(3) : flight.ticks[0];
            }
            out.flights[k] = flight;
            x = next.x;
            z = next.z;
        }
        return out;
    }

    private Throw changed(Throw of) {
        Throw out = new Throw(of.flights.length);
        out.hops = of.hops;
        out.before = Math.max(0, of.before + (luck.nextInt(LEGS) == 0 ? luck.nextInt(3) - 1 : 0));
        out.start = of.start;
        out.hop = of.hop;
        double size = Math.pow(10.0, -2.0 * luck.nextDouble());
        if (luck.nextInt(3) == 0) {
            out.start += size * gauss();
            out.hop += size * gauss();
        }
        int only = luck.nextInt(2 * out.flights.length);
        for (int k = 0; k < out.flights.length; k++) {
            out.flights[k] = new Flight(of.flights[k]);
            if (only < out.flights.length && only != k) {
                continue;
            }
            Flight flight = out.flights[k];
            for (int i = 0; i < LEGS; i++) {
                if (luck.nextBoolean()) {
                    flight.headings[i] += size * gauss();
                }
                if (luck.nextInt(LEGS) == 0) {
                    flight.ticks[i] = Math.max(i == 0 ? 0 : 1, flight.ticks[i] + luck.nextInt(3) - 1);
                }
            }
        }
        return out;
    }

    private int flies(StepArrival from, Throw how) {
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        p.copyFrom(from.player);
        landed = null;
        used = 0;
        if (how.hops) {
            for (int i = 0; i < how.before; i++) {
                presses(movement, from, how.start, false);
            }
            if (!p.onGround) {
                return 0;
            }
            presses(movement, from, how.start, true);
            while (!p.onGround && used < MOST_HOP && p.posY > from.node.height - BELOW) {
                presses(movement, from, how.hop, false);
            }
        }
        for (int k = 0; k < how.flights.length; k++) {
            if (!flies(movement, from, how, k)) {
                return used;
            }
        }
        return used;
    }

    private boolean flies(Movement189 movement, StepArrival from, Throw how, int k) {
        Flight flight = how.flights[k];
        boolean last = k == between.size();
        double height = last ? to.height : between.get(k).height;
        boolean bounces = StepArrival.springs(p);
        for (int i = 0; !bounces && i < flight.ticks[0] && p.onGround && used < longest - 1; i++) {
            presses(movement, from, flight.headings[0], false);
        }
        if (!p.onGround || used == longest - 1) {
            used = k == 0 ? 0 : used;
            return false;
        }
        int leg = 1;
        int left = flight.ticks[1];
        boolean jumps = !bounces;
        while (used < longest - 1) {
            double x = p.posX;
            double z = p.posZ;
            presses(movement, from, flight.headings[leg], jumps);
            jumps = false;
            if (p.onGround || p.motionY < 0.0 && p.posY < height - BELOW) {
                StepLand.Node node = p.onGround ? board.ground.under(p, worlds.at(from.tick + used - 1)) : null;
                if (!last) {
                    how.miss = FLIGHT * (between.size() - k) + off(between.get(k), x, z);
                    return node != null && node.part == between.get(k).part;
                }
                landed = node != null && node.part == to.part && p.motionY >= springs ? node : null;
                how.miss = targets.stream().mapToDouble(one -> off(one, x, z)).min().orElse(StepMap.NEVER) + Math.max(0.0, Math.min(1.0, springs - p.motionY));
                return true;
            }
            if (--left <= 0 && leg < LEGS - 1) {
                left = flight.ticks[++leg];
            }
        }
        return false;
    }

    private void presses(Movement189 movement, StepArrival from, double heading, boolean jumps) {
        keys[used] = StepRuns.RUN | (jumps ? FastMovement.JUMP : FastMovement.A);
        yaws[used] = (float) Math.toDegrees(heading) + (jumps ? 0.0f : 45.0f);
        worlds.tick(movement, p, from.tick + used, keys[used], yaws[used]);
        used++;
    }

    private double off(StepLand.Node node, double x, double z) {
        return StepStroll.off(x, z, node) + Math.max(0.0, p.posY - node.height);
    }

    private double gauss() {
        return Math.sqrt(-2.0 * Math.log(1.0 - luck.nextDouble())) * Math.cos(2.0 * Math.PI * luck.nextDouble());
    }
    String debug() { return ""; }
}
