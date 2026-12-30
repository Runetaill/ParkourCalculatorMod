package de.legoshi.parkourcalc.core.route.known;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.Collections;
import java.util.List;

public final class KnownLeg {

    private static final double SAME = 0.02;

    public final KnownLeg before;
    public final int[] keys;
    public final float[] yaws;
    public final List<KnownClick> clicks;
    public volatile float[] place;
    final FastPlayer rest;
    final float x, y, z;
    final boolean onGround;
    volatile int used;

    KnownLeg(FastPlayer root, float[] place, int used) {
        this(null, new int[0], new float[0], Collections.<KnownClick>emptyList(), place, root.copy(), (float) root.posX, (float) root.posY, (float) root.posZ, root.onGround, used);
    }

    KnownLeg(KnownLeg before, int[] keys, float[] yaws, List<KnownClick> clicks, float[] place, FastPlayer rest, float x, float y, float z, boolean onGround, int used) {
        this.before = before;
        this.keys = keys;
        this.yaws = yaws;
        this.clicks = clicks;
        this.place = place;
        this.rest = rest;
        this.x = x;
        this.y = y;
        this.z = z;
        this.onGround = onGround;
        this.used = used;
    }

    public boolean isWhole() {
        return before != null && place[0] < 0.0F;
    }

    public boolean isRoot() {
        return before == null;
    }

    public KnownLeg root() {
        KnownLeg at = this;
        while (at.before != null) {
            at = at.before;
        }
        return at;
    }

    public FastPlayer start() {
        return rest.copy();
    }

    public boolean ends(FastPlayer player) {
        return player.onGround == onGround && Math.abs(player.posX - x) < SAME && Math.abs(player.posZ - z) < SAME && Math.abs(player.posY - y) < SAME;
    }

    boolean isAt(FastPlayer player) {
        return rest.describe().equals(player.describe());
    }
}
