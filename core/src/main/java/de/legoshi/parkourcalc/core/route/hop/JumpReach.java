package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;
import java.util.function.BooleanSupplier;
import java.util.TreeSet;

public final class JumpReach {

    public static final int NEVER = Integer.MAX_VALUE;

    private static final double WIDE = MovementRules.HALF_WIDTH;
    private static final double TALL = MovementRules.HEIGHT;
    private static final double TINY = 1.0e-6;
    private static final double SLACK = 1.0e-7;
    private static final double TABLE = 1.0002;
    private static final double AIR = MovementRules.AIR_DRAG;
    private static final double EASY = 0.6F * MovementRules.AIR_DRAG;
    private static final int LONGEST = 60;
    private static final int TALLEST = 3;
    private static final double BOUNCES = 0.02;
    private static final double NEAR = 3.0;
    private static final double[] AIRBORNE = {MovementRules.SPRINT_AIR_PUSH * TABLE, AIR, MovementRules.SPRINT_AIR_PUSH * TABLE};
    private static final double UNDER = 0.2;
    private static final double STRIDE = 0.6;
    private static final double FALLS = 4.0;
    private static final double SINKS = 0.15;
    private static final double SINK_STEPS = 0.125;
    private static final double LEAVES = 1.5;
    private static final double OUT_OF_WEB = 0.3;
    private static final double EDGE = 5.0e-5;
    private static final double FAR = 6.0;
    private static final double STANDS = 1.0e-7;
    private static final double CLING = MovementRules.LADDER_SPEED + 1.0e-6;
    private static final double[] CLINGS = {CLING * Math.sqrt(2.0), CLING, CLING, CLING, CLING};
    private static final double CLIMB = (MovementRules.LADDER_CLIMB - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
    private static final double[] RUNGS = {0.0, 0.25, 0.5, 0.75, 1.0};
    private static final int PACES = 5;
    private static final double LADDER_DROP = 0.2;
    private static final double SWIMS = 1.5;
    private static final double SOAKED = 1.4;
    private static final double WET = 0.6;
    private static final double DIPPED = MovementRules.HALF_WIDTH - 0.0008;

    public static final class Place {
        public final double[][] rects;
        public final double height;
        final boolean hangs;
        final double weakest;
        final double strongest;
        final boolean climbs;

        public Place(double[][] rects, double height, boolean hangs) {
            this(rects, height, hangs, 0.0, 0.0, false);
        }

        private boolean exact;
        private double tall = 1.0;

        private Place(double[][] rects, double height, boolean hangs, double weakest, double strongest, boolean climbs) {
            this.climbs = climbs;
            this.rects = rects;
            this.height = height;
            this.hangs = hangs;
            this.weakest = weakest;
            this.strongest = strongest;
        }

        static Place arrival(double x, double height, double z, double up) {
            Place out = new Place(new double[][]{{x, x, z, z}}, height, false, up - TINY, up + TINY, false);
            out.exact = true;
            return out;
        }

        public static Place slime(double[][] rects, double height, double weakest, double strongest) {
            return new Place(rects, height, false, weakest, strongest, false);
        }

        public static Place ladder(int x, int y, int z) {
            return new Place(new double[][]{{x, x + 1.0, z, z + 1.0}}, y, false, 0.0, 0.0, true);
        }

        static Place water(double[][] cells, double low, double high) {
            double[][] rects = Arrays.stream(cells).map(cell -> grown(cell, DIPPED)).toArray(double[][]::new);
            Place out = new Place(rects, low - SOAKED, true);
            out.tall = high - low + SOAKED + WET;
            return out;
        }

        private double top() {
            return climbs ? height + 1.0 : height;
        }
    }

    private static final class Block {
        final double[] rect;
        final double low;
        final double high;
        final boolean cell;
        final boolean loose;
        boolean climbs;

        Block(double[] rect, double low, double high, boolean cell, boolean loose) {
            this.loose = loose;
            this.rect = rect;
            this.low = low;
            this.high = high;
            this.cell = cell;
        }
    }

    static final class Track {
        double[] y;
        double[] top;
        double up;
        double[] push;
        double[] drag;
        int ticks;
        double end;
        double[][][] under;
        double[][] starts;
        String how;
        int takes;
        boolean steps;
        boolean clips;
        long climbs;
        boolean refuted;

        boolean covers(Track plain) {
            return ticks == plain.ticks && !plain.steps && climbs == plain.climbs && starts == plain.starts && Arrays.equals(y, plain.y) && Arrays.equals(top, plain.top)
                    && Arrays.equals(push, plain.push) && Arrays.equals(drag, plain.drag) && Arrays.deepEquals(under, plain.under);
        }

        boolean steps(int k) {
            return steps && k == ticks - 1 || (climbs >> k & 1L) != 0L;
        }
    }

    private static final int LOOKS = 4;
    private long climbing;
    private Map<Double, double[][]> edges;
    private final FastWorld[] worlds;
    private final FastWorld world;
    private final Place from;
    private final Place to;
    private final double cut;
    private final double ground;
    private final double jump;
    private final double carry;
    private final double[] sides;
    private final double midX;
    private final double midZ;
    private final double[][] starts;
    private final double[][] ends;
    private final Map<Integer, List<Block>> layers = new HashMap<Integer, List<Block>>();
    private final TreeMap<Double, double[][]> lowEnds = new TreeMap<Double, double[][]>();
    private double[][] lowStarts;
    private double[][] begins;
    private double lowest;
    private double known;
    private final List<Block> slow = new ArrayList<Block>();
    private final Map<Object, Boolean> sunk = new HashMap<Object, Boolean>();
    private ReachWebs webs;
    private double[] region;
    private final TreeMap<Double, double[]> roofs = new TreeMap<Double, double[]>();
    private final List<Track> tracks = new ArrayList<Track>();
    private final int most;
    private double now;

    public int nodes;
    public int asked;
    public String told = "";
    public boolean gave;
    public boolean stuck;
    public boolean cropped;
    private boolean wet;
    private BooleanSupplier over = () -> false;

    public JumpReach(ReachPace pace, Place from, Place to, double carry, int most) {
        this(pace, from, to, from.climbs ? CLINGS : carry > 0.0 ? new double[]{carry, carry, carry, carry, carry} : pace.motion(from.rects, from.height), most);
    }

    JumpReach(ReachPace pace, Place from, Place to, double[] sides, int most) {
        this.worlds = pace.worlds;
        this.world = worlds[0];
        this.from = from;
        this.to = to;
        this.most = most;
        this.cut = world.rules().speedCut;
        this.ground = pace.ground;
        this.jump = pace.jump;
        this.sides = sides;
        this.carry = sides[0];
        double[] hull = HopRects.hull(from.rects);
        midX = (hull[0] + hull[1]) / 2.0;
        midZ = (hull[2] + hull[3]) / 2.0;
        starts = moved(from.rects);
        ends = moved(to.rects);
    }

    private double[][] moved(double[][] rects) {
        double[][] out = new double[rects.length][];
        for (int i = 0; i < out.length; i++) {
            double[] r = rects[i];
            out[i] = new double[]{r[0] - midX - SLACK, r[1] - midX + SLACK, r[2] - midZ - SLACK, r[3] - midZ + SLACK};
        }
        return out;
    }

    static JumpReach arrival(ReachPace pace, double[] at, double[] motion, Place to, int most) {
        double[] sides = {Math.hypot(motion[0], motion[2]) + SLACK, 0.0, 0.0, 0.0, 0.0};
        for (int o = 0; o < 2; o++) {
            double m = motion[2 * o];
            boolean cuts = Math.abs(m) < pace.worlds[0].rules().speedCut;
            sides[1 + 2 * o] = (cuts ? Math.max(0.0, m) : m) + SLACK;
            sides[2 + 2 * o] = (cuts ? Math.max(0.0, -m) : -m) + SLACK;
        }
        return new JumpReach(pace, Place.arrival(at[0], at[1], at[2], motion[1]), to, sides, most);
    }

    JumpReach until(BooleanSupplier over) {
        this.over = over;
        return this;
    }

    public int soonest() {
        if (from.exact) {
            return arrives();
        }
        if (from.climbs && besideFloor()) {
            return 1;
        }
        List<double[]> grounds = grounds();
        List<Track> all = new ArrayList<Track>(tracks(() -> {
            if (from.climbs) {
                climbs();
            } else {
                plain(grounds);
            }
        }));
        for (double up = from.weakest; up < from.strongest; up += BOUNCES) {
            all.addAll(bounces(grounds, up));
        }
        Track out = first(all);
        return wet ? 1 : out == null ? cropped ? LONGEST : NEVER : out.takes;
    }

    private int arrives() {
        double rise = to.height - from.height;
        if (!to.hangs && rise > TINY && rise <= MovementRules.STEP_HEIGHT + TINY) {
            return 1;
        }
        List<double[]> grounds = grounds();
        Track out = first(tracks(() -> {
            for (double[] on : grounds) {
                leaves("arrives", on[0], on[1], 0, from.weakest, from.strongest);
                leaves("arrives-jump", on[2], on[1], 0, jump, jump);
                if (steps()) {
                    double falls = -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
                    leaves("arrives-cancel", on[2], on[1], 1, falls, falls);
                }
            }
        }));
        return wet ? 1 : out == null ? cropped ? LONGEST : NEVER : out.takes;
    }

    private void leaves(String how, double pushes, double drags, int k, double weak, double strong) {
        double[] y = new double[LONGEST + 2];
        double[] push = new double[LONGEST + 1];
        double[] drag = new double[LONGEST + 1];
        Arrays.fill(push, MovementRules.SPRINT_AIR_PUSH * TABLE);
        Arrays.fill(drag, AIR);
        Arrays.fill(y, 0, 2, from.height);
        push[0] = pushes;
        drag[0] = drags;
        grows(how, y, y.clone(), push, drag, new double[LONGEST + 2][][], k, weak, strong);
    }

    private boolean besideFloor() {
        return !to.hangs && to.height > from.height - LADDER_DROP && to.height < from.top() + MovementRules.STEP_HEIGHT + TINY && touches(HopRects.hull(starts), HopRects.hull(ends), CLING + STRIDE);
    }

    public double weakest() {
        List<double[]> grounds = grounds();
        if (first(tracks(() -> plain(grounds))) != null || wet) {
            return 0.0;
        }
        for (double up = from.weakest; up < from.strongest; up += BOUNCES) {
            try {
                if (first(bounces(grounds, up)) != null) {
                    return up;
                }
            } catch (ReachStop stopped) {
                return up;
            }
        }
        return cropped ? 0.0 : Double.POSITIVE_INFINITY;
    }

    private Track first(List<Track> all) {
        all.sort((p, q) -> p.takes != q.takes ? Integer.compare(p.takes, q.takes) : Boolean.compare(q.clips, p.clips));
        for (Track track : all) {
            ReachStop.asks(over);
            asked++;
            if (!track.clips && all.stream().anyMatch(clip -> clip.refuted && clip.covers(track))) {
                continue;
            }
            if (lands(track)) {
                told = track.how + " " + track.takes;
                return track;
            }
        }
        gave |= cropped;
        return null;
    }

    private List<Track> tracks(Runnable lists) {
        while (true) {
            tracks.clear();
            if (known == 0.0) {
                gathers(NEAR);
            }
            if (wet) {
                cropped = true;
                return tracks;
            }
            begins = starts;
            lists.run();
            if (lowStarts.length > 0) {
                begins = lowStarts;
                lists.run();
            }
            double beyond = 0.0;
            for (Track track : tracks) {
                beyond = Math.max(beyond, beyond(track));
            }
            if (beyond <= known) {
                return tracks;
            }
            gathers(beyond);
        }
    }

    private List<Track> bounces(List<double[]> grounds, double up) {
        double strong = Math.min(from.strongest, up + BOUNCES);
        double over = 0.0;
        for (double vy = strong; vy > 0.0; vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
            over += vy;
        }
        if (from.height + over < to.height - MovementRules.STEP_HEIGHT - TINY) {
            return new ArrayList<Track>();
        }
        return tracks(() -> {
            for (double[] second : grounds) {
                bounces(AIRBORNE, second, up, strong);
            }
        });
    }

    private double beyond(Track track) {
        double gap = 0.0;
        double[] a = HopRects.hull(starts);
        double[] b = HopRects.hull(ends);
        for (int o = 0; o < 4; o += 2) {
            gap = Math.max(gap, Math.max(b[o] - a[o + 1], a[o] - b[o + 1]));
        }
        return Math.max(0.0, reach(track.push, track.drag, track.ticks) - gap) / 2.0 + (track.starts == starts ? 0.0 : 1.0);
    }

    private void gathers(double reach) {
        known = reach;
        layers.clear();
        slow.clear();
        webs = null;
        sunk.clear();
        roofs.clear();
        double[] a = HopRects.hull(from.rects);
        double[] b = HopRects.hull(to.rects);
        double over = 0.0;
        for (double vy = Math.max(jump, from.strongest); vy > 0.0; vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
            over += vy;
        }
        region = new double[]{Math.min(a[0], b[0]) - reach, Math.max(a[1], b[1]) + reach, Math.min(a[2], b[2]) - reach, Math.max(a[3], b[3]) + reach};
        gather(region,
                Math.min(from.height, to.height) - 1.0 - FALLS, from.top() + over + TALL);
        roofs();
        lowStarts = from.climbs || from.exact ? new double[0][] : lows(from.height, starts).values().stream().flatMap(Arrays::stream).toArray(double[][]::new);
        lowEnds.clear();
        if (!to.hangs) {
            lowEnds.putAll(lows(to.height, ends));
        }
        lowest = lowEnds.isEmpty() ? to.height : to.height - MovementRules.STEP_HEIGHT;
    }

    private TreeMap<Double, double[][]> lows(double height, double[][] rects) {
        TreeMap<Double, List<double[]>> found = new TreeMap<Double, List<double[]>>();
        double step = height - MovementRules.STEP_HEIGHT;
        List<Block> low = new ArrayList<Block>();
        for (Block block : blocks(step - FALLS - 1.0, height)) {
            if (!block.cell && block.high < height - TINY && block.high >= step - FALLS - TINY) {
                low.add(block);
            }
        }
        if (!low.isEmpty()) {
            ReachCells near = new ReachCells(carry + STRIDE);
            for (double[] rect : rects) {
                ReachStop.asks(over);
                near.adds(rect);
            }
            List<Block> above = new ArrayList<Block>();
            ReachCells covers = new ReachCells(0.0);
            for (Block block : blocks(step - FALLS - TINY, step + TALL)) {
                ReachStop.asks(over);
                if (!block.cell && !block.loose && block.low < step + TALL - TINY) {
                    above.add(block);
                    covers.adds(block.rect);
                }
            }
            for (Block block : low) {
                ReachStop.asks(over);
                double[] r = block.rect;
                boolean touches = false;
                for (int rect : near.around(r)) {
                    touches |= touches(r, rects[rect], carry + STRIDE);
                }
                if (touches) {
                    List<double[]> open = Collections.singletonList(new double[]{r[0] - 2 * SLACK, r[1] + 2 * SLACK, r[2] - 2 * SLACK, r[3] + 2 * SLACK});
                    for (int cover : covers.around(open.get(0))) {
                        if (above.get(cover).high > block.high + TINY) {
                            open = JumpTouch.without(open, above.get(cover).rect, 0.0);
                        }
                    }
                    if (!open.isEmpty()) {
                        found.computeIfAbsent(block.high, h -> new ArrayList<double[]>()).addAll(open);
                    }
                }
            }
        }
        TreeMap<Double, double[][]> out = new TreeMap<Double, double[][]>();
        found.forEach((h, all) -> out.put(h, all.toArray(new double[0][])));
        return out;
    }

    private void plain(List<double[]> grounds) {
        for (double[] first : grounds) {
            double rise = to.height - from.height;
            for (double[] second : grounds) {
                hops(first, second, rise);
                grows("run", first, second, false, false);
                grows("run", first, second, true, false);
                grows("fall", first, second, false, true);
            }
        }
        for (double[] second : grounds) {
            hops(AIRBORNE, second, to.height - from.height);
            grows("land", AIRBORNE, second, false, false);
            grows("land", AIRBORNE, second, true, false);
            grows("landfall", AIRBORNE, second, false, true);
        }
    }

    private void climbs() {
        double wide = (CLIMB + MovementRules.LADDER_FALL) / PACES;
        for (int i = 0; i + 1 < RUNGS.length; i++) {
            for (int j = 0; j < PACES; j++) {
                climbs(from.height + RUNGS[i], from.height + RUNGS[i + 1], -MovementRules.LADDER_FALL + j * wide, -MovementRules.LADDER_FALL + (j + 1) * wide);
            }
        }
    }

    private void climbs(double low, double high, double weak, double strong) {
        double[] y = new double[LONGEST + 2];
        double[] top = new double[LONGEST + 2];
        double[] push = new double[LONGEST + 1];
        double[] drag = new double[LONGEST + 1];
        Arrays.fill(push, MovementRules.SPRINT_AIR_PUSH * TABLE);
        Arrays.fill(drag, AIR);
        y[0] = low;
        top[0] = high;
        push[0] = STANDS;
        grows("climb", y, top, push, drag, new double[LONGEST + 2][][], 0, weak, strong);
    }

    private void hops(double[] first, double[] second, double rise) {
        Map.Entry<Double, double[][]> on = lowEnds.floorEntry(from.height + TINY);
        if (on != null && on.getKey() >= from.height - TINY && rise > TINY && rise <= MovementRules.STEP_HEIGHT + TINY) {
            Track out = track("hop-step", new double[]{from.height, from.height, to.height}, new double[]{first[0], second[2]}, new double[]{first[1], second[1]}, 2, to.height);
            out.under[1] = on.getValue();
            out.steps = true;
            tracks.add(out);
        }
    }

    private void bounces(double[] first, double[] second, double weak, double strong) {
        double[] push = new double[LONGEST + 1];
        double[] drag = new double[LONGEST + 1];
        Arrays.fill(push, MovementRules.SPRINT_AIR_PUSH * TABLE);
        Arrays.fill(drag, AIR);
        push[0] = first[0];
        drag[0] = first[1];
        push[1] = second[0];
        drag[1] = second[1];
        double[] y = new double[LONGEST + 2];
        double[] top = new double[LONGEST + 2];
        Arrays.fill(y, 0, 2, from.height);
        Arrays.fill(top, 0, 2, from.height);
        now = weak;
        double[][][] under = new double[LONGEST + 2][][];
        under[1] = slimes();
        grows("bounce", y, top, push, drag, under, 1, weak, strong);
        now = 0.0;
    }

    private double[][] slimes() {
        double[] at = HopRects.hull(from.rects);
        int y = (int) Math.floor(from.height - UNDER);
        List<double[]> out = new ArrayList<double[]>();
        for (int x = (int) Math.floor(at[0]) - 1; x <= (int) Math.floor(at[1]) + 1; x++) {
            for (int z = (int) Math.floor(at[2]) - 1; z <= (int) Math.floor(at[3]) + 1; z++) {
                for (FastWorld one : worlds) {
                    if (one.at(x, y, z).has(BlockKind.SLIME)) {
                        out.add(new double[]{x - midX - SLACK, x + 1.0 - midX + SLACK, z - midZ - SLACK, z + 1.0 - midZ + SLACK});
                        break;
                    }
                }
            }
        }
        return out.toArray(new double[0][]);
    }

    private List<double[]> grounds() {
        double[] at = HopRects.hull(from.rects);
        TreeSet<Float> slips = new TreeSet<Float>();
        int y = (int) Math.floor(from.height) - 1;
        for (int x = (int) Math.floor(at[0] - 0.5); x <= (int) Math.floor(at[1] + 0.5); x++) {
            for (int z = (int) Math.floor(at[2] - 0.5); z <= (int) Math.floor(at[3] + 0.5); z++) {
                slips.add(world.at(x, y, z).slipperiness);
            }
        }
        slips.add(0.6F);
        List<double[]> out = new ArrayList<double[]>();
        for (float slip : slips) {
            double drag = slip * MovementRules.AIR_DRAG;
            double push = ground * MovementRules.GROUND_PUSH / (drag * drag * drag);
            out.add(new double[]{push * TABLE, drag, (MovementRules.INPUT_SCALE * push + MovementRules.SPRINT_JUMP_PUSH) * TABLE});
        }
        return out;
    }

    private void gather(double[] region, double low, double high) {
        for (int x = (int) Math.floor(region[0]) - 1; x <= (int) Math.floor(region[1]) + 1; x++) {
            ReachStop.asks(over);
            for (int z = (int) Math.floor(region[2]) - 1; z <= (int) Math.floor(region[3]) + 1; z++) {
                for (int y = (int) Math.floor(low) - 2; y <= (int) Math.floor(high) + 1; y++) {
                    BlockKind first = world.at(x, y, z);
                    boolean loose = false;
                    for (int i = 1; i < worlds.length; i++) {
                        loose |= !worlds[i].at(x, y, z).equals(first);
                    }
                    for (int i = 0; i < (loose ? worlds.length : 1); i++) {
                        gather(worlds[i].at(x, y, z), x, y, z, loose);
                    }
                }
            }
        }
    }

    private void gather(BlockKind kind, int x, int y, int z, boolean loose) {
        for (int i = 0; i < kind.boxCount; i++) {
            double[] r = kind.grown(i, x, z);
            adds(new Block(new double[]{r[0] - midX + SLACK, r[1] - midX - SLACK, r[2] - midZ + SLACK, r[3] - midZ - SLACK}, y + kind.boxes[6 * i + 1], y + kind.boxes[6 * i + 4], false, loose));
        }
        if (kind.has(BlockKind.LADDER)) {
            Block ladder = new Block(new double[]{x - midX + SLACK, x + 1.0 - midX - SLACK, z - midZ + SLACK, z + 1.0 - midZ - SLACK}, y, y + 1.0, true, loose);
            ladder.climbs = true;
            adds(ladder);
        }
        if (kind.has(BlockKind.WEB | BlockKind.LAVA)) {
            slow.add(new Block(new double[]{x - WIDE - midX, x + 1.0 + WIDE - midX, z - WIDE - midZ, z + 1.0 + WIDE - midZ}, y - TALL, y + 1.0, true, kind.has(BlockKind.LAVA)));
        }
        if (kind.has(BlockKind.WATER)) {
            double in = WIDE - 0.002;
            wet |= from.top() > y - 1.5 && from.height < y + 1.0 && swimsNear(x, y, z) && touches(new double[]{x - in - midX, x + 1.0 + in - midX, z - in - midZ, z + 1.0 + in - midZ}, HopRects.hull(starts), 0.0);
            adds(new Block(new double[]{x - in - midX, x + 1.0 + in - midX, z - in - midZ, z + 1.0 + in - midZ}, y - 1.398, y + 0.598, true, loose));
        }
    }

    private boolean swimsNear(int x, int y, int z) {
        double drop = Math.max(0.0, y + 1.0 + SWIMS - to.height);
        double ticks = 2.0 + Math.sqrt(2.0 * drop / MovementRules.GRAVITY / MovementRules.FALL_DRAG) * 1.2 + SWIMS / jump * 4.0;
        double far = LEAVES + carry / (1.0 - AIR) + ticks * (ticks + 1.0) * MovementRules.SPRINT_AIR_PUSH / 2.0;
        return touches(new double[]{x - WIDE - midX, x + 1.0 + WIDE - midX, z - WIDE - midZ, z + 1.0 + WIDE - midZ}, HopRects.hull(ends), far);
    }

    private void adds(Block block) {
        layers.computeIfAbsent((int) Math.floor(block.low), y -> new ArrayList<Block>()).add(block);
    }

    private List<Block> blocks(double low, double high) {
        List<Block> out = new ArrayList<Block>();
        for (int y = (int) Math.floor(low) - TALLEST; y <= (int) Math.floor(high); y++) {
            out.addAll(layers.getOrDefault(y, Collections.emptyList()));
        }
        return out;
    }

    private Track track(String how, double[] y, double[] push, double[] drag, int ticks, double end) {
        Track out = new Track();
        out.how = how;
        out.y = y;
        out.top = y;
        out.push = push;
        out.drag = drag;
        out.ticks = ticks;
        out.takes = ticks;
        out.starts = begins;
        out.end = end;
        out.under = new double[ticks + 1][][];
        out.climbs = climbing;
        return out;
    }

    private void grows(String how, double[] first, double[] second, boolean jumps, boolean cancelled) {
        double[] y = new double[LONGEST + 2];
        double[] push = new double[LONGEST + 1];
        double[] drag = new double[LONGEST + 1];
        y[0] = from.height;
        y[1] = from.height;
        push[0] = first[0];
        drag[0] = first[1];
        push[1] = jumps || cancelled ? second[2] : second[0];
        drag[1] = second[1];
        for (int k = 2; k <= LONGEST; k++) {
            push[k] = MovementRules.SPRINT_AIR_PUSH * TABLE;
            drag[k] = AIR;
        }
        double[][][] under = new double[LONGEST + 2][][];
        under[1] = begins == starts ? null : starts;
        if (cancelled) {
            if (!steps()) {
                return;
            }
            y[2] = from.height;
            double falls = -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
            grows(how + "-cancel", y, y.clone(), push, drag, under, 2, falls, falls);
        } else {
            double starts = jumps ? jump : -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
            grows(how + (jumps ? "-jump" : "-walk"), y, y.clone(), push, drag, under, 1, starts, starts);
            if (jumps) {
                climbs(how, y, push, drag, under);
            }
        }
    }

    private void climbs(String how, double[] y, double[] push, double[] drag, double[][][] under) {
        double falls = -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
        climbing = 2L;
        for (Map.Entry<Double, double[][]> edge : edges().entrySet()) {
            y[2] = edge.getKey();
            double[][][] on = under.clone();
            on[2] = edge.getValue();
            grows(how + "-climb", y, y.clone(), push, drag, on, 2, falls, falls);
        }
        climbing = 0L;
    }

    private Map<Double, double[][]> edges() {
        if (edges == null) {
            double[] hull = HopRects.hull(starts);
            Map<Double, List<double[]>> found = new TreeMap<Double, List<double[]>>();
            for (Block block : blocks(from.height, from.height + MovementRules.STEP_HEIGHT)) {
                if (!block.cell && block.high > from.height + TINY && block.high <= from.height + MovementRules.STEP_HEIGHT + TINY && touches(block.rect, hull, 2.0 * (carry + 0.35))) {
                    double[] r = block.rect;
                    found.computeIfAbsent(block.high, high -> new ArrayList<double[]>()).add(new double[]{r[0] - 2 * SLACK, r[1] + 2 * SLACK, r[2] - 2 * SLACK, r[3] + 2 * SLACK});
                }
            }
            edges = new TreeMap<Double, double[][]>();
            found.forEach((high, all) -> edges.put(high, all.toArray(new double[0][])));
        }
        return edges;
    }

    private boolean steps() {
        double[] hull = HopRects.hull(starts);
        double by = 2.0 * (carry + 0.35);
        for (Block block : blocks(from.height, from.height + jump + TALL)) {
            if (!block.cell && block.high > from.height + TINY && block.low < from.height + jump + TALL && touches(block.rect, hull, by)) {
                return true;
            }
        }
        return false;
    }

    private static boolean touches(double[] a, double[] b, double by) {
        return a[0] < b[1] + by && b[0] - by < a[1] && a[2] < b[3] + by && b[2] - by < a[3];
    }

    private void grows(String how, double[] y, double[] top, double[] push, double[] drag, double[][][] under, int k, double vy, double vtop) {
        double fly = Math.abs(vy) < cut ? 0.0 : vy;
        double flyTop = Math.abs(vtop) < cut ? 0.0 : vtop;
        if (to.hangs && k > 0 && top[k] >= to.height && y[k] < to.height + to.tall) {
            ends(how, y, top, push, drag, under, k);
        }
        if (to.hangs && k > 0 && k <= LONGEST && fly < 0.0 && top[k] + MovementRules.STEP_HEIGHT >= to.height && y[k] + fly < to.height + to.tall) {
            clips(how, y, top, push, drag, under, k, y[k] + fly, top[k] + flyTop);
        }
        if (flyTop <= 0.0 && top[k] < lowest - TINY) {
            return;
        }
        if (k >= LONGEST) {
            cropped = true;
            return;
        }
        double next = y[k] + fly;
        double nextTop = top[k] + flyTop;
        if (k > 0 && fly <= 0.0 && !to.hangs && to.height > next && to.height <= top[k] + TINY) {
            ends(how, y, top, push, drag, under, k);
        }
        if (fly <= 0.0) {
            for (Map.Entry<Double, double[][]> low : lowEnds.entrySet()) {
                if (low.getKey() > next && low.getKey() <= top[k] + TINY && to.height <= top[k] + MovementRules.STEP_HEIGHT + TINY) {
                    steps(how, y, top, push, drag, under, k, low.getValue());
                }
            }
            if (lowest > nextTop) {
                return;
            }
        }
        if (flyTop > 0.0) {
            double by = reach(push, drag, k);
            ReachStop.asks(over);
            for (Map.Entry<Double, double[]> entry : roofs.subMap(y[k] + TALL - TINY, true, nextTop + TALL, false).entrySet()) {
                double roof = entry.getKey();
                if (entry.getValue()[0] >= by) {
                    continue;
                }
                double[] low = y.clone();
                double[] high = top.clone();
                low[k + 1] = Math.max(y[k], roof - TALL);
                high[k + 1] = low[k + 1];
                double[][][] below = under.clone();
                List<double[]> held = new ArrayList<double[]>();
                for (Block block : blocks(roof, roof)) {
                    if (!block.cell && block.low == roof) {
                        held.add(new double[]{block.rect[0] - 2 * SLACK, block.rect[1] + 2 * SLACK, block.rect[2] - 2 * SLACK, block.rect[3] + 2 * SLACK});
                    }
                }
                below[k] = under[k] == null ? held.toArray(new double[0][]) : both(under[k], held);
                if (below[k].length == 0) {
                    continue;
                }
                double falls = -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
                grows(how + "^", low, high, push, drag, below, k + 1, falls, falls);
            }
        }
        y[k + 1] = next;
        top[k + 1] = nextTop;
        grows(how, y, top, push, drag, under, k + 1, (fly - MovementRules.GRAVITY) * MovementRules.FALL_DRAG, (flyTop - MovementRules.GRAVITY) * MovementRules.FALL_DRAG);
    }

    private static double[][] both(double[][] first, List<double[]> second) {
        return Arrays.stream(first).flatMap(a -> second.stream().map(b -> met(a, b))).filter(rect -> rect != null).toArray(double[][]::new);
    }

    private void roofs() {
        double[] hull = HopRects.hull(starts);
        for (Block block : blocks(from.height + TALL, from.height + TALL + 256.0)) {
            if (!block.cell && block.low >= from.height + TALL - TINY) {
                double[] r = block.rect;
                double far = Math.max(Math.max(r[0] - hull[1], hull[0] - r[1]), Math.max(r[2] - hull[3], hull[2] - r[3]));
                roofs.merge(block.low, new double[]{far}, (p, q) -> p[0] <= q[0] ? p : q);
            }
        }
    }

    private double reach(double[] push, double[] drag, int k) {
        double out = 0.0;
        double m = carry;
        for (int i = 0; i < k; i++) {
            out += m + push[i];
            m = (m + push[i]) * drag[i];
        }
        return out;
    }

    private void ends(String how, double[] y, double[] top, double[] push, double[] drag, double[][][] under, int k) {
        Track out = track(how, Arrays.copyOf(y, k + 1), Arrays.copyOf(push, k), Arrays.copyOf(drag, k), k, to.hangs ? y[k] : to.height);
        out.top = Arrays.copyOf(top, k + 1);
        out.up = now;
        System.arraycopy(under, 0, out.under, 0, k + 1);
        tracks.add(out);
    }

    private void steps(String how, double[] y, double[] top, double[] push, double[] drag, double[][][] under, int k, double[][] on) {
        double[] heights = Arrays.copyOf(y, k + 2);
        double[] tops = Arrays.copyOf(top, k + 2);
        heights[k + 1] = to.height;
        tops[k + 1] = to.height;
        Track out = track(how + "-step", heights, Arrays.copyOf(push, k + 1), Arrays.copyOf(drag, k + 1), k + 1, to.height);
        out.top = tops;
        out.up = now;
        out.takes = k;
        out.steps = true;
        System.arraycopy(under, 0, out.under, 0, k + 1);
        out.under[k] = on;
        tracks.add(out);
    }

    private void clips(String how, double[] y, double[] top, double[] push, double[] drag, double[][][] under, int k, double low, double high) {
        double[] heights = Arrays.copyOf(y, k + 2);
        double[] tops = Arrays.copyOf(top, k + 2);
        heights[k + 1] = low;
        tops[k + 1] = high;
        Track out = track(how + "-clip", heights, Arrays.copyOf(push, k + 1), Arrays.copyOf(drag, k + 1), k + 1, low);
        out.top = tops;
        out.up = now;
        out.clips = true;
        System.arraycopy(under, 0, out.under, 0, k + 1);
        tracks.add(out);
    }

    private boolean stands(Track track, double[] area) {
        int n = track.ticks;
        for (Block block : blocks(track.y[n] - TINY, track.top[n - 1] + TINY)) {
            if (!block.cell && !block.loose && block.high >= track.y[n] - TINY && block.high <= track.top[n - 1] + TINY && touches(block.rect, area, 0.0)) {
                return true;
            }
        }
        return false;
    }

    private boolean lands(Track track) {
        int n = track.ticks;
        double[] a = HopRects.hull(track.starts);
        double[] b = HopRects.hull(ends);
        double[] most = new double[n];
        double m = carry;
        for (int k = 0; k < n; k++) {
            most[k] = m + track.push[k];
            m = most[k] * track.drag[k];
        }
        double[][] area = new double[n + 1][];
        area[0] = a.clone();
        for (int k = 1; k <= n; k++) {
            area[k] = grown(area[k - 1], most[k - 1]);
            area[k] = track.under[k] == null ? area[k] : met(area[k], HopRects.hull(track.under[k]));
            if (area[k] == null) {
                return false;
            }
        }
        if (slowed(track, area)) {
            gave = true;
            return true;
        }
        area[n] = met(area[n], b);
        for (int k = n - 1; k >= 0 && area[k + 1] != null; k--) {
            area[k] = met(area[k], grown(area[k + 1], most[k]));
        }
        if (area[0] == null || Arrays.stream(area).anyMatch(r -> r == null)) {
            return false;
        }
        if (track.clips && !stands(track, area[n - 1])) {
            return false;
        }
        ReachGround[] walls = new ReachGround[n + 1];
        for (int k = 0; k <= n; k++) {
            double low = track.top[k];
            double high = track.y[k];
            if (track.steps(k) || track.clips && k == n - 1) {
                low = track.top[k];
            } else if (track.clips && k == n) {
                low = track.top[n - 1] + MovementRules.STEP_HEIGHT;
            } else if (k < n) {
                low = Math.min(low, track.top[k + 1]);
                high = Math.max(high, track.y[k + 1]);
            } else {
                low = track.end;
            }
            if (k == 0 && track.starts != starts) {
                high -= MovementRules.STEP_HEIGHT;
            }
            List<double[]> solid = new ArrayList<double[]>();
            for (Block block : blocks(low, high + TALL)) {
                if (block.loose) {
                    continue;
                }
                boolean in = block.cell ? !((to.hangs || track.steps) && k == n) && k > 1 && !(block.climbs && rises(track, k)) && track.y[k] >= block.low && track.top[k] < block.high
                        : block.high > low + TINY && block.low < high + TALL - TINY;
                if (in && touches(block.rect, area[k], 0.0)) {
                    solid.add(block.rect);
                }
            }
            walls[k] = new ReachGround(solid, grown(area[k], 2 * EDGE));
        }
        double[][][] faces = faces(track, area);
        ReachCone root = new ReachCone(track.push, track.drag, carry, cut, a, 0.0);
        for (int k = 0; k < n; k++) {
            for (int axis = 0; axis < 2; axis++) {
                if (faces[2 * k + axis].length == 0) {
                    root.hit[axis][k] = ReachCone.NEVER;
                    continue;
                }
                boolean up = false;
                boolean down = false;
                for (double[] face : faces[2 * k + axis]) {
                    up |= face[0] > 0.0;
                    down |= face[0] < 0.0;
                }
                root.strikes(axis, k, up ? -most[k] : 0.0, down ? most[k] : 0.0);
            }
        }
        root.cuts[0][0] = ReachCone.NEVER;
        root.cuts[1][0] = ReachCone.NEVER;
        root = root.with(inside(n, b)).with(new ReachCone.Row(ReachCone.MOTION, 0, 0, 1.0, sides[1]), new ReachCone.Row(ReachCone.MOTION, 0, 0, -1.0, sides[2]),
                new ReachCone.Row(ReachCone.MOTION, 0, 1, 1.0, sides[3]), new ReachCone.Row(ReachCone.MOTION, 0, 1, -1.0, sides[4]));
        boolean out = lands(track, root, area, walls, faces, a, b);
        track.refuted = track.clips && !out;
        return out;
    }

    private static boolean rises(Track track, int k) {
        return (track.top[k] - track.top[k - 1] - MovementRules.GRAVITY) * MovementRules.FALL_DRAG > CLIMB + TINY;
    }

    private ReachWebs webs() {
        if (webs == null) {
            double top = from.top() + SINKS;
            for (double vy = Math.max(jump, from.strongest); vy > 0.0; vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG) {
                top += vy;
            }
            double[] near = HopRects.hull(to.rects);
            double[] wide = met(grown(region, FAR), grown(near, 4 * FAR));
            webs = new ReachWebs(new double[]{wide[0] - midX, wide[1] - midX, wide[2] - midZ, wide[3] - midZ}, solid(wide, to.height - TALL, top), ends,
                    to.height - MovementRules.STEP_HEIGHT - TINY, to.height + (to.hangs ? to.tall : 0.0), top);
        }
        return webs;
    }

    private boolean leads(Block web, double[] area, double low, double high) {
        double[] in = met(web.rect, area);
        return in == null || webs().leads(in, Math.max(low, web.low), Math.min(high, web.high) + SINKS);
    }

    private List<double[]> solid(double[] region, double low, double high) {
        List<double[]> out = new ArrayList<double[]>();
        for (int x = (int) Math.floor(region[0]) - 1; x <= (int) Math.floor(region[1]) + 1; x++) {
            ReachStop.asks(over);
            for (int z = (int) Math.floor(region[2]) - 1; z <= (int) Math.floor(region[3]) + 1; z++) {
                for (int y = (int) Math.floor(low) - 2; y <= (int) Math.floor(high) + 2; y++) {
                    BlockKind kind = world.at(x, y, z);
                    boolean same = true;
                    for (int i = 1; i < worlds.length && same; i++) {
                        same = worlds[i].at(x, y, z).equals(kind);
                    }
                    for (int i = 0; i < kind.boxCount && same; i++) {
                        double[] r = kind.grown(i, x, z);
                        out.add(new double[]{r[0] - midX, r[1] - midX, r[2] - midZ, r[3] - midZ, y + kind.boxes[6 * i + 1] - TALL, y + kind.boxes[6 * i + 4]});
                    }
                }
            }
        }
        return out;
    }

    private boolean sinks(Block web, double height) {
        double high = Math.ceil(height / SINK_STEPS) * SINK_STEPS;
        return sunk.computeIfAbsent(Arrays.<Object>asList(web, high), k -> leaves(web, high));
    }

    private boolean leaves(Block web, double height) {
        Map<Block, Double> heights = new HashMap<Block, Double>();
        PriorityQueue<Block> open = new PriorityQueue<Block>((a, b) -> Double.compare(heights.get(b), heights.get(a)));
        List<Block> rest = new ArrayList<Block>();
        for (Block block : slow) {
            if (!block.loose && block != web) {
                rest.add(block);
            }
        }
        heights.put(web, Math.min(height, web.high));
        open.add(web);
        while (!open.isEmpty()) {
            ReachStop.asks(over);
            Block at = open.poll();
            double high = heights.get(at);
            if (ends(at, high)) {
                return true;
            }
            rest.remove(at);
            for (Block block : rest) {
                double in = highest(at, high, block);
                if (in > heights.getOrDefault(block, Double.NEGATIVE_INFINITY)) {
                    open.remove(block);
                    heights.put(block, in);
                    open.add(block);
                }
            }
        }
        return false;
    }

    private static double highest(Block from, double height, Block web) {
        double low = web.low;
        double high = Math.min(web.high, height + SINKS);
        if (high < low || !drifts(from, height, web.rect, low)) {
            return Double.NEGATIVE_INFINITY;
        }
        if (drifts(from, height, web.rect, high)) {
            return high;
        }
        while (high - low > SINK_STEPS / 4.0) {
            double middle = (low + high) / 2.0;
            if (drifts(from, height, web.rect, middle)) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return high;
    }

    private boolean ends(Block web, double height) {
        return drifts(web, height, HopRects.hull(ends), to.height) && webs().way(web.rect, web.low, height + SINKS) <= drift(height, to.height);
    }

    private static boolean drifts(Block web, double height, double[] goal, double low) {
        double far = drift(height, low);
        return far >= 0.0 && touches(web.rect, goal, far);
    }

    private static double drift(double height, double low) {
        double drop = height + SINKS - low;
        return drop < 0.0 ? -1.0 : OUT_OF_WEB + drifted(1 + falls(drop));
    }

    private static int falls(double drop) {
        int out = 0;
        double by = 0.0;
        for (double left = drop; left > 0.0; left -= by) {
            by = (by + MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            out++;
        }
        return out;
    }

    private static double drifted(int ticks) {
        double out = 0.0;
        double by = 0.0;
        for (int k = 0; k < ticks; k++) {
            by += MovementRules.SPRINT_AIR_PUSH * TABLE;
            out += by;
            by *= AIR;
        }
        return out;
    }

    private static double swims(Track track, Block lava, int k) {
        double up = k < track.ticks ? Math.max(0.0, track.top[k + 1] - track.top[k]) : 0.0;
        return Math.max(lava.high + SWIMS, track.top[k] + up + up * up / (8.0 * MovementRules.GRAVITY) + SINKS);
    }

    private boolean slowed(Track track, double[][] area) {
        for (Block block : slow) {
            for (int k = 0; k <= track.ticks; k++) {
                if (track.top[k] > block.low && track.y[k] < block.high && touches(block.rect, area[k], 0.0)
                        && (block.loose ? swims(track, block, k) > to.height : sinks(block, Math.min(block.high, track.top[k])) && leads(block, area[k], track.y[k], track.top[k]))) {
                    return true;
                }
            }
        }
        return false;
    }

    private double[][][] faces(Track track, double[][] area) {
        double[][][] out = new double[2 * track.ticks][][];
        for (int k = 0; k < track.ticks; k++) {
            List<double[]> x = new ArrayList<double[]>();
            List<double[]> z = new ArrayList<double[]>();
            double y = track.y[k + 1];
            double top = track.top[k + 1];
            if (track.steps(k) || k == 0 && track.starts != starts) {
                y -= MovementRules.STEP_HEIGHT;
                top += MovementRules.STEP_HEIGHT;
            }
            if (track.clips && k == track.ticks - 1) {
                top = track.top[k] + MovementRules.STEP_HEIGHT;
            }
            for (Block block : blocks(y, top + TALL)) {
                double[] r = block.rect;
                if (block.cell || block.high <= y + TINY || block.low >= top + TALL - TINY || !touches(r, area[k + 1], 0.01) && !touches(r, area[k], 0.01)) {
                    continue;
                }
                face(x, 1.0, r[0], r[2], r[3], area[k + 1][0], area[k + 1][1], area[k][2], area[k][3]);
                face(x, -1.0, r[1], r[2], r[3], area[k + 1][0], area[k + 1][1], area[k][2], area[k][3]);
                face(z, 1.0, r[2], r[0], r[1], area[k + 1][2], area[k + 1][3], area[k + 1][0], area[k + 1][1]);
                face(z, -1.0, r[3], r[0], r[1], area[k + 1][2], area[k + 1][3], area[k + 1][0], area[k + 1][1]);
            }
            out[2 * k] = joined(x);
            out[2 * k + 1] = joined(z);
        }
        return out;
    }

    private static void face(List<double[]> out, double sign, double at, double from, double to, double low, double high, double left, double right) {
        if (at >= low - SLACK * 4 && at <= high + SLACK * 4 && from < right && to > left) {
            out.add(new double[]{sign, at, from - 2 * SLACK, to + 2 * SLACK});
        }
    }

    private static double[][] joined(List<double[]> faces) {
        faces.sort((a, b) -> a[0] != b[0] ? Double.compare(a[0], b[0]) : Math.abs(a[1] - b[1]) > TINY ? Double.compare(a[1], b[1]) : Double.compare(a[2], b[2]));
        List<double[]> out = new ArrayList<double[]>();
        for (double[] face : faces) {
            double[] last = out.isEmpty() ? null : out.get(out.size() - 1);
            if (last != null && last[0] == face[0] && Math.abs(last[1] - face[1]) <= TINY && face[2] <= last[3] + TINY) {
                last[3] = Math.max(last[3], face[3]);
            } else {
                out.add(face.clone());
            }
        }
        return out.toArray(new double[0][]);
    }

    private static double[] grown(double[] r, double by) {
        return new double[]{r[0] - by, r[1] + by, r[2] - by, r[3] + by};
    }

    private static double[] met(double[] a, double[] b) {
        double[] out = {Math.max(a[0], b[0]), Math.min(a[1], b[1]), Math.max(a[2], b[2]), Math.min(a[3], b[3])};
        return out[0] > out[1] || out[2] > out[3] ? null : out;
    }

    private static ReachCone.Row[] inside(int tick, double[] r) {
        return new ReachCone.Row[]{new ReachCone.Row(ReachCone.PLACE, tick, 0, -1.0, -r[0]), new ReachCone.Row(ReachCone.PLACE, tick, 0, 1.0, r[1]),
                new ReachCone.Row(ReachCone.PLACE, tick, 1, -1.0, -r[2]), new ReachCone.Row(ReachCone.PLACE, tick, 1, 1.0, r[3])};
    }

    private boolean lands(Track track, ReachCone root, double[][] area, ReachGround[] walls, double[][][] faces, double[] a, double[] b) {
        int n = track.ticks;
        Deque<ReachCone> open = new ArrayDeque<ReachCone>();
        open.push(root);
        while (!open.isEmpty()) {
            ReachStop.asks(over);
            if (nodes >= most || stuck) {
                gave = true;
                return true;
            }
            ReachCone at = open.pop();
            nodes++;
            if (!boxed(at, faces) || at.refuted()) {
                continue;
            }
            double[] x = at.places(0);
            double[] z = at.places(1);
            if (picks(open, at, 0, track.starts, x[0], z[0]) || picks(open, at, n, ends, x[n], z[n])) {
                continue;
            }
            boolean split = false;
            for (int k = 1; k < n && !split; k++) {
                split = track.under[k] != null && picks(open, at, k, track.under[k], x[k], z[k]);
            }
            if (split) {
                continue;
            }
            if (dodges(open, at, area, walls, faces, x, z)) {
                continue;
            }
            if (strikes(open, at, faces)) {
                continue;
            }
            int tick = -1;
            int axis = 0;
            double deepest = 1.0e-6;
            for (int k = 1; k < n; k++) {
                for (int i = 0; i < 2; i++) {
                    double off = Math.abs(at.stops(i, k));
                    if (off > deepest) {
                        deepest = off;
                        tick = k;
                        axis = i;
                    }
                }
            }
            if (tick < 0) {
                return true;
            }
            ReachCone still = new ReachCone(at);
            still.cuts[axis][tick] = ReachCone.NEVER;
            ReachCone stopped = at.with(new ReachCone.Row(ReachCone.MOTION, tick, axis, 1.0, cut), new ReachCone.Row(ReachCone.MOTION, tick, axis, -1.0, cut));
            stopped.cuts[axis][tick] = ReachCone.TAKEN;
            open.push(stopped);
            open.push(still);
        }
        return false;
    }

    private static boolean boxed(ReachCone at, double[][][] faces) {
        while (at.boxed()) {
            boolean fewer = false;
            for (int k = 0; k < at.ticks; k++) {
                for (int axis = 0; axis < 2; axis++) {
                    if (at.hit[axis][k] == ReachCone.OPEN) {
                        int tick = k;
                        int side = axis;
                        if (Arrays.stream(faces[2 * k + axis]).noneMatch(face -> at.meets(side, tick, face))) {
                            at.hit[axis][k] = ReachCone.NEVER;
                            fewer = true;
                        }
                    }
                }
            }
            if (!fewer) {
                return true;
            }
        }
        return false;
    }

    private static double depth(double[] r, double[] w, double x, double z) {
        double out = Double.POSITIVE_INFINITY;
        out = r[0] > w[0] ? Math.min(out, x - r[0]) : out;
        out = r[1] < w[1] ? Math.min(out, r[1] - x) : out;
        out = r[2] > w[2] ? Math.min(out, z - r[2]) : out;
        return r[3] < w[3] ? Math.min(out, r[3] - z) : out;
    }

    private boolean dodges(Deque<ReachCone> open, ReachCone at, double[][] area, ReachGround[] walls, double[][][] faces, double[] x, double[] z) {
        List<ReachCone> best = null;
        double most = 0.0;
        for (int k = 0; k <= at.ticks; k++) {
            double[] r = walls[k].around(x[k], z[k]);
            double[] w = grown(area[k], EDGE);
            double deep = r == null ? 0.0 : depth(r, w, x[k], z[k]);
            if (deep <= 2.0e-5) {
                continue;
            }
            List<ReachCone> found = new ArrayList<ReachCone>(4);
            child(found, at, faces, r[0] > w[0], k, 0, 1.0, r[0]);
            child(found, at, faces, r[1] < w[1], k, 0, -1.0, -r[1]);
            child(found, at, faces, r[2] > w[2], k, 1, 1.0, r[2]);
            child(found, at, faces, r[3] < w[3], k, 1, -1.0, -r[3]);
            if (best == null || found.size() < best.size() || found.size() == best.size() && deep > most) {
                best = found;
                most = deep;
            }
            if (best.isEmpty()) {
                return true;
            }
        }
        if (best == null) {
            return false;
        }
        for (ReachCone next : best) {
            stuck |= !next.news;
            open.push(next);
        }
        return true;
    }

    private static void child(List<ReachCone> out, ReachCone at, double[][][] faces, boolean can, int tick, int axis, double sign, double most) {
        if (can) {
            ReachCone next = at.with(new ReachCone.Row(ReachCone.PLACE, tick, axis, sign, most));
            if (boxed(next, faces)) {
                out.add(next);
            }
        }
    }

    private boolean picks(Deque<ReachCone> open, ReachCone at, int tick, double[][] rects, double x, double z) {
        for (double[] r : rects) {
            if (x > r[0] - 2.0e-5 && x < r[1] + 2.0e-5 && z > r[2] - 2.0e-5 && z < r[3] + 2.0e-5) {
                return false;
            }
        }
        for (double[] r : rects) {
            ReachCone next = at.with(inside(tick, r));
            stuck |= !next.news;
            open.push(next);
        }
        return true;
    }

    private boolean strikes(Deque<ReachCone> open, ReachCone at, double[][][] faces) {
        List<int[]> all = new ArrayList<int[]>();
        for (int k = 0; k < at.ticks; k++) {
            for (int axis = 0; axis < 2; axis++) {
                if (at.strikes(axis, k) > 1.0e-5) {
                    all.add(new int[]{axis, k});
                }
            }
        }
        all.sort((p, q) -> Double.compare(at.strikes(q[0], q[1]), at.strikes(p[0], p[1])));
        List<ReachCone> best = null;
        for (int[] one : all.subList(0, Math.min(LOOKS, all.size()))) {
            List<ReachCone> found = strikes(at, one[1], one[0], faces);
            if (best == null || found.size() < best.size()) {
                best = found;
            }
            if (best.isEmpty()) {
                break;
            }
        }
        if (best != null) {
            best.forEach(open::push);
        }
        return best != null;
    }

    private static List<ReachCone> strikes(ReachCone at, int tick, int axis, double[][][] faces) {
        List<ReachCone> out = new ArrayList<ReachCone>();
        for (double[] face : faces[2 * tick + axis]) {
            if (!at.meets(axis, tick, face)) {
                continue;
            }
            int held = axis == 0 ? tick : tick + 1;
            ReachCone hit = at.with(new ReachCone.Row(ReachCone.THROUGH, tick + 1, axis, -face[0], -face[0] * face[1]),
                    new ReachCone.Row(ReachCone.PLACE, tick, axis, face[0], face[0] * face[1] + 4 * SLACK),
                    new ReachCone.Row(ReachCone.PLACE, held, 1 - axis, -1.0, -face[2]), new ReachCone.Row(ReachCone.PLACE, held, 1 - axis, 1.0, face[3]));
            hit.hit[axis][tick] = ReachCone.TAKEN;
            hit.face[axis][tick] = face[1];
            if (boxed(hit, faces)) {
                out.add(hit);
            }
        }
        ReachCone free = new ReachCone(at);
        free.hit[axis][tick] = ReachCone.NEVER;
        if (boxed(free, faces)) {
            out.add(free);
        }
        return out;
    }
}
