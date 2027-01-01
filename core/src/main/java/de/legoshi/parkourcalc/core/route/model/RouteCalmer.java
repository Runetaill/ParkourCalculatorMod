package de.legoshi.parkourcalc.core.route.model;

import de.legoshi.parkourcalc.core.sim.AABB;

public interface RouteCalmer {

    void calm(RouteEngine.Task task, Path path, boolean quick, RouteEngine.Found calmer);

    final class Behind {
        public final AABB before;
        public final int[] keys;
        public final float[] yaws;
        public final double[][] place;

        public Behind(AABB before, int[] keys, float[] yaws, double[][] place) {
            this.before = before;
            this.keys = keys;
            this.yaws = yaws;
            this.place = place;
        }
    }

    final class Path {
        public static final double LOOSE = 1.0e-4;

        public final int[] keys;
        public final float[] yaws;
        public final float turnBefore;
        public final int middleTick;
        public final AABB middle;
        public final HeldViews views;
        public final Behind behind;
        public final double[][] came;

        public Path(int[] keys, float[] yaws, float turnBefore, int middleTick, AABB middle) {
            this(keys, yaws, turnBefore, middleTick, middle, null, null);
        }

        public Path(int[] keys, float[] yaws, float turnBefore, int middleTick, AABB middle, HeldViews views, Behind behind) {
            this(keys, yaws, turnBefore, middleTick, middle, views, behind, null);
        }

        public Path(int[] keys, float[] yaws, float turnBefore, int middleTick, AABB middle, HeldViews views, Behind behind, double[][] came) {
            this.keys = keys;
            this.yaws = yaws;
            this.turnBefore = turnBefore;
            this.middleTick = middleTick;
            this.middle = middle;
            this.views = views;
            this.behind = behind;
            this.came = came;
        }

        public Path with(int[] newKeys, float[] newYaws) {
            return new Path(newKeys, newYaws, turnBefore, middleTick, middle, views, behind, came);
        }
    }
}
