package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.hop.HopTimes;
import de.legoshi.parkourcalc.core.route.hop.HopTimes.Click;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.stream.Collectors;

final class PressTimes implements PressSight.Work, HopTimes.Near {

    private static final int MOST = 5;
    static final int MOST_TICKS = 110;
    private static final int LOOKS = 3;
    private static final int SOONER = 12;
    private static final int WIDER = 12;
    private static final long WAY_NANOS = 2_000_000_000L;

    private final PressWay from;
    private final int past;
    private final FastWorld plain;
    private final int still;
    private final FastPlayer origin;
    private final RouteGoal goal;
    private final IntSupplier limit;
    private final Predicate<PressWay> lands;
    private final List<PressedBlocks> switches = new ArrayList<PressedBlocks>();
    private final Set<List<List<Integer>>> failed = ConcurrentHashMap.newKeySet();
    private final List<Click> held = new ArrayList<Click>();
    private final boolean bySince;
    private volatile HopSearch search;
    private PressSight sight;
    private HopScenes scenes = HopScenes.withClicks();
    private PressSpots spots = new PressSpots();
    private List<Click> only = Collections.emptyList();
    private volatile List<Click> found;
    private boolean far = true;

    PressTimes(PressWay from, RouteGoal goal, List<PressedBlocks> near, IntSupplier limit, boolean bySince, Predicate<PressWay> lands) {
        this.bySince = bySince;
        this.from = from;
        this.past = from.keys.length;
        this.still = from.presses() > 0 ? MOST_TICKS : still(from.worlds);
        this.plain = from.presses() > 0 ? from.settled() : from.worlds[0];
        this.origin = from.player;
        this.goal = goal;
        this.limit = limit;
        this.lands = lands;
        List<PressedBlocks> fitting = new ArrayList<PressedBlocks>();
        for (PressedBlocks press : near) {
            if (press.after == 0 && press.pistons.isEmpty() && press.hints.isEmpty() && !press.opened(plain).equals(plain) && fitting.stream().noneMatch(other -> meet(other, press))) {
                fitting.add(press);
            }
        }
        Set<PressedBlocks> nearest = fitting.stream().sorted(Comparator.comparingDouble(this::detour)).limit(MOST).collect(Collectors.toCollection(() -> Collections.newSetFromMap(new IdentityHashMap<PressedBlocks, Boolean>())));
        for (PressedBlocks press : fitting) {
            if (nearest.contains(press)) {
                int click = from.free(press.button) - press.busy();
                if (from.holds(press.button) && click + press.ticks > past) {
                    held.add(new Click(switches.size(), click - past, click - past, click - past));
                }
                switches.add(press);
            }
        }
    }

    private double detour(PressedBlocks press) {
        AABB r = goal.region();
        double x = press.button[0] + 0.5;
        double y = press.button[1] + 0.5;
        double z = press.button[2] + 0.5;
        return apart(origin.posX - x, origin.posY - y, origin.posZ - z) + apart((r.min.x + r.max.x) / 2.0 - x, r.max.y - y, (r.min.z + r.max.z) / 2.0 - z);
    }

    private static double apart(double x, double y, double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }

    PressTimes on(HopScenes known) {
        scenes = known;
        return this;
    }

    PressTimes on(PressSpots known) {
        spots = known;
        return this;
    }

    PressTimes near() {
        far = false;
        return this;
    }

    void widens() {
        far = true;
        search = null;
    }

    boolean isOff() {
        HopSearch now = search;
        return !far && now != null && now.isOff();
    }

    PressTimes tells(PressSight sight) {
        this.sight = sight;
        return this;
    }

    @Override
    public void shows(PressSight sight) {
        HopSearch now = search;
        HopSearch.Seen seen = now == null ? null : now.seen();
        if (now != null) {
            sight.stood(now.stood());
        }
        if (seen != null) {
            sight.tries(from, seen.places, seen.clicks.stream().map(click -> switches.get(click.which)).collect(Collectors.toList()), seen.clicks.stream().map(click -> click.at).collect(Collectors.toList()));
        }
    }

    private static int still(FastWorld[] worlds) {
        int out = 0;
        while (out < worlds.length && worlds[out] == worlds[0]) {
            out++;
        }
        return out == worlds.length ? MOST_TICKS : Math.min(MOST_TICKS, out);
    }

    boolean helps() {
        return !switches.isEmpty();
    }

    boolean hurries() {
        return switches.stream().anyMatch(press -> !press.stays());
    }

    List<int[]> shut() {
        return switches.stream().filter(press -> !press.stays()).flatMap(press -> press.hatches.stream()).filter(at -> plain.at(at[0], at[1], at[2]).boxCount == 1).collect(Collectors.toList());
    }

    private static boolean meet(PressedBlocks one, PressedBlocks other) {
        return one.hatches.stream().anyMatch(a -> other.hatches.stream().anyMatch(b -> Arrays.equals(a, b)));
    }

    long size() {
        return search == null ? 0L : search.size();
    }

    void forgets() {
        search = null;
    }

    int least() {
        return search == null ? 0 : search.provenTicks();
    }

    boolean run(BooleanSupplier over, IntSupplier hands, int threads, Function<Runnable, Thread> crew) {
        if (sight == null) {
            return works(over, hands, threads, crew);
        }
        sight.begins(this);
        try {
            return works(over, hands, threads, crew);
        } catch (HopScenes.Ended e) {
            return false;
        } finally {
            sight.ends(this);
        }
    }

    private boolean works(BooleanSupplier over, IntSupplier hands, int threads, Function<Runnable, Thread> crew) {
        List<List<double[]>> boxes = switches.stream().map(this::boxes).collect(Collectors.toList());
        int[] lasts = switches.stream().mapToInt(press -> press.stays() ? 0 : press.ticks).toArray();
        int[] delays = switches.stream().mapToInt(press -> press.delay).toArray();
        AtomicIntegerArray[] late = switches.stream().map(press -> from.late(press.button)).toArray(AtomicIntegerArray[]::new);
        boolean spent = false;
        while (!spent && !over.getAsBoolean()) {
            search = search != null ? search : new HopSearch(scenes, new HopTimes(boxes, lasts, delays, late, this::moved, this, only, held, bySince, from.vain).far(far), origin.copy(), goal(), (keys, yaws, way) ->
                    finishes(way, from, way.clicks(), 0, keys, yaws, System.nanoTime() + WAY_NANOS));
            search.counts(sight == null ? null : sight.tries);
            HopSearch now = search;
            now.shorterThan(most());
            spent = now.run(() -> shorter(now) || over.getAsBoolean() || found != null, hands, threads, crew);
            if (found == null) {
                return spent;
            }
            only = new ArrayList<Click>();
            for (Click click : found) {
                only.add(new Click(click.which, click.at - SOONER, click.at + 1, click.at));
            }
            found = null;
            search = null;
            spent = false;
        }
        return spent;
    }

    private int most() {
        return Math.max(1, Math.min(still, limit.getAsInt() - past));
    }

    private boolean shorter(HopSearch now) {
        int most = most();
        if (most < now.shorterThan()) {
            now.shorterThan(most);
        }
        return false;
    }

    private boolean finishes(HopSearch.Way way, PressWay at, List<Click> plan, int next, int[] keys, float[] yaws, long until) {
        int past = at.keys.length - this.past;
        if (next == plan.size()) {
            PressWay last = at.walk(keys, yaws);
            boolean lands = GoalReach.of(goal).reached(last.player) && this.lands.test(last);
            found = lands ? plan : found;
            return lands;
        }
        Click click = wider(at, plan, next, keys, yaws);
        int first = Math.max(1, click.first - past);
        PressedBlocks press = first >= at.worlds.length ? null : now(at.worlds[first - 1], switches.get(click.which));
        List<PressLook.Start> starts = press == null ? Collections.<PressLook.Start>emptyList() : PressLook.along(at.worlds, worlds(plan, past), press, at.player, keys, yaws, first, click.last - past);
        FastPlayer[] old = ModelReplay.states(worlds(plan, past), 0, at.player, keys, yaws);
        for (PressLook.Start start : starts.subList(0, Math.min(LOOKS, starts.size()))) {
            List<Click> fixed = new ArrayList<Click>(plan);
            fixed.set(next, new Click(click.which, click.first, click.last, past + start.click));
            List<List<Integer>> tried = Arrays.asList(way.plan(), ticks(fixed, next));
            if (failed.contains(tried)) {
                continue;
            }
            boolean[] done = {false};
            HopSearch.Keys goesOn = (k, y) -> {
                int[] allKeys = keys.clone();
                float[] allYaws = yaws.clone();
                System.arraycopy(k, 0, allKeys, 0, k.length);
                System.arraycopy(y, 0, allYaws, 0, k.length);
                int from = start.click + 1;
                PressWay then = !reached(worlds(fixed, past), at.player, allKeys, allYaws) ? null
                        : at.press(press, start.click, Arrays.copyOf(allKeys, from), Arrays.copyOf(allYaws, from));
                done[0] = then != null && then.isSeen() && finishes(way, then, fixed, next + 1, Arrays.copyOfRange(allKeys, from, keys.length), Arrays.copyOfRange(allYaws, from, keys.length), until);
                return done[0];
            };
            if (!goesOn.take(start.keys, start.yaws)) {
                way.joins(past, ModelReplay.states(worlds(fixed, past), 0, at.player, start.keys, start.yaws)[start.keys.length], old, start.keys, start.yaws, until, goesOn);
            }
            if (done[0]) {
                return true;
            }
            if (System.nanoTime() >= until) {
                break;
            }
            failed.add(tried);
        }
        way.stuck(plan.get(next).last);
        return false;
    }

    private static List<Integer> ticks(List<Click> plan, int last) {
        List<Integer> out = new ArrayList<Integer>();
        for (Click click : plan.subList(0, last + 1)) {
            out.add(click.which);
            out.add(click.at);
        }
        return out;
    }

    private Click wider(PressWay at, List<Click> plan, int next, int[] keys, float[] yaws) {
        int past = at.keys.length - this.past;
        Click click = plan.get(next);
        int[] ends = {click.first, click.last};
        for (int side = 0; side < 2; side++) {
            for (int i = 1; i <= WIDER; i++) {
                List<Click> other = new ArrayList<Click>(plan);
                other.set(next, new Click(click.which, 0, 0, ends[side] + 2 * side - 1));
                if (ends[side] + 2 * side - 1 <= past || !fits(other, next) || !reached(worlds(other, past), at.player, keys, yaws)) {
                    break;
                }
                ends[side] += 2 * side - 1;
            }
        }
        return new Click(click.which, ends[0], ends[1], click.at);
    }

    private boolean fits(List<Click> plan, int which) {
        Click click = plan.get(which);
        boolean out = which + 1 >= plan.size() || click.at < plan.get(which + 1).first - 1;
        List<Click> all = new ArrayList<Click>(held);
        all.addAll(plan);
        for (Click other : all) {
            out &= other == click || other.which != click.which || switches.get(click.which).stays() || Math.abs(other.at - click.at) >= switches.get(click.which).ticks;
        }
        return out;
    }

    private boolean reached(FastWorld[] worlds, FastPlayer from, int[] keys, float[] yaws) {
        return GoalReach.of(goal).reached(ModelReplay.states(worlds, 0, from, keys, yaws)[keys.length]);
    }

    private FastWorld[] worlds(List<Click> plan, int from) {
        List<Click> all = new ArrayList<Click>(held);
        all.addAll(plan);
        FastWorld[] out = new FastWorld[this.from.worlds.length - from];
        for (int t = 0; t < out.length; t++) {
            int mask = 0;
            for (Click click : all) {
                PressedBlocks press = switches.get(click.which);
                int since = t + from - click.at;
                mask ^= since >= press.delay && since < press.ticks ? 1 << click.which : 0;
            }
            out[t] = moved(mask);
        }
        return out;
    }

    private static PressedBlocks now(FastWorld world, PressedBlocks press) {
        int[] at = press.button;
        List<PressedBlocks> found = press.byHand() ? PressedBlocks.findByHand(world, at, at) : PressedBlocks.findSwitches(world, at, at);
        return found.isEmpty() ? null : found.get(0);
    }

    private FastWorld moved(int mask) {
        FastWorld out = plain;
        for (int i = 0; i < switches.size(); i++) {
            out = (mask & 1 << i) == 0 ? out : switches.get(i).opened(out);
        }
        return out;
    }

    private List<double[]> boxes(PressedBlocks press) {
        List<double[]> out = new ArrayList<double[]>();
        for (FastWorld world : new FastWorld[]{plain, press.opened(plain)}) {
            for (int[] at : press.hatches) {
                BlockKind k = world.at(at[0], at[1], at[2]);
                for (int i = 0; i < k.boxCount; i++) {
                    double[] box = Arrays.copyOfRange(k.boxes, 6 * i, 6 * i + 6);
                    Arrays.setAll(box, side -> box[side] + at[side % 3]);
                    out.add(box);
                }
            }
        }
        return out;
    }

    @Override
    public boolean at(int which, double[] box, double y, FastWorld world) {
        return spots.anyIn(world, switches.get(which).button, origin, box, y);
    }

    @Override
    public void turns(int which, FastWorld[] worlds, FastPlayer from, int[] keys, float[] yaws, int click, HopSearch.Keys goesOn) {
        PressedBlocks press = click < 1 ? null : now(worlds[click - 1], switches.get(which));
        List<PressLook.Start> starts = press == null ? Collections.<PressLook.Start>emptyList() : PressLook.along(worlds, worlds, press, from, keys, yaws, click, click);
        for (PressLook.Start start : starts.subList(0, Math.min(LOOKS, starts.size()))) {
            if (goesOn.take(start.keys, start.yaws)) {
                return;
            }
        }
    }

    private HopGoal goal() {
        AABB r = GoalArea.closed(goal.region(), origin);
        return HopGoal.stand(r.min.x, r.max.x, r.min.z, r.max.z, r.min.y);
    }
}
