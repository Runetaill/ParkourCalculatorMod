package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepSpray {

    private static final int FORWARD = FastMovement.W | FastMovement.A | FastMovement.SPRINT;
    private static final int LONGEST = 90;
    private static final int LONGEST_BEND = 10;
    private static final double BESIDE = 45.0;
    private static final double SLACK = 0.1;
    private static final double EXACT = 1.0e-4;
    private static final double FASTEST = 0.32;
    private static final double SPREAD = 40.0;
    private static final double BENDS = 70.0;
    private static final double STEP = 0.15;
    private static final int LINES = 4;
    private static final int FEW = 40;
    private static final int MORE = 120;
    private static final double FAR = 1.0;
    private static final double CLOSE = 0.3;

    private static final class Line {
        private double x;
        private double z;
        private double speedX;
        private double speedZ;
        private double toX;
        private double toZ;
        private int bend;
        private float bent;
        private double miss;

        private Line copy() {
            Line out = new Line();
            out.x = x;
            out.z = z;
            out.speedX = speedX;
            out.speedZ = speedZ;
            out.toX = toX;
            out.toZ = toZ;
            out.bend = bend;
            out.bent = bent;
            return out;
        }
    }

    private final StepWorlds worlds;
    private final int tick;
    private final StepLand.Node from;
    private final double speed;
    private final SplittableRandom random = new SplittableRandom(1L);
    long played;

    StepSpray(StepWorlds worlds, int tick, StepLand.Node from, double speed) {
        this.worlds = worlds;
        this.tick = tick;
        this.from = from;
        this.speed = speed;
    }

    Set<StepLand.Node> lands(FastPlayer like, List<StepLand.Node> exits, int rounds, BooleanSupplier over) {
        Set<StepLand.Node> out = new LinkedHashSet<StepLand.Node>();
        double lowest = exits.stream().mapToDouble(exit -> exit.height).min().orElse(0.0);
        Movement189 movement = Movement189.on(worlds.at(tick));
        Map<StepLand.Node, Line[]> best = new HashMap<StepLand.Node, Line[]>();
        exits.forEach(exit -> best.put(exit, new Line[LINES]));
        FastPlayer p = new FastPlayer();
        for (int round = 0; round < rounds && out.size() < exits.size(); round++) {
            for (StepLand.Node exit : exits) {
                if (over.getAsBoolean()) {
                    return null;
                }
                Line[] known = best.get(exit);
                if (out.contains(exit) || isHopeless(known, round)) {
                    continue;
                }
                int slot = random.nextInt(LINES);
                Line line = known[slot] == null || random.nextInt(4) == 0 ? fresh(exit) : changed(known[slot], exit);
                p.copyFrom(like);
                movement.setPosition(p, line.x, from.height, line.z);
                StepBack.fresh(p, line.speedX, line.speedZ);
                p.motionY = speed;
                line.miss = movement.free(p) ? flies(movement, p, line, exit, exits, lowest, out) : Double.MAX_VALUE;
                if (known[slot] == null || line.miss <= known[slot].miss) {
                    known[slot] = line;
                }
            }
        }
        return out;
    }

    private static boolean isHopeless(Line[] known, int round) {
        double near = round < FEW ? Double.MAX_VALUE : round < MORE ? FAR : CLOSE;
        for (Line line : known) {
            if (line == null || line.miss <= near) {
                return false;
            }
        }
        return true;
    }

    private Line fresh(StepLand.Node exit) {
        Line out = new Line();
        starts(out);
        aims(out, exit);
        double way = Math.atan2(out.toZ - out.z, out.toX - out.x) + Math.toRadians(SPREAD * StepDart.gauss(random));
        double fast = FASTEST * Math.sqrt(random.nextDouble());
        out.speedX = fast * Math.cos(way);
        out.speedZ = fast * Math.sin(way);
        out.bend = random.nextBoolean() ? 0 : random.nextInt(LONGEST_BEND);
        out.bent = heads(out.toX - out.x, out.toZ - out.z) + (float) (BENDS * StepDart.gauss(random));
        return out;
    }

    private Line changed(Line line, StepLand.Node exit) {
        Line out = line.copy();
        double size = Math.exp(-3.0 * random.nextDouble());
        switch (random.nextInt(5)) {
            case 0:
                starts(out);
                break;
            case 1:
                aims(out, exit);
                break;
            case 2:
                out.speedX += STEP * size * StepDart.gauss(random);
                out.speedZ += STEP * size * StepDart.gauss(random);
                double fast = Math.hypot(out.speedX, out.speedZ);
                if (fast > FASTEST) {
                    out.speedX *= FASTEST / fast;
                    out.speedZ *= FASTEST / fast;
                }
                break;
            case 3:
                out.bend = Math.max(0, out.bend + random.nextInt(5) - 2);
                break;
            default:
                out.bent += (float) (BENDS * size * StepDart.gauss(random));
                break;
        }
        return out;
    }

    private void starts(Line line) {
        double[] rect = from.rects[random.nextInt(from.rects.length)];
        line.x = between(rect[0], rect[1]);
        line.z = between(rect[2], rect[3]);
    }

    private void aims(Line line, StepLand.Node exit) {
        double[] rect = exit.rects[random.nextInt(exit.rects.length)];
        line.toX = between(rect[0], rect[1]);
        line.toZ = between(rect[2], rect[3]);
    }

    private double flies(Movement189 movement, FastPlayer p, Line line, StepLand.Node exit, List<StepLand.Node> exits, double lowest, Set<StepLand.Node> out) {
        double miss = Double.MAX_VALUE;
        for (int t = 0; t < LONGEST; t++) {
            double rests = coasts(p.posY, p.motionY, exit.height);
            double dx = line.toX - p.posX - rests * p.motionX;
            double dz = line.toZ - p.posZ - rests * p.motionZ;
            boolean steers = t >= line.bend;
            double before = p.posY;
            worlds.tick(movement, p, tick + t, steers && Math.hypot(dx, dz) < SLACK ? 0 : FORWARD, steers ? heads(dx, dz) : line.bent);
            played++;
            boolean ends = p.onGround || p.inWeb || p.inWater || p.motionY < 0.0 && p.posY < lowest;
            for (StepLand.Node one : exits) {
                if (one.hangs() ? p.posY >= one.height && p.posY < one.height + 1.0 && off(one, p) == 0.0 : p.onGround && Math.abs(p.posY - one.height) < EXACT && off(one, p) == 0.0) {
                    out.add(one);
                    ends |= one == exit;
                }
            }
            if (p.motionY < 0.0 && before >= exit.height) {
                miss = Math.min(miss, off(exit, p) + Math.max(0.0, exit.height - p.posY));
            }
            if (ends) {
                return miss;
            }
        }
        return miss;
    }

    private static double off(StepLand.Node node, FastPlayer p) {
        double least = Double.MAX_VALUE;
        for (double[] rect : node.rects) {
            least = Math.min(least, Math.hypot(Math.max(0.0, Math.max(rect[0] - p.posX, p.posX - rect[1])), Math.max(0.0, Math.max(rect[2] - p.posZ, p.posZ - rect[3]))));
        }
        return least;
    }

    private static double coasts(double y, double vy, double height) {
        double out = 0.0;
        double kept = 1.0;
        for (int ticks = 0; ticks < LONGEST && (vy > 0.0 || y > height); ticks++) {
            y += vy;
            vy = StepFlight.falling(vy);
            out += kept;
            kept *= MovementRules.AIR_DRAG;
        }
        return out;
    }

    private static float heads(double x, double z) {
        return (float) (Math.toDegrees(Math.atan2(-x, z)) + BESIDE);
    }

    private double between(double low, double high) {
        return low + (high - low) * random.nextDouble();
    }
}
