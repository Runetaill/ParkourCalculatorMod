package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class RouteRuns implements WildCard {

    private static final int ITEMS = Integer.getInteger("pkc.route.cardItems", 32768);
    private static final int LOCAL = Integer.getInteger("pkc.route.cardLocal", 32);
    private static final int TURNS = Integer.getInteger("pkc.route.cardTurns", 600);
    private static final int WAY = 60;
    private static final int FIND_INTS = 4 + 2 * WAY;
    private static final int REST_INTS = 8 + WAY + WAY / 4 + 1;
    private static final int MOST_FINDS = 8192;
    private static final int FIELDS = 11;
    private static final int UNSEEN = 0x7f7fffff;

    private final RouteCard card;

    public RouteRuns(MovementRules rules) {
        this(RouteCard.start(rules));
    }

    RouteRuns(RouteCard card) {
        this.card = card;
    }

    @Override
    public boolean plays(Asks asks) {
        return card.offer(new Runs(asks));
    }

    private static final class Runs implements RouteCard.Work {
        private final Asks asks;
        private final List<cl_mem> held = new ArrayList<cl_mem>();
        private WildCourse course;
        private CardWorld world;
        private CardWorld.Box box;
        private RouteCard.Kernel kernel;
        private cl_mem[] file;
        private CardTeams teams;
        private cl_mem who;
        private cl_mem best;
        private cl_mem seen;
        private cl_mem findAt;
        private cl_mem finds;
        private cl_mem ends;
        private cl_mem rest;
        private int items;
        private long seed;

        private Runs(Asks asks) {
            this.asks = asks;
        }

        @Override
        public void open(RouteCard on, double share) {
            course = null;
            world = null;
            held.clear();
            items = Math.max(LOCAL, (int) (ITEMS * share) / LOCAL * LOCAL);
            findAt = on.buffer(4L, null);
            finds = on.buffer(4L * FIND_INTS * MOST_FINDS, null);
            ends = on.buffer(4L * items, null);
            rest = on.buffer(4L * REST_INTS * items, null);
            teams = new CardTeams(items, LOCAL);
            on.write(rest, 4L * items, Pointer.to(new int[items]));
            kernel = on.kernel(RouteCard.resource("route_way.cl") + RouteCard.resource("route_runs.cl"), "runs10");
        }

        @Override
        public boolean round(RouteCard on) {
            WildCourse next = asks.course();
            if (next == null) return false;
            if (next != course) begins(on, next);
            int windows = course.windows.size();
            on.write(findAt, 4L, Pointer.to(new int[1]));
            on.arg(on.again(kernel), file);
            on.arg(kernel, course.states.length);
            on.arg(kernel, findAt, finds);
            on.arg(kernel, MOST_FINDS);
            on.arg(kernel, who, best, seen, ends, rest);
            on.arg(kernel, items);
            on.arg(kernel, windows);
            on.arg(kernel, ++seed);
            on.arg(kernel, TURNS);
            on.launch(kernel, items, LOCAL);
            tells(on);
            return true;
        }

        private void begins(RouteCard on, WildCourse next) {
            CardWorld.Box around = CardWorld.Box.around(next.world, Arrays.asList(next.states));
            if (world == null || !box.holds(around)) {
                if (world != null) world.release(on);
                box = around;
                world = new CardWorld(on, next.world, box);
            }
            course = next;
            for (cl_mem one : held) on.release(one);
            held.clear();
            int count = next.windows.size();
            int[] windows = new int[8 * count];
            int[] sizes = new int[count];
            int[] unseen = new int[2 * count];
            for (int i = 0; i < count; i++) {
                WildCourse.Window window = next.windows.get(i);
                windows[8 * i + 1] = window.from;
                windows[8 * i + 2] = window.to;
                sizes[i] = window.to - window.from;
                unseen[2 * i] = UNSEEN;
            }
            int n = next.states.length;
            double[] states = new double[FIELDS * n];
            float[] faced = new float[n];
            int[] bits = new int[n];
            int[] levels = new int[n];
            for (int i = 0; i < n; i++) {
                FastPlayer p = next.states[i];
                CardCheck.put(p, states, i, n);
                faced[i] = p.yaw;
                bits[i] = CardCheck.bits(p);
                levels[i] = p.speed | p.slowness << 8 | p.jumpBoost << 16;
            }
            int[] route = Arrays.copyOf(box.dims(), 16);
            route[8] = next.keys.length;
            file = new cl_mem[]{
                    holds(on, 64L * count, Pointer.to(next.goals())), holds(on, 64L, Pointer.to(route)), holds(on, 32L * count, Pointer.to(windows)),
                    world.parts[3], world.parts[4], world.parts[5], world.parts[6], world.parts[7], world.parts[1], world.parts[2], world.parts[8], world.parts[9],
                    holds(on, 8L * FIELDS * n, Pointer.to(states)), holds(on, 4L * n, Pointer.to(faced)), holds(on, 4L * n, Pointer.to(bits)), holds(on, 4L * n, Pointer.to(levels)),
                    holds(on, 4L * n, Pointer.to(Arrays.copyOf(next.keys, n))), holds(on, 4L * n, Pointer.to(Arrays.copyOf(next.yaws, n)))};
            best = holds(on, 4L * count, Pointer.to(sizes));
            seen = holds(on, 8L * count, Pointer.to(unseen));
            who = holds(on, 4L * items, Pointer.to(shares(on, next, sizes, states, faced, bits)));
        }

        private int[] shares(RouteCard on, WildCourse next, int[] sizes, double[] states, float[] faced, int[] bits) {
            int n = next.states.length;
            List<LongBuffer> windows = new ArrayList<LongBuffer>();
            for (WildCourse.Window window : next.windows) {
                long[] key = new long[2 * FIELDS + 3];
                for (int f = 0; f < FIELDS; f++) {
                    key[2 * f] = Double.doubleToLongBits(states[f * n + window.from]);
                    key[2 * f + 1] = Double.doubleToLongBits(states[f * n + window.to]);
                }
                key[2 * FIELDS] = window.to - window.from;
                key[2 * FIELDS + 1] = (long) Float.floatToIntBits(faced[window.from]) << 32 | bits[window.from] & 0xFFFFFFFFL;
                key[2 * FIELDS + 2] = bits[window.to];
                windows.add(LongBuffer.wrap(key));
            }
            int[] out = teams.shares(windows, sizes);
            int[] ticks = new int[items];
            on.read(rest, 4L * items, Pointer.to(ticks));
            for (int i = 0; i < items; i++) if (!teams.stays(i)) ticks[i] = 0;
            on.write(rest, 4L * items, Pointer.to(ticks));
            return out;
        }

        private cl_mem holds(RouteCard on, long size, Pointer data) {
            cl_mem one = on.buffer(size, data);
            held.add(one);
            return one;
        }

        private void tells(RouteCard on) {
            int[] at = new int[1];
            on.read(findAt, 4L, Pointer.to(at));
            int count = Math.min(at[0], MOST_FINDS);
            if (count == 0) return;
            int[] all = new int[FIND_INTS * count];
            on.read(finds, 4L * all.length, Pointer.to(all));
            List<Find> out = new ArrayList<Find>();
            for (int i = 0; i < count; i++) {
                int from = FIND_INTS * i;
                int[] keys = Arrays.copyOfRange(all, from + 4, from + 4 + all[from + 1]);
                float[] yaws = new float[keys.length];
                for (int t = 0; t < yaws.length; t++) yaws[t] = Float.intBitsToFloat(all[from + 4 + WAY + t]);
                out.add(new Find(all[from], keys, yaws, Float.intBitsToFloat(all[from + 2])));
            }
            asks.finds(course, out);
        }
    }
}
