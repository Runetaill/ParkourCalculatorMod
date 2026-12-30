package de.legoshi.parkourcalc.core.route.model;

public interface HeldViews {

    int[] ticks();

    double[][] spots(FastPlayer[] states);

    void aims(double[][] looks, FastPlayer[] states, float[] yaws);

    boolean holds(int[] keys, FastPlayer[] states, float[] yaws);
}
