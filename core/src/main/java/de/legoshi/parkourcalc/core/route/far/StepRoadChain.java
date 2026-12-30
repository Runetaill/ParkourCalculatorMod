package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

final class StepRoadChain {

    private static final int AHEAD = 4;
    private static final int KEPT = 2;

    private final StepGround ground;
    private final HopScenes scenes;
    private final FastWorld world;
    private final List<StepMap.Step> line;
    private final BooleanSupplier over;

    StepRoadChain(StepGround ground, HopScenes scenes, FastWorld world, List<StepMap.Step> line, BooleanSupplier over) {
        this.ground = ground;
        this.scenes = scenes;
        this.world = world;
        this.line = line;
        this.over = over;
    }

    StepArrival lands(StepArrival from) {
        StepArrival at = from;
        int leg = 0;
        while (at != null && leg < line.size()) {
            int end = Math.min(line.size(), leg + AHEAD);
            List<StepArrival> out = lands(at, line.subList(leg, end));
            int kept = end == line.size() ? out.size() : Math.min(KEPT, out.size());
            at = out.isEmpty() ? null : out.get(kept - 1);
            leg += kept;
        }
        return at;
    }

    private List<StepArrival> lands(StepArrival from, List<StepMap.Step> legs) {
        List<HopGoal> places = new ArrayList<HopGoal>();
        places.add(StepAsks.goal(from.node.stands() ? legs.get(0).edge : from.node));
        double up = from.player.motionY;
        for (StepMap.Step step : legs) {
            HopGoal goal = StepAsks.goal(step.to);
            places.add(StepBounces.springs(step.to) ? goal.rising(StepScout.STRONG * StepScout.bounces(step, up)) : goal);
            up = StepBounces.springs(step.to) ? StepScout.bounces(step, up) : 0.0;
        }
        List<StepArrival> out = new ArrayList<StepArrival>();
        HopChain.lands(scenes, world, from.player.copy(), places, over, (keys, yaws, way) -> {
            out.clear();
            out.addAll(landings(from, legs, places, keys, yaws));
            return !out.isEmpty();
        });
        return out;
    }

    private List<StepArrival> landings(StepArrival from, List<StepMap.Step> legs, List<HopGoal> places, int[] keys, float[] yaws) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        FastPlayer player = from.player.copy();
        Movement189 movement = Movement189.on(world);
        StepArrival at = from;
        int since = 0;
        for (int i = 0; i < keys.length; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
            boolean last = out.size() == legs.size() - 1;
            boolean ends = i == keys.length - 1;
            if (ends && !last) {
                return new ArrayList<StepArrival>();
            }
            StepLand.Node next = legs.get(out.size()).to;
            StepLand.Node under = ground.under(player, world);
            if (ends || !last && (under != null && under.part == next.part || places.get(out.size() + 1).reached(player, world))) {
                at = new StepArrival(at, next, player.copy(), Arrays.copyOfRange(keys, since, i + 1), Arrays.copyOfRange(yaws, since, i + 1));
                out.add(at);
                since = i + 1;
            }
        }
        return out;
    }
}
