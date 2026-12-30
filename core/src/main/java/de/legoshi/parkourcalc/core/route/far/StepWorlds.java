package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.ToDoubleFunction;

public final class StepWorlds {

    private static final int STEERS = 20;
    private static final double SLIDES = 8.0;
    private static final int HOLDS = 4;
    private static final int CLINGS = 12;
    private static final float FULL_TURN = 360.0F;
    private static final float QUARTER_TURN = 90.0F;
    private static final float FLOAT_TURN = 15.0F;
    private static final float ASIDE = 45.0F;
    private static final int FLOATS = 40;
    private static final int FLOAT_TRIES = 200;
    private static final int FLOAT_TURNS = 8;
    private static final double[] FLOAT_LEADS = {2.0, 4.0, 8.0};
    private static final double[][] FLOAT_SIDES = {{0.0, 0.0}, {0.5, 0.0}, {-0.5, 0.0}, {0.0, 0.5}, {0.0, -0.5}, {0.5, 0.5}, {0.5, -0.5}, {-0.5, 0.5}, {-0.5, -0.5}};
    private static final double ON = 0.01;
    private static final double EDGE = 1.0e-9;

    private final FastWorld world;
    private final FastWorld[] worlds;
    private final int since;

    StepWorlds(RouteEngine.Task task) {
        this(task.world, task.worlds, 0);
    }

    StepWorlds(FastWorld world, FastWorld[] worlds, int since) {
        this.world = world;
        this.worlds = worlds;
        this.since = since;
    }

    FastWorld at(int tick) {
        return ModelReplay.at(world, worlds, Math.max(0, tick - since));
    }

    FastWorld[] later(int tick) {
        return worlds == null ? null : Arrays.copyOfRange(worlds, Math.min(Math.max(0, tick - since), worlds.length - 1), worlds.length);
    }

    boolean changes(int tick) {
        return Arrays.stream(from(tick)).distinct().count() > 1;
    }

    FastWorld[] from(int tick) {
        return worlds == null ? new FastWorld[]{world} : later(tick);
    }

    StepWorlds clicked(int tick, int ticks, List<StepPresser.Click> clicks) {
        if (clicks.isEmpty()) {
            return this;
        }
        FastWorld[] out = new FastWorld[ticks + 1];
        for (int i = 0; i < out.length; i++) {
            out[i] = at(tick + i);
        }
        for (StepPresser.Click click : clicks) {
            out = click.blocks.timeline(out, click.tick - tick);
        }
        return new StepWorlds(out[0], out, tick);
    }

    FastPlayer plays(StepArrival from, int[] keys, float[] yaws) {
        FastPlayer p = from.player.copy();
        Movement189 movement = Movement189.on(at(from.tick));
        for (int i = 0; i < keys.length; i++) {
            tick(movement, p, from.tick + i, keys[i], yaws[i]);
        }
        return p;
    }

    boolean wet(StepArrival from) {
        if (from.wet == null) {
            from.wet = wet(from.player, from.tick);
        }
        return from.wet;
    }

    boolean wet(FastPlayer player, int tick) {
        FastPlayer p = player.copy();
        tick(Movement189.on(at(tick)), p, tick, 0, p.yaw);
        return p.inWater;
    }

    void tick(Movement189 movement, FastPlayer p, int tick, int keys, float yaw) {
        p.yaw = yaw;
        movement.world(at(tick));
        movement.tick(p, keys);
    }

    /** whether the player can stay on the ladder he just touched, or get off it over its top */
    boolean holds(FastPlayer player, int tick) {
        return steers(Movement189.on(at(tick)), player, tick) == STEERS || holds(player, tick, FastMovement.W, HOLDS) || holds(player, tick, FastMovement.W | FastMovement.SNEAK, CLINGS);
    }

    boolean holds(StepLand.Node node, FastPlayer player, int tick) {
        return node.hangs() ? holds(player, tick) : !node.dips() && !node.swims() || floats(node, player, tick);
    }

    private boolean floats(StepLand.Node pool, FastPlayer player, int tick) {
        for (float yaw = 0.0F; yaw < FULL_TURN; yaw += FLOAT_TURN) {
            float heading = yaw;
            if (floats(player, tick, p -> heading)) {
                return true;
            }
        }
        for (double[] side : FLOAT_SIDES) {
            for (double lead : FLOAT_LEADS) {
                if (floats(player, tick, p -> (float) Math.toDegrees(Math.atan2(p.posX + lead * p.motionX - pool.x - side[0], pool.z + side[1] - p.posZ - lead * p.motionZ)))) {
                    return true;
                }
            }
        }
        Random random = new Random(1L);
        for (int i = 0; i < FLOAT_TRIES; i++) {
            float first = FULL_TURN * random.nextFloat();
            float then = FULL_TURN * random.nextFloat();
            int turn = 1 + random.nextInt(FLOAT_TURNS);
            int[] at = {0};
            if (floats(player, tick, p -> at[0]++ < turn ? first : then)) {
                return true;
            }
        }
        return false;
    }

    private boolean floats(FastPlayer player, int tick, ToDoubleFunction<FastPlayer> heads) {
        Movement189 movement = Movement189.on(at(tick));
        FastPlayer p = player.copy();
        for (int i = 0; i < FLOATS; i++) {
            tick(movement, p, tick + i, FastMovement.W | FastMovement.A | FastMovement.SPRINT | FastMovement.JUMP, (float) heads.applyAsDouble(p) + ASIDE);
            if (p.onGround || p.motionY > 0.0) {
                return true;
            }
            if (!p.inWater) {
                return false;
            }
        }
        return false;
    }

    public static boolean holds(FastWorld[] worlds, FastPlayer player) {
        return new StepWorlds(worlds[0], worlds, 0).holds(player, 0);
    }

    double slips(Movement189 movement, FastPlayer player, int tick) {
        return 1.0 - (double) steers(movement, player, tick) / STEERS;
    }

    private int steers(Movement189 movement, FastPlayer player, int tick) {
        FastPlayer p = player.copy();
        double x = Math.floor(p.posX) + 0.5;
        double z = Math.floor(p.posZ) + 0.5;
        for (int held = 0; held < STEERS; held++) {
            double wayX = x - p.posX - SLIDES * p.motionX;
            double wayZ = z - p.posZ - SLIDES * p.motionZ;
            float yaw = (float) Math.toDegrees(Math.atan2(-wayX, wayZ));
            FastPlayer free = p.copy();
            tick(movement, free, tick + held, FastMovement.W | FastMovement.SPRINT, yaw);
            if (!climbs(free, at(tick + held + 1))) {
                tick(movement, p, tick + held, FastMovement.W | FastMovement.SNEAK, yaw);
                if (!climbs(p, at(tick + held + 1))) {
                    return held;
                }
            } else {
                p = free;
            }
        }
        return STEERS;
    }

    private boolean holds(FastPlayer player, int tick, int keys, int ticks) {
        Movement189 movement = Movement189.on(at(tick));
        for (float yaw = 0.0F; yaw < FULL_TURN; yaw += QUARTER_TURN) {
            FastPlayer p = player.copy();
            boolean climbs = climbs(p, at(tick));
            for (int i = 0; i < ticks && (climbs || keys == FastMovement.W); i++) {
                tick(movement, p, tick + i, keys, yaw);
                climbs = climbs(p, at(tick + i + 1));
            }
            if (climbs || keys == FastMovement.W && p.posY >= player.posY) {
                return true;
            }
        }
        return false;
    }

    FastPlayer lands(StepArrival from, int[] keys, float[] yaws, RouteGoal goal) {
        FastPlayer p = plays(from, keys, yaws);
        return on(p, goal) ? p : null;
    }

    static boolean on(FastPlayer p, RouteGoal goal) {
        AABB pad = goal.region();
        return p.onGround && p.posX >= pad.min.x - EDGE && p.posX <= pad.max.x + EDGE && p.posZ >= pad.min.z - EDGE && p.posZ <= pad.max.z + EDGE
                && p.posY > pad.min.y - ON && p.posY < pad.max.y + ON;
    }

    public static boolean climbs(FastPlayer p, FastWorld world) {
        return world.at((int) Math.floor(p.posX), (int) Math.floor(p.posY), (int) Math.floor(p.posZ)).has(BlockKind.LADDER);
    }
}
