package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopRects;
import de.legoshi.parkourcalc.core.route.hop.RunUp;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

final class StepRunUp {

    private static final double SAME = 1.0e-6;
    private static final double ROOF = 1.3;
    private static final double HEAD = 1.8;
    private static final double BESIDE = 0.3;
    private static final int CHANGES = BlockKind.LADDER | BlockKind.WEB | BlockKind.WATER | BlockKind.LAVA;

    private final StepLand map;
    private final FastWorld world;
    private final RunUp runs;
    private final Map<Integer, Optional<RunUp.Floor>> floors = new ConcurrentHashMap<Integer, Optional<RunUp.Floor>>();
    private final Map<List<Integer>, Boolean> known = new ConcurrentHashMap<List<Integer>, Boolean>();

    StepRunUp(StepLand map, FastWorld world, FastPlayer like) {
        this.map = map;
        this.world = world;
        this.runs = new RunUp(like.speed, like.slowness, like.jumpBoost);
    }

    boolean mayStand(StepMap.Step step) {
        return mayRun(Collections.singletonList(step));
    }

    boolean mayRun(List<StepMap.Step> line) {
        List<StepLand.Node> places = new ArrayList<StepLand.Node>();
        for (StepMap.Step step : line) {
            if (!step.doors.isEmpty() || step.swims || step.beside) {
                return true;
            }
            if (step.from.part != step.to.part || step == line.get(line.size() - 1)) {
                places.add(step.from);
            }
        }
        places.add(line.get(line.size() - 1).to);
        return mayPass(places);
    }

    boolean mayPass(List<StepLand.Node> places) {
        List<Integer> key = places.stream().map(place -> place.id).collect(Collectors.toList());
        Boolean before = known.get(key);
        if (before == null) {
            before = asks(places);
            known.put(key, before);
        }
        return before;
    }

    private boolean asks(List<StepLand.Node> places) {
        List<RunUp.Floor> over = new ArrayList<RunUp.Floor>();
        StepLand.Node to = places.get(places.size() - 1);
        for (int i = 0; i + 1 < places.size(); i++) {
            StepLand.Node from = places.get(i);
            RunUp.Floor floor = floors.computeIfAbsent(from.id, id -> Optional.ofNullable(floor(from))).orElse(null);
            if (floor == null || !isClear(from, places.get(i + 1))) {
                return true;
            }
            over.add(floor);
        }
        if (to.moved() || !to.hangs() && (!to.stands() || to.slime)) {
            return true;
        }
        double[][] goal = to.hangs() ? to.rects : ground(to).stream().flatMap(node -> Arrays.stream(node.rects)).toArray(double[][]::new);
        return runs.mayReach(over, HopRects.hull(goal), to.height, to.hangs());
    }

    private RunUp.Floor floor(StepLand.Node node) {
        List<StepLand.Node> all = ground(node);
        if (!node.stands() || all.stream().anyMatch(one -> one.slime || one.moved()) || map.nodes.stream().anyMatch(one -> one != map.start && one.part == node.part && one.stands() && Math.abs(one.height - node.height) > SAME)) {
            return null;
        }
        double[] rect = HopRects.hull(all.stream().flatMap(one -> Arrays.stream(one.rects)).toArray(double[][]::new));
        if (any(rect, node.height - 1.0, node.height - SAME, kind -> kind.slipperiness > 0.6F)) {
            return null;
        }
        double[] wide = {rect[0] - ROOF, rect[1] + ROOF, rect[2] - ROOF, rect[3] + ROOF};
        return new RunUp.Floor(rect, node.height, any(wide, node.height + HEAD, node.height + HEAD + ROOF, kind -> !kind.has(BlockKind.AIR)));
    }

    private List<StepLand.Node> ground(StepLand.Node node) {
        List<StepLand.Node> out = new ArrayList<StepLand.Node>();
        for (StepLand.Node one : map.standing(node.height - SAME, node.height + SAME)) {
            if (one != map.start && (one.part == node.part || Arrays.stream(one.rects).anyMatch(rect -> HopRects.touch(rect, node.region)))) {
                out.add(one);
            }
        }
        return out;
    }

    private boolean isClear(StepLand.Node from, StepLand.Node to) {
        double[] rect = HopRects.hull(new double[][]{HopRects.hull(from.rects), HopRects.hull(to.rects)});
        double[] wide = {rect[0] - BESIDE, rect[1] + BESIDE, rect[2] - BESIDE, rect[3] + BESIDE};
        int x = (int) Math.floor(to.x);
        int z = (int) Math.floor(to.z);
        for (int cx = (int) Math.floor(wide[0]); cx <= Math.floor(wide[1]); cx++) {
            for (int cz = (int) Math.floor(wide[2]); cz <= Math.floor(wide[3]); cz++) {
                if (!(to.hangs() && cx == x && cz == z) && anyAt(cx, cz, Math.min(from.height, to.height), from.height + HEAD + ROOF, kind -> kind.has(CHANGES))) {
                    return false;
                }
            }
        }
        return true;
    }

    private interface Kinds {
        boolean test(BlockKind kind);
    }

    private boolean any(double[] rect, double low, double high, Kinds kinds) {
        for (int x = (int) Math.floor(rect[0]); x <= Math.floor(rect[1]); x++) {
            for (int z = (int) Math.floor(rect[2]); z <= Math.floor(rect[3]); z++) {
                if (anyAt(x, z, low, high, kinds)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean anyAt(int x, int z, double low, double high, Kinds kinds) {
        for (int y = (int) Math.floor(low); y <= Math.floor(high); y++) {
            BlockKind kind = world.at(x, y, z);
            if (kind != null && kinds.test(kind)) {
                return true;
            }
        }
        return false;
    }
}
