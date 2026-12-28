package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;

import static org.junit.Assert.assertTrue;

public class HopGuideTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind PANE = BlockKind.of("minecraft:glass_pane", 0, 0.6F, new double[]{0, 0, 0.4375, 1, 1, 0.5625});
    private static final int MOST = 14;

    @Test
    public void aLandingAfterTheHeadHitsACeilingCounts() {
        FastWorld world = floor();
        world.set(0, 1, 3, PANE);
        for (int z = 0; z <= 6; z++) {
            world.set(0, 4, z, STONE);
        }
        HopGoal goal = HopGoal.stand(-0.3, 1.3, 3.1375, 3.8625, 2.0);
        int landed = 0;
        for (double z = 0.0; z < 2.2; z += 0.05) {
            landed += counts(world, goal, z, p -> p.onGround && p.posY == 2.0);
        }
        assertTrue("no jump lands on the pane", landed > 3);
    }

    private static int counts(FastWorld world, HopGoal goal, double z, Predicate<FastPlayer> ends) {
        Movement189 movement = Movement189.on(world);
        FastPlayer player = new FastPlayer();
        movement.setPosition(player, 0.5, 1.0, z);
        player.onGround = true;
        player.motionY = -0.0784000015258789;
        player.motionZ = 0.25;
        FastPlayer[] way = new FastPlayer[MOST];
        way[0] = player.copy();
        for (int i = 1; i < MOST; i++) {
            movement.tick(player, FastMovement.W | FastMovement.SPRINT | (i == 1 ? FastMovement.JUMP : 0));
            way[i] = player.copy();
            if (ends.test(player)) {
                neverTooLong(world, goal, way, i);
                return 1;
            }
        }
        return 0;
    }

    private static void neverTooLong(FastWorld world, HopGoal goal, FastPlayer[] way, int ticks) {
        Map<FastWorld, HopScene> scenes = new HashMap<FastWorld, HopScene>();
        HopGuide guide = new HopScenes().guide(new FastWorld[]{world}, way[0], goal, scenes, 1, HopRunup.PAST, 0, null);
        HopScene scene = scenes.get(world);
        HopNode node = null;
        for (int i = 0; i <= ticks; i++) {
            HopNode next = new HopTree(goal, way[i]).root(scene);
            next.scene = scene;
            boolean bumps = i > 0 && !way[i].onGround && way[i - 1].motionY > 0.0 && way[i].posY < way[i - 1].posY + way[i - 1].motionY - 1.0e-9;
            node = bumps ? new HopNode(node, HopNode.Kind.BUMP, next.y, next.vy, false, null, null, next.shade) : next.after(node);
            node.scene = scene;
            node.home = node.home();
            assertTrue("tick " + i + " of " + ticks + " counts as out of reach from " + way[0].posX + " " + way[0].posZ, guide.left(node) < HopGuide.NEVER);
        }
    }

    private static FastWorld floor() {
        FastWorld world = new FastWorld(-5, -2, -5, 8, 8, 8);
        for (int x = -4; x <= 6; x++) {
            for (int z = -4; z <= 1; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        return world;
    }
}
