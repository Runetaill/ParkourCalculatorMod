package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.List;
import java.util.TreeSet;

public final class RunUp {

    private static final int FREE = 10;
    private static final int RESTED = FREE + 1;
    private static final int AGAIN = 2;
    private static final int MOST_SOLVED = 400;
    private static final int LONGEST = 120;
    private static final int LOW_TICKS = 6;
    private static final double SHORT = 1.0e-3;
    private static final double SAME = 1.0e-9;
    private static final double RUNG = 0.01;
    private static final double FASTEST = 0.75;
    private static final double GROUND = 0.6F * MovementRules.AIR_DRAG;
    private static final double AIR = MovementRules.AIR_DRAG;
    private static final double AIR_PUSH = MovementRules.SPRINT_AIR_PUSH * ReachPace.TABLE;

    public static final class Floor {
        private final double[] rect;
        private final double height;
        private final boolean low;

        public Floor(double[] rect, double height, boolean low) {
            this.rect = rect;
            this.height = height;
            this.low = low;
        }
    }

    private static final class Leg {
        private final Floor from;
        private final int ground;
        private final boolean jumps;
        private final int ticks;
        private final Leg next;
        private final int again;

        private Leg(Floor from, int ground, boolean jumps, int ticks, Leg next, int again) {
            this.from = from;
            this.ground = ground;
            this.jumps = jumps;
            this.ticks = ticks;
            this.next = next;
            this.again = again;
        }
    }

    private final double push;
    private final double jump;
    private final double up;
    private final double steady;
    private final RunBound bound = new RunBound();
    private double[] goal;
    private int solved;

    public RunUp(int speed, int slowness, int jumpBoost) {
        this.push = Movement189.sprintSpeed(speed, slowness) * ReachPace.TABLE;
        this.jump = push + MovementRules.SPRINT_JUMP_PUSH * ReachPace.TABLE;
        this.steady = push / (1.0 - GROUND) + SHORT;
        this.up = Movement189.jumpMotion(jumpBoost);
    }

    public synchronized boolean mayReach(List<Floor> line, double[] goal, double height, boolean hangs) {
        this.goal = goal;
        this.solved = 0;
        return may(line, line.size() - 1, null, height, hangs, 0);
    }

    private boolean may(List<Floor> line, int at, Leg next, double height, boolean hangs, int again) {
        Floor from = line.get(at);
        for (int walk = 0; walk < 2; walk++) {
            boolean jumps = walk == 0;
            int[] flights = hangs ? grabs(height - from.height, jumps) : flights(height - from.height, jumps, from.low);
            if (jumps && flights.length == 0) {
                return true;
            }
            for (int ticks : flights) {
                boolean stays = ticks == 1 && next != null && next.from == from;
                if (!stays && misses(new Leg(from, at == 0 && again == 0 ? RESTED : FREE, jumps, ticks, next, again)) <= SHORT) {
                    return true;
                }
                for (int ground = 0; ground < FREE && !stays; ground++) {
                    Leg leg = new Leg(from, ground, jumps, ticks, next, again);
                    if (misses(leg) <= SHORT && (at > 0 && may(line, at - 1, leg, from.height, false, again) || hops(line, at, leg))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean hops(List<Floor> line, int at, Leg leg) {
        return leg.again >= AGAIN || may(line, at, leg, leg.from.height, false, leg.again + 1);
    }

    private double misses(Leg leg) {
        if (++solved > MOST_SOLVED) {
            return -1.0;
        }
        bound.begins(leg.from.rect);
        double first = leg.ground == RESTED ? steady : FASTEST;
        boolean fast = true;
        if (leg.ground < FREE) {
            bound.moves(FASTEST, AIR);
            fast = false;
        }
        int before = 0;
        for (Leg at = leg; at != null; at = at.next) {
            if (!bound.hasRoom(at.ground + at.ticks + 2)) {
                return -1.0;
            }
            if (at != leg) {
                bound.inside(at.from.rect);
                if (before > 1) {
                    bound.moves(AIR_PUSH, AIR);
                }
            }
            for (int i = 0; i < Math.min(FREE, at.ground); i++) {
                bound.inside(at.from.rect);
                bound.moves(fast ? first : push, GROUND);
                fast = false;
            }
            bound.moves(at.jumps ? jump : push, GROUND);
            for (int i = 2; i < at.ticks; i++) {
                bound.moves(AIR_PUSH, AIR);
            }
            before = at.ticks;
        }
        bound.inside(goal);
        return bound.misses(SHORT);
    }

    private int[] flights(double rise, boolean jumps, boolean low) {
        TreeSet<Integer> out = new TreeSet<Integer>();
        for (int cut = jumps && low ? 1 : LOW_TICKS; cut <= LOW_TICKS; cut++) {
            double y = 0.0;
            double speed = jumps ? up : -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
            for (int tick = 1; tick < LONGEST && (speed >= 0.0 || y >= rise); tick++) {
                speed = tick == cut && cut < LOW_TICKS ? Math.min(speed, 0.0) : speed;
                if (speed <= 0.0 && y + speed < rise && rise <= y + SAME) {
                    out.add(tick);
                    break;
                }
                y += speed;
                speed = (speed - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    private int[] grabs(double rise, boolean jumps) {
        TreeSet<Integer> out = new TreeSet<Integer>();
        double y = 0.0;
        double speed = jumps ? up : -MovementRules.GRAVITY * MovementRules.FALL_DRAG;
        for (int tick = 1; tick < LONGEST && (speed >= 0.0 || y >= rise); tick++) {
            y += speed;
            speed = (speed - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
            if (y >= rise - RUNG && y < rise + 1.0 + RUNG) {
                out.add(tick + 1);
            }
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }
}
