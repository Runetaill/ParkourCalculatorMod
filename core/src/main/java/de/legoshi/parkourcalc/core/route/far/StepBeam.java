package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.function.BooleanSupplier;

final class StepBeam {

    static final int THROWS = 3_000;
    private static final int KEPT = 32;
    private static final int MOST = 6_000;
    private static final int FIRST = 6;
    private static final int LATER = 2;
    private static final int NARROW = 8;
    private static final double ROOM = 0.5;

    private final FastWorld world;
    private final BooleanSupplier over;
    final List<List<StepArrival>> levels = new ArrayList<List<StepArrival>>();
    private double weak;

    StepBeam(FastWorld world, BooleanSupplier over) {
        this.world = world;
        this.over = over;
    }

    static boolean asks(StepLand.Node from, StepLand.Node to) {
        return (from.stands() || from.hangs()) && (to.stands() || to.hangs());
    }

    void flies(StepArrival start, List<StepLand.Node> way, int most) {
        levels.clear();
        weak = 0.0;
        List<StepArrival> now = Collections.singletonList(start);
        for (int at = 1; at < way.size(); at++) {
            StepLand.Node from = way.get(at - 1);
            StepLand.Node to = way.get(at);
            if (!asks(from, to) || to.part == start.node.part) {
                return;
            }
            now = lands(now, from, to, at + 1 < way.size() ? way.get(at + 1) : null, most, at == 1 ? FIRST : LATER);
            if (now.isEmpty()) {
                return;
            }
            weak = at + 1 < way.size() ? weak(now, to, way.get(at + 1)) : 0.0;
            levels.add(now);
        }
    }

    double weak() {
        return weak;
    }

    private static double weak(List<StepArrival> all, StepLand.Node at, StepLand.Node next) {
        boolean hopeless = StepBounces.springs(at) && all.stream().allMatch(arrival -> StepToss.spare(arrival.player, at, next) < StepToss.HOPELESS);
        return hopeless ? all.stream().mapToDouble(arrival -> arrival.player.motionY).max().orElse(0.0) : 0.0;
    }

    private List<StepArrival> lands(List<StepArrival> starts, StepLand.Node from, StepLand.Node to, StepLand.Node next, int most, int patience) {
        List<FastPlayer> players = new ArrayList<FastPlayer>();
        for (StepArrival start : starts) {
            players.add(start.player);
        }
        FastPlayer like = players.get(0);
        Map<List<Long>, StepArrival> got = new HashMap<List<Long>, StepArrival>();
        long seed = starts.get(0).tick * 7919L + most + Double.doubleToLongBits(like.posX);
        new StepToss(world, like, from, to).from(players, seed).toward(next).gathers(most, most * patience, next == null ? most * patience : most * NARROW, over, (start, end, keys, yaws) -> {
            StepArrival before = starts.get(start);
            int tick = before.tick + keys.length;
            List<Long> place = place(end);
            StepArrival old = got.get(place);
            if (old == null ? got.size() < MOST : tick < old.tick) {
                got.put(place, new StepArrival(before, to, end.copy(), keys, yaws));
            }
            return worth(end, tick - starts.get(0).tick, to, next);
        });
        return best(new ArrayList<StepArrival>(got.values()), to, next);
    }

    private static List<Long> place(FastPlayer p) {
        return Arrays.asList(Math.round(p.posX * 10.0), Math.round(p.posZ * 10.0), Math.round(p.motionX * 20.0), Math.round(p.motionZ * 20.0), Math.round(p.motionY * 10.0));
    }

    private static double worth(FastPlayer p, int tick, StepLand.Node at, StepLand.Node next) {
        double late = StepToss.LATE * tick;
        if (next == null) {
            return ROOM - late;
        }
        return Math.min(ROOM, StepToss.spare(p, at, next)) - late;
    }

    private static List<StepArrival> best(List<StepArrival> all, StepLand.Node at, StepLand.Node next) {
        all.sort(Comparator.comparingInt((StepArrival arrival) -> arrival.tick));
        if (all.size() <= KEPT) {
            return all;
        }
        Set<StepArrival> out = new LinkedHashSet<StepArrival>(all.subList(0, KEPT / 4));
        if (next != null) {
            all.sort(Comparator.comparingDouble((StepArrival arrival) -> -worth(arrival.player, arrival.tick, at, next)));
            for (int i = 0; out.size() < KEPT * 3 / 4; i++) {
                out.add(all.get(i));
            }
        }
        Random random = new Random(all.size());
        while (out.size() < KEPT) {
            out.add(all.get(random.nextInt(all.size())));
        }
        List<StepArrival> kept = new ArrayList<StepArrival>(out);
        kept.sort(Comparator.comparingInt((StepArrival arrival) -> arrival.tick));
        return kept;
    }
}
