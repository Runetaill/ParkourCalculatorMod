package de.legoshi.parkourcalc.gpu;

import java.nio.LongBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class CardTeams {

    private static final int NOBODY = -1;

    private final int size;
    private final int[] windowOf;
    private Map<LongBuffer, Integer> known = new HashMap<LongBuffer, Integer>();
    private boolean[] stays;

    CardTeams(int items, int size) {
        this.size = size;
        windowOf = new int[items / size];
        Arrays.fill(windowOf, NOBODY);
        stays = new boolean[windowOf.length];
    }

    int[] shares(List<LongBuffer> windows, int[] weights) {
        Map<LongBuffer, Integer> next = new HashMap<LongBuffer, Integer>();
        for (int i = 0; i < windows.size(); i++) next.putIfAbsent(windows.get(i), i);
        int[] to = new int[known.size() == 0 ? 0 : 1 + known.values().stream().mapToInt(Integer::intValue).max().getAsInt()];
        Arrays.fill(to, NOBODY);
        for (Map.Entry<LongBuffer, Integer> old : known.entrySet()) to[old.getValue()] = next.getOrDefault(old.getKey(), NOBODY);
        known = next;

        int[] wanted = wanted(weights);
        int[] have = new int[weights.length];
        Deque<Integer> free = new ArrayDeque<Integer>();
        for (int team = 0; team < windowOf.length; team++) {
            int before = windowOf[team];
            int window = before == NOBODY || before >= to.length ? NOBODY : to[before];
            stays[team] = window != NOBODY && have[window] < Math.max(1, wanted[window]);
            windowOf[team] = stays[team] ? window : NOBODY;
            if (stays[team]) have[window]++;
            else free.add(team);
        }
        for (int window : byNeed(wanted, have)) {
            if (free.isEmpty()) break;
            windowOf[free.poll()] = window;
        }
        for (int i = 0; !free.isEmpty(); i++) windowOf[free.poll()] = i % weights.length;

        int[] out = new int[windowOf.length * size];
        for (int i = 0; i < out.length; i++) out[i] = windowOf[i / size];
        return out;
    }

    boolean stays(int item) {
        return stays[item / size];
    }

    private int[] wanted(int[] weights) {
        long all = 0L;
        for (int weight : weights) all += weight;
        int[] out = new int[weights.length];
        long have = 0L;
        long given = 0L;
        for (int i = 0; i < weights.length; i++) {
            have += weights[i];
            long upTo = have * windowOf.length / all;
            out[i] = (int) (upTo - given);
            given = upTo;
        }
        return out;
    }

    private static List<Integer> byNeed(int[] wanted, int[] have) {
        List<Integer> out = new ArrayList<Integer>();
        boolean more = true;
        for (int round = 0; more; round++) {
            more = false;
            for (int i = 0; i < wanted.length; i++) {
                if (wanted[i] - have[i] <= round) continue;
                out.add(i);
                more = true;
            }
        }
        return out;
    }
}
