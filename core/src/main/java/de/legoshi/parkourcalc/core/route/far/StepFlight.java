package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.hop.HopRunup;
import de.legoshi.parkourcalc.core.route.hop.HopShade;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

final class StepFlight {

    static final double RISE = falling(MovementRules.LADDER_CLIMB);
    static final double DROP = falling(0.0);
    private static final double RUN = 0.36;
    private static final double HOPS = 0.29;
    private static final double EASY = 0.5;
    private static final double QUICKER = 0.11;
    private static final double RUN_PUSH = 0.13;
    private static final double GRIP = 0.6 * MovementRules.AIR_DRAG;
    private static final double SLIME = 0.8F * MovementRules.AIR_DRAG;
    private static final double SWIM = 0.02;
    private static final double SINKS = 0.12;
    private static final double RISES = 0.35;
    private static final double SWUM = 0.2;
    private static final double PADDLE = 0.04;
    private static final double SHALLOW = 1.0 / 9.0;
    private static final double EDGE = 1.0e-7;
    private static final double SPARE = 0.02;
    private static final double KICK = 0.3;
    static final double LEAP = 0.04;
    static final double DIPS = 0.35;
    private static final double DRIFTS = 0.14;
    private static final double HIGHEST = 0.45;
    private static final double STEADY = 0.15;
    private static final int CARRIED = 8;
    private static final int LONGEST = 64;
    private static final double FASTEST = 0.3;
    private static final int STOPS = 8;

    private static final class Push {
        private final boolean east;
        private double speed;
        private double far;
        private int steps;

        private Push(boolean east) {
            this.east = east;
            this.speed = MovementRules.SPRINT_AIR_PUSH;
        }

        private Push(Push like) {
            this.east = like.east;
            this.speed = like.speed;
            this.far = like.far;
            this.steps = like.steps;
        }

        private void drifts(boolean wet) {
            far += speed;
            speed = wet ? speed * MovementRules.WATER_DRAG + SWIM : speed * MovementRules.AIR_DRAG + MovementRules.SPRINT_AIR_PUSH;
        }
    }

    private static final class Leg {
        private final StepPatch cells;
        private double y;
        private double vy;
        private double speed;
        private double drag;
        private double share = 1.0;
        private double lead;
        private int slides;
        private double far;
        private int steps;
        private Push off;
        private int tick;
        private boolean runs;
        private boolean wet;
        private boolean swims;
        private double soaked = Double.NEGATIVE_INFINITY;
        private double least = Double.NEGATIVE_INFINITY;
        private boolean blipped;
        private boolean blipsAgain;
        private double stop = Double.NEGATIVE_INFINITY;
        private double clear = Double.NaN;
        private StepWalls walls;

        private Leg(StepPatch cells) {
            this.cells = cells;
        }

        private Leg with(StepPatch cells) {
            Leg out = new Leg(cells);
            out.y = y;
            out.vy = vy;
            out.speed = speed;
            out.drag = drag;
            out.slides = slides;
            out.share = share;
            out.lead = lead;
            out.far = far;
            out.steps = steps;
            out.off = off == null ? null : new Push(off);
            out.tick = tick;
            out.runs = runs;
            out.wet = wet;
            out.swims = swims;
            out.soaked = soaked;
            out.least = least;
            out.blipped = blipped;
            out.clear = clear;
            out.walls = walls;
            return out;
        }
    }

    private final StepLand land;
    private final StepBlocks blocks;
    private final StepLand.Launch launch;
    private final StepLand.Node from;
    private final double run;
    private final double push;
    private final Deque<Leg> due = new ArrayDeque<Leg>();
    private final Map<StepLand.Node, Integer> bathed = new HashMap<StepLand.Node, Integer>();
    private final int shut;
    private final StepWalls[][] walls;
    private boolean rushed;

    StepFlight(StepLand land, StepLand.Launch launch) {
        this.launch = launch;
        this.shut = launch.shut;
        this.land = land;
        this.blocks = land.blocks;
        this.walls = blocks.shut(shut);
        this.from = launch.node;
        this.run = running(land.pace);
        this.push = RUN_PUSH * land.pace;
    }

    private StepWalls walls(double from, double to) {
        return blocks.walls(from, to, shut, walls);
    }

    static double running(double pace) {
        return RUN + QUICKER * Math.max(0.0, pace - 1.0);
    }

    static int needs(double gap, double pace) {
        double far = SPARE;
        double speed = running(pace) + RUN_PUSH * pace + MovementRules.SPRINT_JUMP_PUSH;
        double drag = GRIP;
        int ticks = 0;
        while (far < gap) {
            far += speed;
            speed = speed * drag + MovementRules.SPRINT_AIR_PUSH;
            drag = MovementRules.AIR_DRAG;
            ticks++;
        }
        return ticks;
    }

    static double kicks(StepLand.Node pool, StepLand.Node next) {
        if (next == null) {
            return Double.NEGATIVE_INFINITY;
        }
        double y = next.height - (next.dips() ? DIPS : next.swims() ? 1.0 : 0.0);
        double vy = KICK + LEAP;
        double far = MovementRules.HALF_WIDTH;
        for (int tick = 0; far < HopRects.gap(pool.region, HopRects.hull(next.rects)) || vy > 0.0; tick++) {
            y -= vy;
            vy = falling(vy);
            far += DRIFTS;
        }
        return Math.min(y, pool.height + HIGHEST);
    }

    static boolean reaches(FastPlayer kicked, StepLand.Node next) {
        return kicked.posY + apex(kicked.motionY + LEAP) >= next.height - (next.dips() ? next.deep + StepBlocks.WET : next.swims() ? StepBlocks.WET : 0.0);
    }

    static double falling(double vy) {
        return (vy - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
    }

    static double rests(double vy) {
        return Math.abs(vy) < MovementRules.SPEED_CUT_1_8 ? 0.0 : vy;
    }

    static double[] offSlime(int ticks, double pace) {
        double push = offSlime(pace);
        double carry = 0.0;
        double reach = 0.0;
        double kept = 1.0;
        double speed = 0.0;
        for (int tick = 0; tick < ticks; tick++) {
            double drag = tick == 0 ? SLIME : MovementRules.AIR_DRAG;
            speed += tick == 0 ? push : MovementRules.SPRINT_AIR_PUSH;
            carry += kept;
            reach += speed;
            kept *= drag;
            speed *= drag;
        }
        return new double[]{carry, reach};
    }

    static double fastest(double bounce, double pace) {
        double speed = (running(pace) + RUN_PUSH * pace + MovementRules.SPRINT_JUMP_PUSH) * GRIP;
        for (double vy = falling(DROP); vy > -bounce; vy = falling(vy)) {
            speed = (speed + MovementRules.SPRINT_AIR_PUSH) * MovementRules.AIR_DRAG;
        }
        return speed;
    }

    static double most(int ticks, double pace, double place, double speed, double from, double motion) {
        double places = 0.0;
        double speeds = 1.0;
        double out = place * from;
        for (int tick = ticks - 1; tick >= 0; tick--) {
            double drag = tick == 0 ? SLIME : MovementRules.AIR_DRAG;
            places = 1.0 + drag * places;
            speeds *= drag;
            double push = tick == 0 ? offSlime(pace) : MovementRules.SPRINT_AIR_PUSH;
            out += push * Math.abs(place * places + speed * speeds);
        }
        return out + motion * (place * places + speed * speeds);
    }

    static double apex(double vy) {
        return apex(vy, 0.0);
    }

    static double apex(double vy, double cut) {
        double out = 0.0;
        for (double up = vy; up > cut; up = falling(up)) {
            out += up;
        }
        return out;
    }

    void walks(StepPatch cells, double y) {
        Leg leg = new Leg(cells);
        leg.y = y;
        leg.vy = DROP;
        leg.runs = true;
        leg.speed = run + push;
        leg.drag = GRIP;
        leg.tick = 1;
        flies(leg);
    }

    void jumps(StepPatch cells, double y, double jump) {
        Leg leg = new Leg(cells);
        leg.y = y;
        leg.vy = jump;
        leg.runs = true;
        leg.speed = run;
        leg.drag = 1.0;
        leg.slides = 1;
        drifts(leg);
        leg.speed = run + push + MovementRules.SPRINT_JUMP_PUSH;
        leg.drag = GRIP;
        rises(leg);
    }

    void leaps(StepPatch cells, double y, double vy, double speed, boolean swims, int late) {
        leaps(cells, y, vy, speed, swims, late, null);
    }

    void kicks(StepPatch cells, double y, double vy, double speed, boolean east) {
        leaps(cells, y, vy, speed, true, 0, new Push(east));
    }

    private void leaps(StepPatch cells, double y, double vy, double speed, boolean swims, int late, Push off) {
        Leg leg = new Leg(cells);
        leg.off = off;
        leg.tick = late;
        leg.y = y;
        leg.vy = vy;
        leg.speed = speed + MovementRules.SPRINT_AIR_PUSH;
        leg.drag = MovementRules.AIR_DRAG;
        leg.swims = swims;
        rises(leg);
    }

    void bounces(StepPatch cells, double y, double vy) {
        Leg leg = new Leg(cells);
        leg.y = y;
        leg.wet = soaks(0.0, from.wet);
        leg.vy = leg.wet ? paddles(vy) : vy;
        leg.speed = fallen(vy) + offSlime(land.pace);
        leg.drag = SLIME;
        rises(leg);
    }

    private double fallen(double bounce) {
        double speed = run + push + MovementRules.SPRINT_JUMP_PUSH;
        for (double vy = DROP; vy > -bounce; vy = falling(vy)) {
            speed = speed * MovementRules.AIR_DRAG + MovementRules.SPRINT_AIR_PUSH;
        }
        return Math.min(run, speed * MovementRules.AIR_DRAG);
    }

    private static double offSlime(double pace) {
        return RUN_PUSH * pace * Math.pow(GRIP / SLIME, 3.0);
    }

    private void rises(Leg leg) {
        if (!leg.cells.empty()) {
            climbs(leg);
            flies(leg);
        }
    }

    private void flies(Leg first) {
        due.add(first);
        while (!due.isEmpty() && !launch.isOver()) {
            Leg leg = due.poll();
            while (!launch.isOver() && !leg.cells.empty() && leg.tick <= LONGEST && (leg.vy > 0.0 || leg.y >= leg.least && leg.y >= stop(leg))) {
                drifts(leg);
                climbs(leg);
            }
            leg.cells.ends();
        }
    }

    private void looks(Leg leg, double low, double high) {
        if (shut == StepDoors.NONE && !launch.passes() && blocks.isShut(leg.cells, low, high)) {
            launch.meetsDoor();
        }
    }

    private double stop(Leg leg) {
        if (leg.stop == Double.NEGATIVE_INFINITY || leg.tick % STOPS == 0) {
            leg.stop = land.lows.under(leg.cells, leg.y, leg.vy, Math.max(leg.speed, FASTEST), LONGEST + 1 - leg.tick, leg.wet);
        }
        return leg.stop;
    }

    private void climbs(Leg leg) {
        leg.tick++;
        if (!leg.wet && Math.abs(leg.vy) < land.cut) {
            leg.vy = 0.0;
        }
        double next = leg.y + leg.vy;
        looks(leg, leg.y, Math.max(leg.y, next) + StepBlocks.TALL);
        if (leg.vy > 0.0) {
            for (double roof : blocks.roofs(leg.y, next)) {
                StepPatch hit = leg.cells.copy().keep(walls(leg.y, roof + 2 * EDGE));
                if (!hit.empty()) {
                    leg.cells.drop(hit);
                    Leg low = leg.with(hit);
                    low.y = Math.max(leg.y, roof - StepBlocks.TALL);
                    low.vy = DROP;
                    due.add(low);
                } else {
                    hit.ends();
                }
            }
        } else {
            for (int i = land.floor(next, true), end = land.floor(leg.y + EDGE, false); i < end; i++) {
                lands(leg, land.levels.get(i));
            }
        }
        looks(leg, Math.min(leg.y, next), Math.max(leg.y, next) + StepBlocks.TALL);
        StepWalls walls = walls(Math.min(leg.y, next), Math.max(leg.y, next) + StepBlocks.TALL);
        if (walls != leg.walls) {
            leg.cells.drop(walls);
        }
        leg.y = next;
        leg.clear = next;
        double vy = slows(leg, leg.vy);
        leg.vy = !leg.wet && Math.abs(vy) < land.cut ? 0.0 : vy;
    }

    private static double slows(Leg leg, double vy) {
        return leg.wet ? wades(vy) : falling(vy);
    }

    static boolean soaks(double above, int wet) {
        return above + StepBlocks.WET < wet - SHALLOW;
    }

    static double paddles(double vy) {
        return vy > RISES ? vy + PADDLE : vy;
    }

    static boolean floats(double y, double vy, double bottom) {
        double up = vy + PADDLE;
        while (up < 0.0 && y > bottom) {
            y += up;
            up = wades(up) + PADDLE;
        }
        return y > bottom;
    }

    static double wades(double vy) {
        return vy * MovementRules.WATER_DRAG - MovementRules.WATER_GRAVITY;
    }

    private void lands(Leg leg, StepLand.Floor floor) {
        double[] last = null;
        int runup = 0;
        for (int i = leg.cells.near(floor.whole, 0) ? 0 : floor.nodes.length; i < floor.nodes.length; i++) {
            if (i % StepLand.Floor.PART == 0 && !leg.cells.near(floor.parts, i / StepLand.Floor.PART)) {
                i += StepLand.Floor.PART - 1;
                continue;
            }
            StepLand.Node to = leg.cells.near(floor.boxes, i) ? floor.nodes[i] : null;
            if (to == null || !leg.cells.meets(to.cells)) {
                continue;
            }
            if (to != from && to.part != from.part) {
                if (leg.blipped) {
                    launch.stepsUp(to);
                }
                double bounce = to.slime && leg.vy < DROP - EDGE ? slows(leg, -leg.vy) + MovementRules.SPEED_CUT_1_8 : 0.0;
                if (!launch.known(to, leg.tick, leg.swims, bounce, leg.soaked, false) && leg.far + SPARE >= launch.gap(to)) {
                    runup = to.floor == last ? runup : runup(leg, to);
                    last = to.floor;
                    if (runup < HopRunup.NEVER) {
                        launch.lands(to, leg.tick + runup, leg.swims, bounce, leg.soaked, rushed);
                    }
                }
            }
            blips(leg, to);
        }
    }

    private void blips(Leg leg, StepLand.Node to) {
        if (leg.blipped && !leg.blipsAgain || leg.wet || leg.y < to.height + EDGE) {
            return;
        }
        double low = to.height + land.apex;
        double high = leg.y + land.apex;
        boolean once = land.within(to, low, high);
        boolean again = !leg.blipped && land.within(to, low, to.height + fallsBack(leg.y - to.height) + land.apex);
        if (!once && !again) {
            return;
        }
        double over = leg.y + MovementRules.STEP_HEIGHT;
        Leg up = leg.with(leg.cells.both(to.cells));
        StepPatch beside = up.cells.around();
        beside.keep(walls(to.height, over)).drop(walls(over, over + StepBlocks.TALL));
        beside.widen(true, null);
        up.cells.keep(beside);
        beside.ends();
        if (!up.cells.empty()) {
            up.vy = land.jump;
            up.speed = Math.max(leg.speed, run) + MovementRules.SPRINT_JUMP_PUSH;
            up.drag = GRIP;
            up.runs = false;
            up.least = again ? to.height : low;
            up.blipped = true;
            up.blipsAgain = again;
            due.add(up);
        } else {
            up.cells.ends();
        }
    }

    private double fallsBack(double above) {
        double y = above;
        double vy = land.jump;
        for (double next = y + vy; next > 0.0; next = y + vy) {
            y = next;
            vy = falling(vy);
            vy = Math.abs(vy) < land.cut ? 0.0 : vy;
        }
        return y;
    }

    private int runup(Leg leg, StepLand.Node to) {
        rushed = false;
        if (!leg.runs || leg.wet) {
            return 0;
        }
        double lead = leg.lead - leg.slides;
        double reach = leg.far + SPARE - run * leg.lead;
        int calm = HopShade.runup(from.floor, to.floor, lead, reach, STEADY, push);
        int fast = calm < HopRunup.NEVER ? calm : HopShade.runup(from.floor, to.floor, lead, reach, run, push);
        rushed = fast < HopRunup.NEVER && HopShade.runup(from.floor, to.floor, lead, reach - EASY, HOPS + run - RUN, push) >= HopRunup.NEVER;
        return calm < HopRunup.NEVER ? calm : fast < HopRunup.NEVER ? CARRIED + fast : fast;
    }

    private void drifts(Leg leg) {
        leg.far += leg.speed;
        leg.lead += leg.share;
        leg.share *= leg.wet ? MovementRules.WATER_DRAG : leg.drag;
        leg.speed = leg.wet ? leg.speed * MovementRules.WATER_DRAG + SWIM : leg.speed * leg.drag + MovementRules.SPRINT_AIR_PUSH;
        leg.drag = MovementRules.AIR_DRAG;
        looks(leg, leg.y, leg.y + StepBlocks.TALL);
        StepWalls walls = walls(leg.y, leg.y + StepBlocks.TALL);
        if (leg.clear != leg.y) {
            leg.cells.drop(walls);
        }
        leg.walls = walls;
        if (leg.off != null) {
            leg.off.drifts(leg.wet);
        }
        for (int most = (int) Math.round(leg.far / StepPatch.SIZE); leg.steps < most; leg.steps++) {
            if (leg.off == null) {
                leg.cells.widen(leg.steps % 2 == 0, walls);
            } else {
                leg.cells.slides(!leg.off.east, walls);
            }
        }
        for (int most = leg.off == null ? 0 : (int) Math.round(leg.off.far / StepPatch.SIZE); leg.off != null && leg.off.steps < most; leg.off.steps++) {
            leg.cells.slides(leg.off.east, walls);
        }
        for (StepLand.Node rung : land.hanging((int) Math.floor(leg.y), leg.cells)) {
            int ticks = leg.cells.meets(blocks.box(rung)) && leg.far + SPARE >= launch.gap(rung) ? runup(leg, rung) : HopRunup.NEVER;
            if (ticks < HopRunup.NEVER) {
                if (rung != from && (from.stands() || rung.group != from.group)) {
                    if (leg.blipped) {
                        launch.stepsUp(rung);
                    }
                    launch.lands(rung, leg.tick + ticks, leg.swims, 0.0, leg.soaked, rushed);
                }
                if (launch.bounce <= 0.0 || leg.vy <= 0.0) {
                    leg.cells.drop(rung.rects[0]);
                }
            }
        }
        StepPatch water = blocks.water(leg.y);
        if (leg.wet) {
            Leg out = leg.with(leg.cells.copy());
            out.wet = false;
            if (water != null) {
                out.cells.drop(water);
                leg.cells.keep(water);
            }
            due.add(out);
            if (water == null || !bathes(leg, leg.cells) && leg.vy > -SINKS && leg.vy <= RISES) {
                leg.tick = LONGEST + 1;
            }
            leg.vy = paddles(leg.vy);
        } else if (water != null && leg.cells.meets(water)) {
            Leg in = leg.with(leg.cells.both(water));
            leg.cells.drop(water);
            in.wet = true;
            in.soaked = leg.swims ? leg.soaked : leg.y - StepBlocks.SOAKED - 1.0 + StepBlocks.WET;
            in.swims = true;
            in.speed = Math.min(in.speed, SWUM);
            if (bathes(leg, in.cells) && in.vy < -SINKS || in.vy > RISES && launch.bounce > 0.0) {
                due.add(in);
            } else {
                in.cells.ends();
            }
        }
    }

    private boolean bathes(Leg leg, StepPatch cells) {
        boolean out = false;
        for (int[] at : blocks.pools(leg.y, cells)) {
            StepLand.Node pool = land.pool(at);
            int ticks = pool == from ? HopRunup.NEVER : runup(leg, pool);
            if (ticks < HopRunup.NEVER && leg.tick + ticks < bathed.getOrDefault(pool, Integer.MAX_VALUE)) {
                out |= bathed.put(pool, leg.tick + ticks) == null;
                if (!from.swims() || Math.abs(from.height - pool.height) > 1.0 || !blocks.connected(new int[]{(int) Math.floor(from.x), (int) from.height, (int) Math.floor(from.z)}, at)) {
                    launch.hop(pool, leg.tick + ticks, true, 0.0, leg.swims ? leg.soaked : pool.height - StepBlocks.SOAKED, rushed);
                }
            }
        }
        return out;
    }
}
