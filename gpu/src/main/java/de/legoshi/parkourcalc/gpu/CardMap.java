package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.wild.WildMap;
import de.legoshi.parkourcalc.gpu.CardFlights.Arrival;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Random;

final class CardMap implements RouteCard.Work {

    private static final class Place {
        private final int group;
        private List<Arrival> known = Collections.emptyList();
        private PriorityQueue<Arrival> open;
        private double soonest;
        private int picked;
        private double cost;

        private Place(int group) {
            this.group = group;
        }

        private void holds(List<Arrival> all, int best) {
            known = all;
            open = new PriorityQueue<Arrival>(Math.max(1, all.size()), Comparator.comparingDouble(CardMap::cost));
            for (Arrival one : all) if (one.tick + LEAST_SHARE * one.left < best) open.add(one);
        }

        private void costs() {
            if (!open.isEmpty()) soonest = cost(open.peek());
            cost = soonest + PER_DOUBLING * Math.log(1 + picked) / Math.log(2.0D);
        }

        private Arrival picks(Random random) {
            picked++;
            if (random.nextDouble() < AT_RANDOM) return known.get(random.nextInt(known.size()));
            Arrival one = open.poll();
            one.tries++;
            open.add(one);
            return one;
        }
    }

    private static final int FEWEST = Integer.getInteger("pkc.route.cardFewest", 512);
    private static final int MOST = Integer.getInteger("pkc.route.cardMost", 8192);
    private static final int ROUNDS = Integer.getInteger("pkc.route.cardRounds", 8);
    private static final int PLACES = 1 << 16;
    private static final int LONGEST = 255;
    private static final int MOST_ENDS = 8;
    private static final long REST_NANOS = 500_000_000L;
    private static final long WAIT_MILLIS = 5L;
    private static final double LEAST_SHARE = 0.5D;
    private static final double PER_TRY = 1.5D;
    private static final double PER_DOUBLING = 8.0D;
    private static final double PER_LANDINGS = 10.0D;
    private static final double AT_RANDOM = 0.3D;
    private static final double ONWARD = 0.8D;
    private static final int NO_WAY_ON = 999;

    private final WildMap of;
    private final Random random = new Random(1L);
    private final Map<Integer, Place> places = new HashMap<Integer, Place>();
    private CardFlights flights;
    private CardWorld.Box box;
    private CardFlights.Tops tops;
    private double[][] weights;
    private double share;
    private int groups = FEWEST;
    private int rounds;
    private int best = LONGEST;
    private long flown;
    private long began;
    private long first;
    private long firstFlights;

    CardMap(WildMap of) {
        this.of = of;
    }

    private static double cost(Arrival one) {
        return one.rank + PER_TRY * one.tries;
    }

    @Override
    public void open(RouteCard card, double share) {
        this.share = share;
        flights = null;
    }

    @Override
    public boolean round(RouteCard card) {
        String fault = card.fault(CardFlights.TEXT);
        if (fault != null) return ends("off, " + fault);
        if (of.route.over()) return ends("stopped");
        if (!card.isBuilt(CardFlights.TEXT)) return waits();
        long now = System.nanoTime();
        if (first != 0L && now - first > first - began + REST_NANOS) return ends("done");
        if (flights == null) opens(card);
        else if (flights.isFull()) begins();
        int known = of.route.best();
        if (known > 0 && known < best) sees(known);
        List<Arrival> from = picks();
        if (from.isEmpty()) return ends("nothing left");
        weighs();
        List<Arrival> got = flights.round(from.toArray(new Arrival[0]), best);
        takes(got);
        if (++rounds % ROUNDS == 0) groups = Math.min(MOST, 2 * groups);
        return true;
    }

    private boolean ends(String why) {
        long all = flown + (flights == null ? 0L : flights.flights);
        System.out.println("[PKC-ROUTE] graphics card: flights " + why + ", " + all + " in " + rounds + " rounds"
                + (began == 0L ? "" : " and " + (System.nanoTime() - began) / 1_000_000L + " ms") + (first == 0L ? ", no way" : ", first way after " + (first - began) / 1_000_000L + " ms and " + firstFlights + " flights, best " + best));
        return false;
    }

    private static boolean waits() {
        try {
            Thread.sleep(WAIT_MILLIS);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private void opens(RouteCard card) {
        if (tops == null) tops = tops();
        flights = new CardFlights(card, (int) (PLACES * share), MOST);
        if (began == 0L) began = System.nanoTime();
        begins();
    }

    private void begins() {
        flown += flights.flights;
        places.clear();
        flights.plays(of.world, box, tops);
        holds(flights.starts(of.start, of.first, 0), of.all.get(of.first).left);
    }

    private CardFlights.Tops tops() {
        int n = of.all.size();
        List<FastPlayer> corners = new ArrayList<FastPlayer>();
        corners.add(of.start);
        for (WildMap.Top top : of.all) if (top.leads()) corners.add(at((top.room.minX + top.room.maxX) / 2.0D, top.room.y, (top.room.minZ + top.room.maxZ) / 2.0D));
        box = CardWorld.Box.around(of.world, corners);
        CardFlights.Grid grid = new CardFlights.Grid(box);
        double[][] spots = new double[n][];
        int[] bounds = new int[n];
        int[][] links = new int[n][];
        double[][][] aims = new double[n][][];
        weights = new double[n][];
        for (int i = 0; i < n; i++) {
            WildMap.Top top = of.all.get(i);
            int out = top.links.size(), all = Math.max(1, out);
            spots[i] = spot(top.room);
            bounds[i] = top.leads() ? (int) (LEAST_SHARE * top.left) : NO_WAY_ON;
            links[i] = new int[all];
            aims[i] = new double[all][];
            weights[i] = new double[all];
            links[i][0] = i;
            aims[i][0] = spots[i];
            for (int k = 0; k < out; k++) {
                links[i][k] = top.links.get(k).to;
                aims[i][k] = spot(top.links.get(k).aim);
            }
        }
        puts(grid, true);
        puts(grid, false);
        return new CardFlights.Tops(spots, bounds, links, aims, grid);
    }

    private void puts(CardFlights.Grid grid, boolean dips) {
        for (int i = 0; i < of.all.size(); i++) {
            WildMap.Top top = of.all.get(i);
            if (top.dips != dips) continue;
            for (int[] block : top.blocks) grid.puts(block[0], block[1], block[2], top.stands, i);
        }
    }

    private static double[] spot(WildMap.Room room) {
        return new double[]{room.minX, room.maxX, room.minZ, room.maxZ, room.y};
    }

    private static FastPlayer at(double x, double y, double z) {
        FastPlayer p = new FastPlayer();
        p.posX = x;
        p.minY = y;
        p.posZ = z;
        return p;
    }

    private void weighs() {
        for (int i = 0; i < weights.length; i++) {
            List<WildMap.Link> links = of.all.get(i).links;
            if (links.isEmpty()) weights[i][0] = 1.0D;
            for (int k = 0; k < links.size(); k++) weights[i][k] = links.get(k).weight / Math.sqrt(1.0D + flights.landed[links.get(k).to] / PER_LANDINGS);
        }
        flights.weighs(weights);
    }

    private void sees(int ticks) {
        best = ticks;
        for (Place place : places.values()) place.holds(place.known, best);
    }

    private void holds(Arrival one, double left) {
        one.left = left;
        one.rank = one.from == null ? 0.0D : one.worth + left;
        places.computeIfAbsent(one.group(), Place::new).open = null;
    }

    private List<Arrival> picks() {
        List<Arrival> out = new ArrayList<Arrival>(groups);
        PriorityQueue<Place> order = new PriorityQueue<Place>(places.size() + 1, Comparator.comparingDouble((Place place) -> place.cost));
        for (Place place : places.values()) {
            if (place.open == null) place.holds(flights.kept(place.group), best);
            if (place.open.isEmpty()) continue;
            place.costs();
            order.add(place);
        }
        while (out.size() < groups && !order.isEmpty()) {
            Place place = order.poll();
            out.add(place.picks(random));
            place.cost = place.soonest + PER_DOUBLING * Math.log(1 + place.picked) / Math.log(2.0D);
            order.add(place);
        }
        return out;
    }

    private void takes(List<Arrival> got) {
        List<Arrival> last = new ArrayList<Arrival>();
        for (Arrival one : got) {
            WildMap.Top top = of.all.get(one.top);
            holds(one, one.loose == 0 ? top.left : Math.max(1.0D, one.from.left - ONWARD * one.ticks));
            if (one.loose == 0 && top.aim) last.add(one);
        }
        last.sort(Comparator.comparingInt(one -> one.tick));
        for (int i = 0; i < Math.min(MOST_ENDS, last.size()) && last.get(i).tick < best; i++) {
            CardJumps.Rows rows = flights.rows(last.get(i));
            int ticks = of.route.ends(rows.keys, rows.yaws);
            if (ticks == 0 || ticks >= best) continue;
            if (first == 0L) {
                first = System.nanoTime();
                firstFlights = flown + flights.flights;
            }
            sees(ticks);
        }
    }
}
