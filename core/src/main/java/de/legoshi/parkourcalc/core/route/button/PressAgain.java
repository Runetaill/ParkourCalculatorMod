package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Once;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

final class PressAgain {

    private static final double SPAN_TICKS = 12.0;
    private static final double SPAN_NANOS = 1.0e8;
    private static final long WAIT_MILLIS = 20L;
    private static final int MOST_HERE = 2;
    private static final long MOST_NODES = Math.min(400_000L, Runtime.getRuntime().maxMemory() / 8_000L);
    private static final int FIRST_SHARE = 3;
    private static final double APART = 0.1;
    private static final double SAME = 1.0e-6;
    private static final double NEAR = 0.8;

    private static final class Source {
        private final PressWay way;
        private volatile PressShorten.Span span;
        private final boolean bySince;
        private PressTimes times;
        private int turns;
        private int least;
        private boolean busy;
        private boolean spent;

        private Source(PressWay way, boolean bySince) {
            this.way = way;
            this.bySince = bySince;
        }

        private Source(PressShorten.Span span) {
            this(null, false);
            this.span = span;
        }
    }

    private final RouteEngine.Task task;
    private final PressWay start;
    private final Supplier<PressWay> best;
    private final IntSupplier limit;
    private final BiFunction<PressWay, Boolean, PressTimes> plans;
    private final PressShorten parts;
    private final BiFunction<FastWorld, FastPlayer, List<PressedBlocks>> buttons;
    private final List<Source> reached = new ArrayList<Source>();
    private Map<List<Object>, Source> known = new HashMap<List<Object>, Source>();
    private final Map<PressWay, List<Source>> stood = new IdentityHashMap<PressWay, List<Source>>();
    private List<Source> joints = new ArrayList<Source>();
    private PressWay last;
    private Source main;
    private final long[] spent = new long[2];

    PressAgain(RouteEngine.Task task, PressWay start, Supplier<PressWay> best, IntSupplier limit, BiFunction<PressWay, Boolean, PressTimes> plans,
               PressShorten parts, BiFunction<FastWorld, FastPlayer, List<PressedBlocks>> buttons) {
        this.parts = parts;
        this.buttons = buttons;
        this.task = task;
        this.start = start;
        this.best = best;
        this.limit = limit;
        this.plans = plans;
        reached.add(new Source(start, true));
    }

    synchronized void adds(PressWay way) {
        reached.add(new Source(way, false));
        notifyAll();
    }

    private List<Source> onward(PressWay before) {
        List<Source> out = parts.onward(last, before).stream().map(Source::new).collect(Collectors.toList());
        joints.addAll(out);
        return out;
    }

    private synchronized void stands(PressWay way) {
        List<PressWay> here = stood.keySet().stream().filter(other -> beside(other, way)).sorted(Comparator.comparingInt(other -> other.keys.length)).collect(Collectors.toList());
        if (here.stream().anyMatch(other -> other.keys.length <= way.keys.length && PressShorten.apart(other.player, way.player) < APART)) {
            return;
        }
        if (here.size() >= MOST_HERE) {
            PressWay worst = here.get(here.size() - 1);
            if (worst.keys.length <= way.keys.length) {
                return;
            }
            joints.removeAll(stood.remove(worst));
        }
        stood.put(way, onward(way));
        notifyAll();
    }

    private static boolean beside(PressWay one, PressWay other) {
        return Math.abs(one.player.posY - other.player.posY) < SAME && Math.abs(one.player.posX - other.player.posX) < NEAR && Math.abs(one.player.posZ - other.player.posZ) < NEAR;
    }

    void work(int hands, BooleanSupplier over) throws InterruptedException {
        while (!over.getAsBoolean()) {
            Source source = next();
            if (source == null) {
                continue;
            }
            long until = System.nanoTime() + nanos(source) / hands;
            boolean isFirst = best.get() == null;
            try {
                source.times = source.times != null ? source.times : source.span == null ? plans.apply(source.way, source.bySince) : parts.times(source.span, () -> source.span, buttons, this::stands);
                source.spent = source.times.run(() -> over.getAsBoolean() || System.nanoTime() > until || isFirst && best.get() != null, task.awake(() -> hands), hands, task::beside);
            } finally {
                synchronized (this) {
                    source.turns++;
                    source.least = source.times == null ? 0 : source.times.least();
                    source.busy = false;
                    forgets();
                }
            }
        }
    }

    private void forgets() {
        List<Source> all = Stream.concat(reached.stream(), joints.stream()).filter(source -> source.times != null).sorted(Once.by(this::rank)).collect(Collectors.toList());
        long most = best.get() == null ? MOST_NODES / FIRST_SHARE : MOST_NODES;
        long nodes = 0L;
        for (Source source : all) {
            nodes += source.times.size();
            if (nodes > HeapFloor.room(most) && !source.busy && source != main) {
                source.times = null;
            }
        }
    }

    private int left(Source source) {
        return source.span == null ? limit.getAsInt() - source.way.keys.length : source.span.left();
    }

    private long nanos(Source source) {
        int left = left(source);
        double size = left / SPAN_TICKS;
        return (long) (SPAN_NANOS * size * size) << source.turns;
    }

    private boolean isLong() {
        return last != null && limit.getAsInt() > PressTimes.MOST_TICKS;
    }

    private double rank(Source source) {
        int left = left(source);
        return (nanos(source) << (isLong() ? source.turns : 0)) / (double) Math.max(1, left - source.least);
    }

    private synchronized Source next() throws InterruptedException {
        joints();
        Source out = main != null && !main.busy && !main.spent && spent[1] <= spent[0] ? main : null;
        for (Source one : last == null ? reached : out != null ? Collections.<Source>emptyList() : joints) {
            if (!one.busy && !one.spent && left(one) > 1 && (last == null || left(one) <= (isLong() ? PressShorten.PART_TICKS : PressTimes.MOST_TICKS)) && (out == null || rank(one) < rank(out))) {
                out = one;
            }
        }
        if (out == null) {
            wait(WAIT_MILLIS);
        } else {
            out.busy = true;
            spent[out == main ? 1 : 0] += nanos(out);
        }
        return out;
    }

    private void joints() {
        PressWay way = best.get();
        if (way == last || way == null) {
            return;
        }
        last = way;
        joints = new ArrayList<Source>();
        Map<List<Object>, Source> old = known;
        known = new HashMap<List<Object>, Source>();
        FastPlayer[] states = ModelReplay.states(way.over(start.worlds, 0), 0, start.player, way.keys, way.yaws);
        for (int row : ModelReplay.landings(states)) {
            if (row > 0 && row < way.keys.length) {
                PressWay before = way.cut(start, row);
                List<Object> name = Arrays.<Object>asList(row, before.player.posX, before.player.posZ, before.clicks());
                known.put(name, old.getOrDefault(name, new Source(before, false)));
            }
        }
        parts.timed(way).forEach((name, span) -> {
            Source source = old.getOrDefault(name, new Source(span));
            source.span = span;
            known.put(name, source);
        });
        joints.addAll(known.values());
        main = !isLong() ? null : known.values().stream().filter(source -> source.span != null).max(Comparator.<Source>comparingInt(source -> source.span.clicks()).thenComparingInt(this::left)).orElse(null);
        stood.replaceAll((before, sources) -> onward(before));
    }
}
