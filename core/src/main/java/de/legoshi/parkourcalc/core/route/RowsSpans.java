package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.far.StepWorlds;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.wild.RouteWild;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class RowsSpans {

    private static final double SPAN_TICKS = 12.0;
    private static final double SPAN_NANOS = 5.0e6;
    private static final double ROUND = 1.0e4;
    private static final int LEAST = 2;
    private static final int EASY_LANDINGS = 3;
    private static final double HARDER = 2.0;
    private static final double RUNG_EASE = 3.0;
    private static final double LEAD_EASE = 2.0;
    private static final double ROOM = 5.0;
    private static final double LEAST_ROOM = 0.5;
    private static final int WILD_ROUNDS = 2;
    private static final int WILD_LANDINGS = 2;
    private static final double FIRST_EASE = 0.1;
    private static final double MOST_YIELD = 8.0;
    private static final double WILD_EASE = 0.25;
    private static final double SPRINT_SPEED = 0.36;
    private static final double CLIMB_SPEED = 0.118;
    private static final double REFUSED = 1.0;
    private static final double MOST_NANOS = 1.0e10;
    private static final long LATE_NANOS = 1_000_000_000L;
    private static final int MOST_RESTING = 200;
    private static final long MOST_NODES = Runtime.getRuntime().maxMemory() / 12_000L;

    static final class Known {
        private Asked running;
        private long until;
        private int proven;
        private double guess;
        private double due;
        final Asked hops;
        final Asked wild = new Asked(0);
        private final List<RowsCut.Arrival> arrivals = new ArrayList<RowsCut.Arrival>();
        private final List<Span> spans = new ArrayList<Span>(2);
        RouteHops search;
        RouteWild runs;

        private Known(int level) {
            hops = new Asked(level);
        }

        private long nodes() {
            RouteHops kept = search;
            return kept == null ? 0L : kept.size();
        }

        private void forgets() {
            search = null;
            runs = null;
            hops.used = 0L;
            wild.used = 0L;
        }
    }

    static final class Memory {
        private final Map<List<Object>, Known> all = new ConcurrentHashMap<List<Object>, Known>();
        private final Set<Known> resting = new HashSet<Known>();
        private final boolean isShared;

        Memory(boolean isShared) {
            this.isShared = isShared;
        }

        synchronized void turns() {
            for (Known one : resting) one.due = Double.POSITIVE_INFINITY;
        }

        private synchronized void wakes(Known known) {
            resting.remove(known);
        }

        private synchronized void looks(Set<Known> mine) {
            for (Known one : resting) if (mine.contains(one)) one.due = Double.POSITIVE_INFINITY;
        }

        private synchronized List<Known> rests(Known known, int sharers) {
            List<Known> gone = new ArrayList<Known>();
            resting.add(known);
            long nodes = resting.stream().mapToLong(Known::nodes).sum();
            while (resting.size() > MOST_RESTING / sharers || nodes > HeapFloor.room(MOST_NODES / sharers)) {
                Known one = Collections.max(resting, Comparator.comparingDouble(rest -> rest.due));
                nodes -= one.nodes();
                one.forgets();
                gone.add(one);
                resting.remove(one);
            }
            return gone;
        }
    }

    static final class Asked {
        private final int begins;
        private int level;
        private boolean done;
        private long used;

        private Asked(int level) {
            begins = level;
            this.level = level;
        }

        private boolean isNew(int level) {
            return level == begins;
        }

        private double nanos(double whole, int level) {
            return whole * Math.pow(2.0, level);
        }
    }

    static final class Span {
        final Known known;
        final Asked asked;
        final int from;
        final int to;
        final RowsCut.Arrival lead;
        private final double ease;
        private final double whole;
        private final int ticks;
        private int at;
        long nanos;

        private Span(Known known, Asked asked, int from, int to, RowsCut.Arrival lead, int ticks, double ease) {
            this.known = known;
            this.asked = asked;
            this.from = from;
            this.to = to;
            this.lead = lead;
            this.ease = ease;
            this.ticks = ticks;
            whole = whole(ticks);
        }

        boolean isWild() {
            return asked == known.wild;
        }

        private double rank() {
            if (known.running != null && System.nanoTime() - known.until > 0L) return Double.POSITIVE_INFINITY;
            int level = asked == known.running ? asked.level + 1 : asked.level;
            double nanos = asked.nanos(whole, level);
            if (asked.done || nanos >= MOST_NANOS || isWild() && level >= WILD_ROUNDS) return Double.POSITIVE_INFINITY;
            double rest = nanos - asked.used;
            if (isWild()) return rest * ease * WILD_EASE * Math.pow(2.0, level);
            double room = known.proven > 0 ? ticks - known.proven : Math.max(ROOM, ticks - known.guess);
            double share = ROOM / Math.max(LEAST_ROOM, room);
            return rest * ease * (asked.isNew(level) ? FIRST_EASE : 1.0) * (1.0 + REFUSED * known.arrivals.size()) * (share < 1.0 && ease <= 1.0 && known.guess < ticks ? share * share : share);
        }
    }

    private static double guess(FastPlayer from, FastPlayer to) {
        return Math.max(Far.of(from.posX - to.posX, from.posZ - to.posZ) / SPRINT_SPEED, (to.posY - from.posY) / CLIMB_SPEED);
    }

    private static double whole(int ticks) {
        double size = ticks / SPAN_TICKS;
        return SPAN_NANOS * size * size;
    }

    private static final class Pair {
        private final Known known;
        private final int from;
        private final int b;
        private final boolean wild;
        private final double ease;

        private Pair(Known known, int from, int b, boolean wild, double ease) {
            this.known = known;
            this.from = from;
            this.b = b;
            this.wild = wild;
            this.ease = ease;
        }
    }

    private static final class Least {
        private final Played way;
        private final double rank;

        private Least(Played way, double rank) {
            this.way = way;
            this.rank = rank;
        }
    }

    private final FastWorld[] worlds;
    private final Memory memory;
    private final Set<Known> mine = new HashSet<Known>();
    private final Set<Known> running = new HashSet<Known>();
    private final RowsYield runs = new RowsYield();
    private final RowsYield hops = new RowsYield();
    private volatile Least least;
    private Played way;
    private List<Span> spans = new ArrayList<Span>();
    private double[] ranks = new double[0];
    private Played paired;
    private List<Integer> joints;
    private List<Pair> pairs;
    boolean keepsEnd;
    int sharers = 1;

    RowsSpans(FastWorld[] worlds) {
        this(worlds, new Memory(false));
    }

    RowsSpans(FastWorld[] worlds, Memory memory) {
        this.memory = memory;
        this.worlds = worlds;
    }

    synchronized Span next(Played now) {
        if (now != way) {
            way = now;
            memory.looks(mine);
            lays(now);
        }
        running.forEach(this::ranks);
        double later = hops.over(runs, MOST_YIELD);
        Span out = null;
        double first = Double.POSITIVE_INFINITY;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < ranks.length; i++) {
            double rank = spans.get(i).isWild() ? ranks[i] * later : ranks[i];
            first = Math.min(first, rank);
            if (rank < best && spans.get(i).known.running == null) {
                best = rank;
                out = spans.get(i);
            }
        }
        least = new Least(now, first);
        if (out != null) {
            long nanos = (long) out.asked.nanos(out.whole, out.asked.level);
            out.nanos = Math.max(1L, nanos - out.asked.used);
            out.asked.used = nanos;
            out.known.running = out.asked;
            out.known.until = System.nanoTime() + LATE_NANOS + 2L * out.nanos;
            memory.wakes(out.known);
            running.add(out.known);
        }
        return out;
    }

    private void lays(Played now) {
        if (now != paired) {
            paired = now;
            joints = joints(now, worlds);
            pairs = pairs(now);
        }
        mine.clear();
        spans = spans(now);
        spans.removeIf(span -> span.rank() == Double.POSITIVE_INFINITY && span.known.running == null);
        ranks = new double[spans.size()];
        for (int i = 0; i < ranks.length; i++) {
            Span span = spans.get(i);
            span.at = i;
            if (mine.add(span.known)) span.known.spans.clear();
            span.known.spans.add(span);
            ranks(span);
        }
    }

    private void ranks(Known known) {
        if (mine.contains(known)) known.spans.forEach(this::ranks);
    }

    private void ranks(Span span) {
        ranks[span.at] = span.rank();
        span.known.due = span.isWild() ? span.known.due : ranks[span.at];
    }

    boolean isThrough(Played now) {
        return isThrough(now, Double.MAX_VALUE);
    }

    boolean isThrough(Played now, double nanos) {
        Least seen = least;
        return seen != null && seen.way == now && seen.rank > nanos;
    }

    synchronized void ends(Span span, boolean done, List<RowsCut.Arrival> arrivals, int saved) {
        Known known = span.known;
        (span.isWild() ? runs : hops).adds(saved, span.nanos);
        for (RowsCut.Arrival next : arrivals) {
            if (next.joins(known.arrivals)) {
                way = null;
                least = null;
            }
        }
        known.running = null;
        running.remove(known);
        known.proven = known.search == null ? 0 : known.search.provenTicks();
        span.asked.level++;
        span.asked.done |= done;
        if (known.hops.done) known.search = null;
        if (known.wild.level >= WILD_ROUNDS) known.runs = null;
        known.due = span.isWild() ? known.due : span.rank();
        ranks(known);
        for (Known one : memory.rests(known, memory.isShared ? 1 : sharers)) ranks(one);
    }

    private List<Pair> pairs(Played way) {
        List<Pair> out = new ArrayList<Pair>();
        for (int a = 0; a < joints.size(); a++) {
            int from = joints.get(a);
            int landings = 0;
            for (int b = a + 1; b < joints.size() && whole(joints.get(b) - from) < MOST_NANOS; b++) {
                int to = joints.get(b);
                boolean lands = lands(way, to);
                landings += lands ? 1 : 0;
                if (to - from < LEAST || !ends(way, to, worlds) || keepsEnd && to == way.keys.length) continue;
                Known known = memory.all.computeIfAbsent(name(way, from, to), key -> new Known(1));
                known.guess = keepsEnd ? guess(way.states[from], way.states[to]) : to - from;
                double ease = Math.pow(HARDER, Math.max(0, landings - 1) + Math.max(0, landings - EASY_LANDINGS)) * (lands ? 1.0 : RUNG_EASE);
                out.add(new Pair(known, from, b, lands && landings <= WILD_LANDINGS, ease));
            }
        }
        return out;
    }

    private List<Span> spans(Played way) {
        List<Span> out = new ArrayList<Span>();
        for (Pair pair : pairs) {
            Known known = pair.known;
            int from = pair.from;
            int to = joints.get(pair.b);
            out.add(new Span(known, known.hops, from, to, null, to - from, pair.ease));
            if (pair.wild) out.add(new Span(known, known.wild, from, to, null, to - from, pair.ease));
            goesOn(out, way, known, from, pair.b, 1.0 / LEAD_EASE);
        }
        return out;
    }

    private void goesOn(List<Span> out, Played way, Known known, int from, int b, double ease) {
        int to = joints.get(b);
        int then = b + 1;
        while (then < joints.size() && (joints.get(then) - to < LEAST || !ends(way, joints.get(then), worlds))) then++;
        if (then == joints.size()) return;
        int onward = joints.get(then);
        known.arrivals.sort(Comparator.comparingInt(RowsCut.Arrival::ticks));
        for (int i = 0; i < known.arrivals.size(); i++) {
            RowsCut.Arrival lead = known.arrivals.get(i);
            Known next = memory.all.computeIfAbsent(Arrays.<Object>asList(lead, name(way, to, onward)), key -> new Known(Math.max(0, known.hops.level - 1)));
            int ahead = to - from - lead.ticks();
            out.add(new Span(next, next.hops, from, onward, lead, onward - from - lead.ticks(), ease * (i + 1) / (ahead * ahead)));
            goesOn(out, way, next, from, then, ease * (i + 1));
        }
    }

    private List<Object> name(Played way, int from, int to) {
        FastPlayer p = way.states[from];
        FastPlayer q = way.states[to];
        return Arrays.<Object>asList(to - from, to == way.keys.length, ModelReplay.seen(worlds, from, to), round(p.posX), round(p.posY), round(p.posZ), round(p.motionX), round(p.motionZ),
                round(q.posX), round(q.posY), round(q.posZ), round(q.motionX), round(q.motionZ));
    }

    private static long round(double value) {
        return Math.round(value * ROUND);
    }

    static List<Integer> joints(Played way, FastWorld[] worlds) {
        List<Integer> joints = new ArrayList<Integer>();
        joints.add(0);
        for (int i = 1; i < way.keys.length; i++) {
            FastPlayer p = way.states[i];
            FastPlayer before = way.states[i - 1];
            if (p.onGround ? !before.onGround : p.inWater && !before.inWater || hangs(way, i, worlds) && !hangs(way, i - 1, worlds) || holds(way, i, worlds) && !holds(way, i - 1, worlds)) {
                joints.add(i);
            }
        }
        joints.add(way.keys.length);
        return joints;
    }

    static boolean lands(Played way, int tick) {
        return tick == way.keys.length || way.states[tick].onGround;
    }

    private static boolean ends(Played way, int tick, FastWorld[] worlds) {
        return lands(way, tick) || holds(way, tick, worlds);
    }

    private static boolean holds(Played way, int tick, FastWorld[] worlds) {
        return way.states[tick].collidedHorizontally && !way.states[tick].inWater && !way.states[tick].onGround && hangs(way, tick, worlds);
    }

    private static boolean hangs(Played way, int tick, FastWorld[] worlds) {
        return tick < way.keys.length && StepWorlds.climbs(way.states[tick], ModelReplay.at(worlds, tick));
    }

    static int place(Played way, FastPlayer p, int since) {
        for (int i = since; i < way.states.length; i++) {
            if (way.states[i].isAt(p)) {
                return i;
            }
        }
        return -1;
    }
}
