package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class CardFlights {

    static final String TEXT = CardStates.TEXT + RouteCard.resource("route_flights.cl");
    static final int LANES = 64;
    static final int NOBODY = -1;
    private static final int SLOT_BITS = 20;
    private static final int SLOTS = 1 << SLOT_BITS;
    private static final int MOST_NEW = 1 << 16;
    private static final int MOST_KEPT = 64;
    private static final int GATHERED = 64;
    private static final int NEW_INTS = 12;
    private static final int NEAR_INTS = 20;
    private static final int NEAR_SLOTS = 8;
    private static final int NEAR_FAR = 8191;
    private static final int TOP_INTS = 4;
    private static final int TOP_REALS = 6;
    private static final int FLIGHT_BITS = 19;
    private static final int REACH_BITS = 3;
    private static final int NOT_YET = 1 << 11;
    static final int MOST_GROUPS = (1 << FLIGHT_BITS) / LANES;
    private static final int UNKNOWN = 1000;
    private static final int NO_FLIGHT = -1;

    static final class Rows {
        final int[] keys;
        final float[] yaws;

        Rows(int[] keys, float[] yaws) {
            this.keys = keys;
            this.yaws = yaws;
        }
    }

    static final class Tops {
        final double[][] spots;
        final int[] bounds;
        final int[][] links;
        final double[][][] aims;
        final Grid grid;

        Tops(double[][] spots, int[] bounds, int[][] links, double[][][] aims, Grid grid) {
            this.spots = spots;
            this.bounds = bounds;
            this.links = links;
            this.aims = aims;
            this.grid = grid;
        }
    }

    static final class Grid {
        private final CardWorld.Box box;
        private final int[] dims;
        private final int cells;
        private int[] all;
        private int size;

        Grid(CardWorld.Box box) {
            this.box = box;
            dims = box.dims();
            cells = (int) box.cells();
            size = 2 * cells;
            all = new int[size + 256];
            Arrays.fill(all, 0, size, NOBODY);
        }

        void puts(int x, int y, int z, boolean stands, int top) {
            if (x < box.minX || y < box.minY || z < box.minZ || x > box.maxX || y > box.maxY || z > box.maxZ) return;
            int at = ((y - dims[1]) * dims[5] + z - dims[2]) * dims[3] + x - dims[0] + (stands ? 0 : cells);
            if (size + 2 > all.length) all = Arrays.copyOf(all, 2 * all.length);
            all[size] = top;
            all[size + 1] = all[at];
            all[at] = size;
            size += 2;
        }
    }

    static final class Arrival {
        final int place, top, loose, kind, ticks, tick;
        final Arrival from;
        final float x, y, z, motionX, motionY, motionZ;
        final float worth;
        double left;
        double rank;
        int tries;

        private Arrival(int place, int top, FastPlayer p, int tick) {
            this.place = place;
            this.top = top;
            this.tick = tick;
            kind = 0;
            loose = 0;
            ticks = 0;
            from = null;
            x = (float) p.posX;
            y = (float) p.minY;
            z = (float) p.posZ;
            motionX = (float) p.motionX;
            motionY = (float) p.motionY;
            motionZ = (float) p.motionZ;
            worth = -Float.MAX_VALUE;
        }

        private Arrival(int place, Arrival from, int[] all, int at) {
            this.place = place;
            this.from = from;
            top = all[at];
            kind = all[at + 1];
            ticks = all[at + 2];
            tick = from.tick + ticks;
            x = Float.intBitsToFloat(all[at + 4]);
            z = Float.intBitsToFloat(all[at + 5]);
            motionX = Float.intBitsToFloat(all[at + 6]);
            motionY = Float.intBitsToFloat(all[at + 7]);
            motionZ = Float.intBitsToFloat(all[at + 8]);
            loose = all[at + 11];
            y = Float.intBitsToFloat(all[at + 9]);
            worth = Float.intBitsToFloat(all[at + 10]);
        }

        int group() {
            return loose == 0 ? top : -loose;
        }
    }

    private final RouteCard card;
    private final CardStates states;
    private final RouteCard.Kernel flies;
    private final RouteCard.Kernel gathers;
    private final RouteCard.Kernel again;
    private final RouteCard.Kernel rows;
    private final RouteCard.Kernel learns;
    private final cl_mem ticksOf, topsOf, mediumOf, keysOf, yawsOf;
    private final cl_mem tags, known, wins, counts, news, starts;
    private final int groups;
    private final int[] free;
    private final Arrival[] at;
    private final List<cl_mem> held = new ArrayList<cl_mem>();
    private int frees;
    private CardWorld blocks;
    private FastWorld world;
    private Tops tops;
    private int[] facts;
    private int[] ceilings;
    private float[] shares;
    int[] landed;
    private cl_mem spots, topFacts, linkTop, aims, linkShare, landings, nears, nextNears, nearWins, ceilingOf, crossings, grid;
    private Map<Integer, List<Arrival>> kept;
    private final Map<Integer, Arrival> cells = new HashMap<Integer, Arrival>();
    private long seed;
    long flights;
    int fresh;
    int lost;

    CardFlights(RouteCard card, int places, int groups) {
        this.card = card;
        this.groups = Math.min(groups, MOST_GROUPS);
        states = new CardStates(card, TEXT, places);
        ticksOf = card.buffer(4L * places, null);
        topsOf = card.buffer(4L * places, null);
        mediumOf = card.buffer(4L * places, null);
        keysOf = card.buffer((long) CardStates.MOST_TICKS * places, null);
        yawsOf = card.buffer(4L * CardStates.MOST_TICKS * places, null);
        tags = card.buffer(4L * SLOTS, null);
        known = card.buffer(4L * SLOTS, null);
        wins = card.buffer(4L * SLOTS, null);
        counts = card.buffer(8L, null);
        news = card.buffer(8L * MOST_NEW, null);
        starts = card.buffer(4L * groups, null);
        flies = card.kernel(TEXT, "fly");
        gathers = card.kernel(TEXT, "fly_gather");
        again = card.kernel(TEXT, "fly_again");
        rows = card.kernel(TEXT, "fly_rows");
        learns = card.kernel(TEXT, "fly_nears");
        free = new int[places];
        at = new Arrival[places];
    }

    void plays(FastWorld next, CardWorld.Box part, Tops of) {
        if (blocks != null) blocks.release(card);
        for (cl_mem one : held) card.release(one);
        held.clear();
        world = next;
        blocks = new CardWorld(card, next, part);
        tops = of;
        int n = of.spots.length, links = 0;
        double[] rects = new double[TOP_REALS * n];
        facts = new int[TOP_INTS * n];
        kept = new HashMap<Integer, List<Arrival>>();
        for (int i = 0; i < n; i++) {
            System.arraycopy(of.spots[i], 0, rects, TOP_REALS * i, 5);
            facts[TOP_INTS * i] = links;
            facts[TOP_INTS * i + 1] = of.links[i].length;
            facts[TOP_INTS * i + 2] = of.bounds[i];
            facts[TOP_INTS * i + 3] = Float.floatToRawIntBits(Float.MAX_VALUE);
            links += of.links[i].length;
        }
        int[] to = new int[Math.max(1, links)];
        double[] rooms = new double[TOP_REALS * to.length];
        for (int i = 0, l = 0; i < n; i++) {
            for (int j = 0; j < of.links[i].length; j++, l++) {
                to[l] = of.links[i][j];
                System.arraycopy(of.aims[i][j], 0, rooms, TOP_REALS * l, 5);
            }
        }
        shares = new float[to.length];
        ceilings = new int[to.length];
        Arrays.fill(ceilings, UNKNOWN);
        spots = holds(8L * rects.length, Pointer.to(rects));
        topFacts = holds(4L * facts.length, Pointer.to(facts));
        linkTop = holds(4L * to.length, Pointer.to(to));
        aims = holds(8L * rooms.length, Pointer.to(rooms));
        linkShare = holds(4L * to.length, null);
        landings = holds(4L * n, Pointer.to(new int[n]));
        landed = new int[n];
        ceilingOf = holds(4L * to.length, Pointer.to(ceilings));
        crossings = holds(4L * to.length, Pointer.to(ceilings));
        grid = holds(4L * of.grid.size, Pointer.to(of.grid.all));
        int[] far = new int[NEAR_INTS * NEAR_SLOTS * to.length];
        Arrays.fill(far, NEAR_FAR);
        nears = holds(4L * far.length, Pointer.to(far));
        nextNears = holds(4L * far.length, null);
        nearWins = holds(4L * NEAR_SLOTS * to.length, null);
        card.fill(nearWins, NO_FLIGHT, 4L * NEAR_SLOTS * to.length);
        card.fill(tags, 0, 4L * SLOTS);
        card.fill(known, NOT_YET, 4L * SLOTS);
        card.fill(wins, NO_FLIGHT, 4L * SLOTS);
        frees = free.length;
        for (int i = 0; i < frees; i++) free[i] = frees - 1 - i;
        Arrays.fill(at, null);
        cells.clear();
        flights = 0L;
    }

    private cl_mem holds(long size, Pointer data) {
        cl_mem one = card.buffer(size, data);
        held.add(one);
        return one;
    }

    void weighs(double[][] weights) {
        for (int i = 0, l = 0; i < weights.length; i++) {
            double all = 0.0D, sum = 0.0D;
            for (double weight : weights[i]) all += weight;
            for (double weight : weights[i]) {
                sum += weight;
                shares[l++] = (float) (sum / all);
            }
        }
        card.write(linkShare, 4L * shares.length, Pointer.to(shares));
    }

    Arrival starts(FastPlayer p, int top, int tick) {
        int place = free[--frees];
        states.puts(Collections.singletonList(p), world.rules(), new int[]{place});
        card.write(ticksOf, 4L * place, 4L, Pointer.to(new int[]{tick}));
        card.write(topsOf, 4L * place, 4L, Pointer.to(new int[]{top}));
        card.write(mediumOf, 4L * place, 4L, Pointer.to(new int[]{p.medium}));
        Arrival out = new Arrival(place, top, p, tick);
        at[place] = out;
        kept.computeIfAbsent(top, k -> new ArrayList<Arrival>()).add(out);
        return out;
    }

    List<Arrival> kept(int top) {
        return kept.getOrDefault(top, Collections.<Arrival>emptyList());
    }

    boolean isFull() {
        return frees < free.length / 8;
    }

    Map<Integer, List<Arrival>> kept() {
        return kept;
    }

    List<Arrival> round(Arrival[] froms, int best) {
        int asked = Math.min(groups, froms.length);
        int[] from = new int[asked];
        for (int i = 0; i < asked; i++) from[i] = froms[i].place;
        card.write(starts, 4L * asked, Pointer.to(from));
        card.write(counts, 8L, Pointer.to(new int[2]));
        card.arg(card.again(flies), blocks.parts);
        states.arg(flies);
        card.arg(flies, ticksOf, topsOf, mediumOf, spots, topFacts, linkTop, aims, linkShare, ceilingOf, grid, starts, nears, nearWins, crossings, tags, known, wins);
        card.arg(flies, SLOTS);
        card.arg(flies, counts, landings);
        card.arg(flies, ++seed);
        card.arg(flies, best);
        card.launch(flies, (long) asked * LANES, LANES);
        flights += (long) asked * LANES;

        card.arg(card.again(gathers), known, wins, counts, news);
        card.arg(gathers, MOST_NEW);
        card.launch(gathers, SLOTS, GATHERED);
        int[] count = new int[2];
        card.read(counts, 8L, Pointer.to(count));
        card.read(landings, 4L * landed.length, Pointer.to(landed));
        fresh = count[0];
        lost = count[1];
        List<Arrival> out = keeps(froms, Math.min(count[0], Math.min(MOST_NEW, frees)));

        card.arg(card.again(learns), blocks.parts);
        states.arg(learns);
        card.arg(learns, ticksOf, topsOf, mediumOf, spots, topFacts, linkTop, aims, linkShare, ceilingOf, grid, starts, nears, nextNears, nearWins);
        card.arg(learns, seed);
        card.launch(learns, (long) NEAR_SLOTS * ceilings.length, 1);
        cl_mem before = nears;
        nears = nextNears;
        nextNears = before;

        card.read(crossings, 4L * ceilings.length, Pointer.to(ceilings));
        card.write(ceilingOf, 4L * ceilings.length, Pointer.to(ceilings));
        return out;
    }

    private List<Arrival> keeps(Arrival[] froms, int n) {
        List<Arrival> out = new ArrayList<Arrival>();
        if (n == 0) return out;
        int[] won = new int[2 * Math.min(fresh, MOST_NEW)];
        card.read(news, 4L * won.length, Pointer.to(won));
        long[] order = new long[won.length / 2];
        for (int i = 0; i < order.length; i++) order[i] = (won[2 * i] & 0xFFFFFFFFL) << SLOT_BITS | won[2 * i + 1];
        Arrays.sort(order);
        int[] wanted = new int[2 * n];
        for (int i = 0; i < n; i++) {
            wanted[2 * i] = (int) (order[i] >> SLOT_BITS) & (1 << FLIGHT_BITS) - 1;
            wanted[2 * i + 1] = free[--frees];
        }
        cl_mem asks = card.buffer(8L * n, Pointer.to(wanted)), lines = card.buffer(4L * NEW_INTS * n, null);
        card.arg(card.again(again), blocks.parts);
        states.arg(again);
        card.arg(again, ticksOf, topsOf, mediumOf, spots, topFacts, linkTop, aims, linkShare, ceilingOf, grid, starts, nears);
        card.arg(again, seed);
        card.arg(again, asks, keysOf, yawsOf, lines);
        card.launch(again, n, 1);
        int[] got = new int[NEW_INTS * n];
        card.read(lines, 4L * got.length, Pointer.to(got));
        card.release(asks);
        card.release(lines);

        Map<Integer, List<Arrival>> per = new TreeMap<Integer, List<Arrival>>();
        for (int i = 0; i < n; i++) {
            Arrival from = at[got[NEW_INTS * i + 3]];
            if (got[NEW_INTS * i] == NOBODY || got[NEW_INTS * i + 2] != (int) (order[i] >> SLOT_BITS + FLIGHT_BITS + REACH_BITS) - from.tick) throw new IllegalStateException("a flight played again ends elsewhere");
            Arrival one = new Arrival(wanted[2 * i + 1], from, got, NEW_INTS * i);
            List<Arrival> all = per.computeIfAbsent(one.group(), k -> new ArrayList<Arrival>(kept(k)));
            Arrival old = cells.put((int) order[i] & SLOTS - 1, one);
            if (old != null && all.remove(old)) one.tries = old.tries / 2;
            all.add(one);
        }
        for (Map.Entry<Integer, List<Arrival>> some : per.entrySet()) {
            List<Arrival> all = some.getValue();
            all.sort(Comparator.comparingDouble(a -> a.worth));
            for (int i = 0; i < all.size(); i++) {
                Arrival one = all.get(i);
                if (at[one.place] == one) continue;
                if (i < MOST_KEPT) {
                    at[one.place] = one;
                    out.add(one);
                } else {
                    free[frees++] = one.place;
                }
            }
            boolean full = all.size() >= MOST_KEPT;
            kept.put(some.getKey(), full ? new ArrayList<Arrival>(all.subList(0, MOST_KEPT)) : all);
            if (full && some.getKey() >= 0) facts[TOP_INTS * some.getKey() + 3] = Float.floatToRawIntBits(all.get(MOST_KEPT - 1).worth);
        }
        card.write(topFacts, 4L * facts.length, Pointer.to(facts));
        return out;
    }

    Rows rows(Arrival end) {
        List<Arrival> way = new ArrayList<Arrival>();
        for (Arrival one = end; one.from != null; one = one.from) way.add(0, one);
        int n = way.size(), ticks = end.tick;
        for (Arrival one = end; one != null; one = one.from) if (one.from == null) ticks -= one.tick;
        int[] keys = new int[ticks];
        float[] yaws = new float[ticks];
        if (n == 0) return new Rows(keys, yaws);
        int[] from = new int[n], got = new int[2 * CardStates.MOST_TICKS * n];
        for (int i = 0; i < n; i++) from[i] = way.get(i).place;
        cl_mem asks = card.buffer(4L * n, Pointer.to(from)), lines = card.buffer(4L * got.length, null);
        card.arg(card.again(rows), asks, keysOf, yawsOf, lines);
        card.launch(rows, (long) CardStates.MOST_TICKS * n, 1);
        card.read(lines, 4L * got.length, Pointer.to(got));
        card.release(asks);
        card.release(lines);
        for (int i = 0, t = 0; i < n; i++) {
            for (int j = 0; j < way.get(i).ticks; j++, t++) {
                keys[t] = got[2 * (CardStates.MOST_TICKS * i + j)];
                yaws[t] = Float.intBitsToFloat(got[2 * (CardStates.MOST_TICKS * i + j) + 1]);
            }
        }
        return new Rows(keys, yaws);
    }
}
