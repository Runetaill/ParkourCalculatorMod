package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

final class WayAsk {

    private static final int LONGEST = 100;
    private static final int MOST_LANDINGS = 6;
    private static final long MORE_NANOS = 6_000_000L;
    private static final long LOOK_NANOS = 200_000L;
    private static final double APART = 0.08;
    private static final double FASTER = 0.03;

    final List<StepArrival> all = new ArrayList<StepArrival>();
    final List<StepArrival> fresh = new ArrayList<StepArrival>();
    private final StepArrival via;
    private final StepLand.Node to;
    private final HopSearch search;
    private final int most;
    private final BooleanSupplier over;
    private boolean stopped;
    private long until;
    private StepClock clock;
    private long looked;
    private long began;
    private long spent;
    private long first;

    WayAsk(FastWorld world, HopScenes scenes, StepArrival via, StepLand.Node to, HopGoal goal, int ticks, int most, BooleanSupplier over) {
        this.via = via;
        this.to = to;
        this.most = most;
        this.over = over;
        search = new HopSearch(scenes, true, new FastWorld[]{world}, via.player.copy(), goal, this::stops, this::lands);
        search.shorterThan(Math.min(LONGEST, ticks + 1));
    }

    WayAsk(FastWorld world, HopScenes scenes, StepArrival via, StepLand.Node to, HopGoal goal, int ticks, BooleanSupplier over) {
        this(world, scenes, via, to, goal, ticks, MOST_LANDINGS, over);
    }

    static boolean covers(StepArrival known, StepArrival next) {
        FastPlayer p = known.player;
        FastPlayer q = next.player;
        return known.tick <= next.tick && Far.of(p.posX - q.posX, p.posZ - q.posZ) < APART && Math.abs(p.posY - q.posY) < APART
                && Far.of(p.motionX - q.motionX, p.motionZ - q.motionZ) < FASTER && q.motionY < p.motionY + APART;
    }

    boolean run(double seconds) {
        return run((long) (seconds * 1.0e9), null);
    }

    boolean works(double seconds) {
        return run(Long.MAX_VALUE / 2, StepClock.after((long) (seconds * 1.0e9)));
    }

    private boolean run(long nanos, StepClock work) {
        fresh.clear();
        stopped = false;
        began = System.nanoTime() - spent;
        clock = work;
        until = System.nanoTime() + nanos;
        boolean out = search.run(this::stops);
        spent = System.nanoTime() - began;
        return out;
    }

    int possible() {
        return Math.max(search.firstPossibleTick(), search.provenTicks());
    }

    long size() {
        return search.size();
    }

    double first() {
        return first / 1.0e9;
    }

    private boolean stops() {
        long time = System.nanoTime();
        if (!stopped && time - looked > LOOK_NANOS) {
            looked = time;
            stopped = time > until || clock != null && clock.over() || over.getAsBoolean();
        }
        return stopped;
    }

    private boolean lands(int[] keys, float[] yaws, FastPlayer end) {
        StepArrival next = new StepArrival(via, to, end.copy(), keys.clone(), yaws.clone());
        first = first == 0L ? System.nanoTime() - began : first;
        if (all.stream().noneMatch(known -> covers(known, next))) {
            all.add(next);
            fresh.add(next);
        }
        until = Math.min(until, System.nanoTime() + MORE_NANOS);
        stopped |= most == 1;
        return fresh.size() >= most;
    }
}
