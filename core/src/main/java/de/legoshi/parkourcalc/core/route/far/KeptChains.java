package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopChain;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;

import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class KeptChains implements HeapFloor.Eased {

    private static final long MOST = Runtime.getRuntime().maxMemory() / 50_000L;

    private final long most;
    private final Map<List<Object>, HopChain.Search> rests = new LinkedHashMap<List<Object>, HopChain.Search>();
    private final Set<List<Object>> done = new HashSet<List<Object>>();
    private long size;
    private boolean used;

    KeptChains() {
        this(MOST);
    }

    KeptChains(long most) {
        this.most = most;
    }

    synchronized boolean isDone(List<Object> key) {
        return done.contains(key);
    }

    synchronized HopChain.Search takes(List<Object> key) {
        HopChain.Search out = rests.remove(key);
        size -= out == null ? 0L : out.size();
        return out;
    }

    void rests(List<Object> key, HopChain.Search search) {
        if (search.isDone()) {
            synchronized (this) {
                done.add(key);
            }
            return;
        }
        if (isNew()) {
            HeapFloor.eases(this);
        }
        long room = HeapFloor.share(most, this);
        synchronized (this) {
            takes(key);
            rests.put(key, search);
            size += search.size();
            drops(room);
        }
    }

    @Override
    public synchronized void eases() {
        drops(0L);
    }

    synchronized int count() {
        return rests.size();
    }

    synchronized long size() {
        return size;
    }

    private synchronized boolean isNew() {
        boolean out = !used;
        used = true;
        return out;
    }

    private void drops(long most) {
        for (Iterator<HopChain.Search> eldest = rests.values().iterator(); size > most && eldest.hasNext(); ) {
            size -= eldest.next().size();
            eldest.remove();
        }
    }
}
