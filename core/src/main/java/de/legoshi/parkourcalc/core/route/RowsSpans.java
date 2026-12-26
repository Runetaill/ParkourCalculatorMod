package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.far.StepWorlds;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.wild.RouteWild;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class RowsSpans {

    private static final double SPAN_TICKS = 12.0;
    private static final double SPAN_NANOS = 5.0e6;
    private static final double SAME = 1.0e-5;
    private static final double ROUND = 1.0e4;
    private static final int LEAST = 2;
    private static final int MOST_LEVEL = 24;
    private static final int MOST_RESTING = 60;
    private static final int MOST_NODES = 1_500_000;

    static final class Known {
        private int level;
        private boolean busy;
        private boolean done;
        long used;
        RowsCut.Arrival next;
        RouteHops hops;
        RouteWild wild;

        private long nanos(long whole) {
            return level > MOST_LEVEL ? Long.MAX_VALUE : whole << level;
        }
    }

    static final class Span {
        final Known known;
        final int from;
        final int to;
        private final long whole;
        long nanos;

        private Span(Known known, int from, int to) {
            this.known = known;
            this.from = from;
            this.to = to;
            double size = (to - from) / SPAN_TICKS;
            whole = (long) (SPAN_NANOS * size * size);
        }
    }

    private final FastWorld[] worlds;
    private final Map<List<Object>, Known> all = new HashMap<List<Object>, Known>();
    private final Set<Known> resting = new LinkedHashSet<Known>();
    private Played way;
    private List<Span> spans = new ArrayList<Span>();

    RowsSpans(FastWorld[] worlds) {
        this.worlds = worlds;
    }

    synchronized Span next(Played now, long most) {
        if (now != way) {
            way = now;
            spans = spans(now);
        }
        Span out = null;
        long least = Long.MAX_VALUE;
        for (Span span : spans) {
            long nanos = span.known.busy || span.known.done ? Long.MAX_VALUE : span.known.nanos(span.whole);
            long rank = nanos - span.known.used >> (span.known.next == null ? 0 : 2);
            if (nanos < most && rank < least) {
                least = rank;
                out = span;
            }
        }
        if (out != null) {
            out.nanos = out.known.nanos(out.whole);
            out.known.busy = true;
            resting.remove(out.known);
        }
        return out;
    }

    synchronized void ends(Span span, boolean done) {
        Known known = span.known;
        known.busy = false;
        known.level++;
        known.done |= done;
        if (done) {
            known.hops = null;
            known.wild = null;
            return;
        }
        resting.add(known);
        int nodes = resting.stream().mapToInt(one -> one.hops == null ? 0 : one.hops.size()).sum();
        for (Iterator<Known> oldest = resting.iterator(); oldest.hasNext() && (resting.size() > MOST_RESTING || nodes > MOST_NODES); ) {
            Known one = oldest.next();
            nodes -= one.hops == null ? 0 : one.hops.size();
            one.hops = null;
            one.wild = null;
            one.used = 0L;
            oldest.remove();
        }
    }

    private List<Span> spans(Played way) {
        List<Integer> joints = joints(way, worlds);
        List<Span> out = new ArrayList<Span>();
        for (int a = 0; a < joints.size(); a++) {
            for (int b = a + 1; b < joints.size(); b++) {
                int from = joints.get(a);
                int to = joints.get(b);
                if (to - from >= LEAST && !hangs(way, to, worlds)) {
                    out.add(new Span(all.computeIfAbsent(name(way, from, to), key -> new Known()), from, to));
                }
            }
        }
        return out;
    }

    private List<Object> name(Played way, int from, int to) {
        FastPlayer p = way.states[from];
        FastPlayer q = way.states[to];
        return Arrays.<Object>asList(to - from, to == way.keys.length, worlds.length == 1 ? 0 : from, round(p.posX), round(p.posY), round(p.posZ), round(p.motionX), round(p.motionZ),
                round(q.posX), round(q.posY), round(q.posZ), round(q.motionX), round(q.motionZ));
    }

    private static long round(double value) {
        return Math.round(value * ROUND);
    }

    static List<Integer> joints(Played way, FastWorld[] worlds) {
        List<Integer> joints = new ArrayList<Integer>();
        joints.add(0);
        for (int i = 1; i < way.keys.length; i++) {
            if (way.states[i].onGround ? !way.states[i - 1].onGround : hangs(way, i, worlds) && !hangs(way, i - 1, worlds)) {
                joints.add(i);
            }
        }
        joints.add(way.keys.length);
        return joints;
    }

    static boolean hangs(Played way, int tick, FastWorld[] worlds) {
        return tick < way.keys.length && StepWorlds.climbs(way.states[tick], worlds[Math.min(tick, worlds.length - 1)]);
    }

    static int place(Played way, FastPlayer p, int since) {
        for (int i = since; i < way.states.length; i++) {
            if (near(way.states[i], p)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean near(FastPlayer p, FastPlayer q) {
        return Math.abs(p.posX - q.posX) < SAME && Math.abs(p.posZ - q.posZ) < SAME && Math.abs(p.posY - q.posY) < SAME && p.onGround == q.onGround
                && Math.abs(p.motionX - q.motionX) < SAME && Math.abs(p.motionZ - q.motionZ) < SAME && Math.abs(p.motionY - q.motionY) < SAME;
    }
}
