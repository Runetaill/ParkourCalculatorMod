package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalArea;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.Objects;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.function.IntPredicate;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

final class StepBlocks {

    static final double TALL = MovementRules.HEIGHT;
    static final double WET = 0.4;
    static final double SOAKED = 1.4;
    private static final double[] CUBE = {0.0, 0.0, 0.0, 1.0, 1.0, 1.0};
    private static final double SIDE = 14.0;
    private static final double BELOW = 12.0;
    private static final double ABOVE = 6.0;
    private static final int OVER = 24;
    private static final double EDGE = 1.0e-7;
    private static final int[][] SIDES = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
    private static final int WIDEST = 6;
    private static final int SHALLOW = 2;
    private static final double[] NONE = new double[0];
    private static final int HORIZON = 200;
    private static final double FALLS = 40.0;
    private static final double UNDER = 0.2;
    private static final int KINDS = BlockKind.SLIME | BlockKind.SOUL_SAND;

    static final class Top {
        final double height;
        final double[] rect;
        final double[] block;
        final int x;
        final int y;
        final int z;
        final int flags;
        BitSet when;
        int door;
        double[][] open;
        int surface = -1;

        private Top(double height, double[] block, int x, int y, int z, int flags, BitSet when, int door) {
            this.height = height;
            this.block = block;
            this.rect = new double[]{block[0] - MovementRules.HALF_WIDTH, block[1] + MovementRules.HALF_WIDTH, block[2] - MovementRules.HALF_WIDTH, block[3] + MovementRules.HALF_WIDTH};
            this.x = x;
            this.y = y;
            this.z = z;
            this.flags = flags;
            this.when = when;
            this.door = door;
        }

        boolean slime() {
            return (flags & BlockKind.SLIME) != 0;
        }
    }

    private static final int[][] AROUND = {{0, 0}, {-1, 0}, {1, 0}, {0, -1}, {0, 1}, {-1, -1}, {-1, 1}, {1, -1}, {1, 1}};

    final StepPatch.Grid grid;
    final List<List<Top>> surfaces = new ArrayList<List<Top>>();
    final List<int[]> rungs = new ArrayList<int[]>();
    private final int[] low = new int[3];
    private final int[] high = new int[3];
    private final List<FastWorld> worlds = new ArrayList<FastWorld>();
    private final List<Integer> since = new ArrayList<Integer>();
    private final List<StepWalls.Box> shut = new ArrayList<StepWalls.Box>();
    private final List<StepWalls.Box> panels = new ArrayList<StepWalls.Box>();
    private final List<StepWalls.Box> moved = new ArrayList<StepWalls.Box>();
    private final StepWalls.Box[][] doorsAt;
    private final Columns<StepWalls.Box> columns;
    private final double seen;
    private final StepHeights rising;
    private final StepHeights ending;
    private final StepWalls.Index index;
    private final Map<Integer, StepWalls[][]> walls = new ConcurrentHashMap<Integer, StepWalls[][]>();
    private volatile StepWalls[][] free;
    private final StepDoors doors;
    final Map<Integer, List<int[]>> pools = new HashMap<Integer, List<int[]>>();
    private final Map<Integer, StepPools> levels = new HashMap<Integer, StepPools>();
    private final Map<Integer, StepPatch> water = new HashMap<Integer, StepPatch>();
    private final Map<Integer, StepPatch> deep = new ConcurrentHashMap<Integer, StepPatch>();
    private final Map<List<Integer>, Integer> bodies = new HashMap<List<Integer>, Integer>();

    private static int[][] area(FastWorld world, FastPlayer origin, AABB open, int room) {
        int[] low = new int[3];
        int[] high = new int[3];
        AABB goal = GoalArea.closed(open, origin);
        double[] from = {Math.min(origin.posX, goal.min.x) - SIDE, Math.min(origin.posY, goal.min.y) - (origin.onGround ? BELOW : FALLS), Math.min(origin.posZ, goal.min.z) - SIDE};
        double[] to = {Math.max(origin.posX, goal.max.x) + SIDE, Math.max(origin.posY, goal.max.y) + ABOVE, Math.max(origin.posZ, goal.max.z) + SIDE};
        double[] at = {origin.posX, origin.posY, origin.posZ};
        double[] least = {goal.min.x, goal.min.y, goal.min.z};
        double[] most = {goal.max.x, goal.max.y, goal.max.z};
        int[] first = {world.minX(), world.minY(), world.minZ()};
        int[] last = {world.maxX(), world.maxY(), world.maxZ()};
        for (int i = 0; i < 3; i++) {
            low[i] = (int) Math.floor(from[i]);
            high[i] = (int) Math.floor(to[i]);
            low[i] = Math.min(low[i], Math.max(low[i] - room, first[i]));
            high[i] = Math.max(high[i], Math.min(high[i] + room, last[i]));
            if (i != 1) {
                low[i] = Math.max(low[i], Math.min(first[i], (int) Math.floor(Math.min(at[i], least[i]))));
                high[i] = Math.min(high[i], Math.max(last[i], (int) Math.floor(Math.max(at[i], most[i]))));
            }
        }
        return new int[][]{low, high};
    }

    boolean isAll(FastWorld world, FastPlayer origin, AABB open, int room) {
        return Arrays.deepEquals(new int[][]{low, high}, area(world, origin, open, room));
    }

    StepBlocks(FastWorld world, FastWorld[] timeline, FastPlayer origin, AABB open, int room, StepDoors doors, StepCrew crew) {
        this.doors = doors;
        int[][] area = area(world, origin, open, room);
        System.arraycopy(area[0], 0, low, 0, 3);
        System.arraycopy(area[1], 0, high, 0, 3);
        grid = new StepPatch.Grid(low[0] - 1.0, high[0] + 2.0, low[2] - 1.0, high[2] + 2.0, 1.0);
        columns = new Columns<StepWalls.Box>();
        BitSet changing = versions(world, doors.all.isEmpty() ? timeline : new FastWorld[]{world, doors.moved});
        seen = world.maxY() + 1.0 - TALL;
        int over = Math.min(world.maxY(), high[1] + OVER);
        Slice[] slices = new Slice[high[0] - low[0] + 1];
        crew.each(slices.length, i -> slices[i] = slice(low[0] + i, over, changing, origin));
        List<Top> tops = new ArrayList<Top>();
        List<StepWalls.Box> all = new ArrayList<StepWalls.Box>();
        for (Slice slice : slices) {
            tops.addAll(slice.tops);
            all.addAll(slice.boxes);
            shut.addAll(slice.shut);
            panels.addAll(slice.panels);
            moved.addAll(slice.moved);
            rungs.addAll(slice.rungs);
            slice.wet.forEach(this::floods);
        }
        connect(tops, crew);
        pools.forEach((y, wet) -> levels.put(y, new StepPools(grid, wet)));
        all.addAll(shut);
        doorsAt = byWord(shut);
        rising = heights(all, box -> box.low);
        ending = heights(all, box -> box.high);
        free = new StepWalls[ending.count() + 1][];
        index = new StepWalls.Index(grid, all);
    }

    private static StepHeights heights(List<StepWalls.Box> all, ToDoubleFunction<StepWalls.Box> height) {
        Set<Double> out = new HashSet<Double>();
        all.forEach(box -> out.add(height.applyAsDouble(box)));
        return new StepHeights(out.stream().mapToDouble(at -> at).sorted().toArray());
    }

    private Slice slice(int x, int over, BitSet changing, FastPlayer origin) {
        Slice out = new Slice();
        FastWorld world = worlds.get(0);
        for (int z = low[2]; z <= high[2]; z++) {
            for (int y = low[1]; y <= high[1] + 2; y++) {
                boolean changes = changing.get(cell(x, y, z));
                if (changes || world.at(x, y, z) != BlockKind.EMPTY) {
                    block(x, y, z, changes, origin, out);
                }
            }
            for (int y = high[1] + 3; y <= over; y++) {
                if (world.at(x, y, z) != BlockKind.EMPTY) {
                    boxes(world.at(x, y, z), null, x, y, z, origin, out);
                }
            }
        }
        return out;
    }

    private static final class Slice {
        private StepWalls.Box last;
        private final List<Top> tops = new ArrayList<Top>();
        private final List<StepWalls.Box> boxes = new ArrayList<StepWalls.Box>();
        private final List<StepWalls.Box> shut = new ArrayList<StepWalls.Box>();
        private final List<StepWalls.Box> panels = new ArrayList<StepWalls.Box>();
        private final List<StepWalls.Box> moved = new ArrayList<StepWalls.Box>();
        private final List<int[]> rungs = new ArrayList<int[]>();
        private final List<int[]> wet = new ArrayList<int[]>();
    }

    private int cell(int x, int y, int z) {
        return ((x - low[0]) * (high[2] - low[2] + 1) + z - low[2]) * (high[1] - low[1] + 3) + y - low[1];
    }

    private BitSet versions(FastWorld world, FastWorld[] timeline) {
        BitSet changing = new BitSet();
        worlds.add(world);
        since.add(0);
        for (int t = 0; timeline != null && t < Math.min(HORIZON, timeline.length); t++) {
            FastWorld last = worlds.get(worlds.size() - 1);
            if (timeline[t] != last && differs(last, timeline[t], changing)) {
                worlds.add(timeline[t]);
                since.add(t);
            }
        }
        return changing;
    }

    private boolean differs(FastWorld a, FastWorld b, BitSet changing) {
        boolean out = false;
        for (int y = low[1]; y <= high[1] + 2; y++) {
            for (int z = low[2]; z <= high[2] && !a.shares(b, y); z++) {
                for (int x = low[0]; x <= high[0]; x++) {
                    if (a.at(x, y, z) != b.at(x, y, z) && !a.at(x, y, z).equals(b.at(x, y, z))) {
                        changing.set(cell(x, y, z));
                        out = true;
                    }
                }
            }
        }
        return out;
    }

    private void block(int x, int y, int z, boolean changes, FastPlayer origin, Slice out) {
        if (!changes) {
            BlockKind kind = worlds.get(0).at(x, y, z);
            if (kind.has(BlockKind.LADDER)) {
                out.rungs.add(new int[]{x, y, z});
            }
            wets(x, y, z, out);
            boxes(kind, null, x, y, z, origin, out);
            return;
        }
        Map<BlockKind, BitSet> kinds = new HashMap<BlockKind, BitSet>();
        for (int i = 0; i < worlds.size(); i++) {
            kinds.computeIfAbsent(worlds.get(i).at(x, y, z), k -> new BitSet()).set(i);
        }
        if (kinds.keySet().stream().anyMatch(kind -> kind.has(BlockKind.LADDER))) {
            out.rungs.add(new int[]{x, y, z});
        }
        wets(x, y, z, out);
        kinds.forEach((kind, when) -> boxes(kind, when, x, y, z, origin, out));
    }

    private void wets(int x, int y, int z, Slice out) {
        if (wets(x, y, z)) {
            out.wet.add(new int[]{x, y, z});
        }
    }

    private void floods(int[] at) {
        int x = at[0];
        int y = at[1];
        int z = at[2];
        pools.computeIfAbsent(y, k -> new ArrayList<int[]>()).add(at);
        StepPatch cells = water.computeIfAbsent(y, k -> new StepPatch(grid));
        cells.add(new double[]{x - MovementRules.HALF_WIDTH, x + 1.0 + MovementRules.HALF_WIDTH, z, z + 1.0}, false);
        cells.add(new double[]{x, x + 1.0, z - MovementRules.HALF_WIDTH, z + 1.0 + MovementRules.HALF_WIDTH}, false);
        for (int i = 0; i < 4; i++) {
            int east = i % 2;
            int south = i / 2;
            if (!fills(x + 2 * east - 1, y, z) || !fills(x, y, z + 2 * south - 1)) {
                double west = east == 0 ? x - MovementRules.HALF_WIDTH : x + 1.0;
                double north = south == 0 ? z - MovementRules.HALF_WIDTH : z + 1.0;
                cells.add(new double[]{west, west + MovementRules.HALF_WIDTH, north, north + MovementRules.HALF_WIDTH}, false);
            }
        }
    }

    private boolean fills(int x, int y, int z) {
        return worlds.stream().allMatch(world -> Arrays.equals(world.at(x, y, z).boxes, CUBE));
    }

    private void boxes(BlockKind kind, BitSet when, int x, int y, int z, FastPlayer origin, Slice out) {
        for (int i = 0; i < kind.boxCount; i++) {
            double[] b = Arrays.copyOfRange(kind.boxes, i * 6, i * 6 + 6);
            int flags = kind.flags & KINDS | worlds.get(0).at(x, (int) Math.floor(y + b[4] - UNDER), z).flags & BlockKind.SLIME;
            Top top = new Top(y + b[4], new double[]{x + b[0], x + b[3], z + b[2], z + b[5]}, x, y, z, flags, when, when == null ? StepDoors.NONE : doors.at(x, y, z));
            out.tops.add(top);
            if (top.door != StepDoors.NONE && when.get(0)) {
                StepWalls.Box box = box(top, y + b[1], out);
                out.shut.add(box);
                if (PressedBlocks.isPassage(kind)) {
                    out.panels.add(box);
                }
            }
            if (top.door != StepDoors.NONE && !when.get(0)) {
                out.moved.add(box(top, y + b[1], out));
            }
            if (when == null && !holds(top, y + b[1], origin)) {
                StepWalls.Box box = box(top, y + b[1], out);
                out.boxes.add(box);
                columns.add(x, z, box);
            }
        }
    }

    private StepWalls.Box box(Top top, double low, Slice out) {
        StepWalls.Box last = out.last;
        out.last = last != null && Arrays.equals(last.rect, top.rect) ? new StepWalls.Box(top.y, low, top.height, last, top.door) : new StepWalls.Box(top.y, low, top.height, top.rect, grid, top.door);
        return out.last;
    }

    private StepWalls.Box covers(Top top, List<double[]> open) {
        for (StepWalls.Box box : shut) {
            if (box.stands(top.height + EDGE, top.height + TALL - EDGE) && HopRects.touch(box.rect, top.rect) && HopRects.without(open, box.rect).isEmpty()) {
                return box;
            }
        }
        return null;
    }

    static double[] around(int x, int z) {
        return new double[]{x - MovementRules.HALF_WIDTH, x + 1.0 + MovementRules.HALF_WIDTH, z - MovementRules.HALF_WIDTH, z + 1.0 + MovementRules.HALF_WIDTH};
    }

    private static boolean holds(Top top, double low, FastPlayer p) {
        return low < p.posY + TALL - EDGE && top.height > p.posY + EDGE
                && p.posX > top.rect[0] + EDGE && p.posX < top.rect[1] - EDGE && p.posZ > top.rect[2] + EDGE && p.posZ < top.rect[3] - EDGE;
    }

    private void connect(List<Top> tops, StepCrew crew) {
        Columns<Top> known = new Columns<Top>();
        List<Top> open = new ArrayList<Top>();
        crew.each(tops.size(), i -> {
            Top top = tops.get(i);
            top.open = top.height <= Math.min(high[1] + 1.0, seen) ? open(top) : new double[0][];
        });
        for (Top top : tops) {
            if (top.open.length > 0) {
                open.add(top);
                known.add(top.x, top.z, top);
            }
        }
        for (Top first : open) {
            if (first.surface >= 0) {
                continue;
            }
            List<Top> all = new ArrayList<Top>();
            Deque<Top> due = new ArrayDeque<Top>(Collections.singletonList(first));
            first.surface = surfaces.size();
            while (!due.isEmpty()) {
                Top at = due.poll();
                all.add(at);
                for (int i = 0; i < 9; i++) {
                    List<Top> column = known.at(at.x + i % 3 - 1, at.z + i / 3 - 1);
                    for (int k = under(column, top -> top.y, at.height - TALL); k < column.size() && column.get(k).y <= at.height; k++) {
                        Top next = column.get(k);
                        if (next.surface < 0 && next.height == at.height && next.flags == at.flags && Objects.equals(next.when, at.when) && next.door == at.door && HopRects.touch(next.rect, at.rect)) {
                            next.surface = first.surface;
                            due.add(next);
                        }
                    }
                }
            }
            surfaces.add(all);
        }
    }

    private final class Columns<T> {
        private final int deep = high[2] - low[2] + 3;
        private final List<List<T>> all = new ArrayList<List<T>>(Collections.<List<T>>nCopies((high[0] - low[0] + 3) * deep, Collections.<T>emptyList()));

        private int place(int x, int z) {
            return (x - low[0] + 1) * deep + z - low[2] + 1;
        }

        private List<T> at(int x, int z) {
            boolean inside = x >= low[0] - 1 && x <= high[0] + 1 && z >= low[2] - 1 && z <= high[2] + 1;
            return inside ? all.get(place(x, z)) : Collections.<T>emptyList();
        }

        private void add(int x, int z, T one) {
            int place = place(x, z);
            if (all.get(place).isEmpty()) {
                all.set(place, new ArrayList<T>());
            }
            all.get(place).add(one);
        }
    }

    private static <T> int under(List<T> column, ToIntFunction<T> y, double height) {
        int low = 0;
        int high = column.size();
        while (low < high) {
            int middle = low + high >>> 1;
            if (y.applyAsInt(column.get(middle)) < height) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private double[][] open(Top top) {
        List<double[]> out = new ArrayList<double[]>(Collections.singletonList(top.rect));
        for (int[] beside : AROUND) {
            List<StepWalls.Box> column = columns.at(top.x + beside[0], top.z + beside[1]);
            for (int i = under(column, box -> box.y, top.height - TALL); i < column.size() && column.get(i).y < top.height + TALL && !out.isEmpty(); i++) {
                StepWalls.Box box = column.get(i);
                if (box.stands(top.height + EDGE, top.height + TALL - EDGE) && HopRects.touch(box.rect, top.rect)) {
                    out = HopRects.without(out, box.rect);
                }
            }
        }
        for (StepWalls.Box panel : panels) {
            if (top.when == null && !out.isEmpty() && panel.stands(top.height + EDGE, top.height + TALL - EDGE) && HopRects.touch(panel.rect, top.rect)) {
                out = HopRects.without(out, panel.rect);
            }
        }
        if (top.when != null) {
            boolean opens = !top.when.get(0);
            out = free(top, out, shut, door -> door != top.door && doors.blocks(door, top.door, opens));
            return (opens ? free(top, out, moved, door -> doors.together(door, top.door)) : out).toArray(new double[0][]);
        }
        StepWalls.Box over = out.isEmpty() ? null : covers(top, out);
        if (over != null) {
            top.door = over.door;
            top.when = new BitSet();
            top.when.set(1);
        }
        return out.toArray(new double[0][]);
    }

    private static List<double[]> free(Top top, List<double[]> open, List<StepWalls.Box> boxes, IntPredicate doors) {
        List<double[]> out = open;
        for (StepWalls.Box box : boxes) {
            if (!out.isEmpty() && doors.test(box.door) && box.stands(top.height + EDGE, top.height + TALL - EDGE) && HopRects.touch(box.rect, top.rect)) {
                out = HopRects.without(out, box.rect);
            }
        }
        return out;
    }

    StepWalls walls(double from, double to) {
        return walls(from, to, StepDoors.NONE);
    }

    StepWalls walls(double from, double to, int door) {
        return walls(from, to, door, shut(door));
    }

    StepWalls[][] shut(int door) {
        if (index.full()) {
            forgetsWalls();
        }
        return door == StepDoors.NONE ? free : walls.computeIfAbsent(door, k -> new StepWalls[ending.count() + 1][]);
    }

    StepWalls walls(double from, double to, int door, StepWalls[][] walls) {
        int above = ending.first(from + EDGE, false);
        int below = rising.first(to - EDGE, true);
        StepWalls[] all = walls[above];
        if (all == null) {
            all = new StepWalls[rising.count() + 1];
            walls[above] = all;
        }
        StepWalls out = all[below];
        if (out == null) {
            out = new StepWalls(index, from + EDGE, to - EDGE, door);
            all[below] = out;
        }
        return out;
    }

    void forgetsWalls() {
        index.forgets();
        walls.clear();
        free = new StepWalls[ending.count() + 1][];
    }

    boolean isShut(StepPatch cells, double from, double to) {
        return cells.meetsAny(doorsAt, from + EDGE, to - EDGE);
    }

    void touches(StepPatch cells, double from, double to, BitSet touched) {
        cells.touches(doorsAt, from, to, touched);
    }

    private StepWalls.Box[][] byWord(List<StepWalls.Box> all) {
        List<List<StepWalls.Box>> out = new ArrayList<List<StepWalls.Box>>();
        for (int word = 0; word < (all.isEmpty() ? 0 : grid.words); word++) {
            int own = word;
            out.add(all.stream().filter(box -> box.seen[0] >> 6 <= own && box.seen[1] >> 6 >= own).collect(Collectors.toList()));
        }
        return out.stream().map(part -> part.toArray(new StepWalls.Box[0])).toArray(StepWalls.Box[][]::new);
    }

    double[] roofs(double from, double to) {
        int first = rising.first(from + TALL - EDGE, true);
        int last = rising.first(to + TALL - EDGE, true);
        return first == last ? NONE : rising.between(first, last);
    }

    int[] box(StepLand.Node node) {
        if (node.box == null) {
            node.box = StepPatch.box(grid, node.rects[0]);
        }
        return node.box;
    }

    StepPatch water(double feet) {
        int y = (int) Math.floor(feet + WET);
        StepPatch low = water.get(y);
        StepPatch high = water.get((int) Math.floor(feet + SOAKED));
        return low == null || low == high ? high : high == null ? low : deep.computeIfAbsent(y, k -> low.copy().add(high));
    }

    boolean soaks(double[] region, double low, double high, double gap) {
        int first = (int) Math.floor(low + SOAKED) + 1;
        int last = (int) Math.floor(high + SOAKED);
        int[] box = first > last ? null : StepPatch.box(grid, new double[]{region[0] - gap, region[1] + gap, region[2] - gap, region[3] + gap});
        for (int y = first; y <= last; y++) {
            if (levels.getOrDefault(y, StepPools.DRY).near(box)) {
                return true;
            }
        }
        return false;
    }

    List<int[]> pools(double feet, StepPatch cells) {
        List<int[]> out = new ArrayList<int[]>();
        for (int y = (int) Math.floor(feet + WET); y <= Math.floor(feet + SOAKED); y++) {
            out.addAll(levels.getOrDefault(y, StepPools.DRY).met(cells));
        }
        return out;
    }

    boolean wets(int x, int y, int z) {
        return worlds.get(0).at(x, y, z).has(BlockKind.WATER | BlockKind.LAVA);
    }

    int[] span(int x, int y, int z) {
        int low = y;
        int high = y;
        while (wets(x, low - 1, z)) {
            low--;
        }
        while (wets(x, high + 1, z)) {
            high++;
        }
        int[] out = {x, x, z, z, low, high};
        for (int side = 0; side < 4; side++) {
            int step = side % 2 * 2 - 1;
            while (out[1] - out[0] + out[3] - out[2] < WIDEST && alike(out, side, step)) {
                out[side] += step;
            }
        }
        return out;
    }

    private boolean alike(int[] box, int side, int step) {
        boolean along = side < 2;
        for (int i = along ? box[2] : box[0]; i <= (along ? box[3] : box[1]); i++) {
            int x = along ? box[side] + step : i;
            int z = along ? i : box[side] + step;
            if (!wets(x, box[4], z) || !wets(x, box[5], z) || wets(x, box[4] - 1, z) || wets(x, box[5] + 1, z)) {
                return false;
            }
        }
        return true;
    }

    boolean shallow(int[] span) {
        return span[5] - span[4] < SHALLOW && walls(span[4] - 1.0, span[4]).meets(new double[]{span[0] + UNDER, span[1] + 1.0 - UNDER, span[2] + UNDER, span[3] + 1.0 - UNDER});
    }

    boolean kicks(int x, int y, int z) {
        return walls(y - 1.0, y + 1.0).meets(around(x, z));
    }

    int[] boosts(int x, int y, int z) {
        boolean walls = kicks(x, y, z);
        return IntStream.range(0, SIDES.length).filter(i -> walls && !wets(x + SIDES[i][0], y, z + SIDES[i][1])
                && columns.at(x + SIDES[i][0], z + SIDES[i][1]).stream().noneMatch(box -> box.y == y)).toArray();
    }

    StepSoak soak(int x, int y, int z) {
        return new StepSoak(IntStream.range(0, 9).boxed().flatMap(i -> columns.at(x + i % 3 - 1, z + i / 3 - 1).stream()).collect(Collectors.toList()), x, y, z);
    }

    boolean connected(int[] a, int[] b) {
        return body(a) == body(b);
    }

    private synchronized int body(int[] at) {
        List<Integer> first = Arrays.asList(at[0], at[1], at[2]);
        Integer known = bodies.get(first);
        if (known != null) {
            return known;
        }
        int id = bodies.size();
        Deque<List<Integer>> due = new ArrayDeque<List<Integer>>(Collections.singletonList(first));
        bodies.put(first, id);
        while (!due.isEmpty()) {
            List<Integer> cell = due.poll();
            for (int side = 0; side < 6; side++) {
                int off = side % 2 * 2 - 1;
                int x = cell.get(0) + (side / 2 == 0 ? off : 0);
                int y = cell.get(1) + (side / 2 == 1 ? off : 0);
                int z = cell.get(2) + (side / 2 == 2 ? off : 0);
                List<Integer> next = Arrays.asList(x, y, z);
                if (x >= low[0] && x <= high[0] && z >= low[2] && z <= high[2] && y >= low[1] && y <= high[1] + 2 && wets(x, y, z) && bodies.putIfAbsent(next, id) == null) {
                    due.add(next);
                }
            }
        }
        return id;
    }

    int version(int tick) {
        int out = 0;
        while (out + 1 < since.size() && since.get(out + 1) <= tick) {
            out++;
        }
        return out;
    }

    int settled() {
        return since.get(since.size() - 1);
    }
}
