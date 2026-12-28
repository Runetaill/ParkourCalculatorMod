package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepReach {

    interface Landing {
        boolean takes(FastPlayer p, int ticks);
    }

    private static final int FORWARD = FastMovement.W | FastMovement.A | FastMovement.SPRINT;
    private static final int LONGEST = 90;
    private static final double SLACK = 0.1;
    private static final double AHEAD = 7.0;
    private static final double LAYER = 0.1;
    private static final double SPEED_WEIGHT = 6.0;
    private static final double APART = 0.15;
    private static final double ALIKE = 0.004;

    static final class Grid {
        final int yaws;
        final double place;
        final double speed;

        Grid(int yaws, double place, double speed) {
            this.yaws = yaws;
            this.place = place;
            this.speed = speed;
        }
    }

    static final Grid COARSE = new Grid(16, 0.06, 0.03);
    static final Grid FINE = new Grid(24, 0.03, 0.015);

    private static final class State {
        final FastPlayer player = new FastPlayer();
        State before;
        float yaw;
        int key;
        double rank;

        private void takes(FastPlayer p, State before, int key, float yaw, double rank) {
            player.copyFrom(p);
            this.before = before;
            this.key = key;
            this.yaw = yaw;
            this.rank = rank;
        }
    }

    static final class Path {
        final FastPlayer end;
        final int[] keys;
        final float[] yaws;

        private Path(FastPlayer end, State last, int ticks, int key, float yaw) {
            this.end = end;
            this.keys = new int[ticks];
            this.yaws = new float[ticks];
            keys[ticks - 1] = key;
            yaws[ticks - 1] = yaw;
            int n = ticks - 2;
            for (State at = last; at.before != null; at = at.before) {
                keys[n] = at.key;
                yaws[n--] = at.yaw;
            }
        }

        private double apart(Path other) {
            return Math.hypot(end.posX - other.end.posX, end.posZ - other.end.posZ) + SPEED_WEIGHT * Math.hypot(end.motionX - other.end.motionX, end.motionZ - other.end.motionZ);
        }
    }

    private final StepWorlds worlds;
    private final int tick;
    private final double height;
    private final double[][] pads;
    private final double middleX;
    private final double middleZ;
    private final SplittableRandom random = new SplittableRandom(1L);
    double closest = Double.MAX_VALUE;
    boolean stopped;
    long played;

    StepReach(StepWorlds worlds, int tick, double height, double[][] pads) {
        this.worlds = worlds;
        this.tick = tick;
        this.height = height;
        this.pads = pads;
        this.middleX = (pads[0][0] + pads[0][1]) / 2.0;
        this.middleZ = (pads[0][2] + pads[0][3]) / 2.0;
    }

    List<Path> lands(FastPlayer from, Grid grid, int most, BooleanSupplier stop, Landing landing) {
        List<Path> out = new ArrayList<Path>();
        Movement189 movement = Movement189.on(worlds.at(tick));
        double alongX = middleX - from.posX;
        double alongZ = middleZ - from.posZ;
        double length = Math.max(0.01, Math.hypot(alongX, alongZ));
        alongX /= length;
        alongZ /= length;
        State first = new State();
        first.player.copyFrom(from);
        List<State> now = new ArrayList<State>();
        now.add(first);
        FastPlayer p = new FastPlayer();
        for (int t = 0; t < LONGEST && !now.isEmpty(); t++) {
            Map<Long, State> next = new HashMap<Long, State>();
            for (State state : now) {
                if (stop.getAsBoolean()) {
                    stopped = true;
                    return out;
                }
                for (int k = 0; k <= grid.yaws; k++) {
                    p.copyFrom(state.player);
                    int key = k == grid.yaws ? 0 : FORWARD;
                    float yaw = (float) ((k + random.nextDouble()) * 360.0 / grid.yaws);
                    worlds.tick(movement, p, tick + t, key, yaw);
                    played++;
                    if (p.onGround) {
                        if (Math.abs(p.posY - height) < SLACK) {
                            closest = Math.min(closest, off(p.posX, p.posZ));
                            if (landing.takes(p, t + 1)) {
                                adds(out, new Path(p.copy(), state, t + 1, key, yaw), most);
                            }
                        }
                        continue;
                    }
                    int left = p.inWeb || p.inWater || p.posY < height && p.motionY < 0.0 ? 0 : falls(p.posY, p.motionY);
                    if (left == 0 || !reaches(p, left)) {
                        continue;
                    }
                    puts(next, grid, state, p, key, yaw, alongX, alongZ, left);
                }
            }
            now = new ArrayList<State>(next.values());
        }
        return out;
    }

    private void puts(Map<Long, State> next, Grid grid, State before, FastPlayer p, int key, float yaw, double alongX, double alongZ, int left) {
        double aside = p.posZ * alongX - p.posX * alongZ;
        double asideSpeed = p.motionZ * alongX - p.motionX * alongZ;
        long cell = (long) Math.floor(aside / grid.place) & 0xfffffL;
        cell = cell << 16 | (long) Math.floor(asideSpeed / grid.speed) & 0xffffL;
        cell = cell << 16 | (long) Math.floor(p.posY / LAYER) & 0xffffL;
        double rests = coasts(left);
        double far = p.posX * alongX + p.posZ * alongZ + AHEAD * (p.motionX * alongX + p.motionZ * alongZ);
        keeps(next, cell << 1, before, p, key, yaw, far);
        keeps(next, cell << 1 | 1L, before, p, key, yaw, -off(p.posX + rests * p.motionX, p.posZ + rests * p.motionZ));
    }

    private static void keeps(Map<Long, State> next, long cell, State before, FastPlayer p, int key, float yaw, double rank) {
        State known = next.get(cell);
        if (known == null) {
            known = new State();
            next.put(cell, known);
        } else if (known.rank >= rank) {
            return;
        }
        known.takes(p, before, key, yaw, rank);
    }

    private static void adds(List<Path> out, Path path, int most) {
        double bounce = path.end.motionY;
        if (!out.isEmpty() && bounce < out.get(0).end.motionY - ALIKE) {
            return;
        }
        if (!out.isEmpty() && bounce > out.get(0).end.motionY + ALIKE) {
            out.clear();
        }
        if (out.size() < most && out.stream().noneMatch(known -> known.apart(path) < APART)) {
            out.add(path);
        }
    }

    private int falls(double y, double vy) {
        int ticks = 0;
        while (ticks < LONGEST && (vy > 0.0 || y > height)) {
            y += vy;
            vy = StepFlight.falling(vy);
            ticks++;
        }
        return ticks;
    }

    private boolean reaches(FastPlayer p, int left) {
        double rests = coasts(left);
        double push = 0.0;
        double speed = 0.0;
        for (int i = 0; i < left; i++) {
            speed += MovementRules.SPRINT_AIR_PUSH;
            push += speed;
            speed *= MovementRules.AIR_DRAG;
        }
        return off(p.posX + rests * p.motionX, p.posZ + rests * p.motionZ) <= push + SLACK;
    }

    private static double coasts(int left) {
        return (1.0 - Math.pow(MovementRules.AIR_DRAG, left)) / (1.0 - MovementRules.AIR_DRAG);
    }

    private double off(double x, double z) {
        double least = Double.MAX_VALUE;
        for (double[] pad : pads) {
            least = Math.min(least, Math.hypot(Math.max(0.0, Math.max(pad[0] - x, x - pad[1])), Math.max(0.0, Math.max(pad[2] - z, z - pad[3]))));
        }
        return least;
    }
}
