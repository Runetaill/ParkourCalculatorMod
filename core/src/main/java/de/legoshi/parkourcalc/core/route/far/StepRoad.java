package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Collectors;

final class StepRoad {

    private static final long TELLS = 5_000_000_000L;
    private static final double STRETCH = 150.0;
    private static final double AHEAD = 25.0;
    private static final double FAILED = 60.0;
    private static final double NO = 3000.0;
    private static final double DEAR = 40.0;
    private static final double TRIED = 40.0;
    private static final double PER_SECOND = 8.0;
    private static final double BETTER = 3.0;
    private static final double PER_FAILURE = 3.0;
    private static final double MOST_FAILURES = 8.0;
    private static final double DOUBLES = 1.5e9;
    private static final double DEAREST = 3000.0;
    private static final int MOST_ISLES = 40;
    private static final int MOST_OTHERS = 6;
    private static final int MOST_REFUSED = 3;
    private static final int FROM_REST = 3;
    private static final long WAIT_NANOS = 30_000_000L;
    private static final long PATIENCE = 240_000_000_000L;
    private static final int STOPS = 8;
    private static final double FEW = 0.05;
    private static final double SAME = 1.0e-3;

    static final class Start {
        FastPlayer player;
        final StepLand.Node node;
        final boolean moves;
        Isle isle;
        Place before;
        StepPark.Stop stop;
        List<StepPresser.Click> running = Collections.emptyList();
        private boolean renewed;
        private boolean lost;

        Start(FastPlayer player, StepLand.Node node, boolean moves) {
            this.player = player;
            this.node = node;
            this.moves = moves;
        }
    }

    static final class Place {
        final Start from;
        StepArrival at;
        final List<StepArrival> others = new ArrayList<StepArrival>();
        Start start;
        double left;
        int fails;
        private boolean busy;

        Place(Start from, StepArrival at, double left) {
            this.from = from;
            this.at = at;
            this.left = left;
        }
    }

    static final class Isle {
        private final Map<Integer, Place> places = new LinkedHashMap<Integer, Place>();
        private final List<Start> starts = new ArrayList<Start>();
        private Place end;
        private Isle into;
        private int misses;
        private int refused;
        private int busy;
        private long spent;

        private double least() {
            return places.values().stream().mapToDouble(place -> place.left).min().orElse(StepMap.NEVER);
        }

        int misses() {
            return misses;
        }

        private Isle now() {
            return into == null ? this : into.now();
        }
    }

    static final class Job {
        final Place from;
        final List<StepLand.Node> line = new ArrayList<StepLand.Node>();
        private final Set<Long> tries = new HashSet<Long>();
        private Isle isle;
        StepLand.Node to;

        private Job(Place from) {
            this.from = from;
            line.add(from.at.node);
        }
    }

    private static final class Join {
        private final Place place;
        private final Isle isle;

        private Join(Place place, Isle isle) {
            this.place = place;
            this.isle = isle;
        }
    }

    final StepBoard first;
    final RouteEngine.Task task;
    final StepGround ground;
    private final StepAsks asks;
    private final int hands;
    private final List<Isle> isles = new ArrayList<Isle>();
    private final Isle real = new Isle();
    private final Map<Long, Double> dear = new HashMap<Long, Double>();
    private final Map<Long, double[]> spent = new HashMap<Long, double[]>();
    private final Map<Integer, Integer> targets = new HashMap<Integer, Integer>();
    private final Map<Long, Integer> tried = new HashMap<Long, Integer>();
    private final Set<Long> landed = new HashSet<Long>();
    private final Map<Integer, Long> stood = new HashMap<Integer, Long>();
    private final Deque<Join> joins = new ArrayDeque<Join>();
    private StepSpread.Reach reach;
    private boolean stale = true;
    private boolean others;
    private volatile int priced;
    private int asking;
    private volatile long gained = System.nanoTime();
    private volatile boolean done;
    private long told;
    private boolean taken;

    StepRoad(StepBoard first) {
        this.first = first;
        this.task = first.task;
        this.hands = first.workers;
        this.ground = new StepGround(first.map, true);
        this.asks = new StepAsks(task.world, task.origin(), this::over);
        Start start = new Start(task.origin(), first.map.start, false);
        start.isle = real;
        real.starts.add(start);
        isles.add(real);
        Place place = new Place(start, new StepArrival(start.node, start.player), 0.0);
        place.start = start;
        real.places.put(start.node.part, place);
    }

    boolean over() {
        return done || task.over() || System.nanoTime() - gained > PATIENCE / hands;
    }

    static long key(StepMap.Step step) {
        return key(step.from.part, step.to.part);
    }

    static long key(int from, int to) {
        return (long) from << 32 ^ to & 0xFFFFFFFFL;
    }

    boolean run() {
        says("ROAD begins, %d places on the map, %.0f ticks left", first.map.nodes.size(), first.steps.left(first.map.start));
        List<Thread> beside = new ArrayList<Thread>();
        for (int i = 1; i < hands; i++) {
            beside.add(task.beside(this::works));
        }
        works();
        for (Thread thread : beside) {
            try {
                thread.join();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        if (!taken) {
            new StepRoadEnd(first).tells(real.places.values());
        }
        says("ROAD ends, taken %b", taken);
        return taken;
    }

    private static String at(StepLand.Node node) {
        return String.format(Locale.ROOT, "%.1f %.2f %.1f", node.x, node.height, node.z);
    }

    private static void says(String format, Object... args) {
        if (RouteWhy.on()) {
            RouteWhy.says(format, args);
        }
    }

    private void works() {
        while (!over()) {
            List<StepMap.Step> asked = asked();
            if (asked != null) {
                answers(asked, asks.lands(asked));
                continue;
            }
            Job job = picks();
            if (job == null) {
                LockSupport.parkNanos(WAIT_NANOS);
                continue;
            }
            long began = System.nanoTime();
            try {
                works(job);
            } finally {
                ends(job, System.nanoTime() - began);
            }
        }
    }

    private void works(Job job) {
        Start start = starts(job.from);
        StepRoadPiece piece = new StepRoadPiece(this, job, start);
        piece.run();
        learns(piece, start);
        takes(job, piece);
    }

    private Start starts(Place place) {
        if (place.start != null) {
            return place.start;
        }
        StepLand.Node node = place.at.node;
        StepPark.Stop stop = node.stands() && !node.slime ? StepPark.stops(new StepWorlds(task).clicked(0, place.at.tick + StepRoadPiece.LATER, clicks(place)), place.at) : null;
        StepLand.Node under = stop == null ? null : ground.under(stop.player, task.world);
        Start out = stop == null ? new Start(place.at.player.copy(), node, true) : new Start(stop.player, under == null ? node : under, false);
        out.before = place;
        out.stop = stop;
        out.running = running(place, stop == null ? 0 : stop.keys.length);
        synchronized (this) {
            out.isle = place.from.isle;
            out.lost = place.from.lost;
            out.isle.starts.add(out);
            place.start = out;
        }
        return out;
    }

    private static List<StepPresser.Click> clicks(Place place) {
        List<StepPresser.Click> out = new ArrayList<StepPresser.Click>(place.from.running);
        out.addAll(place.at.clicks);
        return out;
    }

    private static List<StepPresser.Click> running(Place place, int ticks) {
        int now = place.at.tick + ticks;
        return clicks(place).stream().filter(click -> click.blocks.stays() || click.blocks.staysOpen() || click.tick + click.blocks.busy() + StepPark.AFTER > now)
                .map(click -> new StepPresser.Click(click.blocks, click.tick - now)).collect(Collectors.toList());
    }

    private synchronized List<StepMap.Step> asked() {
        if (real.busy == 0 || asking >= Math.max(1, hands / 2)) {
            return null;
        }
        Place front = front(real, true);
        List<StepMap.Step> out = front == null ? null : asks.next(line(front, null));
        asking += out == null ? 0 : 1;
        return out;
    }

    private synchronized void answers(List<StepMap.Step> asked, boolean lands) {
        asking--;
        if (!lands) {
            says("ROAD says no to %s > %s", at(asked.get(0).from), at(asked.get(asked.size() - 1).to));
            dear.merge(key(asked.get(asked.size() - 1)), NO, Math::max);
            priced++;
            stale = true;
        }
    }

    private synchronized Job picks() {
        if (done) {
            return null;
        }
        renews();
        Place front = front(real, false);
        if (front != null && real.busy == 0) {
            return job(front);
        }
        Place lead = front(real, true);
        List<Isle> on = new ArrayList<Isle>();
        if (lead != null) {
            places(line(lead, null));
            line(lead, on);
        }
        List<Isle> open = isles.stream().filter(isle -> isle != real && isle.end == null && isle.busy == 0)
                .sorted(Comparator.comparing((Isle isle) -> !on.contains(isle)).thenComparing(isle -> isle.spent)).collect(Collectors.toList());
        boolean whole = on.stream().anyMatch(isle -> isle.end != null);
        if (front != null && open.stream().noneMatch(on::contains) && (whole || real.busy < 2)) {
            return job(front);
        }
        for (Isle isle : open) {
            Place place = front(isle, false);
            if (place != null) {
                return job(place);
            }
        }
        return front == null ? null : job(front);
    }

    private static Place front(Isle isle, boolean busyToo) {
        return isle.places.values().stream().filter(place -> place.left < StepMap.NEVER && (busyToo || !place.busy))
                .min(Comparator.comparingDouble(place -> place.left + FAILED * place.fails)).orElse(null);
    }

    private Job job(Place from) {
        if (tried.isEmpty()) {
            return begins(from);
        }
        StepSpread.Reach known = reach;
        others = true;
        reach = first.steps.reach(this::price, proven());
        Place best = from.from.isle.places.values().stream().filter(place -> !place.busy && place.left < StepMap.NEVER)
                .min(Comparator.comparingDouble(place -> left(place.at.node, place.at.player) + FAILED * place.fails)).orElse(from);
        Job out = begins(best);
        others = false;
        reach = known;
        return out;
    }

    private Job begins(Place from) {
        Job out = target(from);
        for (int i = 0; i < MOST_OTHERS && targets.containsKey(out.to.part); i++) {
            from.busy = true;
            Place next = front(from.from.isle, false);
            from.busy = false;
            if (next == null || next == from) {
                break;
            }
            from = next;
            out = target(from);
        }
        targets.merge(out.to.part, 1, Integer::sum);
        out.from.busy = true;
        out.isle = out.from.from.isle;
        out.isle.busy++;
        out.tries.forEach(key -> tried.merge(key, 1, Integer::sum));
        return out;
    }

    private Job target(Place from) {
        Job out = new Job(from);
        Isle own = from.from.isle;
        double ticks = 0.0;
        for (StepMap.Step step : line(from, null)) {
            ticks += step.ticks;
            out.line.add(step.to);
            if (step.from.part != step.to.part && !landed.contains(key(step))) {
                out.tries.add(key(step));
            }
            out.to = step.to;
            Isle isle = isle(step.to.part);
            if (step.to.aim || isle != null && isle != own && ticks > AHEAD || ticks >= STRETCH && step.to.stands() && !step.to.slime && !own.places.containsKey(step.to.part)) {
                break;
            }
        }
        out.to = out.to == null ? from.at.node : out.to;
        return out;
    }

    private synchronized void ends(Job job, long took) {
        job.from.busy = false;
        targets.merge(job.to.part, -1, Integer::sum);
        targets.remove(job.to.part, 0);
        job.tries.forEach(key -> tried.computeIfPresent(key, (same, count) -> count > 1 ? count - 1 : null));
        Isle isle = job.isle.now();
        isle.busy--;
        isle.spent += took;
    }

    private void places(List<StepMap.Step> line) {
        double ticks = 0.0;
        for (StepMap.Step step : line) {
            ticks += step.ticks;
            if (isle(step.to.part) != null) {
                ticks = 0.0;
                continue;
            }
            if (isles.size() > MOST_ISLES || ticks < STRETCH || !step.to.stands() || step.to.slime || step.to.moved() || left(step.to, null) < STRETCH / 2.0 || real.places.containsKey(step.to.part)) {
                continue;
            }
            FastPlayer rest = StepPark.rests(task.world, ground, step.to, task.origin());
            if (rest != null) {
                ticks = 0.0;
                begins(new Isle(), new Start(rest, step.to, false));
            }
        }
    }

    private void begins(Isle isle, Start start) {
        start.isle = isle;
        isle.starts.add(start);
        Place place = new Place(start, new StepArrival(start.node, start.player), left(start.node, null));
        place.start = start;
        isle.places.put(start.node.part, place);
        isles.add(isle);
    }

    private Isle isle(int part) {
        for (Isle isle : isles) {
            if (isle != real && isle.starts.get(0).node.part == part) {
                return isle;
            }
        }
        return null;
    }

    private void renews() {
        if (!stale) {
            return;
        }
        stale = false;
        reach = first.steps.reach(this::price, proven());
        for (Isle isle : isles) {
            isle.places.values().forEach(place -> place.left = left(place.at.node, place.at.player));
        }
    }

    private double price(StepMap.Step step) {
        return dear.getOrDefault(key(step), 0.0) + (others ? TRIED * tried.getOrDefault(key(step), 0) : 0.0);
    }

    private int[][] proven() {
        Map<Integer, Set<Integer>> known = new HashMap<Integer, Set<Integer>>();
        for (Isle isle : isles) {
            int start = isle.starts.get(0).node.id;
            if (isle == real) {
                continue;
            }
            isle.places.values().forEach(place -> known.computeIfAbsent(place.at.node.id, k -> new HashSet<Integer>()).add(start));
            if (isle.end != null) {
                first.map.aims.forEach(aim -> known.computeIfAbsent(aim.id, k -> new HashSet<Integer>()).add(start));
            }
        }
        int[][] out = new int[first.map.nodes.size()][];
        known.forEach((node, starts) -> out[node] = starts.stream().mapToInt(i -> i).toArray());
        return out;
    }

    private double left(StepLand.Node node, FastPlayer player) {
        if (node.aim) {
            return 0.0;
        }
        if (player == null || !StepBounces.springs(node)) {
            return reach.left(node);
        }
        double speed = Math.max(StepLand.JUMP, player.motionY);
        double least = StepMap.NEVER;
        for (StepMap.Step step : first.steps.from(node)) {
            least = Math.min(least, left(step, speed));
        }
        return least;
    }

    private double left(StepMap.Step step, double speed) {
        if (step.beside || StepBounces.springs(step.from) && !step.carried(speed)) {
            return StepMap.NEVER;
        }
        double after = step.to.aim ? 0.0 : first.steps.ends(step, reach, speed);
        after = StepBounces.springs(step.to) && step.id() >= 0 ? Math.min(after, FAILED + reach.beyond[step.id()]) : after;
        return step.cost(speed) + price(step) + after;
    }

    List<StepMap.Step> line(Place from, List<Isle> on) {
        List<StepMap.Step> out = new ArrayList<StepMap.Step>();
        Set<Long> seen = new HashSet<Long>();
        StepLand.Node at = from.at.node;
        double speed = StepBounces.springs(at) ? Math.max(StepLand.JUMP, from.at.player.motionY) : StepLand.JUMP;
        while (!at.aim && seen.add(once(at, speed))) {
            Isle isle = out.isEmpty() ? null : isle(at.part);
            if (isle != null) {
                if (on != null) {
                    on.add(isle);
                }
                if (isle.end != null) {
                    return out;
                }
                StepLand.Node there = isle.places.values().stream().min(Comparator.comparingDouble(place -> place.left)).get().at.node;
                if (there != at) {
                    at = there;
                    speed = StepLand.JUMP;
                    if (at.aim || !seen.add(once(at, speed))) {
                        return out;
                    }
                }
            }
            StepMap.Step best = null;
            double least = StepMap.NEVER;
            for (StepMap.Step step : first.steps.from(at)) {
                double left = left(step, speed);
                if (left < least) {
                    least = left;
                    best = step;
                }
            }
            if (best == null) {
                return out;
            }
            speed = !StepBounces.springs(best.to) ? StepLand.JUMP : StepBounces.springs(at) ? StepBounces.strength(speed, best.to.height - at.height) : best.bounce;
            at = best.to;
            out.add(best);
        }
        return out;
    }

    private static long once(StepLand.Node at, double speed) {
        return (long) at.id << 20 | (StepBounces.springs(at) ? Math.round(speed * 1000.0) & 0xFFFFF : 0L);
    }

    synchronized double least(Start start) {
        return start.isle.least();
    }

    synchronized Set<Integer> places(Start start) {
        return new HashSet<Integer>(start.isle.places.keySet());
    }

    synchronized Place best(Start start) {
        return front(start.isle, true);
    }

    synchronized long stood(Job job) {
        return job.line.stream().mapToLong(node -> stood.getOrDefault(node.part, 0L)).max().orElse(0L);
    }

    private static boolean gains(Isle isle, StepRoadPiece piece) {
        return piece.best == null || piece.reached.stream().filter(part -> !piece.known.contains(part)).map(isle.places::get)
                .anyMatch(place -> place != null && place.left < piece.best.left - BETTER);
    }

    synchronized double worth(StepArrival at) {
        return left(at.node, at.player);
    }

    synchronized void lands(Start from, StepArrival at) {
        Place place = new Place(from, at, left(at.node, at.player));
        if (from.lost || from.renewed && !replays(place)) {
            return;
        }
        Isle isle = from.isle;
        Place known = isle.places.get(at.node.part);
        if (known == null || at.node.slime && place.left < known.left - 1.0) {
            isle.places.put(at.node.part, place);
            stale |= known == null && isle != real;
        } else if (known.from == from && at.node.stands() && !at.node.slime && known.others.size() < MOST_OTHERS) {
            known.others.add(place.at);
        }
        Isle other = isle(at.node.part);
        if (other != null && other != isle) {
            joins.add(new Join(known != null && known.from == from ? known : place, other));
        }
    }

    synchronized boolean passes(Job job) {
        Isle isle = job.from.from.isle.now();
        Place there = isle.places.get(job.to.part);
        return job.to.aim ? isle.end != null : there != null && there.from != job.from.start && there.left < job.from.left;
    }

    int priced() {
        return priced;
    }

    synchronized Map<Long, Double> prices() {
        return new HashMap<Long, Double>(dear);
    }

    private synchronized void learns(StepRoadPiece piece, Start start) {
        int skip = start.moves || start.node == first.map.start ? 0 : start.node.part;
        piece.spent().forEach((key, cost) -> {
            if (skip != 0 && (int) (key >> 32) == skip) {
                return;
            }
            double[] all = spent.computeIfAbsent(key, k -> new double[2]);
            all[0] += cost[0];
            all[1] += cost[1];
            double price = PER_FAILURE * Math.min(MOST_FAILURES, all[1]) + Math.min(DEAREST, PER_FAILURE * (Math.pow(2.0, all[0] / DOUBLES) - 1.0));
            if (price > PER_FAILURE && price > dear.getOrDefault(key, 0.0)) {
                dear.put(key, price);
                stale = true;
            }
        });
        landed.addAll(piece.landed());
        piece.landed().forEach(key -> {
            spent.remove(key);
            stale |= dear.remove(key) != null;
        });
    }

    private synchronized void takes(Job job, StepRoadPiece piece) {
        Place from = job.from;
        Isle isle = from.start.isle.now();
        if (piece.end != null && job.to.aim && !from.start.lost) {
            Place end = new Place(from.start, piece.end, 0.0);
            isle.end = !from.start.renewed || replays(end) ? end : isle.end;
            stale = true;
        }
        boolean gains = isle.end != null && piece.end != null && job.to.aim || gains(isle, piece);
        gained = gains ? System.nanoTime() : gained;
        says("ROAD piece %s > %s %s after %.1f s, %.1f flown, left %.0f > %.0f, %d parts, real %.0f", at(from.at.node), at(job.to), piece.end != null ? "lands" : "misses", piece.took() / 1.0e9, piece.flown / 1.0e9, piece.least, isle.least(), isles.size(), real.least());
        dears();
        isle.misses = gains ? 0 : piece.end == null ? isle.misses + 1 : isle.misses;
        if (piece.end != null && !gains) {
            from.fails++;
        }
        if (piece.end == null && !gains) {
            fails(from, piece);
        }
        while (!joins.isEmpty()) {
            joins(joins.poll());
        }
        if (real.end != null) {
            finishes();
        }
    }

    private void finishes() {
        StepRoadEnd end = new StepRoadEnd(first);
        taken = end.lands(real.end);
        done = taken;
        if (!taken) {
            Place broken = end.broken(real.end);
            says("ROAD is refused, breaks at %s", broken == null ? "no place" : at(broken.at.node) + " tick " + end.tick(broken));
            keepsWhatHolds(real, real.starts.get(0), broken == null ? real.end : broken);
            real.end = null;
            stale = true;
        }
    }

    private void dears() {
        Place front = front(real, true);
        if (!RouteWhy.on() || front == null || System.nanoTime() - told < TELLS) {
            return;
        }
        told = System.nanoTime();
        List<StepMap.Step> line = line(front, null);
        String out = line.stream().filter(step -> price(step) >= DEAR).limit(6)
                .map(step -> String.format(Locale.ROOT, "%s > %s +%.0f", at(step.from), at(step.to), price(step))).collect(Collectors.joining(" | "));
        says("ROAD front %s, %d fails, %.0f left, %d jumps, dear: %s", at(front.at.node), front.fails, front.left, line.size(), out);
    }

    private void fails(Place from, StepRoadPiece piece) {
        from.fails++;
        StepMap.Step stuck = null;
        for (StepMap.Step step : line(from, null)) {
            boolean begun = step.from.part == from.at.node.part || piece.reached.contains(step.from.part);
            if (step.from.part != step.to.part && begun && !piece.reached.contains(step.to.part)) {
                stuck = step;
                break;
            }
        }
        if (stuck == null) {
            return;
        }
        stood.merge(stuck.from.part, piece.took(), Long::sum);
        boolean rested = !from.start.moves && from.start.node != first.map.start && stuck.from.part == from.at.node.part;
        if (rested && from.fails < FROM_REST) {
            from.fails++;
            return;
        }
        double more = Math.max(DEAR, PER_SECOND * piece.took() / 1.0e9);
        says("ROAD stuck at %s > %s, %.0f ticks dearer", at(stuck.from), at(stuck.to), more);
        dear.merge(key(stuck), more, (old, added) -> 2.0 * old + added);
        priced++;
        stale = true;
    }

    private void joins(Join join) {
        Isle isle = join.isle;
        Isle into = join.place.from.isle.now();
        if (!isles.contains(isle) || !isles.contains(into) || into == isle) {
            return;
        }
        Start start = isle.starts.get(0);
        List<StepArrival> all = new ArrayList<StepArrival>(join.place.others);
        all.add(0, join.place.at);
        for (StepArrival at : all) {
            Place place = at == join.place.at ? join.place : new Place(join.place.from, at, join.place.left);
            StepPark.Stop stop = StepPark.onto(new StepWorlds(task).clicked(0, at.tick + StepRoadPiece.LATER, clicks(place)), at, start.player);
            if (stop != null) {
                joins(into, isle, start, place, stop);
                return;
            }
        }
        into.places.remove(join.place.at.node.part, join.place);
        says("ROAD refuses a join at %s", at(start.node));
        if (++isle.refused >= MOST_REFUSED) {
            advances(isle);
        }
    }

    private void joins(Isle into, Isle isle, Start start, Place place, StepPark.Stop stop) {
        FastPlayer ideal = start.player;
        start.before = place;
        Kept best = null;
        for (int i = 0; i < STOPS && stop != null && (best == null || best.lost > isle.places.size() * FEW); i++) {
            Kept kept = new Kept(isle);
            start.stop = stop;
            start.running = running(place, stop.keys.length);
            start.player = stop.player;
            start.renewed = true;
            Map<Place, Boolean> known = new HashMap<Place, Boolean>();
            kept.lost = (int) isle.places.values().stream().filter(one -> !holds(one, start, known)).count();
            kept.stop = stop;
            says("ROAD stop %d at %s off %.2e %.2e loses %d of %d", i, at(start.node), stop.player.posX - ideal.posX, stop.player.posZ - ideal.posZ, kept.lost, isle.places.size());
            kept.returns();
            best = best == null || kept.lost < best.lost ? kept : best;
            stop = best.lost == 0 ? null : StepPark.again(new StepWorlds(task).clicked(0, place.at.tick + StepRoadPiece.LATER, clicks(place)), place.at, ideal, stop, i);
        }
        start.stop = best.stop;
        start.running = running(place, start.stop.keys.length);
        start.player = start.stop.player;
        start.renewed = true;
        keepsWhatHolds(isle, start, null);
        for (Start one : isle.starts) {
            one.isle = into;
            into.starts.add(one);
        }
        isle.places.forEach(into.places::putIfAbsent);
        into.end = into.end == null ? isle.end : into.end;
        into.busy += isle.busy;
        isle.into = into;
        isles.remove(isle);
        gained = System.nanoTime();
        says("ROAD joins at %s, %d clicks still run, %d parts left", at(start.node), start.running.size(), isles.size());
        stale = true;
    }

    private static final class Kept {
        private final Map<Start, FastPlayer> players = new HashMap<Start, FastPlayer>();
        private final Map<Start, List<StepPresser.Click>> running = new HashMap<Start, List<StepPresser.Click>>();
        private final Set<Start> renewed = new HashSet<Start>();
        private final Map<Place, StepArrival> places = new HashMap<Place, StepArrival>();
        private final Map<Place, List<StepArrival>> others = new HashMap<Place, List<StepArrival>>();
        private StepPark.Stop stop;
        private int lost;

        private Kept(Isle isle) {
            for (Start start : isle.starts) {
                players.put(start, start.player);
                running.put(start, start.running);
                if (start.renewed) {
                    renewed.add(start);
                }
                keeps(start.before);
            }
            isle.places.values().forEach(this::keeps);
        }

        private void keeps(Place place) {
            if (place != null) {
                places.put(place, place.at);
                others.put(place, new ArrayList<StepArrival>(place.others));
            }
        }

        private void returns() {
            players.forEach((start, player) -> start.player = player);
            running.forEach((start, clicks) -> start.running = clicks);
            players.keySet().forEach(start -> start.renewed = renewed.contains(start));
            places.forEach((place, at) -> place.at = at);
            others.forEach((place, all) -> {
                place.others.clear();
                place.others.addAll(all);
            });
        }
    }

    private void keepsWhatHolds(Isle isle, Start root, Place wrong) {
        Map<Place, Boolean> known = new HashMap<Place, Boolean>();
        if (wrong != null) {
            known.put(wrong, false);
        }
        int all = isle.places.size();
        List<Start> lost = isle.starts.stream().filter(start -> start != root && !holds(start, root, known)).collect(Collectors.toList());
        List<Place> broken = isle.places.values().stream().filter(place -> !holds(place, root, known)).collect(Collectors.toList());
        Place end = isle.end;
        isle.end = end != null && holds(end, root, known) ? end : null;
        isle.places.values().removeAll(broken);
        isle.starts.removeAll(lost);
        lost.forEach(start -> start.lost = true);
        for (Start start : lost) {
            if (start.lost && !start.moves && start.running.isEmpty()) {
                splits(start, lost, broken, end);
            }
        }
        isle.places.values().stream().filter(place -> lost.contains(place.start)).forEach(place -> place.start = null);
        if (!broken.isEmpty() || !lost.isEmpty()) {
            says("ROAD behind %s %d of %d places hold, %d clicks still run, %d starts lost, end kept %b of %b", at(root.node), isle.places.size(), all, root.running.size(), lost.stream().filter(start -> start.lost).count(), isle.end != null, end != null);
        }
    }

    private void splits(Start root, List<Start> starts, List<Place> places, Place end) {
        if (isle(root.node.part) != null) {
            return;
        }
        List<Start> own = starts.stream().filter(start -> start != root && after(start, root)).collect(Collectors.toList());
        List<Place> behind = places.stream().filter(place -> after(place.from, root)).collect(Collectors.toList());
        root.before = null;
        root.stop = null;
        root.lost = false;
        Isle out = new Isle();
        begins(out, root);
        for (Start start : own) {
            start.lost = false;
            start.isle = out;
            out.starts.add(start);
        }
        behind.forEach(place -> out.places.putIfAbsent(place.at.node.part, place));
        out.end = end != null && after(end.from, root) ? end : null;
    }

    private boolean holds(Start start, Start root, Map<Place, Boolean> known) {
        return start == root || after(start, root) && holds(start.before, root, known) && begun(start);
    }

    private boolean holds(Place place, Start root, Map<Place, Boolean> known) {
        Boolean out = known.get(place);
        if (out == null) {
            out = holds(place.from, root, known) && replays(place);
            known.put(place, out);
        }
        return out;
    }

    private boolean begun(Start start) {
        StepArrival before = start.before.at;
        FastPlayer player = before.player.copy();
        if (start.stop != null) {
            player = new StepWorlds(task).clicked(0, before.tick + StepRoadPiece.LATER, clicks(start.before)).plays(before, start.stop.keys, start.stop.yaws);
            if (!near(player, start.player)) {
                return false;
            }
        }
        start.player = player;
        start.renewed = true;
        start.running = running(start.before, start.stop == null ? 0 : start.stop.keys.length);
        return true;
    }

    private boolean replays(Place place) {
        StepArrival at = place.at;
        StepArrival from = new StepArrival(place.from.node, place.from.player);
        FastPlayer player = new StepWorlds(task).clicked(0, at.tick + 1, clicks(place)).plays(from, at.keys, at.yaws);
        if (!near(player, at.player)) {
            return false;
        }
        place.at = at.keys.length == 0 ? from : new StepArrival(from, at.node, player, at.keys, at.yaws);
        place.at.clicks = at.clicks;
        place.others.clear();
        return true;
    }

    static boolean near(FastPlayer a, FastPlayer b) {
        return a.onGround == b.onGround && Math.abs(a.posX - b.posX) < SAME && Math.abs(a.posY - b.posY) < SAME && Math.abs(a.posZ - b.posZ) < SAME
                && Math.abs(a.motionX - b.motionX) < SAME && Math.abs(a.motionY - b.motionY) < SAME && Math.abs(a.motionZ - b.motionZ) < SAME;
    }

    private void advances(Isle isle) {
        Start old = isle.starts.get(0);
        Start best = null;
        long most = 0L;
        for (Start start : isle.starts) {
            long behind = start == old || start.moves || !start.running.isEmpty() ? 0L : isle.places.values().stream().filter(place -> after(place.from, start)).count();
            if (behind > most) {
                most = behind;
                best = start;
            }
        }
        isle.refused = 0;
        stale = true;
        if (best == null) {
            isles.remove(isle);
            isle.starts.forEach(start -> start.lost = true);
            return;
        }
        Start next = best;
        isle.places.values().removeIf(place -> !after(place.from, next));
        isle.starts.stream().filter(start -> !after(start, next)).forEach(start -> start.lost = true);
        isle.starts.removeIf(start -> start == next || start.lost);
        isle.starts.add(0, next);
        next.before = null;
        next.stop = null;
        isle.end = isle.end != null && after(isle.end.from, next) ? isle.end : null;
        Place place = new Place(next, new StepArrival(next.node, next.player), left(next.node, null));
        place.start = next;
        isle.places.put(next.node.part, place);
    }

    private static boolean after(Start start, Start root) {
        for (Start at = start; at != null; at = at.before == null ? null : at.before.from) {
            if (at == root) {
                return true;
            }
        }
        return false;
    }
}
