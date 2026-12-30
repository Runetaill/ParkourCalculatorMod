package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.NearGoal;
import de.legoshi.parkourcalc.core.route.hop.RouteHops;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class WaySteps {

    private static final int LEAST = 25;
    private static final int MOST = 75;
    private static final int LEAST_SLACK = 5;
    private static final int MOST_SLACK = 20;
    private static final double SHARE = 0.5;
    private static final double DRY = 6.0;
    private static final double PAUSE = 1.0;
    private static final double SECONDS = 0.4;
    private static final double LONGER = 2.0;
    private static final int TIMES = 4;
    private static final int BEHIND = 4;
    private static final double REST_SECONDS = 0.7;
    private static final double NEAR = 0.3;
    private static final double SLOW = 0.05;
    private static final double SAME_HEIGHT = 0.001;

    static final class Stretch {
        private final StepArrival from;
        private final StepArrival to;
        private final double slack;
        private final double seconds;
        private final List<Object> name;
        private final List<StepArrival> behind;

        private Stretch(StepArrival from, StepArrival to, double slack, double seconds, List<Object> name, List<StepArrival> behind) {
            this.from = from;
            this.to = to;
            this.slack = slack;
            this.seconds = seconds;
            this.name = name;
            this.behind = behind;
        }

        private int ticks() {
            return to.tick - from.tick;
        }

        private double shared(Stretch other) {
            double both = Math.min(to.tick, other.to.tick) - Math.max(from.tick, other.from.tick);
            return Math.max(0.0, both) / Math.max(ticks(), other.ticks());
        }
    }

    private final StepWays ways;
    private final RouteEngine.Task task;
    private final FastWorld world;
    private final Map<List<Object>, Integer> times = new HashMap<List<Object>, Integer>();
    private final List<Stretch> asked = new ArrayList<Stretch>();
    private List<Stretch> all = new ArrayList<Stretch>();
    private StepWays.Way way;
    private StepWays.Way known;
    private double gained;
    private double elsewhere;
    private double own;
    private double paused;

    WaySteps(StepWays ways, RouteEngine.Task task) {
        this.ways = ways;
        this.task = task;
        world = task.world;
    }

    void asks(double seconds) {
        elsewhere += seconds;
    }

    Stretch next() {
        if (known != ways.way) {
            known = ways.way;
            gained = elsewhere;
        }
        if (elsewhere - gained < DRY || elsewhere + own < paused || own > SHARE * (elsewhere + own)) {
            return null;
        }
        if (way != known) {
            way = known;
            long began = StepClock.nanos();
            all = stretches();
            own += (StepClock.nanos() - began) / 1.0e9;
        }
        Stretch out = null;
        double best = 0.0;
        for (Stretch one : all) {
            int had = times.getOrDefault(one.name, 0);
            double seconds = SECONDS * Math.pow(LONGER, had);
            double beside = asked.stream().mapToDouble(other -> other.name.equals(one.name) ? 0.0 : other.seconds * other.shared(one)).sum();
            double worth = had >= TIMES ? 0.0 : one.slack / (seconds + beside);
            if (worth > best) {
                best = worth;
                out = new Stretch(one.from, one.to, one.slack, seconds, one.name, one.behind);
            }
        }
        if (out == null) {
            paused = elsewhere + own + PAUSE;
            return null;
        }
        times.merge(out.name, 1, Integer::sum);
        asked.add(out);
        own += out.seconds;
        return out;
    }

    private final class Asked {
        private final StepArrival from;
        private final StepArrival to;
        private final int known;
        private int joined;
        private StepArrival sooner;
        private StepClock clock;

        private Asked(StepArrival from, StepArrival to) {
            this.from = from;
            this.to = to;
            known = to.tick - from.tick;
            joined = known;
        }

        private void by(RouteEngine engine, double seconds) {
            clock = StepClock.after((long) (seconds * 1.0e9));
            FastPlayer end = to.player;
            NearGoal goal = end.motionY < SLOW ? new NearGoal(end.posX, end.posY, end.posZ, NEAR) : new NearGoal(end.posX, end.posY, end.posZ, NEAR, end.motionY - SLOW);
            engine.search(task.to(goal, new FastWorld[]{world}, from.player, () -> joined, () -> clock.over() || task.over()), this::takes);
        }

        private boolean takes(int[] keys, float[] yaws) {
            if (keys.length >= joined || clock.over()) {
                return false;
            }
            FastPlayer end = to.player;
            FastPlayer there = ModelReplay.states(new FastWorld[]{world}, 0, from.player, keys, yaws)[keys.length];
            if (!there.onGround || Math.abs(there.posY - end.posY) > SAME_HEIGHT || Math.abs(there.motionY - end.motionY) > SLOW) {
                return false;
            }
            StepArrival next = new StepArrival(from, to.node, there, keys, yaws);
            sooner = sooner == null || next.tick < sooner.tick ? next : sooner;
            if (!ways.returns(next, clock::over)) {
                return false;
            }
            joined = keys.length;
            return true;
        }
    }

    void solves(Stretch stretch) {
        long began = StepClock.nanos();
        Asked first = new Asked(stretch.from, stretch.to);
        first.by(new RouteSteps(), stretch.seconds);
        boolean isOpen = first.sooner != null && first.sooner.tick < stretch.from.tick + first.joined;
        for (int i = 0; isOpen && i < stretch.behind.size(); i++) {
            Asked next = new Asked(first.sooner, stretch.behind.get(i));
            next.by(new RouteHops(), REST_SECONDS);
            isOpen = next.joined == next.known;
        }
        if (first.sooner != null) {
            ways.lands(first.sooner);
        }
        double seconds = (StepClock.nanos() - began) / 1.0e9;
        synchronized (ways) {
            own += seconds - stretch.seconds;
        }
    }

    private List<Stretch> stretches() {
        List<Stretch> out = new ArrayList<Stretch>();
        List<StepArrival> landings = new ArrayList<StepArrival>(ways.landings.values());
        landings.sort(Comparator.comparingInt(landing -> landing.tick));
        for (StepArrival from : landings) {
            if (!from.player.onGround) {
                continue;
            }
            double[] plain = ways.plain(from.node, MOST);
            for (int i = 0; i < landings.size(); i++) {
                StepArrival to = landings.get(i);
                int ticks = to.tick - from.tick;
                double slack = ticks < LEAST || ticks > MOST || !to.player.onGround || to.node.aim ? 0.0 : Math.min(MOST_SLACK, ticks - Math.min(ticks, plain[to.node.id]));
                if (slack >= LEAST_SLACK) {
                    out.add(new Stretch(from, to, slack, 0.0, Arrays.<Object>asList(from.node, to.node, ticks), behind(landings, i)));
                }
            }
        }
        return out;
    }

    private static List<StepArrival> behind(List<StepArrival> landings, int at) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        for (int i = at + 1; i < landings.size() && out.size() < BEHIND; i++) {
            if (landings.get(i).player.onGround && !landings.get(i).node.aim) {
                out.add(landings.get(i));
            }
        }
        return out;
    }
}
