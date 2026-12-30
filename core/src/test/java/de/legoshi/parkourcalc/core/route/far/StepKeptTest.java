package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import org.junit.Test;

import java.util.SplittableRandom;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class StepKeptTest {

    private final StepDarts.Place place = new StepDarts.Place(null, 20.0);
    private final StepArrival start = new StepArrival(null, new FastPlayer());

    @Test
    public void sameStateLaterIsNotWanted() {
        StepKept kept = new StepKept();
        assertTrue(kept.takes(held(0.2, 0.2, 0.1, 0.0, 10)));
        assertFalse(kept.wants(player(0.2, 0.2, 0.1, 0.0), 12, null, place));
        assertFalse(kept.takes(held(0.2, 0.2, 0.1, 0.0, 12)));
        assertEquals(1, kept.count());
    }

    @Test
    public void sameStateSoonerReplacesTheLaterOne() {
        StepKept kept = new StepKept();
        kept.takes(held(0.2, 0.2, 0.1, 0.0, 30));
        StepDarts.Held sooner = held(0.2, 0.2, 0.1, 0.0, 10);
        assertTrue(kept.takes(sooner));
        assertEquals(1, kept.count());
        assertSame(sooner, kept.any(new SplittableRandom(1L)));
    }

    @Test
    public void laterArrivalStaysWhenItIsFasterSomewhere() {
        StepKept kept = new StepKept();
        kept.takes(held(0.2, 0.2, 0.1, 0.0, 10));
        assertTrue(kept.takes(held(0.2, 0.2, -0.2, 0.0, 40)));
        assertEquals(2, kept.count());
    }

    @Test
    public void aLaterArrivalFromAnotherBlockIsKeptAsWell() {
        StepDarts.Place farther = new StepDarts.Place(null, 20.0);
        StepDarts.Place nearer = new StepDarts.Place(null, 20.0);
        StepKept kept = new StepKept();
        kept.takes(held(0.2, 0.2, 0.1, 0.0, 10, nearer));
        assertFalse(kept.wants(player(0.2, 0.2, 0.1, 0.0), 30, null, nearer));
        assertTrue(kept.wants(player(0.2, 0.2, 0.1, 0.0), 30, null, farther));
        StepDarts.Held late = held(0.2, 0.2, 0.1, 0.0, 30, farther);
        assertTrue(kept.takes(late));
        assertEquals(2, kept.sources().size());
        assertSame(late, kept.from(farther, new SplittableRandom(1L)));
    }

    @Test
    public void forgottenArrivalIsWantedAgain() {
        StepKept kept = new StepKept();
        StepDarts.Held one = held(0.2, 0.2, 0.1, 0.0, 10);
        kept.takes(one);
        kept.forgets(one);
        assertEquals(0, kept.count());
        assertTrue(kept.wants(one.at.player, 10, null, place));
    }

    @Test
    public void manyArrivalsStayReachable() {
        StepKept kept = new StepKept();
        SplittableRandom random = new SplittableRandom(3L);
        for (int i = 0; i < 5000; i++) {
            kept.takes(held(3.0 * random.nextDouble(), 3.0 * random.nextDouble(), 0.4 * random.nextDouble() - 0.2, 0.4 * random.nextDouble() - 0.2, 1 + random.nextInt(60)));
        }
        assertTrue(kept.count() > 50);
        assertTrue(kept.count() < 2500);
        for (int i = 0; i < 1000; i++) {
            StepDarts.Held one = kept.any(random);
            assertTrue(one.slots > 0);
            assertTrue(kept.beside(one, random).slots > 0);
        }
    }

    private StepDarts.Held held(double x, double z, double motionX, double motionZ, int tick) {
        return new StepDarts.Held(new StepArrival(start, null, player(x, z, motionX, motionZ), new int[tick], new float[tick]), null, null, place, null);
    }

    private StepDarts.Held held(double x, double z, double motionX, double motionZ, int tick, StepDarts.Place from) {
        StepDarts.Held before = new StepDarts.Held(start, null, null, from, null);
        return new StepDarts.Held(new StepArrival(start, null, player(x, z, motionX, motionZ), new int[tick], new float[tick]), before, null, place, null);
    }

    private static FastPlayer player(double x, double z, double motionX, double motionZ) {
        FastPlayer out = new FastPlayer();
        out.posX = x;
        out.posZ = z;
        out.motionX = motionX;
        out.motionZ = motionZ;
        out.onGround = true;
        return out;
    }
}
