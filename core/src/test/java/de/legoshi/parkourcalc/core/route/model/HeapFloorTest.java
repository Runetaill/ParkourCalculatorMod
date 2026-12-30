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
}
