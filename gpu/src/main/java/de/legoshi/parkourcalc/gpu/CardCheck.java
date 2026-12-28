package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.util.Random;

final class CardCheck {

    static final int TICKS = 16384;
    private static final int WORLDS = 4;
    private static final int EACH = TICKS / WORLDS;
    private static final int WALK = 32;
    private static final int MARGIN = 2;
    private static final int FIELDS = 11;
    private static final int LOCAL = 64;
    private static final int OVER = 1 << 28;
    private static final double[] NONE = {};
    private static final double[] CUBE = {0, 0, 0, 1, 1, 1};
    private static final double[] STAIR = {0, 0, 0, 1, 0.5, 1, 0.5, 0.5, 0, 1, 1, 1};

    private CardCheck() {
    }

    static int wrong(RouteCard card, MovementRules rules) {
        int wrong = 0;
        for (int i = 0; i < WORLDS; i++) {
            Random r = new Random(41L + i);
            FastWorld w = world(r).play(rules);
            wrong += wrong(card, w, r);
        }
        return wrong;
    }

    private static BlockKind[] kinds() {
        return new BlockKind[]{
                BlockKind.of("stone", 0, 0.6F, CUBE), BlockKind.of("ice", 0, 0.98F, CUBE), BlockKind.of("slime", 0, 0.8F, CUBE),
                BlockKind.of("soul_sand", 0, 0.6F, new double[]{0, 0, 0, 1, 0.875, 1}), BlockKind.of("web", 0, 0.6F, NONE),
                BlockKind.of("water", 0, 0.6F, NONE), BlockKind.of("water", 3, 0.6F, NONE), BlockKind.of("water", 9, 0.6F, NONE),
                BlockKind.of("lava", 0, 0.6F, NONE), BlockKind.of("ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1}),
                BlockKind.of("trapdoor", 4, 0.6F, new double[]{0, 0, 0.8125, 1, 1, 1}), BlockKind.of("vine", 1, 0.6F, NONE),
                BlockKind.of("fence", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1.5, 0.625}),
                BlockKind.of("stone_stairs", 0, 0.6F, STAIR), BlockKind.of("stone_slab", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5, 1}),
                BlockKind.of("bed", 0, 0.6F, new double[]{0, 0, 0, 1, 0.5625, 1})
        };
    }

    private static FastWorld world(Random r) {
        BlockKind[] kinds = kinds();
        int ox = r.nextInt(8001) - 4000, oz = r.nextInt(8001) - 4000;
        FastWorld w = new FastWorld(ox - MARGIN, 60 - MARGIN, oz - MARGIN, ox + 15 + MARGIN, 71 + MARGIN, oz + 15 + MARGIN);
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y < 12; y++) {
                    if (y == 1 ? r.nextInt(12) > 0 : r.nextInt(y < 6 ? 6 : 14) == 0) {
                        w.set(ox + x, 60 + y, oz + z, kinds[r.nextInt(kinds.length)]);
                    }
                }
            }
        }
        return w;
    }

    private static FastPlayer start(FastWorld w, Movement189 m, Random r) {
        FastPlayer p = new FastPlayer();
        m.reset(p, w.minX() + 1 + MARGIN + r.nextDouble() * 14, w.minY() + 2 + MARGIN + r.nextInt(12) * 0.5, w.minZ() + 1 + MARGIN + r.nextDouble() * 14,
                (r.nextDouble() - 0.5) * 0.6, r.nextDouble() - 0.6, (r.nextDouble() - 0.5) * 0.6, (r.nextFloat() - 0.5F) * 720F);
        p.speed = r.nextInt(3);
        p.jumpBoost = r.nextInt(3);
        return p;
    }

    private static int wrong(RouteCard card, FastWorld w, Random r) {
        Movement189 m = Movement189.on(w);
        double[] in = new double[FIELDS * EACH], want = new double[FIELDS * EACH], got = new double[FIELDS * EACH];
        float[] yaw = new float[EACH];
        int[] bits = new int[EACH], amp = new int[EACH], keys = new int[EACH];
        int[] wantBits = new int[EACH], gotBits = new int[EACH], wantMedium = new int[EACH], gotMedium = new int[EACH];
        FastPlayer p = null;
        for (int i = 0; i < EACH; i++) {
            if (i % WALK == 0) p = start(w, m, r);
            keys[i] = r.nextInt(3) == 0 ? r.nextInt(128) : 1 | 64 | r.nextInt(2) << 4;
            p.yaw += (r.nextFloat() - 0.5F) * 40F;
            put(p, in, i, EACH);
            yaw[i] = p.yaw;
            bits[i] = bits(p);
            amp[i] = p.speed | p.slowness << 8 | p.jumpBoost << 16;
            m.tick(p, keys[i]);
            put(p, want, i, EACH);
            wantBits[i] = bits(p);
            wantMedium[i] = p.medium;
        }
        CardWorld world = new CardWorld(card, w, new CardWorld.Box(w.minX() + MARGIN, w.minY() + MARGIN, w.minZ() + MARGIN,
                w.maxX() - MARGIN, w.maxY() - MARGIN, w.maxZ() - MARGIN));
        cl_mem out = card.buffer(8L * FIELDS * EACH, null), outBits = card.buffer(4L * EACH, null), outMedium = card.buffer(4L * EACH, null);
        RouteCard.Kernel k = card.kernel("", "tick_one");
        card.arg(k, world.parts);
        card.arg(k, card.buffer(8L * FIELDS * EACH, Pointer.to(in)), card.buffer(4L * EACH, Pointer.to(yaw)),
                card.buffer(4L * EACH, Pointer.to(bits)), card.buffer(4L * EACH, Pointer.to(amp)), card.buffer(4L * EACH, Pointer.to(keys)),
                out, outBits, outMedium);
        card.arg(k, EACH);
        card.launch(k, EACH, LOCAL);
        card.read(out, 8L * FIELDS * EACH, Pointer.to(got));
        card.read(outBits, 4L * EACH, Pointer.to(gotBits));
        card.read(outMedium, 4L * EACH, Pointer.to(gotMedium));

        int wrong = 0;
        for (int i = 0; i < EACH; i++) {
            if ((gotBits[i] & OVER) != 0) continue;
            boolean same = gotBits[i] == wantBits[i] && gotMedium[i] == wantMedium[i];
            for (int f = 0; f < FIELDS; f++) same &= got[f * EACH + i] == want[f * EACH + i];
            if (!same) wrong++;
        }
        return wrong;
    }

    static void put(FastPlayer p, double[] to, int i, int count) {
        double[] all = {p.posX, p.posZ, p.minX, p.minY, p.minZ, p.maxX, p.maxY, p.maxZ, p.motionX, p.motionY, p.motionZ};
        for (int f = 0; f < FIELDS; f++) to[f * count + i] = all[f];
    }

    static int bits(FastPlayer p) {
        return (p.onGround ? 1 : 0) | (p.collidedHorizontally ? 1 << 1 : 0) | (p.inWater ? 1 << 2 : 0) | (p.inWeb ? 1 << 3 : 0)
                | (p.sprinting ? 1 << 4 : 0) | (p.sneaking ? 1 << 5 : 0) | (p.prevSneak ? 1 << 6 : 0)
                | (p.prevMoveForward >= 0.8F ? 1 << 7 : 0) | p.sprintToggleTimer << 8 | p.sprintingTicksLeft << 12 | p.jumpTicks << 22
                | (p.jumpMovementFactor != 0.02F ? 1 << 26 : 0) | (p.collidedVertically ? 1 << 27 : 0) | (p.lowBox ? 1 << 30 : 0);
    }
}
