package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

final class StepCloser {

    private static final double WIDEST = 2.5;
    private static final double CLOSE = 0.8;
    private static final int FIRST = 8;
    private static final int LATER = 4;
    private static final int LONGEST = 80;
    private static final long PER_ASK = 50_000_000L;
    private static final ThreadLocal<Desk> DESK = new ThreadLocal<Desk>();

    private static final class Desk {
        private final FastWorld world;
        private final StepMend mend;

        private Desk(FastWorld world) {
            this.world = world;
            this.mend = new StepMend(world);
        }
    }

    private static final class Joint {
        private final StepArrival from;
        private final int[] keys;
        private final float[] yaws;
        private final List<StepLand.Node> nodes;
        private final int[] cuts;

        private Joint(StepArrival from, int[] keys, float[] yaws, List<StepLand.Node> nodes, int[] cuts) {
            this.from = from;
            this.keys = keys;
            this.yaws = yaws;
            this.nodes = nodes;
            this.cuts = cuts;
        }

        private Joint back() {
            StepArrival before = from.before;
            if (before == null || !from.clicks.isEmpty() || from.worlds != before.worlds || from.keys.length + keys.length > LONGEST) {
                return null;
            }
            int had = from.keys.length;
            int[] at = new int[cuts.length + 1];
            at[0] = had;
            for (int i = 0; i < cuts.length; i++) {
                at[i + 1] = cuts[i] + had;
            }
            List<StepLand.Node> all = new ArrayList<StepLand.Node>(Collections.singletonList(from.node));
            all.addAll(nodes);
            return new Joint(before, joined(from.keys, keys), joined(from.yaws, yaws), all, at);
        }
    }

    private final FastWorld world;
    private final Function<StepLand.Node, HopGoal> goals;
    private final BooleanSupplier over;

    StepCloser(FastWorld world, Function<StepLand.Node, HopGoal> goals, BooleanSupplier over) {
        this.world = world;
        this.goals = goals;
        this.over = over;
    }

    static int[] joined(int[] one, int[] two) {
        int[] out = Arrays.copyOf(one, one.length + two.length);
        System.arraycopy(two, 0, out, one.length, two.length);
        return out;
    }

    static float[] joined(float[] one, float[] two) {
        float[] out = Arrays.copyOf(one, one.length + two.length);
        System.arraycopy(two, 0, out, one.length, two.length);
        return out;
    }

    StepArrival closes(StepToss toss, List<StepArrival> starts, StepLand.Node to, int deepest, long nanos) {
        List<StepToss.Near> all = toss.nears(WIDEST);
        for (int deep = 0; deep < deepest; deep++) {
            int most = deep == 0 ? FIRST : LATER / (1 + deep);
            for (StepToss.Near near : all.subList(0, Math.min(most, all.size()))) {
                Joint joint = new Joint(starts.get(near.start), near.keys, near.yaws, Collections.singletonList(to), new int[0]);
                for (int back = 0; back < deep && joint != null; back++) {
                    joint = joint.back();
                }
                StepArrival out = joint == null || over.getAsBoolean() ? null : closes(joint, nanos);
                if (out != null) {
                    return out;
                }
            }
        }
        return null;
    }

    private StepArrival closes(Joint joint, long nanos) {
        StepArrival[] out = {null};
        StepLand.Node to = joint.nodes.get(joint.nodes.size() - 1);
        lands(joint.from.player, joint.keys, joint.yaws, joint.cuts, to, nanos, (keys, yaws, cuts) -> {
            StepArrival at = joint.from;
            for (int i = 0; i <= cuts.length; i++) {
                int begins = i == 0 ? 0 : cuts[i - 1];
                int ends = i == cuts.length ? keys.length : cuts[i];
                if (ends <= begins || ends > keys.length) {
                    return false;
                }
                int[] pressed = Arrays.copyOfRange(keys, begins, ends);
                float[] turned = Arrays.copyOfRange(yaws, begins, ends);
                at = new StepArrival(at, joint.nodes.get(i), plays(at.player, pressed, turned), pressed, turned);
                if (!goals.apply(at.node).reached(at.player, world)) {
                    return false;
                }
            }
            out[0] = at;
            return true;
        });
        return out[0];
    }

    FastPlayer lands(StepToss toss, StepLand.Node to) {
        FastPlayer[] out = {null};
        for (StepToss.Near near : toss.nears(CLOSE)) {
            if (out[0] == null && !over.getAsBoolean()) {
                lands(near.from, near.keys, near.yaws, new int[0], to, PER_ASK, (keys, yaws, cuts) -> {
                    out[0] = plays(near.from, keys, yaws);
                    return true;
                });
            }
        }
        return out[0];
    }

    boolean lands(FastPlayer from, int[] keys, float[] yaws, int[] cuts, StepLand.Node to, long nanos, StepMend.Joined joined) {
        Desk desk = DESK.get();
        if (desk == null || desk.world != world) {
            desk = new Desk(world);
            DESK.set(desk);
        }
        HopGoal goal = goals.apply(to);
        StepClock clock = StepClock.after(nanos);
        return desk.mend.lands(from, keys, yaws, cuts, to, goal, () -> clock.over() || over.getAsBoolean(), (pressed, turned, at) -> goal.reached(plays(from, pressed, turned), world) && joined.take(pressed, turned, at));
    }

    FastPlayer plays(FastPlayer from, int[] keys, float[] yaws) {
        FastPlayer out = from.copy();
        Movement189 movement = Movement189.on(world);
        for (int tick = 0; tick < keys.length; tick++) {
            out.yaw = yaws[tick];
            movement.tick(out, keys[tick]);
        }
        return out;
    }
}
