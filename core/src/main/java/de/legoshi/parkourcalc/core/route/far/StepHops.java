package de.legoshi.parkourcalc.core.route.far;

import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collection;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.Function;

final class StepHops extends AbstractMap<StepLand.Node, StepLand.Hop> {

    private static final StepLand.Hop[] NONE = new StepLand.Hop[0];
    private static final int[] FREE = new int[0];
    private static final int LISTED = 8;
    private static final int MIXES = 0x9E3779B9;

    private StepLand.Hop[] all = NONE;
    private int[] slots = FREE;
    private int count;
    private int listed;

    @Override
    public StepLand.Hop get(Object key) {
        int at = key instanceof StepLand.Node ? find((StepLand.Node) key) : -1;
        return at < 0 ? null : all[at];
    }

    @Override
    public boolean containsKey(Object key) {
        return get(key) != null;
    }

    @Override
    public StepLand.Hop put(StepLand.Node to, StepLand.Hop hop) {
        if (hop.to != to) {
            throw new IllegalArgumentException("a hop is kept under the place it leads to");
        }
        int at = find(to);
        if (at < 0) {
            adds(hop);
            return null;
        }
        StepLand.Hop old = all[at];
        all[at] = hop;
        return old;
    }

    void adds(StepLand.Hop hop) {
        if (count == all.length) {
            all = Arrays.copyOf(all, Math.max(4, count + (count >> 1)));
        }
        all[count++] = hop;
    }

    private int find(StepLand.Node to) {
        if (count <= LISTED) {
            for (int i = 0; i < count; i++) {
                if (all[i].to == to) {
                    return i;
                }
            }
            return -1;
        }
        lists();
        for (int slot = slot(to); slots[slot] != 0; slot = slot + 1 & slots.length - 1) {
            if (all[slots[slot] - 1].to == to) {
                return slots[slot] - 1;
            }
        }
        return -1;
    }

    private void lists() {
        if (count * 4 > slots.length * 3) {
            slots = new int[Integer.highestOneBit(2 * count) << 1];
            listed = 0;
        }
        while (listed < count) {
            int slot = slot(all[listed].to);
            while (slots[slot] != 0) {
                slot = slot + 1 & slots.length - 1;
            }
            slots[slot] = ++listed;
        }
    }

    private int slot(StepLand.Node to) {
        int mixed = to.id * MIXES;
        return (mixed ^ mixed >>> 16) & slots.length - 1;
    }

    @Override
    public int size() {
        return count;
    }

    @Override
    public Collection<StepLand.Hop> values() {
        return new AbstractCollection<StepLand.Hop>() {
            @Override
            public Iterator<StepLand.Hop> iterator() {
                return each(hop -> hop);
            }

            @Override
            public int size() {
                return count;
            }
        };
    }

    @Override
    public Set<StepLand.Node> keySet() {
        return new AbstractSet<StepLand.Node>() {
            @Override
            public Iterator<StepLand.Node> iterator() {
                return each(hop -> hop.to);
            }

            @Override
            public boolean contains(Object key) {
                return containsKey(key);
            }

            @Override
            public int size() {
                return count;
            }
        };
    }

    @Override
    public Set<Entry<StepLand.Node, StepLand.Hop>> entrySet() {
        return new AbstractSet<Entry<StepLand.Node, StepLand.Hop>>() {
            @Override
            public Iterator<Entry<StepLand.Node, StepLand.Hop>> iterator() {
                return each(hop -> new SimpleImmutableEntry<StepLand.Node, StepLand.Hop>(hop.to, hop));
            }

            @Override
            public int size() {
                return count;
            }
        };
    }

    private <T> Iterator<T> each(Function<StepLand.Hop, T> of) {
        return new Iterator<T>() {
            private int at;

            @Override
            public boolean hasNext() {
                return at < count;
            }

            @Override
            public T next() {
                if (at >= count) {
                    throw new NoSuchElementException();
                }
                return of.apply(all[at++]);
            }
        };
    }
}
