package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteProbe;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.Movement263;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.wild.WildArrival;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildGround;
import de.legoshi.parkourcalc.core.route.wild.WildRuns;
import de.legoshi.parkourcalc.core.route.wild.WildSearch;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Assume;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertTrue;

public class CardSearchTest {

    private static final int ROUNDS = 8;
    private static final long PLAYS_NANOS = 20_000_000L;
    private static final double HALF = 0.3F;
    private static final double TALL = 1.8F;
    private static final AABB GOAL = new AABB(new Vec3dCore(0.0, 64.0, 6.0), new Vec3dCore(1.0, 64.0, 7.0));

    @BeforeClass
    public static void small() {
        System.setProperty("pkc.route.cardSearchItems", "2048");
    }

    private static final class AnyCard extends RouteCard.Setup {
        AnyCard() {
            anyDevice = true;
        }
    }

    private static final class OnTop implements RouteGoal {
        @Override
        public boolean reached(RouteProbe probe) {
            return false;
        }

        @Override
        public AABB region() {
            return GOAL;
        }
    }

    private static final class Alone implements WildSearch.Route {
        @Override
        public double left(FastPlayer p) {
            return -1.0;
        }

        @Override
        public void takes(WildArrival next, boolean ends) {
        }
    }

    private static final class Grounds implements WildCard.Grounds {
        final CountDownLatch done = new CountDownLatch(1);
        final WildSearch search;
        final WildRuns runs;
        volatile AssertionError wrong;
        int left = ROUNDS;
        int finds;
        int changes;
        int soonest = Integer.MAX_VALUE;

        Grounds(FastWorld[] worlds, FastPlayer start) {
            search = new WildSearch(worlds, start, new OnTop(), 0, new Alone(), () -> Integer.MAX_VALUE, () -> false);
            search.starts(null, start, 0, new int[0], new float[0], null, -1.0);
            runs = new WildRuns(search, 1);
        }

        @Override
        public WildGround ground(int most) {
            WildGround ground = left-- > 0 && wrong == null ? search.ground(most) : null;
            if (ground == null) done.countDown();
            return ground;
        }

        @Override
        public void finds(WildGround ground, List<WildCard.Find> more) {
            finds += more.size();
            try {
                for (WildCard.Find find : more) plays(ground, find);
            } catch (AssertionError e) {
                wrong = e;
            }
            for (WildGround.Job job : ground.jobs) changes += job.keys.length > 0 ? 1 : 0;
            search.finds(ground, more);
            runs.run(PLAYS_NANOS);
        }

        private void plays(WildGround ground, WildCard.Find find) {
            WildArrival from = ground.jobs.get(find.window).from;
            FastPlayer p = from.player.copy();
            Movement189 m = Movement189.on(ground.world);
            double was = p.posY;
            for (int t = 0; t < find.keys.length; t++) {
                p.yaw = find.yaws[t];
                was = p.posY;
                m.tick(p, find.keys[t]);
                boolean ends = p.onGround && p.posY == GOAL.min.y && p.posX >= GOAL.min.x && p.posX <= GOAL.max.x && p.posZ >= GOAL.min.z && p.posZ <= GOAL.max.z;
                if (ends) soonest = Math.min(soonest, from.tick + t + 1);
            }
            assertTrue("a way ends on the ground or on the way down", p.onGround || p.posY < was);
        }
    }

    private static FastWorld world(MovementRules rules) {
        FastWorld w = new FastWorld(-6, 55, -6, 7, 75, 13).play(rules);
        double[] cube = {0, 0, 0, 1, 1, 1};
        BlockKind stone = rules.longAxisFirst ? Movement263.kind("minecraft:stone", 0, 0.6F, cube, false) : BlockKind.of("stone", 0, 0.6F, cube);
        w.set(0, 63, 0, stone);
        w.set(0, 63, 3, stone);
        w.set(0, 63, 6, stone);
        return w;
    }

    private static FastPlayer start() {
        FastPlayer p = new FastPlayer();
        p.posX = p.posZ = 0.5;
        p.posY = p.minY = 64.0;
        p.minX = p.minZ = 0.5 - HALF;
        p.maxX = p.maxZ = 0.5 + HALF;
        p.maxY = 64.0 + TALL;
        p.onGround = true;
        return p;
    }

    private static void plays(MovementRules rules, FastWorld... worlds) throws InterruptedException {
        RouteCard card = RouteCard.start(rules, new AnyCard(), CardSearch.TEXT);
        for (int i = 0; i < 6000 && !card.isReady() && !card.isOver(); i++) Thread.sleep(10L);
        Assume.assumeFalse(card.status(), card.status().contains(RouteCard.NO_OPENCL));
        Grounds grounds = new Grounds(worlds, start());
        assertTrue(card.status(), new RouteRuns(card).searches(grounds));
        assertTrue(card.status(), grounds.done.await(60, TimeUnit.SECONDS));
        assertTrue(card.status(), card.isReady());
        card.close();
        if (grounds.wrong != null) throw grounds.wrong;
        assertTrue(rules.version + " finds nothing", grounds.finds > 0);
        assertTrue(rules.version + " changes no way", grounds.changes > 0);
        assertTrue(rules.version + " never at the goal", grounds.soonest < Integer.MAX_VALUE);
    }

    @Test
    public void theCardGetsOverTwoGapsAndTheGamePlaysTheSameWays() throws Exception {
        plays(MovementRules.V1_8_9, world(MovementRules.V1_8_9));
    }

    @Test
    public void theLaterGamesToo() throws Exception {
        for (MovementRules rules : new MovementRules[]{MovementRules.V1_12_2, MovementRules.V1_20_4, MovementRules.V1_21_3, MovementRules.V26_3}) plays(rules, world(rules));
    }
}
