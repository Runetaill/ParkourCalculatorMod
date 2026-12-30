package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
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
import java.util.function.Function;

final class StepBeam {

    static final int THROWS = 3_000;
    private static final int KEPT = 32;
    private static final int MOST = 6_000;
    private static final int FIRST = 6;
    private static final int LATER = 2;
    private static final int STAGES = 3;
    private static final int DEEPEST = 3;
    private static final long PER_NEAR = 100_000_000L;
    private static final double ROOM = 0.5;

    private final FastWorld world;
    private final BooleanSupplier over;
    private final StepCloser closer;
    final List<List<StepArrival>> levels = new ArrayList<List<StepArrival>>();

    StepBeam(FastWorld world, BooleanSupplier over) {
        this(world, over, null);
    }

    StepBeam(FastWorld world, BooleanSupplier over, Function<StepLand.Node, HopGoal> goals) {
        this.world = world;
        this.over = over;
        this.closer = goals == null ? null : new StepCloser(world, goals, over);
    }

    static boolean asks(StepLand.Node from, StepLand.Node to) {
        return (from.stands() || from.hangs()) && (to.stands() || to.hangs());
    }

    void flies(StepArrival start, List<StepLand.Node> way, int most) {
        levels.clear();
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
            levels.add(now);
        }
    }

    private List<StepArrival> lands(List<StepArrival> starts, StepLand.Node from, StepLand.Node to, StepLand.Node next, int most, int patience) {
        List<StepArrival> now = starts;
        for (int stage = 1; ; stage++) {
            List<StepArrival> here = now;
            List<FastPlayer> players = new ArrayList<FastPlayer>();
            for (StepArrival start : here) {
                players.add(start.player);
            }
            FastPlayer like = players.get(0);
            Map<List<Long>, StepArrival> got = new HashMap<List<Long>, StepArrival>();
            Map<List<Long>, StepArrival> side = new HashMap<List<Long>, StepArrival>();
            long seed = (here.get(0).tick * 7919L + most) * STAGES + stage + Double.doubleToLongBits(like.posX);
            StepToss toss = new StepToss(world, like, from, to).from(players, seed).toward(next);
            toss.gathers(most, most * patience / STAGES, over, new StepToss.Taker() {
                @Override
                public double takes(int start, FastPlayer end, int[] keys, float[] yaws) {
                    keeps(got, here.get(start), to, next, end, keys, yaws);
                    return worth(end, here.get(start).tick + keys.length - here.get(0).tick, to, next);
                }

                @Override
                public void strays(int start, FastPlayer end, int[] keys, float[] yaws) {
                    keeps(side, here.get(start), from, to, end, keys, yaws);
                }
            });
            if (got.isEmpty() && closer != null) {
                StepArrival closed = closer.closes(toss, here, to, most > THROWS ? DEEPEST : DEEPEST - 1, most > THROWS ? 2L * PER_NEAR : PER_NEAR);
                if (closed != null) {
                    return new ArrayList<StepArrival>(Collections.singletonList(closed));
                }
            }
            if (got.isEmpty() && stage < STAGES && from.stands()) {
                new StepToss(world, like, from, from).from(players, seed).toward(to).gathers(most, most, over, new StepToss.Taker() {
                    @Override
                    public double takes(int start, FastPlayer end, int[] keys, float[] yaws) {
                        keeps(side, here.get(start), from, to, end, keys, yaws);
                        return worth(end, here.get(start).tick + keys.length - here.get(0).tick, from, to);
                    }

                    @Override
                    public void strays(int start, FastPlayer end, int[] keys, float[] yaws) {
                    }
                });
            }
            if (!got.isEmpty() || side.isEmpty() || stage == STAGES) {
                return best(new ArrayList<StepArrival>(got.values()), to, next);
            }
            now = new ArrayList<StepArrival>(starts);
            now.addAll(best(new ArrayList<StepArrival>(side.values()), from, to));
        }
    }

    private static void keeps(Map<List<Long>, StepArrival> got, StepArrival before, StepLand.Node node, StepLand.Node next, FastPlayer end, int[] keys, float[] yaws) {
        List<Long> place = place(end);
        StepArrival old = got.get(place);
        if (old == null ? got.size() < MOST : worth(end, before.tick + keys.length, node, next) > worth(old.player, old.tick, node, next)) {
            got.put(place, new StepArrival(before, node, end.copy(), keys, yaws));
        }
    }

    static List<Long> place(FastPlayer p) {
        return Arrays.asList(Math.round(p.posX * 10.0), Math.round(p.posZ * 10.0), Math.round(p.motionX * 20.0), Math.round(p.motionZ * 20.0), Math.round(p.motionY * 10.0));
    }

    static double worth(FastPlayer p, int tick, StepLand.Node at, StepLand.Node next) {
        double late = StepToss.LATE * tick;
        if (next == null) {
            return -late;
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
