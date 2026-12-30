package de.legoshi.parkourcalc.core.route.model;

import org.junit.Test;

import java.lang.management.MemoryPoolMXBean;
import java.lang.management.MemoryUsage;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.Collections;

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
    public void onlyTheOldPartCountsWhereItsSizeIsFixed() {
        assertEquals(1700L, HeapFloor.most(Arrays.asList(pool("PS Eden Space", 450L), pool("PS Old Gen", 1700L)), 2350L));
        assertEquals(2350L, HeapFloor.most(Collections.singletonList(pool("G1 Old Gen", 1700L)), 2350L));
        assertEquals(2350L, HeapFloor.most(Collections.singletonList(pool("PS Old Gen", -1L)), 2350L));
    }

    private static MemoryPoolMXBean pool(String name, long most) {
        return (MemoryPoolMXBean) Proxy.newProxyInstance(HeapFloorTest.class.getClassLoader(), new Class<?>[]{MemoryPoolMXBean.class},
                (self, method, args) -> method.getName().equals("getName") ? name : new MemoryUsage(0L, 0L, 0L, most));
    }

    @Test
    public void beforeTheFirstFullCleaningTheHeapIsNeverCalledFull() {
        assertEquals(0.6, HeapFloor.share(95L, 0L, 100L), 1.0e-9);
        assertEquals(0.95, HeapFloor.share(95L, -1L, 100L), 1.0e-9);
    }
}
