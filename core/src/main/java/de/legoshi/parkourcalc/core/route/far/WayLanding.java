package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;

final class WayLanding implements KeptLines.Owner {

    final FastPlayer from;
    final int[] keys;
    final float[] yaws;
    volatile HopLine line;

    WayLanding(StepArrival landing) {
        from = landing.before.player;
        keys = landing.keys;
        yaws = landing.yaws;
    }

    @Override
    public void rests() {
        line = null;
    }
}
