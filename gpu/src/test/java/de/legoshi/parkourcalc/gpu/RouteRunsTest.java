package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteProbe;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.Movement263;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class RouteRunsTest {

    private static final int TICKS = 40;
    private static final double NEAR = 0.4;
    private static final double HALF = 0.3F;
    private static final double TALL = 1.8F;

    @BeforeClass
    public static void small() {
        System.setProperty("pkc.route.cardItems", "2048");
        System.setProperty("pkc.route.cardWindows", "4");
        System.setProperty("pkc.route.cardWidth", "256");
    }

    private static final class AnyCard extends RouteCard.Setup {
        private final String more;

        AnyCard(String more) {
            anyDevice = true;
            this.more = more;
        }

        @Override
        String text() {
            return super.text() + more;
        }
    }

    private static final class Near implements RouteGoal {
        private final AABB region;

        Near(FastPlayer p) {
            region = new AABB(new Vec3dCore(p.posX - NEAR, p.posY, p.posZ - NEAR), new Vec3dCore(p.posX + NEAR, p.posY, p.posZ + NEAR));
        }

        @Override
        public boolean reached(RouteProbe probe) {
            return false;
        }

        @Override
        public AABB region() {
            return region;
        }
    }

    private static final class Press implements WildCard.Asks {
        final CountDownLatch done = new CountDownLatch(1);
        final List<WildCard.Find> finds = new CopyOnWriteArrayList<>();
        final WildCourse course;
        int left;

        Press(WildCourse course, int rounds) {
            this.course = course;
            left = rounds;
        }

        @Override
        public WildCourse course() {
            if (left-- > 0) return course;
            done.countDown();
            return null;
        }

        @Override
        public void finds(WildCourse of, List<WildCard.Find> more) {
            finds.addAll(more);
        }
    }

    private static WildCourse course(MovementRules rules) {
        FastWorld w = new FastWorld(-8, 60, -8, 24, 80, 24).play(rules);
        double[] cube = {0, 0, 0, 1, 1, 1};
        BlockKind stone = rules.longAxisFirst ? Movement263.kind("minecraft:stone", 0, 0.6F, cube, false) : BlockKind.of("stone", 0, 0.6F, cube);
        for (int x = -8; x <= 24; x++) for (int z = -8; z <= 24; z++) w.set(x, 63, z, stone);
        FastPlayer p = new FastPlayer();
        p.posX = 0.5;
        p.posY = p.minY = 64.0;
        p.posZ = 0.5;
        p.minX = p.minZ = 0.5 - HALF;
        p.maxX = p.maxZ = 0.5 + HALF;
        p.maxY = 64.0 + TALL;
        p.onGround = true;
        Movement189 m = Movement189.on(w);
        FastPlayer[] states = new FastPlayer[TICKS + 1];
        int[] keys = new int[TICKS];
        float[] yaws = new float[TICKS];
        states[0] = p.copy();
        List<Integer> landings = new ArrayList<>();
        for (int t = 0; t < TICKS; t++) {
            keys[t] = FastMovement.W | FastMovement.SPRINT | (p.onGround ? FastMovement.JUMP : 0);
            yaws[t] = p.yaw = -20.0F + (t % 10 < 5 ? 25.0F : -25.0F);
            boolean flies = !p.onGround;
            m.tick(p, keys[t]);
            states[t + 1] = p.copy();
            if (flies && p.onGround) landings.add(t + 1);
        }
        List<WildCourse.Window> windows = new ArrayList<>();
        for (int to : landings) windows.add(new WildCourse.Window(0, to, new Near(states[to])));
        assertTrue("landings " + landings, landings.size() >= 3);
        return new WildCourse(w, states, keys, yaws, windows);
    }

    private static int plays(MovementRules rules, String more) throws InterruptedException {
        RouteCard card = RouteCard.start(rules, new AnyCard(more), CardChains.TEXT, CardWave.TEXT);
        for (int i = 0; i < 6000 && !card.isReady() && !card.isOver(); i++) Thread.sleep(10L);
        Assume.assumeFalse(card.status(), card.status().contains(RouteCard.NO_OPENCL));
        RouteRuns runs = new RouteRuns(card);
        WildCourse course = course(rules);
        int finds = 0;
        for (int press = 0; press < 2; press++) {
            Press asks = new Press(course, 8);
            assertTrue(card.status(), runs.plays(asks));
            assertTrue(card.status(), asks.done.await(60, TimeUnit.SECONDS));
            assertTrue(card.status(), card.isReady());
            for (WildCard.Find find : asks.finds) lands(course, find);
            assertTrue("press " + press, asks.finds.size() > 0);
            finds += asks.finds.size();
        }
        card.close();
        return finds;
    }

    private static void lands(WildCourse course, WildCard.Find find) {
        WildCourse.Window window = course.windows.get(find.window);
        assertTrue(find.keys.length < window.to - window.from);
        FastPlayer p = course.states[window.from].copy(), known = course.states[window.to];
        Movement189 m = Movement189.on(course.world);
        for (int t = 0; t < find.keys.length; t++) {
            p.yaw = find.yaws[t];
            m.tick(p, find.keys[t]);
        }
        assertTrue(p.onGround);
        assertEquals(known.posY, p.posY, 0.0);
        assertEquals(known.posX, p.posX, NEAR);
        assertEquals(known.posZ, p.posZ, NEAR);
    }

    @Test
    public void everyFindLandsInTheGame() throws Exception {
        plays(MovementRules.V1_8_9, "");
    }

    @Test
    public void everyFindLandsInTheLaterGame() throws Exception {
        plays(MovementRules.V1_12_2, "");
    }

    @Test
    public void everyFindLandsInTheCrouchingGames() throws Exception {
        plays(MovementRules.V1_20_4, "");
        plays(MovementRules.V1_21_3, "");
        plays(MovementRules.V26_3, "");
    }

    @Test
    public void aCardThatCannotBuildTheWavesPlaysWithoutThem() throws Exception {
        plays(MovementRules.V1_8_9, "\n#define atom_min no_such_call\n");
    }
}
