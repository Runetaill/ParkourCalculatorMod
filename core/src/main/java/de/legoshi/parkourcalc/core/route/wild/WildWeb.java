package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

final class WildWeb extends WildAim {

    private static final double CREEPS = 0.25 * MovementRules.SPRINT_AIR_PUSH;
    private static final double SLOWS = 0.25;
    private static final double SINKS = 0.05;
    private static final double SINK = SINKS * MovementRules.GRAVITY * MovementRules.FALL_DRAG;
    private static final double IN = 0.002;
    private static final int LAST = 2;
    private static final int TRIES = 60000;
    private static final int SPEEDS = 12;
    private static final double SPEED = 0.1;
    private static final double FASTEST = 0.8;

    private final WildTops.Top top;
    private final double[][] rects;

    private WildWeb(WildTops.Top top, double[][] rects) {
        super(top.height, HopRects.hull(rects), TRIES);
        this.top = top;
        this.rects = rects;
    }

    static WildWeb[] all(WildTops.Top top, double[][] rects) {
        WildWeb[] out = new WildWeb[rects.length == 0 ? 0 : SPEEDS];
        for (int i = 0; i < out.length; i++) {
            out[i] = new WildWeb(top, rects);
        }
        return out;
    }

    static WildWeb of(WildWeb[] all, FastPlayer p) {
        return all[Math.max(0, Math.min(SPEEDS - 1, (int) Math.floor((p.motionY + FASTEST) / SPEED)))];
    }

    WildWeb of(FastPlayer p) {
        return of(top.webs, p);
    }

    static double[] around(int x, int z) {
        double wide = MovementRules.HALF_WIDTH;
        return new double[]{x - wide, x + 1.0 + wide, z - wide, z + 1.0 + wide};
    }

    @Override
    boolean same(WildAim other) {
        return other == this;
    }

    @Override
    WildTops.Top onto(WildTops tops) {
        return top.reached ? null : top;
    }

    @Override
    boolean crossed(double y, FastPlayer p) {
        return p.inWeb;
    }

    @Override
    boolean holds(FastPlayer p) {
        return p.inWeb && way(p) <= reach(p);
    }

    @Override
    double misses(double[] at, double[] off, double x, double z, FastPlayer p, FastPlayer free) {
        at[0] = p.posX + SLOWS * p.motionX;
        at[1] = p.posZ + SLOWS * p.motionZ;
        double[] rect = nearest(at[0], at[1]);
        double way = way(p);
        double lacks = Math.max(0.0, way - reach(p));
        double share = lacks == 0.0 ? 0.0 : lacks / Math.max(way, lacks);
        off[0] = share * outside(at[0], rect[0], rect[1]);
        off[1] = share * outside(at[1], rect[2], rect[3]);
        at[2] = at[3] = off[2] = off[3] = 0.0;
        return lacks;
    }

    double ticks(FastPlayer p) {
        return way(p) / CREEPS;
    }

    boolean lands(FastPlayer p) {
        return top.holds(p);
    }

    float toward(FastPlayer p, double inside) {
        double[] rect = nearest(p.posX, p.posZ);
        return WildWay.toward(p, within(p.posX, rect[0], rect[1], inside), within(p.posZ, rect[2], rect[3], inside));
    }

    private static double within(double at, double low, double high, double inside) {
        double wide = Math.min((high - low) / 2.0, IN + inside * (high - low) / 2.0);
        return Math.max(low + wide, Math.min(high - wide, at));
    }

    private double[] nearest(double x, double z) {
        double[] out = rects[0];
        for (double[] rect : rects) {
            out = off(rect, x, z) < off(out, x, z) ? rect : out;
        }
        return out;
    }

    private double way(FastPlayer p) {
        double x = p.posX + SLOWS * p.motionX;
        double z = p.posZ + SLOWS * p.motionZ;
        return off(nearest(x, z), x, z);
    }

    private static double off(double[] rect, double x, double z) {
        return Far.of(Math.max(0.0, Math.max(rect[0] - x, x - rect[1])), Math.max(0.0, Math.max(rect[2] - z, z - rect[3])));
    }

    private double reach(FastPlayer p) {
        return CREEPS * (Math.floor((p.posY + SINKS * p.motionY - height) / SINK) - LAST);
    }
}
