package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.Arrays;
import java.util.function.BooleanSupplier;

public final class HopRest {

    public interface Taken {
        boolean take(int[] keys, float[] yaws, int rejoined);
    }

    private static final int MOST = 50;
    private static final int LONGEST = 90;
    private static final double NEAR = 0.05;
    private static final double HELD = 0.005;
    private static final double CLOSE = 2.0e-4;
    private static final long MOST_SOLVES = 300L;

    private final FastWorld world;
    private final FastPlayer[] states;
    private final int within;
    private final HopGoal goal;
    private HopTail tail;
    private volatile HopTail close;
    private boolean built;

    public HopRest(FastWorld world, FastPlayer[] way, int from, RouteGoal goal) {
        this.world = world;
        states = still(Arrays.copyOfRange(way, from, Math.min(way.length, from + LONGEST + 1)));
        within = Math.min(MOST, states.length - 1);
        this.goal = goal != null && from + within == way.length - 1 ? RouteHops.goal(goal, states[within]) : null;
    }

    public boolean joins(FastPlayer[] played, BooleanSupplier stopped, Taken taken) {
        FastPlayer[] line = still(played);
        HopTail known = HopTail.of(world, line, around(line[line.length - 1]), stopped);
        return known.works() && joins(known.end(), line[0], stopped, taken);
    }

    boolean joins(HopNode node, FastPlayer start, BooleanSupplier stopped, Taken taken) {
        HopTail rest = tail(stopped);
        boolean[] landed = {false};
        if (rest == null || joins(rest, node, start, stopped, taken, landed)) {
            return rest != null;
        }
        HopTail closer = landed[0] && close != null && !stopped.getAsBoolean() ? close : null;
        return closer != null && joins(closer, node, start, stopped, taken, landed);
    }

    private boolean joins(HopTail rest, HopNode node, FastPlayer start, BooleanSupplier stopped, Taken taken, boolean[] landed) {
        HopNode full = rest.after(like(node), 0);
        if (full == null) {
            return false;
        }
        HopPath path = new HopPath(start, rest.goal, stopped);
        path.cap = MOST_SOLVES;
        if (!path.opens(full, null) || stopped.getAsBoolean()) {
            return false;
        }
        boolean[] out = {false};
        path.opens(full, (keys, yaws, end) -> {
            landed[0] = true;
            out[0] |= keys.length == full.tick && taken.take(keys, yaws, full.tick - node.tick);
        });
        return out[0];
    }

    private HopNode like(HopNode node) {
        HopNode out = node.copy(node.shade);
        out.sides = node.sides;
        out.slow = node.ground ? HopTree.isSlow(states[0]) : node.slow;
        return out;
    }

    private synchronized HopTail tail(BooleanSupplier stopped) {
        if (!built && tail == null && goal != null) {
            HopTail line = HopTail.of(world, Arrays.copyOf(states, within + 1), goal, stopped);
            tail = line.works() ? line : null;
        }
        int to = built ? 0 : landing(within) == 0 ? later() : landing(within);
        while (to > 0 && tail == null && !stopped.getAsBoolean()) {
            FastPlayer[] part = Arrays.copyOf(states, to + 1);
            HopTail line = HopTail.of(world, part, around(states[to]), stopped);
            close = line.works() ? line.pinned(part, CLOSE) : null;
            tail = line.works() ? line.pinned(part, HELD) : null;
            to = landing(line.works() ? to - 1 : Math.min(to, line.stuck()) - 1);
        }
        built |= tail != null || !stopped.getAsBoolean();
        return tail;
    }

    private int landing(int most) {
        int at = most;
        while (at > 0 && !lands(at)) {
            at--;
        }
        return Math.max(0, at);
    }

    private int later() {
        int at = within + 1;
        while (at < states.length && !lands(at)) {
            at++;
        }
        return at < states.length ? at : 0;
    }

    private boolean lands(int at) {
        return states[at].onGround && !states[at - 1].onGround;
    }

    private static HopGoal around(FastPlayer p) {
        return HopGoal.stand(p.posX - NEAR, p.posX + NEAR, p.posZ - NEAR, p.posZ + NEAR, p.posY);
    }

    private static FastPlayer[] still(FastPlayer[] states) {
        FastPlayer[] out = new FastPlayer[states.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = states[i].copy();
            out[i].follows = false;
        }
        return out;
    }
}
