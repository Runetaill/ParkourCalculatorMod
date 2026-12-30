package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

final class StepLeap {

    private static final double COASTS = 10.0;
    private static final double BRAKES = 3.0;
    private static final double LADDER = 0.15;
    private static final double OUTSIDE = 0.1;
    static final int MOST_LEGS = 4;
    private static final int KNOTS = 6;
    static final int MOST = 140;
    private static final int STOPS = 3;
    private static final int FLIGHT = KNOTS - 3;
    private static final int FORWARD = FastMovement.W | FastMovement.SPRINT;
    private static final int LEFT = FORWARD | FastMovement.A;
    private static final int RIGHT = FORWARD | FastMovement.D;
    private static final int[] RUNS = {FORWARD, FORWARD, FORWARD, LEFT, RIGHT, FastMovement.W, 0, FastMovement.S};
    private static final int[] FLIES = {FORWARD, FORWARD, FORWARD, FORWARD, LEFT, LEFT, RIGHT, RIGHT, RIGHT, FastMovement.W, 0, FastMovement.S};
    private static final int CORRECTS = 3;
    private static final double SPREAD = 20.0;
    private static final double BENDS = 15.0;
    private static final double CURVE = 40.0;
    private static final double CURVES = 0.4;
    private static final double EDGES = 0.4;
    private static final double HURRIES = 0.7;
    private static final double RUNS_UP = 0.4;
    private static final double ASIDE = 0.1;
    private static final double SWAYS = 0.6;
    private static final int SWAY_TICKS = 2;
    private static final double SWIMS = 0.6;
    private static final int SWIM_TICKS = 16;
    private static final double SWIM_SPREAD = 10.0;
    private static final double CLIMBS = 0.5;
    private static final double FARTHEST = 3.0;
    private static final double MOST_TURN = 60.0;
    private static final double DEG = 180.0 / Math.PI;
    private static final double INSIDE = 0.1;
    private static final int STALE = 200;
    private static final int CLIMBS_MOST = 40;
    private static final int WALKS = 60;
    private static final double WEAK = 0.5;
    private static final double KICK = 0.3F;
    private static final double LIFT = 0.04;
    static final double FASTEST = 0.28;
    private static final double PACES = 0.01;
    private static final int WADES = 4;
    private static final int DIPS = 2;
    static final double SWIFT = 0.15;
    private static final double STEPS = 0.6;
    private static final double NEAR = 1.0;
    private static final int STROLLS = 8;
    private static final int GOES_ON = 800;
    private static final int KICKED = 200;
    private static final int[] LONGER = {1, 1, 1, 4, 16};
    private static final int DONE = -1;
    private static final int MISSED = -2;
    private static final int LANDED = -3;
    private static final double MOST_MISS = 1.0;
    private static final int NEARS = 4;
    private static final double[] SPREADS = spreads(new SplittableRandom(1L), 4096);

    static final class Near {
        final int[] keys;
        final float[] yaws;
        final double miss;

        private Near(int[] keys, float[] yaws, double miss) {
            this.keys = keys;
            this.yaws = yaws;
            this.miss = miss;
        }
    }

    private static final class Plan {
        private final double[] turns = new double[KNOTS];
        private int leaves;
        private int runs;
        private int jumps;
        private int flies;
        private int span;
        private boolean leaps;
        private boolean edge;
        private boolean climbs;
        private boolean slides;
        private boolean swims;
        private boolean walks;
        private double sway;
        private double walkX;
        private double walkZ;
        private double ahead;

        private void copies(Plan other) {
            System.arraycopy(other.turns, 0, turns, 0, KNOTS);
            leaves = other.leaves;
            runs = other.runs;
            jumps = other.jumps;
            flies = other.flies;
            span = other.span;
            leaps = other.leaps;
            edge = other.edge;
            climbs = other.climbs;
            slides = other.slides;
            swims = other.swims;
            walks = other.walks;
            sway = other.sway;
            walkX = other.walkX;
            walkZ = other.walkZ;
            ahead = other.ahead;
        }
    }

    static final class Leg {
        final StepLand.Node to;
        double[][] pads;
        ToDoubleFunction<FastPlayer> lacks;
        double[][] presses;
        final double springs;
        double[] onward;
        StepLand.Node next;
        double pace;
        double eased = 1.0;

        Leg(StepLand.Node to, double[][] pads, double springs) {
            this.to = to;
            this.pads = pads;
            this.presses = pads;
            this.springs = springs;
        }
    }

    interface Landing {
        boolean takes(FastPlayer p, int ticks);
    }

    private StepArrival from;
    private StepLand.Node edge;
    private Leg[] legs;
    private Landing landing;
    private int longest;
    private StepWorlds worlds;
    private final SplittableRandom random;
    private Movement189 movement;
    private final FastPlayer p = new FastPlayer();
    private final FastPlayer ready = new FastPlayer();
    private final Plan plan = new Plan();
    private final Plan best = new Plan();
    private final double[] placeX = new double[MOST + 1];
    private final double[] placeZ = new double[MOST + 1];
    private final double[] speedX = new double[MOST + 1];
    private final double[] speedZ = new double[MOST + 1];
    private final int[] knots = new int[MOST];
    private final double[] shares = new double[MOST];
    private final double[] missX = new double[KNOTS];
    private final double[] missZ = new double[KNOTS];
    private double offX;
    private double offZ;
    private double miss;
    private int missed;
    private double brakes;
    private int leg;
    private FastPlayer base;
    private int since;
    private StepLand.Node stand;
    private final Plan[] landings = plans();
    private final Plan[] goods = plans();
    private final double[] nexts = new double[MOST_LEGS];
    private final long[] ends = new long[MOST_LEGS];
    private double near;
    private int stale;
    private double pace;
    private double risen;
    private double sprung;
    private boolean slow;
    private int span;
    final int[] landed = new int[MOST_LEGS];
    final FastPlayer[] bounced = new FastPlayer[MOST_LEGS];
    final int[] keys = new int[MOST];
    final float[] yaws = new float[MOST];
    private int walked;
    long played;
    final List<Near> nears = new ArrayList<Near>();
    double closest;
    private Map<String, Integer> stops;
    int landedAt;

    private static Plan[] plans() {
        Plan[] out = new Plan[MOST_LEGS];
        for (int i = 0; i < MOST_LEGS; i++) {
            out[i] = new Plan();
        }
        return out;
    }

    StepLeap(long seed) {
        this.random = new SplittableRandom(seed);
    }

    boolean lands(StepWorlds worlds, StepArrival from, StepLand.Node edge, Leg[] legs, int longest, long ticks, BooleanSupplier stop, Landing landing) {
        this.worlds = worlds;
        this.movement = Movement189.on(worlds.at(from.tick));
        this.from = from;
        this.edge = edge;
        this.legs = legs;
        this.landing = landing;
        this.longest = longest;
        long until = played + ticks;
        misses(Double.MAX_VALUE);
        stops = RouteWhy.on() ? new HashMap<String, Integer>() : null;
        double last = Double.MAX_VALUE;
        int corrects = 0;
        leg = 0;
        ends[0] = until;
        starts();
        while (played < until && longest > 0 && !stop.getAsBoolean()) {
            if (corrects == 0) {
                last = Double.MAX_VALUE;
                if (leg > 0 && played >= ends[leg]) {
                    returns();
                }
                if (stale > STALE) {
                    stale = 0;
                    near = Double.MAX_VALUE;
                }
                if (near < Double.MAX_VALUE && random.nextDouble() < CLIMBS) {
                    changes(near);
                    if (!steps()) {
                        continue;
                    }
                } else {
                    if (!walks()) {
                        continue;
                    }
                    aims();
                }
            }
            int out = flies();
            if (out == DONE) {
                return true;
            }
            plan.edge = false;
            if (out == LANDED) {
                landings[leg].copies(plan);
                goesOn();
                corrects = 0;
                continue;
            }
            if (stops != null) {
                stops.merge(stopped(), 1, Integer::sum);
            }
            corrects++;
            stale++;
            double off = legs[leg].to.boosts() && legs[leg].onward != null && !slow ? OUTSIDE + pace + miss : miss;
            if (off < near) {
                stale = 0;
                near = off;
                closest = leg == legs.length - 1 ? Math.min(closest, miss) : closest;
                best.copies(plan);
            }
            if (corrects > CORRECTS || miss > FARTHEST || miss == 0.0 || miss > last * 0.8 || !corrects(0.001 + 0.15 * random.nextDouble())) {
                corrects = 0;
            }
            last = miss;
            misses();
        }
        return false;
    }

    private String stopped() {
        return p.onGround ? String.format(Locale.ROOT, "on (%d %.2f %d)", (int) Math.floor(p.posX), p.posY, (int) Math.floor(p.posZ))
                : p.inWeb ? "in a cobweb" : p.inWater ? "in water" : p.collidedHorizontally ? "falling past along a wall" : "falling past";
    }

    String stops() {
        int all = stops.values().stream().mapToInt(Integer::intValue).sum();
        return stops.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(STOPS)
                .map(end -> end.getValue() * 100 / all + " % " + end.getKey()).collect(Collectors.joining(", ", all + " tries end ", ""));
    }

    void misses(double closest) {
        this.closest = closest;
        nears.clear();
    }

    private void misses() {
        if (leg < legs.length - 1 || miss > MOST_MISS || miss == 0.0) {
            return;
        }
        int ticks = walked + missed + (legs[leg].to.slime ? 0 : 1);
        Near worst = null;
        for (Near one : nears) {
            if (one.keys.length == ticks) {
                worst = one;
                break;
            }
            worst = worst == null || one.miss > worst.miss ? one : worst;
        }
        boolean full = worst != null && worst.keys.length == ticks || nears.size() == NEARS;
        if (full && worst.miss <= miss) {
            return;
        }
        if (full) {
            nears.remove(worst);
        }
        nears.add(new Near(Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks), miss));
    }

    private void starts() {
        base = leg == 0 ? from.player : bounced[leg - 1];
        since = leg == 0 ? 0 : landed[leg - 1];
        stand = leg == 0 ? from.node : legs[leg - 1].to;
        ready.copyFrom(base);
        walked = since;
        pace = legs[leg].pace * (legs[leg].eased + (1.0 - legs[leg].eased) * random.nextDouble());
        near = Double.MAX_VALUE;
        nexts[leg] = Double.MAX_VALUE;
        stale = 0;
        risen = Double.NaN;
    }

    private void goesOn() {
        leg++;
        starts();
        ends[leg] = Math.min(ends[leg - 1], played + (stand.boosts() ? KICKED : GOES_ON * LONGER[random.nextInt(LONGER.length)]));
    }

    private void returns() {
        double off = near;
        while (leg > 0 && played >= ends[leg]) {
            leg--;
            boolean better = off < nexts[leg];
            double next = better ? off : nexts[leg];
            if (better) {
                goods[leg].copies(landings[leg]);
            }
            starts();
            nexts[leg] = next;
            off = next;
        }
        near = nexts[leg];
        if (near < Double.MAX_VALUE) {
            best.copies(goods[leg]);
        }
    }

    private int reaches(Leg next, double x, double z, int ticks) {
        boolean bounces = next.to.slime;
        if (next.to.boosts() ? !kicked(next.to) : next.to.dips() ? !dives(next.to) : next.to.hangs() ? !grips(next.to) : !p.onGround || p.posY != next.to.height || !inside(next.to, bounces ? p.posX : x, bounces ? p.posZ : z)) {
            return MISSED;
        }
        if (!next.to.hangs() && !next.to.boosts() && !next.to.dips() && p.motionY < next.springs) {
            miss = Math.max(miss, WEAK);
            return MISSED;
        }
        double slow = next.lacks != null ? next.lacks.applyAsDouble(p) : next.onward == null ? 0.0 : needs(next) - p.motionX * next.onward[0] - p.motionZ * next.onward[1];
        if (slow > 0.0) {
            return tooSlow(slow);
        }
        if (ticks >= longest) {
            return MISSED;
        }
        bounced[leg] = p.copy();
        landed[leg] = ticks;
        return LANDED;
    }

    private int tooSlow(double lacks) {
        slow = true;
        miss = OUTSIDE + lacks;
        offX = 0.0;
        offZ = 0.0;
        return MISSED;
    }

    private boolean walks() {
        StepLand.Node edge = edge();
        plan.walks = edge == stand ? leg == 0 && base.onGround && legs[leg].pace > 0.0 && random.nextDouble() < RUNS_UP
                : !hanging() && !(inside(edge, base.posX, base.posZ) && random.nextInt(3) > 0);
        plan.walkX = edge.region[0] + (edge.region[1] - edge.region[0]) * random.nextDouble();
        plan.walkZ = edge.region[2] + (edge.region[3] - edge.region[2]) * random.nextDouble();
        return steps();
    }

    private boolean floods(double x, double y, double z) {
        return worlds.at(from.tick + walked).at((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z)).has(BlockKind.WATER);
    }

    private StepLand.Node edge() {
        return leg == 0 ? edge : stand;
    }

    private boolean steps() {
        ready.copyFrom(base);
        walked = since;
        if (!plan.walks) {
            return true;
        }
        for (int i = 0; i < WALKS && walked < longest - 1; i++) {
            if (Math.abs(ready.posX + ready.motionX - plan.walkX) < 0.3 && Math.abs(ready.posZ + ready.motionZ - plan.walkZ) < 0.3) {
                return true;
            }
            plays(ready, from.tick, FORWARD, toward(ready.posX, ready.posZ, plan.walkX, plan.walkZ));
            if (ready.posY < edge().height - 1.0) {
                return false;
            }
        }
        return false;
    }

    private void plays(FastPlayer player, int tick, int key, float yaw) {
        keys[walked] = key;
        yaws[walked] = yaw;
        worlds.tick(movement, player, tick + walked, key, yaw);
        walked++;
        played++;
    }

    private static float toward(double fromX, double fromZ, double... to) {
        return (float) (Math.atan2(fromX - to[0], to[1] - fromZ) * DEG);
    }

    private static double[] spreads(SplittableRandom random, int count) {
        double[] out = new double[count];
        for (int i = 0; i < count; i++) {
            out[i] = Math.sqrt(-2.0 * Math.log(1.0 - random.nextDouble())) * Math.cos(2.0 * Math.PI * random.nextDouble());
        }
        return out;
    }

    private double spread() {
        return SPREADS[random.nextInt(SPREADS.length)];
    }

    private static double aside(int keys) {
        return keys == LEFT ? 45.0 : keys == RIGHT ? -45.0 : keys == FastMovement.S ? 180.0 : 0.0;
    }

    private void aims() {
        boolean springs = (ready.onGround || stand.boosts()) && ready.motionY > 0.1;
        double[] at = on(legs[leg].pads);
        double aim = toward(ready.posX, ready.posZ, at);
        plan.climbs = false;
        plan.slides = false;
        plan.swims = legs[leg].to.boosts() && random.nextBoolean();
        plan.edge = !springs && random.nextDouble() < EDGES;
        plan.ahead = 0.5 + 1.5 * random.nextDouble();
        plan.leaves = springs ? random.nextInt(4) > 0 ? 0 : random.nextInt(3) : random.nextInt(3) > 0 ? random.nextInt(4) : random.nextInt(13);
        boolean rises = stand.boosts() && random.nextDouble() < SWIMS;
        if (rises) {
            plan.leaves = random.nextInt(SWIM_TICKS);
        }
        plan.leaps = springs ? random.nextInt(8) == 0 : random.nextInt(6) > 0;
        plan.runs = RUNS[random.nextInt(RUNS.length)];
        plan.flies = FLIES[random.nextInt(FLIES.length)];
        plan.jumps = random.nextInt(8) > 0 ? FORWARD : plan.flies;
        double speed = springs ? ready.motionY : StepLand.JUMP;
        double rise = legs[leg].to.height - ready.posY;
        if (rise != risen || speed != sprung) {
            risen = rise;
            sprung = speed;
            span = flight(rise, speed) / FLIGHT + 1;
        }
        plan.span = span;
        boolean hurries = !springs && ready.onGround && legs[leg].pace > 0.0 && random.nextDouble() < HURRIES;
        plan.sway = 0.0;
        if (hurries) {
            plan.sway = random.nextDouble() < SWAYS ? 180.0 * random.nextDouble() - 90.0 + (random.nextInt(4) > 0 ? 0.0 : 90.0) : 0.0;
            plan.edge = true;
            plan.leaps = true;
            plan.runs = FORWARD;
            plan.jumps = FORWARD;
        }
        turns(aim);
        plan.turns[0] += hurries || random.nextInt(6) > 0 ? 0.0 : 180.0;
        if (rises && random.nextDouble() < SWIMS) {
            plan.turns[0] = 90.0 * random.nextInt(4) + SWIM_SPREAD * spread();
            plan.runs = FORWARD;
        }
        if (hanging()) {
            if (legs[leg].to.height > ready.posY && random.nextInt(4) > 0) {
                climbs(aim);
            } else {
                drops();
            }
        }
    }

    private void drops() {
        plan.edge = false;
        plan.leaps = false;
        plan.leaves = random.nextBoolean() ? 1 + random.nextInt(10) : 0;
        plan.runs = random.nextInt(4) > 0 ? FastMovement.W | FastMovement.SNEAK : FastMovement.SNEAK;
        if (random.nextInt(3) > 0) {
            double turn = 90.0 * random.nextInt(4);
            for (int i = 0; i < KNOTS; i++) {
                plan.turns[i] = turn + 5.0 * spread();
            }
            plan.flies = FORWARD;
        }
    }

    private void climbs(double aim) {
        plan.edge = true;
        plan.climbs = true;
        plan.slides = random.nextBoolean();
        plan.leaps = false;
        plan.runs = FORWARD;
        plan.ahead = 0.4 * random.nextDouble() - 0.1;
        plan.turns[0] = 90.0 * random.nextInt(4) + 5.0 * spread();
        if (random.nextBoolean()) {
            plan.turns[0] = aim + SPREAD * spread();
        }
    }

    private void turns(double aim) {
        double curve = random.nextDouble() < CURVES ? CURVE * spread() : 0.0;
        double middle = random.nextBoolean() ? (KNOTS + 1) / 2.0 : 1.0;
        for (int i = 0; i < KNOTS; i++) {
            int key = i == 0 ? plan.runs : i == 1 ? plan.jumps : plan.flies;
            plan.turns[i] = aim + aside(key) + spread() * (i == 0 ? SPREAD : BENDS) + curve * (i - middle);
        }
    }

    private double[] on(double[][] pads) {
        double[] pad = pads[random.nextInt(pads.length)];
        return new double[]{within(pad[0], pad[1]), within(pad[2], pad[3])};
    }

    private double within(double least, double most) {
        return least + (most - least) * (INSIDE + (1.0 - 2.0 * INSIDE) * random.nextDouble());
    }

    private void changes(double off) {
        plan.copies(best);
        double step = Math.min(40.0, 3.0 + 12.0 * off) * random.nextDouble() * 1.5;
        for (int i = 0; i < KNOTS; i++) {
            plan.turns[i] += random.nextBoolean() ? step * spread() : 0.0;
        }
        plan.sway += plan.sway != 0.0 && random.nextBoolean() ? step * spread() : 0.0;
        if (plan.walks && random.nextBoolean()) {
            plan.walkX += ASIDE * spread();
            plan.walkZ += ASIDE * spread();
        }
        switch (random.nextInt(8)) {
            case 0:
                plan.leaves = Math.max(0, plan.leaves - 1);
                break;
            case 1:
                plan.leaves++;
                break;
            case 2:
                plan.runs = RUNS[random.nextInt(RUNS.length)];
                break;
            case 3:
                plan.flies = FLIES[random.nextInt(FLIES.length)];
                break;
            default:
        }
    }

    private double needs(Leg kick) {
        if (kick.next == null || kick.pace <= 0.0) {
            return pace;
        }
        int ticks = flight(kick.next, p.posY);
        double still = carries(0.0, ticks);
        double gap = HopRects.gap(new double[]{p.posX, p.posX, p.posZ, p.posZ}, kick.next.floor);
        return pace / kick.pace * (gap - still) / (carries(1.0, ticks) - still);
    }

    private static int flight(StepLand.Node next, double from) {
        if (!next.boosts() && !next.dips()) {
            return flight(next.height - from, KICK) - 2;
        }
        double y = from;
        double vy = KICK;
        int ticks = 0;
        int last = 0;
        while (vy > 0.0 || floats(next, y, vy)) {
            y += vy;
            vy = StepFlight.falling(vy);
            ticks++;
            last = floats(next, y, vy) ? ticks : last;
        }
        return last;
    }

    static double pace(double gap, StepLand.Node next, double from) {
        int ticks = flight(next, from);
        double out = 0.0;
        while (out < FASTEST && carries(out, ticks) < gap) {
            out += PACES;
        }
        return out;
    }

    private static double carries(double speed, int ticks) {
        double out = 0.0;
        for (int i = 0; i < ticks; i++) {
            out += speed + MovementRules.SPRINT_AIR_PUSH;
            speed = (speed + MovementRules.SPRINT_AIR_PUSH) * MovementRules.AIR_DRAG;
        }
        return out;
    }

    private static int flight(double rise, double speed) {
        double y = 0.0;
        double vy = speed;
        int ticks = 0;
        while (ticks < 80 && (vy > 0.0 || y + vy >= rise)) {
            y += vy;
            vy = StepFlight.falling(vy);
            ticks++;
        }
        return ticks + 2;
    }

    private int flies() {
        p.copyFrom(ready);
        keeps(0);
        miss = Double.MAX_VALUE;
        missed = 0;
        slow = false;
        Leg next = legs[leg];
        boolean kicks = next.to.boosts();
        boolean dives = next.to.dips();
        boolean wet = kicks || dives || stand.boosts() || stand.dips();
        double low = Math.min(p.posY, next.to.height) - 3.0;
        boolean waits = plan.edge;
        int wades = 0;
        boolean soaked = !wet && ready.onGround && ready.motionY > 0.1 && floods(p.posX, p.posY, p.posZ);
        boolean dips = next.to.slime && floods(next.to.x, next.to.height, next.to.z);
        for (int n = 0; walked + n < longest; n++) {
            if (waits && (n >= (plan.climbs ? CLIMBS_MOST : 14) || (plan.climbs ? p.posY >= next.to.height - plan.ahead : p.onGround && leaves()))) {
                plan.leaves = n;
                waits = false;
            }
            plan.leaves = waits ? n + 1 : plan.leaves;
            int left = plan.leaves;
            int knot = n < left ? 0 : 1;
            double share = 0.0;
            if (n > left) {
                double at = (n - left - 1) / (double) plan.span;
                int k = Math.min(FLIGHT - 1, (int) at);
                share = Math.min(1.0, at - k);
                knot = 2 + k;
            }
            float yaw = (float) (share == 0.0 ? plan.turns[knot] : plan.turns[knot] * (1.0 - share) + plan.turns[knot + 1] * share);
            yaw += n < Math.min(left, SWAY_TICKS) ? (float) (n == 0 ? plan.sway : -plan.sway) : 0.0F;
            boolean caught = !p.onGround && grips(next.to);
            boolean slides = !caught && plan.slides && n < left && !p.onGround && !p.collidedHorizontally && p.motionY <= 0.0 && StepWorlds.climbs(p, worlds.at(from.tick));
            if (caught || slides) {
                yaw = clings();
            }
            int key = caught || slides ? LEFT | FastMovement.SNEAK : n < left ? plan.climbs && !p.collidedHorizontally && p.motionY <= 0.0 ? plan.runs ^ FastMovement.SPRINT | FastMovement.SNEAK : plan.runs : n == left && plan.leaps ? plan.jumps | FastMovement.JUMP : plan.flies;
            key |= soaked || wet && p.inWater ? FastMovement.JUMP : 0;
            if (plan.swims && (p.inWater || !p.onGround) && soaks(next.to)) {
                yaw = toward(p.posX, p.posZ, on(next.presses));
                key = FORWARD | FastMovement.JUMP;
            }
            double x = p.posX;
            double y = p.posY;
            double z = p.posZ;
            boolean ground = p.onGround;
            keys[walked + n] = key;
            yaws[walked + n] = yaw;
            knots[n] = knot;
            shares[n] = share;
            worlds.tick(movement, p, from.tick + walked + n, key, yaw);
            keeps(n + 1);
            played++;
            wades += p.inWater ? 1 : 0;
            soaked &= p.inWater;
            if (p.posY < low || p.inWeb || p.inWater && !wet && !soaked && !dips || next.onward != null && (next.pace > SWIFT ? wades > DIPS : !plan.swims && wades > WADES)) {
                return MISSED;
            }
            double height = next.to.height;
            boolean hangs = next.to.hangs();
            boolean bounces = next.to.slime;
            boolean sinks = dives && !floats(next.to, p.posY, p.motionY);
            if (!sinks && (kicks || dives ? p.posY > height - StepBlocks.SOAKED && p.posY < height + 1.0 - StepBlocks.WET : hangs ? y >= height && y < height + 1.0 : !ground && y >= height && p.posY <= height + 1.0e-9)) {
                for (double[] pad : next.pads) {
                    boolean after = bounces || kicks || dives;
                    misses(pad, after ? p.posX : x, after ? p.posZ : z, after ? n + 1 : n, hangs);
                }
            }
            if (p.onGround ? !waits && (!ground || n > left) : kicks ? kicked(next.to) : dives ? dives(next.to) : grips(next.to) || (p.medium & Movement189.MEDIUM_LADDER) != 0 && (hangs || !hanging() || n > 0)) {
                if (leg < legs.length - 1) {
                    return reaches(next, x, z, walked + n + 1);
                }
                boolean stands = p.onGround;
                double lacks = stands && next.lacks != null && p.posY == height && inside(next.to, p.posX, p.posZ) ? next.lacks.applyAsDouble(p) : 0.0;
                if (lacks > 0.0) {
                    return tooSlow(lacks);
                }
                if (landing.takes(p, walked + n + 1) || stands && !hangs && !bounces && Math.abs(p.posY - height) < STEPS && strolls(next, n + 1)) {
                    return DONE;
                }
                if (stands) {
                    miss = p.motionY < next.springs ? Math.max(miss, WEAK) : miss;
                    return MISSED;
                }
                if (dives) {
                    return MISSED;
                }
            }
            if (sinks && !p.inWater || !p.onGround && !waits && !hangs && !hanging() && p.motionY < 0.0 && p.posY < height - (kicks || dives ? StepBlocks.SOAKED : STEPS) && (p.medium & Movement189.MEDIUM_LADDER) == 0) {
                return MISSED;
            }
        }
        return MISSED;
    }

    private void keeps(int n) {
        placeX[n] = p.posX;
        placeZ[n] = p.posZ;
        speedX[n] = p.motionX;
        speedZ[n] = p.motionZ;
    }

    private boolean strolls(Leg last, int since) {
        double[] pad = last.pads[0];
        double least = Double.MAX_VALUE;
        for (double[] one : last.pads) {
            double off = Far.of(Math.max(0.0, Math.max(one[0] - p.posX, p.posX - one[1])), Math.max(0.0, Math.max(one[2] - p.posZ, p.posZ - one[3])));
            if (off < least) {
                least = off;
                pad = one;
            }
        }
        if (least > NEAR) {
            return false;
        }
        double x = Math.max(pad[0] + INSIDE * (pad[1] - pad[0]), Math.min(pad[1] - INSIDE * (pad[1] - pad[0]), p.posX));
        double z = Math.max(pad[2] + INSIDE * (pad[3] - pad[2]), Math.min(pad[3] - INSIDE * (pad[3] - pad[2]), p.posZ));
        for (int n = since; n < since + STROLLS && walked + n < longest && p.posY > last.to.height - STEPS; n++) {
            keys[walked + n] = FastMovement.W;
            yaws[walked + n] = toward(p.posX + p.motionX, p.posZ + p.motionZ, x, z);
            worlds.tick(movement, p, from.tick + walked + n, keys[walked + n], yaws[walked + n]);
            played++;
            if (p.onGround && landing.takes(p, walked + n + 1)) {
                return true;
            }
        }
        return false;
    }

    private static double slowed(double speed) {
        return Math.max(-LADDER, Math.min(LADDER, speed));
    }

    private float clings() {
        int x = (int) Math.floor(p.posX);
        int y = (int) Math.floor(p.posY);
        int z = (int) Math.floor(p.posZ);
        double restX = p.posX + COASTS * p.motionX;
        double restZ = p.posZ + COASTS * p.motionZ;
        FastWorld world = worlds.at(from.tick);
        double wallX = x + 0.5;
        double wallZ = z + 0.5;
        double least = Double.MAX_VALUE;
        for (int side = 2; side <= 5; side++) {
            int wayX = side == 4 ? 1 : side == 5 ? -1 : 0;
            int wayZ = side == 2 ? 1 : side == 3 ? -1 : 0;
            double off = 0.5 - wayX * (restX - x - 0.5) - wayZ * (restZ - z - 0.5);
            if (off < least && (world.at(x + wayX, y, z + wayZ).boxCount > 0 || world.at(x, y, z).boxCount > 0 && world.at(x, y, z).meta == side)) {
                least = off;
                wallX = x + 0.5 + wayX;
                wallZ = z + 0.5 + wayZ;
            }
        }
        return toward(restX, restZ, wallX, wallZ) + 45.0F;
    }

    private boolean grips(StepLand.Node to) {
        return to.hangs() && inside(to, p.posX, p.posZ) && p.posY >= to.height && p.posY < to.height + 1.0;
    }

    private boolean kicked(StepLand.Node to) {
        return p.inWater && p.motionY >= KICK && soaks(to);
    }

    private boolean dives(StepLand.Node to) {
        return p.inWater && soaks(to);
    }

    private static boolean floats(StepLand.Node pool, double from, double speed) {
        double low = pool.height - (pool.dip == null ? pool.deep : pool.dip.deep) - StepBlocks.SOAKED;
        double y = from;
        for (double vy = speed + LIFT; vy < 0.0 && y > low; vy = vy * MovementRules.WATER_DRAG - MovementRules.WATER_GRAVITY + LIFT) {
            y += vy;
        }
        return y > low;
    }

    private boolean soaks(StepLand.Node to) {
        return p.posX >= to.floor[0] && p.posX <= to.floor[1] && p.posZ >= to.floor[2] && p.posZ <= to.floor[3];
    }

    private boolean leaves() {
        return !inside(edge(), p.posX + plan.ahead * p.motionX, p.posZ + plan.ahead * p.motionZ);
    }

    private static boolean inside(StepLand.Node node, double x, double z) {
        return x >= node.region[0] && x <= node.region[1] && z >= node.region[2] && z <= node.region[3];
    }

    private boolean hanging() {
        return !base.onGround && stand.hangs();
    }

    private void misses(double[] pad, double x, double z, int ticks, boolean hangs) {
        double dx = x < pad[0] ? pad[0] - x : x > pad[1] ? pad[1] - x : 0.0;
        double dz = z < pad[2] ? pad[2] - z : z > pad[3] ? pad[3] - z : 0.0;
        double off = Far.of(dx, dz) + (hangs ? OUTSIDE : 0.0);
        boolean inside = hangs && off <= OUTSIDE;
        if (inside) {
            double toX = p.posX + BRAKES * slowed(p.motionX);
            double toZ = p.posZ + BRAKES * slowed(p.motionZ);
            dx = toX < pad[0] ? pad[0] - toX : toX > pad[1] ? pad[1] - toX : 0.0;
            dz = toZ < pad[2] ? pad[2] - toZ : toZ > pad[3] ? pad[3] - toZ : 0.0;
            off = Math.min(OUTSIDE, OUTSIDE * Far.of(dx, dz));
        }
        if (off < miss) {
            miss = off;
            offX = dx;
            offZ = dz;
            missed = ticks;
            brakes = inside ? BRAKES : 0.0;
        }
    }

    private void slopes() {
        Arrays.fill(missX, 0.0);
        Arrays.fill(missZ, 0.0);
        double cut = movement.rules().speedCut;
        double restX = brakes;
        double restZ = brakes;
        boolean movesX = true;
        boolean movesZ = true;
        for (int n = missed - 1; n >= 0 && (movesX || movesZ); n--) {
            double dx = placeX[n + 1] - placeX[n];
            double dz = placeZ[n + 1] - placeZ[n];
            boolean freeX = speedX[n + 1] != 0.0 && Math.abs(dx) > 1.0e-7;
            boolean freeZ = speedZ[n + 1] != 0.0 && Math.abs(dz) > 1.0e-7;
            double keptX = Math.abs(speedX[n]) < cut ? 0.0 : speedX[n];
            double keptZ = Math.abs(speedZ[n]) < cut ? 0.0 : speedZ[n];
            double pushX = freeX ? dx - keptX : 0.0;
            double pushZ = freeZ ? dz - keptZ : 0.0;
            if (freeX != freeZ && walked + n < MOST) {
                int key = keys[walked + n];
                double turn = yaws[walked + n] / DEG;
                double sin = Math.sin(turn);
                double cos = Math.cos(turn);
                int forward = ((key & FastMovement.W) != 0 ? 1 : 0) - ((key & FastMovement.S) != 0 ? 1 : 0);
                int strafe = ((key & FastMovement.A) != 0 ? 1 : 0) - ((key & FastMovement.D) != 0 ? 1 : 0);
                double headX = strafe * cos - forward * sin;
                double headZ = forward * cos + strafe * sin;
                if (freeX) {
                    pushZ = Math.abs(headX) < 0.1 ? 0.0 : pushX * headZ / headX;
                } else {
                    pushX = Math.abs(headZ) < 0.1 ? 0.0 : pushZ * headX / headZ;
                }
            }
            movesX &= freeX;
            movesZ &= freeZ;
            if (movesX) {
                restX = 1.0 + speedX[n + 1] / dx * restX;
                slopes(missX, n, -pushZ / DEG * restX);
                restX = keptX != 0.0 ? restX : 0.0;
            }
            if (movesZ) {
                restZ = 1.0 + speedZ[n + 1] / dz * restZ;
                slopes(missZ, n, pushX / DEG * restZ);
                restZ = keptZ != 0.0 ? restZ : 0.0;
            }
        }
    }

    private void slopes(double[] out, int n, double push) {
        out[knots[n]] += push * (1.0 - shares[n]);
        if (shares[n] > 0.0) {
            out[knots[n] + 1] += push * shares[n];
        }
    }

    private boolean corrects(double margin) {
        slopes();
        double a = 1.0e-6;
        double b = 0.0;
        double d = 1.0e-6;
        for (int k = 0; k < KNOTS; k++) {
            a += missX[k] * missX[k];
            b += missX[k] * missZ[k];
            d += missZ[k] * missZ[k];
        }
        double wantX = offX + Math.signum(offX) * margin;
        double wantZ = offZ + Math.signum(offZ) * margin;
        double det = a * d - b * b;
        double byX = offX == 0.0 ? 0.0 : offZ == 0.0 ? wantX / a : (d * wantX - b * wantZ) / det;
        double byZ = offZ == 0.0 ? 0.0 : offX == 0.0 ? wantZ / d : (a * wantZ - b * wantX) / det;
        if (!(Math.abs(byX) < 1.0e6 && Math.abs(byZ) < 1.0e6)) {
            return false;
        }
        for (int k = 0; k < KNOTS; k++) {
            plan.turns[k] += Math.max(-MOST_TURN, Math.min(MOST_TURN, missX[k] * byX + missZ[k] * byZ));
        }
        return true;
    }
}
