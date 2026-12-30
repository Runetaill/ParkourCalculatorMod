package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class GlideTest {

    private static final double[] FULL = {0, 0, 0, 1, 1, 1};
    private static final BlockKind[] KINDS = {
            BlockKind.of("minecraft:stone", 0, 0.6F, FULL),
            BlockKind.of("minecraft:stone", 0, 0.6F, FULL),
            BlockKind.of("minecraft:stone", 0, 0.6F, FULL),
            BlockKind.of("minecraft:ice", 0, 0.98F, FULL),
            BlockKind.of("minecraft:stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1}),
            BlockKind.of("minecraft:stone_slab", 8, 0.6F, new double[]{0, 0.5, 0, 1, 1, 1}),
            BlockKind.of("minecraft:stone_stairs", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1, 0.5, 0.5, 0, 1, 1, 1}),
            BlockKind.of("minecraft:snow_layer", 0, 0.6F, new double[]{0, 0, 0, 1, 0, 1}),
            BlockKind.of("minecraft:fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 0.625}),
            BlockKind.of("minecraft:glass_pane", 0, 0.6F, new double[]{0, 0, 0.4375, 1, 1, 0.5625}),
            BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1}),
            BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1}),
            BlockKind.of("minecraft:slime", 0, 0.8F, FULL),
            BlockKind.of("minecraft:soul_sand", 0, 0.6F, new double[]{0, 0, 0, 1, 0.875, 1}),
            BlockKind.of("minecraft:web", 0, 0.6F, new double[0]),
            BlockKind.of("minecraft:water", 0, 0.6F, new double[0]),
            BlockKind.of("minecraft:lava", 0, 0.6F, new double[0]),
            BlockKind.EMPTY
    };

    @Test
    public void theFastWayEndsWhereTheOldOneDoes() throws Exception {
        for (MovementRules rules : new MovementRules[]{MovementRules.V1_8_9, MovementRules.V1_12_2}) {
            int fast = 0, all = 0;
            for (int seed = 0; seed < 60; seed++) {
                Random random = new Random(seed);
                int kinds = 3 + random.nextInt(KINDS.length - 2);
                FastWorld world = world(random, rules, kinds);
                Movement189 movement = Movement189.on(world);
                Glide glide = new Glide(rules);
                for (int walk = 0; walk < 60; walk++) {
                    if (random.nextInt(6) == 0) {
                        if (random.nextBoolean()) world = world.copy();
                        for (int i = random.nextInt(30); i >= 0; i--) {
                            world.set(random.nextInt(12) - 6, random.nextInt(9), random.nextInt(12) - 6, KINDS[random.nextInt(kinds)]);
                        }
                        movement.world(world);
                    }
                    FastPlayer p = start(random, movement);
                    int keys = random.nextInt(64);
                    for (int t = 0; t < 40; t++) {
                        if (random.nextInt(4) == 0) keys = random.nextInt(64) & (random.nextInt(3) == 0 ? 63 : 63 & ~FastMovement.SNEAK);
                        p.yaw += (float) (random.nextGaussian() * 20.0D);
                        FastPlayer old = new FastPlayer();
                        old.copyFrom(p);
                        FastPlayer before = new FastPlayer();
                        before.copyFrom(p);
                        movement.walk(old, keys);
                        if (glide.plays(p, keys, world)) {
                            fast++;
                        } else {
                            same("untouched, seed " + seed + " walk " + walk + " tick " + t, before, p);
                            movement.walk(p, keys);
                        }
                        same(rules + " seed " + seed + " walk " + walk + " tick " + t, old, p);
                        all++;
                    }
                }
            }
            assertTrue(fast + " of " + all, fast > all / 3);
        }
    }

    private static FastPlayer start(Random random, Movement189 movement) {
        FastPlayer p = new FastPlayer();
        movement.reset(p, random.nextDouble() * 8.0D - 4.0D, random.nextInt(3) == 0 ? 1 + random.nextInt(8) : 1.0D + random.nextDouble() * 7.0D,
                random.nextDouble() * 8.0D - 4.0D, random.nextGaussian() * 0.3D, random.nextGaussian() * 0.5D, random.nextGaussian() * 0.3D,
                (float) (random.nextDouble() * 360.0D));
        p.onGround = random.nextBoolean();
        p.sprinting = random.nextBoolean();
        p.sprintingTicksLeft = p.sprinting ? 1 + random.nextInt(600) : 0;
        p.jumpTicks = random.nextInt(4);
        if (random.nextInt(4) == 0) {
            p.speed = random.nextInt(3);
            p.slowness = random.nextInt(3);
            p.jumpBoost = random.nextInt(3);
        }
        return p;
    }

    private static FastWorld world(Random random, MovementRules rules, int kinds) {
        FastWorld world = new FastWorld(-8, 0, -8, 8, 12, 8).play(rules);
        int part = 3 + random.nextInt(10);
        for (int x = -8; x <= 8; x++) {
            for (int y = 0; y <= 9; y++) {
                for (int z = -8; z <= 8; z++) {
                    if (y == 0 || random.nextInt(part) == 0) world.set(x, y, z, KINDS[random.nextInt(kinds)]);
                }
            }
        }
        return world;
    }

    private static void same(String at, FastPlayer expected, FastPlayer actual) throws Exception {
        for (Field field : FastPlayer.class.getFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            assertEquals(at + " " + field.getName(), field.get(expected), field.get(actual));
        }
    }
}
