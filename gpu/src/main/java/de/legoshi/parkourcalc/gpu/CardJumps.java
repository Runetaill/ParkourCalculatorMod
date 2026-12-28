package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.util.Arrays;
import java.util.List;

final class CardJumps {

    static final String TEXT = CardStates.TEXT + RouteCard.resource("route_jumps.cl");
    private static final int LANES = 32;
    private static final int ANSWER_INTS = 8 + CardStates.FLIGHT_INTS;
    private static final int LANE_INTS = 2 * ANSWER_INTS + CardStates.FLIGHT_INTS;
    private static final int ROW_INTS = 1 + 2 * CardStates.MOST_TICKS;
    private static final int MOST_ASKS = 8192;
    private static final int NEVER = 1 << 20;

    static final class Ask {
        final int[] starts;
        final double[] spot;

        Ask(int[] starts, double minX, double maxX, double minZ, double maxZ, double y, double onX, double onZ) {
            this.starts = starts;
            spot = new double[]{minX, maxX, minZ, maxZ, y, onX, onZ, 0.0D};
        }
    }

    static final class Wish {
        final int turns;
        final float carry;
        final float pace;
        final int late;

        Wish(int turns, float carry, float pace, int late) {
            this.turns = turns;
            this.carry = carry;
            this.pace = pace;
            this.late = late;
        }
    }

    static final class Landing {
        final Ask ask;
        final int start;
        final int ticks;
        final float worth, x, z, motionX, motionZ;
        private final int[] flight;

        private Landing(Ask ask, int[] all, int at) {
            this.ask = ask;
            ticks = all[at];
            worth = Float.intBitsToFloat(all[at + 1]);
            start = all[at + 2];
            x = Float.intBitsToFloat(all[at + 3]);
            z = Float.intBitsToFloat(all[at + 4]);
            motionX = Float.intBitsToFloat(all[at + 5]);
            motionZ = Float.intBitsToFloat(all[at + 6]);
            flight = Arrays.copyOfRange(all, at + 8, at + ANSWER_INTS);
        }
    }

    static final class Answer {
        final Landing first;
        final Landing best;

        private Answer(Landing first, Landing best) {
            this.first = first;
            this.best = best;
        }
    }

    static final class Rows {
        final int[] keys;
        final float[] yaws;

        Rows(int[] keys, float[] yaws) {
            this.keys = keys;
            this.yaws = yaws;
        }
    }

    private final RouteCard card;
    private final CardStates states;
    private final RouteCard.Kernel plays;
    private final RouteCard.Kernel picks;
    private final RouteCard.Kernel rows;
    private final cl_mem lanes;
    private final cl_mem answers;
    private final int mostAsks;
    private FastWorld world;
    private CardWorld blocks;
    private long seed;

    CardJumps(RouteCard card, int mostStates, double share) {
        this.card = card;
        states = new CardStates(card, TEXT, mostStates);
        mostAsks = Math.max(1, (int) (MOST_ASKS * share));
        lanes = card.buffer(4L * LANE_INTS * LANES * mostAsks, null);
        answers = card.buffer(8L * ANSWER_INTS * mostAsks, null);
        plays = card.kernel(TEXT, "jump_play");
        picks = card.kernel(TEXT, "jump_pick");
        rows = card.kernel(TEXT, "jump_rows");
    }

    void plays(FastWorld next, CardWorld.Box part) {
        if (blocks != null) blocks.release(card);
        world = next;
        blocks = new CardWorld(card, next, part);
    }

    void holds(List<FastPlayer> players, int[] places) {
        states.puts(players, world.rules(), places);
    }

    Answer[] answers(List<Ask> asks, Wish wish) {
        Answer[] out = new Answer[asks.size()];
        for (int from = 0; from < out.length && !card.isOver(); from += mostAsks) {
            answers(asks.subList(from, Math.min(out.length, from + mostAsks)), wish, out, from);
        }
        return out;
    }

    private void answers(List<Ask> asks, Wish wish, Answer[] out, int at) {
        int n = asks.size();
        int[] parts = new int[2 * n];
        int heads = 0;
        for (int i = 0; i < n; i++) {
            parts[2 * i] = heads;
            parts[2 * i + 1] = asks.get(i).starts.length;
            heads += parts[2 * i + 1];
        }
        int[] all = new int[Math.max(1, heads)];
        for (int i = 0; i < n; i++) System.arraycopy(asks.get(i).starts, 0, all, parts[2 * i], parts[2 * i + 1]);
        cl_mem[] from = {card.buffer(4L * all.length, Pointer.to(all)), card.buffer(8L * n, Pointer.to(parts)), card.buffer(64L * n, Pointer.to(spots(asks)))};
        card.arg(card.again(plays), blocks.parts);
        states.arg(plays);
        card.arg(plays, from);
        card.arg(plays, lanes);
        card.arg(plays, wish.turns);
        card.arg(plays, ++seed);
        card.arg(plays, wish.carry);
        card.arg(plays, wish.pace);
        card.arg(plays, wish.late);
        card.launch(plays, (long) LANES * n, LANES);
        card.arg(card.again(picks), lanes, answers);
        card.launch(picks, n, 1);
        int[] got = new int[2 * ANSWER_INTS * n];
        card.read(answers, 4L * got.length, Pointer.to(got));
        for (cl_mem one : from) card.release(one);
        for (int i = 0; i < n; i++) out[at + i] = new Answer(landing(asks.get(i), got, 2 * i), landing(asks.get(i), got, 2 * i + 1));
    }

    Rows[] rows(List<Landing> landings) {
        int n = landings.size();
        Rows[] out = new Rows[n];
        if (n == 0) return out;
        int[] got = new int[ROW_INTS * n];
        cl_mem to = card.buffer(4L * got.length, null);
        again(landings, null, to);
        card.read(to, 4L * got.length, Pointer.to(got));
        card.release(to);
        for (int i = 0; i < n; i++) {
            int own = ROW_INTS * i, ticks = landings.get(i).ticks;
            if (got[own] == 0) continue;
            float[] yaws = new float[ticks];
            for (int t = 0; t < ticks; t++) yaws[t] = Float.intBitsToFloat(got[own + 1 + CardStates.MOST_TICKS + t]);
            out[i] = new Rows(Arrays.copyOfRange(got, own + 1, own + 1 + ticks), yaws);
        }
        return out;
    }

    void holdsEnds(List<Landing> landings, int[] places) {
        if (landings.isEmpty()) return;
        cl_mem none = card.buffer(4L, null);
        again(landings, places, none);
        card.release(none);
    }

    private void again(List<Landing> landings, int[] places, cl_mem to) {
        int n = landings.size(), size = 4 + CardStates.FLIGHT_INTS;
        int[] flights = new int[size * n];
        Ask[] asks = new Ask[n];
        for (int i = 0; i < n; i++) {
            Landing one = landings.get(i);
            asks[i] = one.ask;
            flights[size * i] = i;
            flights[size * i + 1] = one.ticks;
            flights[size * i + 2] = places == null ? -1 : places[i];
            flights[size * i + 3] = places == null ? 1 : 0;
            System.arraycopy(one.flight, 0, flights, size * i + 4, one.flight.length);
        }
        cl_mem[] from = {card.buffer(64L * n, Pointer.to(spots(Arrays.asList(asks)))), card.buffer(4L * flights.length, Pointer.to(flights))};
        card.arg(card.again(rows), blocks.parts);
        states.arg(rows);
        card.arg(rows, from);
        card.arg(rows, to);
        card.launch(rows, n, 1);
        for (cl_mem one : from) card.release(one);
    }

    private static double[] spots(List<Ask> asks) {
        double[] out = new double[8 * asks.size()];
        for (int i = 0; i < asks.size(); i++) System.arraycopy(asks.get(i).spot, 0, out, 8 * i, 8);
        return out;
    }

    private static Landing landing(Ask ask, int[] all, int which) {
        int at = ANSWER_INTS * which;
        return all[at] == NEVER ? null : new Landing(ask, all, at);
    }
}
