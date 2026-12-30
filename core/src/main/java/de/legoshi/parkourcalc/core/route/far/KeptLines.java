package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class KeptLines implements HeapFloor.Eased {

    interface Owner {
        void rests();
    }

    private static final long MOST = Runtime.getRuntime().maxMemory() / 2_500_000L;
    private static final long LEAST = 32L;

    private final long most;
    private final Map<HopLine, WeakReference<Owner>> used = new LinkedHashMap<HopLine, WeakReference<Owner>>(16, 0.75F, true);

    KeptLines() {
        this(MOST);
    }

    KeptLines(long most) {
        this.most = most;
        HeapFloor.eases(this);
    }

    HopLine uses(Owner owner, HopLine line) {
        if (line != null && isNew(owner, line)) {
            rests(Math.max(LEAST, HeapFloor.share(most, this)));
        }
        return line;
    }

    @Override
    public void eases() {
        rests(0L);
    }

    int size() {
        synchronized (used) {
            return used.size();
        }
    }

    private boolean isNew(Owner owner, HopLine line) {
        synchronized (used) {
            if (used.get(line) != null) {
                return false;
            }
            used.put(line, new WeakReference<Owner>(owner));
            return true;
        }
    }

    private void rests(long most) {
        List<Owner> old = new ArrayList<Owner>();
        synchronized (used) {
            Iterator<WeakReference<Owner>> eldest = used.values().iterator();
            for (long over = used.size() - most; over > 0L; over--) {
                Owner owner = eldest.next().get();
                eldest.remove();
                if (owner != null) {
                    old.add(owner);
                }
            }
        }
        old.forEach(Owner::rests);
    }
}
