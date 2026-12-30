package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

final class LineLegs {

    private static final double FASTEST = 0.36;
    private static final double PAST = 0.91;
    private static final double HANGS = -0.0784000015258789;
    private static final double DEEPEST = 12.0;
    private static final int MOST_AIR = 45;
    private static final int LONGEST = 100;
    private static final int MOST_ALIKE = 3;
    private static final int MOST_PRESSES = 2;
    private static final int MOST_WALL = 14;
    private static final int MOST_NODES = 12_000;
    private static final int MOST_TICKS = 1;
    private static final int MANY = 99;
    private static final int MOST_WIDE = 60;
    private static final double THIN = 0.01;

    static final class Spot {
        final HopNode end;
        final HopTail tail;

        Spot(HopNode end, HopTail tail) {
            this.end = end;
            this.tail = tail;
        }
    }

    private final HopScene scene;
    private final FastPlayer like;
    int grown;

    static double fastest(FastPlayer p) {
        return FASTEST * (1.0 + 0.2 * p.speed);
    }

    LineLegs(HopScene scene, FastPlayer like) {
        this.scene = scene;
        this.like = like;
    }

    private static double[] middle(HopPad pad) {
        double[] best = pad.tops[0];
        return new double[]{(best[0] + best[1]) / 2.0, (best[2] + best[3]) / 2.0};
    }

    List<Spot> from(HopPad pad, boolean hits, double up, int most) {
        FastPlayer q = like.copy();
        double[] at = middle(pad);
        q.posX = at[0];
        q.posZ = at[1];
        q.posY = pad.height;
        q.motionX = q.motionZ = 0.0;
        q.motionY = up > 0.0 ? up : HANGS;
        q.onGround = true;
        q.collidedHorizontally = hits;
        q.jumpTicks = 0;
        q.inWeb = false;
        q = LinePlans.runs(q);
        HopTree tree = new HopTree(HopGoal.NOWHERE, q);
        HopNode start = tree.root(scene);
        double[] hull = HopRects.hull(pad.rects());
        double fastest = fastest(like);
        double past = fastest / PAST;
        HopNode root = start.copy(new HopShade(new double[]{hull[0] - past, hull[1] + past, hull[2] - past, hull[3] + past}, fastest));
        root.into = pad.rects();
        root.home = root;
        root.scene = scene;
        Map<Object, HopNode> landed = new LinkedHashMap<Object, HopNode>();
        List<HopNode> now = Collections.singletonList(root);
        grown = 0;
        for (int tick = 1; tick <= LONGEST && !now.isEmpty() && grown < MOST_NODES; tick++) {
            Map<Object, List<HopNode>> next = new HashMap<Object, List<HopNode>>();
            for (HopNode node : now) {
                grown++;
                tree.grow(node, scene, child -> {
                    if (child.kind == HopNode.Kind.SWIM || child.caught || child.kind == HopNode.Kind.HANG || child.y < pad.height - DEEPEST) {
                        return;
                    }
                    if (node.rung != null && child.rung != null && turns(node, child) > 1 || waits(child, node)) {
                        return;
                    }
                    if (child.tick > MOST_AIR && child.tick - rungs(child) > MOST_AIR) {
                        return;
                    }
                    child.bumps = most == 0 ? MANY : 0;
                    child.home = child.home();
                    int presses = presses(child);
                    if (presses > most) {
                        return;
                    }
                    boolean stays = child.ground && child.pad != null && child.pad.id == pad.id && node.ground;
                    if (child.ground && !stays) {
                        lands(landed, child, presses);
                        return;
                    }
                    if (stays && child.tick > MOST_TICKS) {
                        return;
                    }
                    List<HopNode> all = next.computeIfAbsent(like(child), key -> new ArrayList<HopNode>());
                    if (all.stream().noneMatch(one -> Arrays.equals(one.shade.box(), child.shade.box()))) {
                        all.add(child);
                    }
                });
            }
            now = new ArrayList<HopNode>();
            int alike = next.size() > MOST_WIDE ? 1 : MOST_ALIKE;
            for (List<HopNode> all : next.values()) {
                all.sort(Comparator.comparingDouble(one -> -area(one.shade.box())));
                now.addAll(all.subList(0, Math.min(rungs(all.get(0)) == 0 ? MOST_ALIKE : alike, all.size())));
            }
        }
        List<Spot> out = new ArrayList<Spot>();
        for (HopNode end : landed.values()) {
            HopNode last = end.copy(end.shade);
            last.ends = true;
            double[] box = HopRects.hull(end.pad.tops);
            HopGoal goal = HopGoal.stand(box[0], box[1], box[2], box[3], end.y);
            out.add(new Spot(end, new HopTail(q, last.line(), goal, new ConcurrentHashMap<Long, Double>())));
        }
        return out;
    }

    private static void lands(Map<Object, HopNode> landed, HopNode child, int presses) {
        int leaves = 0;
        StringBuilder text = new StringBuilder();
        HopNode was = null;
        for (HopNode at : child.line()) {
            leaves += at.ground ? 1 : 0;
            boolean same = was != null && was.kind == at.kind && was.side == at.side;
            if (at.kind == HopNode.Kind.PRESS && !same) {
                text.append(at.side).append('@').append(Math.round(at.wall * 100)).append('t').append(at.tick / 3).append(' ');
            } else if (at.kind != HopNode.Kind.PRESS && at.kind != HopNode.Kind.FLY) {
                text.append(at.kind.ordinal()).append(same || at.side < 0 ? "" : "@" + at.side).append(corner(at)).append(' ');
            }
            was = at;
        }
        Object key = Arrays.<Object>asList(child.pad.id, child.hits, child.tick, text.toString());
        HopNode old = landed.get(key);
        if (old == null || area(child.shade.box()) > area(old.shade.box())) {
            landed.put(key, child);
        }
    }

    private static String corner(HopNode at) {
        return at.kind != HopNode.Kind.EDGE ? "" : "e" + Arrays.deepHashCode(at.over);
    }

    private static Object like(HopNode at) {
        HopNode off = at;
        while (off.before != null && !off.before.ground) {
            off = off.before;
        }
        StringBuilder walls = new StringBuilder();
        HopNode was = null;
        for (HopNode one : at.line()) {
            if (one.rung != null) {
                walls.setLength(0);
                was = one;
                continue;
            }
            if (one.side >= 0 && (was == null || was.side != one.side)) {
                walls.append(one.side).append('@').append(Math.round(one.wall * 100)).append('t').append(one.tick / 3).append(' ');
            }
            walls.append(corner(one));
            was = one;
        }
        return Arrays.<Object>asList(at.kind == HopNode.Kind.PRESS, at.side, at.y, at.vy, at.ground, at.rung == null ? -1 : at.rung.id, at.pad == null ? -1 : at.pad.id, at.hits, at.slow, at.rung == null ? off.tick : 0, walls.toString());
    }

    private static int rungs(HopNode end) {
        int out = 0;
        for (HopNode at = end; at != null; at = at.before) {
            out += at.rung != null ? 1 : 0;
        }
        return out;
    }

    private static int presses(HopNode end) {
        int out = 0;
        int length = 0;
        for (HopNode at = end; at != null; at = at.before) {
            boolean on = at.kind == HopNode.Kind.PRESS;
            length += on ? 1 : 0;
            out += on && (at.before == null || at.before.kind != HopNode.Kind.PRESS || at.before.side != at.side) ? 1 : 0;
        }
        return length > MOST_WALL ? MOST_PRESSES + 1 : out;
    }

    private static int order(HopNode node) {
        return node.kind == HopNode.Kind.SLIDE ? 0 : node.kind == HopNode.Kind.CLIMB ? 1 : 2;
    }

    private static int turns(HopNode node, HopNode child) {
        int out = order(child) < order(node) ? 1 : 0;
        for (HopNode at = node; at.before != null && at.before.rung != null; at = at.before) {
            out += order(at) < order(at.before) ? 1 : 0;
            out += at.kind == HopNode.Kind.CLIMB && at.before.kind == HopNode.Kind.SLIDE && out > 0 ? 2 : 0;
        }
        return out + (child.kind == HopNode.Kind.CLIMB && node.kind == HopNode.Kind.SLIDE && out > 0 ? 2 : 0);
    }

    private static boolean waits(HopNode child, HopNode node) {
        return node.kind == HopNode.Kind.SLIDE && child.kind == HopNode.Kind.SLIDE && node.vy <= 0.0 && node.before != null && node.before.kind == HopNode.Kind.SLIDE;
    }

    private static double area(double[] box) {
        return (THIN + box[1] - box[0]) * (THIN + box[3] - box[2]);
    }
}
