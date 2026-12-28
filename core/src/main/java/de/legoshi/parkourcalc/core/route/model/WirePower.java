package de.legoshi.parkourcalc.core.route.model;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

final class WirePower {

    private static final int FULL = 15;
    private static final int[] DOWN = PressedBlocks.SIDES[0];
    private static final int[] UP = PressedBlocks.SIDES[1];
    private static final int[][] AROUND = {PressedBlocks.SIDES[2], PressedBlocks.SIDES[3], PressedBlocks.SIDES[4], PressedBlocks.SIDES[5]};
    private static final List<String> JOINED = Arrays.asList("_button", "lever", "redstone_torch", "redstone_block", "_plate", "comparator", "tripwire_hook", "trapped_chest", "daylight_detector",
            "daylight_detector_inverted", "detector_rail", "observer");

    private final FastWorld world;
    private final Map<List<Integer>, int[]> lit = new LinkedHashMap<List<Integer>, int[]>();

    WirePower(FastWorld world, int[][] powered) {
        this.world = world;
        Map<List<Integer>, Integer> strength = new HashMap<List<Integer>, Integer>();
        Deque<int[]> open = new ArrayDeque<int[]>();
        for (int[] from : powered) {
            for (int[] step : PressedBlocks.SIDES) {
                light(PressedBlocks.plus(from, step), FULL, strength, open);
            }
        }
        while (!open.isEmpty()) {
            int[] wire = open.poll();
            int left = strength.get(key(wire)) - 1;
            for (int[] side : left == 0 ? new int[0][] : AROUND) {
                int[] next = PressedBlocks.plus(wire, side);
                light(next, left, strength, open);
                if (!isCube(next) && isCube(PressedBlocks.plus(wire, DOWN))) {
                    light(PressedBlocks.plus(next, DOWN), left, strength, open);
                }
                if (!isCube(PressedBlocks.plus(wire, UP))) {
                    light(PressedBlocks.plus(next, UP), left, strength, open);
                }
            }
        }
    }

    List<int[]> pistons() {
        Map<List<Integer>, int[]> out = new LinkedHashMap<List<Integer>, int[]>();
        for (int[] wire : lit.values()) {
            for (int x = -2; x <= 2; x++) {
                for (int y = Math.abs(x) - 2; y <= 2 - Math.abs(x); y++) {
                    int most = 2 - Math.abs(x) - Math.abs(y);
                    for (int z = -most; z <= most; z++) {
                        int[] at = PressedBlocks.plus(wire, new int[]{x, y, z});
                        if (PistonMove.rests(PressedBlocks.kind(world, at)) && !out.containsKey(key(at)) && extendsPiston(at)) {
                            out.put(key(at), at);
                        }
                    }
                }
            }
        }
        return new ArrayList<int[]>(out.values());
    }

    private boolean extendsPiston(int[] at) {
        int[] way = PressedBlocks.SIDES[PressedBlocks.kind(world, at).meta & 7];
        int[] above = PressedBlocks.plus(at, UP);
        return Arrays.stream(PressedBlocks.SIDES).anyMatch(side -> side != way && powers(PressedBlocks.plus(at, side), side) || side != DOWN && powers(PressedBlocks.plus(above, side), side));
    }

    private boolean powers(int[] at, int[] side) {
        return isCube(at) ? Arrays.stream(PressedBlocks.SIDES).anyMatch(step -> pointsAgainst(PressedBlocks.plus(at, step), step)) : pointsAgainst(at, side);
    }

    private boolean pointsAgainst(int[] wire, int[] side) {
        if (!lit.containsKey(key(wire)) || side == DOWN) {
            return false;
        }
        List<int[]> joined = side == UP ? Collections.<int[]>emptyList() : Arrays.stream(AROUND).filter(step -> joins(wire, step)).collect(Collectors.toList());
        return joined.isEmpty() || joined.stream().allMatch(step -> step[0] * side[2] == step[2] * side[0]) && joined.contains(side);
    }

    private boolean joins(int[] wire, int[] side) {
        int[] next = PressedBlocks.plus(wire, side);
        BlockKind k = PressedBlocks.kind(world, next);
        if (k == null) {
            return false;
        }
        String name = PressedBlocks.name(k);
        if (isWire(k) || JOINED.stream().anyMatch(name::endsWith) || name.endsWith("_repeater") && ((k.meta & 1) == 0) == (side[2] != 0)) {
            return true;
        }
        return isCube(next) ? !isCube(PressedBlocks.plus(wire, UP)) && isWire(PressedBlocks.kind(world, PressedBlocks.plus(next, UP))) : isWire(PressedBlocks.kind(world, PressedBlocks.plus(next, DOWN)));
    }

    private void light(int[] at, int strength, Map<List<Integer>, Integer> known, Deque<int[]> open) {
        BlockKind k = PressedBlocks.kind(world, at);
        if (isWire(k) && k.meta == 0 && known.putIfAbsent(key(at), strength) == null) {
            lit.put(key(at), at);
            open.add(at);
        }
    }

    private boolean isCube(int[] at) {
        BlockKind k = PressedBlocks.kind(world, at);
        return k != null && PressedBlocks.carries(k);
    }

    private static boolean isWire(BlockKind k) {
        return k != null && PressedBlocks.name(k).equals("redstone_wire");
    }

    private static List<Integer> key(int[] at) {
        return Arrays.asList(at[0], at[1], at[2]);
    }
}
