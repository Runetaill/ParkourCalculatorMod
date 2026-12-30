package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class KeptChainsTest {

    private static final double OVER = 0.3;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);

    private final FastWorld world = new FastWorld(-10, -10, -10, 40, 30, 10);

    public KeptChainsTest() {
        for (int x = 0; x < 3; x++) {
            world.set(x, 0, 0, WATER);
            world.set(x, 1, 0, WATER);
        }
        world.set(3, 0, 0, STONE);
        world.set(3, 1, 0, STONE);
        world.set(7, 1, 0, STONE);
    }

    @Test
    public void searchesFromManyStatesInWaterShareOneLimit() {
        long one = stopped(0).size();
        assertTrue("a stopped search holds places", one > 100L);
        KeptChains kept = new KeptChains(4L * one);
        for (int i = 0; i < 40; i++) {
            kept.rests(key(i), stopped(i));
            assertTrue(kept.size() <= 4L * one);
        }
        assertTrue(kept.count() > 1 && kept.count() < 10);
        assertNull(kept.takes(key(0)));
        assertNotNull(kept.takes(key(39)));
    }

    @Test
    public void theSearchThatWasStoppedLastGoesOnWhereItStopped() {
        KeptChains kept = new KeptChains(1_000_000L);
        kept.rests(key(0), stopped(0));
        HopChain.Search search = kept.takes(key(0));
        assertTrue(search.lands(() -> false, (keys, yaws, end) -> true));
        assertEquals(0L, kept.size());
        assertNull(kept.takes(key(0)));
    }

    @Test
    public void whenMemoryIsShortAllOfThemGo() {
        KeptChains kept = new KeptChains(1_000_000L);
        kept.rests(key(0), stopped(0));
        kept.rests(key(1), stopped(1));
        assertEquals(2, kept.count());
        kept.eases();
        assertEquals(0, kept.count());
        assertEquals(0L, kept.size());
        assertFalse(kept.isDone(key(0)));
    }

    private static List<Object> key(int i) {
        return Collections.<Object>singletonList(i);
    }

    private HopChain.Search stopped(int i) {
        FastPlayer in = new FastPlayer();
        Movement189.on(world).setPosition(in, 1.5 + 0.001 * i, 0.9, 0.5);
        in.inWater = true;
        HopChain.Search out = new HopChain.Search(new HopScenes(), world, in, Arrays.asList(HopGoal.dip(-OVER, 3.0 + OVER, -OVER, 1.0 + OVER, 0, 1), top(3), top(7)));
        AtomicInteger asked = new AtomicInteger();
        assertFalse(out.lands(() -> asked.incrementAndGet() > 300, (keys, yaws, end) -> true));
        return out;
    }

    private static HopGoal top(int x) {
        return HopGoal.stand(x - OVER, x + 1.0 + OVER, -OVER, 1.0 + OVER, 2.0);
    }
}
