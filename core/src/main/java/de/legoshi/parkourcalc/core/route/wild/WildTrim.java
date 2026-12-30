package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

final class WildTrim {

    private static final double COASTS = 7.0;
    private static final double STILL = 0.02;
    private static final double AHEAD = 0.1;
    private static final double STAGE = 4.0;
    private static final double MOST_OFF = 3.9;
    private static final double SAME = 1.0e-6;
    private static final double HELD = 1.0e-4;
    private static final double BELOW = 0.01;
    private static final double STIFF = 1.0e-7;
    private static final float MOST_TURN = 30.0F;
    private static final int AXES = 4;
    private static final double PLACE = 0.5;
    private static final int STEPS = 5;
    private static final int CHANGES = 160;
    private static final int FIRST = 20;
    private static final int LINES = 40;
    private static final int MOST_REFUSED = 8;
    private static final double TIRED = 0.25;
    private static final double WARM = 0.1;

    private static final class Line {
        private final WildWay way = new WildWay();
        private double off;
        private double asked = Double.POSITIVE_INFINITY;
        private int tries;
        private boolean free;
    }

    private final IntSupplier best;
    private final BooleanSupplier over;
    private final RouteEngine.Found found;
    private final FastWorld[] worlds;
    private final Movement189 movement;
    private final GoalReach goal;
    private final SplittableRandom random;
    private final WildWay known = new WildWay();
    private final FastPlayer[] old;
    private final List<Integer> landings = new ArrayList<Integer>();
    private final List<Integer> spare = new ArrayList<Integer>();
    private final List<Line> lines = new ArrayList<Line>();
    private final List<Line> refused = new ArrayList<Line>();
    private final FastPlayer[] at;
    private final FastPlayer[] tried;
    private final FastPlayer p = new FastPlayer();
    private final WildWay next = new WildWay();
    private final WildWay kept = new WildWay();
    private final double[][] by;
    private final int[] stageAt;
    private final int[] stageTried;
    private final WildBend bend;
    private final double[] off = new double[AXES];
    private final double[] turns = new double[AXES];
    private final double[][] sums = new double[AXES][AXES];
    private boolean ended;
    private int stage;
    private double less;
    private int crossed;
    private int fresh;

    WildTrim(RouteEngine.Task task, FastWorld[] worlds, int[] keys, float[] yaws, IntSupplier best, BooleanSupplier over, RouteEngine.Found found, SplittableRandom random) {
        this.best = best;
        this.over = over;
        this.found = found;
        this.worlds = worlds;
        this.random = random;
        goal = GoalReach.of(task.goal);
        movement = Movement189.on(worlds[0]);
        known.adds(keys, yaws, keys.length);
        old = new FastPlayer[keys.length + 1];
        at = new FastPlayer[keys.length + 1];
        tried = new FastPlayer[keys.length + 1];
        stageAt = new int[keys.length + 1];
        stageTried = new int[keys.length + 1];
        by = new double[keys.length + 1][AXES];
        bend = new WildBend(keys.length + 1, movement);
        old[0] = task.origin().copy();
        for (int i = 0; i < at.length; i++) {
            at[i] = new FastPlayer();
            tried[i] = new FastPlayer();
        }
        for (int i = 0; i < keys.length; i++) {
            old[i + 1] = old[i].copy();
            tick(old[i + 1], known, i);
            if (i + 1 == keys.length || old[i + 1].onGround && !old[i].onGround) {
                landings.add(i + 1);
            }
            if (old[i].onGround && old[i + 1].onGround || old[i + 1].medium != 0) {
                spare.add(i);
            }
        }
    }

    boolean fits() {
        return (!spare.isEmpty() || !refused.isEmpty() || !lines.isEmpty()) && known.size > 2 && old[known.size].onGround;
    }

    private void tick(FastPlayer p, WildWay way, int i) {
        movement.world(ModelReplay.at(worlds, i));
        p.yaw = way.yaws[i];
        movement.tick(p, way.keys[i]);
    }

    void run(long nanos) {
        long until = System.nanoTime() + nanos;
        while (System.nanoTime() < until && !over.getAsBoolean()) {
            Line line = pick();
            if (line == null) {
                return;
            }
            line.tries++;
            if (line.tries == 1) {
                line.off = plays(line, line.way, 0, false);
                asks(line, line.way, line.off);
            } else if (line.tries == 2) {
                line.off = steps(line, line.off);
            } else {
                works(line, Math.min(CHANGES, FIRST << line.tries - 3), until);
            }
            if (best.getAsInt() <= line.way.size) {
                lines.clear();
            }
        }
    }

    void adds(int[] keys, float[] yaws) {
        if (keys.length < known.size && refused.size() < MOST_REFUSED) {
            Line line = new Line();
            line.way.adds(keys, yaws, keys.length);
            line.free = true;
            refused.add(line);
        }
    }

    private Line pick() {
        int most = Math.min(known.size, best.getAsInt()) - 1;
        if (most < 1) {
            return null;
        }
        if (!refused.isEmpty()) {
            Line line = refused.remove(refused.size() - 1);
            if (line.way.size <= most) {
                joins(line);
                return line;
            }
        }
        if (!spare.isEmpty() && (fresh < spare.size() || lines.isEmpty() || random.nextInt(4) == 0)) {
            Line line = new Line();
            int drop = fresh < spare.size() ? spare.get(fresh++) : spare.get(random.nextInt(spare.size()));
            line.way.takes(known);
            line.way.drops(drop);
            while (line.way.size > most) {
                line.way.drops(Math.min(line.way.size - 1, spare.get(random.nextInt(spare.size()))));
            }
            joins(line);
            return line;
        }
        Line first = lines.isEmpty() ? null : lines.get(0);
        for (Line one : lines) {
            first = one.off + TIRED * one.tries < first.off + TIRED * first.tries ? one : first;
        }
        return first;
    }

    private void joins(Line line) {
        lines.add(line);
        line.off = Double.POSITIVE_INFINITY;
        if (lines.size() <= LINES) {
            return;
        }
        Line worst = lines.get(0);
        for (Line one : lines) {
            worst = one != line && one.off + TIRED * one.tries > worst.off + TIRED * worst.tries ? one : worst;
        }
        lines.remove(worst);
    }

    private void works(Line line, int changes, long until) {
        WildWay way = line.way;
        double now = plays(line, way, 0, true);
        double least = now;
        int end = crossed;
        kept.takes(way);
        for (int run = 0; run < changes && System.nanoTime() < until; run++) {
            next.takes(way);
            int since = next.changes(random);
            since = random.nextInt(2) == 0 ? since : Math.min(since, next.changes(random));
            next.size = way.size;
            if (next.follows(way, since, end)) {
                random.nextDouble();
                way.takes(next);
                continue;
            }
            double away = plays(next, since, tried, stageTried);
            if (away < least) {
                asks(line, next, away);
            }
            if (away <= now + WARM * -Math.log(1.0 - random.nextDouble()) * now && away < Double.POSITIVE_INFINITY) {
                way.takes(next);
                now = away;
                end = crossed;
                keeps(since, end);
                if (now < least) {
                    least = now;
                    kept.takes(way);
                }
            }
        }
        way.takes(kept);
        plays(line, way, 0, true);
        line.off = Math.min(least, steps(line, least));
    }

    private void asks(Line line, WildWay way, double off) {
        if (!ended || off >= line.asked) {
            return;
        }
        line.asked = off;
        found.take(way.keys(crossed), way.yaws(crossed));
    }

    private void keeps(int since, int end) {
        for (int i = since + 1; i < end; i++) {
            FastPlayer was = at[i];
            at[i] = tried[i];
            tried[i] = was;
            stageAt[i] = stageTried[i];
        }
    }

    private double plays(Line line, WildWay way, int since, boolean keeps) {
        if (since == 0) {
            at[0].copyFrom(old[0]);
            stageAt[0] = line.free ? landings.size() - 1 : 0;
        }
        return plays(way, since, keeps ? at : null, stageAt);
    }

    private double plays(WildWay way, int since, FastPlayer[] kept, int[] stages) {
        p.copyFrom(at[since]);
        stage = stageAt[since];
        ended = false;
        for (int i = since; i < way.size; i++) {
            double y = p.posY;
            boolean stood = p.onGround;
            tick(p, way, i);
            FastPlayer to = old[landings.get(stage)];
            if (goal.reached(p)) {
                ended = true;
                stage = landings.size() - 1;
                return lands(old[known.size], i + 1);
            }
            if (p.onGround && !stood && Math.abs(p.posY - to.posY) < HELD && stage + 1 < landings.size()) {
                stage++;
            } else if (p.posY < to.posY - BELOW && y >= to.posY - BELOW && !stood || i + 1 == way.size) {
                return lands(to, i + 1);
            }
            if (kept != null) {
                kept[i + 1].copyFrom(p);
                stages[i + 1] = stage;
            }
        }
        return Double.POSITIVE_INFINITY;
    }

    private double lands(FastPlayer to, int tick) {
        crossed = tick;
        less = 0.0;
        double speed = Far.of(to.motionX, to.motionZ);
        double offX = p.posX - to.posX + COASTS * (p.motionX - to.motionX);
        double offZ = p.posZ - to.posZ + COASTS * (p.motionZ - to.motionZ);
        if (speed > STILL) {
            double ahead = (offX * to.motionX + offZ * to.motionZ) / speed;
            less = ahead > AHEAD ? AHEAD : Math.max(ahead, 0.0);
            offX -= less * to.motionX / speed;
            offZ -= less * to.motionZ / speed;
        }
        off[0] = offX;
        off[1] = offZ;
        off[2] = PLACE * (p.posX - to.posX);
        off[3] = PLACE * (p.posZ - to.posZ);
        double high = ended ? 0.0 : Math.abs(p.posY - to.posY) + (p.onGround ? 0.0 : 0.3);
        return STAGE * (landings.size() - 1 - stage) + Math.min(MOST_OFF, Math.sqrt(offX * offX + offZ * offZ + off[2] * off[2] + off[3] * off[3]) + high);
    }

    private double steps(Line line, double least) {
        WildWay way = line.way;
        for (int step = 0; step < STEPS && least < Double.POSITIVE_INFINITY; step++) {
            plays(line, way, 0, true);
            if (Far.of(off[0], off[1]) + Far.of(off[2], off[3]) < SAME) {
                return least;
            }
            int end = crossed;
            at[end].copyFrom(p);
            slopes(end);
            boolean closer = false;
            for (double size = 1.0; size > 0.05 && !closer; size *= 0.4) {
                next.takes(way);
                for (int i = 0; i < end; i++) {
                    double turn = 0.0;
                    for (int a = 0; a < AXES; a++) {
                        turn += by[i][a] * turns[a];
                    }
                    next.yaws[i] -= (float) Math.max(-MOST_TURN, Math.min(MOST_TURN, turn * size));
                }
                double now = plays(line, next, 0, false);
                closer = now < least - 1.0e-4;
                if (closer) {
                    least = now;
                    asks(line, next, now);
                    way.takes(next);
                }
            }
            if (!closer) {
                break;
            }
        }
        return least;
    }

    private void slopes(int end) {
        FastPlayer to = old[landings.get(stage)];
        double speed = Far.of(to.motionX, to.motionZ);
        boolean along = speed > STILL && less > 0.0 && less < AHEAD;
        bend.follows(at, end);
        for (int a = 0; a < AXES; a++) {
            Arrays.fill(sums[a], 0.0);
            sums[a][a] = STIFF;
        }
        for (int i = 0; i < end; i++) {
            double a = bend.placeX[i] + COASTS * bend.speedX[i];
            double b = bend.placeZ[i] + COASTS * bend.speedZ[i];
            if (along) {
                double most = (a * to.motionX + b * to.motionZ) / speed;
                a -= most * to.motionX / speed;
                b -= most * to.motionZ / speed;
            }
            double[] one = by[i];
            one[0] = a;
            one[1] = b;
            one[2] = PLACE * bend.placeX[i];
            one[3] = PLACE * bend.placeZ[i];
            for (int c = 0; c < AXES; c++) {
                for (int d = 0; d <= c; d++) {
                    sums[c][d] += one[c] * one[d];
                }
            }
        }
        System.arraycopy(off, 0, turns, 0, AXES);
        WildRuns.solves(sums, turns);
    }
}
