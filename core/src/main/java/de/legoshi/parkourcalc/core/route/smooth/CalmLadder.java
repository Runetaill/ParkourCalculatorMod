package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

final class CalmLadder {

    private static final double INSIDE = 0.02;
    private static final double LEAVES = 0.002;
    private static final double PACE = 0.1;
    private static final double REACHES = 0.15;
    private static final double GRAVITY = 0.08;
    private static final double DRAG = 0.98F;
    private static final double SURE = 1.5;
    private static final double RUNG = 0.151;
    private static final double STRIDE = 0.35;
    private static final double RISES = 0.1;
    private static final double BUMP = 0.15;
    private static final int BUMPS = 3;
    private static final int BENDS = 7;
    private static final int NEARING = 4;
    private static final int TRIES = 40;
    private static final int MASKS = 8;
    private static final double SAME = 1.0e-9;
    private static final double CLIMB = (0.2 - GRAVITY) * DRAG;

    final int[] keys;
    final FastPlayer[] trace;
    int far;

    private CalmLadder(int[] keys, FastPlayer[] trace) {
        this.keys = keys;
        this.trace = trace;
    }

    String way() {
        StringBuilder out = new StringBuilder();
        for (int t = 1; t < trace.length; t++) {
            boolean holds = trace[t].collidedHorizontally;
            out.append((keys[t - 1] & FastMovement.SNEAK) != 0 ? 'n' : '-').append(on(trace[t]) ? 'l' : '-');
            out.append(holds && trace[t].motionX == 0.0 ? 'x' : '-').append(holds && trace[t].motionZ == 0.0 ? 'z' : '-');
            out.append(bumps(trace[t - 1], trace[t]) ? 'b' : '-');
        }
        return out.toString();
    }

    static boolean covers(FastPlayer[] trace) {
        return !climbs(trace).isEmpty();
    }

    static List<CalmLadder> held(RouteSmoother.Task task, FastPlayer[] trace, int[] keys, float[] yaws, double[][] place) {
        List<CalmLadder> out = new ArrayList<CalmLadder>();
        Set<String> known = new HashSet<String>();
        Base base = new Base(task, trace, keys, yaws, place);
        int last = 0;
        for (int first : climbs(trace)) {
            if (first <= last) {
                continue;
            }
            last = first;
            while (last + 1 < trace.length && on(trace[last + 1])) {
                last++;
            }
            double[][] walls = {wall(task, trace, keys, yaws, first, last, 0), wall(task, trace, keys, yaws, first, last, 1)};
            for (int hands = first; hands <= last + 1; hands++) {
                if (task.over()) {
                    return out;
                }
                for (int free = 0; free < 2; free++) {
                    for (int ends = hands + free; ends <= last + 1; ends++) {
                        for (int k = 0; k < 4; k++) {
                            FastPlayer[] path = held(base, walls, new int[]{first, hands, hands + free, ends, last}, k / 2, k % 2);
                            FastPlayer[] played = path == null ? null : base.play(path, keys);
                            CalmLadder next = played != null && base.lands(played) ? new CalmLadder(keys.clone(), played) : null;
                            if (next != null && known.add(next.way())) {
                                out.add(next);
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    private static FastPlayer[] held(Base base, double[][] walls, int[] at, int one, int two) {
        if (at[1] > at[0] && walls[one] == null || at[3] > at[2] && walls[two] == null) {
            return null;
        }
        FastPlayer[] path = base.path.clone();
        for (int t = at[0]; t <= at[4]; t++) {
            path[t] = base.trace[t].copy();
            for (int i = 0; i < 2; i++) {
                if (i == one && t < at[1] || i == two && t >= at[2] && t < at[3]) {
                    put(path[t], i, walls[i][0], 0.0);
                } else if (!base.trace[t].isHeld(i)) {
                    put(path[t], i, base.place[i][t], base.trace[t].motion(i));
                } else {
                    put(path[t], i, walls[i][0] + walls[i][1] * INSIDE, walls[i][1] * LEAVES);
                }
            }
            path[t].collidedHorizontally = t < at[1] || t >= at[2] && t < at[3];
            path[t].motionY = path[t].collidedHorizontally ? CLIMB : path[t].motionY;
        }
        double far = 0.0;
        for (int t = at[2] - 1; at[3] > at[2] && t > 0 && !path[t].isHeld(two); t--) {
            double pace = on(path[t]) ? PACE : STRIDE - PACE;
            far += pace;
            if (Math.abs(path[t].place(two) - walls[two][0]) <= far) {
                break;
            }
            put(base.own(path, t), two, walls[two][0] + walls[two][1] * far, -walls[two][1] * pace);
        }
        return path;
    }

    private static double[] wall(RouteSmoother.Task task, FastPlayer[] trace, int[] keys, float[] yaws, int first, int last, int axis) {
        for (int t = first; t <= last; t++) {
            if (trace[t].isHeld(axis)) {
                double wall = trace[t].place(axis);
                return new double[]{wall, wall > cell(trace[t], axis) + 0.5 ? -1.0 : 1.0};
            }
        }
        for (int t = first; t <= last; t++) {
            Movement189 movement = Movement189.on(task.worldAt(t));
            for (int look = 2; look < 2 * BUMPS + 2; look++) {
                double way = look % 2 == 0 ? 1.0 : -1.0;
                FastPlayer p = trace[t].copy();
                put(p, axis, p.place(axis), way * look / 2 * BUMP);
                p.yaw = yaws[Math.min(t, yaws.length - 1)];
                movement.tick(p, keys[Math.min(t, yaws.length - 1)]);
                if (p.isHeld(axis) && on(p)) {
                    return new double[]{p.place(axis), -way};
                }
            }
        }
        return null;
    }

    static CalmLadder next(RouteSmoother.Task task, FastPlayer[] trace, int[] keys, float[] yaws, double[][] place, Random random) {
        List<Integer> climbs = climbs(trace);
        Base base = climbs.isEmpty() ? null : new Base(task, trace, keys, yaws, place);
        for (int look = 0; look < TRIES && base != null && !task.over(); look++) {
            Plan plan = new Plan(base, climbs.get(random.nextInt(climbs.size())));
            plan.touch = random.nextInt(3) > 0 ? 0 : step(random, 3);
            plan.enters = random.nextInt(3) > 0 ? 0 : step(random, 2);
            plan.leave = random.nextInt(3) > 0 ? 0 : step(random, 4);
            plan.shift = random.nextInt(3) == 0 ? 0 : step(random, 6);
            FastPlayer[] path = plan.path();
            if (path == null) {
                continue;
            }
            boolean slides = random.nextInt(3) > 0 || plan.touch != 0 || plan.enters != 0 || plan.leave != 0;
            CalmLadder least = null;
            int fewest = Integer.MAX_VALUE;
            for (int tried = 0; tried < (slides ? MASKS : 1); tried++) {
                int[] set = keys.clone();
                int sneaks = 0;
                double share = random.nextDouble();
                for (int t = plan.first(); slides && t <= plan.end; t++) {
                    boolean slid = t >= plan.entry + plan.enters && t <= plan.wall + plan.touch && random.nextDouble() < share;
                    sneaks += slid ? 1 : 0;
                    set[t - 1] = set[t - 1] & ~FastMovement.SNEAK | (slid ? FastMovement.SNEAK : 0);
                }
                FastPlayer[] played = sneaks < fewest ? base.play(path, set) : null;
                if (played != null && base.lands(played) && differs(played, trace, set, keys)) {
                    least = new CalmLadder(set, played);
                    fewest = sneaks;
                }
            }
            if (least != null) {
                return least;
            }
        }
        return null;
    }

    static List<CalmLadder> all(RouteSmoother.Task task, FastPlayer[] trace, int[] keys, float[] yaws, double[][] place) {
        List<CalmLadder> out = new ArrayList<CalmLadder>();
        Set<String> known = new HashSet<String>();
        Base base = new Base(task, trace, keys, yaws, place);
        for (int climb : climbs(trace)) {
            for (int enters = -2; enters <= 2; enters++) {
                for (int touch = -3; touch <= 3; touch++) {
                    if (task.over()) {
                        return out;
                    }
                    for (int leave = -4; leave <= 4; leave++) {
                        Plan plan = new Plan(base, climb);
                        plan.enters = enters;
                        plan.touch = touch;
                        plan.leave = leave;
                        FastPlayer[] path = plan.path();
                        int from = plan.entry + enters;
                        int until = plan.wall + touch + 1;
                        for (int sneaks = 0; path != null && sneaks <= until - from; sneaks++) {
                            int[] set = keys.clone();
                            for (int t = plan.first(); t <= plan.end; t++) {
                                boolean slid = t < until && t >= until - sneaks;
                                set[t - 1] = set[t - 1] & ~FastMovement.SNEAK | (slid ? FastMovement.SNEAK : 0);
                            }
                            FastPlayer[] played = base.play(path, set);
                            List<FastPlayer[]> found = leave == 0 && played != null ? bumped(base, path, played, set, plan) : new ArrayList<FastPlayer[]>();
                            found.add(played);
                            for (FastPlayer[] each : found) {
                                CalmLadder next = each != null && base.lands(each) ? new CalmLadder(set, each) : null;
                                if (next != null && known.add(next.way())) {
                                    next.far = Math.abs(enters) + Math.abs(touch) + Math.abs(leave) + sneaks;
                                    out.add(next);
                                }
                            }
                        }
                    }
                }
            }
        }
        return out;
    }

    private static final class Plan {
        final Base base;
        final FastPlayer[] trace;
        final int wall;
        int entry;
        int end;
        int touch;
        int enters;
        int leave;
        int shift;

        Plan(Base base, int wall) {
            this.base = base;
            trace = base.trace;
            this.wall = wall;
            entry = wall;
            while (entry > 0 && on(trace[entry - 1])) {
                entry--;
            }
            end = wall;
            while (end + 1 < trace.length && climbs(trace[end + 1])) {
                end++;
            }
        }

        int first() {
            return Math.max(1, Math.min(entry, entry + enters));
        }

        FastPlayer[] path() {
            if (enters != 0 && entry < 2 || touch != 0 && (wall + touch <= Math.max(1, entry + enters) || wall + touch >= end)) {
                return null;
            }
            FastPlayer[] path = base.path.clone();
            int last = Math.min(path.length - 1, Math.max(Math.max(wall + touch, end), Math.max(end + leave, entry + enters)));
            for (int t = Math.max(1, Math.min(first(), Math.min(wall + touch, end + leave)) - NEARING); t <= last; t++) {
                base.own(path, t);
            }
            boolean moved = (leave == 0 || leaves(path, end, leave)) && (touch == 0 || touches(path, wall, touch))
                    && (enters == 0 || CalmLadder.enters(path, trace, entry, enters)) && (shift == 0 || hands(path, wall + touch, end, shift));
            return moved ? path : null;
        }
    }

    private static int step(Random random, int most) {
        int size = 1 + (int) (random.nextDouble() * random.nextDouble() * most);
        return random.nextBoolean() ? size : -size;
    }

    private static List<Integer> climbs(FastPlayer[] trace) {
        List<Integer> out = new ArrayList<Integer>();
        for (int t = 1; t + 1 < trace.length; t++) {
            if (climbs(trace[t]) && !climbs(trace[t - 1])) {
                out.add(t);
            }
        }
        return out;
    }

    private static boolean differs(FastPlayer[] played, FastPlayer[] trace, int[] set, int[] keys) {
        for (int t = 1; t < trace.length; t++) {
            if (set[t - 1] != keys[t - 1] || played[t].isHeld(0) != trace[t].isHeld(0) || played[t].isHeld(1) != trace[t].isHeld(1)) {
                return true;
            }
        }
        return false;
    }

    private static boolean enters(FastPlayer[] path, FastPlayer[] trace, int entry, int by) {
        for (int at = entry; at >= entry - 1; at--) {
            int axis = cell(trace[at], 0) != cell(trace[at - 1], 0) ? 0 : cell(trace[at], 1) != cell(trace[at - 1], 1) ? 1 : -1;
            if (axis < 0) {
                continue;
            }
            double edge = Math.max(cell(trace[at], axis), cell(trace[at - 1], axis));
            double in = cell(trace[at], axis) > cell(trace[at - 1], axis) ? INSIDE : -INSIDE;
            for (int t = Math.min(at, at + by); t < Math.max(at, at + by); t++) {
                if (t < 1 || trace[t].onGround || by > 0 && trace[t].collidedHorizontally) {
                    return false;
                }
                put(path[t], axis, by > 0 ? edge - in : edge + in, path[t].motion(axis));
            }
            return true;
        }
        return false;
    }

    private static boolean touches(FastPlayer[] path, int wall, int by) {
        int axis = path[wall].isHeld(0) ? 0 : 1;
        double near = path[wall].place(axis);
        double away = Math.signum(path[wall - 1].place(axis) - near);
        double rise = path[wall].motionY;
        if (away == 0.0) {
            return false;
        }
        for (int t = wall + by; t < wall; t++) {
            put(path[t], axis, near, 0.0);
            path[t].collidedHorizontally = true;
            path[t].medium |= Movement189.MEDIUM_LADDER;
            path[t].motionY = rise;
        }
        for (int t = wall; t < wall + by; t++) {
            put(path[t], axis, near + away * INSIDE * (wall + by - t), -away * INSIDE);
            path[t].collidedHorizontally = false;
        }
        for (int t = Math.max(1, wall + by - NEARING); t < wall + by; t++) {
            double far = Math.abs(path[t].place(axis) - near);
            put(path[t], axis, near + away * Math.min(far, PACE * (wall + by - t)), -away * REACHES);
        }
        return true;
    }

    private static boolean hands(FastPlayer[] path, int from, int end, int by) {
        int hand = from;
        int first = path[from].isHeld(0) ? 0 : 1;
        int next = 1 - first;
        while (hand < end && !(path[hand + 1].isHeld(next) && !path[hand].isHeld(next))) {
            hand++;
        }
        int to = hand + by;
        if (hand >= end || to <= from || to >= end) {
            return false;
        }
        double near = path[from].place(first);
        double far = path[hand + 1].place(next);
        double before = path[from].place(next);
        double away = Math.signum(path[from - 1].place(first) - near);
        away = away == 0.0 ? 1.0 : away;
        for (int t = from + 1; t <= to; t++) {
            double share = (t - from) / (to - from + 1.0);
            put(path[t], first, near, 0.0);
            put(path[t], next, before + share * (far - before), 0.5 * (far - before) / (to - from + 1.0));
        }
        for (int t = to + 1; t <= end; t++) {
            if (path[t].isHeld(first)) {
                put(path[t], first, near + away * LEAVES * (t - to), away * LEAVES);
            }
            put(path[t], next, far, 0.0);
        }
        return true;
    }

    private static boolean leaves(FastPlayer[] path, int end, int by) {
        int axis = path[end].isHeld(0) ? 0 : 1;
        if (end + by < 1 || end + Math.max(0, by) + 1 >= path.length) {
            return false;
        }
        for (int t = end + 1; t <= end + by; t++) {
            put(path[t], axis, path[end].place(axis), 0.0);
            path[t].collidedHorizontally = true;
            path[t].motionY = path[end].motionY;
        }
        double away = Math.signum(path[end + 1].place(axis) - path[end].place(axis));
        for (int t = end + by + 1; t <= end; t++) {
            put(path[t], axis, path[t].place(axis) + away * LEAVES * (t - end - by), away * LEAVES);
            path[t].collidedHorizontally = false;
        }
        return true;
    }

    private static final class Base {
        final RouteSmoother.Task task;
        final FastPlayer[] trace;
        final int[] keys;
        final float[] yaws;
        final double[][] place;
        final FastPlayer[] path;
        final FastPlayer[] raw;
        final FastPlayer[] played;
        final int[] wide;
        final boolean[] lands;

        Base(RouteSmoother.Task task, FastPlayer[] trace, int[] keys, float[] yaws, double[][] place) {
            this.task = task;
            this.trace = trace;
            this.keys = keys;
            this.yaws = yaws;
            this.place = place;
            path = new FastPlayer[trace.length];
            for (int t = 0; t < path.length; t++) {
                path[t] = trace[t].copy();
                for (int i = 0; i < 2 && t > 0; i++) {
                    if (!path[t].isHeld(i)) {
                        put(path[t], i, place[i][t], path[t].motion(i));
                    }
                }
            }
            raw = new FastPlayer[path.length];
            raw[0] = path[0].copy();
            tick(raw, path, keys, 0, keys.length);
            played = raw.clone();
            wide = new int[path.length];
            lands = new boolean[path.length];
            for (int t = 0; t < path.length; t++) {
                wide[t] = (t == 0 ? 0 : wide[t - 1]) + (t + 1 < path.length && !joins(played, raw, t) ? 1 : 0);
                lands[t] = lands(played, t);
            }
        }

        FastPlayer own(FastPlayer[] path, int t) {
            path[t] = path[t] == this.path[t] ? path[t].copy() : path[t];
            return path[t];
        }

        FastPlayer[] play(FastPlayer[] path, int[] set) {
            int first = 0;
            int last = keys.length - 1;
            while (first <= last && path[first + 1] == this.path[first + 1] && set[first] == keys[first]) {
                first++;
            }
            while (last > first && path[last + 1] == this.path[last + 1] && set[last] == keys[last]) {
                last--;
            }
            FastPlayer[] next = raw.clone();
            int end = first > last ? first : tick(next, path, set, first, last + 1);
            if (wide[wide.length - 1] - wide[Math.min(end, keys.length)] + (first == 0 ? 0 : wide[first - 1]) > 0) {
                return null;
            }
            FastPlayer[] out = played.clone();
            for (int t = first; t <= end && t < keys.length; t++) {
                if (!joins(out, next, t)) {
                    return null;
                }
            }
            if (end == keys.length) {
                out[end] = next[end];
            }
            return out;
        }

        private int tick(FastPlayer[] out, FastPlayer[] path, int[] set, int first, int least) {
            Movement189 movement = Movement189.on(task.worldAt(0));
            FastPlayer p = out[first].copy();
            for (int t = first; t < set.length; t++) {
                p.yaw = yaws[t];
                movement.world(task.worldAt(t));
                double y = p.posY;
                movement.tick(p, set[t]);
                FastPlayer known = path[t + 1];
                put(p, 0, known.posX, known.motionX);
                put(p, 1, known.posZ, known.motionZ);
                if (climbs(known) && !p.collidedHorizontally && on(p)) {
                    p.collidedHorizontally = true;
                    p.motionY = known.motionY;
                }
                if (!known.collidedHorizontally && p.collidedHorizontally && !p.onGround) {
                    p.collidedHorizontally = false;
                    p.motionY = (p.posY - y - GRAVITY) * DRAG;
                }
                if (t + 1 >= least && out[t + 1] != null && isSame(p, out[t + 1])) {
                    return t;
                }
                out[t + 1] = p.copy();
            }
            return set.length;
        }

        private boolean joins(FastPlayer[] out, FastPlayer[] next, int t) {
            out[t] = next[t];
            for (int i = 0; i < 2; i++) {
                double gap = next[t + 1].place(i) - next[t].place(i);
                boolean fresh = next[t + 1].isHeld(i) && !next[t].isHeld(i) && gap != 0.0;
                if (fresh && Math.abs(gap) > (on(next[t]) ? RUNG : STRIDE)) {
                    return false;
                }
                if (fresh && t > 0) {
                    out[t] = out[t] == next[t] ? next[t].copy() : out[t];
                    put(out[t], i, next[t].place(i), SURE * gap);
                }
            }
            return true;
        }

        boolean lands(FastPlayer[] played) {
            for (int t = 1; t < played.length; t++) {
                if (!(played[t] == this.played[t] ? lands[t] : lands(played, t))) {
                    return false;
                }
            }
            return true;
        }

        private boolean lands(FastPlayer[] played, int t) {
            return task.goal.reached(played[t]) == (t + 1 == played.length);
        }
    }

    private static boolean isSame(FastPlayer p, FastPlayer q) {
        return p.posX == q.posX && p.posY == q.posY && p.posZ == q.posZ && p.motionX == q.motionX && p.motionY == q.motionY && p.motionZ == q.motionZ
                && Math.abs(p.minX - q.minX) + Math.abs(p.minZ - q.minZ) + Math.abs(p.maxX - q.maxX) + Math.abs(p.maxZ - q.maxZ) < SAME
                && p.minY == q.minY && p.maxY == q.maxY && p.onGround == q.onGround && p.collidedHorizontally == q.collidedHorizontally
                && p.collidedVertically == q.collidedVertically && p.inWater == q.inWater && p.inWeb == q.inWeb && p.sprinting == q.sprinting
                && p.sneaking == q.sneaking && p.lowBox == q.lowBox && p.jumpTicks == q.jumpTicks && p.jumpMovementFactor == q.jumpMovementFactor
                && p.fallDistance == q.fallDistance && p.prevSneak == q.prevSneak && p.prevMoveForward == q.prevMoveForward
                && p.sprintToggleTimer == q.sprintToggleTimer && p.sprintingTicksLeft == q.sprintingTicksLeft && p.medium == q.medium;
    }

    private static List<FastPlayer[]> bumped(Base base, FastPlayer[] path, FastPlayer[] played, int[] set, Plan plan) {
        List<FastPlayer[]> out = new ArrayList<FastPlayer[]>();
        Movement189 movement = Movement189.on(base.task.worldAt(0));
        for (int t = plan.wall + plan.touch + 1; t < plan.end; t++) {
            int free = played[t].isHeld(0) ? 1 : 0;
            if (!climbs(played[t]) || !climbs(played[t + 1]) || played[t].isHeld(free)) {
                continue;
            }
            for (int look = 0; look < 2 * BUMPS; look++) {
                double by = (look / 2 + 1) * BUMP * (look % 2 == 0 ? 1.0 : -1.0);
                FastPlayer p = played[t].copy();
                put(p, free, p.place(free) + by, 0.0);
                p.yaw = base.yaws[t];
                movement.world(base.task.worldAt(t));
                movement.tick(p, set[t]);
                if (p.posY - played[t].posY > RISES || bumps(played[t], played[t + 1])) {
                    continue;
                }
                int first = t;
                while (first > 0 && t - first < BENDS && !path[first].isHeld(free)) {
                    first--;
                }
                int last = t;
                while (last + 1 < path.length && last - t < BENDS && !path[last].isHeld(free)) {
                    last++;
                }
                FastPlayer[] bent = path.clone();
                for (int k = first; k <= last; k++) {
                    double share = k <= t ? (k - first) / (double) (t - first) : (last - k) / (double) (last - t);
                    if (share > 0.0) {
                        bent[k] = path[k].copy();
                        put(bent[k], free, bent[k].place(free) + share * by, bent[k].motion(free));
                    }
                }
                out.add(base.play(bent, set));
                break;
            }
        }
        return out;
    }

    private static boolean bumps(FastPlayer from, FastPlayer to) {
        return climbs(from) && climbs(to) && to.motionY > RISES && to.posY - from.posY < RISES;
    }

    private static int cell(FastPlayer p, int axis) {
        return PlanCalmModel.floor(p.place(axis));
    }

    private static boolean on(FastPlayer p) {
        return (p.medium & Movement189.MEDIUM_LADDER) != 0;
    }

    private static boolean climbs(FastPlayer p) {
        return on(p) && p.collidedHorizontally;
    }

    private static void put(FastPlayer p, int axis, double at, double speed) {
        if (axis == 0) {
            p.minX += at - p.posX;
            p.maxX += at - p.posX;
            p.posX = at;
            p.motionX = speed;
        } else {
            p.minZ += at - p.posZ;
            p.maxZ += at - p.posZ;
            p.posZ = at;
            p.motionZ = speed;
        }
    }
}
