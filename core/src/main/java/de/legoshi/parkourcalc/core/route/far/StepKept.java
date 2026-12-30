package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;

final class StepKept {

    private static final double[] CARRIES = {2.0, 6.0, 11.0};
    private static final double[] RISES = {2.5, 2.5, 0.0};
    private static final double PER_FALL = 4.0;
    private static final int DIRECTIONS = StepDarts.DIRECTIONS;
    private static final double TILE = 0.5;
    private static final double TILE_CARRY = 11.0;
    private static final double PER_TICK = 0.01;
    private static final double SAME = 1.0e-3;
    private static final double EQUAL = 0.003;
    private static final int DRAWN = 4;
    private static final double PER_LATE = 1.0 / 3.0;
    private static final double SURE = -2.0;
    private static final double PER_TRY = 0.7;
    private static final double LUCK = 0.5;
    private static final int TILE_BITS = 26;
    private static final long MIXES = 0x9E3779B97F4A7C15L;

    private static final class Row {
        private StepDarts.Held[] held = new StepDarts.Held[4];
        private double[] scores = new double[4];
        private int[] ticks = new int[4];
        private int count;

        private int upTo(int tick) {
            int low = 0;
            int high = count;
            while (low < high) {
                int mid = (low + high) >>> 1;
                if (ticks[mid] <= tick) {
                    low = mid + 1;
                } else {
                    high = mid;
                }
            }
            return low;
        }

        private boolean wants(int tick, double score) {
            int at = upTo(tick);
            return at == 0 || scores[at - 1] < score - EQUAL;
        }
    }

    private static final class Side {
        private final Row[] rows = new Row[DIRECTIONS * CARRIES.length];
        private final Map<Long, StepDarts.Held[]> tiles = new HashMap<Long, StepDarts.Held[]>();
    }

    private final Map<StepWorlds, Map<StepDarts.Place, Side>> sides = new IdentityHashMap<StepWorlds, Map<StepDarts.Place, Side>>();
    private final List<StepDarts.Held> all = new ArrayList<StepDarts.Held>();
    private final Map<StepDarts.Place, List<StepDarts.Held>> bySource = new IdentityHashMap<StepDarts.Place, List<StepDarts.Held>>();

    int count() {
        return all.size();
    }

    void clears() {
        all.forEach(held -> held.slots = 0);
        all.clear();
        bySource.clear();
        sides.clear();
    }

    Set<StepDarts.Place> sources() {
        return bySource.keySet();
    }

    StepDarts.Held from(StepDarts.Place source, SplittableRandom random) {
        List<StepDarts.Held> some = bySource.get(source);
        return some.get(random.nextInt(some.size()));
    }

    private Side side(StepWorlds worlds, StepDarts.Place source) {
        Map<StepDarts.Place, Side> some = sides.get(worlds);
        return some == null ? null : some.get(source);
    }

    boolean wants(FastPlayer p, int tick, StepWorlds worlds, StepDarts.Place source) {
        Side side = side(worlds, source);
        if (side == null) {
            return true;
        }
        StepDarts.Held[] tile = side.tiles.get(tile(p));
        if (tile == null) {
            return true;
        }
        for (int way = 0; way < DIRECTIONS; way++) {
            if (isFaster(p, tick, tile[way], way)) {
                return true;
            }
        }
        for (int i = 0; i < side.rows.length; i++) {
            if (side.rows[i] == null || side.rows[i].wants(tick, score(p, i))) {
                return true;
            }
        }
        return false;
    }

    boolean takes(StepDarts.Held next) {
        FastPlayer p = next.at.player;
        int tick = next.at.tick;
        Side side = sides.computeIfAbsent(next.at.worlds, key -> new IdentityHashMap<StepDarts.Place, Side>()).computeIfAbsent(next.source(), key -> new Side());
        for (int i = 0; i < side.rows.length; i++) {
            double score = score(p, i);
            if (side.rows[i] == null) {
                side.rows[i] = new Row();
            }
            if (side.rows[i].wants(tick, score)) {
                puts(side.rows[i], next, score);
            }
        }
        StepDarts.Held[] tile = side.tiles.computeIfAbsent(tile(p), key -> new StepDarts.Held[DIRECTIONS]);
        for (int way = 0; way < DIRECTIONS; way++) {
            if (isFaster(p, tick, tile[way], way)) {
                next.slots++;
                drops(tile[way]);
                tile[way] = next;
            }
        }
        if (next.slots == 0) {
            return false;
        }
        next.listed = all.size();
        all.add(next);
        List<StepDarts.Held> alike = bySource.computeIfAbsent(next.source(), key -> new ArrayList<StepDarts.Held>());
        next.listedAlike = alike.size();
        alike.add(next);
        return true;
    }

    StepDarts.Held any(SplittableRandom random) {
        return all.get(random.nextInt(all.size()));
    }

    StepDarts.Held pick(SplittableRandom random, int best) {
        StepDarts.Held out = null;
        double least = Double.POSITIVE_INFINITY;
        for (int i = 0; i < DRAWN; i++) {
            StepDarts.Held one = any(random);
            double late = best == Integer.MAX_VALUE ? SURE : Math.max(SURE, one.at.tick + one.left - best);
            double cost = late * PER_LATE + PER_TRY * Math.log(1 + one.picks) + LUCK * Math.log(-Math.log(1.0 - random.nextDouble()));
            if (out == null || cost < least) {
                least = cost;
                out = one;
            }
        }
        return out;
    }

    StepDarts.Held beside(StepDarts.Held one, SplittableRandom random) {
        Side side = side(one.at.worlds, one.source());
        Row row = side == null ? null : side.rows[random.nextInt(side.rows.length)];
        int at = row == null ? 0 : row.upTo(one.at.tick + (random.nextInt(3) == 0 ? random.nextInt(3) - 1 : 0));
        return at == 0 || row.held[at - 1].at.tick < one.at.tick - 3 ? one : row.held[at - 1];
    }

    void forgets(StepDarts.Held one) {
        Side side = side(one.at.worlds, one.source());
        for (Row row : side.rows) {
            for (int i = 0; row != null && i < row.count; i++) {
                if (row.held[i] == one) {
                    cuts(row, i, i + 1);
                }
            }
        }
        for (StepDarts.Held[] tile : side.tiles.values()) {
            for (int way = 0; way < DIRECTIONS; way++) {
                tile[way] = tile[way] == one ? null : tile[way];
            }
        }
        one.slots = 0;
        leaves(one);
    }

    private void puts(Row row, StepDarts.Held next, double score) {
        int at = row.upTo(next.at.tick);
        if (at > 0 && row.ticks[at - 1] == next.at.tick) {
            at--;
        }
        int to = at;
        while (to < row.count && row.scores[to] <= score) {
            drops(row.held[to++]);
        }
        if (to > at) {
            cuts(row, at + 1, to);
        } else {
            if (row.count == row.held.length) {
                row.held = Arrays.copyOf(row.held, 2 * row.count);
                row.scores = Arrays.copyOf(row.scores, 2 * row.count);
                row.ticks = Arrays.copyOf(row.ticks, 2 * row.count);
            }
            System.arraycopy(row.held, at, row.held, at + 1, row.count - at);
            System.arraycopy(row.scores, at, row.scores, at + 1, row.count - at);
            System.arraycopy(row.ticks, at, row.ticks, at + 1, row.count - at);
            row.count++;
        }
        row.held[at] = next;
        row.scores[at] = score;
        row.ticks[at] = next.at.tick;
        next.slots++;
    }

    private static void cuts(Row row, int from, int to) {
        System.arraycopy(row.held, to, row.held, from, row.count - to);
        System.arraycopy(row.scores, to, row.scores, from, row.count - to);
        System.arraycopy(row.ticks, to, row.ticks, from, row.count - to);
        int count = row.count - to + from;
        Arrays.fill(row.held, count, row.count, null);
        row.count = count;
    }

    private void drops(StepDarts.Held held) {
        if (held != null && --held.slots == 0) {
            leaves(held);
        }
    }

    private void leaves(StepDarts.Held held) {
        StepDarts.Held last = all.remove(all.size() - 1);
        if (last != held) {
            all.set(held.listed, last);
            last.listed = held.listed;
        }
        List<StepDarts.Held> alike = bySource.get(held.source());
        StepDarts.Held lastAlike = alike.remove(alike.size() - 1);
        if (lastAlike != held) {
            alike.set(held.listedAlike, lastAlike);
            lastAlike.listedAlike = held.listedAlike;
        }
        if (alike.isEmpty()) {
            bySource.remove(held.source());
        }
    }

    private static double score(FastPlayer p, int row) {
        int way = row / CARRIES.length;
        int kind = row % CARRIES.length;
        return along(p, way, CARRIES[kind]) + RISES[kind] * (p.posY + PER_FALL * p.motionY);
    }

    private static double along(FastPlayer p, int way, double carry) {
        return StepDarts.ALONG_X[way] * (p.posX + carry * p.motionX) + StepDarts.ALONG_Z[way] * (p.posZ + carry * p.motionZ);
    }

    private static boolean isFaster(FastPlayer p, int tick, StepDarts.Held held, int way) {
        return held == null || fast(p, tick, way) > fast(held.at.player, held.at.tick, way) + SAME;
    }

    private static double fast(FastPlayer p, int tick, int way) {
        return along(p, way, TILE_CARRY) - PER_TICK * tick;
    }

    private static long tile(FastPlayer p) {
        return (StepDarts.part(p.posX / TILE, TILE_BITS) << TILE_BITS | StepDarts.part(p.posZ / TILE, TILE_BITS)) * MIXES;
    }
}
