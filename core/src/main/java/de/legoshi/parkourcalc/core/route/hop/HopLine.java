package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.BooleanSupplier;

public final class HopLine {

    public interface Landed {
        boolean take(int[] keys, float[] yaws, FastPlayer end);
    }

    private static final int WIDE = 3;
    private static final double FARTHEST = 1.0;
    private static final long MOST_SOLVES = 60L;

    private static final class Runs {
        private final int[] runs;
        private double miss;

        private Runs(int[] runs) {
            this.runs = runs;
        }
    }

    private final HopTail tail;
    private final HopNode[] line;
    private final int[] from;
    private final int[] runs;
    private double miss;

    private HopLine(HopTail tail) {
        this.tail = tail;
        line = tail.end().line();
        List<int[]> all = new ArrayList<int[]>();
        for (int at = 0; at < line.length - 1; at++) {
            if (line[at].ground && line[at].pad != null) {
                int first = at;
                while (at + 1 < line.length - 1 && walks(line[at], line[at + 1])) {
                    at++;
                }
                all.add(new int[]{first, at - first});
            }
        }
        from = all.stream().mapToInt(one -> one[0]).toArray();
        runs = all.stream().mapToInt(one -> one[1]).toArray();
    }

    public static HopLine of(FastWorld world, FastPlayer[] states, HopGoal goal, HopLine like, BooleanSupplier stopped) {
        HopScene scene = like != null && like.line[0].scene.shows(states, WIDE) ? like.line[0].scene : HopTail.scene(new HopScenes(), world, states);
        HopTail tail = HopTail.of(scene, states, goal, stopped);
        return tail.works() ? new HopLine(tail) : null;
    }

    public static HopLine missing(HopScenes scenes, FastWorld world, FastPlayer[] states, HopGoal goal, boolean touches, BooleanSupplier stopped) {
        if (states.length < 2) {
            return null;
        }
        HopTail tail = HopTail.of(HopTail.scene(scenes, world, states), states, goal, FARTHEST, touches, stopped);
        return tail.works() ? new HopLine(tail) : null;
    }

    public HopLine then(HopLine next) {
        HopTail joined = tail.then(next.tail);
        return joined == null ? null : new HopLine(joined);
    }

    private static boolean walks(HopNode from, HopNode to) {
        return from.ground && to.ground && from.pad != null && to.pad != null && !to.jumps && to.y == from.y && to.side < 0;
    }

    public int ticks() {
        return line.length - 1;
    }

    public int least() {
        return ticks() - Arrays.stream(runs).sum();
    }

    public int parts() {
        return runs.length;
    }

    public double miss() {
        return miss;
    }

    public String text() {
        return tail.text();
    }

    public int shifted(int tick, int[] chosen) {
        int out = tick;
        for (int i = 0; i < runs.length && from[i] < tick; i++) {
            int done = tick - from[i];
            out += done >= runs[i] ? chosen[i] - runs[i] : Math.min(done, chosen[i]) - done;
        }
        return out;
    }

    public int[] lands(FastPlayer start, HopGoal goal, int ticks, int most, BooleanSupplier stopped, Landed landed) {
        int more = ticks - ticks();
        HopNode root = new HopTree(goal, start).root(line[0].scene);
        root.home = root;
        root.scene = line[0].scene;
        PriorityQueue<Runs> open = new PriorityQueue<Runs>(Comparator.comparingDouble((Runs one) -> one.miss));
        Set<List<Integer>> seen = new HashSet<List<Integer>>();
        int[] left = {most};
        miss = Double.POSITIVE_INFINITY;
        for (int i = 0; i < runs.length || i == 0; i++) {
            int[] next = runs.clone();
            int rest = more;
            for (int k = 0; k < runs.length && rest != 0; k++) {
                int at = (i + k) % runs.length;
                int by = Math.max(rest, -next[at]);
                next[at] += by;
                rest -= by;
            }
            if (rest == 0 && offers(root, start, goal, next, open, seen, left, stopped, landed)) {
                return next;
            }
        }
        while (!open.isEmpty() && left[0] > 0 && !stopped.getAsBoolean()) {
            Runs way = open.poll();
            for (int i = 0; i < runs.length; i++) {
                for (int k = 0; k < runs.length && way.runs[i] > 0; k++) {
                    int[] next = way.runs.clone();
                    next[i]--;
                    next[k]++;
                    if (k != i && offers(root, start, goal, next, open, seen, left, stopped, landed)) {
                        return next;
                    }
                }
            }
        }
        return null;
    }

    public boolean flies(FastPlayer start, HopGoal goal, int[] chosen, BooleanSupplier stopped, Landed landed) {
        HopNode root = new HopTree(goal, start).root(line[0].scene);
        root.home = root;
        root.scene = line[0].scene;
        miss = Double.POSITIVE_INFINITY;
        return offers(root, start, goal, chosen, new PriorityQueue<Runs>(Comparator.comparingDouble((Runs one) -> one.miss)), new HashSet<List<Integer>>(), new int[]{1}, stopped, landed);
    }

    private boolean offers(HopNode root, FastPlayer start, HopGoal goal, int[] next, PriorityQueue<Runs> open, Set<List<Integer>> seen, int[] left, BooleanSupplier stopped, Landed landed) {
        List<Integer> key = new ArrayList<Integer>();
        for (int one : next) {
            key.add(one);
        }
        if (left[0] <= 0 || !seen.add(key)) {
            return false;
        }
        left[0]--;
        HopNode end = after(root, next, new HopTree(goal, start));
        if (end == null) {
            return false;
        }
        HopPath path = new HopPath(start, goal, stopped);
        path.cap = MOST_SOLVES;
        Runs out = new Runs(next);
        if (path.opens(end, null) && !stopped.getAsBoolean()) {
            boolean[] taken = {false};
            path.opens(end, (keys, yaws, state) -> taken[0] |= landed.take(Arrays.copyOf(keys, keys.length), Arrays.copyOf(yaws, yaws.length), state));
            if (taken[0]) {
                return true;
            }
        }
        out.miss = path.miss;
        miss = Math.min(miss, out.miss);
        if (out.miss < Double.POSITIVE_INFINITY) {
            open.add(out);
        }
        return false;
    }

    private HopNode after(HopNode root, int[] chosen, HopTree tree) {
        HopNode at = root;
        int done = 0;
        for (int i = 0; i < from.length; i++) {
            at = tail.after(at, done, from[i]);
            for (int k = 0; at != null && k < chosen[i]; k++) {
                at = runs[i] == 0 ? walks(at, tree) : tail.next(at, from[i] + Math.min(k, runs[i] - 1));
            }
            if (at == null) {
                return null;
            }
            done = from[i] + runs[i];
        }
        return tail.after(at, done, line.length - 1);
    }

    private static HopNode walks(HopNode at, HopTree tree) {
        HopNode[] out = {null};
        tree.grow(at, at.scene, next -> {
            if (walks(at, next) && !next.hits && next.pad.height == at.pad.height && (out[0] == null || next.pad == at.pad)) {
                out[0] = next;
            }
        });
        if (out[0] != null) {
            out[0].home = at.home;
            out[0].scene = at.scene;
        }
        return out[0];
    }
}
