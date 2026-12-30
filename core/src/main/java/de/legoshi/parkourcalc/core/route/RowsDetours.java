package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.far.StepWays;
import de.legoshi.parkourcalc.core.route.far.WayShapes;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

final class RowsDetours implements HeapFloor.Eased {

    static final int LONG = 340;
    private static final int EVERY = 170;
    private static final int LEAST = 60;
    private static final int MOST_OPEN = (int) Math.max(4L, Runtime.getRuntime().maxMemory() / 125_000_000L);
    private static final int MOST_CORNERS = (int) Math.max(1L, Runtime.getRuntime().maxMemory() / 600_000_000L);
    private static final int PAUSED_SHARE = 3;
    private static final long TURN_NANOS = 300_000_000L;
    private static final long IDLE_MILLIS = 20L;
    private static final double ENOUGH = 8.0;
    private static final double LEAST_HOPE = 1.0e-3;
    private static final int LINES_LONG = 120;
    private static final int LINES_EVERY = 40;
    private static final double LINES_ROW = 0.02;
    private static final double LINES_WON = 0.5;
    private static final double LINES_SHARE = 0.01;

    static final class Window {
        private volatile RowsParts.Part part;
        private volatile StepWays.Way way;
        private volatile StepWays ways;
        private volatile JoinedCut lines;
        private Played dry;
        private double lined;
        private int won;
        private double spent;
        private double opened;
        private double hope = Double.NaN;
        private boolean busy;
        private final boolean isLines;

        private Window(RowsParts.Part part, boolean isLines) {
            this.isLines = isLines;
            lays(part);
        }

        RowsParts.Part part() {
            return part;
        }

        private void lays(RowsParts.Part next) {
            part = next;
            way = next.way();
        }

        private boolean isFirst() {
            return isLines && !part.isLost() && !isDry() && lined < part.size() * LINES_ROW + won * LINES_WON;
        }

        private boolean isDry() {
            return dry != null && dry == part.played();
        }

        private double rank() {
            if (isLines) return isDry() ? Double.POSITIVE_INFINITY : isFirst() ? lined / part.size() - 1.0 : LINES_SHARE * (1.0 + lined);
            return Double.isNaN(hope) ? 0.0 : (1.0 + spent) / Math.max(LEAST_HOPE, hope);
        }
    }

    private final WayShapes shapes = new WayShapes();
    private final List<RowsParts.Part> webs = new ArrayList<RowsParts.Part>();
    private final Set<RowsParts.Part> crossing = new HashSet<RowsParts.Part>();
    private List<Window> windows = new ArrayList<Window>();

    RowsDetours() {
        HeapFloor.eases(this);
    }

    @Override
    public synchronized void eases() {
        windows.stream().filter(window -> !window.busy).forEach(window -> {
            window.ways = null;
            window.lines = null;
        });
    }

    synchronized List<RowsParts.Part> parts() {
        List<RowsParts.Part> out = new ArrayList<RowsParts.Part>(crossing);
        windows.forEach(window -> out.add(window.part));
        return out;
    }

    synchronized boolean hasWebs() {
        return !webs.isEmpty() || !crossing.isEmpty();
    }

    synchronized void webs(List<RowsParts.Part> found) {
        webs.addAll(found);
    }

    private synchronized RowsParts.Part web() {
        while (!webs.isEmpty()) {
            if (webs.get(0).isCorner() && (crossing.stream().filter(RowsParts.Part::isCorner).count() >= MOST_CORNERS || windows.stream().anyMatch(Window::isFirst))) return null;
            RowsParts.Part next = webs.remove(0);
            if (next.isLost()) continue;
            crossing.add(next);
            return next;
        }
        return null;
    }

    private void webs(RowsParts.Part part, RouteEngine.Task task) {
        try {
            part.webs(task);
            while (part.newest().isAhead() && !part.newest().isLost() && !task.over()) pauses();
        } finally {
            synchronized (this) {
                crossing.remove(part.newest());
            }
        }
    }

    synchronized void moves(RowsParts.Whole before, RowsParts.Whole after, UnaryOperator<RowsParts.Part> heirs) {
        webs.replaceAll(part -> moves(part, before, after, heirs));
        List<RowsParts.Part> moved = crossing.stream().map(part -> part.isLost() ? part : moves(part, before, after, heirs)).collect(Collectors.toList());
        crossing.clear();
        crossing.addAll(moved);
        for (Window window : windows) {
            RowsParts.Part part = window.part;
            if (part.isLost()) {
                continue;
            }
            part.moves(before, after);
            if (!part.isLost() && !part.isAhead()) {
                window.lays(part.on(after));
            }
        }
    }

    private static RowsParts.Part moves(RowsParts.Part part, RowsParts.Whole before, RowsParts.Whole after, UnaryOperator<RowsParts.Part> heirs) {
        part.moves(before, after);
        RowsParts.Part heir = part.isLost() && part.isCorner() ? heirs.apply(part) : null;
        return heir == null ? part : heir;
    }

    synchronized void looks(RowsParts.Whole whole, List<int[]> steady, RowsParts.Maker maker) {
        List<Window> kept = new ArrayList<Window>(windows);
        kept.removeIf(window -> window.part.isLost());
        List<Window> all = new ArrayList<Window>();
        lays(whole, steady, maker, kept, all, false);
        lays(whole, steady, maker, kept, all, true);
        windows = all;
    }

    private static void lays(RowsParts.Whole whole, List<int[]> steady, RowsParts.Maker maker, List<Window> kept, List<Window> all, boolean isLines) {
        int size = isLines ? LINES_LONG : LONG;
        int every = isLines ? LINES_EVERY : EVERY;
        for (int[] span : steady) {
            for (int at = span[0]; at == span[0] || at + every < span[1]; at += every) {
                int from = at == span[0] ? at : whole.lands(at, span[0]);
                int to = span[1] - from <= size + every / 2 ? span[1] : whole.lands(from + size, from + every);
                if (to - from < LEAST) {
                    continue;
                }
                Window near = kept.stream().filter(window -> window.isLines == isLines && window.part.isNear(from, to, every / 2)).findFirst().orElse(null);
                all.add(near == null ? new Window(maker.part(from, to), isLines) : near);
                kept.remove(near);
            }
        }
    }

    void work(RouteEngine.Task task, BooleanSupplier mine, BooleanSupplier over) {
        while (!over.getAsBoolean()) {
            RowsParts.Part web = mine.getAsBoolean() ? web() : null;
            if (web != null) {
                webs(web, task);
                continue;
            }
            Window window = mine.getAsBoolean() ? next() : null;
            if (window == null) {
                pauses();
                continue;
            }
            if (window.isLines) {
                lines(window, task, over);
                continue;
            }
            long began = System.nanoTime();
            try {
                StepWays ways = window.ways == null ? ways(window, task) : window.ways;
                window.ways = ways;
                long until = System.nanoTime() + TURN_NANOS;
                ways.work(() -> System.nanoTime() > until || over.getAsBoolean());
                window.hope = ways.hope();
            } finally {
                ends(window, (System.nanoTime() - began) / 1.0e9);
            }
        }
    }

    private void lines(Window window, RouteEngine.Task task, BooleanSupplier over) {
        long began = System.nanoTime();
        int had = window.part.way().ticks();
        try {
            RowsParts.Part part = window.part;
            if (window.lines == null) window.lines = new JoinedCut(new HopScenes(), part.worlds(), part.goal(), false);
            RouteEngine.Task own = task.to(part.goal(), part.worlds(), part.start(), () -> window.part.way().ticks(), over).on(1);
            boolean any = true;
            while (any && !over.getAsBoolean() && System.nanoTime() - began < TURN_NANOS) {
                Played now = window.part.played();
                any = window.lines.next(() -> window.part.played(), own, (keys, yaws) -> window.part.takes(keys, yaws));
                window.dry = any ? null : now;
            }
        } finally {
            synchronized (this) {
                window.busy = false;
                window.way = window.part.way();
                window.won += Math.max(0, had - window.way.ticks());
                window.lined += (System.nanoTime() - began) / 1.0e9;
            }
        }
    }

    private static void pauses() {
        try {
            Thread.sleep(IDLE_MILLIS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    synchronized List<Window> windows() {
        return new ArrayList<Window>(windows);
    }

    private StepWays ways(Window window, RouteEngine.Task task) {
        RowsParts.Part part = window.part;
        FastPlayer from = part.start();
        HopScenes scenes = new HopScenes();
        scenes.covers(part.world(), window.way.states());
        RouteEngine.Task own = task.to(part.goal(), part.worlds(), from, () -> window.way.ticks(), () -> false).on(1);
        return new StepWays(own, scenes, () -> window.way, (keys, yaws) -> {
            RowsParts.Part now = window.part;
            if (!now.takes(keys, yaws)) {
                return false;
            }
            window.way = now.way();
            return true;
        }, PAUSED_SHARE * Math.max(1, Math.min(MOST_OPEN, windows().size())), shapes).withChainsSoon();
    }

    private synchronized Window next() {
        List<Window> idle = windows.stream().filter(window -> !window.busy && !window.part.isLost()).collect(Collectors.toList());
        Window next = idle.stream().filter(window -> !window.isDry()).min(Comparator.comparingDouble(Window::rank)).orElse(null);
        if (next != null && !next.isLines && next.ways == null && windows.stream().filter(window -> window.ways != null || window.busy && !window.isLines).count() >= MOST_OPEN) {
            Window done = idle.stream().filter(window -> window.ways != null && window.spent - window.opened >= ENOUGH).max(Comparator.comparingDouble(Window::rank)).orElse(null);
            if (done == null) {
                next = idle.stream().filter(window -> window.ways != null).min(Comparator.comparingDouble(Window::rank)).orElse(null);
            } else {
                done.ways = null;
            }
        }
        if (next != null) {
            next.busy = true;
            next.opened = next.ways == null ? next.spent : next.opened;
        }
        return next;
    }

    private synchronized void ends(Window window, double seconds) {
        window.busy = false;
        window.spent += seconds;
    }
}
