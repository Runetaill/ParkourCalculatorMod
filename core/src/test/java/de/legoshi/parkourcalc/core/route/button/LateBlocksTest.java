package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteProbe;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LateBlocksTest {

    private static final int TICKS = 40;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.0, 0.0, 0.0, 1.0, 1.0, 1.0});
    private static final RouteGoal BEHIND = new RouteGoal() {
        @Override
        public boolean reached(RouteProbe probe) {
            return probe.position.z > 6.0;
        }

        @Override
        public AABB region() {
            return new AABB(new Vec3dCore(-9.0, 0.0, 6.0), new Vec3dCore(9.0, 3.0, 20.0));
        }
    };

    private final float[] yaws = new float[TICKS];
    private int shuts;

    @Before
    public void lastTickTheGateHasToBeOpen() {
        while (!passes(0, shuts)) {
            shuts++;
        }
        assertTrue(shuts > 5 && shuts < 25);
        assertTrue(!passes(1, shuts) && passes(1, shuts + 1));
    }

    private static FastWorld[] gate(int shuts) {
        FastWorld open = new FastWorld(-2, -2, -2, 3, 4, 20);
        for (int x = -2; x <= 2; x++) {
            for (int z = -2; z < 20; z++) {
                open.set(x, 0, z, STONE);
            }
        }
        FastWorld shut = open.copy();
        shut.set(0, 1, 4, STONE);
        FastWorld[] out = new FastWorld[TICKS + 1];
        Arrays.fill(out, 0, shuts + 1, open);
        Arrays.fill(out, shuts + 1, out.length, shut);
        return out;
    }

    private static int[] waiting(int ticks) {
        int[] keys = new int[TICKS];
        Arrays.fill(keys, ticks, TICKS, FastMovement.W);
        return keys;
    }

    private FastPlayer[] played(int[] keys, FastWorld[] worlds) {
        Movement189 movement = Movement189.on(worlds[0]);
        FastPlayer p = new FastPlayer();
        movement.setPosition(p, 0.5, 1.0, 0.5);
        p.onGround = true;
        FastPlayer[] out = new FastPlayer[TICKS + 1];
        out[0] = p.copy();
        for (int t = 0; t < TICKS; t++) {
            movement.world(worlds[t]);
            movement.tick(p, keys[t]);
            out[t + 1] = p.copy();
        }
        return out;
    }

    private boolean passes(int waits, int shuts) {
        return played(waiting(waits), gate(shuts))[TICKS].posZ > 6.0;
    }

    private LateBlocks blocks(int shuts, boolean byHand) {
        BlockOverride gate = byHand ? new BlockOverride(shuts + 2, BlockOverride.NO_END, 0, 1, 4, "minecraft:stone", "minecraft:air", true)
                : new BlockOverride(1, shuts + 1, 0, 1, 4, "minecraft:air", "minecraft:stone");
        return new LateBlocks(gate(shuts), Collections.singletonList(gate), 0, TICKS, BEHIND);
    }

    private boolean survives(LateBlocks blocks, int waits, int shuts) {
        return blocks.survives(waiting(waits), played(waiting(waits), gate(shuts)), yaws, states -> true);
    }

    private void keep(LateBlocks blocks, int waits, int shuts) {
        blocks.keep(waiting(waits), played(waiting(waits), gate(shuts)), yaws, states -> true);
    }

    @Test
    public void aWayWithASpareTickKeepsIt() {
        LateBlocks blocks = blocks(shuts + 1, false);
        keep(blocks, 0, shuts + 1);
        assertTrue(survives(blocks, 0, shuts + 1));
        assertFalse(survives(blocks, 1, shuts + 1));
    }

    @Test
    public void aWayWithoutASpareTickNeedsNone() {
        LateBlocks blocks = blocks(shuts, false);
        assertFalse(survives(blocks, 0, shuts));
        keep(blocks, 0, shuts);
        assertTrue(survives(blocks, 0, shuts));
    }

    @Test
    public void aClickThatMissesInALateTickCounts() {
        LateBlocks blocks = blocks(shuts, false);
        assertFalse(blocks.survives(waiting(0), played(waiting(0), gate(shuts)), yaws, states -> false));
        LateBlocks far = blocks(TICKS - 5, false);
        assertTrue(far.survives(waiting(0), played(waiting(0), gate(TICKS - 5)), yaws, states -> false));
    }

    @Test
    public void aBlockChangedByHandIsNeverLate() {
        assertTrue(survives(blocks(shuts, true), 0, shuts));
    }
}
