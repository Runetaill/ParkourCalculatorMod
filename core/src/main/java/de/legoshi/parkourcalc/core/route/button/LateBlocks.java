package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.GoalReach;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.BlockOverride;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;

public final class LateBlocks {

    private static final class Shift {
        final int tick;
        final FastWorld world;

        Shift(int tick, FastWorld world) {
            this.tick = tick;
            this.world = world;
        }
    }

    private final FastWorld[] worlds;
    private final GoalReach goal;
    private final int ticks;
    private final List<Shift> shifts = new ArrayList<Shift>();

    public LateBlocks(FastWorld[] worlds, List<BlockOverride> rows, int first, int ticks, RouteGoal goal) {
        this.worlds = worlds;
        this.ticks = ticks;
        this.goal = GoalReach.of(goal);
        for (BlockOverride o : rows) {
            if (o.waits() || o.player && o.endTick == BlockOverride.NO_END) {
                continue;
            }
            int start = o.startTick - first - 1;
            shift(o, start, start - 1);
            if (o.endTick != BlockOverride.NO_END) {
                int end = o.endTick - first - 1;
                shift(o, end, end + 1);
                shift(o, end + 1, end);
            }
        }
    }

    private void shift(BlockOverride o, int tick, int like) {
        if (tick < 0 || like < 0 || tick >= ticks) {
            return;
        }
        FastWorld now = ModelReplay.at(worlds[0], worlds, tick);
        FastWorld other = ModelReplay.at(worlds[0], worlds, like);
        FastWorld out = now.copy();
        boolean differs = false;
        for (int y = o.y; y <= o.y + (o.block.contains("_door[") ? 1 : 0); y++) {
            BlockKind k = other.at(o.x, y, o.z);
            differs |= !k.equals(now.at(o.x, y, o.z));
            out.set(o.x, y, o.z, k);
        }
        if (differs) {
            shifts.add(new Shift(tick, out));
        }
    }

    void keep(int[] keys, FastPlayer[] states, float[] yaws, Predicate<FastPlayer[]> sees) {
        shifts.removeIf(shift -> !survives(shift, keys, states, yaws, sees));
    }

    boolean survives(int[] keys, FastPlayer[] states, float[] yaws, Predicate<FastPlayer[]> sees) {
        return shifts.stream().allMatch(shift -> survives(shift, keys, states, yaws, sees));
    }

    private boolean survives(Shift shift, int[] keys, FastPlayer[] states, float[] yaws, Predicate<FastPlayer[]> sees) {
        Movement189 movement = Movement189.on(shift.world);
        FastPlayer p = states[shift.tick].copy();
        FastPlayer[] played = null;
        for (int t = shift.tick; t < ticks; t++) {
            p.yaw = yaws[t];
            movement.world(t == shift.tick ? shift.world : ModelReplay.at(worlds[0], worlds, t));
            movement.tick(p, keys[t]);
            if (same(p, states[t + 1])) {
                return played == null || sees.test(played);
            }
            played = played == null ? Arrays.copyOf(states, ticks + 1) : played;
            played[t + 1] = p.copy();
        }
        return goal.reached(p) && sees.test(played);
    }

    private static boolean same(FastPlayer p, FastPlayer q) {
        return p.posX == q.posX && p.posY == q.posY && p.posZ == q.posZ && p.motionX == q.motionX && p.motionY == q.motionY && p.motionZ == q.motionZ
                && p.onGround == q.onGround && p.sprinting == q.sprinting && p.collidedHorizontally == q.collidedHorizontally && p.medium == q.medium;
    }
}
