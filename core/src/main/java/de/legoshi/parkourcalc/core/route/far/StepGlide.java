package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

final class StepGlide {

    private static final int RUN = StepRuns.RUN | FastMovement.A;
    private static final int LEAP = StepRuns.RUN | FastMovement.JUMP;
    private static final float ASIDE = 45.0F;
    private static final int AIR = 40;
    private static final int LATEST_HOP = 24;
    private static final int LONGEST = 700;
    private static final double SAME_HEIGHT = 0.01;
    private static final double AHEAD = 1.62;
    private static final double HOPE = 0.3;
    private static final double BELOW = 0.5;
    private static final double LOW = 3.0;
    private static final double STANDS = 0.3;
    private static final double SHORT = 50.0;
    private static final double NEVER = 1.0e9;
    private static final int FIRST = 1500;
    private static final int KEPT = 24;
    private static final int FEWEST = 8;
    private static final int FRESH = 5;
    private static final double BACKWARD = 50.0;
    private static final double SPREAD = 20.0;
    private static final double WIDEST = 40.0;
    private static final int BACK = 0;
    private static final int FORWARD = 1;
    private static final int JUMP = 2;
    private static final int EARLY = 3;
    private static final int LATE = 4;
    private static final int DEEP = 5;
    private static final int HOP = 6;
    private static final int HEADINGS = 7;

    private static final class Plan {
        private final int[] counts;
        private final float[] headings;
        private double misses = NEVER;

        private Plan(int[] counts, float[] headings) {
            this.counts = counts;
            this.headings = headings;
        }

        private Plan copy() {
            return new Plan(counts.clone(), headings.clone());
        }
    }

    private final StepWorlds worlds;
    private final StepArrival from;
    private final StepLand.Node to;
    private final Random random;
    private final Movement189 movement;
    private final FastPlayer p;
    private final int[] keys = new int[AIR + LONGEST];
    private final float[] yaws = new float[AIR + LONGEST];
    private final List<Plan> best = new ArrayList<Plan>();
    private int ticks;

    StepGlide(StepWorlds worlds, StepArrival from, StepLand.Node to, long seed) {
        this.worlds = worlds;
        this.from = from;
        this.to = to;
        this.random = new Random(seed);
        this.movement = Movement189.on(worlds.at(from.tick));
        this.p = from.player.copy();
    }

    static boolean asks(StepArrival from, StepLand.Node to, StepWorlds worlds) {
        if (!from.player.onGround || from.node.slime || !to.stands() && !to.aim) {
            return false;
        }
        FastWorld world = worlds.at(from.tick);
        FastPlayer at = from.player;
        for (int x = (int) Math.floor(Math.min(at.posX, to.x)) - 1; x <= Math.max(at.posX, to.x) + 1; x++) {
            for (int z = (int) Math.floor(Math.min(at.posZ, to.z)) - 1; z <= Math.max(at.posZ, to.z) + 1; z++) {
                for (int y = (int) Math.floor(to.height); y <= at.posY + 1; y++) {
                    if (world.at(x, y, z).has(BlockKind.WEB)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    StepArrival lands(long nanos) {
        StepClock clock = StepClock.after(nanos);
        float straight = (float) Math.toDegrees(Math.atan2(p.posX - to.x, to.z - p.posZ));
        for (int i = 0; !clock.over(); i++) {
            Plan plan = i < FIRST || best.size() < FEWEST || random.nextInt(FRESH) == 0 ? fresh(straight) : changed(best.get((int) (best.size() * Math.pow(random.nextDouble(), 2.0))).copy());
            plan.misses = misses(plan);
            if (plan.misses == 0.0) {
                return new StepArrival(from, to, p.copy(), Arrays.copyOf(keys, ticks), Arrays.copyOf(yaws, ticks));
            }
            if (plan.misses < NEVER && (best.size() < KEPT || plan.misses < best.get(KEPT - 1).misses)) {
                best.add(plan);
                best.sort(Comparator.comparingDouble(one -> one.misses));
                if (best.size() > KEPT) {
                    best.remove(KEPT);
                }
            }
        }
        return null;
    }

    private Plan fresh(float straight) {
        int[] counts = {random.nextInt(3) == 0 ? 0 : random.nextInt(12), random.nextInt(9), random.nextInt(12), Math.max(0, random.nextInt(5) - 2)};
        float[] headings = new float[HEADINGS];
        for (int i = 0; i < HEADINGS; i++) {
            headings[i] = straight + (float) (i == BACK ? 180.0 + random.nextGaussian() * BACKWARD : random.nextGaussian() * SPREAD);
        }
        return new Plan(counts, headings);
    }

    private Plan changed(Plan plan) {
        double size = WIDEST * Math.pow(10.0, -2.5 * random.nextDouble());
        for (int i = random.nextInt(3); i >= 0; i--) {
            int one = random.nextInt(HEADINGS + plan.counts.length);
            if (one < HEADINGS) {
                plan.headings[one] += (float) (random.nextGaussian() * size);
            } else {
                plan.counts[one - HEADINGS] = Math.max(0, plan.counts[one - HEADINGS] + random.nextInt(5) - 2);
            }
        }
        return plan;
    }

    private double misses(Plan plan) {
        p.copyFrom(from.player);
        ticks = 0;
        for (int i = 0; i < plan.counts[0] + plan.counts[1]; i++) {
            if (ticks >= AIR - 1 || !tick(RUN, plan.headings[i < plan.counts[0] ? BACK : FORWARD] + ASIDE).onGround) {
                return NEVER;
            }
        }
        tick(LEAP, plan.headings[JUMP]);
        int since = ticks;
        int hops = plan.counts[3];
        while (!p.inWeb) {
            if (there()) {
                return 0.0;
            }
            if (p.onGround && hops > 0 && ticks < AIR) {
                hops--;
                tick(LEAP, plan.headings[HOP]);
            } else if (p.onGround || p.posY < to.height - BELOW || ticks - since > LATEST_HOP || ticks >= AIR) {
                return SHORT + beside();
            } else {
                tick(RUN, plan.headings[ticks - since < plan.counts[2] ? EARLY : LATE] + ASIDE);
            }
        }
        double missing = beside() - AHEAD * (p.posY - to.height);
        if (p.posY < to.height || missing > HOPE) {
            return 1.0 + Math.max(0.0, missing) + LOW * Math.max(0.0, to.height - p.posY);
        }
        double above = beside();
        while (ticks < keys.length && !p.onGround && p.posY > to.height - SAME_HEIGHT) {
            above = p.posY >= to.height ? beside() : above;
            tick(RUN, plan.headings[DEEP] + ASIDE);
        }
        return there() ? 0.0 : Math.min(1.0, p.onGround ? beside() + STANDS : above + SAME_HEIGHT);
    }

    private FastPlayer tick(int pressed, float yaw) {
        keys[ticks] = pressed;
        yaws[ticks] = yaw;
        worlds.tick(movement, p, from.tick + ticks++, pressed, yaw);
        return p;
    }

    private boolean there() {
        return p.onGround && Math.abs(p.posY - to.height) < SAME_HEIGHT && beside() == 0.0;
    }

    private double beside() {
        double out = NEVER;
        for (double[] rect : to.rects) {
            out = Math.min(out, Math.hypot(Math.max(0.0, Math.max(rect[0] - p.posX, p.posX - rect[1])), Math.max(0.0, Math.max(rect[2] - p.posZ, p.posZ - rect[3]))));
        }
        return out;
    }
}
