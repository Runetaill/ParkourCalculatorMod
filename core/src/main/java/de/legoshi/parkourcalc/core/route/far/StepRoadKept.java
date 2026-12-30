package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.known.KnownClick;
import de.legoshi.parkourcalc.core.route.known.KnownHop;
import de.legoshi.parkourcalc.core.route.known.KnownLeg;
import de.legoshi.parkourcalc.core.route.known.KnownWays;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class StepRoadKept {

    private static final double PER_FAILURE = 3.0;
    private static final double DOUBLES = 1.5;
    private static final double FADES = 0.8;
    private static final double LEAST = 4.0;
    private static final int MOST_ALIKE = 3;
    private static final List<StepAsks.Answer> CHECKED = Arrays.asList(StepAsks.Answer.YES, StepAsks.Answer.UNKNOWN, StepAsks.Answer.NO);

    private static final class Way {
        private final StepRoad.Start from;
        private final StepArrival at;
        private final String since;

        private Way(StepRoad.Start from, StepArrival at) {
            this.from = from;
            this.at = at;
            this.since = from.player.describe();
        }
    }

    private final StepRoad road;
    private final KnownWays ways;
    private final StepBoard board;
    private final Map<KnownLeg, List<KnownLeg>> behind = new IdentityHashMap<KnownLeg, List<KnownLeg>>();
    private final Map<StepRoad.Start, List<Way>> ontos = new IdentityHashMap<StepRoad.Start, List<Way>>();
    private final Map<String, StepRoad.Start> starts = new HashMap<String, StepRoad.Start>();
    private final Map<StepRoad.Start, KnownLeg> legs = new IdentityHashMap<StepRoad.Start, KnownLeg>();

    StepRoadKept(StepRoad road, KnownWays ways) {
        this.road = road;
        this.ways = ways;
        this.board = road.first;
    }

    void begins(StepAsks asks) {
        StepKnown known = new StepKnown(ways, board);
        known.playsAll();
        for (StepLand.Node to : board.map.nodes) {
            for (StepMap.Step step : board.steps.into(to)) {
                if (step.beside || step.from.part == to.part || known.isNew(step)) {
                    continue;
                }
                if (known.lands(step)) {
                    asks.lands(StepRoad.key(step));
                    continue;
                }
                KnownHop hop = known.asked(step);
                if (hop != null && hop.never) {
                    board.direct.knows(step);
                }
                if (hop != null) {
                    road.knows(StepRoad.key(step), hop.never ? StepDirect.CLOSED : price(FADES * hop.asked));
                }
            }
        }
        List<StepKnown.Root> roots = new ArrayList<StepKnown.Root>(known.roots);
        roots.sort(Comparator.comparingInt((StepKnown.Root root) -> -root.ways().size()));
        for (StepKnown.Root root : roots) {
            StepArrival at = root.start;
            boolean own = same(at.player, road.realStart().player);
            if (!own && rests(at) && alike(at) < MOST_ALIKE) {
                starts.put(at.player.describe(), road.recalls(at.player, at.node));
            }
        }
        roots.forEach(this::begins);
    }

    StepRoad.Place onto(StepRoad.Start start, StepRoad.Isle into) {
        for (Way way : ontos.getOrDefault(start, Collections.<Way>emptyList())) {
            boolean stands = (into == null ? way.from.isle != start.isle : way.from.isle == into) && way.from.running.isEmpty() && way.from.player.describe().equals(way.since) && start.player.describe().equals(way.at.player.describe());
            if (stands) {
                return new StepRoad.Place(way.from, way.at, 0.0);
            }
        }
        return null;
    }

    private static double price(double seconds) {
        return PER_FAILURE * (Math.pow(2.0, seconds / DOUBLES) - 1.0);
    }

    private static double seconds(double price) {
        return DOUBLES * Math.log(1.0 + price / PER_FAILURE) / Math.log(2.0);
    }

    private void begins(StepKnown.Root root) {
        FastPlayer player = root.start.player;
        StepRoad.Start start = same(player, road.realStart().player) ? road.realStart() : starts.get(player.describe());
        Map<StepArrival, Way> known = new IdentityHashMap<StepArrival, Way>();
        if (start != null) {
            known.put(root.start, new Way(start, new StepArrival(start.node, start.player)));
        }
        for (StepArrival at : root.ways()) {
            Way before = known.get(at.before);
            Way way = before == null ? null : new Way(before.from, joined(before.at, at));
            if (way != null) {
                road.recalls(way.from, way.at, StepWorlds.on(at.player, board.task.goal));
            }
            boolean plain = StepRoad.running(clicks(at), at.tick).isEmpty();
            StepRoad.Start rest = plain ? isle(at) : null;
            if (rest != null) {
                if (way != null && way.from != rest) {
                    ontos.computeIfAbsent(rest, k -> new ArrayList<Way>()).add(way);
                }
                way = new Way(rest, new StepArrival(rest.node, rest.player));
            }
            if (way != null) {
                known.put(at, way);
            }
        }
    }

    private StepRoad.Start isle(StepArrival at) {
        StepRoad.Start known = starts.get(at.player.describe());
        if (known != null || !rests(at) || road.hasIsle(at.node)) {
            return known;
        }
        StepRoad.Start out = road.recalls(at.player, at.node);
        starts.put(at.player.describe(), out);
        return out;
    }

    private long alike(StepArrival at) {
        return starts.values().stream().filter(start -> start.node.part == at.node.part).count();
    }

    private static boolean rests(StepArrival at) {
        return at.node.stands() && !at.node.slime && !at.node.moved() && StepPark.rests(at.player);
    }

    private static boolean same(FastPlayer one, FastPlayer other) {
        return one.describe().equals(other.describe());
    }

    private static List<StepPresser.Click> clicks(StepArrival last) {
        List<StepPresser.Click> out = new ArrayList<StepPresser.Click>();
        for (StepArrival at = last; at != null; at = at.before) {
            out.addAll(at.clicks);
        }
        return out;
    }

    private static StepArrival joined(StepArrival before, StepArrival next) {
        int[] keys = Arrays.copyOf(before.keys, before.tick + next.keys.length);
        float[] yaws = Arrays.copyOf(before.yaws, keys.length);
        System.arraycopy(next.keys, 0, keys, before.tick, next.keys.length);
        System.arraycopy(next.yaws, 0, yaws, before.tick, next.yaws.length);
        StepArrival start = before.before == null ? before : before.before;
        StepArrival out = new StepArrival(start, next.node, next.player, keys, yaws);
        List<StepPresser.Click> clicks = new ArrayList<StepPresser.Click>(before.clicks);
        next.clicks.forEach(click -> clicks.add(new StepPresser.Click(click.blocks, click.tick - next.before.tick + before.tick)));
        out.clicks = clicks;
        return out;
    }

    StepAsks.Answer checked(List<StepMap.Step> run) {
        KnownHop hop = ways.hop(board.worlds.at(0), StepKnown.at(run.get(0).edge), StepKnown.at(run.get(run.size() - 1).to), code(run));
        return hop == null || hop.asked >= CHECKED.size() ? null : CHECKED.get((int) hop.asked);
    }

    void checks(List<StepMap.Step> run, StepAsks.Answer answer) {
        if (!CHECKED.contains(answer)) {
            return;
        }
        List<double[]> places = new ArrayList<double[]>();
        places.add(StepKnown.at(run.get(0).edge));
        run.forEach(step -> places.add(StepKnown.at(step.to)));
        ways.says(board.worlds.at(0), places.get(0), places.get(run.size()), code(run), KnownWays.box(places), false, CHECKED.indexOf(answer));
    }

    private static int code(List<StepMap.Step> run) {
        int out = run.size();
        for (StepMap.Step step : run) {
            out = 31 * out + Arrays.hashCode(StepKnown.at(step.to));
        }
        return out | Integer.MIN_VALUE;
    }

    void keeps(List<StepRoad.Isle> isles, Map<Long, Double> dear) {
        for (KnownLeg leg : ways.all()) {
            if (!leg.isRoot()) {
                behind.computeIfAbsent(leg.before, k -> new ArrayList<KnownLeg>()).add(leg);
            }
        }
        Map<StepRoad.Start, List<StepArrival>> all = new IdentityHashMap<StepRoad.Start, List<StepArrival>>();
        for (StepRoad.Isle isle : isles) {
            List<StepRoad.Place> places = new ArrayList<StepRoad.Place>(isle.places.values());
            if (isle.end != null) {
                places.add(isle.end);
            }
            isle.starts.stream().filter(start -> start.before != null).forEach(start -> places.add(start.before));
            places.forEach(place -> all.computeIfAbsent(place.from, k -> new ArrayList<StepArrival>()).add(place.at));
        }
        all.forEach(this::keeps);
        for (StepRoad.Isle isle : isles) {
            isle.starts.stream().filter(start -> start.stop != null).forEach(this::stops);
        }
        prices(dear);
        board.direct.keeps(ways, board.worlds.at(0));
    }

    private void prices(Map<Long, Double> dear) {
        Map<Long, StepMap.Step> steps = new HashMap<Long, StepMap.Step>();
        for (StepLand.Node to : board.map.nodes) {
            for (StepMap.Step step : board.steps.into(to)) {
                Double price = step.beside ? null : dear.get(StepRoad.key(step));
                if (price != null && price > LEAST && price < StepMap.NEVER) {
                    steps.putIfAbsent(StepRoad.key(step), step);
                }
            }
        }
        steps.values().removeIf(step -> step.doors.isEmpty() && ways.shut(board.worlds.at(0), StepKnown.at(step.from), StepKnown.at(step.to)));
        steps.forEach((key, step) -> ways.says(board.worlds.at(0), StepKnown.at(step.from), StepKnown.at(step.to), StepKnown.doors(step), false, seconds(dear.get(key))));
    }

    private KnownLeg leg(StepRoad.Start start) {
        KnownLeg out = legs.get(start);
        if (out == null) {
            boolean chained = start.before != null && !(start.running.isEmpty() && StepPark.rests(start.player));
            out = chained ? stops(start) : ways.root(start.player, StepKnown.place(start.node));
            legs.put(start, out);
        }
        return out;
    }

    private KnownLeg stops(StepRoad.Start start) {
        List<StepArrival> to = new ArrayList<StepArrival>();
        to.add(start.before.at);
        KnownLeg before = keeps(start.before.from, to).get(start.before.at);
        if (before == null || start.stop == null) {
            return before;
        }
        return after(before, start.stop.keys, start.stop.yaws, Collections.<KnownClick>emptyList(), start.stop.player, start.node);
    }

    private Map<StepArrival, KnownLeg> keeps(StepRoad.Start from, List<StepArrival> places) {
        KnownLeg root = leg(from);
        Map<StepArrival, KnownLeg> out = new IdentityHashMap<StepArrival, KnownLeg>();
        if (root == null) {
            return out;
        }
        places.sort(Comparator.comparingInt(at -> at.tick));
        for (StepArrival at : places) {
            KnownLeg leg = root;
            int done = 0;
            for (KnownLeg next = next(leg, at, done); next != null; next = next(leg, at, done)) {
                leg = next;
                done += next.keys.length;
            }
            if (done < at.tick) {
                int since = done;
                List<KnownClick> clicks = at.clicks.stream().filter(click -> click.tick >= since).map(click -> new KnownClick(click.blocks, click.tick - since)).collect(Collectors.toList());
                leg = after(leg, Arrays.copyOfRange(at.keys, done, at.tick), Arrays.copyOfRange(at.yaws, done, at.tick), clicks, at.player, at.node);
            }
            ways.uses(leg);
            out.put(at, leg);
        }
        return out;
    }

    private KnownLeg next(KnownLeg before, StepArrival at, int done) {
        for (KnownLeg leg : behind.getOrDefault(before, Collections.<KnownLeg>emptyList())) {
            if (leg.isWhole() || leg.keys.length == 0 || done + leg.keys.length > at.tick) {
                continue;
            }
            boolean same = leg.clicks.size() == at.clicks.stream().filter(click -> click.tick >= done && click.tick < done + leg.keys.length).count();
            for (int i = 0; same && i < leg.keys.length; i++) {
                same = leg.keys[i] == at.keys[done + i] && leg.yaws[i] == at.yaws[done + i];
            }
            if (same) {
                return leg;
            }
        }
        return null;
    }

    private KnownLeg after(KnownLeg before, int[] keys, float[] yaws, List<KnownClick> clicks, FastPlayer end, StepLand.Node node) {
        for (KnownLeg leg : behind.getOrDefault(before, Collections.<KnownLeg>emptyList())) {
            if (!leg.isWhole() && Arrays.equals(leg.keys, keys) && Arrays.equals(leg.yaws, yaws)) {
                return leg;
            }
        }
        KnownLeg out = ways.after(before, keys, yaws, clicks, end, StepKnown.place(node));
        behind.computeIfAbsent(before, k -> new ArrayList<KnownLeg>()).add(out);
        return out;
    }
}
