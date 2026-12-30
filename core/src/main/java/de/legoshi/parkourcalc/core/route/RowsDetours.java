package de.legoshi.parkourcalc.core.route;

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
import java.util.stream.Collectors;

final class RowsDetours implements HeapFloor.Eased {

    static final int LONG = 340;
    private static final int EVERY = 170;
    private static final int LEAST = 60;
    private static final int MOST_OPEN = (int) Math.max(4L, Runtime.getRuntime().maxMemory() / 125_000_000L);
    private static final int PAUSED_SHARE = 3;
    private static final long TURN_NANOS = 300_000_000L;
    private static final long IDLE_MILLIS = 20L;
    private static final double ENOUGH = 8.0;
    private static final double LEAST_HOPE = 1.0e-3;

    static final class Window {
        private volatile RowsParts.Part part;
        private volatile StepWays.Way way;
        private volatile StepWays ways;
        private double spent;
        private double opened;
        private double hope = Double.NaN;
        private boolean busy;

        private Window(RowsParts.Part part) {
            lays(part);
        }

        RowsParts.Part part() {
            return part;
        }

        private void lays(RowsParts.Part next) {
            part = next;
            way = next.way();
        }

        private double rank() {
            return Double.isNaN(hope) ? 0.0 : (1.0 + spent) / Math.max(LEAST_HOPE, hope);
        }
    }

    private final WayShapes shapes = new WayShapes();
    private final List<RowsParts.Part> crawls = new ArrayList<RowsParts.Part>();
    private final Set<RowsParts.Part> crawling = new HashSet<RowsParts.Part>();
    private List<Window> windows = new ArrayList<Window>();

    RowsDetours() {
        HeapFloor.eases(this);
    }

    @Override
    public synchronized void eases() {
        windows.stream().filter(window -> !window.busy).forEach(window -> window.ways = null);
    }

    synchronized List<RowsParts.Part> parts() {
        List<RowsParts.Part> out = new ArrayList<RowsParts.Part>(crawling);
        windows.forEach(window -> out.add(window.part));
        return out;
    }

    synchronized boolean crawls() {
        return !crawls.isEmpty() || !crawling.isEmpty();
    }

    synchronized void crawls(List<RowsParts.Part> found) {
        crawls.addAll(found);
    }

    private synchronized RowsParts.Part crawl() {
        while (!crawls.isEmpty()) {
            RowsParts.Part next = crawls.remove(0);
            if (next.isLost()) continue;
            crawling.add(next);
            return next;
        }
        return null;
    }

    private void crawls(RowsParts.Part part, RouteEngine.Task task) {
        try {
            part.crawls(task, 1);
            while (part.isAhead() && !part.isLost() && !task.over()) pauses();
        } finally {
            synchronized (this) {
                crawling.remove(part);
            }
        }
    }

    synchronized void moves(RowsParts.Whole before, RowsParts.Whole after) {
        crawls.forEach(part -> part.moves(before, after));
        crawling.stream().filter(part -> !part.isLost()).forEach(part -> part.moves(before, after));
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

    synchronized void looks(RowsParts.Whole whole, List<int[]> steady, RowsParts.Maker maker) {
        List<Window> kept = new ArrayList<Window>(windows);
        kept.removeIf(window -> window.part.isLost());
        List<Window> all = new ArrayList<Window>();
        for (int[] span : steady) {
            for (int at = span[0]; at == span[0] || at + EVERY < span[1]; at += EVERY) {
                int from = at == span[0] ? at : whole.lands(at, span[0]);
                int to = span[1] - from <= LONG + EVERY / 2 ? span[1] : whole.lands(from + LONG, from + EVERY);
                if (to - from < LEAST) {
                    continue;
                }
                Window near = kept.stream().filter(window -> window.part.isNear(from, to, EVERY / 2)).findFirst().orElse(null);
                all.add(near == null ? new Window(maker.part(from, to)) : near);
                kept.remove(near);
            }
        }
        windows = all;
    }

    void work(RouteEngine.Task task, BooleanSupplier mine, BooleanSupplier over) {
        while (!over.getAsBoolean()) {
            RowsParts.Part crawl = mine.getAsBoolean() ? crawl() : null;
            if (crawl != null) {
                crawls(crawl, task);
                continue;
            }
            Window window = mine.getAsBoolean() ? next() : null;
            if (window == null) {
                pauses();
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
        Window next = idle.stream().min(Comparator.comparingDouble(Window::rank)).orElse(null);
        if (next != null && next.ways == null && windows.stream().filter(window -> window.ways != null || window.busy).count() >= MOST_OPEN) {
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
