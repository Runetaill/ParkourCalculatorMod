package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class HopCornerTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    @Test
    public void aTickThatEndsAtAWallStillHitsTheBlockBesideItOnTheWay() {
        FastWorld world = new FastWorld(-5, -2, -5, 8, 6, 8);
        for (int x = -4; x <= 6; x++) {
            for (int z = -4; z <= 6; z++) {
                world.set(x, 0, z, STONE);
            }
        }
        world.set(0, 1, 2, STONE);
        world.set(1, 1, 2, STONE);
        world.set(1, 1, 0, STONE);
        FastPlayer player = new FastPlayer();
        Movement189 movement = Movement189.on(world);
        movement.setPosition(player, 0.6, 1.0, 0.5);
        player.onGround = true;
        player.motionX = 0.3;
        player.motionZ = 1.3;
        FastPlayer real = player.copy();
        real.yaw = -45.0F;
        movement.tick(real, FastMovement.W | FastMovement.SPRINT);
        assertEquals(0.7, real.posX, 1.0e-6);
        HopScene scene = new HopScene(new HopScenes(), 1, world, new int[]{-4, 0, -4}, new int[]{6, 5, 6}, player);
        HopNode node = new HopTree(HopGoal.stand(0.0, 2.0, 0.0, 2.0, 1.0), player).root(scene);
        node.scene = scene;
        HopNode next = new HopNode(node, HopNode.Kind.PRESS, node.y, node.vy, true, node.pad, null, node.shade.moved(0.13, 0.546).pinned(1, 1.7));
        next.side = 3;
        next.wall = 1.7;
        HopWalls walls = HopWalls.of(node, next);
        boolean across = false;
        for (int k = 0; k < walls.rects.length; k++) {
            double[] r = walls.rects[k];
            across |= walls.kinds[k] == HopWalls.ACROSS && 0.95 > r[0] && 0.95 < r[1] && player.posZ > r[2] && player.posZ < r[3];
        }
        assertTrue("the block beside the way is not seen", across);
    }
}
