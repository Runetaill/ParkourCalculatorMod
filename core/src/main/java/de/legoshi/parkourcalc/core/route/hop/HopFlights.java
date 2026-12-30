package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;

public final class HopFlights {

    public enum Answer {
        LANDS, MISSES, SHUT, OPEN
    }

    private static final double EDGE = 0.01;
    private static final double FASTEST = 0.36;
    private static final double AIR_PUSH = MovementRules.SPRINT_AIR_PUSH * 1.0001;
    private static final double AIR = 0.91;
    private static final double REST = -0.0784000015258789;
    private static final double SLACK = 0.03;
    private static final double NEARLY = 0.006;
    private static final double SURE = -0.005;
    private static final double NEARLY_ALL = 0.7;
    private static final double SAME = 1.0e-9;
    private static final double LEVEL = 1.0e-3;
    private static final double STEP = 0.7;
    private static final double HIGH = 1.3;
    private static final double INSTANT = 1000.0;
    private static final int BUSY = 40;
    private static final int CROWDED = 250;
    private static final int BLOCK = 60;
    private static final long CHAIN_NANOS = 50_000_000L;
    private static final int STEPS = 600;
    private static final int FEW_STEPS = 60;
    private static final int LONGEST = 80;
    private static final int LATEST = 200;
    private static final int MOST_CROSSINGS = 4;
    private static final int MOST_SPOTS = 6;
    private static final int MOST_GROWN = 20_000;
    private static final int MOST_ENDS = 20_000;
    private static final int MOST_KEPT = 4_000;
    private static final int RUN = 14;
    private static final int LONG_RUN = 28;
    private static final int FIRST_TRIES = 6;
    private static final int MOST_TRIES = 12;
    private static final int ALIKE = 24;
    private static final int TRIED = 4;
    private static final double[] LEAD = new double[LATEST];
    private static final double[] PUSH = new double[LATEST];

    static {
        for (int k = 1; k < LATEST; k++) {
            LEAD[k] = LEAD[k - 1] * AIR + 1.0;
            PUSH[k] = PUSH[k - 1] + AIR_PUSH * LEAD[k];
        }
    }

    private static final class Fitted {
        private final int run;
        private final HopNode[] line;
        private final double miss;

        private Fitted(int run, HopNode[] line, double miss) {
            this.run = run;
            this.line = line;
            this.miss = miss;
        }
    }

    private static final class Line {
        private final HopNode[] nodes;
        private final double miss;
        private boolean slow;

        private Line(HopNode[] nodes, double miss) {
            this.nodes = nodes;
            this.miss = miss;
        }
    }

    private final HopScenes scenes;
    private final FastWorld world;
    private final List<HopGoal> places;
    private final HopGoal goal;
    private final HopScene scene;
    private final HopTree tree;
    private final FastPlayer middle;
    private final double[] floor;
    private final double[][] spots;
    private final double[] leaves;
    private final double fastest;
    private final LineDesk desk = new LineDesk();
    private final ConcurrentLinkedQueue<LineDesk> desks = new ConcurrentLinkedQueue<LineDesk>();
    private final List<HopNode> ends = new ArrayList<HopNode>();
    private final List<Line> kept = new ArrayList<Line>();
    private List<HopNode> now;
    private int tick;
    private int grown;
    private int fitted;
    private int slowed;
    private boolean cut;
    private final Map<Object, List<HopNode>> next = new LinkedHashMap<Object, List<HopNode>>();
    private int done;
    private boolean soaks;
    private boolean climbs;

    public HopFlights(HopScenes scenes, FastWorld world, FastPlayer like, double[][] floors, double height, HopGoal goal) {
        this.scenes = scenes;
        this.world = world;
        this.goal = goal;
        double[] hull = HopRects.hull(floors);
        floor = wider(hull);
        spots = floors.length > MOST_SPOTS ? new double[][]{floor} : Arrays.stream(floors).map(HopFlights::wider).toArray(double[][]::new);
        places = Arrays.asList(HopGoal.stand(floor[0], floor[1], floor[2], floor[3], height), goal);
        middle = like.copy();
        Movement189.on(world).setPosition(middle, (hull[0] + hull[1]) / 2.0, height, (hull[2] + hull[3]) / 2.0);
        middle.motionX = 0.0;
        middle.motionY = REST;
        middle.motionZ = 0.0;
        middle.onGround = true;
        middle.jumpTicks = 0;
        middle.collidedHorizontally = false;
        middle.inWeb = false;
        tree = new HopTree(goal, middle);
        scene = HopTail.apart(scenes, world, middle, new double[][]{{hull[0], height, hull[2]}, {hull[1], height + HIGH, hull[3]},
                {goal.box[0], goal.height, goal.box[2]}, {goal.box[1], goal.height, goal.box[3]}});
        fastest = FASTEST * HopTree.scale(tree.run);
        HopNode root = tree.root(scene);
        leaves = new double[]{AIR, (root.pad == null ? HopTree.STILL : root.pad.slip) * AIR};
        HopNode start = root.copy(new HopShade(wide(), fastest));
        start.scene = scene;
        start.home = start;
        now = Collections.singletonList(start);
    }

    private static double[] wider(double[] rect) {
        return new double[]{rect[0] - EDGE, rect[1] + EDGE, rect[2] - EDGE, rect[3] + EDGE};
    }

    private double[] wide() {
        return new double[]{floor[0] - fastest, floor[1] + fastest, floor[2] - fastest, floor[3] + fastest};
    }

    public boolean starts(FastPlayer p) {
        return p.onGround && Math.abs(p.posY - middle.posY) < SAME && p.posX > floor[0] && p.posX < floor[1] && p.posZ > floor[2] && p.posZ < floor[3];
    }

    synchronized int kept() {
        return kept.size();
    }

    public synchronized boolean isListed(BooleanSupplier over) {
        while (!now.isEmpty()) {
            if (over.getAsBoolean()) {
                return false;
            }
            grows(over);
        }
        for (; fitted < ends.size(); fitted++) {
            if (over.getAsBoolean()) {
                return false;
            }
            keeps(ends.get(fitted));
        }
        if (slowed == 0) {
            kept.sort(Comparator.comparingDouble(line -> line.miss));
        }
        for (; slowed < kept.size(); slowed++) {
            if (over.getAsBoolean()) {
                return false;
            }
            Line line = kept.get(slowed);
            line.slow = lands(desk, middle, rested(line.nodes), STEPS, 2 + RUN, Integer.MAX_VALUE) != Double.POSITIVE_INFINITY;
        }
        return true;
    }

    public boolean isShut(BooleanSupplier over) {
        return isListed(over) && !cut && kept.isEmpty();
    }

    public boolean needsRun(BooleanSupplier over) {
        return isListed(over) && !cut && kept.stream().noneMatch(line -> line.slow);
    }

    public boolean soaks(BooleanSupplier over) {
        return isListed(over) && soaks;
    }

    public boolean climbs(BooleanSupplier over) {
        return isListed(over) && climbs;
    }

    public Answer asks(FastPlayer from, BooleanSupplier over, HopLine.Landed landed) {
        if (!isListed(over)) {
            return Answer.OPEN;
        }
        if (kept.isEmpty()) {
            return cut ? Answer.OPEN : Answer.SHUT;
        }
        if (lands(from, over, landed)) {
            return Answer.LANDS;
        }
        LineDesk own = desks.poll();
        own = own == null ? new LineDesk() : own;
        try {
            return asks(own, from, over, landed);
        } finally {
            desks.add(own);
        }
    }

    public boolean lands(FastPlayer from, BooleanSupplier over, HopLine.Landed landed) {
        long until = System.nanoTime() + CHAIN_NANOS;
        boolean[] out = {false};
        return HopChain.lands(scenes, world, from.copy(), places, () -> out[0] || (out[0] = System.nanoTime() - until > 0L || over.getAsBoolean()), landed, 1);
    }

    private Answer asks(LineDesk own, FastPlayer from, BooleanSupplier over, HopLine.Landed landed) {
        HopTree near = new HopTree(goal, from);
        HopNode root = near.root(scene);
        root.scene = scene;
        root.home = root;
        List<Fitted> open = new ArrayList<Fitted>();
        int tries = 0;
        boolean solved = false;
        for (int k = 0; k < kept.size(); k += BLOCK) {
            for (int run = 0; run <= LONG_RUN; run++) {
                for (Line line : kept.subList(k, Math.min(kept.size(), k + BLOCK))) {
                    if (over.getAsBoolean()) {
                        return Answer.OPEN;
                    }
                    double miss = run > RUN && !line.slow ? Double.POSITIVE_INFINITY
                            : lands(own, from, joined(grounded(root, near.run, run), line.nodes), STEPS, run, Integer.MAX_VALUE);
                    if (miss < Math.max(SURE, line.miss * NEARLY_ALL) && tries < FIRST_TRIES) {
                        int out = tries(own, near, root, from, new Fitted(run, line.nodes, miss), over, landed);
                        tries += out == 0 ? 1 : 0;
                        if (out > 0) {
                            return Answer.LANDS;
                        }
                        solved |= out == 0;
                    } else if (miss != Double.POSITIVE_INFINITY) {
                        open.add(new Fitted(run, line.nodes, miss));
                    }
                }
            }
        }
        open.sort(Comparator.comparingDouble(one -> one.miss));
        for (int i = 0; i < open.size(); i++) {
            if (over.getAsBoolean() || tries >= FIRST_TRIES + MOST_TRIES) {
                return Answer.OPEN;
            }
            int out = tries(own, near, root, from, open.get(i), over, landed);
            if (out > 0) {
                return Answer.LANDS;
            }
            tries += out == 0 ? 1 : 0;
            solved |= out == 0;
        }
        return cut || solved || over.getAsBoolean() ? Answer.OPEN : Answer.MISSES;
    }

    private int tries(LineDesk own, HopTree near, HopNode root, FastPlayer from, Fitted like, BooleanSupplier over, HopLine.Landed landed) {
        boolean[] trimmed = {false};
        boolean[] out = {false};
        int tried = 0;
        for (HopNode end : grown(near, root, like, trimmed)) {
            HopNode last = ended(end, end.shade);
            HopLines lines = last == null ? null : new HopLines(new HopTail(from, last.line(), goal, new HashMap<Long, Double>()), null, 0, 1, true);
            if (lines == null) {
                continue;
            }
            int[] shift = lines.isQuick() ? new int[lines.shape.count.length] : null;
            long had = own.steps();
            LineDesk.Fit fit = shift == null ? null : own.fit(lines.shape, shift, null, null, SLACK, STEPS);
            if (fit == null && shift != null && own.steps() - had < STEPS) {
                continue;
            }
            tried++;
            HopLines.Line exact = fit == null || fit.miss > NEARLY ? null : lines.exact(shift, fit, over);
            if (exact != null) {
                new HopPath(exact.tail.start, exact.tail.goal, () -> out[0] || over.getAsBoolean()).opens(exact.tail.end(), (keys, yaws, at) -> out[0] |= landed.take(keys, yaws, at));
            }
            if (out[0] || tried >= TRIED || over.getAsBoolean()) {
                break;
            }
        }
        return out[0] ? 1 : tried > 0 || trimmed[0] ? 0 : -1;
    }

    private List<HopNode> grown(HopTree near, HopNode root, Fitted like, boolean[] trimmed) {
        List<HopNode> out = Collections.singletonList(root);
        for (int i = 1 - like.run; i < like.line.length && !out.isEmpty(); i++) {
            HopNode want = i < 1 ? null : like.line[i];
            List<HopNode> next = new ArrayList<HopNode>();
            for (HopNode at : out) {
                near.grow(at, scene, child -> {
                    child.bumps = 0;
                    child.home = child.home();
                    if (want == null ? child.ground && Math.abs(child.y - at.y) < SAME : isLike(child, want)) {
                        next.add(child);
                    }
                });
            }
            if (next.size() > ALIKE) {
                next.sort(Comparator.comparingDouble(node -> -area(node.shade.box())));
                trimmed[0] = true;
            }
            out = next.size() > ALIKE ? new ArrayList<HopNode>(next.subList(0, ALIKE)) : next;
        }
        return out;
    }

    private static double area(double[] box) {
        return (box[1] - box[0]) * (box[3] - box[2]);
    }

    private static boolean isLike(HopNode a, HopNode b) {
        return a.kind == b.kind && a.side == b.side && a.jumps == b.jumps && a.ground == b.ground && Math.abs(a.y - b.y) < SAME && Math.abs(a.vy - b.vy) < SAME && a.pad == b.pad && a.rung == b.rung;
    }

    private void grows(BooleanSupplier over) {
        boolean isBusy = now.size() > BUSY;
        boolean isCrowded = now.size() > CROWDED;
        cut |= isCrowded;
        for (; done < now.size(); done++) {
            if (over.getAsBoolean()) {
                return;
            }
            if (grown++ > MOST_GROWN || ends.size() > MOST_ENDS) {
                cut = true;
                now = Collections.emptyList();
                return;
            }
            tree.grow(now.get(done), scene, child -> {
                child.bumps = 0;
                child.home = child.home();
                child.scene = scene;
                if (goesOn(child) && !(isBusy && isPast(child))) {
                    takes(next.computeIfAbsent(isCrowded ? place(child) : kind(child), key -> new ArrayList<HopNode>()), child);
                }
            });
        }
        now = ++tick >= LONGEST ? Collections.<HopNode>emptyList() : all(next.values());
        cut |= tick >= LONGEST && !next.isEmpty();
        next.clear();
        done = 0;
    }

    private static List<HopNode> all(Collection<List<HopNode>> nodes) {
        List<HopNode> out = new ArrayList<HopNode>();
        nodes.forEach(out::addAll);
        return out;
    }

    private static void takes(List<HopNode> alike, HopNode child) {
        for (HopNode one : alike) {
            if (child.shade.inside(one.shade)) {
                return;
            }
        }
        alike.add(child);
    }

    private static Object place(HopNode end) {
        return Arrays.<Object>asList(end.kind, end.side, end.y, end.vy, Arrays.deepToString(end.into), end.left == null);
    }

    private static Object kind(HopNode end) {
        StringBuilder out = new StringBuilder();
        for (HopNode at : end.line()) {
            out.append(at.kind.ordinal()).append(at.side).append(at.jumps ? 'j' : ' ');
        }
        return Arrays.<Object>asList(out.toString(), end.y, end.vy, Arrays.deepToString(end.into), Arrays.deepToString(end.over), end.left == null);
    }

    private boolean goesOn(HopNode child) {
        if (child.caught || child.flow != null) {
            soaks = true;
            return false;
        }
        if (child.rung != null) {
            boolean there = goal.climbs && !goal.swims && HopRects.touch(child.rung.cell(), goal.box) && goal.level(child.y);
            climbs |= !there;
            if (there) {
                ends.add(child);
            }
            return false;
        }
        if (child.ground) {
            if (!goal.climbs && goal.ends(child) && goal.within(child) != null) {
                ends.add(child);
            }
            return false;
        }
        return (child.vy > 0.0 || child.y >= goal.height - STEP) && heads(child);
    }

    private int[] crossings(HopNode node) {
        double top = goal.climbs ? goal.height + 1.0 : goal.height;
        double y = node.y;
        double vy = node.vy;
        int first = vy > 0.0 ? 1 : 0;
        int last = 1;
        for (int k = 1; k < LATEST; k++) {
            y += Math.abs(vy) < LineShape.STILL ? 0.0 : vy;
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            first = first == 0 && y <= top + LEVEL ? k : first;
            last = k;
            if (vy < 0.0 && y < goal.height - STEP) {
                break;
            }
        }
        return new int[]{Math.max(1, first), last};
    }

    private boolean heads(HopNode node) {
        int[] crossings = crossings(node);
        for (int k = crossings[0]; k <= crossings[1]; k++) {
            if (node.shade.reaches(goal.box, LEAD[k], PUSH[k])) {
                return true;
            }
        }
        return false;
    }

    private boolean isPast(HopNode node) {
        int[] crossings = crossings(node);
        HopNode[] line = node.line();
        for (int k = crossings[1]; k >= crossings[0]; k--) {
            HopNode at = joined(free(line[0]), line);
            for (int i = 0; i < k; i++) {
                at = tick(at, HopNode.Kind.FLY, AIR_PUSH, AIR);
            }
            at.ends = true;
            at.into = new double[][]{goal.box};
            if (crossings[1] - crossings[0] > MOST_CROSSINGS || lands(desk, middle, at, FEW_STEPS, 2, 2 + line.length) != Double.POSITIVE_INFINITY) {
                return false;
            }
        }
        return true;
    }

    private void keeps(HopNode end) {
        HopNode[] line = end.line();
        double miss = Double.POSITIVE_INFINITY;
        for (int i = 0; i < leaves.length && miss == Double.POSITIVE_INFINITY; i++) {
            miss = lands(desk, middle, joined(freed(line[0], leaves[i]), line), STEPS, 2, Integer.MAX_VALUE);
        }
        if (miss == Double.POSITIVE_INFINITY) {
            return;
        }
        cut |= kept.size() >= MOST_KEPT;
        if (kept.size() < MOST_KEPT) {
            kept.add(new Line(line, miss));
        }
    }

    private HopNode freed(HopNode start, double leaves) {
        HopNode out = placed(start);
        out.push = fastest;
        out.drag = leaves;
        return out;
    }

    private HopNode free(HopNode start) {
        HopNode out = still(start);
        out.over = null;
        out.into = new double[][]{wide()};
        out.before.push += fastest * Math.sqrt(2.0);
        return out;
    }

    private HopNode placed(HopNode start) {
        HopNode spot = again(again(null, start), start);
        spot.push = Math.hypot(floor[1] - floor[0], floor[3] - floor[2]) / 2.0;
        spot.drag = 0.0;
        HopNode out = again(spot, start);
        out.over = spots;
        return out;
    }

    private HopNode still(HopNode start) {
        HopNode out = placed(start);
        out.push = fastest / INSTANT;
        out.drag = INSTANT;
        return out;
    }

    private HopNode rested(HopNode[] line) {
        return joined(grounded(still(line[0]), tree.run, RUN), line);
    }

    private HopNode grounded(HopNode start, double speed, int run) {
        double friction = (start.pad == null ? HopTree.STILL : start.pad.slip) * AIR;
        HopNode out = start;
        for (int i = 0; i < run; i++) {
            out = tick(out, HopNode.Kind.LAND, speed * MovementRules.GROUND_PUSH / (friction * friction * friction), friction);
            out.over = spots;
        }
        return out;
    }

    private HopNode tick(HopNode before, HopNode.Kind kind, double push, double drag) {
        boolean ground = kind == HopNode.Kind.LAND;
        HopNode out = new HopNode(before, kind, before.y, before.vy, ground, ground ? before.pad : null, null, before.shade);
        out.scene = scene;
        out.push = push;
        out.drag = drag;
        return out;
    }

    private static HopNode joined(HopNode start, HopNode[] line) {
        HopNode out = start;
        for (int i = 1; i < line.length; i++) {
            out = again(out, line[i]);
        }
        return out;
    }

    private static HopNode again(HopNode before, HopNode like) {
        HopNode out = like.on(before, like.shade);
        out.home = out;
        return out;
    }

    private HopNode ended(HopNode end, HopShade shade) {
        HopNode out = end.copy(shade);
        out.into = goal.climbs || end.into == null ? new double[][]{goal.box} : HopRects.meet(end.into, goal.box);
        out.ends = true;
        return out.into == null ? null : out;
    }

    private double lands(LineDesk own, FastPlayer from, HopNode end, int steps, int free, int past) {
        HopNode last = end.ends ? end : ended(end, end.shade);
        if (last == null) {
            return Double.POSITIVE_INFINITY;
        }
        LineShape shape = LineShape.of(new HopTail(from, last.line(), goal, new HashMap<Long, Double>()), new ArrayList<Integer>(), 0);
        if (shape == null) {
            return 0.0;
        }
        for (int i = 1; i < shape.size; i++) {
            if (i <= free || i >= past) {
                shape.walls[i] = new double[0][];
                shape.kinds[i] = new int[0];
            }
        }
        long had = own.steps();
        LineDesk.Fit fit = own.fit(shape, new int[0], null, null, SLACK, steps);
        return fit != null ? fit.miss : own.steps() - had >= steps ? 0.0 : Double.POSITIVE_INFINITY;
    }
}
