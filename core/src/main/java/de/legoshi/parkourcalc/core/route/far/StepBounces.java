package de.legoshi.parkourcalc.core.route.far;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;
import java.util.stream.Collectors;

final class StepBounces {

    private static final int MOST_LOOKS = 400;
    private static final double LOST = 200.0;
    private static final double ROUND = 1.0e5;
    private static final double ALIKE = 1.0e3;
    private static final int LONGEST = 120;
    private static final double DETOUR = 20.0;
    private static final double WEAKER = 0.03;

    static final class Way {
        final StepMap.Step next;
        final double left;

        private Way(StepMap.Step next, double left) {
            this.next = next;
            this.left = left;
        }
    }

    private static final class At {
        private final StepLand.Node node;
        private final double vy;
        private final double ticks;
        private final double worth;
        private final StepMap.Step first;

        private At(StepLand.Node node, double vy, double ticks, double worth, StepMap.Step first) {
            this.node = node;
            this.vy = vy;
            this.ticks = ticks;
            this.worth = worth;
            this.first = first;
        }
    }

    private static final class Bounce {
        private final StepMap.Step step;
        private final boolean wades;
        private final double rise;
        private final double gap;

        private Bounce(StepMap.Step step) {
            this.step = step;
            this.wades = wades(step);
            this.rise = wades ? step.rises() : step.to.height - step.from.height;
            this.gap = StepGoals.gap(step);
        }
    }

    private final StepMap steps;
    private final double pace;
    private final ToDoubleBiFunction<StepMap.Step, Double> risks;
    private final ToDoubleFunction<StepLand.Node> rest;
    private final boolean once;
    private final double[][] reaches = new double[LONGEST + 1][];
    private final Map<StepLand.Node, List<Bounce>> near = new HashMap<StepLand.Node, List<Bounce>>();
    private final Map<StepLand.Node, Map<Long, Way>> known = new HashMap<StepLand.Node, Map<Long, Way>>();

    StepBounces(StepMap steps, double pace) {
        this(steps, pace, (step, vy) -> 0.0, node -> steps.left(node), false);
    }

    StepBounces(StepMap steps, double pace, ToDoubleBiFunction<StepMap.Step, Double> risks, ToDoubleFunction<StepLand.Node> rest, boolean once) {
        this.steps = steps;
        this.pace = pace;
        this.risks = risks;
        this.rest = rest;
        this.once = once;
        for (int ticks = 0; ticks <= LONGEST; ticks++) {
            reaches[ticks] = StepFlight.offSlime(ticks, pace);
        }
    }

    Way way(StepLand.Node node, double vy) {
        return known.computeIfAbsent(node, k -> new HashMap<Long, Way>()).computeIfAbsent(Math.round(vy * ROUND), k -> looks(node, vy));
    }

    double least(StepLand.Node node, double weakest, double strongest) {
        if (way(node, weakest).next == null) {
            return weakest;
        }
        double most = way(node, strongest).left + DETOUR;
        double out = strongest;
        while (out - WEAKER > weakest && way(node, out - WEAKER).left <= most) {
            out -= WEAKER;
        }
        return out - WEAKER > weakest ? out : weakest;
    }

    double left(StepMap.Step step, double vy) {
        if (wades(step) && step.carried(vy)) {
            return step.cost(vy) + steps.left(step.to);
        }
        int ticks = StepGoals.flies(step, vy);
        if (step.springs.size() != 1 || ticks <= 0 || StepGoals.tooFar(step, vy, pace)) {
            return LOST + steps.left(step.to);
        }
        return step.bounceCost(vy, ticks) + (springs(step.to) ? way(step.to, strength(vy, step.to.height - step.from.height)).left : steps.left(step.to));
    }

    private Way looks(StepLand.Node node, double vy) {
        PriorityQueue<At> open = new PriorityQueue<At>(Comparator.comparingDouble((At at) -> at.worth));
        Set<Long> seen = new HashSet<Long>();
        open.add(new At(node, vy, 0.0, rest.applyAsDouble(node), null));
        for (int looks = 0; !open.isEmpty(); looks++) {
            At at = open.poll();
            if (!springs(at.node) || looks >= MOST_LOOKS) {
                return new Way(at.first, at.worth);
            }
            if (seen.add((long) at.node.id << 32 | Math.round(Math.max(at.vy, StepLand.JUMP) * ALIKE))) {
                goesOn(open, at, Math.max(at.vy, StepLand.JUMP));
                if (at.vy > StepLand.JUMP && !once) {
                    goesOn(open, at, StepLand.JUMP);
                }
            }
        }
        return new Way(null, LOST + steps.left(node));
    }

    private void goesOn(PriorityQueue<At> open, At at, double vy) {
        double[] heights = new double[LONGEST + 1];
        double[] speeds = new double[LONGEST + 1];
        speeds[0] = vy;
        int top = 0;
        for (int tick = 1; tick <= LONGEST; tick++) {
            heights[tick] = heights[tick - 1] + speeds[tick - 1];
            speeds[tick] = StepFlight.rests(StepFlight.falling(speeds[tick - 1]));
            top = heights[tick] > heights[top] ? tick : top;
        }
        double fastest = StepGoals.fastest(vy, pace);
        for (Bounce bounce : bounces(at.node)) {
            int ticks = lands(heights, top, bounce.rise);
            if (bounce.wades) {
                if (ticks > 0 && !bounce.step.weighed.closes(vy) && bounce.step.carried(vy)) {
                    adds(open, at, bounce.step.to, bounce.step.cost(vy) + risks.applyAsDouble(bounce.step, vy), 0.0, at.first == null ? bounce.step : at.first);
                }
                continue;
            }
            if (ticks > 0 && !bounce.step.weighed.closes(vy) && vy > bounce.step.springs.get(0).by.weaker && ticks > bounce.step.springs.get(0).by.needs && bounce.gap < StepGoals.reach(reaches[ticks - 1], fastest)) {
                adds(open, at, bounce.step.to, bounce.step.bounceCost(vy, ticks) + risks.applyAsDouble(bounce.step, vy), springs(bounce.step.to) ? StepFlight.falling(-speeds[ticks - 1]) : 0.0, at.first == null ? bounce.step : at.first);
            }
        }
        int again = once ? 0 : lands(heights, top, 0.0);
        if (again > 0) {
            adds(open, at, at.node, again, StepFlight.falling(-speeds[again - 1]), at.first);
        }
    }

    private List<Bounce> bounces(StepLand.Node node) {
        return near.computeIfAbsent(node, k -> steps.from(node).stream().filter(step -> !step.beside && (step.springs.size() == 1 || wades(step)) && steps.left(step.to) < StepMap.NEVER).map(Bounce::new).collect(Collectors.toList()));
    }

    private static boolean wades(StepMap.Step step) {
        return step.swims && step.springs.isEmpty();
    }

    private static int lands(double[] heights, int top, double rise) {
        if (heights[top] < rise) {
            return 0;
        }
        int high = top;
        int low = heights.length;
        while (low - high > 1) {
            int mid = (high + low) >>> 1;
            if (heights[mid] >= rise) {
                high = mid;
            } else {
                low = mid;
            }
        }
        return low < heights.length ? low : 0;
    }

    private void adds(PriorityQueue<At> open, At at, StepLand.Node node, double ticks, double vy, StepMap.Step first) {
        open.add(new At(node, vy, at.ticks + ticks, at.ticks + ticks + rest.applyAsDouble(node), first));
    }

    static boolean springs(StepLand.Node node) {
        return node.slime && !node.aim;
    }

    static double strength(double vy, double rise) {
        double y = 0.0;
        double speed = vy;
        while (speed > 0.0 || y + speed >= rise) {
            y += speed;
            speed = StepFlight.rests(StepFlight.falling(speed));
        }
        return StepFlight.falling(-speed);
    }
}
