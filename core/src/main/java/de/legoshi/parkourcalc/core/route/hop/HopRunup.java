package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

public final class HopRunup {

    public static final int NEVER = 40;
    static final double LONGEST = 5.0;
    private static final double PLACE = 0.05;
    private static final double SPEED = 0.02;
    private static final double LENGTH = 0.25;
    private static final double SAME = 1.0e-9;
    private static final double SPARE = 0.15;
    static final double FASTEST = 0.5;
    private static final int FAST = 16;
    private static final int OVER = 11;
    static final double PAST = 8 * PLACE;
    private static final int HOP = 12;
    private static final int MOST_LOW = 6;
    private static final int ROWS = 1 << 8;
    private static final int WIDE = 256;
    private static final int UNDER = 64;
    private static final double GRIP = 0.6 * MovementRules.AIR_DRAG;
    private static final double[][] TURNS = {{1.0, 1.0}, {0.0, 0.0}, {-1.0, -1.0}, {1.0, -1.0}, {-1.0, 1.0}};
    private static final ThreadLocal<int[][]> OPEN = ThreadLocal.withInitial(() -> new int[NEVER + 1][]);
    private static volatile Floors[] all = {};

    private final int places;
    private final int fast;
    private final int speeds;
    private final int[] from;
    private final int[] starts;
    private final int[] costs;
    private final Map<Long, byte[]> tables = new ConcurrentHashMap<Long, byte[]>();
    private final AtomicReferenceArray<byte[]> soonest;
    private final Row[] rows = new Row[ROWS];

    private HopRunup(double length, double run, int low) {
        int[] hops = low == 0 ? new int[]{HOP} : new int[]{low, HOP};
        this.fast = fast(run);
        this.speeds = 2 * fast + 1;
        this.soonest = new AtomicReferenceArray<byte[]>(speeds);
        this.places = (int) Math.round(length / PLACE) + 1 + OVER;
        int most = places * speeds * (3 + 3 * TURNS.length * hops.length);
        int[] to = new int[most];
        int[] by = new int[most];
        int[] cost = new int[most];
        int count = 0;
        for (int state = OVER * speeds; state < places * speeds; state++) {
            double q = (OVER - state / speeds) * PLACE;
            double w = (state % speeds - fast) * SPEED;
            for (int u = -1; u <= 1; u++) {
                double v = w + u * run;
                count = add(to, by, cost, count, state, q + v, v * GRIP, 1);
                double leap = w + u * (run + MovementRules.SPRINT_JUMP_PUSH);
                for (int hop : hops) {
                    for (double[] turn : TURNS) {
                        double at = q + leap;
                        double before = at;
                        double speed = leap * GRIP;
                        for (int i = 1; i < hop; i++) {
                            speed += turn[2 * i / hop] * MovementRules.SPRINT_AIR_PUSH;
                            before = at;
                            at += speed;
                            speed *= MovementRules.AIR_DRAG;
                        }
                        count = before > 0.0 ? count : add(to, by, cost, count, state, at, speed, hop);
                    }
                }
            }
        }
        starts = new int[places * speeds + 1];
        from = new int[count];
        costs = new int[count];
        for (int i = 0; i < count; i++) {
            starts[to[i] + 1]++;
        }
        for (int i = 0; i < places * speeds; i++) {
            starts[i + 1] += starts[i];
        }
        int[] next = starts.clone();
        for (int i = 0; i < count; i++) {
            int slot = next[to[i]]++;
            from[slot] = by[i];
            costs[slot] = cost[i];
        }
    }

    private int add(int[] to, int[] by, int[] cost, int count, int state, double q, double w, int ticks) {
        long place = Math.round(-q / PLACE) + OVER;
        if (place < 0 || place >= places) {
            return count;
        }
        to[count] = (int) place * speeds + speed(w);
        by[count] = state;
        cost[count] = ticks;
        return count + 1;
    }

    private int speed(double w) {
        return (int) Math.max(0, Math.min(speeds - 1, Math.round(w / SPEED) + fast));
    }

    private static int round(double value) {
        double up = value + 0.5;
        int out = (int) up;
        return up < out ? out - 1 : out;
    }

    private static int fast(double run) {
        return (int) Math.ceil(FAST * HopTree.scale(run));
    }

    static int low(double room, double jump) {
        double y = 0.0;
        double vy = jump;
        int ticks = 0;
        do {
            y += vy;
            vy = y > room ? 0.0 : vy;
            y = Math.min(y, room);
            vy = (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            ticks++;
        } while (y > 0.0 && ticks < MOST_LOW - 1);
        return ticks;
    }

    static double pace(int hop, double run) {
        double w = 0.0;
        double way = 0.0;
        for (int round = 0; round < NEVER; round++) {
            way = w + run + MovementRules.SPRINT_JUMP_PUSH;
            w = way * GRIP;
            for (int i = 1; i < hop; i++) {
                w += MovementRules.SPRINT_AIR_PUSH;
                way += w;
                w *= MovementRules.AIR_DRAG;
            }
        }
        return way / hop;
    }

    static Floors floors(double run) {
        for (Floors known : all) {
            if (known.run == run) {
                return known;
            }
        }
        return added(run);
    }

    private static synchronized Floors added(double run) {
        for (Floors known : all) {
            if (known.run == run) {
                return known;
            }
        }
        Floors[] more = Arrays.copyOf(all, all.length + 1);
        more[all.length] = new Floors(run);
        all = more;
        return more[more.length - 1];
    }

    private static final class Row {
        private final double lead;
        private final int most;
        private final byte[] ticks = new byte[WIDE];

        private Row(double lead, int most) {
            this.lead = lead;
            this.most = most;
        }
    }

    static final class Floors {
        private final double run;
        private final int fast;
        private final AtomicReferenceArray<HopRunup> known = new AtomicReferenceArray<HopRunup>(MOST_LOW * ((int) (LONGEST / LENGTH) + 1));

        private Floors(double run) {
            this.run = run;
            this.fast = fast(run);
        }

        int speed(double w) {
            return Math.max(0, Math.min(2 * fast, round(w / SPEED) + fast));
        }

        HopRunup on(double length, int low) {
            int steps = (int) Math.ceil(Math.max(LENGTH, Math.min(LONGEST, length)) / LENGTH);
            int place = MOST_LOW * steps + low;
            if (known.get(place) == null) {
                known.compareAndSet(place, null, new HopRunup(steps * LENGTH, run, low));
            }
            return known.get(place);
        }
    }

    byte[] ticks(double lead, double need) {
        int needs = needs(need);
        byte[] known = tables.get(key(lead, needs));
        return known != null ? known : tables.computeIfAbsent(key(lead, needs), k -> spread(lead, needs * PLACE));
    }

    private static int needs(double need) {
        return (int) Math.floor((need - SPARE) / PLACE);
    }

    private static long key(double lead, int needs) {
        return Math.round(lead * 1000.0) << 20 | needs + (1 << 19);
    }

    private static void room(int[][] open, int ticks, int most) {
        if (open[ticks] == null || open[ticks].length < most) {
            open[ticks] = new int[most];
        }
    }

    private byte[] spread(double lead, double need) {
        byte[] out = new byte[places * speeds];
        Arrays.fill(out, (byte) NEVER);
        int[][] open = OPEN.get();
        int[] counts = new int[NEVER + 1];
        room(open, 0, out.length);
        for (int state = 0; state < out.length; state++) {
            if ((OVER - state / speeds) * PLACE + lead * (state % speeds - fast) * SPEED >= need) {
                out[state] = 0;
                open[0][counts[0]++] = state;
            }
        }
        for (int t = 0; t < NEVER; t++) {
            for (int i = 0; i < counts[t]; i++) {
                int state = open[t][i];
                for (int k = starts[state]; k < starts[state + 1] && out[state] == t; k++) {
                    int sum = t + costs[k];
                    if (sum < out[from[k]]) {
                        out[from[k]] = (byte) sum;
                        room(open, sum, out.length);
                        open[sum][counts[sum]++] = from[k];
                    }
                }
            }
        }
        for (int state = out.length - 1 - speeds; state >= 0; state--) {
            out[state] = (byte) Math.min(out[state], out[state + speeds]);
        }
        for (int state = 0; state < out.length; state++) {
            out[state] = state % speeds > 0 ? (byte) Math.min(out[state], out[state - 1]) : out[state];
        }
        return out;
    }

    static int least(double length, double lead, double need, double most, double run, int low) {
        HopRunup floor = floors(run).on(length, low);
        return floor.least(lead, needs(need), floor.speed(most));
    }

    private int least(double lead, int needs, int most) {
        int at = needs + UNDER;
        if (at < 0 || at >= WIDE) {
            return least(lead, needs * PLACE, most);
        }
        byte[] known = row(lead, most).ticks;
        if (known[at] == 0) {
            known[at] = (byte) (1 + least(lead, needs * PLACE, most));
        }
        return known[at] - 1;
    }

    private Row row(double lead, int most) {
        long mix = (Double.doubleToRawLongBits(lead) + most) * 0x9E3779B97F4A7C15L;
        int at = (int) (mix >>> 56);
        Row known = rows[at];
        if (known == null || known.lead != lead || known.most != most) {
            known = new Row(lead, most);
            rows[at] = known;
        }
        return known;
    }

    private int least(double lead, double need, int most) {
        byte[] soonest = this.soonest.get(most);
        if (soonest == null) {
            this.soonest.set(most, soonest = soonest(most));
        }
        int out = NEVER;
        for (int speed = 0; speed < speeds && out > 0; speed++) {
            int place = Math.min(places - 1, (int) Math.floor(OVER - (need - lead * (speed - fast) * SPEED) / PLACE + SAME));
            out = place < 0 ? out : Math.min(out, soonest[place * speeds + speed]);
        }
        return out;
    }

    private byte[] soonest(int most) {
        byte[] out = new byte[places * speeds];
        Arrays.fill(out, (byte) NEVER);
        for (int state = 0; state < out.length; state++) {
            double carried = Math.max(0, state % speeds - fast) * SPEED / MovementRules.AIR_DRAG;
            out[state] = (byte) (state % speeds <= most && (OVER - state / speeds) * PLACE <= carried + SAME ? 0 : NEVER);
        }
        for (int t = 1; t < NEVER; t++) {
            for (int state = 0; state < out.length; state++) {
                for (int k = starts[state]; k < starts[state + 1] && out[state] > t; k++) {
                    out[state] = (byte) (out[from[k]] + costs[k] == t ? t : out[state]);
                }
            }
        }
        for (int state = speeds; state < out.length; state++) {
            out[state] = (byte) Math.min(out[state], out[state - speeds]);
        }
        return out;
    }

    int at(byte[] ticks, double q, double w) {
        return at(ticks, q, speed(w));
    }

    int at(byte[] ticks, double q, int speed) {
        int place = Math.max(0, round(-q / PLACE) + OVER);
        return place < places ? ticks[place * speeds + speed] : ticks[(places - 1) * speeds + speed] + (int) ((place - places + 1) * PLACE / 0.35);
    }
}
