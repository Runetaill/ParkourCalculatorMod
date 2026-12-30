package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.Random;

final class StepHeld {

    private static final int MORE_TICKS = 2;
    private static final double[] TURNS = {1.0, 4.0, 15.0, 45.0};
    private static final int[] SIDES = {0, FastMovement.A, FastMovement.D};

    private final StepWorlds worlds;
    private final StepArrival next;
    private final Random random;

    StepHeld(StepWorlds worlds, StepArrival next) {
        this.worlds = worlds;
        this.next = next;
        this.random = new Random(next.tick * 31L + next.keys.length);
    }

    StepArrival held(long nanos) {
        StepClock until = StepClock.after(nanos);
        int[] keys = Arrays.copyOf(next.keys, next.keys.length + MORE_TICKS);
        float[] yaws = Arrays.copyOf(next.yaws, keys.length);
        Arrays.fill(keys, next.keys.length, keys.length, next.keys[next.keys.length - 1]);
        Arrays.fill(yaws, next.yaws.length, yaws.length, next.yaws[next.yaws.length - 1]);
        Movement189 movement = Movement189.on(worlds.at(next.before.tick));
        double least = 1.0;
        while (!until.over()) {
            int[] otherKeys = keys.clone();
            float[] otherYaws = yaws.clone();
            for (int i = random.nextInt(3); i >= 0; i--) {
                changes(otherKeys, otherYaws);
            }
            FastPlayer p = next.before.player.copy();
            for (int t = 0; t < otherKeys.length; t++) {
                int tick = next.before.tick + t;
                worlds.tick(movement, p, tick, otherKeys[t], otherYaws[t]);
                if (!isThere(p, worlds.at(tick + 1))) {
                    continue;
                }
                double slips = worlds.slips(movement, p, tick + 1);
                if (slips <= least) {
                    least = slips;
                    keys = otherKeys;
                    yaws = otherYaws;
                }
                if (worlds.holds(p, tick + 1)) {
                    StepArrival out = new StepArrival(next.before, next.node, p, Arrays.copyOf(otherKeys, t + 1), Arrays.copyOf(otherYaws, t + 1));
                    out.asks(next.before, next.asked);
                    return out;
                }
                break;
            }
        }
        return null;
    }

    private void changes(int[] keys, float[] yaws) {
        int from = random.nextInt(keys.length);
        int to = from + 1 + random.nextInt(keys.length - from);
        if (random.nextInt(4) == 0) {
            int side = SIDES[random.nextInt(SIDES.length)];
            for (int t = from; t < to; t++) {
                keys[t] = keys[t] & ~(FastMovement.A | FastMovement.D) | side;
            }
            return;
        }
        double turn = random.nextGaussian() * TURNS[random.nextInt(TURNS.length)];
        for (int t = from; t < to; t++) {
            yaws[t] += (float) turn;
        }
    }

    private boolean isThere(FastPlayer p, FastWorld world) {
        FastPlayer at = next.player;
        return !p.onGround && Math.floor(p.posX) == Math.floor(at.posX) && Math.floor(p.posY) == Math.floor(at.posY) && Math.floor(p.posZ) == Math.floor(at.posZ) && StepWorlds.climbs(p, world);
    }
}
