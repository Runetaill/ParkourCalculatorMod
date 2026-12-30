package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRest;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RowsJoined;
import de.legoshi.parkourcalc.core.route.model.RowsReturn;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

final class WayEnds {

    private static final int MOST_TURNS = 20;
    private static final long REST_NANOS = 100_000_000L;

    private final HopScenes scenes;
    private final FastWorld world;
    private final RouteGoal goal;
    private final StepWays.Way way;
    private final int[] keys;
    private final float[] yaws;
    private final FastPlayer[] states;
    private final FastWorld[] worlds;
    private final Map<Integer, HopRest> rests = new HashMap<Integer, HopRest>();
    private final Map<Integer, Integer> turns = new HashMap<Integer, Integer>();

    WayEnds(HopScenes scenes, FastWorld world, RouteGoal goal, StepWays.Way way) {
        this.scenes = scenes;
        this.world = world;
        this.goal = goal;
        this.way = way;
        StepWays.Way behind = way.behind;
        keys = behind == null ? way.keys : StepShortcuts.joined(way.keys, behind.keys);
        yaws = behind == null ? way.yaws : StepShortcuts.joined(way.yaws, behind.yaws);
        states = Arrays.copyOf(way.states, keys.length + 1);
        worlds = new FastWorld[states.length];
        Arrays.fill(worlds, world);
        if (behind != null) {
            System.arraycopy(behind.states, 1, states, way.keys.length + 1, behind.keys.length);
            System.arraycopy(way.behindWorlds, 0, worlds, way.keys.length, behind.keys.length);
            worlds[keys.length] = worlds[keys.length - 1];
        }
    }

    boolean rejoins(StepArrival landing, int at, BooleanSupplier over, RouteEngine.Found found) {
        if (!way.states[at].onGround) {
            return false;
        }
        if (returns(landing, at, over, found)) {
            return true;
        }
        HopRest rest = turn(at, at - landing.tick);
        if (rest == null) {
            return false;
        }
        FastPlayer from = landing.before.player;
        StepClock clock = StepClock.after(REST_NANOS);
        boolean[] taken = {false};
        rest.joins(states(from, landing.keys, landing.yaws), () -> clock.over() || over.getAsBoolean(), (keys, yaws, rejoined) -> {
            int then = at + rejoined;
            RowsReturn.Result on = null;
            if (then < way.keys.length) {
                FastPlayer p = states(from, keys, yaws)[keys.length];
                on = p.isLevelWith(way.states[then]) ? after(p, then, over) : null;
                if (on == null || on.keys == null) {
                    return false;
                }
            }
            RowsJoined head = RowsJoined.after(landing.before.allKeys(), landing.before.allYaws(), keys, yaws);
            taken[0] = takes(then, head.keys, head.yaws, on, found);
            return taken[0];
        });
        return taken[0];
    }

    boolean returns(StepArrival landing, int at, BooleanSupplier over, RouteEngine.Found found) {
        FastPlayer known = way.states[at];
        RowsReturn.Result back = known.onGround && landing.player.onGround && known.isLevelWith(landing.player) ? after(landing.player, at, over) : null;
        return back != null && back.keys != null && takes(at, landing.allKeys(), landing.allYaws(), back, found);
    }

    private synchronized HopRest turn(int at, int lead) {
        if (turns.merge(at * way.states.length + lead, 1, Integer::sum) > MOST_TURNS) {
            return null;
        }
        return rests.computeIfAbsent(at, from -> new HopRest(scenes, world, way.states, from, goal));
    }

    private FastPlayer[] states(FastPlayer from, int[] keys, float[] yaws) {
        return ModelReplay.states(new FastWorld[]{world}, 0, from, keys, yaws);
    }

    private RowsReturn.Result after(FastPlayer from, int at, BooleanSupplier over) {
        return RowsReturn.after(Arrays.copyOfRange(worlds, at, worlds.length), from, keys, yaws, states, at, over);
    }

    private boolean takes(int at, int[] headKeys, float[] headYaws, RowsReturn.Result back, RouteEngine.Found found) {
        RowsJoined all = RowsJoined.within(keys, yaws, 0, at, headKeys, headYaws, back);
        int size = all.keys.length - (keys.length - way.keys.length);
        return found.take(Arrays.copyOf(all.keys, size), Arrays.copyOf(all.yaws, size));
    }
}
