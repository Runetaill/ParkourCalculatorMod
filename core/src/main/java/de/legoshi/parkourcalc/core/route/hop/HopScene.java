package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

final class HopScene {

    static final double HALF = MovementRules.HALF_WIDTH;
    static final double TALL = MovementRules.HEIGHT;
    private static final double EDGE = 1.0e-7;
    private static final double SKIN = 0.001;
    private static final double UNDER = 0.2;
    private static final double BESIDE = 0.01;
    private static final int CUTS = 1 << 10;
    private static final int FIRST_CUTS = 1 << 4;
    private static final int PICKS = 16;

    private static final class Box {
        private final double low;
        private final double high;
        private final double[] rect;
        private final BlockKind kind;
        private final boolean slime;
        private final float slip;
        private final boolean door;
        private final long name;

        private Box(FastWorld world, int x, int z, double low, double high, double[] rect, BlockKind kind) {
            this.low = low;
            this.high = high;
            this.rect = rect;
            this.kind = kind;
            this.slime = world.at(x, (int) Math.floor(high - UNDER), z).has(BlockKind.SLIME);
            this.door = kind.id.contains("door");
            this.slip = world.at(x, (int) Math.floor(high) - 1, z).slipperiness;
            this.name = HopJoins.name(rect);
        }

        private boolean slows() {
            return kind.has(BlockKind.SOUL_SAND);
        }

        private boolean plain() {
            return slip == BlockKind.EMPTY.slipperiness && !slime && !slows();
        }

        private boolean alike(Box other) {
            return slip == other.slip && slime == other.slime && slows() == other.slows();
        }

        private boolean same(Box other) {
            return low == other.low && high == other.high && Arrays.equals(rect, other.rect);
        }

        private boolean around(FastPlayer p) {
            return low < p.posY + TALL - EDGE && high > p.posY + EDGE && p.posX > rect[0] + EDGE && p.posX < rect[1] - EDGE && p.posZ > rect[2] + EDGE && p.posZ < rect[3] - EDGE;
        }
    }

    private static final class Form {
        private final Box box;
        private final int hash;

        private Form(Box box) {
            this.box = box;
            this.hash = 31 * (31 * Double.hashCode(box.low + 0.0) + Double.hashCode(box.high + 0.0)) + Arrays.hashCode(box.rect);
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Form && box.same(((Form) other).box);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }

    private static final class Slab {
        private final double[][] boxes;
        private final double widest;
        private volatile Cut[] cuts = new Cut[FIRST_CUTS];
        private int held;

        private Slab(double[][] boxes) {
            this.boxes = boxes;
            double wide = 0.0;
            for (double[] box : boxes) {
                wide = Math.max(wide, box[1] - box[0]);
            }
            this.widest = wide;
        }

        private static int slot(int hash, Cut[] in) {
            return (hash ^ hash >>> 10) & in.length - 1;
        }

        private Cut cut(int[] picks, int count, int hash) {
            Cut[] in = cuts;
            Cut known = in[slot(hash, in)];
            return known != null && known.is(picks, count) ? known : null;
        }

        private synchronized Cut keeps(Cut cut) {
            Cut[] in = cuts;
            held += in[slot(cut.hash, in)] == null ? 1 : 0;
            if (2 * held > in.length && in.length < CUTS) {
                in = new Cut[4 * in.length];
                held = 1;
                for (Cut old : cuts) {
                    if (old != null) {
                        held += in[slot(old.hash, in)] == null ? 1 : 0;
                        in[slot(old.hash, in)] = old;
                    }
                }
            }
            in[slot(cut.hash, in)] = cut;
            cuts = in;
            return cut;
        }
    }

    private static final class Cut {
        private final int[] picks;
        private final int count;
        private final int hash;
        private final double[][] rects;

        private Cut(int[] picks, int count, int hash, double[][] rects) {
            this.picks = Arrays.copyOf(picks, count);
            this.count = count;
            this.hash = hash;
            this.rects = rects;
        }

        private boolean is(int[] others, int many) {
            if (count != many) {
                return false;
            }
            for (int i = 0; i < many; i++) {
                if (picks[i] != others[i]) {
                    return false;
                }
            }
            return true;
        }
    }

    private final HopJoins joins;
    final FastWorld world;
    final int id;
    final boolean opened;
    private final int[] low;
    private final int[] high;
    final List<HopPad> pads = new ArrayList<HopPad>();
    final List<HopRung> rungs = new ArrayList<HopRung>();
    final HopWater water;
    private static final double[][] NOTHING = new double[0][];
    private final Map<Long, Slab> layers = new ConcurrentHashMap<Long, Slab>();
    private final List<Box> boxes = new ArrayList<Box>();
    private Set<Box> gone = Collections.emptySet();
    private volatile Set<Form> forms;
    private final Map<HopScene, List<Box>> added = new ConcurrentHashMap<HopScene, List<Box>>();
    private final Map<Set<Box>, HopScene> without = new ConcurrentHashMap<Set<Box>, HopScene>();
    private final List<int[]> webs = new ArrayList<int[]>();
    private final Map<Double, double[][]> caught = new ConcurrentHashMap<Double, double[][]>();
    private final Map<Long, double[][]> slabs = new ConcurrentHashMap<Long, double[][]>();
    private double[] lows;
    private double[] highs;
    private final Map<Double, double[][]> grips = new ConcurrentHashMap<Double, double[][]>();
    private final Map<Double, double[][]> bodies = new ConcurrentHashMap<Double, double[][]>();
    private final boolean seesRare;
    private final Map<Double, double[][]> kerbs = new ConcurrentHashMap<Double, double[][]>();
    private final Map<List<Double>, double[][]> sweeps = new ConcurrentHashMap<List<Double>, double[][]>();
    final TreeMap<Double, double[][]> roofs = new TreeMap<Double, double[][]>();
    private final TreeMap<Double, List<HopPad>> floors = new TreeMap<Double, List<HopPad>>();
    private double[] levels;
    private List<List<HopPad>> decks;

    HopScene(HopScenes known, int id, FastWorld world, int[] low, int[] high, FastPlayer inside) {
        seesRare = known.seesRare;
        this.joins = known.joins;
        this.world = world;
        this.low = low;
        this.high = high;
        this.id = id;
        List<int[]> waters = new ArrayList<int[]>();
        for (int x = low[0]; x <= high[0]; x++) {
            for (int z = low[2]; z <= high[2]; z++) {
                for (int y = low[1] - 1; y <= high[1] + 2; y++) {
                    BlockKind kind = world.at(x, y, z);
                    if (kind.has(BlockKind.WATER)) {
                        waters.add(new int[]{x, y, z});
                    }
                    if (kind.has(BlockKind.LADDER)) {
                        rung(x, y, z);
                    }
                    if (kind.has(BlockKind.WEB)) {
                        webs.add(new int[]{x, y, z});
                    }
                    for (int i = 0; i < kind.boxCount; i++) {
                        double[] b = kind.boxes;
                        int o = i * 6;
                        boxes.add(new Box(world, x, z, y + b[o + 1], y + b[o + 4], new double[]{x + b[o] - HALF, x + b[o + 3] + HALF, z + b[o + 2] - HALF, z + b[o + 5] + HALF}, kind));
                    }
                }
            }
        }
        water = new HopWater(this, waters);
        tops(low[1], inside);
        opened = boxes.removeIf(box -> box.around(inside));
        bottoms();
        for (HopPad pad : pads) {
            pad.id = known.id(Arrays.<Object>asList(pad.height, Arrays.deepToString(pad.rects()), pad.slime));
            floors.computeIfAbsent(pad.height, k -> new ArrayList<HopPad>()).add(pad);
        }
        decks();
        for (HopRung rung : rungs) {
            rung.id = known.id(Arrays.asList(rung.x, rung.z, rung.low, rung.top));
        }
    }

    private HopScene(HopScene from, Set<Box> gone) {
        seesRare = from.seesRare;
        joins = from.joins;
        world = from.world;
        id = from.id;
        opened = from.opened;
        low = from.low;
        high = from.high;
        water = from.water;
        pads.addAll(from.pads);
        rungs.addAll(from.rungs);
        floors.putAll(from.floors);
        decks();
        webs.addAll(from.webs);
        boxes.addAll(from.boxes);
        boxes.removeAll(gone);
        this.gone = gone;
        bottoms();
    }

    boolean misses() {
        return !gone.isEmpty();
    }

    boolean isGone(HopPad pad) {
        return Arrays.stream(pad.rects()).allMatch(top -> gone.stream().anyMatch(box -> box.high == pad.height && Arrays.equals(box.rect, top)));
    }

    private Set<Form> forms() {
        Set<Form> out = forms;
        if (out == null) {
            forms = out = boxes.stream().map(Form::new).collect(Collectors.toSet());
        }
        return out;
    }

    private List<Box> beyond(HopScene was) {
        Set<Form> known = was.forms();
        return boxes.stream().filter(box -> !known.contains(new Form(box))).collect(Collectors.toList());
    }

    private Set<Box> fresh(HopScene was, double feet) {
        Set<Box> out = new HashSet<Box>();
        for (Box box : added.computeIfAbsent(was, this::beyond)) {
            if (box.low < feet + TALL - EDGE && box.high > feet + EDGE) {
                out.add(box);
            }
        }
        return out;
    }

    List<double[]> closed(HopScene was, HopNode node) {
        return HopRects.around(fresh(was, node.y).stream().map(box -> box.rect).toArray(double[][]::new), node.shade.box());
    }

    HopScene without(HopScene was, double feet) {
        return without.computeIfAbsent(fresh(was, feet), gone -> new HopScene(this, gone));
    }

    boolean shows(FastWorld other) {
        for (int x = low[0]; x <= high[0] && other != world; x++) {
            for (int z = low[2]; z <= high[2]; z++) {
                for (int y = low[1] - 1; y <= high[1] + 2; y++) {
                    if (world.at(x, y, z) != other.at(x, y, z)) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    boolean shows(FastPlayer[] states, int wide) {
        for (FastPlayer p : states) {
            if (p.posX - wide < low[0] || p.posX + wide > high[0] || p.posY - wide < low[1] || p.posY + wide > high[1] || p.posZ - wide < low[2] || p.posZ + wide > high[2]) {
                return false;
            }
        }
        return !around(states[0]);
    }

    boolean around(FastPlayer inside) {
        return boxes.stream().anyMatch(box -> box.around(inside));
    }

    boolean bounces() {
        return pads.stream().anyMatch(pad -> pad.slime);
    }

    private void rung(int x, int y, int z) {
        for (HopRung rung : rungs) {
            if (rung.x == x && rung.z == z && rung.top == y) {
                rung.top = y + 1;
                return;
            }
        }
        rungs.add(new HopRung(x, z, y));
    }

    private void tops(double lowest, FastPlayer inside) {
        Map<Double, List<Box>> levels = new TreeMap<Double, List<Box>>();
        for (Box box : boxes) {
            if (box.high >= lowest) {
                levels.computeIfAbsent(box.high, k -> new ArrayList<Box>()).add(box);
            }
        }
        for (Map.Entry<Double, List<Box>> level : levels.entrySet()) {
            double height = level.getKey();
            List<double[]> covers = new ArrayList<double[]>();
            for (Box box : boxes) {
                if (box.low < height + TALL && box.high > height + EDGE && !box.door && !box.around(inside)) {
                    covers.add(box.rect);
                }
            }
            HopRects.Covers shut = joins.covers(covers);
            List<Box> open = new ArrayList<Box>();
            for (Box box : level.getValue()) {
                if (!shut.holds(box.rect)) {
                    open.add(box);
                }
            }
            while (!open.isEmpty()) {
                List<Box> part = new ArrayList<Box>(Collections.singletonList(open.remove(0)));
                List<double[]> rects = new ArrayList<double[]>();
                for (int i = 0; i < part.size(); i++) {
                    for (int j = open.size() - 1; j >= 0; j--) {
                        if (HopRects.touch(part.get(i).rect, open.get(j).rect)) {
                            part.add(open.remove(j));
                        }
                    }
                    rects.add(part.get(i).rect);
                }
                pads(height, part, joins.joined(rects));
            }
        }
    }

    private void pads(double height, List<Box> part, double[][] tops) {
        boolean plain = false;
        while (!part.isEmpty()) {
            Box first = part.get(0);
            List<double[]> core = new ArrayList<double[]>();
            for (Box box : part) {
                if (first.alike(box)) {
                    core.add(first.slows() ? box.rect : middle(box));
                }
            }
            part.removeIf(first::alike);
            if (!first.plain()) {
                pads.add(new HopPad(height, tops, HopRects.joined(core), first.slip, first.slime, first.slows()));
                if (first.slows()) {
                    pads.add(new HopPad(height, tops, HopRects.joined(core), BlockKind.EMPTY.slipperiness, false, world.rules().longAxisFirst, past(tops, core)));
                }
                plain |= !first.slows();
            } else {
                plain = true;
            }
        }
        if (plain) {
            pads.add(new HopPad(height, tops, null, BlockKind.EMPTY.slipperiness, false, false));
        }
    }

    private static double[][] past(double[][] tops, List<double[]> slows) {
        double[] all = HopRects.hull(tops);
        List<double[]> out = Collections.singletonList(new double[]{all[0] - 1.0, all[1] + 1.0, all[2] - 1.0, all[3] + 1.0});
        for (double[] rect : slows) {
            out = HopRects.without(out, new double[]{rect[0] + SKIN, rect[1] - SKIN, rect[2] + SKIN, rect[3] - SKIN});
        }
        return out.toArray(new double[0][]);
    }

    private static double[] middle(Box box) {
        return new double[]{box.rect[0] + HALF, box.rect[1] - HALF, box.rect[2] + HALF, box.rect[3] - HALF};
    }

    private void bottoms() {
        lows = boxes.stream().mapToDouble(box -> box.low).distinct().sorted().toArray();
        highs = boxes.stream().mapToDouble(box -> box.high).distinct().sorted().toArray();
        Map<Double, List<double[]>> levels = new HashMap<Double, List<double[]>>();
        for (Box box : boxes) {
            levels.computeIfAbsent(box.low, k -> new ArrayList<double[]>()).add(box.rect);
        }
        for (Map.Entry<Double, List<double[]>> level : levels.entrySet()) {
            roofs.put(level.getKey(), joins.joined(level.getValue()));
        }
    }

    double[][] body(double feet) {
        double[][] out = bodies.get(feet);
        if (out == null) {
            out = between(feet, feet + TALL);
            bodies.put(feet, out);
        }
        return out;
    }

    double[][] kerbs(double feet) {
        return kerbs.computeIfAbsent(feet, key -> {
            List<double[]> out = new ArrayList<double[]>();
            double[][] high = body(feet + MovementRules.STEP_HEIGHT);
            for (double[] rect : seesRare ? body(feet) : new double[0][]) {
                boolean same = Arrays.stream(high).anyMatch(over -> Arrays.equals(over, rect));
                for (int side = 0; side < 4 && !same; side++) {
                    if (isLow(rect, side, feet + MovementRules.STEP_HEIGHT)) {
                        out.add(new double[]{rect[0], rect[1], rect[2], rect[3], side});
                    }
                }
            }
            return out.toArray(new double[0][]);
        });
    }

    boolean isLow(double[] rect, int side, double feet) {
        int axis = side / 2 * 2;
        int face = side % 2 == 0 ? axis + 1 : axis;
        double[] strip = {rect[0], rect[1], rect[2], rect[3]};
        strip[side % 2 == 0 ? axis : axis + 1] = rect[face];
        strip[face] = rect[face] + (side % 2 == 0 ? BESIDE : -BESIDE);
        boolean low = false;
        for (double[] over : body(feet)) {
            low |= HopRects.over(over, strip);
        }
        return low;
    }

    double[][] cells(double y) {
        List<double[]> out = new ArrayList<double[]>();
        for (HopRung rung : rungs) {
            if (rung.spans(y)) {
                out.add(rung.cell());
            }
        }
        return out.toArray(new double[0][]);
    }

    double[][] ladders(double y) {
        double[][] out = grips.get(y);
        if (out == null) {
            out = rungs.stream().filter(rung -> rung.spans(y)).map(HopRung::cell).toArray(double[][]::new);
            grips.put(y, out);
        }
        return out;
    }

    double[][] webs(double y) {
        if (webs.isEmpty()) {
            return NOTHING;
        }
        double[][] out = caught.get(y);
        if (out == null) {
            List<double[]> found = new ArrayList<double[]>();
            for (int[] web : webs) {
                if (web[1] >= Math.floor(y + SKIN) && web[1] <= Math.floor(y + TALL - SKIN)) {
                    found.add(new double[]{web[0] - HALF + SKIN, web[0] + 1.0 + HALF - SKIN, web[2] - HALF + SKIN, web[2] + 1.0 + HALF - SKIN});
                }
            }
            out = HopRects.joined(found);
            caught.put(y, out);
        }
        return out;
    }

    double[][] sweep(double from, double to) {
        if (from == to) {
            return body(from);
        }
        List<Double> key = Arrays.asList(Math.min(from, to), Math.max(from, to));
        double[][] out = sweeps.get(key);
        if (out == null) {
            out = between(key.get(0), key.get(1) + TALL);
            sweeps.put(key, out);
        }
        return out;
    }

    double[][] near(double low, double high, double[] at, double wide) {
        long slab = slab(low, high);
        Slab layer = layers.get(slab);
        if (layer == null) {
            layer = new Slab(boxes.stream().filter(box -> box.low < high - EDGE && box.high > low + EDGE).map(box -> box.rect).sorted(Comparator.comparingDouble(rect -> rect[0])).toArray(double[][]::new));
            layers.put(slab, layer);
        }
        double[][] all = layer.boxes;
        double least = at[0] - wide;
        double most = at[1] + wide;
        double north = at[2] - wide;
        double south = at[3] + wide;
        int from = 0;
        int to = all.length;
        while (from < to) {
            int middle = (from + to) >>> 1;
            if (all[middle][0] <= least - layer.widest) {
                from = middle + 1;
            } else {
                to = middle;
            }
        }
        int[] picks = null;
        int count = 0;
        int hash = 0;
        for (int i = from; i < all.length; i++) {
            double[] box = all[i];
            if (box[0] >= most) {
                break;
            }
            if (box[1] > least && box[2] < south && box[3] > north) {
                picks = picks == null ? new int[PICKS] : count == picks.length ? Arrays.copyOf(picks, 2 * count) : picks;
                picks[count++] = i;
                hash = 31 * hash + i;
            }
        }
        if (count == 0) {
            return NOTHING;
        }
        Cut known = layer.cut(picks, count, hash);
        if (known == null) {
            List<double[]> found = new ArrayList<double[]>(count);
            for (int i = 0; i < count; i++) {
                found.add(all[picks[i]]);
            }
            known = layer.keeps(new Cut(picks, count, hash, HopRects.joined(found)));
        }
        return known.rects;
    }

    private long slab(double low, double high) {
        return (long) under(lows, high - EDGE) << 32 | under(highs, Math.nextUp(low + EDGE));
    }

    private double[][] between(double low, double high) {
        long slab = slab(low, high);
        double[][] known = slabs.get(slab);
        if (known == null) {
            known = cut(low, high);
            slabs.put(slab, known);
        }
        return known;
    }

    private static int under(double[] sorted, double level) {
        int at = Arrays.binarySearch(sorted, level);
        return at < 0 ? -at - 1 : at;
    }

    private double[][] cut(double low, double high) {
        HopJoins.Name name = new HopJoins.Name();
        for (Box box : boxes) {
            if (box.low < high - EDGE && box.high > low + EDGE) {
                name.add(box.name);
            }
        }
        return joins.joined(name, () -> boxes.stream().filter(box -> box.low < high - EDGE && box.high > low + EDGE).map(box -> box.rect).collect(Collectors.toList()));
    }

    private void decks() {
        levels = floors.keySet().stream().mapToDouble(level -> level).toArray();
        decks = new ArrayList<List<HopPad>>(floors.descendingMap().values());
    }

    List<List<HopPad>> floors(double low, double high) {
        int from = under(levels, low - EDGE);
        int to = under(levels, Math.nextUp(high + EDGE));
        return low > high || from >= to ? Collections.<List<HopPad>>emptyList() : decks.subList(levels.length - to, levels.length - from);
    }

    Collection<double[][]> roofs(double from, double to) {
        return roofs.subMap(from + TALL + EDGE, true, to + TALL, false).values();
    }

    Map.Entry<Double, double[][]> roof(double from, double to, double[] box) {
        for (Map.Entry<Double, double[][]> level : roofs.subMap(from + TALL - EDGE, true, to + TALL, false).entrySet()) {
            for (double[] rect : level.getValue()) {
                if (HopRects.over(rect, box)) {
                    return level;
                }
            }
        }
        return null;
    }

    List<double[]> ledges(HopRung rung, int side, double feet) {
        List<double[]> out = new ArrayList<double[]>();
        double[] cell = rung.cell();
        int axis = side / 2;
        int other = 2 - axis * 2;
        double full = wall(rung, side, feet);
        double sign = side % 2 == 0 ? -1.0 : 1.0;
        for (double[] rect : body(feet)) {
            double near = side % 2 == 0 ? rect[axis * 2 + 1] : rect[axis * 2];
            boolean whole = rect[other] <= cell[other] && rect[other + 1] >= cell[other + 1];
            boolean touches = rect[other] < cell[other + 1] && rect[other + 1] > cell[other];
            if (!whole && touches && near > cell[axis * 2] && near < cell[axis * 2 + 1] && !(sign * (near - full) >= 0.0)) {
                out.add(rect);
            }
        }
        return out;
    }

    double wall(HopRung rung, int side, double feet) {
        int near = side % 2 == 0 ? side + 1 : side - 1;
        int across = 2 - side / 2 * 2;
        double sign = side % 2 == 0 ? -1.0 : 1.0;
        double face = Double.NaN;
        int cell = side < 2 ? rung.z : rung.x;
        double middle = (side < 2 ? rung.x : rung.z) + 0.5;
        for (double[] rect : body(feet)) {
            double deep = sign * (rect[near] - middle);
            if (deep > -0.5 && deep < 0.5 && rect[across] <= cell && rect[across + 1] >= cell + 1.0 && !(sign * (rect[near] - face) > 0.0)) {
                face = rect[near];
            }
        }
        return face;
    }
}
