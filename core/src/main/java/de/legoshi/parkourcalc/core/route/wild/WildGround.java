package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.List;

public final class WildGround {

    public static final int TOP = 6;

    public static final class Job {
        private static final int[] NO_KEYS = {};
        private static final float[] NO_YAWS = {};

        public final WildArrival from;
        public final int[] keys;
        public final float[] yaws;
        public final int top;

        Job(WildArrival from) {
            this(from, NO_KEYS, NO_YAWS, -1);
        }

        Job(WildArrival from, int[] keys, float[] yaws, int top) {
            this.from = from;
            this.keys = keys;
            this.yaws = yaws;
            this.top = top;
        }
    }

    public final FastWorld world;
    public final double[] low;
    public final double[] high;
    public final AABB goal;
    public final int most;
    public final double[] tops;
    public final float[] worst;
    public final List<Job> jobs;

    WildGround(FastWorld world, double[] low, double[] high, AABB goal, int most, double[] tops, float[] worst, List<Job> jobs) {
        this.world = world;
        this.low = low;
        this.high = high;
        this.goal = goal;
        this.most = most;
        this.tops = tops;
        this.worst = worst;
        this.jobs = jobs;
    }
}
