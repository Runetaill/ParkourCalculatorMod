package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepProbeTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);

    @Test
    public void aCheckStartsOnlyWhereThePlayerStandsOnTheFloor() {
        floor();
        StepLand map = map();
        int checked = 0;
        for (StepLand.Node from : map.nodes) {
            for (StepLand.Node to : map.nodes) {
                if (from == to || !from.stands()) {
                    continue;
                }
                List<double[]> spots = StepProbe.spots(from, to);
                spots.add(StepProbe.onto(from, to.x, to.z));
                for (double[] spot : spots) {
                    assertTrue(Arrays.stream(from.rects).anyMatch(rect -> spot[0] >= rect[0] && spot[0] <= rect[1] && spot[1] >= rect[2] && spot[1] <= rect[3]));
                    checked++;
                }
            }
        }
        assertTrue(checked > 10);
    }

    @Test
    public void aSpotOnTheFloorStaysWhereItIsAndOneBesideItMovesToTheEdge() {
        floor();
        StepLand.Node from = map().nodes.stream().filter(node -> node.stands() && node.rects.length > 0).findFirst().get();
        double[] rect = from.rects[0];
        double x = (rect[0] + rect[1]) / 2.0;
        double z = (rect[2] + rect[3]) / 2.0;
        double[] in = StepProbe.onto(from, x, z);
        assertEquals(x, in[0], 0.0);
        assertEquals(z, in[1], 0.0);
        double low = Arrays.stream(from.rects).mapToDouble(one -> one[0]).min().getAsDouble();
        assertEquals(low, StepProbe.onto(from, low - 5.0, z)[0], 0.01);
    }

    @Test
    public void anAnswerIsKnownAgainOnTheNextMap() {
        floor();
        Set<Object> before = keys(map());
        Set<Object> after = keys(map());
        assertFalse(before.isEmpty());
        assertEquals(before, after);
    }

    @Test
    public void twoJumpsFromOnePlaceHaveTheirOwnAnswers() {
        floor();
        StepLand land = map();
        StepMap steps = new StepMap(land, area());
        for (StepLand.Node from : land.nodes) {
            List<StepMap.Step> ways = steps.from(from).stream().filter(step -> step.edge != null).collect(Collectors.toList());
            Set<StepLand.Node> targets = ways.stream().map(step -> step.to).collect(Collectors.toSet());
            assertTrue(ways.stream().map(StepProbe::key).distinct().count() >= targets.size());
        }
    }

    private Set<Object> keys(StepLand land) {
        StepMap steps = new StepMap(land, area());
        return land.nodes.stream().flatMap(node -> steps.from(node).stream()).filter(step -> step.edge != null).map(StepProbe::key).collect(Collectors.toSet());
    }

    private static AABB area() {
        return new AABB(new Vec3dCore(-0.3, 1.0, 6.7), new Vec3dCore(4.3, 1.0, 8.3));
    }

    private void floor() {
        for (int x = 0; x < 4; x++) {
            world.set(x, 0, 0, STONE);
            world.set(0, 0, x, STONE);
            world.set(x, 0, 7, STONE);
        }
        for (int y = 1; y < 4; y++) {
            world.set(2, y, 1, STONE);
        }
    }

    private StepLand map() {
        FastPlayer start = new FastPlayer();
        new Movement189(world).setPosition(start, 0.5, 1.0, 0.5);
        start.onGround = true;
        start.motionY = -0.0784000015258789;
        RouteGoal goal = new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, -0.3, 4.3, false, false),
                Constraint.range(Constraint.Field.Z, 6.7, 8.3, false, false), Constraint.scalar(Constraint.Field.Y, Constraint.Op.EQ, 1.0)), 1.0);
        return new StepLand(world, null, start, goal.region(), () -> false);
    }
}
