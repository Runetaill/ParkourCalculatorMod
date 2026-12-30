package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.List;

final class HopWalls {

    static final int HERE = 0;
    static final int ACROSS = 1;
    static final int AFTER = 2;
    static final int THERE = 3;
    private static final double WIDE = 0.1;
    private static final HopWalls NONE = new HopWalls(new double[0][], new int[0]);

    final double[][] rects;
    final int[] kinds;

    private HopWalls(double[][] rects, int[] kinds) {
        this.rects = rects;
        this.kinds = kinds;
    }

    static HopWalls of(HopNode node, HopNode next) {
        List<double[]> rects = new ArrayList<double[]>();
        List<Integer> kinds = new ArrayList<Integer>();
        HopScene scene = node.scene;
        double[] here = node.shade.box();
        double[] there = next.shade.box();
        double[] across = {there[0], there[1], here[2], here[3]};
        if (next.flow == null) {
            add(rects, kinds, scene.water.at(node.y), here, HERE);
            if (next.rung == null) {
                add(rects, kinds, scene.cells(node.y), here, HERE);
            }
            if (!next.clamps && node.before != null) {
                add(rects, kinds, scene.ladders(node.y), here, HERE);
            }
        }
        if (node.y != next.y) {
            add(rects, kinds, scene.near(Math.min(node.y, next.y), Math.max(node.y, next.y) + HopScene.TALL, here, WIDE), here, HERE);
        }
        boolean steps = isSteppedOver(node, next);
        double feet = steps ? next.y + MovementRules.STEP_HEIGHT : next.y;
        if ((next.side < 0 || !scene.world.rules().longAxisFirst) && next.kind != HopNode.Kind.EDGE) {
            add(rects, kinds, scene.near(feet, next.y + HopScene.TALL, across, WIDE), across, ACROSS);
            if (steps) {
                add(rects, kinds, roofed(scene, next.y, across), across, ACROSS);
            }
        }
        add(rects, kinds, scene.near(feet, next.y + HopScene.TALL, there, WIDE), there, AFTER);
        if (steps) {
            add(rects, kinds, roofed(scene, next.y, there), there, AFTER);
            add(rects, kinds, scene.near(next.y, next.y + HopScene.TALL, there, WIDE), there, THERE);
        }
        if (!next.caught) {
            add(rects, kinds, scene.webs(next.y), there, THERE);
        }
        if (rects.isEmpty()) {
            return NONE;
        }
        int[] of = new int[kinds.size()];
        for (int k = 0; k < of.length; k++) {
            of[k] = kinds.get(k);
        }
        return new HopWalls(rects.toArray(new double[0][]), of);
    }

    private static boolean isSteppedOver(HopNode node, HopNode next) {
        return node.ground && next.ground && next.y == node.y && !next.hits && (next.kind == HopNode.Kind.LAND || next.kind == HopNode.Kind.STEP) && !node.scene.world.rules().longAxisFirst;
    }

    private static double[][] roofed(HopScene scene, double y, double[] box) {
        double head = y + HopScene.TALL;
        double[][] roofs = scene.near(head, head + MovementRules.STEP_HEIGHT, box, WIDE);
        List<double[]> out = new ArrayList<double[]>();
        for (double[] low : roofs.length == 0 ? roofs : scene.near(y, y + MovementRules.STEP_HEIGHT, box, WIDE)) {
            for (double[] roof : roofs) {
                double[] both = {Math.max(low[0], roof[0]), Math.min(low[1], roof[1]), Math.max(low[2], roof[2]), Math.min(low[3], roof[3])};
                if (both[0] < both[1] && both[2] < both[3]) {
                    out.add(both);
                }
            }
        }
        return out.toArray(new double[0][]);
    }

    private static void add(List<double[]> rects, List<Integer> kinds, double[][] all, double[] box, int kind) {
        for (double[] r : all) {
            if (r[0] < box[1] + WIDE && r[1] > box[0] - WIDE && r[2] < box[3] + WIDE && r[3] > box[2] - WIDE) {
                rects.add(r);
                kinds.add(kind);
            }
        }
    }
}
