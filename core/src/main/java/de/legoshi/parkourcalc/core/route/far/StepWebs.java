package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class StepWebs {
    private static final int WIDTH = 50;
    private static final int MOST_WIDE = 5;
    private static final int HEADINGS = 16;
    private static final int LEANS = 4;
    private static final float LEAN = 10.0F;
    private static final double GOLDEN = 137.50776;
    private static final int LONGEST = 100;
    private static final int STUCK = 900;
    private static final int AIMED = 4;
    private static final int CAUGHT = 200;
    private static final double CREEPS = 0.25 * MovementRules.SPRINT_AIR_PUSH;
    private static final double SINKS = MovementRules.GRAVITY * MovementRules.FALL_DRAG * 0.05;
    private static final double THIN = 0.02;
    private static final int HOLDS = 3;
    private static final int RUNS = 12;
    private static final int HOPS = 24;
    private static final int LATER = 6;
    private static final double SIDE = 14.0;
    private static final double DEEPEST = 40.0;
    private static final double COARSE = 0.1;
    private static final double FINE = 0.005;
    private static final double AHEAD = 4.0;
    private static final double HOPE = 20.0;
    private static final double PATIENT_HOPE = 200.0;
    private static final double SPEED = 0.25;
    private static final double RISES = 0.12;
    private static final double FALLS = 0.6;
    private static final int WALK = StepRuns.RUN;
    private static final int LEAP = StepRuns.RUN | FastMovement.JUMP;
    private static final float ASIDE = 45.0F;
    private static final int NEAR = 8;
    private static final int BELOW = 6;
    private static final int ABOVE = 2;
    private static final long SEARCH_NANOS = 5_000_000_000L;
    private static final int LONGER = 2;
    private static final int TURNS = 4;
    private static final double SPOT = 0.05;
    private static final double LEVEL = 0.25;
    private static final double HIGHER = 0.01;
    private static final double EDGE = 0.6;
    private static final int TRACED = 60;
    private static final double LEAPS = 0.327;
    private static final double SHORT = 5.0;
    private static final int BENDS = 8;

    private static final class Drift {
        private final FastPlayer player;
        private final Drift before;
        private final int keys;
        private final float yaw;
        private final int tick;
        private final int stuck;
        private final boolean runs;
        private final boolean soaked;
        private final double misses;
        private final double reach;
        private final int turns;
        private int rank;

        private Drift(FastPlayer player, Drift before, int keys, float yaw, int tick, int stuck, boolean runs, boolean soaked, double misses, double reach) {
            this.player = player;
            this.before = before;
            this.keys = keys;
            this.yaw = yaw;
            this.tick = tick;
            this.stuck = stuck;
            this.runs = runs;
            this.soaked = soaked;
            this.misses = misses;
            this.reach = reach;
            this.turns = before == null ? 0 : before.turned(keys, yaw);
        }

        private int turned(int keys, float yaw) {
            return turns + (player.inWeb && (keys != this.keys || yaw != this.yaw) ? 1 : 0);
        }

        private boolean leaps(int keys, int at) {
            return runs && keys == LEAP && at == tick;
        }

        private int pressed(int keys, int at) {
            return leaps(keys, at) || keys == 0 ? keys : (runs && keys == LEAP ? WALK : keys) | FastMovement.A;
        }

        private float faces(int keys, float yaw, int at) {
            return leaps(keys, at) || keys == 0 ? yaw : yaw + ASIDE;
        }
    }

    private static final class End {
        private final Drift last;
        private final int keys;
        private final float yaw;
        private final int ticks;
        private final double speed;
        private final double total;

        private End(Drift last, int keys, float yaw, int ticks, double speed, double total) {
            this.last = last;
            this.keys = keys;
            this.yaw = yaw;
            this.ticks = ticks;
            this.speed = speed;
            this.total = total;
        }
    }

    private final StepBoard board;

    StepWebs(StepBoard board) {
        this.board = board;
    }

    static boolean near(StepArrival from, StepWorlds worlds) {
        return away(from, worlds) < Double.POSITIVE_INFINITY;
    }

    static double away(StepArrival from, StepWorlds worlds) {
        if (from.webs == null) {
            from.webs = away(from.player, worlds.at(from.tick));
        }
        return from.webs;
    }

    private static double away(FastPlayer p, FastWorld world) {
        int x = (int) Math.floor(p.posX);
        int y = (int) Math.floor(p.posY);
        int z = (int) Math.floor(p.posZ);
        double out = Double.POSITIVE_INFINITY;
        for (int i = x - NEAR; i <= x + NEAR; i++) {
            for (int k = z - NEAR; k <= z + NEAR; k++) {
                for (int j = y - BELOW; j <= y + ABOVE; j++) {
                    if (world.at(i, j, k).has(BlockKind.WEB)) {
                        out = Math.min(out, Math.abs(j - y) + Math.hypot(i + 0.5 - p.posX, k + 0.5 - p.posZ));
                    }
                }
            }
        }
        return out;
    }

    static int leaves(StepArrival from, StepLand.Node to, StepWorlds worlds) {
        FastPlayer p = from.player.copy();
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        float yaw = (float) Math.toDegrees(Math.atan2(p.posX - to.x, to.z - p.posZ));
        int ticks = 0;
        while (p.inWeb && ticks < CAUGHT) {
            worlds.tick(movement, p, from.tick + ticks++, WALK, yaw);
        }
        return ticks;
    }

    void search(StepArrival from) {
        search(from, SEARCH_NANOS << Math.min(LONGER, from.drifts), false);
    }

    void search(StepArrival from, long nanos, boolean patient) {
        Search known = board.halfway(from);
        Search search = known == null ? new Search(from, WIDTH << Math.min(MOST_WIDE, 2 * from.drifts), patient) : known;
        if (!search.runs(nanos)) {
            board.halfway(search);
        }
    }

    final class Search {
        final StepArrival from;
        private final int width;
        private final boolean patient;
        private final int ways;
        private final double spot;
        private final List<double[]> marks = new ArrayList<double[]>();
        private final List<double[]> entries = new ArrayList<double[]>();
        private final Map<Long, double[]> nearest = new HashMap<Long, double[]>();
        private final Map<Long, double[][]> aims = new HashMap<Long, double[][]>();
        private final List<Map<Long, Drift>> layers = new ArrayList<Map<Long, Drift>>();
        private final Map<Long, Double> highest = new HashMap<Long, Double>();
        private final Set<Long> flown = new HashSet<Long>();
        private final Map<StepLand.Node, End[]> ends = new HashMap<StepLand.Node, End[]>();
        private final Movement189 movement;
        private final FastPlayer p;
        private final StepLand.Node aim;
        private final Set<End> played = new HashSet<End>();
        private int tick;
        private int turns;
        private int aimed = Integer.MAX_VALUE;
        private double floor;

        private Search(StepArrival from, int width, boolean patient) {
            this.from = from;
            this.width = width;
            this.patient = patient;
            this.ways = from.drifts > 0 ? HEADINGS : HEADINGS / 2;
            this.spot = from.drifts > 0 ? SPOT : 2.0 * SPOT;
            this.movement = Movement189.on(board.worlds(from).at(from.tick));
            this.p = from.player.copy();
            synchronized (board) {
                this.aim = board.map.nodes.stream().filter(node -> node.aim).findFirst().orElse(null);
            }
        }

        private boolean runs(long nanos) {
            StepClock clock = StepClock.after(nanos);
            if (turns++ == 0) {
                starts();
            }
            for (; more() && !clock.over(); tick++) {
                grows();
            }
            for (End[] some : ends.values()) {
                Arrays.stream(some).filter(played::add).forEach(this::plays);
            }
            return !more() || turns >= TURNS;
        }

        private boolean more() {
            return tick < LONGEST + STUCK && from.tick + tick < Math.min(aimed, board.best()) && !board.task.over();
        }

        private void starts() {
            mark();
            enters();
            floor = marks.stream().mapToDouble(mark -> mark[1]).min().orElse(from.player.posY - DEEPEST) - 1.0;
            for (int tick = 0; tick <= LONGEST + STUCK; tick++) {
                layers.add(new HashMap<Long, Drift>());
            }
            layers.get(0).put(0L, new Drift(from.player.copy(), null, 0, 0.0F, 0, 0, from.player.onGround, false, 0.0, 0.0));
        }

        private void grows() {
            float turn = (float) (tick * GOLDEN % (360.0 / HEADINGS));
            Map<Boolean, List<Drift>> layer = layers.set(tick, null).values().stream().collect(Collectors.partitioningBy(drift -> drift.player.inWeb));
            Set<Drift> free = new LinkedHashSet<Drift>(best(layer.get(false)));
            free.addAll(reaching(layer.get(false)));
            for (Drift drift : free) {
                if (flown.add(flight(drift.player))) {
                    grows(drift, turn);
                }
            }
            layer.get(true).sort(Comparator.comparingDouble((Drift drift) -> -drift.player.posY).thenComparingInt(drift -> drift.turns));
            for (Drift drift : layer.get(true)) {
                if (higher(drift.player)) {
                    highest.put(spot(drift.player), drift.player.posY);
                    sinks(drift, turn);
                }
            }
        }

        private void mark() {
            Set<Long> cells = new HashSet<Long>();
            synchronized (board) {
                for (StepLand.Node node : board.map.nodes) {
                    if (board.steps.left(node) < StepMap.NEVER && Math.hypot(node.x - p.posX, node.z - p.posZ) < SIDE
                            && cells.add(StepGround.cell((int) Math.floor(node.x), (int) Math.floor(node.height), (int) Math.floor(node.z)))) {
                        marks.add(new double[]{node.x, node.height, node.z, board.steps.left(node), node.region[0], node.region[1], node.region[2], node.region[3]});
                    }
                }
            }
        }

        private void enters() {
            FastWorld world = board.worlds(from).at(from.tick);
            int side = (int) SIDE;
            int x0 = (int) Math.floor(p.posX);
            int y0 = (int) Math.floor(p.posY);
            int z0 = (int) Math.floor(p.posZ);
            for (int x = x0 - side; x <= x0 + side; x++) {
                for (int z = z0 - side; z <= z0 + side; z++) {
                    for (int y = y0 - side; y <= y0 + ABOVE; y++) {
                        if (!world.at(x, y, z).has(BlockKind.WEB)) {
                            continue;
                        }
                        int low = y;
                        while (world.at(x, low - 1, z).has(BlockKind.WEB)) {
                            low--;
                        }
                        for (int i = 0; i < 9; i++) {
                            double sx = x + 0.5 + (i % 3 - 1) * EDGE;
                            double sz = z + 0.5 + (i / 3 - 1) * EDGE;
                            double needs = (y + EDGE - low + StepBlocks.TALL) / SINKS;
                            boolean leads = false;
                            for (double[] mark : marks) {
                                double creeps = Math.hypot(Math.max(0.0, Math.max(mark[4] - sx, sx - mark[5])), Math.max(0.0, Math.max(mark[6] - sz, sz - mark[7]))) / (2.0 * CREEPS);
                                if (mark[1] <= low + 1 && creeps < needs) {
                                    leads = true;
                                    needs = creeps;
                                }
                            }
                            if (leads) {
                                entries.add(new double[]{sx, low - StepBlocks.TALL + needs * SINKS, sz});
                            }
                        }
                    }
                }
            }
            entries.sort(Comparator.comparingDouble(entry -> -entry[1]));
        }

        private double reaches(boolean runs) {
            double out = Double.NEGATIVE_INFINITY;
            double y = p.posY;
            double up = runs ? MovementRules.JUMP_SPEED : p.motionY;
            double carried = 0.0;
            double pushed = 0.0;
            double kept = 1.0;
            double push = 0.0;
            int ticks = 0;
            for (double[] entry : entries) {
                for (; ticks < TRACED && y + up >= entry[1]; ticks++) {
                    push += runs && ticks == 0 ? 0.0 : MovementRules.SPRINT_AIR_PUSH;
                    y += up;
                    carried += kept;
                    pushed += push;
                    up = (up - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
                    kept *= MovementRules.AIR_DRAG;
                    push *= MovementRules.AIR_DRAG;
                }
                if (y < entry[1]) {
                    continue;
                }
                double dx = entry[0] - p.posX;
                double dz = entry[2] - p.posZ;
                double way = Math.sqrt(dx * dx + dz * dz);
                double speed = (way == 0.0 ? 0.0 : (p.motionX * dx + p.motionZ * dz) / way) + (runs ? LEAPS : 0.0);
                out = Math.max(out, speed * carried + pushed - way);
            }
            return out;
        }

        private List<Drift> reaching(Collection<Drift> layer) {
            List<Drift> all = new ArrayList<Drift>();
            for (boolean runs : new boolean[]{true, false}) {
                List<Drift> some = layer.stream().filter(drift -> drift.runs == runs && drift.reach >= (runs ? -SHORT : 0.0))
                        .sorted(Comparator.comparingDouble(drift -> -drift.reach)).collect(Collectors.toList());
                crowds(some);
                some.sort(Comparator.comparingInt(drift -> drift.rank));
                all.addAll(some.size() > width ? some.subList(0, width) : some);
            }
            return all;
        }

        private void crowds(List<Drift> all) {
            Map<Long, Integer> crowds = new HashMap<Long, Integer>();
            for (Drift drift : all) {
                drift.rank = crowds.merge(half(drift.player) * 2L + (drift.player.inWater ? 1L : 0L), 1, Integer::sum);
            }
        }

        private List<Drift> best(Collection<Drift> layer) {
            List<Drift> all = new ArrayList<Drift>(layer);
            all.sort((a, b) -> Double.compare(a.misses, b.misses));
            crowds(all);
            double least = all.isEmpty() ? 0.0 : all.get(0).misses;
            all.removeIf(drift -> drift.misses >= least + (patient ? PATIENT_HOPE : HOPE));
            all.sort((a, b) -> a.rank != b.rank ? Integer.compare(a.rank, b.rank) : Double.compare(a.misses, b.misses));
            return all.size() > width ? all.subList(0, width) : all;
        }

        private long flight(FastPlayer player) {
            return key(player.posX / SPOT, player.posY / SPOT, player.posZ / SPOT, player.motionX / SPOT, player.motionZ / SPOT, player.motionY / COARSE, player.onGround ? 1.0 : 0.0);
        }

        private long spot(FastPlayer player) {
            return key(player.posX / spot, player.posY / LEVEL, player.posZ / spot, player.onGround ? 1.0 : 0.0);
        }

        private long key(double... parts) {
            long key = 17L;
            for (double part : parts) {
                key = key * 1000003L + (long) Math.floor(part);
            }
            return key;
        }

        private boolean higher(FastPlayer player) {
            return player.posY > highest.getOrDefault(spot(player), Double.NEGATIVE_INFINITY) + HIGHER;
        }

        private void grows(Drift drift, float turn) {
            boolean jumps = drift.runs || in(drift.player, drift.tick);
            float along = (float) Math.toDegrees(Math.atan2(-drift.player.motionX, drift.player.motionZ));
            for (int keys : jumps ? new int[]{WALK, LEAP} : new int[]{WALK}) {
                for (int i = 0; i < HEADINGS; i++) {
                    drifts(drift, keys, turn + i * 360.0F / HEADINGS - 180.0F);
                }
                for (int i = 0; i < LEANS; i++) {
                    drifts(drift, keys, i == LEANS - 1 ? drift.yaw : along + (i - 1) * LEAN);
                }
            }
        }

        private void sinks(Drift drift, float turn) {
            sinks(drift, 0, drift.yaw);
            if (drift.keys != 0) {
                sinks(drift, drift.keys, drift.yaw);
            }
            for (int i = 0; i < ways; i++) {
                sinks(drift, WALK, turn + i * 360.0F / ways - 180.0F);
            }
            FastPlayer at = drift.player;
            for (double[] mark : aims.computeIfAbsent(half(at), k -> aims(at))) {
                double x = Math.max(mark[4] + THIN, Math.min(mark[5] - THIN, at.posX)) - at.posX;
                double z = Math.max(mark[6] + THIN, Math.min(mark[7] - THIN, at.posZ)) - at.posZ;
                if (x != 0.0 || z != 0.0) {
                    sinks(drift, WALK, (float) Math.toDegrees(Math.atan2(-x, z)));
                }
            }
        }

        private void sinks(Drift drift, int keys, float yaw) {
            p.copyFrom(drift.player);
            boolean hit = p.collidedHorizontally;
            long part = spot(p);
            for (int tick = drift.tick; tick - drift.tick + drift.stuck < STUCK && from.tick + tick < board.best(); ) {
                board.worlds(from).tick(movement, p, from.tick + tick, drift.pressed(keys, tick), drift.faces(keys, yaw, tick));
                tick++;
                ends(drift, keys, yaw, tick);
                if (!p.inWeb || spot(p) != part || p.collidedHorizontally && !hit) {
                    keeps(drift, keys, yaw, tick, tick - drift.tick, p.onGround, true);
                    return;
                }
                if (p.collidedHorizontally || keys == 0 && p.onGround) {
                    return;
                }
                hit = p.collidedHorizontally;
            }
        }

        private boolean in(FastPlayer player, int tick) {
            return player.inWater || player.inWeb || StepWorlds.climbs(player, board.worlds(from).at(from.tick + tick));
        }

        private void drifts(Drift drift, int keys, float yaw) {
            boolean was = in(drift.player, drift.tick);
            boolean runs = drift.runs;
            boolean soaked = drift.soaked;
            p.copyFrom(drift.player);
            for (int tick = drift.tick; tick - drift.stuck < LONGEST; ) {
                board.worlds(from).tick(movement, p, from.tick + tick, drift.pressed(keys, tick), drift.faces(keys, yaw, tick));
                boolean now = in(p, tick);
                tick++;
                soaked |= now;
                if (soaked) {
                    ends(drift, keys, yaw, tick);
                }
                if (p.onGround && (runs || patient && tick < RUNS)) {
                    if (tick < RUNS || soaked) {
                        keeps(drift, keys, yaw, tick, 0, true, soaked);
                    }
                    return;
                }
                runs = false;
                if (p.onGround && tick < HOPS) {
                    keeps(drift, keys, yaw, tick, 0, true, soaked);
                }
                if (p.onGround || p.posY < floor) {
                    return;
                }
                if (now != was || tick - drift.tick == HOLDS) {
                    keeps(drift, keys, yaw, tick, 0, false, soaked);
                    if (now) {
                        return;
                    }
                    was = false;
                }
            }
        }

        private void ends(Drift drift, int keys, float yaw, int ticks) {
            boolean there = aim != null && StepWorlds.on(p, board.task.goal);
            StepLand.Node node = there ? aim : board.ground.under(p, board.worlds(from).at(from.tick + ticks - 1));
            boolean own = !p.onGround && !from.player.onGround && (int) Math.floor(p.posX) == (int) Math.floor(from.player.posX)
                    && (int) Math.floor(p.posZ) == (int) Math.floor(from.player.posZ);
            if (node == null || own) {
                return;
            }
            aimed = node.aim ? Math.min(aimed, from.tick + ticks) : aimed;
            double left = p.inWeb || marks.isEmpty() ? StepMap.NEVER : misses(p, nearest.computeIfAbsent(half(p), k -> nearest()));
            End end = new End(drift, keys, yaw, ticks, Math.hypot(p.motionX, p.motionZ), ticks + left);
            End[] some = ends.computeIfAbsent(node, k -> new End[]{end, end, end});
            if (ticks < some[0].ticks || ticks == some[0].ticks && end.speed > some[0].speed) {
                some[0] = end;
            }
            if (end.speed > some[1].speed && ticks <= some[0].ticks + LATER) {
                some[1] = end;
            }
            if (end.total < some[2].total) {
                some[2] = end;
            }
        }

        private void keeps(Drift drift, int keys, float yaw, int tick, int stuck, boolean runs, boolean soaked) {
            if (p.inWeb && !higher(p)) {
                return;
            }
            double grain = p.inWeb ? FINE : COARSE;
            long key = 17L;
            for (long part : new long[]{(long) Math.floor(p.posX / grain), (long) Math.floor(p.posY / 0.2), (long) Math.floor(p.posZ / grain), Math.round(p.motionX / 0.05),
                    Math.round(p.motionZ / 0.05), Math.round(p.motionY / 0.1), (p.inWater ? 1 : 0) + (runs ? 2 : 0)}) {
                key = key * 1000003L + part;
            }
            Drift known = layers.get(tick).get(key);
            if (known != null && known.turns <= drift.turned(keys, yaw) || marks.isEmpty()) {
                return;
            }
            double reach = p.inWeb ? 0.0 : reaches(runs);
            if (!soaked && reach < -SHORT) {
                return;
            }
            double[] mark = nearest.computeIfAbsent(half(p), k -> nearest());
            layers.get(tick).put(key, new Drift(p.copy(), drift, keys, yaw, tick, drift.stuck + stuck, runs, soaked, misses(p, mark), reach));
        }

        private double[] nearest() {
            double[] out = marks.get(0);
            for (double[] mark : marks) {
                out = misses(p, mark) < misses(p, out) ? mark : out;
            }
            return out;
        }

        private double[][] aims(FastPlayer at) {
            return marks.stream().sorted(Comparator.comparingDouble(mark -> misses(at, mark))).limit(AIMED).toArray(double[][]::new);
        }

        private double misses(FastPlayer p, double[] mark) {
            double x = mark[0] - p.posX - AHEAD * p.motionX;
            double z = mark[2] - p.posZ - AHEAD * p.motionZ;
            double up = mark[1] - p.posY;
            return mark[3] + Math.sqrt(x * x + z * z) / SPEED + (up > 0.0 ? up / RISES : -up / FALLS);
        }

        private long half(FastPlayer player) {
            return StepGround.cell((int) Math.floor(player.posX * 2.0), (int) Math.floor(player.posY * 2.0), (int) Math.floor(player.posZ * 2.0));
        }

        private void plays(End end) {
            int[] keys = new int[end.ticks];
            float[] yaws = new float[end.ticks];
            fill(keys, yaws, end.last, end.ticks, end.keys, end.yaw);
            for (Drift drift = end.last; drift.before != null; drift = drift.before) {
                fill(keys, yaws, drift.before, drift.tick, drift.keys, drift.yaw);
            }
            holds(keys, yaws);
            board.plays(from, keys, yaws);
        }

        private void holds(int[] keys, float[] yaws) {
            boolean[] stuck = new boolean[keys.length];
            StepLand.Node there = lands(keys, yaws, stuck);
            for (int tick = 1; tick < keys.length; tick++) {
                if (!stuck[tick] || same(keys, yaws, tick)) {
                    continue;
                }
                int until = tick + 1;
                while (until < keys.length && same(keys, yaws, until)) {
                    until++;
                }
                int leaves = tick + 1;
                while (leaves < until && stuck[leaves]) {
                    leaves++;
                }
                int since = tick - 1;
                while (since > 0 && same(keys, yaws, since)) {
                    since--;
                }
                int enters = tick;
                while (enters > since && stuck[enters - 1]) {
                    enters--;
                }
                if (holds(keys, yaws, stuck, there, tick, leaves, tick - 1) || holds(keys, yaws, stuck, there, tick, until, tick - 1)
                        || holds(keys, yaws, stuck, there, enters, tick, tick) || holds(keys, yaws, stuck, there, since, tick, tick)) {
                    tick = 0;
                }
            }
            for (int since = 0; since < keys.length; since++) {
                int until = since;
                while (until < keys.length && stuck[until]) {
                    until++;
                }
                if (until > since + 2) {
                    bends(keys, yaws, stuck, there, since, until);
                }
                since = until;
            }
            float[] steady = steady(yaws);
            if (lands(keys, steady, stuck) == there) {
                System.arraycopy(steady, 0, yaws, 0, yaws.length);
            }
        }

        private float[] steady(float[] yaws) {
            float[] out = yaws.clone();
            for (int tick = 0; tick < yaws.length; tick++) {
                boolean stays = tick > 0 && yaws[tick] == yaws[tick - 1];
                out[tick] = stays ? out[tick - 1] : FacingTurn.played(tick == 0 ? from.player.yaw : out[tick - 1], new float[]{yaws[tick]})[0];
            }
            return out;
        }

        private boolean bends(int[] keys, float[] yaws, boolean[] stuck, StepLand.Node there, int since, int until) {
            double x = 0.0;
            double z = 0.0;
            int walks = 0;
            for (int tick = since; tick < until; tick++) {
                if (keys[tick] != 0 && walks != 0 && keys[tick] != walks) {
                    return false;
                }
                walks = keys[tick] == 0 ? walks : keys[tick];
                x -= keys[tick] == 0 ? 0.0 : Math.sin(Math.toRadians(yaws[tick]));
                z += keys[tick] == 0 ? 0.0 : Math.cos(Math.toRadians(yaws[tick]));
            }
            double way = Math.hypot(x, z);
            double along = Math.toDegrees(Math.atan2(-x, z));
            int all = until - since;
            for (int part = 1; part < BENDS; part++) {
                int first = Math.max(1, all * part / BENDS);
                int second = all - first;
                if (walks == 0 || way < THIN || way < Math.abs(first - second)) {
                    continue;
                }
                double before = Math.toDegrees(Math.acos(Math.min(1.0, (way * way + first * first - second * second) / (2.0 * way * first))));
                double after = Math.toDegrees(Math.acos(Math.min(1.0, (way * way + second * second - first * first) / (2.0 * way * second))));
                for (int side = -1; side <= 1; side += 2) {
                    int[] held = keys.clone();
                    float[] straight = yaws.clone();
                    Arrays.fill(held, since, until, walks);
                    Arrays.fill(straight, since, since + first, (float) (along + side * before));
                    Arrays.fill(straight, since + first, until, (float) (along - side * after));
                    if (calms(keys, yaws, stuck, there, held, straight)) {
                        return true;
                    }
                }
            }
            return false;
        }

        private boolean holds(int[] keys, float[] yaws, boolean[] stuck, StepLand.Node there, int since, int until, int like) {
            int[] held = keys.clone();
            float[] straight = yaws.clone();
            Arrays.fill(held, since, until, keys[like]);
            Arrays.fill(straight, since, until, yaws[like]);
            return calms(keys, yaws, stuck, there, held, straight);
        }

        private boolean calms(int[] keys, float[] yaws, boolean[] stuck, StepLand.Node there, int[] held, float[] straight) {
            boolean[] inside = new boolean[keys.length];
            if (lands(held, straight, inside) != there || turns(held, straight, inside) >= turns(keys, yaws, stuck)) {
                return false;
            }
            System.arraycopy(held, 0, keys, 0, keys.length);
            System.arraycopy(straight, 0, yaws, 0, yaws.length);
            System.arraycopy(inside, 0, stuck, 0, stuck.length);
            return true;
        }

        private StepLand.Node lands(int[] keys, float[] yaws, boolean[] stuck) {
            p.copyFrom(from.player);
            for (int tick = 0; tick < keys.length; tick++) {
                stuck[tick] = p.inWeb;
                board.worlds(from).tick(movement, p, from.tick + tick, keys[tick], yaws[tick]);
            }
            return board.ground.under(p, board.worlds(from).at(from.tick + keys.length - 1));
        }

        private int turns(int[] keys, float[] yaws, boolean[] stuck) {
            return (int) IntStream.range(1, keys.length).filter(tick -> stuck[tick] && !same(keys, yaws, tick)).count();
        }

        private boolean same(int[] keys, float[] yaws, int tick) {
            return keys[tick] == keys[tick - 1] && yaws[tick] == yaws[tick - 1];
        }

        private void fill(int[] keys, float[] yaws, Drift since, int until, int pressed, float yaw) {
            for (int tick = since.tick; tick < until; tick++) {
                keys[tick] = since.pressed(pressed, tick);
                yaws[tick] = since.faces(pressed, yaw, tick);
            }
        }
    }
}
