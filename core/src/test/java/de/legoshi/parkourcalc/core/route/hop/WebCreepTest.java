package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WebCreepTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WEB = BlockKind.of("minecraft:web", 0, 0.6F, new double[0]);
    private static final int KEYS = FastMovement.W | FastMovement.A | FastMovement.SPRINT;
    private static final double[][] SLOT = {{-0.7, -0.3, 7.0, 8.3}};
    private static final double HEIGHT = 3.0;
    private static final int MOST = 600;

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 30);

    @Before
    public void aSlotBehindACorner() {
        world.set(-1, 2, 7, STONE);
        for (int y = 3; y <= 5; y++) {
            world.set(0, y, 7, STONE);
            world.set(-2, y, 7, STONE);
            world.set(-1, y, 6, WEB);
            world.set(0, y, 6, WEB);
        }
    }

    private FastPlayer caught() {
        FastPlayer p = new FastPlayer();
        Movement189.on(world).reset(p, 0.9, 4.1, 6.0, 0.0, 0.0, 0.0, 0.0F);
        p.inWeb = true;
        return p;
    }

    private boolean lands(WebCreep.Course course) {
        FastPlayer p = caught();
        Movement189 movement = Movement189.on(world);
        for (int i = 0; i < MOST && !p.onGround && p.posY > HEIGHT - 0.5; i++) {
            double straight = Math.toDegrees(Math.atan2(p.posX - SLOT[0][1], SLOT[0][2] - p.posZ));
            p.yaw = (course == null ? (float) straight : course.yaw(p)) + 45.0F;
            movement.tick(p, course != null && course.arrived(p) ? 0 : KEYS);
        }
        return p.onGround && p.posY == HEIGHT && p.posX >= SLOT[0][0] && p.posX <= SLOT[0][1] && p.posZ >= SLOT[0][2];
    }

    @Test
    public void theWayGoesAroundTheCorner() {
        double way = new WebCreep(world, SLOT, HEIGHT).way(0.9, 6.0, 4.1);
        assertEquals(Math.hypot(1.2, 0.7) + 0.3, way, 0.01);
    }

    @Test
    public void creepingAroundTheCornerLandsWhereCreepingStraightFallsShort() {
        assertFalse(lands(null));
        assertTrue(lands(new WebCreep(world, SLOT, HEIGHT).course(0.1)));
    }

    @Test
    public void onlyACobwebBesideTheLandingLeadsToIt() {
        assertTrue(WebCreep.leads(world, SLOT, HEIGHT));
        assertFalse(WebCreep.leads(world, new double[][]{{-0.7, -0.3, 12.0, 13.0}}, HEIGHT));
    }
}
