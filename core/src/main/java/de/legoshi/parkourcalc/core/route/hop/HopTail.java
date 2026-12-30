package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;

public final class HopTail {

    private static final double SAME_Y = 1.0e-5;
    private static final double SAME_SPEED = 1.0e-3;
    private static final double BESIDE = 1.0e-3;
    private static final double CATCH = 3.0e-3;
    private static final double NEAR = 0.02;
    private static final double WIDER = 0.02;
    private static final double WIDE = 1.0;
    private static final double POOL = 2.0;
    private static final double PINNED = 1.0e-5;
    private static final int MOST = 24;
    private static final int[] AROUND = {4, 3, 4};

    private final HopNode[] line;
    final FastPlayer start;
    public final HopGoal goal;
    private int stuck;
    private boolean pinned;
    private final Map<Long, Double> misses;

    HopTail(FastPlayer start, HopNode[] line, HopGoal goal, Map<Long, Double> misses) {
        this.start = start;
        this.line = line;
        this.goal = goal;
        this.misses = misses;
    }

    static HopScene scene(HopScenes scenes, FastWorld world, FastPlayer[] states) {
        return scene(scenes, world, states[0], Arrays.stream(states).map(p -> new double[]{p.posX, p.posY, p.posZ}).toArray(double[][]::new));
    }

    static HopScene scene(HopScenes scenes, FastWorld world, FastPlayer first, double[][] places) {
        int[][] room = room(places);
        return scenes.around(world, room[0], room[1], first);
    }

    static HopScene apart(HopScenes scenes, FastWorld world, FastPlayer first, double[][] places) {
        int[][] room = room(places);
        return scenes.apart(world, room[0], room[1], first);
    }

    private static int[][] room(double[][] places) {
        int[] low = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
        int[] high = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
        for (double[] at : places) {
            for (int k = 0; k < 3; k++) {
                low[k] = Math.min(low[k], (int) Math.floor(at[k]) - AROUND[k]);
                high[k] = Math.max(high[k], (int) Math.ceil(at[k]) + AROUND[k]);
            }
        }
        return new int[][]{low, high};
    }

    public static HopTail of(HopScenes scenes, FastWorld world, FastPlayer[] states, HopGoal goal, BooleanSupplier over) {
        return of(scene(scenes, world, states), states, goal, over);
    }

    static HopTail of(HopScene scene, FastPlayer[] states, HopGoal goal, BooleanSupplier over) {
        return of(scene, states, goal, NEAR, over);
    }

    static HopTail of(HopScene scene, FastPlayer[] states, HopGoal goal, double near, BooleanSupplier over) {
        HopTail first = of(scene, states, goal, near, over, 1);
        return first.works() ? first : of(scene, states, goal, near, over, MOST);
    }

    private static HopTail of(HopScene scene, FastPlayer[] states, HopGoal goal, double near, BooleanSupplier over, int width) {
        FastPlayer from = states[0];
        boolean misses = near > NEAR;
        HopTree tree = new HopTree(goal, from);
        HopNode root = tree.root(scene);
        root.home = root.home();
        List<HopNode> now = Collections.singletonList(root);
        HopPath path = new HopPath(from, goal, over);
        int n = states.length - 1;
        double[][] guide = new double[2][n + 1];
        for (int i = 0; i <= n; i++) {
            guide[0][i] = states[i].posX;
            guide[1][i] = states[i].posZ;
        }
        for (int i = 0; i < n; i++) {
            FastPlayer to = states[i + 1];
            boolean last = i == n - 1;
            double wide = last && goal.swims ? Math.max(near, POOL) : near;
            double beside = misses ? wide : last && goal.climbs ? CATCH : BESIDE;
            boolean enters = goal.climbs && !goal.swims;
            double[] spot = {to.posX, to.posX, to.posZ, to.posZ};
            double[] was = {states[i].posX, states[i].posX, states[i].posZ, states[i].posZ};
            Map<List<Object>, HopNode> next = new LinkedHashMap<List<Object>, HopNode>();
            for (int pass = 0; pass < 2 * now.size() && (pass < now.size() || next.isEmpty()); pass++) {
                HopNode node = now.get(pass % now.size());
                tree.slips = pass >= now.size();
                tree.grow(node, scene, child -> {
                    if (child.ends != last && !(last && enters) || Math.abs(child.y - to.posY) > SAME_Y || Math.abs(child.vy - to.motionY) > SAME_SPEED || child.ground != to.onGround
                            || (misses ? child.hits && !to.collidedHorizontally : child.hits != to.collidedHorizontally) || HopRects.gap(child.shade.box(), spot) > beside || isOff(child.over, was, misses ? wide : BESIDE) || isOff(child.into, spot, beside)) {
                        return;
                    }
                    child.bumps = 0;
                    child.home = child.home();
                    List<Object> key = new ArrayList<Object>(Collections.singletonList(child.state()));
                    key.add(System.identityHashCode(child.before));
                    key.addAll(sign(child));
                    next.putIfAbsent(key, child);
                });
            }
            tree.slips = false;
            List<HopNode> close = new ArrayList<HopNode>(next.values());
            for (HopNode node : close.isEmpty() && !misses ? now : Collections.<HopNode>emptyList()) {
                tree.grow(node, scene, child -> {
                    if (close.isEmpty() && (child.ends == last || last && enters) && Math.abs(child.y - to.posY) < SAME_Y && Math.abs(child.vy - to.motionY) < SAME_SPEED && child.ground == to.onGround && !isOff(child.over, was, BESIDE)) {
                        HopNode held = held(child, states[node.tick], to);
                        if (held != null) {
                            held.bumps = 0;
                            held.home = held.home();
                            close.add(held);
                        }
                    }
                });
            }
            List<HopNode> open = close;
            for (HopNode node : last ? open : Collections.<HopNode>emptyList()) {
                node.into = node.ends ? node.into : HopRects.meet(node.into == null ? new double[][]{goal.box} : node.into, new double[]{goal.box[0] - CATCH, goal.box[1] + CATCH, goal.box[2] - CATCH, goal.box[3] + CATCH});
                node.ends = true;
            }
            if (open.isEmpty()) {
                HopTail out = new HopTail(from, null, goal, null);
                out.stuck = i + 1;
                return out;
            }
            open.sort(Comparator.comparingInt((HopNode node) -> node.late).thenComparingInt(node -> node.odd));
            if (width == 1 && !last) {
                open = open.subList(0, 1);
            } else if (open.size() > width || last) {
                List<HopNode> kept = new ArrayList<HopNode>();
                List<HopNode> nearly = new ArrayList<HopNode>();
                int most = last ? 1 : width / 2;
                for (int pass = 0; pass < 2 && kept.isEmpty(); pass++) {
                    path.guide = pass == 0 ? guide : null;
                    for (HopNode node : open) {
                        if (kept.size() < most && path.opens(node, null)) {
                            kept.add(node);
                        } else if (kept.size() < most && path.miss < near) {
                            nearly.add(node);
                        }
                    }
                    kept.addAll(nearly.subList(0, Math.min(nearly.size(), most - kept.size())));
                }
                if (kept.isEmpty()) {
                    HopTail out = new HopTail(from, null, goal, null);
                    out.stuck = i + 1;
                    return out;
                }
                open = kept;
            }
            now = open;
        }
        return new HopTail(from, now.get(0).line(), goal, new ConcurrentHashMap<Long, Double>());
    }

    private static boolean isOff(double[][] rects, double[] spot, double beside) {
        return rects != null && Arrays.stream(rects).noneMatch(rect -> HopRects.gap(rect, spot) <= beside);
    }

    private static HopNode held(HopNode like, FastPlayer was, FastPlayer to) {
        double[] spot = {to.posX, to.posX, to.posZ, to.posZ};
        boolean x = to.motionX == 0.0;
        boolean z = to.motionZ == 0.0;
        if (!to.collidedHorizontally || !x && !z) {
            return to.collidedHorizontally == like.hits && HopRects.gap(like.shade.box(), spot) <= WIDER ? like : null;
        }
        double turned = Math.toRadians(to.yaw);
        z = z && (!x || Math.abs(Math.cos(turned)) > Math.abs(Math.sin(turned)));
        int axis = z ? 1 : 0;
        double wall = z ? to.posZ : to.posX;
        double way = z ? to.posZ - was.posZ : to.posX - was.posX;
        double push = z ? Math.cos(Math.toRadians(to.yaw)) : -Math.sin(Math.toRadians(to.yaw));
        int face = face(like, axis, wall, spot);
        boolean up = Math.abs(way) > SAME_SPEED ? way > 0.0 : face == 0 ? push > 0.0 : face > 0;
        HopShade from = like.over == null ? like.before.shade : like.before.shade.within(HopRects.hull(like.over));
        HopShade moved = from == null || like.flow != null ? null : like.clamps ? from.clamped(like.push, like.drag, MovementRules.LADDER_SPEED) : from.moved(like.push, like.drag);
        HopShade pressed = moved == null ? null : moved.pinned(axis, wall);
        HopNode out = new HopNode(like.before, HopNode.Kind.PRESS, like.y, like.vy, like.ground, like.pad, like.rung, pressed == null ? new HopShade(to.posX, to.posZ, to.motionX, to.motionZ) : pressed);
        copy(like, out);
        out.side = axis * 2 + (up ? 1 : 0);
        out.wall = wall;
        out.hits = true;
        out.fresh = true;
        out.ends = like.ends;
        double[] into = {to.posX - 1.0, to.posX + 1.0, to.posZ - 1.0, to.posZ + 1.0};
        double[][] ends = like.into == null ? new double[][]{into} : HopRects.meet(like.into, into);
        out.into = ends;
        out.home = out.home();
        return ends == null ? null : out;
    }

    private static int face(HopNode like, int axis, double wall, double[] spot) {
        for (double[] rect : like.before.scene.body(like.y)) {
            boolean beside = rect[2 - 2 * axis] <= spot[2 - 2 * axis] && rect[3 - 2 * axis] >= spot[2 - 2 * axis];
            if (beside && Math.abs(rect[2 * axis] - wall) < BESIDE) {
                return 1;
            }
            if (beside && Math.abs(rect[2 * axis + 1] - wall) < BESIDE) {
                return -1;
            }
        }
        return 0;
    }

    private static List<Object> sign(HopNode node) {
        return Arrays.<Object>asList(node.kind, node.side, node.jumps, node.holds, Arrays.deepToString(node.over), Arrays.deepToString(node.into));
    }

    public boolean works() {
        return line != null;
    }

    public int stuck() {
        return stuck;
    }

    public String text() {
        return line[line.length - 1].text();
    }

    public HopTail pinned(FastPlayer[] states) {
        return pinned(states, PINNED);
    }

    HopTail pinned(FastPlayer[] states, double wide) {
        int last = line.length - 1;
        HopNode[] cut = line.clone();
        for (int i = last - 1; i <= last; i++) {
            double[] spot = {states[i].posX - wide, states[i].posX + wide, states[i].posZ - wide, states[i].posZ + wide};
            cut[i] = line[i].copy(line[i].shade);
            cut[i].shore = line[i].shore;
            cut[i].ends = i == last;
            cut[i].into = line[i].into == null ? new double[][]{spot} : HopRects.meet(line[i].into, spot);
            if (cut[i].into == null) {
                return null;
            }
        }
        HopGoal spot = HopGoal.stand(states[last].posX - wide, states[last].posX + wide, states[last].posZ - wide, states[last].posZ + wide, states[last].posY);
        HopTail out = new HopTail(start, cut, spot, new ConcurrentHashMap<Long, Double>());
        out.pinned = true;
        return out;
    }

    boolean isPinned() {
        return pinned;
    }

    boolean touches(HopNode node, int from, int to) {
        boolean press = node.kind == HopNode.Kind.PRESS;
        if (!press && !(node.ground && node.pad != null) && node.rung == null) {
            return true;
        }
        for (int i = Math.max(0, from); i <= Math.min(to, line.length - 1); i++) {
            HopNode old = line[i];
            if (press ? old.side == node.side && Math.abs(old.wall - node.wall) < BESIDE
                    : node.rung != null ? old.rung != null && HopRects.gap(old.shade.box(), node.shade.box()) < WIDE
                    : old.ground && old.pad != null && old.pad.height == node.pad.height && touch(old.pad, node.pad)) {
                return true;
            }
        }
        return false;
    }

    private static boolean touch(HopPad a, HopPad b) {
        if (a == b) {
            return true;
        }
        for (double[] one : a.tops) {
            for (double[] two : b.tops) {
                if (HopRects.gap(one, two) <= WIDE) {
                    return true;
                }
            }
        }
        return false;
    }

    boolean misses(long mark, double slack) {
        return misses.getOrDefault(mark, Double.NEGATIVE_INFINITY) >= slack;
    }

    void missed(long mark, double slack) {
        misses.merge(mark, slack, Math::max);
    }

    HopTail like(HopNode end) {
        return new HopTail(start, end.line(), goal, misses);
    }

    HopTail eased(double slack) {
        HopNode old = line[0];
        HopNode root = new HopNode(null, HopNode.Kind.START, old.y, old.vy, old.ground, old.pad, old.rung, new HopShade(start.posX, start.posZ, start.motionX, start.motionZ, slack));
        root.hits = old.hits;
        root.slow = old.slow;
        root.scene = old.scene;
        root.home = root;
        HopNode last = after(root, 0);
        return last == null ? null : like(last);
    }

    HopTail then(HopTail next) {
        return then(next, joint(next));
    }

    HopTail then(HopTail next, HopNode joint) {
        HopNode last = joint == null ? null : next.after(joint, 0);
        return last == null ? null : new HopTail(start, last.line(), next.goal, new ConcurrentHashMap<Long, Double>());
    }

    HopNode joint(HopTail next) {
        HopNode old = end();
        HopNode joint = old.copy(old.shade);
        joint.ends = false;
        joint.sides = old.sides;
        joint.slow = joint.ground ? HopTree.isSlow(next.start) : joint.slow;
        return joint;
    }

    static long mark(HopNode end) {
        long out = 1L;
        for (HopNode node = end; node != null; node = node.before) {
            out = 1099511628211L * out + Arrays.hashCode(new Object[]{node.kind, node.side, node.jumps, node.holds, node.wall, (float) node.y});
            out = 1099511628211L * out + 31L * Arrays.deepHashCode(node.over) + Arrays.deepHashCode(node.into);
        }
        return out;
    }

    HopNode end() {
        return line[line.length - 1];
    }

    HopNode root(HopScene scene, FastPlayer state, int at) {
        HopNode old = line[at];
        if (at == 0) {
            HopNode out = new HopTree(goal, start).root(scene).copy(old.shade);
            out.home = out;
            out.sides = sides(null, 0, 1, 0);
            return out;
        }
        HopNode before = old.before.copy(old.before.shade);
        before.scene = scene;
        before.home = old.before.home;
        double[] spot = {state.posX, state.posX, state.posZ, state.posZ};
        HopPad best = null;
        double least = Double.POSITIVE_INFINITY;
        for (HopPad pad : scene.pads) {
            for (double[] rect : pad.height == old.y ? pad.rects() : new double[0][]) {
                if (HopRects.gap(rect, spot) < least) {
                    least = HopRects.gap(rect, spot);
                    best = pad;
                }
            }
        }
        if (best == null) {
            return null;
        }
        HopNode out = new HopNode(before, old.kind, old.y, old.vy, old.ground, best, null, old.shade);
        copy(old, out);
        out.home = out;
        out.sides = sides(null, 0, at + 1, 0);
        return out;
    }

    private static void copy(HopNode next, HopNode made) {
        made.scene = next.scene;
        made.over = next.over;
        made.into = next.into;
        made.push = next.push;
        made.calm = next.calm;
        made.drag = next.drag;
        made.wall = next.wall;
        made.side = next.side;
        made.clamps = next.clamps;
        made.jumps = next.jumps;
        made.holds = next.holds;
        made.rises = next.rises;
        made.shore = next.shore;
        made.flow = next.flow;
        made.caught = next.caught;
        made.hits = next.hits;
        made.slow = next.slow;
        made.left = next.left;
    }

    private static boolean isLike(HopPad a, HopPad b) {
        return a == b || a != null && b != null && a.slip == b.slip && a.slime == b.slime && a.slows == b.slows;
    }

    static boolean isLevel(HopNode a, HopNode b) {
        return a.ground == b.ground && Math.abs(a.y - b.y) <= SAME_Y && Math.abs(a.vy - b.vy) <= SAME_SPEED;
    }

    HopNode after(HopNode node, int from) {
        return after(node, from, line.length - 1);
    }

    HopNode after(HopNode node, int from, int to) {
        HopNode at = follows(node, line[from]) ? node.copy(node.shade) : null;
        if (at == null) {
            return null;
        }
        at.scene = line[from].scene;
        at.into = node.into;
        for (int i = from + 1; at != null && i <= to; i++) {
            at = then(at, line[i]);
        }
        if (at != null && at.before != null && at.tick > node.tick + 1) {
            at.before.sides = sides(node, from, to + 1);
            at.before.inputs = inputs(node, from, at.tick - 1);
        }
        return at;
    }

    static HopNode repeated(HopNode node) {
        HopNode out = then(node, node);
        if (out != null) {
            out.scene = node.scene;
            out.ends = false;
        }
        return out;
    }

    static boolean isRepeated(HopNode a, HopNode b) {
        return a.kind == b.kind && a.y == b.y && a.vy == b.vy && a.ground == b.ground && a.pad == b.pad && a.rung == b.rung && a.push == b.push && a.drag == b.drag && a.side == b.side
                && a.clamps == b.clamps && a.hits == b.hits && a.slow == b.slow && a.caught == b.caught && a.flow == b.flow && Arrays.deepEquals(a.over, b.over) && Arrays.deepEquals(a.into, b.into);
    }

    HopNode next(HopNode node, int from) {
        return follows(node, line[from]) ? then(node, line[from + 1]) : null;
    }

    private static boolean follows(HopNode node, HopNode old) {
        return node.hits == old.hits && node.slow == old.slow && node.ground == old.ground && node.caught == old.caught
                && Math.abs(node.y - old.y) <= SAME_Y && Math.abs(node.vy - old.vy) <= SAME_SPEED && (!node.ground || isLike(node.pad, old.pad));
    }

    private static HopNode then(HopNode at, HopNode next) {
        HopShade shade = next.over == null ? at.shade : at.shade.within(HopRects.hull(next.over));
        shade = shade == null ? null : next.clamps ? shade.clamped(next.push, next.drag, MovementRules.LADDER_SPEED) : shade.moved(next.flow == null ? next.push : next.push + HopWater.FLOW, next.drag);
        shade = shade == null || next.into == null ? shade : shade.within(HopRects.hull(next.into));
        shade = shade == null || next.side < 0 ? shade : shade.pinned(next.side / 2, next.wall);
        if (shade == null) {
            return null;
        }
        HopNode made = new HopNode(at, next.kind, next.y, next.vy, next.ground, next.pad, next.rung, shade);
        copy(next, made);
        made.ends = next.ends;
        made.home = at.home;
        return made;
    }

    HopSides around(int free, int joint, int at) {
        return sides(sides(null, 0, free + 1, 0), joint + 1, line.length, at - joint);
    }

    private double[] inputs(HopNode node, int from, int count) {
        HopNode end = end().inputs == null ? end().before : end();
        if (end.inputs == null) {
            return null;
        }
        double[] out = new double[2 * count];
        for (int i = 0; i < count; i++) {
            int at = Math.min(i < node.tick ? i : from + i - node.tick, end.tick - 1);
            out[i] = end.inputs[at];
            out[count + i] = end.inputs[end.tick + at];
        }
        return out;
    }

    private HopSides sides(HopNode node, int from, int to) {
        HopSides out = null;
        for (HopNode at = node; at != null && out == null; at = at.before) {
            out = at.sides == null && at.tick < line.length && at == line[at.tick] ? sides(null, 0, at.tick + 1, 0) : at.sides;
        }
        return sides(out, from + 1, to, node.tick - from);
    }

    private HopSides sides(HopSides known, int from, int to, int later) {
        HopSides out = known;
        HopNode end = end();
        for (HopSides side = end.sides == null ? end.before.sides : end.sides; side != null; side = side.before) {
            out = side.tick >= from && side.tick < to ? new HopSides(out, side.tick + later, side.side, side.limit) : out;
        }
        return out;
    }
}
