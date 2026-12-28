package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.List;

public final class WildCourse {

    private static final double HEIGHT = 0.01;

    public static final class Window {
        public final int from;
        public final int to;
        final RouteGoal goal;
        private final AABB region;

        public Window(int from, int to, RouteGoal goal) {
            this.from = from;
            this.to = to;
            this.goal = goal;
            region = goal.region();
        }
    }

    public final FastWorld world;
    public final FastPlayer[] states;
    public final int[] keys;
    public final float[] yaws;
    public final List<Window> windows;

    public WildCourse(FastWorld world, FastPlayer[] states, int[] keys, float[] yaws, List<Window> windows) {
        this.world = world;
        this.states = states;
        this.keys = keys;
        this.yaws = yaws;
        this.windows = windows;
    }

    public double[] goals() {
        double[] out = new double[8 * windows.size()];
        for (int i = 0; i < windows.size(); i++) {
            AABB r = windows.get(i).region;
            double own = windows.get(i).to == keys.length ? 1.0 : 0.0;
            System.arraycopy(new double[]{r.min.x, r.max.x, r.min.z, r.max.z, r.min.y - HEIGHT, r.max.y + HEIGHT, own, 0.0}, 0, out, 8 * i, 8);
        }
        return out;
    }
}
