package de.legoshi.parkourcalc.core.route.hop;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

final class HopLines {

    private static final double FARTHEST = 0.3;
    private static final double LEAST = 3.0e-3;
    private static final double TIGHTER = 0.7;
    private static final long MOST_SOLVES = 30L;
    private static final long MORE_SOLVES = 10L;
    private static final int FIRST_STEPS = 1000;
    private static final int MOST_STEPS = 100;
    private static final double NEARLY = 3.0e-3;
    private static final double SLACK = 0.02;
    private static final int MOST_SHIFT = 4;
    private static final int KEPT = 3;
    private static final double LONGER = 0.02;
    private static final double CLOSE = 0.02;
    private static final int DEEP_STEPS = 4000;
    private static final int MOST_DEEP = 6;

    static final class Line {
        final HopTail tail;
        final HopPath.Closest at;

        private Line(HopTail tail, HopPath.Closest at) {
            this.tail = tail;
            this.at = at;
        }
    }

    private static final class Shifted {
        private final LineDesk.Fit fit;
        private final int[] shift;
        private boolean spent;
        private boolean deep;

        private Shifted(LineDesk.Fit fit, int[] shift) {
            this.fit = fit;
            this.shift = shift;
        }

        private int excess(int change) {
            return Math.max(0, Arrays.stream(shift).sum() - change);
        }

        private double miss(int change) {
            return Math.max(fit.miss, 0.0) + LONGER * excess(change);
        }
    }

    private static final class Ask {
        private final LineDesk.Fit from;
        private final int[] shift;
        private final Shifted near;

        private Ask(LineDesk.Fit from, int[] shift, Shifted near) {
            this.from = from;
            this.shift = shift;
            this.near = near;
        }
    }

    final HopTail root;
    private final int change;
    private final int width;
    private final double[][] spots;
    final List<Integer> landings;
    final LineShape shape;
    private final ConcurrentLinkedQueue<LineDesk> desks = new ConcurrentLinkedQueue<LineDesk>();
    private final ArrayDeque<Ask> asks = new ArrayDeque<Ask>();
    private final List<Shifted> best = new ArrayList<Shifted>();
    private final Set<List<Integer>> seen = new HashSet<List<Integer>>();
    private boolean started;
    private int tried;
    private int deep;

    HopLines(HopTail loose, double[][] spots, int change, int width) {
        this(loose, spots, change, width, false);
    }

    HopLines(HopTail loose, double[][] spots, int change, int width, boolean hangs) {
        root = loose;
        this.change = change;
        this.width = width;
        this.spots = spots;
        landings = landings(loose, hangs);
        shape = LineShape.of(loose, landings, Math.max(MOST_SHIFT - 1, change));
    }

    static LineShape still(HopTail loose, boolean hangs) {
        return LineShape.of(loose, landings(loose, hangs), 0);
    }

    boolean isQuick() {
        return shape != null;
    }

    synchronized boolean isReady() {
        return !started || !asks.isEmpty() || best.stream().anyMatch(line -> !line.spent) || near() != null;
    }

    Line next(BooleanSupplier over) {
        Ask ask;
        double slack;
        boolean first;
        synchronized (this) {
            first = !started;
            started = true;
            ask = first ? null : ask();
            if (!first && ask == null) {
                return null;
            }
            slack = best.size() < width ? FARTHEST : Math.max(LEAST, best.get(best.size() - 1).miss(change));
        }
        if (first) {
            int[] none = new int[landings.size()];
            Shifted known = fits(none, null, spots, FARTHEST, FIRST_STEPS);
            known = known == null ? fits(none, null, null, FARTHEST, FIRST_STEPS) : known;
            if (known != null) {
                begins(known);
            }
            return null;
        }
        if (ask.near != null) {
            Shifted out = fits(ask.shift, null, null, ask.near.fit.miss, DEEP_STEPS);
            return out == null || out.fit.miss >= NEARLY ? null : exact(out, over);
        }
        Shifted out = fits(ask.shift, ask.from, null, slack, MOST_STEPS);
        keeps(out);
        return out == null || out.excess(change) > 0 || out.fit.miss >= NEARLY ? null : exact(out, over);
    }

    List<Line> closest(int most, BooleanSupplier over) {
        while (isReady() && tried < most && !over.getAsBoolean()) {
            next(over);
        }
        List<Line> out = new ArrayList<Line>();
        for (int i = 0; i < best.size() && out.size() < KEPT && !over.getAsBoolean(); i++) {
            Line line = exact(best.get(i), over);
            if (line != null) {
                out.add(line);
            }
        }
        return out;
    }

    private synchronized void begins(Shifted known) {
        expand(known);
    }

    private synchronized void keeps(Shifted line) {
        tried++;
        if (line == null) {
            return;
        }
        best.add(line);
        best.sort(Comparator.comparingDouble(one -> one.miss(change)));
        if (best.size() > width) {
            best.remove(best.size() - 1);
        }
    }

    private Shifted fits(int[] shift, LineDesk.Fit from, double[][] guide, double slack, int most) {
        LineDesk desk = desk();
        LineDesk.Fit fit = desk.fit(shape, shift, from, guide, slack, most);
        desks.add(desk);
        return fit == null ? null : new Shifted(fit, shift);
    }

    private LineDesk desk() {
        LineDesk desk = desks.poll();
        return desk == null ? new LineDesk() : desk;
    }

    Line exact(int[] shift, LineDesk.Fit fit, BooleanSupplier over) {
        return exact(new Shifted(fit, shift), over);
    }

    HopTail shifted(int[] shift) {
        HopTail tail = root;
        for (int at = landings.size() - 1; at >= 0 && tail != null; at--) {
            for (int i = 0; i < Math.abs(shift[at]) && tail != null; i++) {
                HopNode next = shift[at] < 0 ? less(tail, landings.get(at)) : more(new HopTree(tail.goal, tail.start), tail, landings.get(at));
                tail = next == null ? null : tail.like(next);
            }
        }
        return tail;
    }

    private Line exact(Shifted line, BooleanSupplier over) {
        HopTail tail = shifted(line.shift);
        if (tail == null) {
            return null;
        }
        LineDesk desk = desk();
        if (desk.fit(shape, line.shift, line.fit, null, line.fit.miss + SLACK, MOST_STEPS) != null) {
            desk.tells(tail);
        }
        desks.add(desk);
        HopPath path = new HopPath(tail.start, tail.goal, over);
        path.cap = MOST_SOLVES;
        path.told = true;
        HopPath.Closest at = path.closest(tail.end(), line.fit.miss + SLACK, TIGHTER, MORE_SOLVES);
        return at == null ? null : new Line(tail, at);
    }

    private Ask ask() {
        for (int i = 0; asks.isEmpty() && i < best.size(); i++) {
            if (!best.get(i).spent) {
                best.get(i).spent = true;
                expand(best.get(i));
            }
        }
        Shifted near = asks.isEmpty() ? near() : null;
        if (near == null) {
            return asks.poll();
        }
        near.deep = true;
        deep++;
        return new Ask(null, near.shift, near);
    }

    private Shifted near() {
        for (Shifted line : best) {
            if (deep < MOST_DEEP && !line.deep && line.excess(change) == 0 && line.fit.miss > 0.0 && line.fit.miss < CLOSE) {
                return line;
            }
        }
        return null;
    }

    private void expand(Shifted line) {
        int count = line.shift.length;
        int sum = Arrays.stream(line.shift).sum();
        for (int less = sum < change ? -1 : 0; less < (sum < change ? 0 : count); less++) {
            for (int more = sum > change ? -1 : 0; more < (sum > change ? 0 : count); more++) {
                int[] shift = line.shift.clone();
                if (less >= 0) {
                    shift[less]--;
                }
                if (more >= 0) {
                    shift[more]++;
                }
                if (Arrays.stream(shift).allMatch(by -> Math.abs(by) < MOST_SHIFT) && !Arrays.equals(shift, line.shift) && seen.add(Arrays.stream(shift).boxed().collect(Collectors.toList()))) {
                    asks.add(new Ask(line.fit, shift, null));
                }
            }
        }
    }

    static HopNode less(HopTail tail, int at) {
        HopNode[] line = tail.end().line();
        boolean stays = at + 1 < line.length - 1 && (hangs(line, at) ? line[at].repeats(line[at + 1]) : line[at + 1].ground && line[at + 1].kind == HopNode.Kind.LAND && line[at + 1].y == line[at].y);
        return stays ? tail.after(line[at], at + 1) : null;
    }

    static HopNode more(HopTree tree, HopTail tail, int at) {
        HopNode[] line = tail.end().line();
        if (at >= line.length - 1 || !hangs(line, at)) {
            return HopNear.more(tree, tail, at);
        }
        HopNode[] out = {null};
        tree.grow(line[at], line[at].scene, child -> {
            if (line[at].repeats(child)) {
                child.home = child.home();
                out[0] = child;
            }
        });
        return out[0] == null ? null : tail.after(out[0], at);
    }

    static HopNode more(HopTree tree, HopTail tail, int at, int count) {
        HopNode[] line = tail.end().line();
        if (at >= line.length - 1) {
            return null;
        }
        boolean hangs = hangs(line, at);
        if (!hangs && (!line[at].ground || line[at].pad == null || at > 0 && line[at - 1].ground)) {
            return null;
        }
        HopNode from = longer(tree, line[at], hangs, count);
        return from == null ? null : tail.after(from, at);
    }

    static HopTail then(HopTail tail, HopTail next, int waits) {
        HopNode joint = tail.joint(next);
        joint.scene = next.end().line()[0].scene;
        HopNode[] line = joint.line();
        boolean hangs = hangs(line, line.length - 1);
        boolean lands = joint.ground && joint.pad != null && (line.length < 2 || !line[line.length - 2].ground);
        return waits > 0 && !hangs && !lands ? null : tail.then(next, longer(new HopTree(next.goal, tail.start), joint, hangs, waits));
    }

    private static HopNode longer(HopTree tree, HopNode joint, boolean hangs, int count) {
        HopNode from = joint;
        boolean repeats = false;
        for (int i = 0; i < count && from != null; i++) {
            HopNode node = from;
            if (repeats) {
                from = HopTail.repeated(node);
                continue;
            }
            HopNode[] out = {null};
            tree.grow(node, node.scene, child -> {
                if (hangs ? node.repeats(child) : child.kind == HopNode.Kind.LAND && child.ground && child.y == node.y && child.pad == node.pad && !child.hits) {
                    child.home = child.home();
                    child.scene = node.scene;
                    out[0] = child;
                }
            });
            from = out[0];
            repeats = !hangs && from != null && HopTail.isRepeated(node, from);
        }
        return from;
    }

    static HopNode[] stays(HopTail tail, HopTail next, int most) {
        HopNode joint = tail.joint(next);
        joint.scene = next.end().line()[0].scene;
        HopNode[] line = joint.line();
        boolean hangs = hangs(line, line.length - 1);
        boolean lands = joint.ground && joint.pad != null && (line.length < 2 || !line[line.length - 2].ground);
        HopNode[] out = new HopNode[most + 1];
        out[0] = joint;
        for (int i = 1; i <= most && out[i - 1] != null && (hangs || lands); i++) {
            out[i] = i > 2 && !hangs && HopTail.isRepeated(out[i - 2], out[i - 1]) ? HopTail.repeated(out[i - 1]) : longer(new HopTree(next.goal, tail.start), out[i - 1], hangs, 1);
        }
        return out;
    }

    private static boolean hangs(HopNode[] line, int at) {
        return line[at].kind == HopNode.Kind.HANG && (at == 0 || line[at - 1].kind != HopNode.Kind.HANG);
    }

    private static List<Integer> landings(HopTail tail, boolean hangs) {
        HopNode[] line = tail.end().line();
        List<Integer> out = new ArrayList<Integer>();
        for (int i = 0; i < line.length - 1; i++) {
            if (line[i].ground && (i == 0 || !line[i - 1].ground) || hangs && hangs(line, i)) {
                out.add(i);
            }
        }
        return out;
    }
}
