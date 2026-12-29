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

public final class StepWorlds {

    private static final int HOLDS = 4;
    private static final float FULL_TURN = 360.0F;
    private static final float QUARTER_TURN = 90.0F;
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
        Movement189 movement = Movement189.on(at(tick));
        double top = Math.floor(player.posY) + 1.0;
        for (int keys : new int[]{FastMovement.W, FastMovement.W | FastMovement.SNEAK}) {
            for (float yaw = 0.0F; yaw < FULL_TURN; yaw += QUARTER_TURN / 2) {
                FastPlayer p = player.copy();
                int held = 0;
                while (held < HOLDS) {
                    tick(movement, p, tick + held, keys, yaw);
                    held++;
                    if (p.posY >= top) {
                        return true;
                    }
                    if (!climbs(p, at(tick + held))) {
                        held = -1;
                        break;
                    }
                }
                if (held == HOLDS) {
                    return true;
                }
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
