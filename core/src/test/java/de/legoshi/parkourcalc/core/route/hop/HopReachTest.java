package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class HopReachTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    @Test
    public void aBlockFarBelowTheKnownWayIsSeen() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        world.set(0, 9, 0, STONE);
        world.set(0, 2, 4, STONE);
        world.set(0, 9, 8, STONE);
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 10.0, 0.5);
        HopGoal goal = HopGoal.stand(-0.3, 1.3, 7.7, 9.3, 10.0);
        assertFalse(sees(world, start, goal, null, 3.0));
        double[] reach = HopRects.reach(HopRects.reach(null, 0.5, 10.0, 0.5), 0.5, 3.0, 4.5);
        assertTrue(sees(world, start, goal, reach, 3.0));
    }

    private static boolean sees(FastWorld world, FastPlayer start, HopGoal goal, double[] reach, double height) {
        Map<FastWorld, HopScene> used = new HashMap<FastWorld, HopScene>();
        new HopScenes().guide(new FastWorld[]{world}, start, goal, used, 1, 0.0, HopSearch.MOST, reach);
        return used.get(world).pads.stream().anyMatch(pad -> pad.height == height);
    }

    @Test
    public void aWindowMayBeginWithTheStartInTheAir() {
        FastWorld world = new FastWorld(-20, -10, -20, 30, 30, 20);
        world.set(0, 0, 0, STONE);
        world.set(0, 0, 3, STONE);
        FastPlayer player = new FastPlayer();
        player.follows = false;
        Movement189 movement = new Movement189(world);
        movement.setPosition(player, 0.5, 3.0, 0.5);
        FastPlayer[] states = new FastPlayer[60];
        states[0] = player.copy();
        int landed = 0;
        for (int i = 1; i < states.length; i++) {
            movement.tick(player, landed == 0 ? 0 : landed + 2 == i ? FastMovement.W | FastMovement.JUMP | FastMovement.SPRINT : landed + 1 == i ? 0 : FastMovement.W | FastMovement.SPRINT);
            states[i] = player.copy();
            landed = landed == 0 && player.onGround ? i : landed;
            if (landed > 0 && i > landed + 2 && player.onGround) {
                states = Arrays.copyOf(states, i + 1);
            }
        }
        FastPlayer end = states[states.length - 1];
        assertTrue(end.onGround && end.posZ > 2.0);
        HopTail line = HopTail.of(new HopScenes(), world, states, HopGoal.stand(-0.3, 1.3, 2.7, 4.3, 1.0), () -> false);
        assertTrue("stuck at " + line.stuck(), line.works());
        HopTail eased = line.eased(0.002);
        assertNotNull(eased.root(eased.end().line()[0].scene, states[0], 0));
    }
}
