package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public final class LineWays implements HeapFloor.Eased {

    public interface Joins {
        boolean joins(FastPlayer[] route, int from, int to, int[] keys, float[] yaws);
    }

    private static final class Part {
        private final FastWorld world;
        private final LineReach.Pieces pieces;
        private List<LineWindow> windows = new ArrayList<LineWindow>();

        private Part(FastWorld world, LineReach.Pieces pieces) {
            this.world = world;
            this.pieces = pieces;
        }
    }

    private static final int AGAIN = 3;

    private final HopScenes scenes;
    private final HopGoal goal;
    private final int presses;
    private final Map<FastWorld, Part> parts = new IdentityHashMap<FastWorld, Part>();
    private final ThreadLocal<LineDesk> desks = ThreadLocal.withInitial(LineDesk::new);
    private FastPlayer[] seen;
    private int busy;

    public LineWays(HopScenes scenes, HopGoal goal, int presses) {
        this.scenes = scenes;
        this.goal = goal;
        this.presses = presses;
        HeapFloor.eases(this);
    }

    @Override
    public synchronized void eases() {
        parts.values().forEach(part -> part.pieces.eases());
    }

    public boolean work(FastWorld[] worlds, Supplier<FastPlayer[]> route, BooleanSupplier over, Joins joins) {
        LineWindow[] window = new LineWindow[1];
        LineWindow.Job job;
        synchronized (this) {
            looks(worlds, route.get());
            job = next(window);
            if (job == null) {
                return false;
            }
            busy++;
        }
        try {
            LineWindow at = window[0];
            job.runs(desks.get(), () -> at.gone || over.getAsBoolean(), (from, to, keys, yaws) -> {
                for (int again = 0; again < AGAIN; again++) {
                    FastPlayer[] now = route.get();
                    int moved;
                    synchronized (this) {
                        looks(worlds, now);
                        moved = at.moved;
                    }
                    if (at.gone) {
                        return false;
                    }
                    if (joins.joins(now, from + moved, to + moved, keys, yaws)) {
                        return true;
                    }
                    if (route.get() == now) {
                        return false;
                    }
                }
                return false;
            });
        } finally {
            synchronized (this) {
                busy--;
            }
        }
        return true;
    }

    public synchronized boolean isThrough() {
        return seen != null && busy == 0 && parts.values().stream().allMatch(part -> part.windows.stream().allMatch(LineWindow::isThrough));
    }

    private LineWindow.Job next(LineWindow[] window) {
        for (int turn = 0; turn < LineWindow.turns(); turn++) {
            for (Part part : parts.values()) {
                synchronized (part.pieces) {
                    for (LineWindow one : part.windows) {
                        LineWindow.Job job = one.next(turn);
                        if (job != null) {
                            window[0] = one;
                            return job;
                        }
                    }
                }
            }
        }
        return null;
    }

    private void looks(FastWorld[] worlds, FastPlayer[] states) {
        if (states == seen) {
            return;
        }
        int[] shifts = {0, seen == null ? 0 : states.length - seen.length};
        seen = states;
        int last = states.length - 1;
        Map<FastWorld, List<LineWindow>> all = new IdentityHashMap<FastWorld, List<LineWindow>>();
        int from = 0;
        while (from < last) {
            FastWorld world = ModelReplay.at(worlds, from);
            int to = from;
            while (to < last && ModelReplay.at(worlds, to + 1) == world) {
                to++;
            }
            Part part = parts.computeIfAbsent(world, key -> new Part(key, pieces(key, states)));
            all.computeIfAbsent(world, key -> new ArrayList<LineWindow>()).addAll(windows(part, states, from, to, shifts));
            from = to + 1;
        }
        for (Part part : parts.values()) {
            List<LineWindow> now = all.getOrDefault(part.world, new ArrayList<LineWindow>());
            part.windows.stream().filter(one -> !now.contains(one)).forEach(one -> one.gone = true);
            part.windows = now;
        }
    }

    private LineReach.Pieces pieces(FastWorld world, FastPlayer[] states) {
        LinePlans plans = new LinePlans(scenes, world, Collections.singletonList(states));
        plans.goal = goal == null ? null : new LinePlans.Goal(goal);
        return new LineReach.Pieces(plans, states[0], presses);
    }

    private static List<LineWindow> windows(Part part, FastPlayer[] states, int from, int to, int[] shifts) {
        List<LineWindow> out = new ArrayList<LineWindow>();
        Set<Integer> covered = new HashSet<Integer>();
        for (LineWindow one : part.windows) {
            for (int shift : shifts) {
                int moved = one.moved + shift;
                if (one.first + moved >= from && one.last + moved <= to && !out.contains(one) && one.fits(states, moved)) {
                    one.moved = moved;
                    out.add(one);
                    one.rows().forEach(row -> covered.add(row + moved));
                }
            }
        }
        LineReach reach = new LineReach(part.pieces, states, from, to);
        List<Integer> now = new ArrayList<Integer>();
        List<LineWindow> fresh = new ArrayList<LineWindow>();
        for (int at : reach.landings) {
            if (covered.contains(at) || !reach.isKnown(at)) {
                continue;
            }
            if (!now.isEmpty() && at >= now.get(0) + LineWindow.STARTS) {
                fresh.add(new LineWindow(reach, part.pieces, now, 1));
                now = new ArrayList<Integer>();
            }
            now.add(at);
        }
        if (!now.isEmpty()) {
            fresh.add(new LineWindow(reach, part.pieces, now, 1));
        }
        Collections.shuffle(fresh, new Random(states.length));
        out.addAll(fresh);
        return out;
    }
}
