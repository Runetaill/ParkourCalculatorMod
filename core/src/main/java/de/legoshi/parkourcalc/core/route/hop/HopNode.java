package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.Arrays;
import java.util.List;

final class HopNode {

    enum Kind { START, FLY, JUMP, LAND, BUMP, STEP, EDGE, SLIDE, CLIMB, HANG, PRESS, SWIM }

    static final class Anchor {
        private static final double ALIKE = 0.02;
        final FastPlayer player;
        final int[] keys;
        final float[] yaws;

        Anchor(FastPlayer player, int[] keys, float[] yaws) {
            this.player = player;
            this.keys = keys;
            this.yaws = yaws;
        }

        boolean isLike(Anchor other) {
            FastPlayer p = other.player;
            return Math.abs(player.posX - p.posX) + Math.abs(player.posZ - p.posZ) + Math.abs(player.motionX - p.motionX) + Math.abs(player.motionZ - p.motionZ) < ALIKE;
        }
    }

    final HopNode before;
    final Kind kind;
    final int tick;
    final double y;
    final double vy;
    final boolean ground;
    final HopPad pad;
    final HopRung rung;
    final HopShade shade;
    HopScene scene;
    HopNode home;
    double[][] over;
    double[][] into;
    double push;
    double calm;
    double drag;
    double wall = Double.NaN;
    int side = -1;
    boolean clamps;
    boolean jumps;
    boolean holds;
    boolean rises;
    double[] flow;
    double[] shore;
    HopCarry carry;
    byte[] stills;
    boolean caught;
    boolean hits;
    boolean slow;
    boolean ends;
    HopRung left;
    boolean climbed;
    boolean coasts;
    long[] beyond;
    boolean fresh;
    int bumps;
    int late;
    int doubt;
    final int odd;
    boolean shut;
    int tight;
    int held;
    boolean taken;
    boolean rests;
    List<HopBrood.Late> later;
    int score;
    int far;
    int loss;
    HopSides sides;
    boolean vague;
    boolean owed;
    volatile HopProof[] proofs;
    volatile HopProof[] kids;
    HopWalls walls;
    double[] inputs;
    private final HopNode root;
    HopTimes.State[] times;
    HopTimes.Press press;
    List<Object> leg;
    Anchor anchor;
    int asked;
    int early;

    HopNode(HopNode before, Kind kind, double y, double vy, boolean ground, HopPad pad, HopRung rung, HopShade shade) {
        this.before = before;
        this.kind = kind;
        this.tick = before == null ? 0 : before.tick + 1;
        this.y = y;
        this.vy = vy;
        this.ground = ground;
        this.pad = pad;
        this.rung = rung;
        this.shade = shade == null ? null : shade.stays();
        this.held = before == null ? 0 : before.held;
        boolean touches = kind == Kind.PRESS && before.kind != Kind.PRESS;
        this.odd = (before == null ? 0 : before.odd) + (touches || kind == Kind.EDGE ? 1 : 0);
        this.times = before == null ? null : before.times;
        this.root = before == null || before.anchor != null ? before : before.root;
    }

    int rank() {
        return score + late + doubt + loss;
    }

    HopNode copy(HopShade other) {
        return on(before, other);
    }

    HopNode on(HopNode other, HopShade seen) {
        HopNode out = new HopNode(other, kind, y, vy, ground, pad, rung, seen);
        out.scene = scene;
        out.home = home;
        out.over = over;
        out.into = into;
        out.push = push;
        out.calm = calm;
        out.drag = drag;
        out.wall = wall;
        out.side = side;
        out.clamps = clamps;
        out.jumps = jumps;
        out.holds = holds;
        out.rises = rises;
        out.flow = flow;
        out.shore = shore;
        out.carry = carry;
        out.caught = caught;
        out.hits = hits;
        out.slow = slow;
        out.left = left;
        out.climbed = climbed;
        out.coasts = coasts;
        out.fresh = fresh;
        out.bumps = bumps;
        out.late = late;
        out.times = times;
        out.press = press;
        out.anchor = anchor;
        return out;
    }

    HopNode after(HopNode other) {
        HopNode out = other == null ? this : new HopNode(other, ground ? Kind.LAND : rung != null ? Kind.SLIDE : Kind.FLY, y, vy, ground, pad, rung, shade);
        out.scene = scene;
        out.caught = caught;
        out.hits = hits;
        out.slow = slow;
        out.home = out.home();
        return out;
    }

    int place() {
        return ground && pad != null ? pad.id : rung != null ? rung.id : flow != null ? HopWater.PLACE : HopPad.NONE;
    }

    HopNode root() {
        return root;
    }

    boolean steps(HopNode next) {
        return ground && next.ground && next.kind == Kind.LAND && next.y == y && !next.hits;
    }

    boolean repeats(HopNode next) {
        return steps(next) || kind == Kind.HANG && next.kind == Kind.HANG && next.y == y && next.rung == rung;
    }

    HopNode home() {
        boolean touches = ground && pad != null || rung != null || flow != null;
        return before == null || touches && place() != before.home.place() ? this : before.home;
    }

    boolean hung() {
        for (HopNode at = this; at != null && at != home; at = at.before) {
            if (at.caught) {
                return true;
            }
        }
        return false;
    }

    boolean stays() {
        return rung != null && before != null && before.rung != null && before.rung.id == rung.id;
    }

    private boolean drifts() {
        for (HopNode at = this; at != null && (at.flow != null || !at.ground && at.rung == null); at = at.before) {
            if (at.flow != null) {
                return true;
            }
        }
        return false;
    }

    State state() {
        return new State(this);
    }

    static final class State {

        private final long high;
        private final long fast;
        private final int flags;
        private final int tick;
        private final Object pad;
        private final Object rung;
        private final Object left;
        private final Object scene;
        private final Object anchor;
        private final int hash;

        private State(HopNode of) {
            boolean drifts = of.drifts();
            tick = of.tick;
            high = drifts ? Math.round(of.y * 4) : Float.floatToIntBits((float) of.y);
            fast = drifts ? Math.round(of.vy * 5) : Float.floatToIntBits((float) of.vy);
            flags = (drifts ? 1 : 0) | (of.ground ? 2 : 0) | (of.hits ? 4 : 0) | (of.slow ? 8 : 0) | (of.caught ? 16 : 0) | (of.climbed ? 32 : 0) | (of.coasts ? 64 : 0) | (of.ends ? 128 : 0);
            pad = of.pad;
            rung = of.rung;
            left = of.left;
            scene = of.before == null ? null : of.before.scene;
            anchor = of.root == null ? null : of.root.anchor;
            long mixed = (((high * 31 + fast) * 31 + flags) * 31 + tick) * 31 + (of.pad == null ? 0 : of.pad.id);
            mixed = (mixed * 31 + (of.rung == null ? 0 : of.rung.id)) * 0x9E3779B97F4A7C15L;
            hash = (int) (mixed >>> 32);
        }

        @Override
        public int hashCode() {
            return hash;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof State)) {
                return false;
            }
            State to = (State) other;
            return hash == to.hash && high == to.high && fast == to.fast && flags == to.flags && tick == to.tick && pad == to.pad && rung == to.rung && left == to.left && scene == to.scene && anchor == to.anchor;
        }
    }

    int tight() {
        int out = 0;
        for (HopNode at = this; at != null; at = at.before) {
            out += at.tight + (at.press == null ? 0 : at.press.late());
        }
        return out;
    }

    boolean isShut() {
        for (HopNode at = this; at != null; at = at.before) {
            if (at.shut) {
                return true;
            }
        }
        return false;
    }

    HopNode[] line() {
        HopNode[] out = new HopNode[tick + 1];
        for (HopNode at = this; at != null; at = at.before) {
            out[at.tick] = at;
        }
        return out;
    }

    String text() {
        StringBuilder out = new StringBuilder();
        for (HopNode at : line()) {
            out.append(at.kind.name().charAt(at.kind == Kind.PRESS ? 1 : 0));
        }
        return out.toString();
    }
}
