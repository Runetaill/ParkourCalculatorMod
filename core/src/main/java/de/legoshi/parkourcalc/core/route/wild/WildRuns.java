package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.hop.WebCreep;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.SplittableRandom;

public final class WildRuns {

    private static final double TRIMS = 0.3;
    private static final double EVOLVES = 0.3;
    private static final double REPAIRS = 0.35;
    private static final double KNOWN_EVOLVES = 0.1;
    private static final double KNOWN_REPAIRS = 0.5;
    private static final int STARTS = 32;
    private static final int SHORTEST = 10;
    private static final int SPREAD = 21;
    private static final int CHANGES = 64;
    private static final int REPAIR_CHANGES = 80;
    private static final int LATER = 3;
    private static final int STEPS = 12;
    private static final float NUDGE = 0.4F;
    private static final double SMOOTH = 0.05;
    private static final double STIFF = 1.0e-6;
    private static final double MOST_TURN = 40.0;
    private static final double BLIPS = 0.25;
    private static final double LOST_BLIPS = 0.7;
    private static final int CLIMBS = 400;
    private static final int SPEEDS = 4000;
    private static final int BLIP_SPEEDS = 400;
    private static final int LEAPS = 250;
    private static final int LEAP = 14;
    private static final double HOPS = 0.3;
    private static final int HOP = 40;
    private static final int BACK = 8;
    private static final int EARLY = 24;
    private static final float MOST_ASIDE = 30.0F;
    private static final double COASTS = 7.0;
    private static final double WAITS = 0.05;
    private static final double TURNS = 0.12;
    private static final int AIMS = 5;
    private static final int CREEP = FastMovement.W | FastMovement.A | FastMovement.SPRINT;
    private static final float ASIDE = 45.0F;
    static final double FAR = 9.0;

    private static final WildTops.Top[] NONE = {};

    private final WildSearch search;
    private final SplittableRandom random;
    private final Movement189 movement;
    private final FastPlayer p = new FastPlayer();
    private final FastPlayer[] at = new FastPlayer[WildWay.MOST + 1];
    private final FastPlayer[] tried = new FastPlayer[WildWay.MOST + 1];
    private final WildWay way = new WildWay();
    private final WildWay next = new WildWay();
    private final double[] ends = new double[WildTops.AXES];
    private final double[] off = new double[WildTops.AXES];
    private final WildBlips blips;
    private final FastPlayer before = new FastPlayer();
    private final WildBend bend;
    private final WildTurns turns;
    private WildPlace place;
    private long placed;

    public WildRuns(WildSearch search, long seed) {
        this.search = search;
        this.random = new SplittableRandom(seed);
        this.movement = Movement189.on(search.world(0));
        this.blips = new WildBlips(search.tops, movement);
        this.bend = new WildBend(WildWay.MOST, movement);
        this.turns = new WildTurns(blips, bend);
        for (int i = 0; i < at.length; i++) {
            at[i] = new FastPlayer();
            tried[i] = new FastPlayer();
        }
    }

    public void run(long nanos) {
        long until = System.nanoTime() + nanos;
        while (System.nanoTime() < until && !search.over()) {
            WildArrival given = search.given();
            if (given != null) {
                replays(given);
                continue;
            }
            WildArrival passed = search.knows && random.nextDouble() < TRIMS ? search.passes(random) : null;
            if (passed != null) {
                evolves(passed);
                continue;
            }
            WildClimb climb = !search.knows && random.nextDouble() < (search.most() == Integer.MAX_VALUE ? LOST_BLIPS : BLIPS) ? search.climb(random) : null;
            if (climb != null) {
                climbs(climb);
                continue;
            }
            double dice = random.nextDouble();
            double evolves = search.knows ? KNOWN_EVOLVES : EVOLVES;
            WildSearch.Pick pick = dice < evolves || dice > evolves + (search.knows ? KNOWN_REPAIRS : REPAIRS) ? null : search.miss(random);
            if (pick != null) {
                repairs(pick);
                continue;
            }
            WildArrival from = search.next();
            if (from == null) {
                return;
            }
            if (dice < evolves && from.before != null) {
                evolves(from);
            } else {
                explores(from);
            }
        }
    }

    private void tick(FastPlayer p, WildArrival from, WildWay way, int i) {
        if (!search.still()) {
            movement.world(search.world(from.tick + i));
        }
        if (p.inWeb && i > 0) {
            way.put(i, way.keys[i - 1], way.yaws[i - 1]);
        } else if (p.inWeb && from.before != null) {
            way.put(i, from.keys[from.keys.length - 1], from.yaws[from.yaws.length - 1]);
        }
        p.yaw = way.yaws[i];
        movement.tick(p, way.keys[i]);
    }

    private void replays(WildArrival given) {
        p.copyFrom(given.before.player);
        next.size = 0;
        next.adds(given.keys, given.yaws, given.keys.length);
        for (int i = 0; i < next.size && plays(given.before, i); ) {
            i++;
        }
    }

    private void explores(WildArrival from) {
        for (int run = 0; run < STARTS; run++) {
            WildTops.Top onto = !search.knows && from.player.onGround && random.nextDouble() < HOPS ? search.tops.within(from.player, random) : null;
            if (onto != null) {
                hops(from, onto);
                continue;
            }
            p.copyFrom(from.player);
            next.size = 0;
            float yaw = random.nextInt(3) > 0 ? turned() : WildWay.toward(p, between(search.goal.min.x, search.goal.max.x), between(search.goal.min.z, search.goal.max.z));
            int keys = WildWay.held(random);
            boolean jumps = random.nextInt(4) == 0;
            for (int i = 0, ticks = SHORTEST + random.nextInt(SPREAD); i < ticks; i++) {
                ticks = p.inWeb ? Math.min(ticks + 1, WildWay.MOST) : ticks;
                yaw = random.nextInt(5) == 0 ? turned() : yaw + (float) (random.nextDouble() * 20.0 - 10.0);
                if (random.nextInt(5) == 0) {
                    keys = WildWay.held(random);
                    jumps = random.nextInt(4) == 0;
                }
                next.put(i, keys | (jumps || random.nextInt(8) == 0 ? FastMovement.JUMP : 0), yaw);
                next.size = i + 1;
                if (!plays(from, i)) {
                    break;
                }
            }
        }
    }

    private void hops(WildArrival from, WildTops.Top onto) {
        p.copyFrom(from.player);
        double x = between(onto.rect[0], onto.rect[1]);
        double z = between(onto.rect[2], onto.rect[3]);
        int back = Math.max(0, random.nextInt(BACK * 2 + 1) - BACK);
        float aside = (float) (random.nextDouble() * 2.0 - 1.0) * MOST_ASIDE;
        boolean strafes = random.nextBoolean();
        boolean jumped = false;
        for (int i = 0; i < HOP; i++) {
            boolean floats = strafes && !p.onGround;
            float yaw = WildWay.toward(p, x, z) + (i < back ? 180.0F : 0.0F) + (jumped ? 0.0F : aside) + (floats ? ASIDE : 0.0F);
            next.put(i, FastMovement.W | FastMovement.SPRINT | (floats ? FastMovement.A : 0), yaw);
            next.size = i + 1;
            if (p.onGround && i >= back && (falls(from, i) || random.nextInt(EARLY) == 0)) {
                next.keys[i] |= FastMovement.JUMP;
                jumped = true;
            }
            if (!plays(from, i) || jumped && p.onGround && random.nextBoolean()) {
                return;
            }
        }
    }

    private boolean falls(WildArrival from, int i) {
        before.copyFrom(p);
        tick(before, from, next, i);
        return !before.onGround;
    }

    private float turned() {
        return (float) (random.nextDouble() * 360.0 - 180.0);
    }

    private double between(double low, double high) {
        return low + random.nextDouble() * (high - low);
    }

    private boolean plays(WildArrival from, int i) {
        double x = p.posX;
        double y = p.posY;
        double z = p.posZ;
        int tick = from.tick + i;
        boolean caught = p.inWeb;
        tick(p, from, next, i);
        if (search.leaves(p, tick + 1)) {
            return false;
        }
        if (p.inWeb && !caught) {
            webs(from, i);
        }
        for (WildTops.Top top : p.posY < y ? search.tops.between(x, z, p.posY, y) : NONE) {
            if (y < top.height || p.posY > top.height) {
                continue;
            }
            double off = top.reached ? top.worst : top.off(x, z, p);
            if (off < top.worst && !top.holds(p)) {
                search.misses(top, from, next, i + 1, off);
            }
            if (blips.mayLift(top, x, y, z)) {
                blips(from, top, i);
            }
        }
        if (p.onGround || p.inWater || (p.medium & Movement189.MEDIUM_LADDER) != 0) {
            boolean ended = search.ends(p);
            if (ended || wanted(tick + 1)) {
                search.lands(from, p, tick + 1, next, i + 1);
            }
            return !ended;
        }
        return !search.ends(p);
    }

    private boolean wanted(int tick) {
        long id = WildPlace.of(p);
        if (place == null || id != placed) {
            place = search.place(id);
            placed = id;
        }
        return place == null || place.wants(p, tick);
    }

    private void webs(WildArrival from, int last) {
        for (WildTops.Top top : search.tops.around(p.posX, p.posZ)) {
            WildWeb web = top.reached || top.webs.length == 0 ? null : WildWeb.of(top.webs, p);
            double off = web == null ? FAR : web.misses(ends, this.off, p.posX, p.posZ, p, p);
            if (web != null && off < web.worst) {
                search.misses(web, from, next, last + 1, off, SHORTEST + random.nextInt(WildWay.LONGEST - SHORTEST));
            }
        }
    }

    private void blips(WildArrival from, WildTops.Top floor, int last) {
        before.copyFrom(from.player);
        for (int i = 0; i < last; i++) {
            tick(before, from, next, i);
        }
        WildBlip blip = blips.nearest(floor, before, next.yaws[last], next.keys[last]);
        if (blip != null) {
            search.misses(blip, from, next, last + 1, blip.misses(ends, off, before.posX, before.posZ, p, blips.free(before, next.yaws[last], next.keys[last])), WildWay.LONGEST);
        }
    }

    private void evolves(WildArrival last) {
        int most = 15 + random.nextInt(WildWay.LONGEST - 15);
        List<WildArrival> all = new ArrayList<WildArrival>();
        WildArrival from = last;
        for (int ticks = 0; from.before != null && ticks + from.keys.length <= (all.isEmpty() ? WildWay.MOST : most); from = from.before) {
            all.add(from);
            ticks += from.keys.length;
        }
        if (all.isEmpty()) {
            return;
        }
        Collections.reverse(all);
        way.size = 0;
        all.forEach(one -> way.adds(one.keys, one.yaws, one.keys.length));
        boolean whole = search.onward(last, way);
        states(from, 0);
        for (int run = 0; run < CHANGES; run++) {
            int i = way.size;
            next.takes(way);
            while (whole && next.size > 1 && from.tick + next.size >= search.most()) {
                int at = random.nextInt(next.size);
                next.drops(at);
                i = Math.min(i, at);
            }
            i = Math.min(i, whole && random.nextInt(3) == 0 ? i : changes());
            for (p.copyFrom(at[i]); i < next.size && plays(from, i); ) {
                i++;
            }
        }
    }

    private int changed() {
        next.takes(way);
        return changes();
    }

    private int changes() {
        int from = next.changes(random);
        return random.nextInt(2) == 0 ? from : Math.min(from, next.changes(random));
    }

    private void states(WildArrival from, int since) {
        if (since == 0) {
            at[0].copyFrom(from.player);
        }
        for (int i = since; i < way.size; i++) {
            at[i + 1].copyFrom(at[i]);
            tick(at[i + 1], from, way, i);
        }
    }

    private void repairs(WildSearch.Pick pick) {
        WildTops.Top top = pick.top;
        WildArrival from = pick.miss.from;
        way.size = 0;
        way.adds(pick.keys, pick.yaws, pick.keys.length);
        states(from, 0);
        double least = pick.off;
        if (pick.miss.tries < 4 || random.nextInt(3) > 0) {
            double now = steps(from, top, least);
            if (now < least) {
                least = now;
                search.closer(pick, way, least, top.holds(at[way.size]));
            }
            if (top.holds(at[way.size])) {
                search.lands(from, at[way.size], from.tick + way.size, way, way.size);
                return;
            }
        }
        for (int run = 0; run < REPAIR_CHANGES; run++) {
            int i = changed();
            next.ends(Math.min(WildWay.MOST, way.size + LATER));
            for (p.copyFrom(at[i]); i < next.size; i++) {
                double x = p.posX;
                double y = p.posY;
                double z = p.posZ;
                before.copyFrom(p);
                if (!plays(from, i)) {
                    if (top.holds(p)) {
                        return;
                    }
                    break;
                }
                if (!top.crossed(y, p)) {
                    continue;
                }
                double now = top.misses(ends, off, x, z, p, blips.free(before, next.yaws[i], next.keys[i]));
                if (now < least || top.holds(p)) {
                    least = now;
                    way.size = 0;
                    way.adds(next.keys, next.yaws, i + 1);
                    search.closer(pick, way, least, top.holds(p));
                    if (top.holds(p)) {
                        return;
                    }
                    states(from, 0);
                }
                break;
            }
        }
    }

    private void climbs(WildClimb climb) {
        WildAim aim = climb.aim;
        way.takes(climb.way);
        states(climb.from, 0);
        turns.forgets();
        for (int run = 0; run < CLIMBS; run++) {
            next.takes(way);
            int since = aim instanceof WildBlip && random.nextDouble() < TURNS ? turns.turns((WildBlip) aim, at, way, next, random) : -1;
            if (since < 0) {
                since = aim instanceof WildWeb && random.nextDouble() < WAITS ? next.waits(random) : next.bends(random);
                since = random.nextInt(2) == 0 ? since : Math.min(since, next.bends(random));
            }
            next.ends(Math.min(climb.most, way.size + LATER));
            double off = crosses(climb.from, aim, since);
            if (aim.holds(p)) {
                speeds(climb);
                return;
            }
            if (off < WildTops.NEAR && aim instanceof WildWeb) {
                others(climb, (WildWeb) aim);
            }
            if (climb.takes(off, random)) {
                way.takes(next);
                keeps(since);
                turns.forgets();
            }
        }
        if (climb.nears()) {
            double least = steps(climb.from, aim, climb.now());
            if (aim.holds(at[way.size])) {
                next.takes(way);
                p.copyFrom(at[way.size]);
                speeds(climb);
                return;
            }
            climb.steps(least);
        }
        climb.way.takes(way);
        search.rests(climb, CLIMBS);
    }

    private void keeps(int since) {
        for (int i = since + 1; i <= way.size; i++) {
            FastPlayer was = at[i];
            at[i] = tried[i];
            tried[i] = was;
        }
    }

    private void others(WildClimb climb, WildWeb aim) {
        WildWeb web = aim.of(p);
        double off = web == aim ? FAR : web.misses(ends, this.off, p.posX, p.posZ, p, p);
        if (off < web.worst) {
            search.misses(web, climb.from, next, next.size, off, next.size);
        }
    }

    private void speeds(WildClimb climb) {
        if (climb.aim instanceof WildWeb) {
            glides(climb, (WildWeb) climb.aim);
            return;
        }
        WildTops.Top onto = climb.aim.onto(search.tops);
        double least = Double.POSITIVE_INFINITY;
        WildArrival landed = null;
        for (int run = 0; run < BLIP_SPEEDS && onto != null && least > 0.0; run++) {
            double left = climb.aim.holds(p) ? onto.off(p.posX + COASTS * p.motionX, p.posZ + COASTS * p.motionZ) : FAR;
            if (left < least) {
                least = left;
                way.takes(next);
                states(climb.from, 0);
                landed = search.lands(climb.from, p, climb.from.tick + way.size, way, way.size);
            }
            next.takes(way);
            crosses(climb.from, climb.aim, next.bends(random));
        }
        for (int run = 0; run < LEAPS && landed != null && climb.aim instanceof WildBlip; run++) {
            leaps(landed, onto);
        }
    }

    private void leaps(WildArrival from, WildTops.Top onto) {
        p.copyFrom(from.player);
        next.size = 0;
        float yaw = WildWay.toward(p, between(onto.rect[0], onto.rect[1]), between(onto.rect[2], onto.rect[3]));
        int keys = FastMovement.W | FastMovement.SPRINT | FastMovement.JUMP;
        for (int i = 0; i < LEAP; i++) {
            next.put(i, keys, yaw);
            next.size = i + 1;
            if (!plays(from, i)) {
                return;
            }
            yaw += (float) (random.nextDouble() * 20.0 - 10.0);
            keys = FastMovement.W | FastMovement.SPRINT;
        }
    }

    private void glides(WildClimb climb, WildWeb web) {
        double least = Double.POSITIVE_INFINITY;
        for (int run = 0; run < SPEEDS && !search.over(); run++) {
            double ticks = web.holds(p) ? next.size + web.ticks(p) : Double.POSITIVE_INFINITY;
            if (ticks < least) {
                WildWay entry = new WildWay();
                entry.takes(next);
                if (glides(climb.from, web)) {
                    least = ticks;
                    way.takes(entry);
                    states(climb.from, 0);
                }
            }
            next.takes(way);
            crosses(climb.from, web, next.bends(random));
        }
    }

    private boolean glides(WildArrival from, WildWeb web) {
        before.copyFrom(p);
        int size = next.size;
        for (int aim = 0; aim < AIMS; aim++) {
            p.copyFrom(before);
            next.size = size;
            WebCreep.Course course = web.course(aim / (AIMS - 1.0));
            while (p.inWeb && next.size < WildWay.MOST && !search.leaves(p, from.tick + next.size)) {
                int keys = course.arrived(p) ? 0 : CREEP;
                float yaw = keys == 0 ? p.yaw : course.yaw(p) + ASIDE;
                next.put(next.size, keys, yaw);
                glide(p, from.tick + next.size++, keys, yaw);
                if (p.onGround && web.lands(p)) {
                    search.lands(from, p, from.tick + next.size, next, next.size);
                    return true;
                }
            }
        }
        return false;
    }

    private void glide(FastPlayer p, int tick, int keys, float yaw) {
        if (!search.still()) {
            movement.world(search.world(tick));
        }
        p.yaw = yaw;
        movement.tick(p, keys);
    }

    private double crosses(WildArrival from, WildAim aim, int since) {
        FastPlayer was = at[since];
        for (int i = since; i < next.size; i++) {
            FastPlayer to = tried[i + 1];
            to.copyFrom(was);
            tick(to, from, next, i);
            if (aim.crossed(was.posY, to)) {
                next.size = i + 1;
                p.copyFrom(to);
                return aim.misses(ends, off, was.posX, was.posZ, p, aim instanceof WildBlip ? blips.free(was, next.yaws[i], next.keys[i]) : null);
            }
            was = to;
            if (search.leaves(to, from.tick + i + 1)) {
                break;
            }
        }
        p.copyFrom(was);
        return FAR;
    }

    private double steps(WildArrival from, WildTops.Top top, double least) {
        double[][] by = new double[way.size][WildTops.AXES];
        boolean bent = !(top instanceof WildAim);
        for (int step = 0; step < STEPS && misses(from, top, way, 0) < FAR && Arrays.stream(off).anyMatch(one -> one != 0.0); step++) {
            double[] was = ends.clone();
            double[] lacks = off.clone();
            double[][] sums = new double[WildTops.AXES][WildTops.AXES];
            for (int a = 0; a < WildTops.AXES; a++) {
                sums[a][a] = STIFF;
            }
            if (bent) {
                bends(top, by, sums, was);
            }
            for (int i = bent ? way.size : 0; i < way.size; i++) {
                next.takes(way);
                next.yaws[i] += NUDGE;
                boolean steady = way.keys[i] % FastMovement.JUMP != 0 && misses(from, top, next, i) < FAR;
                for (int a = 0; a < WildTops.AXES; a++) {
                    steady &= Math.abs(ends[a] - was[a]) < SMOOTH;
                }
                for (int a = 0; a < WildTops.AXES; a++) {
                    by[i][a] = steady ? (ends[a] - was[a]) / NUDGE : 0.0;
                    for (int b = 0; b <= a; b++) {
                        sums[a][b] += by[i][a] * by[i][b];
                    }
                }
            }
            solves(sums, lacks);
            double now = least;
            for (double size = 1.05; size > 0.01 && now >= least; size *= 0.45) {
                next.takes(way);
                for (int i = 0; i < way.size; i++) {
                    double turn = 0.0;
                    for (int a = 0; a < WildTops.AXES; a++) {
                        turn += by[i][a] * lacks[a];
                    }
                    next.yaws[i] -= (float) Math.max(-MOST_TURN, Math.min(MOST_TURN, turn * size));
                }
                now = misses(from, top, next, 0);
            }
            if (now >= least) {
                return least;
            }
            least = now;
            way.takes(next);
            states(from, 0);
            if (top.holds(at[way.size])) {
                return least;
            }
        }
        return least;
    }

    private void bends(WildTops.Top top, double[][] by, double[][] sums, double[] was) {
        FastPlayer start = at[way.size - 1];
        int end = top.off(start.posX, start.posZ) > 0.0 ? way.size - 1 : way.size;
        bend.follows(at, end);
        for (int i = 0; i < way.size; i++) {
            by[i][0] = i < end && was[0] != 0.0 ? bend.placeX[i] : 0.0;
            by[i][1] = i < end && was[1] != 0.0 ? bend.placeZ[i] : 0.0;
            for (int a = 0; a < 2; a++) {
                for (int b = 0; b <= a; b++) {
                    sums[a][b] += by[i][a] * by[i][b];
                }
            }
        }
    }

    static void solves(double[][] sums, double[] out) {
        for (int a = 0; a < out.length; a++) {
            for (int b = 0; b <= a; b++) {
                double left = sums[a][b];
                for (int c = 0; c < b; c++) {
                    left -= sums[a][c] * sums[b][c];
                }
                sums[a][b] = a == b ? Math.sqrt(Math.max(left, STIFF * STIFF)) : left / sums[b][b];
            }
            for (int c = 0; c < a; c++) {
                out[a] -= sums[a][c] * out[c];
            }
            out[a] /= sums[a][a];
        }
        for (int a = out.length - 1; a >= 0; a--) {
            for (int c = a + 1; c < out.length; c++) {
                out[a] -= sums[c][a] * out[c];
            }
            out[a] /= sums[a][a];
        }
    }

    private double misses(WildArrival from, WildTops.Top top, WildWay way, int since) {
        p.copyFrom(at[since]);
        double x = p.posX;
        double y = p.posY;
        double z = p.posZ;
        for (int i = since; i < way.size; i++) {
            x = p.posX;
            y = p.posY;
            z = p.posZ;
            before.copyFrom(p);
            tick(p, from, way, i);
        }
        if (!top.crossed(y, p) || search.leaves(p, from.tick + way.size)) {
            return FAR;
        }
        int last = way.size - 1;
        return top.misses(ends, off, x, z, p, blips.free(before, way.yaws[last], way.keys[last]));
    }
}
