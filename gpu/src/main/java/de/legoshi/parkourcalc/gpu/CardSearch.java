package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildGround;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class CardSearch {

    static final String TEXT = "#define EACH " + Integer.getInteger("pkc.route.cardSearchEach", 32) + "\n" + CardFinds.TEXT + RouteCard.resource("route_change.cl") + RouteCard.resource("route_search.cl");
    private static final int LOCAL = 32;
    private static final int ITEMS = Integer.getInteger("pkc.route.cardSearchItems", 16384);
    private static final int EACH = Integer.getInteger("pkc.route.cardSearchEach", 32);
    private static final int LEAST_TURNS = Integer.getInteger("pkc.route.cardSearchTurns", 150);
    private static final int MOST_TURNS = Integer.getInteger("pkc.route.cardSearchMostTurns", 1200);
    private static final int MOST_FINDS = 8192;
    private static final int PLACES = 1 << 16;
    private static final int PLACE = 34;
    private static final int JOB = 8;
    private static final int BASE = 64;
    private static final int NEARS = 4;
    private static final double NEAR = 1.2D;
    private static final int MOST_WORLDS = 16;
    private static final int EXPLORES = 0;
    private static final int EVOLVES = 1;
    private static final int REPAIRS = 2;

    private final RouteCard card;
    private final CardFinds finds;
    private final RouteCard.Kernel kernel;
    private final cl_mem places;
    private final cl_mem soonest;
    private final cl_mem counts;
    private final int items;
    private double[] rects;
    private final Map<FastWorld, CardWorld> worlds = new LinkedHashMap<FastWorld, CardWorld>();
    private int[] area;
    private cl_mem tops;
    private cl_mem topAt;
    private cl_mem topIn;
    private long seed;

    CardSearch(RouteCard card, double share) {
        this.card = card;
        items = Math.max(LOCAL, (int) (ITEMS * share) / LOCAL * LOCAL);
        finds = new CardFinds(card, MOST_FINDS);
        kernel = card.kernel(TEXT, "searches");
        places = card.buffer(4L * PLACE * PLACES, null);
        card.fill(places, 0, 4L * PLACE * PLACES);
        soonest = card.buffer(4L, Pointer.to(new int[1]));
        counts = card.buffer(4L, Pointer.to(new int[1]));
    }

    void seed(long next) {
        seed = next;
    }

    void ends() {
        for (cl_mem one : new cl_mem[]{places, soonest, counts, tops, topAt, topIn}) if (one != null) card.release(one);
        for (CardWorld one : worlds.values()) one.release(card);
        finds.ends();
    }

    int jobs() {
        return items / EACH;
    }

    long ticks() {
        int[] out = new int[1];
        card.read(counts, 4L, Pointer.to(out));
        return 64L * out[0];
    }

    List<WildCard.Find> plays(WildGround ground) {
        List<WildGround.Job> jobs = new ArrayList<WildGround.Job>(ground.jobs);
        jobs.sort((a, b) -> Integer.compare(mode(a), mode(b)));
        if (rects != ground.tops) begins(ground);
        CardWorld world = world(ground);
        int n = jobs.size();
        int[] rows = new int[JOB * n];
        int[] keys = new int[BASE * n];
        float[] yaws = new float[BASE * n];
        double[] states = new double[CardCheck.FIELDS * n];
        float[] faced = new float[n];
        int[] bits = new int[n];
        int[] levels = new int[n];
        for (int i = 0; i < n; i++) {
            WildGround.Job job = jobs.get(i);
            FastPlayer p = job.from.player;
            CardCheck.put(p, ground.world.rules(), states, i, n);
            faced[i] = p.yaw;
            bits[i] = CardCheck.bits(p, ground.world.rules());
            levels[i] = p.speed | p.slowness << 8 | p.jumpBoost << 16;
            int before = job.from.keys.length - 1;
            int[] row = {job.from.tick, job.keys.length, mode(job), job.top, before < 0 ? -1 : job.from.keys[before], before < 0 ? 0 : Float.floatToIntBits(job.from.yaws[before]), 0, 0};
            System.arraycopy(row, 0, rows, JOB * i, JOB);
            System.arraycopy(job.keys, 0, keys, BASE * i, job.keys.length);
            System.arraycopy(job.yaws, 0, yaws, BASE * i, job.yaws.length);
        }
        area[5] = ground.most;
        int[] marks = new int[NEARS * ground.worst.length];
        for (int i = 0; i < marks.length; i++) marks[i] = Float.floatToIntBits(ground.worst[i / NEARS]);
        double[] edges = {ground.low[0], ground.high[0], ground.low[1], ground.high[1], ground.low[2], ground.high[2],
                ground.goal.min.x, ground.goal.max.x, ground.goal.min.y, ground.goal.max.y, ground.goal.min.z, ground.goal.max.z};
        cl_mem[] in = {holds(states), holds(faced), holds(bits), holds(levels)};
        cl_mem[] asks = {holds(rows), holds(keys), holds(yaws), holds(area), holds(edges), tops, topAt, topIn, holds(marks), places, soonest, counts};
        int turns = card.turns(kernel, LEAST_TURNS, MOST_TURNS);
        card.arg(card.again(kernel), world.parts);
        finds.arg(kernel);
        card.arg(kernel, in);
        card.arg(kernel, n);
        card.arg(kernel, asks);
        card.arg(kernel, ++seed);
        card.arg(kernel, turns);
        card.launch(kernel, items, LOCAL, turns, LEAST_TURNS);
        for (cl_mem one : in) card.release(one);
        for (cl_mem one : asks) if (one != tops && one != topAt && one != topIn && one != places && one != soonest && one != counts) card.release(one);
        List<WildCard.Find> out = new ArrayList<WildCard.Find>();
        for (WildCard.Find find : CardFinds.read(finds.takes(), false)) out.add(new WildCard.Find(ground.jobs.indexOf(jobs.get(find.window)), find.keys, find.yaws, find.off));
        return out;
    }

    private static int mode(WildGround.Job job) {
        return job.top >= 0 ? REPAIRS : job.keys.length > 0 ? EVOLVES : EXPLORES;
    }

    private CardWorld world(WildGround ground) {
        CardWorld known = worlds.remove(ground.world);
        if (known == null && worlds.size() == MOST_WORLDS) worlds.remove(worlds.keySet().iterator().next()).release(card);
        if (known == null) known = packs(ground);
        worlds.put(ground.world, known);
        return known;
    }

    private CardWorld packs(WildGround ground) {
        FastWorld w = ground.world;
        CardWorld.Box box = new CardWorld.Box(Math.max(w.minX(), floor(ground.low[0]) - 3), Math.max(w.minY(), floor(ground.low[1]) - 5), Math.max(w.minZ(), floor(ground.low[2]) - 3),
                Math.min(w.maxX(), floor(ground.high[0]) + 3), Math.min(w.maxY(), floor(ground.high[1]) + 5), Math.min(w.maxZ(), floor(ground.high[2]) + 3));
        return new CardWorld(card, w, box);
    }

    private void begins(WildGround ground) {
        int lowX = floor(ground.low[0]);
        int lowZ = floor(ground.low[2]);
        int wide = floor(ground.high[0]) - lowX + 1;
        int deep = floor(ground.high[2]) - lowZ + 1;
        area = new int[]{lowX, lowZ, wide, deep, PLACES, 0};
        int count = ground.tops.length / WildGround.TOP;
        List<List<Integer>> in = new ArrayList<List<Integer>>();
        for (int i = 0; i < wide * deep; i++) in.add(new ArrayList<Integer>());
        Integer[] order = new Integer[count];
        for (int i = 0; i < count; i++) order[i] = i;
        Arrays.sort(order, (a, b) -> Double.compare(ground.tops[WildGround.TOP * b + 4], ground.tops[WildGround.TOP * a + 4]));
        int all = 0;
        for (int top : order) {
            double[] rect = Arrays.copyOfRange(ground.tops, WildGround.TOP * top, WildGround.TOP * top + 4);
            for (int x = Math.max(0, floor(rect[0] - NEAR) - lowX); x <= Math.min(wide - 1, floor(rect[1] + NEAR) - lowX); x++) {
                for (int z = Math.max(0, floor(rect[2] - NEAR) - lowZ); z <= Math.min(deep - 1, floor(rect[3] + NEAR) - lowZ); z++) {
                    in.get(x * deep + z).add(top);
                    all++;
                }
            }
        }
        int[] at = new int[wide * deep + 1];
        int[] flat = new int[Math.max(1, all)];
        for (int i = 0; i < wide * deep; i++) {
            at[i + 1] = at[i];
            for (int top : in.get(i)) flat[at[i + 1]++] = top;
        }
        tops = holds(ground.tops);
        topAt = holds(at);
        topIn = holds(flat);
        rects = ground.tops;
    }

    private static int floor(double at) {
        return (int) Math.floor(at);
    }

    private cl_mem holds(int[] all) {
        return card.buffer(4L * all.length, Pointer.to(all));
    }

    private cl_mem holds(float[] all) {
        return card.buffer(4L * all.length, Pointer.to(all));
    }

    private cl_mem holds(double[] all) {
        return card.buffer(8L * all.length, Pointer.to(all));
    }
}
