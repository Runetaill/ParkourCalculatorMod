package de.legoshi.parkourcalc.core.route.far;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

final class StepPools {

    static final StepPools DRY = new StepPools(null, Collections.<int[]>emptyList());
    private static final int TILE = 6;

    private final int[][] pools;
    private final int[][] boxes;
    private final Map<Integer, List<Integer>> tiles = new HashMap<Integer, List<Integer>>();

    StepPools(StepPatch.Grid grid, List<int[]> pools) {
        this.pools = pools.toArray(new int[0][]);
        this.boxes = new int[pools.size()][];
        for (int i = 0; i < boxes.length; i++) {
            int[] box = boxes[i] = StepPatch.box(grid, StepBlocks.around(pools.get(i)[0], pools.get(i)[2]));
            for (int word = box[0] >> TILE; word <= box[1] >> TILE; word++) {
                for (int part = box[2] >> TILE; part <= box[3] >> TILE; part++) {
                    tiles.computeIfAbsent(tile(word, part), k -> new ArrayList<Integer>()).add(i);
                }
            }
        }
    }

    private static int tile(int word, int part) {
        return word << 16 | part;
    }

    boolean near(int[] box) {
        for (int word = box[0] >> TILE; word <= box[1] >> TILE && !tiles.isEmpty(); word++) {
            for (int part = box[2] >> TILE; part <= box[3] >> TILE; part++) {
                for (int i : tiles.getOrDefault(tile(word, part), Collections.<Integer>emptyList())) {
                    int[] pool = boxes[i];
                    if (pool[0] <= box[1] && pool[1] >= box[0] && pool[2] <= box[3] && pool[3] >= box[2]) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    List<int[]> met(StepPatch cells) {
        int[] span = new int[4];
        cells.box(span, 0);
        if (boxes.length == 0 || span[0] > span[1]) {
            return Collections.emptyList();
        }
        IntStream.Builder met = IntStream.builder();
        for (int word = span[2]; word <= span[3]; word++) {
            for (int part = span[0] >> TILE; part <= span[1] >> TILE; part++) {
                for (int i : tiles.getOrDefault(tile(word, part), Collections.<Integer>emptyList())) {
                    if (cells.meets(boxes[i])) {
                        met.add(i);
                    }
                }
            }
        }
        List<int[]> out = new ArrayList<int[]>();
        met.build().sorted().distinct().forEach(i -> out.add(pools[i]));
        return out;
    }
}
