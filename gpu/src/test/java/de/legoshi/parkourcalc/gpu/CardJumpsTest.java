package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.Movement263;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.junit.Assume;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

public class CardJumpsTest {

    private static final int BLOCKS = 9;
    private static final int GAP = 4;
    private static final double HALF = 0.3F;
    private static final double TALL = 1.8F;
    private static final double[] CUBE = {0, 0, 0, 1, 1, 1};

    private interface Uses {
        void on(RouteCard card);
    }

    private static final class Once implements RouteCard.Work {
        private final Uses uses;
        private final CountDownLatch done = new CountDownLatch(1);
        private Throwable fault;

        private Once(Uses uses) {
            this.uses = uses;
        }

        @Override
        public void open(RouteCard card, double share) {
        }

        @Override
        public boolean round(RouteCard card) {
            try {
                uses.on(card);
            } catch (RuntimeException | AssertionError e) {
                fault = e;
            }
            done.countDown();
            return false;
        }
    }

    private static void plays(MovementRules rules, String text, Uses uses) throws Exception {
        RouteCard.Setup any = new RouteCard.Setup();
        any.anyDevice = true;
        RouteCard card = RouteCard.start(rules, any, text);
        for (int i = 0; i < 6000 && !card.isReady() && !card.isOver(); i++) Thread.sleep(10L);
        Assume.assumeFalse(card.status(), card.status().contains(RouteCard.NO_OPENCL));
        Once once = new Once(uses);
        assertTrue(card.status(), card.offer(once));
        assertTrue(card.status(), once.done.await(60, TimeUnit.SECONDS));
        card.close();
        if (once.fault != null) throw new AssertionError(once.fault);
    }

    private static FastWorld stones(MovementRules rules) {
        FastWorld w = new FastWorld(-8, 56, -8, 8, 76, GAP * BLOCKS + 8).play(rules);
        BlockKind stone = rules.longAxisFirst ? Movement263.kind("minecraft:stone", 0, 0.6F, CUBE, false) : BlockKind.of("stone", 0, 0.6F, CUBE);
        for (int i = 0; i < BLOCKS; i++) w.set(xOf(i), 63, GAP * i, stone);
        return w;
    }

    private static int xOf(int block) {
        return block % 3 - 1;
    }

    private static double[] spot(int block) {
        return new double[]{xOf(block) - HALF, xOf(block) + 1 + HALF, GAP * block - HALF, GAP * block + 1 + HALF, 64.0};
    }

    private static CardWorld.Box whole(FastWorld w) {
        return new CardWorld.Box(w.minX(), w.minY(), w.minZ(), w.maxX(), w.maxY(), w.maxZ());
    }

    private static FastPlayer standing(FastWorld w, int block) {
        FastPlayer p = new FastPlayer();
        Movement189.on(w).reset(p, xOf(block) + 0.5, 64.0, GAP * block + 0.5, 0.0, -0.0784, 0.0, 0.0F);
        p.onGround = true;
        return p;
    }

    private static FastPlayer after(FastWorld w, FastPlayer from, CardJumps.Rows rows) {
        FastPlayer p = from.copy();
        Movement189 m = Movement189.on(w);
        for (int t = 0; t < rows.keys.length; t++) {
            p.yaw = rows.yaws[t];
            m.tick(p, rows.keys[t]);
        }
        return p;
    }

    private static void isOn(double[] spot, FastPlayer p) {
        isOn(spot, p, p);
    }

    private static void isOn(double[] spot, FastPlayer p, FastPlayer over) {
        assertTrue("on the ground", p.onGround);
        assertEquals(spot[4], p.minY, 0.0);
        assertTrue(p.posX + " " + p.posZ, over.maxX > spot[0] + HALF && over.minX < spot[1] - HALF && over.maxZ > spot[2] + HALF && over.minZ < spot[3] - HALF);
    }

    private static void jumps(MovementRules rules) throws Exception {
        plays(rules, CardJumps.TEXT, card -> {
            FastWorld w = stones(rules);
            CardJumps jumps = new CardJumps(card, 64, 0.05);
            jumps.plays(w, whole(w));
            List<FastPlayer> players = new ArrayList<>();
            List<CardJumps.Ask> asks = new ArrayList<>();
            int[] places = new int[BLOCKS - 1];
            for (int i = 0; i + 1 < BLOCKS; i++) {
                places[i] = 3 * i + 1;
                players.add(standing(w, i));
                double[] to = spot(i + 1);
                asks.add(new CardJumps.Ask(new int[]{places[i]}, to[0], to[1], to[2], to[3], to[4], 0.0, 1.0));
            }
            jumps.holds(players, places);
            CardJumps.Answer[] answers = jumps.answers(asks, new CardJumps.Wish(400, 8.0F, 0.0F, 4));
            for (int i = 0; i < answers.length; i++) {
                assertNotNull("jump " + i, answers[i].first);
                assertTrue(answers[i].best.ticks >= answers[i].first.ticks);
                assertTrue(answers[i].best.worth >= answers[i].first.worth);
                List<CardJumps.Landing> both = Arrays.asList(answers[i].first, answers[i].best);
                CardJumps.Rows[] rows = jumps.rows(both);
                for (int k = 0; k < 2; k++) {
                    CardJumps.Landing one = both.get(k);
                    assertNotNull("rows of jump " + i, rows[k]);
                    assertEquals(one.ticks, rows[k].keys.length);
                    FastPlayer p = after(w, players.get(i), rows[k]);
                    isOn(spot(i + 1), p);
                    assertEquals(one.x, (float) p.posX, 0.0F);
                    assertEquals(one.motionZ, (float) p.motionZ, 0.0F);
                }
                jumps.holdsEnds(both, new int[]{40, 41});
                if (i + 2 >= BLOCKS) continue;
                double[] to = spot(i + 2);
                CardJumps.Answer next = jumps.answers(Arrays.asList(new CardJumps.Ask(new int[]{40, 41}, to[0], to[1], to[2], to[3], to[4], 0.0, 1.0)), new CardJumps.Wish(400, 8.0F, 0.0F, 4))[0];
                if (next.first == null) continue;
                FastPlayer middle = after(w, players.get(i), rows[next.first.start - 40]);
                isOn(to, after(w, middle, jumps.rows(Arrays.asList(next.first))[0]));
            }
        });
    }

    private static void flights(MovementRules rules) throws Exception {
        plays(rules, CardFlights.TEXT, card -> {
            FastWorld w = stones(rules);
            CardWorld.Box box = whole(w);
            double[][] spots = new double[BLOCKS][];
            int[] bounds = new int[BLOCKS];
            CardFlights.Grid grid = new CardFlights.Grid(box);
            int[][] links = new int[BLOCKS][];
            double[][] weights = new double[BLOCKS][];
            double[][][] aims = new double[BLOCKS][][];
            for (int i = 0; i < BLOCKS; i++) {
                spots[i] = spot(i);
                bounds[i] = 8 * (BLOCKS - 1 - i);
                links[i] = i + 1 < BLOCKS ? new int[]{i + 1} : new int[]{i - 1};
                weights[i] = new double[]{1.0};
                aims[i] = new double[][]{spot(links[i][0])};
                grid.puts(xOf(i), 63, GAP * i, true, i);
            }
            CardFlights flights = new CardFlights(card, 4096, 64);
            flights.plays(w, box, new CardFlights.Tops(spots, bounds, links, aims, grid));
            flights.weighs(weights);
            FastPlayer first = standing(w, 0);
            List<CardFlights.Arrival> all = new ArrayList<>();
            all.add(flights.starts(first, 0, 0));
            CardFlights.Arrival best = null;
            Random order = new Random(1L);
            for (int round = 0; round < 60; round++) {
                List<CardFlights.Arrival> froms = new ArrayList<>();
                for (int top = 0; top + 1 < BLOCKS; top++) froms.addAll(flights.kept(top));
                Collections.shuffle(froms, order);
                for (CardFlights.Arrival one : flights.round(froms.toArray(new CardFlights.Arrival[0]), best == null ? 255 : best.tick)) {
                    all.add(one);
                    if (one.top == BLOCKS - 1 && one.loose == 0 && (best == null || one.tick < best.tick)) best = one;
                }
            }
            StringBuilder on = new StringBuilder();
            for (int top = 0; top < BLOCKS; top++) on.append(' ').append(flights.kept(top).size()).append('/').append(flights.landed[top]);
            assertNotNull("arrivals " + all.size() + on, best);
            for (int i = 0; i < all.size(); i += Math.max(1, all.size() / 200)) lands(w, flights, first, all.get(i), spots);
            lands(w, flights, first, best, spots);
        });
    }

    private static void lands(FastWorld w, CardFlights flights, FastPlayer first, CardFlights.Arrival end, double[][] spots) {
        CardJumps.Rows rows = flights.rows(end);
        assertEquals(end.tick, rows.keys.length);
        FastPlayer p = after(w, first, rows);
        if (end.from != null && end.loose == 0) isOn(spots[end.top], p, after(w, first, new CardJumps.Rows(Arrays.copyOf(rows.keys, end.tick - 1), rows.yaws)));
        assertEquals(end.x, (float) p.posX, 0.0F);
        assertEquals(end.motionZ, (float) p.motionZ, 0.0F);
    }

    @Test
    public void everyJumpLandsInTheGame() throws Exception {
        jumps(MovementRules.V1_8_9);
    }

    @Test
    public void everyJumpLandsInTheCrouchingGame() throws Exception {
        jumps(MovementRules.V26_3);
    }

    @Test
    public void everyFlightLandsInTheGame() throws Exception {
        flights(MovementRules.V1_8_9);
    }

    @Test
    public void everyFlightLandsInTheCrouchingGame() throws Exception {
        flights(MovementRules.V26_3);
    }
}
