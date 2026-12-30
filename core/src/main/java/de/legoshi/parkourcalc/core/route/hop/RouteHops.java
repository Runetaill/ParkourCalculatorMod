package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RungGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.function.IntSupplier;

public class RouteHops implements RouteEngine {

    private static final long ASK_NANOS = 20_000L;
    private static final double WIDEST = 16.0;
    private static final double LEVEL = 1.0e-3;
    private static final int TIES = 5;
    private static final long MOST_NANOS = 40_000_000_000L;
    private static final long MOST_GROWN = Math.min(400_000L, Runtime.getRuntime().maxMemory() / 6_000L);
    private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

    private final IntSupplier hands;
    private final int ties;
    private final HopScenes scenes;
    private volatile HopSearch search;
    private HopSearch paused;
    private long asked;
    private boolean ended;
    private long began;
    private volatile boolean landed;
    private boolean spent;
    private FastPlayer[] way;
    private HopRest rest;
    private HopRest.Taken rejoins;

    public RouteHops() {
        this(new HopScenes());
    }

    public RouteHops(HopScenes scenes) {
        this(() -> 1, 0, scenes);
    }

    public RouteHops(IntSupplier hands) {
        this(hands, TIES, new HopScenes());
    }

    private RouteHops(IntSupplier hands, int ties, HopScenes scenes) {
        this.hands = hands;
        this.ties = ties;
        this.scenes = scenes;
    }

    public RouteHops along(FastPlayer[] way) {
        this.way = way;
        return this;
    }

    public RouteHops follows(HopRest rest, HopRest.Taken rejoins) {
        this.rest = rest;
        this.rejoins = rejoins;
        return this;
    }

    @Override
    public boolean search(Task task, Found found) {
        began = THREADS.getCurrentThreadCpuTime();
        asked = System.nanoTime() - ASK_NANOS;
        ended = false;
        landed = false;
        HopSearch hops = paused == null ? begin(task) : paused;
        if (hops == null) return false;
        paused = hops;
        hops.tells(task.tries);
        hops.follows(rejoins == null ? null : rest, (keys, yaws, rejoined) -> {
            boolean taken = rejoins.take(keys, yaws, rejoined);
            landed |= taken;
            return taken;
        });
        search = hops;
        spent = hops.run(() -> over(task, hops), hands, task.threads, task::beside, (keys, yaws) -> {
            if (!found.take(keys, yaws)) {
                return false;
            }
            landed = true;
            return true;
        });
        search = null;
        return landed && !task.over();
    }

    private HopSearch begin(Task task) {
        FastPlayer origin = task.origin();
        HopGoal goal = goal(task.goal, origin);
        if (goal == null) return null;
        HopSearch hops = new HopSearch(scenes, true, task.worlds == null ? new FastWorld[]{task.world} : task.worlds, origin, goal, task.bestTicks(), reach(way), () -> false, null);
        hops.takesTies(ties);
        hops.knows(way);
        return hops;
    }

    private static double[] reach(FastPlayer[] way) {
        double[] out = null;
        for (int i = 0; way != null && i < way.length; i++) {
            out = HopRects.reach(out, way[i].posX, way[i].posY, way[i].posZ);
        }
        return out;
    }

    static HopGoal goal(RouteGoal goal, FastPlayer origin) {
        if (goal instanceof RungGoal) {
            RungGoal rung = (RungGoal) goal;
            return HopGoal.ladder(rung.x, rung.y, rung.z);
        }
        AABB pad = goal.region();
        boolean level = pad.max.y - pad.min.y < LEVEL;
        if (!level && !(origin.onGround && origin.posY >= pad.min.y && origin.posY <= pad.max.y)) return null;
        HopGoal out = HopGoal.stand(low(pad.min.x, origin.posX), high(pad.max.x, origin.posX), low(pad.min.z, origin.posZ), high(pad.max.z, origin.posZ), level ? pad.min.y : origin.posY);
        return goal instanceof NearGoal && ((NearGoal) goal).rises > 0.0 ? out.rising(((NearGoal) goal).rises) : out;
    }

    public void forgets() {
        paused = null;
    }

    @Override
    public int firstPossibleTick() {
        HopSearch hops = search;
        return hops == null ? 0 : hops.firstPossibleTick();
    }

    public boolean isSpent() {
        return spent;
    }

    public int provenTicks() {
        return paused == null ? 0 : paused.provenTicks();
    }

    public int size() {
        return paused == null ? 0 : paused.size();
    }

    private static double low(double side, double here) {
        return Double.isInfinite(side) ? here - WIDEST : side;
    }

    private static double high(double side, double here) {
        return Double.isInfinite(side) ? here + WIDEST : side;
    }

    private boolean over(Task task, HopSearch hops) {
        long now = System.nanoTime();
        if (!ended && now - asked >= ASK_NANOS) {
            asked = now;
            ended = ends(task, hops);
        }
        return ended;
    }

    private boolean ends(Task task, HopSearch hops) {
        int known = task.bestTicks();
        if (known > 0) {
            hops.shorterThan(known);
        }
        return task.over() || hops.grown > HeapFloor.room(MOST_GROWN) || hops.isCrowded() || THREADS.getCurrentThreadCpuTime() - began > MOST_NANOS;
    }
}
