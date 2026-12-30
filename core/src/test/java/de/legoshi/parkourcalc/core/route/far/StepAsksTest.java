package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertNotEquals;

public class StepAsksTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind POST = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0.375, 0, 0.375, 0.625, 1, 0.625});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);

    @Test
    public void aJumpOntoTheTopOfALadderIsNotRuledOut() {
        world.set(0, 0, 0, STONE);
        world.set(4, 0, 0, STONE);
        world.set(8, 0, 1, STONE);
        world.set(8, 0, 0, LADDER);
        AABB goal = new AABB(new Vec3dCore(8.0, 1.0, 0.0), new Vec3dCore(9.0, 1.0, 1.0));
        StepLand land = new StepLand(world, null, start(), goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepAsks asks = new StepAsks(world, start(), () -> false);
        StepLand.Node stone = at(land, 4.5);
        assertNotNull(asks.next(Collections.singletonList(step(map, at(land, 0.5), stone))));
        List<StepMap.Step> onto = asks.next(Collections.singletonList(step(map, stone, at(land, 8.5))));
        assertNotEquals(StepAsks.Answer.NO, asks.lands(onto));
        assertNotEquals(StepAsks.Answer.UNKNOWN, asks.lands(onto));
    }

    @Test
    public void aSpeedNobodyCanHaveOnASmallBlockIsNoReasonToSayYes() {
        world.set(0, 0, 0, POST);
        world.set(5, 0, 0, STONE);
        AABB goal = new AABB(new Vec3dCore(5.0, 1.0, 0.0), new Vec3dCore(6.0, 1.0, 1.0));
        StepLand land = new StepLand(world, null, start(), goal, () -> false);
        StepMap map = new StepMap(land, goal);
        StepLand.Node small = at(land, 0.5);
        StepMap.Step far = step(map, small, at(land, 5.5));
        assertEquals(StepAsks.Answer.YES, answer(new StepAsks(world, start(), () -> false), far));
        assertNotEquals(StepAsks.Answer.YES, answer(new StepAsks(world, start(), () -> false).into(node -> Collections.emptyList()), far));
    }

    @Test
    public void aQuestionWithoutAnAnswerEndsSoon() {
        world.set(0, 0, 0, POST);
        world.set(5, 0, 0, STONE);
        AABB goal = new AABB(new Vec3dCore(5.0, 1.0, 0.0), new Vec3dCore(6.0, 1.0, 1.0));
        StepLand land = new StepLand(world, null, start(), goal, () -> false);
        StepMap map = new StepMap(land, goal);
        List<StepMap.Step> far = Collections.singletonList(step(map, at(land, 0.5), at(land, 5.5)));
        StepAsks asks = new StepAsks(world, start(), () -> false).into(node -> Collections.emptyList()).turning((from, run, nanos, ends) -> {
            StepClock until = StepClock.after(nanos);
            while (!until.over() && !ends.getAsBoolean()) {
                Math.sqrt(nanos);
            }
            return false;
        });
        asks.lands(far);
        long since = StepClock.nanos();
        assertEquals(StepAsks.Answer.UNKNOWN, asks.lands(far));
        assertTrue((StepClock.nanos() - since) / 1.0e9 < 2.5);
    }

    private static StepAsks.Answer answer(StepAsks asks, StepMap.Step step) {
        StepAsks.Answer glance = asks.lands(Collections.singletonList(step));
        return glance == StepAsks.Answer.MAYBE ? asks.lands(Collections.singletonList(step)) : glance;
    }

    private static StepLand.Node at(StepLand land, double x) {
        return land.nodes.stream().filter(node -> node != land.start && node.stands() && node.height == 1.0 && Math.abs(node.x - x) < 0.5).findFirst().orElseThrow(AssertionError::new);
    }

    private static StepMap.Step step(StepMap map, StepLand.Node from, StepLand.Node to) {
        return map.from(from).stream().filter(step -> step.to == to).findFirst().orElseThrow(AssertionError::new);
    }

    private FastPlayer start() {
        FastPlayer out = new FastPlayer();
        new Movement189(world).setPosition(out, 0.5, 1.0, 0.5);
        out.onGround = true;
        return out;
    }
}
