package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class StepGround {

    private static final double ON = 0.01;

    private static final class Top {
        private final StepLand.Node node;
        private final AABB pad;

        private Top(StepLand.Node node, AABB pad) {
            this.node = node;
            this.pad = pad;
        }

        private boolean holds(FastPlayer p) {
            return Math.abs(p.posY - pad.min.y) < ON && p.posX >= pad.min.x && p.posX <= pad.max.x && p.posZ >= pad.min.z && p.posZ <= pad.max.z;
        }
    }

    private static final class Pool {
        private final StepLand.Node node;
        private final HopGoal goal;

        private Pool(StepLand.Node node, HopGoal goal) {
            this.node = node;
            this.goal = goal;
        }
    }

    private final Map<Long, List<Top>> tops = new HashMap<Long, List<Top>>();
    private final Map<Long, StepLand.Node> rungs = new HashMap<Long, StepLand.Node>();
    private final Map<Long, List<Pool>> pools = new HashMap<Long, List<Pool>>();
    private final RouteGoal[] goals;

    StepGround(StepLand map, boolean all) {
        goals = new RouteGoal[map.nodes.size()];
        for (StepLand.Node node : map.nodes) {
            if (!node.near && !all) {
                continue;
            }
            if (node.stands()) {
                add(new Top(node, StepGoals.on(node).region()));
            } else if (node.boosts() || node.dips()) {
                add(new Pool(node, node.dips() ? StepTrial.dip(goal(node), node) : StepTrial.boost(node)));
            } else if (node.hangs()) {
                rungs.put(cell((int) Math.floor(node.x), (int) node.height, (int) Math.floor(node.z)), node);
            }
        }
    }

    RouteGoal goal(StepLand.Node node) {
        if (goals[node.id] == null && (node.stands() || node.dips())) {
            goals[node.id] = StepGoals.on(node);
        }
        return goals[node.id];
    }

    private void add(Top top) {
        AABB pad = top.pad;
        for (int x = (int) Math.floor(pad.min.x); x <= pad.max.x; x++) {
            for (int z = (int) Math.floor(pad.min.z); z <= pad.max.z; z++) {
                tops.computeIfAbsent(cell(x, 0, z), k -> new ArrayList<Top>()).add(top);
            }
        }
    }

    private void add(Pool pool) {
        double[] box = pool.goal.box();
        for (int x = (int) Math.floor(box[0]); x <= box[1]; x++) {
            for (int z = (int) Math.floor(box[2]); z <= box[3]; z++) {
                pools.computeIfAbsent(cell(x, 0, z), k -> new ArrayList<Pool>()).add(pool);
            }
        }
    }

    StepLand.Node touched(FastPlayer before, FastPlayer p, FastWorld world) {
        StepLand.Node node = under(p, world);
        if (node != null || !p.onGround) {
            return node;
        }
        FastPlayer landing = p.copy();
        landing.posX = before.posX;
        landing.posZ = before.posZ;
        return under(landing, world);
    }

    StepLand.Node under(FastPlayer p, FastWorld world) {
        int x = (int) Math.floor(p.posX);
        int z = (int) Math.floor(p.posZ);
        if (!p.onGround) {
            return StepWorlds.climbs(p, world) ? rungs.get(cell(x, (int) Math.floor(p.posY), z)) : pool(p);
        }
        List<Top> near = tops.get(cell(x, 0, z));
        if (near == null) {
            return null;
        }
        double[] at = null;
        StepLand.Node out = null;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < near.size(); i++) {
            Top top = near.get(i);
            if (!top.holds(p) || p.motionY > 0.0 && !top.node.slime || top.node.rects.length == 0) {
                continue;
            }
            if (out == null) {
                out = top.node;
                continue;
            }
            if (at == null) {
                at = new double[]{p.posX, p.posX, p.posZ, p.posZ};
                least = gap(out.rects, at);
            }
            double off = gap(top.node.rects, at);
            if (off < least) {
                least = off;
                out = top.node;
            }
        }
        return out;
    }

    private static double gap(double[][] rects, double[] at) {
        double out = Double.MAX_VALUE;
        for (double[] rect : rects) {
            out = Math.min(out, HopRects.gap(rect, at));
        }
        return out;
    }

    private StepLand.Node pool(FastPlayer p) {
        List<Pool> near = pools.get(cell((int) Math.floor(p.posX), 0, (int) Math.floor(p.posZ)));
        if (near == null) {
            return null;
        }
        StepLand.Node out = null;
        double least = Double.MAX_VALUE;
        for (int i = 0; i < near.size(); i++) {
            StepLand.Node pool = near.get(i).node;
            double off = Math.abs(pool.x - p.posX) + Math.abs(pool.z - p.posZ);
            if (off < least && (!pool.dips() || out == null) && near.get(i).goal.holds(p)) {
                least = off;
                out = pool;
            }
        }
        return out;
    }

    static long cell(int x, int y, int z) {
        return (long) (x & 0xFFFFFF) << 34 | (long) (z & 0xFFFFFF) << 10 | y & 0x3FF;
    }
}
