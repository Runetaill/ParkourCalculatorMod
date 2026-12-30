package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Random;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RunUpTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.0, 0.0, 0.0, 1.0, 1.0, 1.0});

    private static double[] block(int from, int to) {
        return new double[]{from - 0.3, to + 1.3, -0.3, 1.3};
    }

    private static RunUp.Floor floor(int from, int to) {
        return new RunUp.Floor(block(from, to), 1.0, false);
    }

    @Test
    public void aLongFloorGivesTheSpeedThatOneBlockDoesNot() {
        RunUp runs = new RunUp(0, 0, 0);
        double[] far = block(6, 6);
        assertTrue(runs.mayReach(Collections.singletonList(floor(-9, 0)), far, 1.0, false));
        assertFalse(runs.mayReach(Collections.singletonList(floor(0, 0)), far, 1.0, false));
        assertTrue(runs.mayReach(Collections.singletonList(floor(0, 0)), block(5, 5), 1.0, false));
        assertFalse(runs.mayReach(Collections.singletonList(floor(0, 0)), block(5, 5), 2.0, false));
    }

    @Test
    public void whateverARandomPlayerLandsIsNeverRefused() {
        Random dice = new Random(11L);
        int landed = 0;
        for (int round = 0; round < 60; round++) {
            FastWorld world = new FastWorld(-12, -2, -12, 16, 8, 16);
            int x = 3 + dice.nextInt(4);
            int y = dice.nextInt(3) - 1;
            int z = dice.nextInt(3);
            world.set(-4, 0, 0, STONE);
            world.set(0, 0, 0, STONE);
            world.set(x, y, z, STONE);
            double[] goal = {x - 0.3, x + 1.3, z - 0.3, z + 1.3};
            RunUp runs = new RunUp(1, 0, 0);
            boolean own = runs.mayReach(Collections.singletonList(floor(0, 0)), goal, y + 1.0, false);
            boolean over = runs.mayReach(Arrays.asList(floor(-4, -4), floor(0, 0)), goal, y + 1.0, false);
            for (int i = 0; i < 300; i++) {
                boolean before = i % 2 == 0;
                landed += flies(world, dice, before ? -4 : 0, goal, y + 1.0) ? 1 : 0;
                if (reached) {
                    assertTrue(round + " " + i, before ? over : own);
                }
            }
        }
        assertTrue("landed " + landed, landed > 100);
    }

    private boolean reached;

    private boolean flies(FastWorld world, Random dice, int start, double[] goal, double height) {
        Movement189 moves = Movement189.on(world);
        FastPlayer at = new FastPlayer();
        moves.reset(at, start + dice.nextDouble() * 1.4 - 0.2, 1.0, dice.nextDouble() * 1.4 - 0.2, 0.0, -0.0784000015258789, 0.0, -90.0F);
        at.onGround = true;
        at.speed = 1;
        reached = false;
        float turn = (float) dice.nextGaussian() * 1.5F;
        float yaw = -90.0F + (float) dice.nextGaussian() * 15.0F;
        int wait = dice.nextInt(4);
        for (int tick = 0; tick < 60 && at.posY > -3.0; tick++) {
            boolean jumps = at.onGround && wait-- <= 0;
            wait = at.onGround ? wait : dice.nextInt(2);
            yaw += turn;
            at.yaw = yaw;
            moves.tick(at, FastMovement.W | FastMovement.SPRINT | (jumps ? FastMovement.JUMP : 0));
            if (at.onGround && Math.abs(at.posY - height) < 1.0e-6 && at.posX > goal[0] && at.posX < goal[1] && at.posZ > goal[2] && at.posZ < goal[3]) {
                reached = true;
                return true;
            }
        }
        return false;
    }
}
