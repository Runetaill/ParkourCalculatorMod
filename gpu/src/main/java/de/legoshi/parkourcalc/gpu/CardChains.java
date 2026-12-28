package de.legoshi.parkourcalc.gpu;

import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.nio.LongBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

final class CardChains {

    static final String TEXT = CardFinds.TEXT + RouteCard.resource("route_starts.cl") + RouteCard.resource("route_change.cl") + RouteCard.resource("route_runs.cl");
    private static final int ITEMS = Integer.getInteger("pkc.route.cardItems", 32768);
    private static final int LOCAL = Integer.getInteger("pkc.route.cardLocal", 32);
    private static final int LEAST_TURNS = 64;
    private static final int MOST_TURNS = 600;
    private static final long NANOS = 1_000_000L * Integer.getInteger("pkc.route.cardChainMs", 60);
    private static final int REST_INTS = 8 + CardFinds.WAY + CardFinds.WAY / 4 + 1;
    private static final int MOST_FINDS = 8192;
    private static final int[] NONE = {0x7f7fffff, 0};

    private final Map<LongBuffer, int[]> marksOf = new HashMap<LongBuffer, int[]>();
    private final RouteCard card;
    private final CardCourse course;
    private final CardTeams teams;
    private final CardFinds finds;
    private final RouteCard.Kernel plays;
    private final RouteCard.Kernel starts;
    private final cl_mem ends;
    private final int items;
    private cl_mem rest;
    private cl_mem next;
    private cl_mem who;
    private cl_mem best;
    private cl_mem seen;
    private int[][] itemsOf;
    private int[] given;
    private long seed;

    CardChains(RouteCard card, CardCourse course, double share) {
        this.card = card;
        this.course = course;
        items = Math.max(LOCAL, (int) (ITEMS * share) / LOCAL * LOCAL);
        teams = new CardTeams(items, LOCAL);
        finds = new CardFinds(card, MOST_FINDS);
        ends = card.buffer(4L * items, null);
        rest = card.buffer(4L * REST_INTS * items, null);
        next = card.buffer(4L * REST_INTS * items, null);
        card.write(rest, 4L * items, Pointer.to(new int[items]));
        plays = card.kernel(TEXT, "runs10");
        starts = card.kernel(TEXT, "starts_from");
    }

    void ends() {
        if (seen == null) return;
        int[] marks = new int[2 * course.sizes.length];
        card.read(seen, 4L * marks.length, Pointer.to(marks));
        marksOf.clear();
        for (int i = 0; i < course.sizes.length; i++) marksOf.put(course.windows.get(i), new int[]{marks[2 * i], marks[2 * i + 1]});
    }

    private int[] kept(int count) {
        int[] out = new int[2 * count];
        for (int i = 0; i < count; i++) {
            int[] marks = marksOf.getOrDefault(course.windows.get(i), NONE);
            out[2 * i] = marks[0];
            out[2 * i + 1] = marks[1];
        }
        return out;
    }

    void begins() {
        int count = course.sizes.length;
        best = course.holds(4L * count, Pointer.to(course.sizes));
        seen = course.holds(8L * count, Pointer.to(kept(count)));
        int[] window = teams.shares(course.windows, course.sizes);
        who = course.holds(4L * items, Pointer.to(window));
        int[] ticks = new int[items];
        card.read(rest, 4L * items, Pointer.to(ticks));
        int[] many = new int[count];
        for (int i = 0; i < items; i++) {
            if (!teams.stays(i)) ticks[i] = 0;
            many[window[i]]++;
        }
        card.write(rest, 4L * items, Pointer.to(ticks));
        itemsOf = new int[count][];
        for (int i = 0; i < count; i++) itemsOf[i] = new int[many[i]];
        for (int i = items - 1; i >= 0; i--) itemsOf[window[i]][--many[window[i]]] = i;
        given = new int[count];
    }

    void startsFrom(int[] ways) {
        int[] out = new int[ways.length];
        int to = 0;
        for (int at = 0; at < ways.length; at += CardFinds.INTS) {
            int window = ways[at];
            int[] own = itemsOf[window];
            if (own.length == 0 || ways[at + 1] >= course.sizes[window]) continue;
            System.arraycopy(ways, at, out, to, CardFinds.INTS);
            out[to + 3] = own[given[window]++ % own.length];
            to += CardFinds.INTS;
        }
        if (to == 0) return;
        cl_mem from = card.buffer(4L * to, Pointer.to(Arrays.copyOf(out, to)));
        card.arg(card.again(starts), from, rest);
        card.arg(starts, items);
        card.launch(starts, to / CardFinds.INTS, 1);
        card.release(from);
    }

    int[] plays() {
        int least = Math.max(LEAST_TURNS, Arrays.stream(course.sizes).max().orElse(0));
        long until = System.nanoTime() + NANOS;
        do {
            int turns = card.turns(plays, least, MOST_TURNS);
            course.arg(card.again(plays));
            finds.arg(plays);
            card.arg(plays, who, best, seen, ends, rest, next);
            card.arg(plays, items);
            card.arg(plays, course.sizes.length);
            card.arg(plays, ++seed);
            card.arg(plays, turns);
            card.launch(plays, items, LOCAL, turns, least);
            cl_mem before = rest;
            rest = next;
            next = before;
        } while (System.nanoTime() < until && !card.isOver());
        return finds.takes();
    }
}
