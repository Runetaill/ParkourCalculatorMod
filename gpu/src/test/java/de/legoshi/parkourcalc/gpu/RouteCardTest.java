package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.concurrent.RunGroup;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.jocl.CL;
import org.jocl.CLException;
import org.jocl.Pointer;
import org.jocl.cl_mem;
import org.junit.Assume;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class RouteCardTest {

    private static final class OnAny extends RouteCard.Setup {
        private final String from;
        private final String to;

        OnAny(String from, String to) {
            anyDevice = true;
            this.from = from;
            this.to = to;
        }

        @Override
        String text() {
            String text = super.text();
            assertTrue(from, text.contains(from));
            return text.replace(from, to);
        }
    }

    private static boolean waits(BooleanSupplier until) throws InterruptedException {
        for (int i = 0; i < 6000 && !until.getAsBoolean(); i++) Thread.sleep(10L);
        return until.getAsBoolean();
    }

    private static RouteCard ready(RouteCard.Setup setup) throws InterruptedException {
        RouteCard card = RouteCard.start(MovementRules.V1_8_9, setup);
        waits(() -> card.isReady() || card.isOver());
        Assume.assumeFalse(card.status(), card.status().contains(RouteCard.NO_OPENCL));
        assertTrue(card.status(), card.isReady());
        return card;
    }

    private static RouteCard ready() throws InterruptedException {
        return ready(new OnAny("", ""));
    }

    @Test
    public void withoutACardItIsOffWithAReason() throws Exception {
        RouteCard.Setup none = new RouteCard.Setup();
        none.anyDevice = true;
        none.device = "no such card";
        RouteCard card = RouteCard.start(MovementRules.V1_8_9, none);
        assertTrue(waits(card::isOver));
        assertTrue(card.status(), card.status().startsWith("off, "));
        assertFalse(card.offer(new Rounds(1)));
    }

    @Test
    public void theTicksOfTheCardAreTheOnesOfTheGame() throws Exception {
        ready().close();
        for (MovementRules rules : new MovementRules[]{MovementRules.V1_12_2, MovementRules.V1_20_4, MovementRules.V1_21_3, MovementRules.V26_3}) {
            RouteCard later = RouteCard.start(rules, new OnAny("", ""));
            assertTrue(waits(() -> later.isReady() || later.isOver()));
            assertTrue(rules.version + " " + later.status(), later.isReady());
            later.close();
        }
    }

    @Test
    public void aCardWithWrongAnswersIsNotUsed() throws Exception {
        ready().close();
        RouteCard card = RouteCard.start(MovementRules.V1_8_9, new OnAny("0.9800000190734863", "0.98"));
        assertTrue(waits(() -> card.isReady() || card.isOver()));
        assertTrue(card.status(), card.status().contains("differ"));
    }

    @Test
    public void aKernelThatDoesNotBuildTurnsItOff() throws Exception {
        ready().close();
        RouteCard card = RouteCard.start(MovementRules.V1_8_9, new OnAny("FN void tick(", "FN nothing tick("));
        assertTrue(waits(() -> card.isReady() || card.isOver()));
        assertTrue(card.status(), card.status().contains("does not build"));
    }

    @Test
    public void theWorldIsCutToTheBlocksAroundTheWay() {
        FastWorld w = new FastWorld(-100, 0, -100, 100, 80, 100);
        FastPlayer a = new FastPlayer(), b = new FastPlayer();
        a.posX = -0.5;
        a.minY = 70.0;
        a.posZ = 95.5;
        b.posX = 12.25;
        b.minY = 5.5;
        b.posZ = 90.0;
        CardWorld.Box box = CardWorld.Box.around(w, Arrays.asList(a, b));
        assertArrayEquals(new int[]{-10, 0, 81, 21, 80, 100}, new int[]{box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ});
        assertEquals(32L * 81L * 20L, box.cells());
    }

    private static class Rounds implements RouteCard.Work {
        final List<Double> shares = new CopyOnWriteArrayList<>();
        final CountDownLatch done = new CountDownLatch(1);
        int left;

        Rounds(int left) {
            this.left = left;
        }

        @Override
        public void open(RouteCard card, double share) {
            shares.add(share);
        }

        @Override
        public boolean round(RouteCard card) {
            if (--left > 0) return true;
            done.countDown();
            return false;
        }
    }

    @Test
    public void aLongLaunchGivesEveryRunFewerTurnsAndLosesNone() throws Exception {
        OnAny slow = new OnAny("", "");
        slow.sliceMillis = 3.0;
        RouteCard card = ready(slow);
        int items = 256, most = 1 << 20;
        long[] played = new long[1];
        int[] last = new int[1], got = new int[items];
        Rounds work = new Rounds(30) {
            RouteCard.Kernel k;
            cl_mem out;

            @Override
            public void open(RouteCard on, double share) {
                super.open(on, share);
                k = on.kernel("__kernel void adds(__global int* out, int turns, ulong mix) { int i = (int) get_global_id(0); uint v = i + (uint) (mix >> 32); "
                        + "for (int t = 0; t < turns * 64; t++) v = v * 1664525u + 1013904223u; out[i] += v == 7u ? 0 : turns; }", "adds");
                out = on.buffer(4L * items, Pointer.to(new int[items]));
            }

            @Override
            public boolean round(RouteCard on) {
                int turns = on.turns(k, 1, most);
                on.arg(on.arg(on.arg(on.again(k), out), turns), 5L << 32);
                on.launch(k, items, 1, turns, 1);
                played[0] += turns;
                last[0] = turns;
                on.read(out, 4L * items, Pointer.to(got));
                return super.round(on);
            }
        };
        assertTrue(card.offer(work));
        assertTrue(work.done.await(20, TimeUnit.SECONDS));
        for (int v : got) assertEquals(played[0], v);
        assertTrue("turns " + last[0], last[0] > 1 && last[0] < most);
        assertTrue(card.isReady());
        card.close();
    }

    @Test
    public void aFullCardIsAskedForHalfAndGoesOn() throws Exception {
        RouteCard card = ready();
        Rounds work = new Rounds(3) {
            @Override
            public void open(RouteCard on, double share) {
                super.open(on, share);
                if (share == 1.0) on.buffer(Long.MAX_VALUE / 4, null);
                if (share == 0.5) throw new CLException("full", CL.CL_MEM_OBJECT_ALLOCATION_FAILURE);
                cl_mem small = on.buffer(1024, null);
                on.release(small);
            }
        };
        assertTrue(card.offer(work));
        assertTrue(work.done.await(20, TimeUnit.SECONDS));
        assertEquals(Arrays.asList(1.0, 0.5, 0.25), work.shares);
        assertTrue(card.isReady());
        card.close();
    }

    @Test
    public void aWorldTheTablesCannotHoldIsLeftOutAndTheCardGoesOn() throws Exception {
        RouteCard card = ready();
        FastWorld w = new FastWorld(0, 60, 0, 15, 71, 15);
        w.set(4, 61, 4, BlockKind.of("stone", 0, 0.6F, new double[]{0, 0, 0, 1, 0.3, 1}));
        Rounds first = new Rounds(1) {
            @Override
            public void open(RouteCard on, double share) {
                super.open(on, share);
                new CardWorld(on, w, new CardWorld.Box(0, 60, 0, 15, 71, 15));
            }
        };
        Rounds second = new Rounds(1);
        assertTrue(card.offer(first));
        assertTrue(card.offer(second));
        assertTrue(second.done.await(20, TimeUnit.SECONDS));
        assertEquals(Arrays.asList(1.0), first.shares);
        assertEquals(1L, first.done.getCount());
        assertTrue(card.isReady());
        card.close();
    }

    @Test
    public void aCardThatStaysFullOrBreaksIsOff() throws Exception {
        RuntimeException[] faults = {new CLException("still full", CL.CL_OUT_OF_RESOURCES), new CLException("lost", CL.CL_INVALID_COMMAND_QUEUE)};
        for (RuntimeException fault : faults) {
            RouteCard card = ready();
            assertTrue(card.offer(new Rounds(1) {
                @Override
                public boolean round(RouteCard on) {
                    throw fault;
                }
            }));
            assertTrue(waits(card::isOver));
            assertTrue(card.status(), card.status().contains(fault.getMessage()));
        }
    }

    @Test
    public void aStoppedSearchLeavesTheCardOnForTheNextOne() throws Exception {
        RunGroup search = new RunGroup("search");
        List<RouteCard> made = new ArrayList<>();
        Thread first = search.thread("first", () -> made.add(RouteCard.start(MovementRules.V1_8_9, new OnAny("", ""))));
        first.start();
        first.join();
        RouteCard card = made.get(0);
        assertTrue(waits(() -> card.isReady() || card.isOver()));
        Assume.assumeFalse(card.status(), card.status().contains(RouteCard.NO_OPENCL));
        search.halt();
        Rounds next = new Rounds(3);
        assertTrue(card.offer(next));
        assertTrue(card.status(), next.done.await(60L, TimeUnit.SECONDS));
        assertFalse(card.isOver());
        card.close();
    }

    @Test
    public void aCardThatDoesNotAnswerIsGivenUp() throws Exception {
        OnAny quick = new OnAny("", "");
        quick.hangNanos = 300_000_000L;
        RouteCard card = ready(quick);
        CountDownLatch end = new CountDownLatch(1);
        assertTrue(card.offer(new Rounds(1) {
            @Override
            public boolean round(RouteCard on) {
                on.calls(() -> {
                    try {
                        end.await();
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
                return false;
            }
        }));
        assertTrue(waits(card::isOver));
        assertTrue(card.status(), card.status().contains("does not answer"));
        assertFalse(card.offer(new Rounds(1)));
        end.countDown();
    }
}
