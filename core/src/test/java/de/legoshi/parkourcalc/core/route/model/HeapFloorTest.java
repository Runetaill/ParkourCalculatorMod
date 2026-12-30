package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class HeapFloorTest {

    private static final class Keeper implements HeapFloor.Eased {
        @Override
        public void eases() {
        }
    }

    @Test
    public void searchesOfOneKindShareOneLimit() {
        Keeper first = new Keeper();
        HeapFloor.eases(first);
        assertEquals(1000L, HeapFloor.share(1000L, first));
        Keeper second = new Keeper();
        HeapFloor.Eased other = () -> { };
        HeapFloor.eases(second);
        HeapFloor.eases(other);
        assertEquals(500L, HeapFloor.share(1000L, first));
        assertEquals(500L, HeapFloor.share(1000L, second));
        assertEquals(1000L, HeapFloor.share(1000L, other));
    }

    @Test
    public void garbageNobodyCleanedYetDoesNotCountAsHeldMemory() {
        assertEquals(0.4, HeapFloor.share(95L, 40L, 100L), 1.0e-9);
        assertEquals(0.9, HeapFloor.share(95L, 90L, 100L), 1.0e-9);
        assertEquals(0.3, HeapFloor.share(30L, 90L, 100L), 1.0e-9);
    }

    @Test
    public void aHeapThatStaysHighForSixSecondsCountsAsTightButNotAsFull() {
        assertEquals(0.82, HeapFloor.suspects(0.6, 0.83, 0.9, 0.97), 1.0e-9);
        assertEquals(0.6, HeapFloor.suspects(0.6, 0.83, 0.7, 0.97), 1.0e-9);
        assertEquals(0.95, HeapFloor.suspects(0.95, 0.96, 0.96, 0.97), 1.0e-9);
    }

    @Test
    public void beforeTheFirstFullCleaningTheHeapIsNeverCalledFull() {
        assertEquals(0.6, HeapFloor.share(95L, 0L, 100L), 1.0e-9);
        assertEquals(0.95, HeapFloor.share(95L, -1L, 100L), 1.0e-9);
    }
}
