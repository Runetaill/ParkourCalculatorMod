package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildMap;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

final class StepCard implements WildMap.Route {

    interface Taker {
        void ends(int[] keys, float[] yaws);
    }

    private static final double SPREADS = 4.0;
    private static final double EVENLY = 0.1;
    private static final double ON = 0.001;
    private static final double WITHIN = 1.0e-6;

    private final FastWorld world;
    private final FastPlayer start;
    private final GoalReach goal;
    private final IntSupplier best;
    private final BooleanSupplier over;
    private final Taker taker;

    private StepCard(FastWorld world, FastPlayer start, RouteGoal goal, IntSupplier best, BooleanSupplier over, Taker taker) {
        this.world = world;
        this.start = start.copy();
        this.goal = GoalReach.of(goal);
        this.best = best;
        this.over = over;
        this.taker = taker;
    }

    static WildMap map(FastWorld[] worlds, FastPlayer start, RouteGoal goal, StepLand land, StepMap steps, IntSupplier best, BooleanSupplier over, Taker taker) {
        if (Arrays.stream(worlds).anyMatch(one -> one != worlds[0]) || steps.left(land.start) >= StepMap.NEVER) {
            return null;
        }
        List<WildMap.Top> all = new ArrayList<WildMap.Top>();
        for (StepLand.Node node : land.nodes) {
            all.add(top(node, steps));
        }
        StepLand.Node under = new StepGround(land, true).under(start, worlds[0]);
        StepLand.Node first = under == null || steps.left(under) >= StepMap.NEVER ? land.start : under;
        return new WildMap(worlds[0], start.copy(), first.id, all, new StepCard(worlds[0], start, goal, best, over, taker));
    }

    static boolean searches(WildMap map) {
        WildCard card = map == null ? null : WildCard.of(map.world.rules());
        return card != null && card.flies(map);
    }

    private static WildMap.Top top(StepLand.Node node, StepMap map) {
        double left = map.left(node);
        boolean leads = left < StepMap.NEVER;
        WildMap.Top out = new WildMap.Top(new WildMap.Room(node.stands() ? HopRects.hull(node.rects) : node.region, node.height), leads ? left : Double.POSITIVE_INFINITY, node.stands(), node.dips(), node.aim);
        blocks(node, out.blocks);
        if (!leads) {
            return out;
        }
        List<StepMap.Step> steps = map.known(node);
        for (StepMap.Step step : steps) {
            double after = map.left(step.to);
            if (after >= StepMap.NEVER) {
                continue;
            }
            double[][] rects = step.to.rects != null && step.to.rects.length > 0 ? step.to.rects : new double[][]{step.to.region};
            double weight = Math.exp((left - step.ticks - after) / SPREADS) + EVENLY / steps.size();
            for (double[] rect : rects) {
                out.links.add(new WildMap.Link(step.to.id, new WildMap.Room(rect, step.to.height), weight / rects.length));
            }
        }
        return out;
    }

    private static void blocks(StepLand.Node node, List<int[]> out) {
        if (!node.stands()) {
            for (int down = 0; down <= (node.dips() ? node.deep : 0); down++) {
                out.add(new int[]{(int) Math.floor(node.x), (int) Math.floor(node.height) - down, (int) Math.floor(node.z)});
            }
            return;
        }
        int y = (int) Math.floor(node.height - ON);
        for (double[] rect : node.rects) {
            for (int x = (int) Math.floor(rect[0] + WITHIN); x < rect[1] - WITHIN; x++) {
                for (int z = (int) Math.floor(rect[2] + WITHIN); z < rect[3] - WITHIN; z++) {
                    out.add(new int[]{x, y, z});
                }
            }
        }
    }

    @Override
    public boolean over() {
        return over.getAsBoolean();
    }

    @Override
    public int best() {
        return best.getAsInt();
    }

    @Override
    public int ends(int[] keys, float[] yaws) {
        FastPlayer p = start.copy();
        Movement189 movement = Movement189.on(world);
        for (int t = 0; t < keys.length; t++) {
            p.yaw = yaws[t];
            movement.tick(p, keys[t]);
            if (goal.reached(p)) {
                taker.ends(Arrays.copyOf(keys, t + 1), Arrays.copyOf(yaws, t + 1));
                return t + 1;
            }
        }
        return 0;
    }
}
