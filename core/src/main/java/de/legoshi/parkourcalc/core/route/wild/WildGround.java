package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.List;

public final class WildGround {

    public static final int TOP = 6;

    public final FastWorld world;
    public final double[] low;
    public final double[] high;
    public final int most;
    public final double[] tops;
    public final List<WildArrival> starts;

    WildGround(FastWorld world, double[] low, double[] high, int most, double[] tops, List<WildArrival> starts) {
        this.world = world;
        this.low = low;
        this.high = high;
        this.most = most;
        this.tops = tops;
        this.starts = starts;
    }
}
