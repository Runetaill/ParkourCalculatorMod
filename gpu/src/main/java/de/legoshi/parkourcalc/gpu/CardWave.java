package de.legoshi.parkourcalc.gpu;

import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CardWave {

    private static final int WIDTH = Integer.getInteger("pkc.route.cardWidth", 1024);
    private static final int EACH = 8;
    private static final int WINDOWS = Integer.getInteger("pkc.route.cardWindows", 96);
    private static final int LOCAL = 32;
    private static final int KEEPERS = 256;
    private static final int ENDS = 64;
    private static final int GROUPS = 64;
    private static final int BINS = 64;
    private static final int LONGEST = 60;
    private static final int EMPTY = -1;
    private static final int MOST_ROUNDS = 4;
    static final String TEXT = "#define W " + WIDTH + "\n#define K " + EACH + "\n" + CardFinds.TEXT + RouteCard.resource("route_wave.cl");

    private final RouteCard card;
    private final CardCourse course;
    private final int most;
    private final long states;
    private final cl_mem[][] own = new cl_mem[2][];
    private final cl_mem slots;
    private final cl_mem count;
    private final cl_mem table;
    private final cl_mem ends;
    private final cl_mem nears;
    private final cl_mem log;
    private final cl_mem rows;
    private final CardFinds finds;
    private final CardFinds misses;
    private final RouteCard.Kernel starts;
    private final RouteCard.Kernel expands;
    private final RouteCard.Kernel keeps;
    private final RouteCard.Kernel ways;
    private Map<LongBuffer, Integer> rounds = new HashMap<LongBuffer, Integer>();
    private int launch;

    int[] landed;
    int[] missed;

    CardWave(RouteCard card, CardCourse course, double share) {
        this.card = card;
        this.course = course;
        most = Math.max(1, (int) (WINDOWS * share));
        states = (long) most * WIDTH;
        for (int i = 0; i < 2; i++) {
            own[i] = new cl_mem[]{card.buffer(8L * CardCheck.FIELDS * states, null), card.buffer(4L * states, null), card.buffer(4L * states, null), card.buffer(4L * states, null), card.buffer(8L * states, null)};
        }
        slots = card.buffer(32L * most, null);
        count = card.buffer(4L * most, null);
        table = card.buffer(32L * states, null);
        ends = card.buffer(8L * ENDS * most, null);
        nears = card.buffer(8L * ENDS * most, null);
        log = card.buffer(4L * states * LONGEST, null);
        rows = card.buffer(states * LONGEST, null);
        finds = new CardFinds(card, ENDS * most);
        misses = new CardFinds(card, ENDS * most);
        card.fill(table, EMPTY, 32L * states);
        starts = card.kernel(TEXT, "w12_start");
        expands = card.kernel(TEXT, "w12_expand");
        keeps = card.kernel(TEXT, "w12_keep");
        ways = card.kernel(TEXT, "w12_ways");
    }

    boolean plays() {
        List<Integer> next = next();
        if (next.isEmpty()) return false;
        int[] flat = new int[8 * next.size()];
        for (int i = 0; i < next.size(); i++) {
            int window = next.get(i);
            flat[8 * i] = window;
            flat[8 * i + 2] = course.of.windows.get(window).from;
            flat[8 * i + 3] = course.sizes[window];
            flat[8 * i + 4] = course.sizes[window] - 1;
        }
        card.write(slots, 4L * flat.length, Pointer.to(flat));
        card.fill(ends, EMPTY, 8L * ENDS * most);
        card.fill(nears, EMPTY, 8L * ENDS * most);
        launch++;
        int active = next.size();
        begins(starts, 0);
        card.arg(starts, own[0]);
        card.arg(starts, count);
        card.arg(starts, states);
        card.launch(starts, active, 1);
        for (int t = 0; t < flat[4]; t++) {
            while (flat[8 * (active - 1) + 4] <= t) active--;
            begins(expands, t);
            card.arg(expands, own[t & 1]);
            card.arg(expands, count);
            card.arg(expands, states);
            card.arg(expands, table, ends, nears);
            card.launch(expands, (long) active * WIDTH, LOCAL);
            begins(keeps, t);
            card.arg(keeps, own[t & 1]);
            card.arg(keeps, count);
            card.arg(keeps, states);
            card.arg(keeps, table, log, rows);
            card.arg(keeps, own[1 - (t & 1)]);
            card.local(keeps, 4L * GROUPS);
            card.local(keeps, 4L * (GROUPS * BINS + 2));
            card.local(keeps, 4L * (GROUPS + 1));
            card.launch(keeps, (long) active * KEEPERS, KEEPERS);
        }
        landed = reads(ends, 0, finds, next.size());
        missed = reads(nears, 1, misses, next.size());
        return true;
    }

    private int[] reads(cl_mem from, int kind, CardFinds to, int windows) {
        begins(ways, 0);
        card.arg(ways, states);
        card.arg(ways, log, rows, from);
        card.arg(ways, kind);
        to.arg(ways);
        card.launch(ways, (long) ENDS * windows, 1);
        return to.takes();
    }

    private void begins(RouteCard.Kernel kernel, int t) {
        course.arg(card.again(kernel));
        card.arg(kernel, slots);
        card.arg(kernel, t);
        card.arg(kernel, launch);
    }

    private List<Integer> next() {
        Map<LongBuffer, Integer> still = new HashMap<LongBuffer, Integer>();
        List<Integer> all = new ArrayList<Integer>();
        for (int i = 0; i < course.windows.size(); i++) {
            LongBuffer key = course.windows.get(i);
            if (still.containsKey(key)) continue;
            still.put(key, rounds.getOrDefault(key, 0));
            if (course.sizes[i] > 1 && course.sizes[i] <= LONGEST && still.get(key) < MOST_ROUNDS) all.add(i);
        }
        rounds = still;
        all.sort(Comparator.comparingInt((Integer i) -> still.get(course.windows.get(i))).thenComparingInt(i -> course.sizes[i]));
        List<Integer> out = new ArrayList<Integer>(all.subList(0, Math.min(most, all.size())));
        for (int i : out) still.merge(course.windows.get(i), 1, Integer::sum);
        out.sort(Comparator.comparingInt(i -> -course.sizes[i]));
        return out;
    }
}
