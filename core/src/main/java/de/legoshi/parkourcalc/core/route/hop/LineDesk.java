package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;

final class LineDesk {

    static final int MOST = 420;
    private static final double NONE = LineShape.NONE;
    private static final double FAR = 1.0e29;
    private static final double TINY = 1.0e-5;
    private static final double LEAST = 1.0e-4;
    private static final double PRESSED = 2.0e-5;
    private static final double INSIDE = 0.97;
    private static final double WARM = 0.95;
    private static final double COOL = 0.03;
    private static final double ROOM = 0.02;
    private static final double ROUND = 1.0e-7;
    private static final double START = 0.1;
    private static final double CENTRED = 0.9;
    private static final double CALM = 0.1;
    private static final double ROUGH = 0.5;
    private static final double SURE = 2.0e-3;
    private static final double SAME = 1.0e-6;
    private static final double ROUGHLY = 0.05;
    private static final double ROUGHEST = 1.0e-3;
    private static final double CLOSER = 0.004;
    private static final double LADDER = MovementRules.LADDER_SPEED;
    private static final int MODES = 4 * (MOST + 1);
    private static final int CAPPED = 2;
    private static final int STILL = 3;
    private static final int STILLED = 6;
    private static final double DIAGONAL = 1.4143;
    private static final double NEAR = 0.05;
    private static final double HALF = 0.45;
    private static final double STILLER = 6.0;
    private static final double GUIDED = 2.0e-5;
    private static final double FELT = 0.02;
    private static final int FREED = 3;
    private static final int MORE_FREED = 12;
    private static final int STEPS = 15;
    private static final int CHOICES = 256;
    private static final int LONGEST = 32;
    private static final int WIDER = 32;
    private static final int TOO_WIDE = 3;
    private static final int BRANCH_BYTES = 50;
    private static final int MOST_SPARE_BYTES = 400_000;
    private static final int MOST_RESTING = 64;
    private static final BlockingQueue<LineDesk> RESTING = new ArrayBlockingQueue<LineDesk>(MOST_RESTING);
    private static final int SLOTS = 8;
    private static final int SHORE = 6;
    private static final int GAINS = 10;

    static final class Fit {
        final double miss;
        final double[] limits;
        final double[] inputs;
        final byte[] modes;
        private final double[] spots;
        private final double[] steps;
        private final double[] moves;
        private final double[] stops;

        private Fit(double miss, double[] limits, double[] inputs, byte[] modes) {
            this.miss = miss;
            this.limits = limits;
            this.inputs = inputs;
            this.modes = modes;
            spots = new double[inputs.length];
            steps = new double[inputs.length];
            moves = new double[inputs.length];
            stops = new double[inputs.length];
        }

        double saves(int i, int side, double wall) {
            int at = 2 * i + side / 2;
            return side % 2 == 0 == steps[at] < 0.0 && steps[at] != 0.0 ? moves[at] * (wall - spots[at]) + stops[at] : 0.0;
        }
    }

    private static final class Choice {
        private double[][] rects;
        private int from;
        private int count;
        private boolean place;
        private final int[] kinds = new int[LONGEST];
        private final double[] cost = new double[CHOICES];
        private final int[] code = new int[CHOICES];
        private int open;

        private void offers(double sum, int what) {
            if (sum >= FAR) {
                return;
            }
            int at = open;
            while (at > 0 && sum < cost[at - 1]) {
                at--;
            }
            if (at >= CHOICES) {
                return;
            }
            open = Math.min(CHOICES, open + 1);
            for (int i = open - 1; i > at; i--) {
                cost[i] = cost[i - 1];
                code[i] = code[i - 1];
            }
            cost[at] = sum;
            code[at] = what;
        }
    }

    private final double[] limit = new double[4 * (MOST + 1)];
    private final double[] room = new double[SLOTS * (MOST + 1)];
    private final double[] force = new double[SLOTS * (MOST + 1)];
    private final double[] pull = new double[SLOTS * (MOST + 1)];
    private final double[] gain = new double[GAINS * MOST];
    private final double[] bestLimit = new double[4 * (MOST + 1)];
    private final double[] bestForce = new double[4 * (MOST + 1)];
    private final double[] held = new double[4 * (MOST + 1)];
    private final double[] bestX = new double[MOST];
    private final double[] bestZ = new double[MOST];
    private final byte[] mode = new byte[2 * MOST];
    private final byte[] bestMode = new byte[2 * MOST];
    private final double[] ux = new double[MOST + 1];
    private final double[] uz = new double[MOST + 1];
    private final double[] inner = new double[MOST];
    private final double[] round = new double[MOST];
    private final double[] bend = new double[MOST];
    private final double[] turnX = new double[MOST];
    private final double[] turnZ = new double[MOST];
    private final double[] worth = new double[2 * MOST + 2];
    private final double[] rest = new double[2 * MOST + 2];
    private final double[] atX = new double[MOST + 1];
    private final double[] atZ = new double[MOST + 1];
    private final int[] hit = new int[MOST + 1];
    private final Choice choice = new Choice();
    private final List<Branch> open = new ArrayList<Branch>();
    private final List<Branch> spare = new ArrayList<Branch>();
    private int wide;
    private LineShape shape;
    private double[][] guide;
    private int[] node;
    private int ticks;
    private double margin;
    private double lid;
    private double gap;
    private double bound;
    private double share;
    private double rise;
    private double longest;
    private double weights;
    private double shrinks;
    private int taken;
    private boolean refused;
    private long steps;

    static LineDesk takes() {
        LineDesk out = RESTING.poll();
        return out == null ? new LineDesk() : out;
    }

    void rests() {
        shape = null;
        guide = null;
        node = null;
        choice.rects = null;
        RESTING.offer(this);
    }

    static Fit fits(LineShape line, int[] shift, Fit from, double[][] spots, double slack, int most) {
        LineDesk desk = takes();
        try {
            return desk.fit(line, shift, from, spots, slack, most);
        } finally {
            desk.rests();
        }
    }

    long steps() {
        return steps;
    }

    int spare() {
        return spare.size() + open.size();
    }

    private void widens() {
        int needs = (ticks + WIDER - 1) / WIDER * WIDER;
        if (needs > wide || wide > TOO_WIDE * needs) {
            wide = needs;
            spare.clear();
            open.clear();
        }
    }

    private void clears() {
        spare.addAll(open);
        open.clear();
        int most = MOST_SPARE_BYTES / (BRANCH_BYTES * wide);
        if (spare.size() > most) {
            spare.subList(most, spare.size()).clear();
        }
        spare.forEach(branch -> branch.rects = null);
    }

    Fit fit(LineShape line, int[] shift, Fit from, double[][] spots, double slack, int most) {
        guide = spots;
        ticks = line.ticks(shift);
        if (ticks < 1 || ticks > MOST) {
            return null;
        }
        widens();
        try {
            return fit(line, shift, from, slack, steps + most);
        } finally {
            clears();
        }
    }

    private Fit fit(LineShape line, int[] shift, Fit from, double slack, long until) {
        shape = line;
        node = line.nodes(shift, ticks);
        begins(from);
        Fit out = search(from != null, slack, until);
        if (out == null && from != null && steps < until) {
            begins(null);
            out = search(false, slack, until);
        }
        for (int nth = 0; from != null && out != null && out.miss > 0.0 && nth < FREED && steps < until && frees(nth, true); nth++) {
            Fit other = search(true, closer(out), until);
            for (int more = 0; other == null && refused && more < MORE_FREED && steps < until && frees(0, false); more++) {
                other = search(true, closer(out), until);
            }
            if (other != null) {
                out = other;
                nth = -1;
            }
        }
        return out == null ? null : stills(out, until);
    }

    private Fit stills(Fit out, long until) {
        for (int nth = 0; out.miss > 0.0 && out.miss < NEAR && nth < STILLED && steps < until && still(nth); nth++) {
            Fit other = search(true, INSIDE * out.miss, until);
            if (other != null) {
                out = other;
                nth = -1;
            }
        }
        return out;
    }

    private void restores() {
        System.arraycopy(bestLimit, 0, limit, 0, 4 * ticks + 4);
        System.arraycopy(bestMode, 0, mode, 0, 2 * ticks);
        System.arraycopy(bestX, 0, ux, 0, ticks);
        System.arraycopy(bestZ, 0, uz, 0, ticks);
    }

    private boolean still(int nth) {
        restores();
        if (!solve(true, NONE, false)) {
            return false;
        }
        bound();
        double below = NONE;
        for (int round = 0; ; round++) {
            double most = 0.0;
            int at = -1;
            for (int axis = 0; axis < 2; axis++) {
                double v = shape.speed[axis];
                for (int i = 0; i < ticks; i++) {
                    int k = node[i + 1];
                    if (isPinned(axis, i + 1)) {
                        v = 0.0;
                        continue;
                    }
                    double by = v + shape.flow[axis][k] + shape.push[k] * (axis == 0 ? ux[i] : uz[i]);
                    v = (Math.abs(mode[2 * i + axis]) == CAPPED ? Math.signum(mode[2 * i + axis]) * LADDER : by) * drag(i, axis);
                    double way = -Math.signum(worth[2 * i + axis]);
                    double gain = Math.abs(worth[2 * i + axis]) * (1.0 - Math.abs(v - way * LineShape.STILL) / (STILLER * LineShape.STILL));
                    if (mode[2 * i + axis] == 0 && !shape.climbs[k] && shape.drag[k] > 0.0 && i + 1 < ticks && gain > most && gain < below) {
                        most = gain;
                        at = way > 0.0 ? 2 * i + axis : -2 * i - axis - 1;
                    }
                }
            }
            if (most == 0.0) {
                return false;
            }
            below = most;
            if (round == nth) {
                mode[at < 0 ? -at - 1 : at] = (byte) (at < 0 ? -STILL : STILL);
                return true;
            }
        }
    }

    private static double closer(Fit out) {
        return Math.max(START * out.miss, out.miss - Math.max(CLOSER, START * out.miss));
    }

    private Fit search(boolean warm, double slack, long until) {
        double cut = slack;
        Fit out = null;
        boolean hot = warm;
        double regret = 0.0;
        boolean first = true;
        spare.addAll(open);
        open.clear();
        while (true) {
            boolean back = !solve(hot, cut, true);
            refused = back && first && out == null;
            first = false;
            hot = true;
            while (!back) {
                if (climbs()) {
                    back = !solve(true, cut, true);
                    continue;
                }
                int needs = hits(choice);
                if (needs == 0) {
                    if (-margin < (out == null ? cut : out.miss)) {
                        out = kept();
                    }
                    if (margin >= 0.0) {
                        return out;
                    }
                    if (!isSettled(SAME, SURE) && steps < until) {
                        taken = 0;
                        back = !goes(cut, false);
                        continue;
                    }
                    cut = out == null ? cut : closer(out);
                    back = true;
                } else if (needs < 0) {
                    back = true;
                } else {
                    Branch branch = spare.isEmpty() ? new Branch() : spare.remove(spare.size() - 1);
                    branch.keeps(regret);
                    if (branch.next < branch.codes.length) {
                        open.add(branch);
                    }
                    takes(choice, 0);
                }
                break;
            }
            if (back) {
                Branch best = null;
                for (int i = open.size() - 1; i >= 0; i--) {
                    Branch one = open.get(i);
                    if (one.bound < -cut) {
                        spare.add(one);
                        open.set(i, open.get(open.size() - 1));
                        open.remove(open.size() - 1);
                    } else if (best == null || one.key() < best.key()) {
                        best = one;
                    }
                }
                if (best == null) {
                    return out;
                }
                regret = best.key();
                best.goes();
                if (best.next == best.codes.length) {
                    open.remove(best);
                    spare.add(best);
                }
            }
            if (steps >= until) {
                return out;
            }
        }
    }

    private final class Branch {
        private final double[] limits = new double[4 * (wide + 1)];
        private final byte[] modes = new byte[2 * wide];
        private final double[] x = new double[wide];
        private final double[] z = new double[wide];
        private double[] costs;
        private int[] codes;
        private int[] kinds;
        private double[][] rects;
        private int from;
        private int count;
        private boolean place;
        private int next;
        private double regret;
        private double bound;

        private void keeps(double before) {
            System.arraycopy(limit, 0, limits, 0, 4 * ticks + 4);
            System.arraycopy(mode, 0, modes, 0, 2 * ticks);
            System.arraycopy(ux, 0, x, 0, ticks);
            System.arraycopy(uz, 0, z, 0, ticks);
            costs = Arrays.copyOf(choice.cost, choice.open);
            codes = Arrays.copyOf(choice.code, choice.open);
            kinds = Arrays.copyOf(choice.kinds, choice.count);
            rects = choice.rects;
            from = choice.from;
            count = choice.count;
            place = choice.place;
            next = 1;
            regret = before;
            bound = LineDesk.this.bound;
        }

        private double key() {
            return regret + costs[next] - costs[0];
        }

        private void goes() {
            System.arraycopy(limits, 0, limit, 0, 4 * ticks + 4);
            System.arraycopy(modes, 0, mode, 0, 2 * ticks);
            System.arraycopy(x, 0, ux, 0, ticks);
            System.arraycopy(z, 0, uz, 0, ticks);
            choice.rects = rects;
            choice.from = from;
            choice.count = count;
            choice.place = place;
            System.arraycopy(kinds, 0, choice.kinds, 0, kinds.length);
            choice.code[0] = codes[next++];
            takes(choice, 0);
        }
    }

    private boolean frees(int nth, boolean best) {
        if (best) {
            System.arraycopy(bestLimit, 0, limit, 0, 4 * ticks + 4);
            System.arraycopy(bestForce, 0, held, 0, 4 * ticks + 4);
            System.arraycopy(bestMode, 0, mode, 0, 2 * ticks);
            System.arraycopy(bestX, 0, ux, 0, ticks);
            System.arraycopy(bestZ, 0, uz, 0, ticks);
        } else {
            holds(held);
        }
        double all = Arrays.stream(held, 4, 4 * ticks + 4).sum();
        double below = NONE;
        for (int round = 0; round <= nth; round++) {
            double most = 0.0;
            int first = -1;
            int last = -1;
            for (int side = 0; side < 4; side++) {
                for (int i = 1; i <= ticks; i++) {
                    double sum = 0.0;
                    int from = i;
                    while (i <= ticks && isWall(i, side) && limit[4 * i + side] == limit[4 * from + side]) {
                        sum += held[4 * i + side];
                        i++;
                    }
                    if (sum > most && sum < below) {
                        most = sum;
                        first = 4 * from + side;
                        last = 4 * (i - 1) + side;
                    }
                }
            }
            if (first < 0 || most < FELT * all) {
                return false;
            }
            below = most;
            for (int at = first; round == nth && at <= last; at += 4) {
                limit[at] = hull(at / 4, at % 4);
            }
        }
        return true;
    }

    private void holds(double[] out) {
        for (int i = 0; i <= ticks; i++) {
            for (int side = 0; side < 4; side++) {
                out[4 * i + side] = isSet(limit[4 * i + side]) ? force[SLOTS * i + side] : 0.0;
            }
        }
    }

    private boolean isWall(int i, int side) {
        double by = limit[4 * i + side];
        return isSet(by) && !isPinned(side / 2, i) && by != hull(i, side);
    }

    private double hull(int i, int side) {
        double into = shape.into[4 * node[i] + side];
        double over = i < ticks ? shape.over[4 * node[i + 1] + side] : side % 2 == 0 ? -NONE : NONE;
        return side % 2 == 0 ? Math.max(into, over) : Math.min(into, over);
    }

    void tells(HopTail tail) {
        HopNode end = tail.end();
        HopSides sides = null;
        double[] from = {tail.start.posX, tail.start.posZ};
        int count = end.before.tick;
        double[] inputs = new double[2 * count];
        for (int i = 1; i <= ticks; i++) {
            for (int side = 0; side < 4; side++) {
                double by = bestLimit[4 * i + side];
                double was = side % 2 == 0 ? shape.into[4 * node[i] + side] - by : by - shape.into[4 * node[i] + side];
                sides = isSet(by) && was < 0.0 ? new HopSides(sides, i, side ^ 1, by + from[side / 2]) : sides;
            }
        }
        System.arraycopy(bestX, 0, inputs, 0, count);
        System.arraycopy(bestZ, 0, inputs, count, count);
        end.before.sides = sides;
        end.before.inputs = inputs;
        end.before.stills = stills();
    }

    private byte[] stills() {
        byte[] out = null;
        for (int i = 0; i < 2 * ticks; i++) {
            if (Math.abs(bestMode[i]) == STILL) {
                out = out == null ? new byte[2 * ticks] : out;
                out[i] = (byte) Integer.signum(bestMode[i]);
            }
        }
        return out;
    }

    private void begins(Fit from) {
        for (int i = 0; i <= ticks; i++) {
            int k = node[i];
            int next = i < ticks ? node[i + 1] : -1;
            ux[i] = from == null || next < 0 ? 0.0 : from.inputs[2 * next];
            uz[i] = from == null || next < 0 ? 0.0 : from.inputs[2 * next + 1];
            for (int axis = 0; axis < 2; axis++) {
                if (next >= 0) {
                    mode[2 * i + axis] = from == null ? 0 : from.modes[2 * next + axis];
                }
                double low = -NONE;
                double high = NONE;
                if (i > 0 && !isPinned(axis, i)) {
                    low = shape.into[4 * k + 2 * axis];
                    high = shape.into[4 * k + 2 * axis + 1];
                    if (next >= 0) {
                        low = Math.max(low, shape.over[4 * next + 2 * axis]);
                        high = Math.min(high, shape.over[4 * next + 2 * axis + 1]);
                    }
                    if (from != null) {
                        double least = Math.max(low, from.limits[4 * k + 2 * axis]);
                        double most = Math.min(high, from.limits[4 * k + 2 * axis + 1]);
                        if (most - least > LEAST) {
                            low = least;
                            high = most;
                        }
                    }
                }
                limit[4 * i + 2 * axis] = low;
                limit[4 * i + 2 * axis + 1] = high;
            }
        }
    }

    private Fit kept() {
        System.arraycopy(limit, 0, bestLimit, 0, 4 * ticks + 4);
        System.arraycopy(mode, 0, bestMode, 0, 2 * ticks);
        System.arraycopy(ux, 0, bestX, 0, ticks);
        System.arraycopy(uz, 0, bestZ, 0, ticks);
        holds(bestForce);
        double[] limits = new double[4 * shape.size];
        double[] inputs = new double[2 * shape.size];
        byte[] modes = new byte[2 * shape.size];
        for (int i = 0; i < limits.length; i++) {
            limits[i] = i % 2 == 0 ? -NONE : NONE;
        }
        for (int i = 0; i <= ticks; i++) {
            int k = node[i];
            boolean again = i > 0 && node[i - 1] == k;
            for (int side = 0; side < 4; side++) {
                double by = limit[4 * i + side];
                limits[4 * k + side] = !again ? by : side % 2 == 0 ? Math.min(limits[4 * k + side], by) : Math.max(limits[4 * k + side], by);
            }
            if (i < ticks) {
                modes[2 * node[i + 1]] = mode[2 * i];
                modes[2 * node[i + 1] + 1] = mode[2 * i + 1];
                inputs[2 * node[i + 1]] = ux[i];
                inputs[2 * node[i + 1] + 1] = uz[i];
                for (int skipped = k + 1; skipped < node[i + 1]; skipped++) {
                    inputs[2 * skipped] = ux[i];
                    inputs[2 * skipped + 1] = uz[i];
                }
            }
        }
        Fit out = new Fit(-margin, limits, inputs, modes);
        prices(out);
        return out;
    }

    private void prices(Fit out) {
        walks();
        bound();
        for (int i = 0; i <= ticks; i++) {
            for (int axis = 0; axis < 2; axis++) {
                double[] at = axis == 0 ? atX : atZ;
                int k = 2 * node[i] + axis;
                out.spots[k] = at[i];
                if (i > 0 && weights > 0.0) {
                    int before = 2 * i - 2 + axis;
                    out.steps[k] = at[i] - at[i - 1];
                    out.moves[k] = rest[before] / weights;
                    out.stops[k] = -worth[before] * out.steps[k] * drag(i - 1, axis) / weights;
                }
            }
        }
    }

    private boolean isPinned(int axis, int i) {
        double pin = shape.pin[axis][node[i]];
        return pin == pin;
    }

    private static boolean isSet(double limit) {
        return limit < FAR && limit > -FAR;
    }

    private boolean isSettled(double same, double sure) {
        return Math.min(bound, ROOM) - margin < Math.max(same, sure * Math.abs(margin));
    }

    private boolean solve(boolean hot, double cut, boolean rough) {
        for (int i = 0; i < ticks; i++) {
            ux[i] = hot ? WARM * ux[i] : 0.0;
            uz[i] = hot ? WARM * uz[i] : 0.0;
        }
        double least = Math.min(ROOM, rooms());
        double mu = START;
        margin = least - 1.0;
        if (hot) {
            margin = least - COOL;
            double all = 1.0 / (ROOM - margin);
            for (int i = 0; i <= ticks; i++) {
                for (int slot = 0; slot < SLOTS; slot++) {
                    all += isUsed(i, slot) ? 1.0 / (room[SLOTS * i + slot] - margin) : 0.0;
                }
            }
            mu = 1.0 / all;
        }
        for (int i = 0; i <= ticks; i++) {
            for (int slot = 0; slot < SLOTS; slot++) {
                if (isUsed(i, slot)) {
                    force[SLOTS * i + slot] = mu / (room[SLOTS * i + slot] - margin);
                }
            }
            if (i < ticks) {
                inner[i] = 1.0 / Math.max(ROUND, 1.0 - ux[i] * ux[i] - uz[i] * uz[i]);
                round[i] = mu * inner[i];
            }
        }
        lid = mu / (ROOM - margin);
        gap = mu;
        bound = NONE;
        share = CALM;
        taken = 0;
        return goes(cut, rough);
    }

    private boolean goes(double cut, boolean rough) {
        while (true) {
            double mu = share * gap;
            back(mu);
            double moved = forward(mu);
            steps++;
            taken++;
            if (moved != moved) {
                return false;
            }
            share = moved > CENTRED ? CALM : ROUGH;
            if (margin >= 0.0) {
                return true;
            }
            bound = Math.min(bound, bound());
            if (bound < -cut) {
                return false;
            }
            if (taken >= STEPS || (rough ? isSettled(ROUGHEST, ROUGHLY) : isSettled(SAME, SURE))) {
                return true;
            }
        }
    }

    private boolean isUsed(int i, int slot) {
        if (slot < 4) {
            return isSet(limit[4 * i + slot]);
        }
        if (slot >= SHORE) {
            return i > 0 && isSet(shape.shore[2 * node[i] + slot - SHORE]);
        }
        return i < ticks && (mode[2 * i + slot - 4] != 0 || isPinned(slot - 4, i + 1));
    }

    private double rooms() {
        double least = NONE;
        double x = 0.0;
        double z = 0.0;
        double vx = shape.speed[0];
        double vz = shape.speed[1];
        for (int i = 0; i <= ticks; i++) {
            int at = SLOTS * i;
            for (int side = 0; side < 4; side++) {
                double by = limit[4 * i + side];
                if (isSet(by)) {
                    double left = side < 2 ? x - by : z - by;
                    room[at + side] = side % 2 == 0 ? left : -left;
                    least = Math.min(least, room[at + side]);
                }
            }
            for (int slot = SHORE; slot < SLOTS; slot++) {
                if (isUsed(i, slot)) {
                    double left = (shape.along[node[i]] == 0 ? x + vx : z + vz) - shape.shore[2 * node[i] + slot - SHORE];
                    room[at + slot] = slot == SHORE ? left : -left;
                    least = Math.min(least, room[at + slot]);
                }
            }
            if (i == ticks) {
                break;
            }
            int k = node[i + 1];
            double bx = vx + shape.flow[0][k] + shape.push[k] * ux[i];
            double bz = vz + shape.flow[1][k] + shape.push[k] * uz[i];
            double px = shape.pin[0][k];
            double pz = shape.pin[1][k];
            if (px == px) {
                room[at + 4] = shape.toward[0][k] * (x + bx - px) - PRESSED;
                least = Math.min(least, room[at + 4]);
                x = px;
                vx = 0.0;
            } else {
                double on = climbs(at + 4, mode[2 * i + 0], bx, k);
                least = mode[2 * i + 0] == 0 ? least : Math.min(least, room[at + 4]);
                x += on;
                vx = on * drag(i, 0);
            }
            if (pz == pz) {
                room[at + 5] = shape.toward[1][k] * (z + bz - pz) - PRESSED;
                least = Math.min(least, room[at + 5]);
                z = pz;
                vz = 0.0;
            } else {
                double on = climbs(at + 5, mode[2 * i + 1], bz, k);
                least = mode[2 * i + 1] == 0 ? least : Math.min(least, room[at + 5]);
                z += on;
                vz = on * drag(i, 1);
            }
        }
        return least;
    }

    private double climbs(int at, int how, double by, int k) {
        if (how == 0) {
            return by;
        }
        double way = Math.signum(how);
        boolean capped = Math.abs(how) == CAPPED;
        room[at] = capped ? way * by - LADDER : most(how, k) - way * by;
        return capped ? way * LADDER : by;
    }

    private double most(int how, int k) {
        return Math.abs(how) == STILL ? (LineShape.STILL - TINY) / shape.drag[k] : LADDER;
    }

    private double drag(int i, int axis) {
        return Math.abs(mode[2 * i + axis]) == STILL ? 0.0 : shape.drag[node[i + 1]];
    }

    private boolean climbs() {
        boolean out = false;
        for (int axis = 0; axis < 2; axis++) {
            double v = shape.speed[axis];
            for (int i = 0; i < ticks; i++) {
                int k = node[i + 1];
                if (isPinned(axis, i + 1)) {
                    v = 0.0;
                    continue;
                }
                double by = v + shape.flow[axis][k] + shape.push[k] * (axis == 0 ? ux[i] : uz[i]);
                int how = mode[2 * i + axis];
                if (shape.climbs[k] && Math.abs(how) != CAPPED && Math.abs(by) > LADDER + TINY) {
                    boolean capped = how != 0 || Math.abs(v) - shape.push[k] > LADDER;
                    mode[2 * i + axis] = (byte) (Math.signum(by) * (capped ? CAPPED : 1));
                    out = true;
                }
                v = (shape.climbs[k] ? Math.max(-LADDER, Math.min(LADDER, by)) : by) * drag(i, axis);
            }
        }
        return out;
    }

    private void back(double mu) {
        double xx = 0.0, xz = 0.0, xa = 0.0, xb = 0.0, xm = 0.0, zz = 0.0, za = 0.0, zb = 0.0, zm = 0.0;
        double aa = 0.0, ab = 0.0, am = 0.0, bb = 0.0, bm = 0.0, mm = lid / (ROOM - margin);
        double qx = 0.0, qz = 0.0, qa = 0.0, qb = 0.0, qm = mu / (ROOM - margin) - 1.0;
        for (int i = ticks; i >= 0; i--) {
            double huu = 0.0, huw = 0.0, hww = 0.0, ru = 0.0, rw = 0.0, uxx = 0.0, uxz = 0.0, uxa = 0.0, uxb = 0.0, uxm = 0.0, uzx = 0.0, uzz = 0.0, uza = 0.0, uzb = 0.0, uzm = 0.0;
            int at = SLOTS * i;
            if (i < ticks) {
                int k = node[i + 1];
                double e = drag(i, 0);
                double f = drag(i, 1);
                double c = shape.push[k];
                boolean px = isPinned(0, i + 1);
                boolean pz = isPinned(1, i + 1);
                double nxa = xx + e * xa;
                double nzb = zz + f * zb;
                aa = nxa + e * (xa + e * aa);
                bb = nzb + f * (zb + f * bb);
                double nza = xz + e * za;
                double nxb = xz + f * xb;
                ab = nxb + e * (za + f * ab);
                am = xm + e * am;
                bm = zm + f * bm;
                qa = qx + e * qa;
                qb = qz + f * qb;
                xa = nxa;
                za = nza;
                xb = nxb;
                zb = nzb;
                if (Math.abs(mode[2 * i]) == CAPPED) {
                    xa = za = ab = aa = am = qa = 0.0;
                }
                if (Math.abs(mode[2 * i + 1]) == CAPPED) {
                    zb = xb = ab = bb = bm = qb = 0.0;
                }
                if (px) {
                    xa = za = ab = aa = am = qa = xx = xz = xm = qx = xb = 0.0;
                }
                if (pz) {
                    zb = xb = ab = bb = bm = qb = zz = xz = zm = qz = za = 0.0;
                }
                uxx = c * xa;
                uxz = c * za;
                uxa = c * aa;
                uxb = c * ab;
                uxm = c * am;
                uzx = c * xb;
                uzz = c * zb;
                uza = uxb;
                uzb = c * bb;
                uzm = c * bm;
                double x = ux[i];
                double z = uz[i];
                double t = inner[i];
                double g = 2.0 * mu * t;
                double r2 = 2.0 * round[i];
                double h = 2.0 * r2 * t;
                huu = c * uxa + r2 + h * x * x;
                huw = c * uxb + h * x * z;
                hww = c * uzb + r2 + h * z * z;
                ru = c * qa + g * x;
                rw = c * qb + g * z;
                if (px) {
                    double s = shape.toward[0][k];
                    double r = 1.0 / (room[at + 4] - margin);
                    double g1 = mu * r * s;
                    double h1 = force[at + 4] * r;
                    double n = -h1 * s;
                    mm += h1;
                    qm += mu * r;
                    xx += h1;
                    xa += h1;
                    aa += h1;
                    xm += n;
                    am += n;
                    qx -= g1;
                    qa -= g1;
                    uxx += h1 * c;
                    uxa += h1 * c;
                    uxm += n * c;
                    huu += h1 * c * c;
                    ru -= g1 * c;
                }
                if (pz) {
                    double s = shape.toward[1][k];
                    double r = 1.0 / (room[at + 5] - margin);
                    double g1 = mu * r * s;
                    double h1 = force[at + 5] * r;
                    double n = -h1 * s;
                    mm += h1;
                    qm += mu * r;
                    zz += h1;
                    zb += h1;
                    bb += h1;
                    zm += n;
                    bm += n;
                    qz -= g1;
                    qb -= g1;
                    uzz += h1 * c;
                    uzb += h1 * c;
                    uzm += n * c;
                    hww += h1 * c * c;
                    rw -= g1 * c;
                }
            }
            if (i < ticks && mode[2 * i] != 0) {
                double c = shape.push[node[i + 1]];
                double s = Math.abs(mode[2 * i]) == CAPPED ? Math.signum(mode[2 * i]) : -Math.signum(mode[2 * i]);
                double r = 1.0 / (room[at + 4] - margin);
                double g1 = mu * r * s;
                double h1 = force[at + 4] * r;
                mm += h1;
                qm += mu * r;
                aa += h1;
                am -= h1 * s;
                qa -= g1;
                uxa += h1 * c;
                uxm -= h1 * s * c;
                huu += h1 * c * c;
                ru -= g1 * c;
            }
            if (i < ticks && mode[2 * i + 1] != 0) {
                double c = shape.push[node[i + 1]];
                double s = Math.abs(mode[2 * i + 1]) == CAPPED ? Math.signum(mode[2 * i + 1]) : -Math.signum(mode[2 * i + 1]);
                double r = 1.0 / (room[at + 5] - margin);
                double g1 = mu * r * s;
                double h1 = force[at + 5] * r;
                mm += h1;
                qm += mu * r;
                bb += h1;
                bm -= h1 * s;
                qb -= g1;
                uzb += h1 * c;
                uzm -= h1 * s * c;
                hww += h1 * c * c;
                rw -= g1 * c;
            }
            for (int side = 0; side < 4; side++) {
                if (!isSet(limit[4 * i + side])) {
                    continue;
                }
                double sign = side % 2 == 0 ? 1.0 : -1.0;
                double r = 1.0 / (room[at + side] - margin);
                double g = mu * r;
                double h = force[at + side] * r;
                mm += h;
                qm += g;
                if (side < 2) {
                    xx += h;
                    xm -= h * sign;
                    qx -= g * sign;
                } else {
                    zz += h;
                    zm -= h * sign;
                    qz -= g * sign;
                }
            }
            for (int slot = SHORE; slot < SLOTS; slot++) {
                if (!isUsed(i, slot)) {
                    continue;
                }
                double sign = slot == SHORE ? 1.0 : -1.0;
                double r = 1.0 / (room[at + slot] - margin);
                double g = mu * r;
                double h = force[at + slot] * r;
                mm += h;
                qm += g;
                if (shape.along[node[i]] == 0) {
                    xx += h;
                    xa += h;
                    aa += h;
                    xm -= h * sign;
                    am -= h * sign;
                    qx -= g * sign;
                    qa -= g * sign;
                } else {
                    zz += h;
                    zb += h;
                    bb += h;
                    zm -= h * sign;
                    bm -= h * sign;
                    qz -= g * sign;
                    qb -= g * sign;
                }
            }
            if (i == ticks) {
                continue;
            }
            double det = -1.0 / (huu * hww - huw * huw);
            double iu = hww * det;
            double ic = -huw * det;
            double iw = huu * det;
            int to = GAINS * i;
            double k0 = iu * uxx + ic * uzx, k1 = iu * uxz + ic * uzz, k2 = iu * uxa + ic * uza, k3 = iu * uxb + ic * uzb, k4 = iu * uxm + ic * uzm;
            double k5 = ic * uxx + iw * uzx, k6 = ic * uxz + iw * uzz, k7 = ic * uxa + iw * uza, k8 = ic * uxb + iw * uzb, k9 = ic * uxm + iw * uzm;
            double su = iu * ru + ic * rw;
            double sw = ic * ru + iw * rw;
            xx += uxx * k0 + uzx * k5;
            xz += uxx * k1 + uzx * k6;
            xa += uxx * k2 + uzx * k7;
            xb += uxx * k3 + uzx * k8;
            xm += uxx * k4 + uzx * k9;
            zz += uxz * k1 + uzz * k6;
            za += uxz * k2 + uzz * k7;
            zb += uxz * k3 + uzz * k8;
            zm += uxz * k4 + uzz * k9;
            aa += uxa * k2 + uza * k7;
            ab += uxa * k3 + uza * k8;
            am += uxa * k4 + uza * k9;
            bb += uxb * k3 + uzb * k8;
            bm += uxb * k4 + uzb * k9;
            mm += uxm * k4 + uzm * k9;
            qx += uxx * su + uzx * sw;
            qz += uxz * su + uzz * sw;
            qa += uxa * su + uza * sw;
            qb += uxb * su + uzb * sw;
            qm += uxm * su + uzm * sw;
            gain[to] = k0;
            gain[to + 1] = k1;
            gain[to + 2] = k2;
            gain[to + 3] = k3;
            gain[to + 4] = k4;
            gain[to + 5] = k5;
            gain[to + 6] = k6;
            gain[to + 7] = k7;
            gain[to + 8] = k8;
            gain[to + 9] = k9;
            turnX[i] = su;
            turnZ[i] = sw;
        }
        rise = -qm / mm;
    }

    private void pulls(double mu, int at, double along) {
        double by = along - rise;
        double r = 1.0 / (room[at] - margin);
        double f = force[at];
        if (-by * r * longest > 1.0) {
            longest = -1.0 / (by * r);
        }
        double fall = (mu - f * by) * r - f;
        pull[at] = fall;
        shrinks = Math.max(shrinks, -fall / f);
    }

    private double forward(double mu) {
        double x = 0.0;
        double z = 0.0;
        double vx = 0.0;
        double vz = 0.0;
        double sum = rise;
        longest = 1.0 / INSIDE;
        shrinks = INSIDE;
        double over = 1.0 / (ROOM - margin);
        double lids = mu * over - lid + lid * over * rise;
        shrinks = Math.max(shrinks, -lids / lid);
        if (rise * longest > ROOM - margin) {
            longest = (ROOM - margin) / rise;
        }
        for (int i = 0; i <= ticks; i++) {
            int at = SLOTS * i;
            for (int side = 0; side < 4; side++) {
                if (isSet(limit[4 * i + side])) {
                    double along = side < 2 ? x : z;
                    pulls(mu, at + side, side % 2 == 0 ? along : -along);
                }
            }
            for (int slot = SHORE; slot < SLOTS; slot++) {
                if (isUsed(i, slot)) {
                    double along = shape.along[node[i]] == 0 ? x + vx : z + vz;
                    pulls(mu, at + slot, slot == SHORE ? along : -along);
                }
            }
            if (i == ticks) {
                break;
            }
            int k = node[i + 1];
            int by = GAINS * i;
            double tx = turnX[i] + gain[by] * x + gain[by + 1] * z + gain[by + 2] * vx + gain[by + 3] * vz + gain[by + 4] * rise;
            double tz = turnZ[i] + gain[by + 5] * x + gain[by + 6] * z + gain[by + 7] * vx + gain[by + 8] * vz + gain[by + 9] * rise;
            turnX[i] = tx;
            turnZ[i] = tz;
            double tt = tx * tx + tz * tz;
            double ut = ux[i] * tx + uz[i] * tz;
            sum += tt;
            if ((tt * longest + 2.0 * ut) * longest * inner[i] > 1.0) {
                double left = 1.0 / inner[i];
                double root = Math.sqrt(ut * ut + tt * left);
                longest = ut > 0.0 ? left / (ut + root) : (root - ut) / tt;
            }
            bend[i] = (mu + 2.0 * round[i] * ut) * inner[i] - round[i];
            shrinks = Math.max(shrinks, -bend[i] / round[i]);
            double wx = vx + shape.push[k] * tx;
            double wz = vz + shape.push[k] * tz;
            if (isPinned(0, i + 1)) {
                pulls(mu, at + 4, shape.toward[0][k] * (x + wx));
                x = 0.0;
                vx = 0.0;
            } else {
                int how = mode[2 * i + 0];
                if (how != 0) {
                    pulls(mu, at + 4, Math.abs(how) == CAPPED ? Math.signum(how) * wx : -Math.signum(how) * wx);
                }
                wx = Math.abs(how) == CAPPED ? 0.0 : wx;
                x += wx;
                vx = wx * drag(i, 0);
            }
            if (isPinned(1, i + 1)) {
                pulls(mu, at + 5, shape.toward[1][k] * (z + wz));
                z = 0.0;
                vz = 0.0;
            } else {
                int how = mode[2 * i + 1];
                if (how != 0) {
                    pulls(mu, at + 5, Math.abs(how) == CAPPED ? Math.signum(how) * wz : -Math.signum(how) * wz);
                }
                wz = Math.abs(how) == CAPPED ? 0.0 : wz;
                z += wz;
                vz = wz * drag(i, 1);
            }
        }
        double part = Math.min(1.0, INSIDE * longest);
        double less = INSIDE / shrinks;
        if (!(sum + part + less < NONE)) {
            return Double.NaN;
        }
        lid += less * lids;
        margin += part * rise;
        double all = lid * (ROOM - margin);
        int count = ticks + 1;
        for (int i = 0; i < ticks; i++) {
            ux[i] += part * turnX[i];
            uz[i] += part * turnZ[i];
            double left = Math.max(ROUND, 1.0 - ux[i] * ux[i] - uz[i] * uz[i]);
            inner[i] = 1.0 / left;
            round[i] += less * bend[i];
            all += round[i] * left;
        }
        rooms();
        for (int i = 0; i <= ticks; i++) {
            for (int slot = 0; slot < SLOTS; slot++) {
                int at = SLOTS * i + slot;
                if (isUsed(i, slot)) {
                    force[at] += less * pull[at];
                    all += force[at] * (room[at] - margin);
                    count++;
                }
            }
        }
        gap = all / count;
        return Math.min(part, less);
    }

    private double bound() {
        double all = 0.0;
        double sum = 0.0;
        double ax = 0.0;
        double az = 0.0;
        double sx = 0.0;
        double sz = 0.0;
        for (int i = ticks; i >= 0; i--) {
            int at = SLOTS * i;
            if (i < ticks) {
                int k = node[i + 1];
                double c = shape.push[k];
                double px = shape.pin[0][k];
                double pz = shape.pin[1][k];
                worth[2 * i] = sx;
                worth[2 * i + 1] = sz;
                rest[2 * i] = ax;
                rest[2 * i + 1] = az;
                sx = ax + drag(i, 0) * sx;
                sz = az + drag(i, 1) * sz;
                if (px == px) {
                    double by = force[at + 4] * shape.toward[0][k];
                    all += force[at + 4];
                    sum += ax * px - by * px - force[at + 4] * PRESSED;
                    ax = by;
                    sx = by;
                }
                if (pz == pz) {
                    double by = force[at + 5] * shape.toward[1][k];
                    all += force[at + 5];
                    sum += az * pz - by * pz - force[at + 5] * PRESSED;
                    az = by;
                    sz = by;
                }
                if (mode[2 * i] != 0) {
                    double way = Math.signum(mode[2 * i]);
                    boolean capped = Math.abs(mode[2 * i]) == CAPPED;
                    sum += capped ? sx * way * LADDER - force[at + 4] * LADDER : force[at + 4] * most(mode[2 * i], k);
                    sx = capped ? force[at + 4] * way : sx - force[at + 4] * way;
                    all += force[at + 4];
                }
                if (mode[2 * i + 1] != 0) {
                    double way = Math.signum(mode[2 * i + 1]);
                    boolean capped = Math.abs(mode[2 * i + 1]) == CAPPED;
                    sum += capped ? sz * way * LADDER - force[at + 5] * LADDER : force[at + 5] * most(mode[2 * i + 1], k);
                    sz = capped ? force[at + 5] * way : sz - force[at + 5] * way;
                    all += force[at + 5];
                }
                sum += c * Math.sqrt(sx * sx + sz * sz) + sx * shape.flow[0][k] + sz * shape.flow[1][k];
            }
            for (int side = 0; side < 4; side++) {
                double by = limit[4 * i + side];
                if (isSet(by)) {
                    double f = force[at + side];
                    double sign = side % 2 == 0 ? 1.0 : -1.0;
                    all += f;
                    sum -= f * sign * by;
                    if (side < 2) {
                        ax += f * sign;
                    } else {
                        az += f * sign;
                    }
                }
            }
            for (int slot = SHORE; slot < SLOTS; slot++) {
                if (isUsed(i, slot)) {
                    double f = force[at + slot];
                    double sign = slot == SHORE ? 1.0 : -1.0;
                    all += f;
                    sum -= f * sign * shape.shore[2 * node[i] + slot - SHORE];
                    if (shape.along[node[i]] == 0) {
                        ax += f * sign;
                        sx += f * sign;
                    } else {
                        az += f * sign;
                        sz += f * sign;
                    }
                }
            }
        }
        sum += sx * shape.speed[0] + sz * shape.speed[1];
        weights = all;
        return all > 0.0 ? sum / all : NONE;
    }

    private void walks() {
        double x = 0.0;
        double z = 0.0;
        double vx = shape.speed[0];
        double vz = shape.speed[1];
        for (int i = 0; i <= ticks; i++) {
            atX[i] = x;
            atZ[i] = z;
            if (i == ticks) {
                break;
            }
            int k = node[i + 1];
            double bx = vx + shape.flow[0][k] + shape.push[k] * ux[i];
            double bz = vz + shape.flow[1][k] + shape.push[k] * uz[i];
            double px = shape.pin[0][k];
            double pz = shape.pin[1][k];
            bx = Math.abs(mode[2 * i + 0]) == CAPPED ? Math.signum(mode[2 * i + 0]) * LADDER : bx;
            x = px == px ? px : x + bx;
            vx = px == px ? 0.0 : bx * drag(i, 0);
            bz = Math.abs(mode[2 * i + 1]) == CAPPED ? Math.signum(mode[2 * i + 1]) * LADDER : bz;
            z = pz == pz ? pz : z + bz;
            vz = pz == pz ? 0.0 : bz * drag(i, 1);
        }
    }

    private int hit(int i) {
        double[][] walls = shape.walls[node[i + 1]];
        int[] kinds = shape.kinds[node[i + 1]];
        for (int k = 0; k < walls.length; k++) {
            double[] r = walls[k];
            int atI = kinds[k] == HopWalls.HERE ? i : i + 1;
            int atJ = kinds[k] <= HopWalls.ACROSS ? i : i + 1;
            double x = atX[atI];
            double z = atZ[atJ];
            if (x > r[0] + TINY && x < r[1] - TINY && z > r[2] + TINY && z < r[3] - TINY
                    && !(limit[4 * atI + 1] <= r[0] + TINY || limit[4 * atI] >= r[1] - TINY || limit[4 * atJ + 3] <= r[2] + TINY || limit[4 * atJ + 2] >= r[3] - TINY)) {
                return k;
            }
        }
        return -1;
    }

    private double deep(int i, int side) {
        int k = hit[i];
        return deep(i, side, shape.walls[node[i + 1]][k], shape.kinds[node[i + 1]][k]);
    }

    private double deep(int i, int side, double[] rect, int kind) {
        int at = kind == HopWalls.THERE || side < 2 && kind != HopWalls.HERE ? i + 1 : i;
        double off = side < 2 ? atX[at] - rect[side] : atZ[at] - rect[side];
        off = side % 2 == 0 ? off : -off;
        if (at == 0) {
            return off > LEAST ? NONE : 0.0;
        }
        if (isPinned(side / 2, at)) {
            return off > TINY ? NONE : 0.0;
        }
        if (guide != null) {
            double by = guide[side / 2][at] - guide[side / 2][0] - rect[side];
            if ((side % 2 == 0 ? by : -by) > GUIDED) {
                return NONE;
            }
        }
        double other = limit[4 * at + side] - rect[side];
        return (side % 2 == 0 ? other : -other) > -2.0 * LEAST ? NONE : Math.max(0.0, off);
    }

    private int hits(Choice out) {
        walks();
        out.open = 0;
        double deepest = -1.0;
        double[] group = null;
        double[] most = new double[4];
        int from = 0;
        for (int i = 0; i <= ticks; i++) {
            hit[i] = i < ticks ? hit(i) : -1;
            double[] rect = hit[i] < 0 ? null : shape.walls[node[i + 1]][hit[i]];
            boolean same = rect != null && group != null && i - from < LONGEST && Arrays.equals(rect, group);
            if (group != null && !same) {
                double least = Math.min(Math.min(most[0], most[1]), Math.min(most[2], most[3]));
                if (least > deepest) {
                    deepest = least;
                    out.from = from;
                    out.count = i - from;
                    out.rects = new double[][]{group};
                }
                group = null;
            }
            if (rect == null) {
                continue;
            }
            if (!same) {
                group = rect;
                from = i;
                Arrays.fill(most, 0.0);
            }
            for (int side = 0; side < 4; side++) {
                most[side] = Math.max(most[side], deep(i, side));
            }
        }
        out.place = false;
        return deepest < 0.0 ? places(out) : splits(out);
    }

    private int splits(Choice out) {
        int n = out.count;
        double[][] rest = new double[4][n + 1];
        for (int j = n - 1; j >= 0; j--) {
            int i = out.from + j;
            out.kinds[j] = shape.kinds[node[i + 1]][hit[i]];
            for (int side = 0; side < 4; side++) {
                rest[side][j] = rest[side][j + 1] + deep(i, side);
            }
        }
        for (int side = 0; side < 4; side++) {
            out.offers(rest[side][0], side);
        }
        double[] first = new double[4];
        for (int j = 1; j < n; j++) {
            for (int side = 0; side < 4; side++) {
                first[side] += deep(out.from + j - 1, side);
            }
            for (int a = 0; a < 4; a++) {
                for (int b = a < 2 ? 2 : 0, end = b + 2; b < end; b++) {
                    out.offers(first[a] + rest[b][j], a | b << 2 | j << 4);
                }
            }
        }
        if (out.open == 0) {
            return -1;
        }
        for (int i = 0; i < ticks; i++) {
            if (hit[i] < 0 || i >= out.from && i < out.from + n) {
                continue;
            }
            int only = -1;
            int many = 0;
            for (int side = 0; side < 4; side++) {
                if (deep(i, side) < FAR) {
                    only = side;
                    many++;
                }
            }
            if (many == 1) {
                passes(i, shape.kinds[node[i + 1]][hit[i]], only, shape.walls[node[i + 1]][hit[i]][only]);
            }
        }
        return 1;
    }

    private double away(double[] r, int i) {
        double x = Math.max(0.0, Math.max(r[0] - atX[i], atX[i] - r[1]));
        double z = Math.max(0.0, Math.max(r[2] - atZ[i], atZ[i] - r[3]));
        return Math.sqrt(x * x + z * z);
    }

    private boolean fits(double[] rect, int i) {
        for (int axis = 0; axis < 2; axis++) {
            double low = limit[4 * i + 2 * axis];
            double high = limit[4 * i + 2 * axis + 1];
            double room = Math.min(2.0 * LEAST, HALF * Math.min(high - low, rect[2 * axis + 1] - rect[2 * axis]));
            if (!isPinned(axis, i) && Math.min(high, rect[2 * axis + 1]) - Math.max(low, rect[2 * axis]) < room) {
                return false;
            }
        }
        return true;
    }

    private boolean isStepped(double[][] rects, int i) {
        return isLifted(i) && nearest(rects, i + 1) <= 0.0;
    }

    private boolean isLifted(int i) {
        double[][] before = shape.overs[node[i]];
        return shape.steps[node[i + 1]] && (before == null || nearest(before, i - 1) <= TINY);
    }

    private double nearest(double[][] rects, int i) {
        double near = NONE;
        for (double[] rect : rects) {
            near = Math.min(near, away(rect, i));
        }
        return near;
    }

    private int places(Choice out) {
        double far = TINY + DIAGONAL * Math.max(0.0, -margin);
        out.rects = null;
        for (int i = 1; i <= ticks; i++) {
            for (int pass = 0; pass < 2; pass++) {
                double[][] rects = pass == 0 ? i < ticks ? shape.overs[node[i + 1]] : null : shape.intos[node[i]];
                if (rects == null || rects.length < 2 || pass == 0 && isStepped(rects, i)) {
                    continue;
                }
                double near = NONE;
                for (double[] rect : rects) {
                    near = Math.min(near, fits(rect, i) ? away(rect, i) : NONE);
                }
                if (near > far) {
                    far = near;
                    out.rects = rects;
                    out.from = i;
                }
            }
        }
        if (out.rects == null) {
            return 0;
        }
        out.place = true;
        int count = out.rects.length;
        boolean lifted = out.from < ticks && out.rects == shape.overs[node[out.from + 1]] && isLifted(out.from);
        for (int k = 0; k < (lifted ? 2 : 1) * count; k++) {
            double[] rect = out.rects[k % count];
            if (fits(rect, out.from + k / count)) {
                out.offers(away(rect, out.from + k / count), k);
            }
        }
        return out.open == 0 ? -1 : 1;
    }

    private void takes(Choice choice, int which) {
        int code = choice.code[which];
        if (choice.place) {
            for (int side = 0; side < 4; side++) {
                tightens(choice.from + code / choice.rects.length, side, choice.rects[code % choice.rects.length][side]);
            }
            return;
        }
        int turn = code >> 4;
        for (int j = 0; j < choice.count; j++) {
            int side = turn == 0 || j < turn ? code & 3 : code >> 2 & 3;
            passes(choice.from + j, choice.kinds[j], side, choice.rects[0][side]);
        }
    }

    private void passes(int i, int kind, int side, double by) {
        int slot = side ^ 1;
        boolean here = kind == HopWalls.HERE || kind == HopWalls.THERE;
        int at = kind == HopWalls.THERE ? i + 1 : i;
        if (here || side >= 2) {
            tightens(at, slot, by);
        }
        if (!here) {
            tightens(i + 1, slot, by);
        }
    }

    private void tightens(int i, int slot, double by) {
        int at = 4 * i + slot;
        if (i < 1 || isPinned(slot / 2, i) || (slot % 2 == 0 ? by <= limit[at] : by >= limit[at])) {
            return;
        }
        limit[at] = by;
    }
}
