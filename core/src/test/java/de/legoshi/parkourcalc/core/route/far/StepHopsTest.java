package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepHopsTest {

    private static final int ROUNDS = 4000;
    private static final int THREADS = 8;

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 3, 0.6F, new double[]{0, 0, 0, 1, 1, 0.125});

    private final FastWorld world = new FastWorld(-12, -10, -12, 12, 20, 12);

    private static RouteGoal goal() {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, 7.7, 9.3, true, true), Constraint.range(Constraint.Field.Z, 7.7, 9.3, true, true)), 1.0);
    }

    private FastPlayer start() {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, 0.0F);
        player.onGround = true;
        return player.following();
    }

    private StepLand map() {
        for (int x = -8; x <= 8; x += 4) {
            for (int z = -8; z <= 8; z += 4) {
                world.set(x, 0, z, STONE);
            }
        }
        return new StepLand(world, null, start(), goal().region(), StepScope.FIRST.wider().wider(), StepDoors.NOTHING, StepCrew.ALONE, () -> false);
    }

    private static StepLand.Node widest(StepLand map) {
        return map.nodes.stream().max((a, b) -> Integer.compare(a.hops.size(), b.hops.size())).get();
    }

    @Test
    public void everyHopIsFoundAndTheOrderStays() {
        StepLand map = map();
        StepLand.Node from = widest(map);
        List<StepLand.Hop> all = new ArrayList<StepLand.Hop>(from.hops.values());
        assertTrue(all.size() > 8);
        StepHops hops = new StepHops();
        for (int i = 0; i < all.size(); i++) {
            assertNull(hops.get(all.get(i).to));
            if (i % 3 == 0) {
                hops.adds(all.get(i));
            } else {
                assertNull(hops.put(all.get(i).to, all.get(i)));
            }
            for (int k = 0; k <= i; k++) {
                assertSame(all.get(k), hops.get(all.get(k).to));
            }
        }
        assertSame(all.get(4), hops.put(all.get(4).to, all.get(4)));
        assertEquals(all, new ArrayList<StepLand.Hop>(hops.values()));
        assertEquals(all.size(), hops.keySet().size());
        assertFalse(hops.containsKey(null));
    }

    @Test(timeout = 60_000L)
    public void manyThreadsAskTheSameListForTheFirstTimeAtOnce() throws InterruptedException {
        List<StepLand.Hop> all = new ArrayList<StepLand.Hop>(widest(map()).hops.values());
        StepHops[] lists = new StepHops[ROUNDS];
        for (int i = 0; i < ROUNDS; i++) {
            lists[i] = new StepHops();
            all.forEach(lists[i]::adds);
        }
        AtomicInteger wrong = new AtomicInteger();
        AtomicInteger[] there = Stream.generate(AtomicInteger::new).limit(ROUNDS).toArray(AtomicInteger[]::new);
        List<Thread> threads = new ArrayList<Thread>();
        for (int t = 0; t < THREADS; t++) {
            Thread thread = new Thread(() -> {
                for (int i = 0; i < ROUNDS; i++) {
                    there[i].incrementAndGet();
                    while (there[i].get() < THREADS) {
                        Thread.yield();
                    }
                    for (StepLand.Hop hop : all) {
                        try {
                            wrong.addAndGet(lists[i].get(hop.to) == hop ? 0 : 1);
                        } catch (RuntimeException broken) {
                            wrong.incrementAndGet();
                        }
                    }
                }
            });
            thread.setDaemon(true);
            thread.start();
            threads.add(thread);
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertEquals(0, wrong.get());
    }

    @Test
    public void aMapCutOutOfALargeOneLeavesTheHopsOfTheLargeOneAlone() {
        StepLand whole = map();
        List<String> before = all(whole);
        StepLand part = new StepLand(whole, start(), goal().region(), node -> node.x > -2.0, () -> false);
        assertTrue(part.leads());
        assertEquals(before, all(whole));
        StepLand.Hop hop = widest(part).hops.values().iterator().next();
        assertNotSame(hop, whole.nodes.get(hop.from.id).hops.get(hop.to));
    }

    @Test
    public void aMapCutOutOfALargeOnePlansFlightsOntoLadders() {
        for (int y = 1; y <= 3; y++) {
            world.set(3, y, 0, STONE);
            world.set(3, y, 1, LADDER);
        }
        StepLand whole = map();
        assertTrue(hangsFrom(whole));
        assertTrue(hangsFrom(new StepLand(whole, start(), goal().region(), node -> true, () -> false)));
    }

    private static boolean hangsFrom(StepLand map) {
        return map.start.hops.keySet().stream().anyMatch(StepLand.Node::hangs);
    }

    private static List<String> all(StepLand map) {
        List<String> out = new ArrayList<String>();
        for (StepLand.Node node : map.nodes) {
            for (StepLand.Hop hop : node.hops.values()) {
                out.add(node.id + " " + hop.to.id + " " + hop.by.ticks + " " + hop.by.swims + " " + hop.by.bounce + " " + hop.by.weaker + " " + hop.by.soaked + " " + hop.by.rushed);
            }
        }
        return out;
    }
}
