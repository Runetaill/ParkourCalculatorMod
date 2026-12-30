package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopCarry;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;

final class StepRoadLine {

    private static final double[] STAYS = {2.0, 4.0, 1.0};
    private static final long FIRST_NANOS = 250_000_000L;
    private static final long NEARER_NANOS = 100_000_000L;
    private static final int HALVES = 4;
    private static final int WIDTH = 3;
    private static final int MOST_SKIPS = 1;
    private static final double CLOSE = 0.1;
    private static final double SPEED = 8.0;
    private static final double LATER = 0.5;
    private static final double SPRING = 2.0;
    private static final double GRIP = 0.546;
    private static final int MOST_TICKS = 70;

    private final HopScenes scenes;
    private final FastWorld world;
    private final List<StepMap.Step> line;
    private final BooleanSupplier over;

    private final int haste;
    private final int kept;

    StepRoadLine(HopScenes scenes, FastWorld world, List<StepMap.Step> line, BooleanSupplier over) {
        this(scenes, world, line, 1, -1, over);
    }

    StepRoadLine(HopScenes scenes, FastWorld world, List<StepMap.Step> line, int haste, int kept, BooleanSupplier over) {
        this.haste = haste;
        this.kept = kept;
        this.scenes = scenes;
        this.world = world;
        this.line = line;
        this.over = over;
    }

    StepArrival lands(StepArrival from) {
        return lands(from, 0);
    }

    private StepArrival lands(StepArrival from, int leg) {
        if (leg == line.size()) {
            return stays(world, from) ? from : null;
        }
        StepArrival out = null;
        for (int to = leg; to < line.size() && out == null && (to == leg || skips(to - 1)) && to - leg <= MOST_SKIPS; to++) {
            for (StepArrival at : best(to, arrivals(from, to))) {
                out = out != null || over.getAsBoolean() ? out : lands(at, to + 1);
            }
        }
        return out;
    }

    private boolean skips(int leg) {
        return leg != kept && line.get(leg).to.stands() && !line.get(leg).to.slime;
    }

    private List<StepArrival> arrivals(StepArrival from, int leg) {
        StepMap.Step step = line.get(leg);
        HopGoal goal = StepAsks.goal(step.to);
        if (StepBounces.springs(step.to)) {
            goal = goal.rising(StepScout.STRONG * StepScout.bounces(step, from.player.motionY));
        }
        List<StepArrival> out = new ArrayList<StepArrival>();
        StepArrival first = asks(from, step, goal, FIRST_NANOS / haste);
        if (first == null) {
            return out;
        }
        out.add(first);
        if (leg == line.size() - 1 && !stays(world, first)) {
            return stays(from, step, goal, first);
        }
        for (int on = leg + 1; (step.to.stands() || step.to.hangs()) && on < Math.min(line.size(), leg + 3); on++) {
            nearer(from, leg, on, goal, first, out);
        }
        return out;
    }

    static boolean stays(FastWorld world, StepArrival at) {
        return !at.node.hangs() || StepWorlds.holds(new FastWorld[]{world}, at.player);
    }

    private List<StepArrival> stays(StepArrival from, StepMap.Step step, HopGoal goal, StepArrival first) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        for (double far : STAYS) {
            HopCarry carry = new HopCarry(far, 0.0, step.to.region, first.player.motionX < 0.0, first.player.motionZ < 0.0);
            StepArrival at = out.isEmpty() ? asks(from, step, goal.carrying(carry), NEARER_NANOS) : null;
            if (at != null && stays(world, at)) {
                out.add(at);
            }
        }
        return out;
    }

    private void nearer(StepArrival from, int leg, int on, HopGoal goal, StepArrival first, List<StepArrival> out) {
        double far = far(leg + 1, on);
        double[] pad = line.get(on).to.region;
        FastPlayer best = first.player;
        double least = 0.0;
        double most = gap(best, far, pad);
        for (int i = 0; i < HALVES && most - least > CLOSE && !over.getAsBoolean(); i++) {
            double wants = (least + most) / 2.0;
            HopCarry carry = new HopCarry(far, wants, pad, best.posX < (pad[0] + pad[1]) / 2.0, best.posZ < (pad[2] + pad[3]) / 2.0);
            StepArrival at = asks(from, line.get(leg), goal.carrying(carry), NEARER_NANOS / haste);
            if (at == null) {
                least = wants;
                continue;
            }
            best = at.player;
            most = Math.min(wants, gap(best, far, pad));
            out.add(at);
        }
    }

    private double far(int leg, int on) {
        int ticks = 0;
        for (int i = leg; i <= on; i++) {
            ticks += line.get(i).ticks;
        }
        return 1.0 + GRIP * (1.0 - Math.pow(MovementRules.AIR_DRAG, ticks)) / (1.0 - MovementRules.AIR_DRAG);
    }

    private static double gap(FastPlayer p, double far, double[] pad) {
        double x = p.posX + far * p.motionX;
        double z = p.posZ + far * p.motionZ;
        return Math.hypot(Math.max(0.0, Math.max(pad[0] - x, x - pad[1])), Math.max(0.0, Math.max(pad[2] - z, z - pad[3])));
    }

    private double worth(StepArrival at, int leg) {
        double out = StepBounces.springs(at.node) ? -SPRING * at.player.motionY : 0.0;
        for (int on = leg + 1; on < Math.min(line.size(), leg + 3); on++) {
            out += (on == leg + 1 ? 1.0 : LATER) * gap(at.player, far(leg + 1, on), line.get(on).to.region);
        }
        return out;
    }

    private List<StepArrival> best(int leg, List<StepArrival> all) {
        all.sort(Comparator.comparingDouble(at -> worth(at, leg)));
        List<StepArrival> out = new ArrayList<StepArrival>();
        for (StepArrival at : all) {
            if (out.size() < WIDTH && out.stream().noneMatch(one -> off(one.player, at.player) < CLOSE)) {
                out.add(at);
            }
        }
        return out;
    }

    private static double off(FastPlayer a, FastPlayer b) {
        return Math.abs(a.posX - b.posX) + Math.abs(a.posZ - b.posZ) + SPEED * (Math.abs(a.motionX - b.motionX) + Math.abs(a.motionY - b.motionY) + Math.abs(a.motionZ - b.motionZ));
    }

    private StepArrival asks(StepArrival from, StepMap.Step step, HopGoal goal, long nanos) {
        StepClock clock = StepClock.after(nanos);
        StepArrival[] out = {null};
        BooleanSupplier ends = () -> out[0] != null || over.getAsBoolean() || clock.over();
        HopSearch search = new HopSearch(scenes, true, new FastWorld[]{world}, from.player.copy(), goal, ends, (keys, yaws, end) -> {
            out[0] = out[0] == null ? flown(from, step.to, keys.clone(), yaws.clone()) : out[0];
            return true;
        });
        search.shorterThan(MOST_TICKS);
        search.run(ends);
        return out[0];
    }

    private StepArrival flown(StepArrival from, StepLand.Node to, int[] keys, float[] yaws) {
        FastPlayer player = from.player.copy();
        Movement189 movement = Movement189.on(world);
        for (int i = 0; i < keys.length; i++) {
            player.yaw = yaws[i];
            movement.tick(player, keys[i]);
        }
        return new StepArrival(from, to, player, keys, yaws);
    }
}
