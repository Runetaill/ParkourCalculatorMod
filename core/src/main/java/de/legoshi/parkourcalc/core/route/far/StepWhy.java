package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteTimes;
import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

final class StepWhy {

    private static final double FALSELY = 100.0;
    private static final long EVERY_NANOS = 5_000_000_000L;
    private static final long LONG_NANOS = 2_000_000_000L;
    private static final int TIMED = 6;
    private static final int NEXT = 4;
    private static final int ARRIVALS = 12;
    private static final int MOST_GAPS = 12;
    private static final int MOST_COSTS = 8;
    private static final double BOUNCED = 0.35;
    private static final int BRIDGED = 3;
    private static final double NEARER = 1.0;

    private static final class Tries {
        private int tries;
        private int lands;
        private double closest = Double.MAX_VALUE;
        private long nanos;
        private final Map<String, Integer> reasons = new LinkedHashMap<String, Integer>();
    }

    private static final class Known {
        private final StepLand.Node node;
        private final int row;

        private Known(StepLand.Node node, int row) {
            this.node = node;
            this.row = row;
        }
    }

    private final StepBoard board;
    private final Map<StepMap.Step, Tries> tries = new IdentityHashMap<StepMap.Step, Tries>();
    private final List<Known> known = new ArrayList<Known>();
    private double least = Double.MAX_VALUE;
    private long saidAt = System.nanoTime();
    private long gainedAt = System.nanoTime();
    private static int said;
    private int places;
    private int landed;

    private static final AtomicInteger SEARCHES = new AtomicInteger();
    private static final Map<String, double[]> ASKED = new ConcurrentHashMap<String, double[]>();

    private final Set<Integer> beyond = ConcurrentHashMap.newKeySet();

    private final int search = SEARCHES.incrementAndGet();

    private StepWhy(StepBoard board) {
        this.board = board;
    }

    private void says(String format, Object... args) {
        RouteWhy.says("%s in search %d", String.format(Locale.ROOT, format, args), search);
    }

    static StepWhy of(StepBoard board) {
        return RouteWhy.on() ? new StepWhy(board) : null;
    }

    void begins() {
        RouteWhy.reports(this::looks);
        StepLand map = board.map;
        long links = map.nodes.stream().mapToLong(node -> node.hops.size()).sum();
        says("MAP %s places %d links %d doors %d leads to the goal %b left %.0f look ahead %b", map.scope.tight() ? "tight" : "wide", map.nodes.size(), links, map.doors.all.size(), map.leads(), board.steps.left(map.start), board.scout != null);
        int byHand = 0;
        for (StepDoors.Door door : map.doors.all) {
            if (door.switches.stream().allMatch(press -> press.ticks >= PressedBlocks.FOREVER)) {
                byHand++;
                continue;
            }
            says("DOOR %d at %d %d %d opened from %s", door.id, door.at[0], door.at[1], door.at[2], door.switches.stream().map(press -> press.button[0] + " " + press.button[1] + " " + press.button[2] + " for " + press.ticks).collect(Collectors.joining(", ")));
        }
        says("DOORS opened by hand only %d", byHand);
        if (!map.leads()) {
            says("MAP ENDS at %s", map.aims.stream().limit(NEXT).map(this::name).collect(Collectors.joining(", ")));
        }
        compares();
    }

    private void compares() {
        List<FastPlayer> states = RouteWhy.known();
        if (states.isEmpty()) {
            return;
        }
        StepGround all = new StepGround(board.map, true);
        FastWorld world = board.map.doors.all.isEmpty() ? board.task.world : board.map.doors.moved;
        int unknown = 0;
        List<String> lost = new ArrayList<String>();
        StepLand.Node before = null;
        for (int row = 0; row < states.size(); row++) {
            FastPlayer p = states.get(row);
            if (!p.onGround && p.motionY > BOUNCED) {
                continue;
            }
            boolean contact = p.onGround || StepWorlds.climbs(p, world);
            StepLand.Node node = all.under(p, world);
            if (contact && node == null && row > 0) {
                FastPlayer landing = p.copy();
                landing.posX = states.get(row - 1).posX;
                landing.posZ = states.get(row - 1).posZ;
                node = all.under(landing, world);
            }
            if (contact && node == null) {
                boolean lands = row == 0 || !states.get(row - 1).onGround;
                unknown += lands ? 1 : 0;
                if (lands && lost.size() < MOST_GAPS) {
                    lost.add(String.format(Locale.ROOT, "row %d (%.2f %.2f %.2f) on %s", row, p.posX, p.posY, p.posZ, block(p.posX, p.posY, p.posZ)));
                }
            }
            if (node != null && node != before) {
                known.add(new Known(node, row));
                before = node;
            }
        }
        says("KNOWN WAY %d places on the map, %d landings not on it %s", known.size(), unknown, lost);
        links();
    }

    private void links() {
        int missing = 0;
        for (int i = 0; i + 1 < known.size(); i++) {
            Known from = known.get(i);
            Known to = known.get(i + 1);
            if (from.node.part == to.node.part) {
                continue;
            }
            Set<StepLand.Node> next = reached(from.node);
            boolean linked = false;
            for (int k = i + 1; k < known.size() && k <= i + BRIDGED && !linked; k++) {
                StepLand.Node there = known.get(k).node;
                linked = next.stream().anyMatch(node -> node == there || node.part == there.part || node.hops.keySet().stream().anyMatch(after -> after == there || after.part == there.part));
            }
            if (linked) {
                continue;
            }
            missing++;
            if (missing <= MOST_GAPS) {
                says("KNOWN WAY NOT ON THE MAP row %d %s to row %d %s, %d ticks, reached from the start %b", from.row, name(from.node), to.row, name(to.node), to.row - from.row, from.node.near);
            }
        }
        says("KNOWN WAY has %d jumps the map does not hold", missing);
    }

    private Set<StepLand.Node> reached(StepLand.Node from) {
        Set<StepLand.Node> out = new HashSet<StepLand.Node>();
        for (StepLand.Node node : board.map.nodes) {
            if (node == from || node.part == from.part || node.dip == from) {
                out.addAll(node.hops.keySet());
            }
        }
        return out;
    }

    static void asked(StepMap.Step step, boolean lands, long nanos) {
        if (RouteWhy.on()) {
            ASKED.merge(jump(step.from, step.to), new double[]{1.0, lands ? 1.0 : 0.0, nanos / 1.0e9}, (all, one) -> new double[]{all[0] + one[0], all[1] + one[1], all[2] + one[2]});
        }
    }

    private static String jump(StepLand.Node from, StepLand.Node to) {
        return StepRoad.at(from) + " > " + StepRoad.at(to);
    }

    void reaches(StepLand.Node node) {
        beyond.add(node.part);
    }

    private void neverReached() {
        boolean[] reached = new boolean[known.size()];
        for (int i = 0; i < reached.length; i++) {
            StepLand.Node node = known.get(i).node;
            reached[i] = node == board.map.start || beyond.contains(node.part) || !board.there(node).isEmpty();
        }
        List<int[]> gaps = gaps(reached);
        for (int[] gap : gaps.subList(0, Math.min(MOST_GAPS, gaps.size()))) {
            Known to = known.get(gap[0]);
            Known back = gap[1] < reached.length ? known.get(gap[1]) : null;
            Known from = gap[0] == 0 ? null : known.get(gap[0] - 1);
            double[] all = from == null ? new double[3] : ASKED.getOrDefault(jump(from.node, to.node), new double[3]);
            says("KNOWN PLACE NEVER REACHED row %d %s, jump from row %d %s, %.0f tries %.0f landed %.1f s, %s", to.row, name(to.node), from == null ? 0 : from.row, from == null ? "none" : name(from.node), all[0], all[1], all[2], back == null ? "nothing known reached after it" : "reached again at row " + back.row + " " + name(back.node));
        }
    }

    static List<int[]> gaps(boolean[] reached) {
        List<int[]> out = new ArrayList<int[]>();
        for (int i = 0; i < reached.length; i++) {
            int first = i;
            while (i < reached.length && !reached[i]) {
                i++;
            }
            if (i > first) {
                out.add(new int[]{first, i});
            }
        }
        return out;
    }

    synchronized void tried(StepMap.Step step, boolean lands, double closest, long nanos, String reason, String speeds) {
        asked(step, lands, nanos);
        Tries at = tries.computeIfAbsent(step, k -> new Tries());
        at.tries++;
        at.lands += lands ? 1 : 0;
        at.closest = Math.min(at.closest, closest);
        at.nanos += nanos;
        says("TRY %d %s to %s %d ticks doors %d swims %b gap %.2f up %.2f wide %.2f landed %b in %.3f s closest %s%s%s", at.tries, name(step.from), name(step.to), step.ticks, step.doors.size(), step.swims, HopRects.gap(step.from.rects, step.to.rects),
                step.to.height - step.from.height, wide(step.from.rects), lands, nanos / 1.0e9, closest == Double.MAX_VALUE ? "none" : String.format(Locale.ROOT, "%.3f", closest), speeds, reason == null || lands ? "" : ", " + reason);
        if (reason != null && !lands && !step.doors.isEmpty()) {
            at.reasons.merge(reason, 1, Integer::sum);
        }
    }

    synchronized void nears(StepMap.Step step, double closest) {
        Tries at = tries.computeIfAbsent(step, k -> new Tries());
        at.closest = Math.min(at.closest, closest);
    }

    void looks() {
        long now = System.nanoTime();
        if (now - saidAt >= EVERY_NANOS) {
            saidAt = now;
            says("NOW");
            RouteTimes.runs();
            if (++said % TIMED == 0) {
                RouteTimes.says("so far");
            }
        }
    }

    void ends() {
        RouteWhy.reports(null);
        says("END OF THIS MAP");
        neverReached();
        doubted();
        List<Map.Entry<StepMap.Step, Tries>> most;
        synchronized (this) {
            most = new ArrayList<Map.Entry<StepMap.Step, Tries>>(tries.entrySet());
        }
        most.removeIf(entry -> entry.getValue().lands > 0 || entry.getValue().tries == 0);
        most.sort(Comparator.comparingLong(entry -> -entry.getValue().nanos));
        for (Map.Entry<StepMap.Step, Tries> entry : most.subList(0, Math.min(MOST_COSTS, most.size()))) {
            says("NEVER LANDED %s", name(entry.getKey()));
        }
    }

    private void doubted() {
        for (int i = 0; i + 1 < known.size(); i++) {
            Known from = known.get(i);
            StepLand.Node to = known.get(i + 1).node;
            List<StepMap.Step> steps = board.steps.known(from.node).stream().filter(step -> step.to == to).collect(Collectors.toList());
            if (!steps.isEmpty() && steps.stream().allMatch(step -> step.cost() - step.ticks >= FALSELY)) {
                says("DOUBTED KNOWN JUMP row %d %s", from.row, steps.stream().map(this::name).collect(Collectors.joining(" | ")));
            }
        }
    }

    private void says(String when) {
        synchronized (board) {
            StepArrival front = front();
            double left = left(front);
            if (left < least - NEARER) {
                least = left;
                gainedAt = System.nanoTime();
            }
            int there = board.places();
            int landings = board.arrivals().size();
            says("%s front %s tick %d left %.0f, last gain %.1f s ago, landings %d (%+d) places %d (%+d) best %s", when, name(front.node), front.tick, left, (System.nanoTime() - gainedAt) / 1.0e9, landings, landings - landed, there, there - places, board.best() == Integer.MAX_VALUE ? "none" : "" + board.best());
            says("  THREADS %s", board.shares());
            places = there;
            landed = landings;
            furthest();
            List<StepMap.Step> plan = board.scout == null ? board.leading(front) : board.scout.plan();
            List<StepMap.Step> open = plan.stream().filter(step -> !step.landed()).limit(NEXT).collect(Collectors.toList());
            says("  PLAN %d steps, %d never landed", plan.size(), plan.stream().filter(step -> !step.landed()).count());
            for (StepMap.Step step : open) {
                says("  WAITS FOR step %d of the plan %s", plan.indexOf(step) + 1, name(step));
                List<StepArrival> arrived = board.there(step.from);
                says("  ARRIVALS %d there: %s", arrived.size(), arrived.stream().limit(ARRIVALS).map(StepWhy::name).collect(Collectors.joining(" | ")));
            }
        }
    }

    private void furthest() {
        for (int i = 0; board.scout != null && board.scout.leads() && i + 1 < known.size(); i++) {
            Known now = known.get(i);
            Known then = known.get(i + 1);
            StepMap.Step step = board.steps.known(now.node).stream().filter(one -> one.to == then.node).findFirst().orElse(null);
            says("  KNOWN LEFT row %d %s left %.0f, step %s", now.row, name(now.node), board.scout.left(now.node, now.node.bounce), step == null ? "none" : String.format(Locale.ROOT, "%d ticks costs %.0f risk %.0f bounce %.3f needs %.3f landed %s", step.ticks, step.cost(), board.scout.risk(step), step.bounce, step.weakest(), step.landed()));
        }
        for (int i = known.size() - 1; i >= 0; i--) {
            Known at = known.get(i);
            if (!board.there(at.node).isEmpty()) {
                Known next = i + 1 < known.size() ? known.get(i + 1) : null;
                List<Known> skipped = known.subList(0, i).stream().filter(place -> board.there(place.node).isEmpty()).collect(Collectors.toList());
                says("  KNOWN WAY %d places before that never reached%s", skipped.size(), skipped.isEmpty() ? "" : ", the last ones " + skipped.stream().skip(Math.max(0, skipped.size() - NEXT)).map(place -> "row " + place.row + " " + name(place.node)).collect(Collectors.joining(", ")));
                says("  KNOWN WAY followed to row %d %s, next there %s", at.row, name(at.node), next == null ? "the goal" : "row " + next.row + " " + name(next.node));
                if (next != null) {
                    List<StepMap.Step> steps = board.steps.known(at.node).stream().filter(step -> step.to == next.node).collect(Collectors.toList());
                    says("  KNOWN JUMP %s", steps.isEmpty() ? "is no step of the map" : steps.stream().map(this::name).collect(Collectors.joining(" | ")));
                    if (board.scout != null && board.scout.leads()) {
                        ways(at.node, steps);
                        StepLand.Node after = i + 2 < known.size() ? known.get(i + 2).node : null;
                        ways(next.node, board.steps.known(next.node).stream().filter(step -> step.to == after).collect(Collectors.toList()));
                    }
                }
                return;
            }
        }
    }

    private void ways(StepLand.Node node, List<StepMap.Step> wanted) {
        double vy = StepBounces.springs(node) ? board.there(node).stream().mapToDouble(at -> at.player.motionY).max().orElse(StepLand.JUMP) : StepLand.JUMP;
        List<StepMap.Step> all = new ArrayList<StepMap.Step>(board.steps.from(node));
        all.removeIf(step -> step.beside);
        all.sort(Comparator.comparingDouble(step -> board.scout.ends(step, vy)));
        Set<StepMap.Step> shown = new LinkedHashSet<StepMap.Step>(all.subList(0, Math.min(NEXT, all.size())));
        shown.addAll(wanted);
        says("  WAYS from %s with %.2f up: %s", name(node), vy, shown.stream().map(step -> String.format(Locale.ROOT, "%s%s %.0f to the goal, costs %.0f, after it %.0f", wanted.contains(step) ? "KNOWN " : "", name(step.to), board.scout.ends(step, vy), step.cost(), board.scout.nears(step))).collect(Collectors.joining(" | ")));
    }

    private StepArrival front() {
        return board.scout != null && board.scout.leads() ? board.front() : Collections.min(board.arrivals(), Comparator.comparingDouble(at -> board.steps.left(at.node)));
    }

    private double left(StepArrival at) {
        return board.scout != null && board.scout.leads() ? board.scout.left(at.node, at.player.motionY) : board.steps.left(at.node);
    }

    static String state(StepArrival at) {
        return String.format(Locale.ROOT, "%.2f up at %.3f %.3f %.3f moving %.3f %.3f", at.player.motionY, at.player.posX, at.player.posY, at.player.posZ, at.player.motionX, at.player.motionZ);
    }

    void worked(StepBoard.Job job, long nanos) {
        StepMap.Step step = job.ahead != null ? job.ahead.step : job.step;
        String at = step != null ? " " + name(step.from) + " to " + name(step.to) : job.from != null ? " " + name(job.from.node) : "";
        says("JOB %d ms (%d ms thread time) %s%s", nanos / 1000000L, (StepClock.nanos() - job.began) / 1000000L, job.name(), at);
        if (nanos > LONG_NANOS) {
            says("  PARTS of it%s", RouteTimes.parts());
        }
    }

    void weighed(StepMap.Step step, double speed, int lands, long nanos) {
        says("WEIGHED %s to %s with %.3f up lands %d in %d ms, needs %.3f", where(step.from), where(step.to), speed, lands, nanos / 1000000L, step.weakest());
    }

    void proved(StepMap.Step step, String answer, long nanos) {
        RouteWhy.says("PROOF %s to %s %s in %d ms", where(step.from), where(step.to), answer, nanos / 1000000L);
    }

    void helped(String tool, int level, StepMap.Step step, long nanos, int kept, boolean first) {
        says("HELP %s level %d %d ms %d kept%s %s", tool, level, nanos / 1000000L, kept, first ? " first" : "", step == null ? "" : where(step.from) + " to " + where(step.to));
    }

    static String where(StepLand.Node node) {
        return String.format(Locale.ROOT, "%s(%.1f %.2f %.1f)", node.aim ? "GOAL" : node.kind, node.x, node.height, node.z);
    }

    private static String name(StepArrival at) {
        return String.format(Locale.ROOT, "%.3f %.3f moving %.3f %.3f tick %d%s", at.player.posX, at.player.posZ, at.player.motionX, at.player.motionZ, at.tick, at.guessed ? " guessed" : "");
    }

    private String name(StepMap.Step step) {
        Tries at;
        Map<String, Integer> reasons;
        synchronized (this) {
            at = tries.getOrDefault(step, new Tries());
            reasons = new HashMap<String, Integer>(at.reasons);
        }
        String doors = step.doors.isEmpty() ? "" : " through doors " + step.doors.stream().map(door -> "" + door.id).collect(Collectors.joining(","));
        String speeds = !StepBounces.springs(step.from) ? "" : board.there(step.from).stream().map(landing -> String.format(Locale.ROOT, "%.2f up %.2f along", landing.player.motionY, Math.hypot(landing.player.motionX, landing.player.motionZ))).distinct().sorted(Comparator.reverseOrder()).limit(NEXT)
                .collect(Collectors.joining(", ", " bounces with ", ""));
        String closest = at.closest == Double.MAX_VALUE ? "" : String.format(Locale.ROOT, " closest %.3f b", at.closest);
        return String.format(Locale.ROOT, "%s to %s %d ticks%s%s costs %.0f: %d tries %d landed %.1f s%s%s%s", name(step.from), name(step.to), step.ticks, step.rushed ? " rushed" : "", step.legs.isEmpty() ? doors : doors + step.legs.stream().map(leg -> name(leg.to)).collect(Collectors.joining(", ", " over ", "")), step.cost(), at.tries, at.lands, at.nanos / 1.0e9, closest, speeds, reasons.isEmpty() ? "" : " " + reasons);
    }

    private String name(StepLand.Node node) {
        return String.format(Locale.ROOT, "%s(%.1f %.2f %.1f %s)", node.aim ? "GOAL" : node.kind, node.x, node.height, node.z, block(node.x, node.height, node.z));
    }

    private String block(double x, double y, double z) {
        FastWorld world = board.task.world;
        int at = (int) Math.floor(x);
        int height = (int) Math.floor(y + 1.0e-6);
        int beside = (int) Math.floor(z);
        String on = world.at(at, height, beside).id;
        String below = world.at(at, height - 1, beside).id;
        return (on.endsWith(":air") ? below : on).replace("minecraft:", "");
    }

    private static double wide(double[][] rects) {
        double[] out = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
        for (double[] rect : rects) {
            for (int i = 0; i < 4; i++) {
                out[i] = i % 2 == 0 ? Math.min(out[i], rect[i]) : Math.max(out[i], rect[i]);
            }
        }
        return Math.max(out[1] - out[0], out[3] - out[2]);
    }
}
