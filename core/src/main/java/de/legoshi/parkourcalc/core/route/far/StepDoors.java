package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.Far;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.PistonMove;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public final class StepDoors {

    static final int NONE = -1;
    static final int ALL = -2;
    static final StepDoors NOTHING = new StepDoors(null, Collections.<PressedBlocks>emptyList());
    private static final double REACH = 4.45;
    private static final double EYE = 1.62;
    private static final double RISES = 1.25;
    private static final double SIDE = 1.0;
    private static final double AROUND = 12.0;
    private static final double BELOW = 1.0;
    private static final double ABOVE = 3.1;
    private static final int MOST_MORE = 4;
    private static final double RUN_UP = 1.0;

    static final class Door {
        final int id;
        final int[] at;
        final List<PressedBlocks> switches = new ArrayList<PressedBlocks>();

        private Door(int id, int[] at) {
            this.id = id;
            this.at = at;
        }
    }

    private final FastWorld start;
    final FastWorld moved;
    final List<Door> all = new ArrayList<Door>();
    private final Map<List<Integer>, Door> cells = new HashMap<List<Integer>, Door>();

    private StepDoors(FastWorld world, List<PressedBlocks> switches) {
        FastWorld out = switches.isEmpty() ? world : world.copy();
        for (PressedBlocks press : switches) {
            out = press.opened(out);
            for (int[] at : press.moved()) {
                Door door = cells.computeIfAbsent(Arrays.asList(at[0], at[1], at[2]), k -> {
                    all.add(new Door(all.size(), at));
                    return all.get(all.size() - 1);
                });
                door.switches.add(press);
            }
            for (PistonMove piston : press.pistons) {
                cells.putIfAbsent(Arrays.asList(piston.base[0], piston.base[1], piston.base[2]), cells.get(Arrays.asList(piston.head[0], piston.head[1], piston.head[2])));
            }
        }
        this.start = world;
        this.moved = out;
    }

    public static StepDoors in(FastWorld world, int[] low, int[] high) {
        return in(world, PressedBlocks.findAll(world, low, high), new ArrayList<ButtonHint>());
    }

    static StepDoors in(FastWorld world, List<ButtonHint> hints) {
        int[] low = {world.minX(), world.minY(), world.minZ()};
        int[] high = {world.maxX(), world.maxY(), world.maxZ()};
        return in(world, PressedBlocks.findAll(world, low, high), hints);
    }

    private static StepDoors in(FastWorld world, List<PressedBlocks> all, List<ButtonHint> hints) {
        List<PressedBlocks> switches = all.stream().filter(press -> PressedBlocks.isSwitch(world, press)).collect(Collectors.toList());
        List<PressedBlocks> out = PressedBlocks.hinted(world, switches, hints);
        all.stream().filter(PressedBlocks::byHand).forEach(out::add);
        return new StepDoors(world, out);
    }

    int at(int x, int y, int z) {
        Door out = cells.get(Arrays.asList(x, y, z));
        out = out == null ? cells.get(Arrays.asList(x, y - 1, z)) : out;
        return out == null ? NONE : out.id;
    }

    boolean together(int a, int b) {
        return a == b || all.get(a).switches.stream().anyMatch(all.get(b).switches::contains);
    }

    boolean blocks(int over, int under, boolean opens) {
        return together(over, under) ? !opens : goesBack(all.get(over)) && all.get(over).switches.stream().noneMatch(press -> isInArm(press, all.get(under)));
    }

    private static boolean isInArm(PressedBlocks press, Door place) {
        int[] to = press.button;
        int[] at = place.at;
        return Far.of(Far.of(to[0] - at[0], to[2] - at[2]), to[1] - at[1] - EYE) <= REACH;
    }

    List<Door> between(StepLand.Node from, StepLand.Node to) {
        List<Door> out = new ArrayList<Door>();
        for (Door door : all) {
            if (within(door.at[0] + 0.5, from.region[0], from.region[1], to.region[0], to.region[1]) && within(door.at[2] + 0.5, from.region[2], from.region[3], to.region[2], to.region[3])
                    && door.at[1] >= Math.min(from.height, to.height) - BELOW && door.at[1] <= Math.max(from.height, to.height) + ABOVE) {
                out.add(door);
            }
        }
        return out;
    }

    static double away(List<Door> doors, FastPlayer p) {
        return doors.stream().mapToDouble(door -> Far.of(door.at[0] + 0.5 - p.posX, door.at[2] + 0.5 - p.posZ)).min().orElse(0.0);
    }

    boolean near(StepLand.Node node) {
        return all.stream().anyMatch(door -> door.at[1] < node.height + ABOVE && within(door.at[0] + 0.5, node.region[0] - AROUND, node.region[1] + AROUND, node.region[0], node.region[1])
                && within(door.at[2] + 0.5, node.region[2] - AROUND, node.region[3] + AROUND, node.region[2], node.region[3]));
    }

    List<Door> runUps(StepLand.Node from, FastWorld world) {
        return all.stream().filter(door -> door.at[1] + 1.0 == from.height && !isMoved(door, world) && PressedBlocks.isHatch(world.at(door.at[0], door.at[1], door.at[2]).id)
                && within(door.at[0] + 0.5, from.region[0] - RUN_UP, from.region[1] + RUN_UP, from.region[0], from.region[1])
                && within(door.at[2] + 0.5, from.region[2] - RUN_UP, from.region[3] + RUN_UP, from.region[2], from.region[3])).collect(Collectors.toList());
    }

    private static boolean within(double at, double a, double b, double c, double d) {
        return at >= Math.min(a, c) - SIDE && at <= Math.max(b, d) + SIDE;
    }

    FastWorld opened(int door) {
        return all.get(door).switches.get(0).opened(start);
    }

    private static boolean goesBack(Door door) {
        return door.switches.stream().noneMatch(PressedBlocks::stays);
    }

    boolean isMoved(Door door, FastWorld world) {
        int[] at = door.at;
        return world.at(at[0], at[1], at[2]) != start.at(at[0], at[1], at[2]);
    }

    List<List<List<PressedBlocks>>> asks(StepLand.Node from, StepLand.Node to, List<Door> doors, FastWorld world) {
        List<Door> needed = doors.stream().filter(door -> isMoved(door, world) != (door.id != to.door || to.moved()) && !(isMoved(door, world) && goesBack(door))).collect(Collectors.toList());
        List<List<Door>> out = new ArrayList<List<Door>>(Collections.singletonList(needed));
        int first = 0;
        for (Door door : between(from, to)) {
            if (!needed.contains(door) && (isMoved(door, world) || !needed.isEmpty()) && out.size() <= MOST_MORE) {
                List<Door> more = new ArrayList<Door>(needed);
                more.add(door);
                out.add(fills(door, to) ? first++ : out.size(), more);
            }
        }
        return out.stream().map(all -> all.stream().map(door -> door.switches).collect(Collectors.toList())).collect(Collectors.toList());
    }

    private static boolean fills(Door door, StepLand.Node to) {
        return door.at[0] + 1.0 > to.region[0] - MovementRules.HALF_WIDTH && door.at[0] < to.region[1] + MovementRules.HALF_WIDTH
                && door.at[2] + 1.0 > to.region[2] - MovementRules.HALF_WIDTH && door.at[2] < to.region[3] + MovementRules.HALF_WIDTH
                && door.at[1] >= to.height && door.at[1] < to.height + MovementRules.HEIGHT;
    }

    BitSet seen(StepLand.Node node) {
        BitSet out = node.pressed;
        if (out == null) {
            out = new BitSet();
            for (Door door : all) {
                if (door.switches.stream().anyMatch(press -> reaches(node, press.button))) {
                    out.set(door.id);
                }
            }
            node.pressed = out;
        }
        return out;
    }

    private static boolean reaches(StepLand.Node node, int[] button) {
        double x = button[0] + 0.5;
        double z = button[2] + 0.5;
        double side = Double.POSITIVE_INFINITY;
        for (double[] rect : node.rects) {
            side = Math.min(side, Far.of(Math.max(0.0, Math.max(rect[0] - x, x - rect[1])), Math.max(0.0, Math.max(rect[2] - z, z - rect[3]))));
        }
        double low = node.height + EYE;
        double up = Math.max(0.0, Math.max(low - button[1] - 0.5, button[1] + 0.5 - low - RISES));
        return side * side + up * up < REACH * REACH;
    }
}
