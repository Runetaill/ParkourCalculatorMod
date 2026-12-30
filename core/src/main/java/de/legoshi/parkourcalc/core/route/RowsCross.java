package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

final class RowsCross {

    private static final double BESIDE = 0.4;
    private static final double CARRY = 2.0;
    private static final double SLACK = 0.1;
    private static final int AROUND = 24;
    private static final int TRIES = 60;
    private static final int EARLIER = 1;

    static final class Match {
        final int own;
        final int other;
        final double off;

        private Match(int own, int other, double off) {
            this.own = own;
            this.other = other;
            this.off = off;
        }

        private int late() {
            return own - other;
        }
    }

    static final class Swap {
        final int first;
        final int last;
        final int saves;

        private Swap(int first, int last, int saves) {
            this.first = first;
            this.last = last;
            this.saves = saves;
        }
    }

    private RowsCross() {
    }

    static List<Match> matches(FastPlayer[] own, int from, int to, FastPlayer[] other, int first, int last) {
        Map<Long, List<Integer>> places = new HashMap<Long, List<Integer>>();
        for (int j = first; j <= last; j++) {
            if (other[j].onGround) places.computeIfAbsent(cell(other[j], 0, 0), key -> new ArrayList<Integer>()).add(j);
        }
        List<Match> all = new ArrayList<Match>();
        for (int i = from; i <= to; i++) {
            if (!own[i].onGround) continue;
            Match best = null;
            for (int dx = -1; dx <= 1; dx++) {
                for (int dz = -1; dz <= 1; dz++) {
                    for (int j : places.getOrDefault(cell(own[i], dx, dz), new ArrayList<Integer>())) {
                        double off = off(own[i], other[j]);
                        if (off < (best == null ? BESIDE : best.off) && own[i].isLevelWith(other[j])) best = new Match(i, j, off);
                    }
                }
            }
            if (best != null) all.add(best);
        }
        return rising(all);
    }

    private static double off(FastPlayer p, FastPlayer q) {
        return Far.of(p.posX - q.posX, p.posZ - q.posZ) + CARRY * Far.of(p.motionX - q.motionX, p.motionZ - q.motionZ);
    }

    private static long cell(FastPlayer p, int dx, int dz) {
        return (((long) Math.floor(p.posX) + dx) * 100_003L + (long) Math.floor(p.posZ) + dz) * 100_003L + Math.round(p.posY * 16.0);
    }

    private static List<Match> rising(List<Match> all) {
        int[] tails = new int[all.size()];
        int[] before = new int[all.size()];
        int size = 0;
        for (int i = 0; i < all.size(); i++) {
            int low = 0;
            int high = size;
            while (low < high) {
                int middle = (low + high) / 2;
                if (all.get(tails[middle]).other < all.get(i).other) low = middle + 1;
                else high = middle;
            }
            before[i] = low == 0 ? -1 : tails[low - 1];
            tails[low] = i;
            size = Math.max(size, low + 1);
        }
        List<Match> out = new ArrayList<Match>();
        for (int i = size == 0 ? -1 : tails[size - 1]; i >= 0; i = before[i]) out.add(0, all.get(i));
        return out;
    }

    static List<Swap> swaps(List<Match> matches, int least) {
        List<Swap> out = new ArrayList<Swap>();
        int low = 0;
        int high = 0;
        for (int i = 1; i <= matches.size(); i++) {
            boolean falls = i == matches.size() || matches.get(i).late() <= matches.get(high).late() - least;
            if (falls) {
                int saves = matches.get(high).late() - matches.get(low).late();
                if (saves >= least) out.add(new Swap(low, high, saves));
                low = i;
                high = i;
            } else if (matches.get(i).late() > matches.get(high).late()) {
                high = i;
            } else if (matches.get(i).late() <= matches.get(low).late()) {
                low = i;
                high = i;
            }
        }
        out.sort(Comparator.comparingInt((Swap swap) -> -swap.saves));
        return out;
    }

    static boolean takes(FastWorld world, Played way, int shift, Played other, List<Match> matches, Swap swap, BooleanSupplier over, RouteEngine.Found found) {
        List<int[]> pairs = new ArrayList<int[]>();
        for (int a = Math.max(0, swap.first - AROUND); a <= swap.first + AROUND && a < matches.size(); a++) {
            for (int b = Math.max(a + 1, swap.last - AROUND); b <= swap.last + AROUND && b < matches.size(); b++) {
                Match last = matches.get(b);
                if (matches.get(a).own >= shift && last.own - shift < way.keys.length && last.late() > matches.get(a).late()) pairs.add(new int[]{a, b});
            }
        }
        pairs.sort(Comparator.comparingDouble((int[] pair) -> -worth(matches.get(pair[0]), matches.get(pair[1]))));
        for (int i = 0; i < Math.min(TRIES, pairs.size()) && !over.getAsBoolean(); i++) {
            Match in = matches.get(pairs.get(i)[0]);
            Match out = matches.get(pairs.get(i)[1]);
            for (int early = 0; early <= EARLIER; early++) {
                RowsJoint onto = in.other < early ? null : RowsJoint.head(way, in.own - shift).onto(world, other, in.other - early, out.other, over);
                for (int sooner = 0; onto != null && sooner <= EARLIER; sooner++) {
                    if (returns(world, way, onto, out.own - shift - sooner, over, found)) return true;
                }
            }
        }
        return false;
    }

    private static boolean returns(FastWorld world, Played way, RowsJoint onto, int at, BooleanSupplier over, RouteEngine.Found found) {
        if (at <= onto.keys.length || !onto.end.isLevelWith(way.states[at])) return false;
        RowsJoint back = onto.onto(world, way, at, way.keys.length, over);
        return back != null && back.keys.length < way.keys.length && found.take(back.keys, back.yaws);
    }

    private static double worth(Match in, Match out) {
        return Math.log(out.late() - in.late()) - (in.off + out.off) / SLACK;
    }
}
