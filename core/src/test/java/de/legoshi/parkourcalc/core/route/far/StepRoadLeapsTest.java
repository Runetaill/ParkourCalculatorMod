package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class StepRoadLeapsTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final AABB GOAL = new AABB(new Vec3dCore(8.2, 1.0, 0.2), new Vec3dCore(8.8, 1.0, 0.8));
    private static final int HANDS = 4;
    private static final List<Long> NO_PLAN = Collections.emptyList();

    private final FastWorld world = new FastWorld(-10, -10, -10, 30, 20, 10);
    private final FastPlayer player = new FastPlayer();
    private StepLand land;
    private StepMap steps;

    @Test
    public void aRefusedJumpGivesItsTurnBack() {
        List<StepMap.Step> jumps = jumps();
        StepRoadLeaps leaps = leaps(() -> false);
        jumps.forEach(jump -> leaps.asks(jump, Collections.singletonList(jump)));
        assertNotNull(leaps.next(HANDS, step -> false, NO_PLAN));
        assertNull(leaps.next(HANDS, step -> false, NO_PLAN));
        leaps.drops();
        assertSame(jumps.get(jumps.size() - 2), leaps.next(HANDS, step -> false, NO_PLAN));
    }

    @Test
    public void ofTheJumpsThatMissedTheOneOnThePlanComesFirst() {
        List<StepMap.Step> jumps = jumps();
        StepRoadLeaps leaps = leaps(() -> true);
        for (StepMap.Step jump : jumps) {
            leaps.leaps(steps, jump, part -> false, (from, rest, at) -> fail());
        }
        StepMap.Step planned = jumps.get(jumps.size() - 1);
        assertSame(planned, leaps.next(HANDS, step -> false, Collections.singletonList(StepRoad.key(planned))));
        assertSame(jumps.get(0), leaps.next(HANDS, step -> false, NO_PLAN));
    }

    @Test
    public void aJumpRightBesideOneThatHasBegunGoesOnWithThatOne() {
        world.set(4, 1, 1, STONE);
        List<StepMap.Step> jumps = jumps();
        StepMap.Step low = to(jumps, 1.0);
        StepMap.Step high = to(jumps, 2.0);
        StepRoadLeaps leaps = leaps(() -> true);
        leaps.leaps(steps, low, part -> false, (from, rest, at) -> fail());
        leaps.asks(high, Collections.singletonList(high));
        assertSame(low, leaps.next(HANDS, step -> false, Collections.singletonList(StepRoad.key(high))));
        leaps.drops();
        assertSame(high, leaps.next(HANDS, step -> false, Collections.singletonList(StepRoad.key(high))));
    }

    @Test
    public void aCheckedJumpIsFlownBesideALongSearch() {
        List<StepMap.Step> jumps = jumps();
        StepRoadLeaps leaps = leaps(() -> false);
        leaps.asks(jumps.get(0), Collections.singletonList(jumps.get(0)));
        assertSame(jumps.get(0), leaps.next(HANDS, step -> false, NO_PLAN));
        assertNull(leaps.next(HANDS, step -> false, NO_PLAN));
        leaps.lands(jumps.get(1), new StepAsks.Flight(player, new int[1], new float[1]));
        assertSame(jumps.get(1), leaps.next(HANDS, step -> false, NO_PLAN));
        assertNull(leaps.next(HANDS, step -> false, NO_PLAN));
    }

    @Test
    public void twoCheckedJumpsAreSolvedTogetherFromStandstill() {
        world.set(2, 0, 0, STONE);
        List<StepMap.Step> jumps = jumps();
        StepMap.Step first = jumps.stream().filter(step -> step.from.x > 1.5 && step.from.x < 3.5 && step.to.x > 3.5 && step.to.x < 5.5).findFirst().get();
        StepMap.Step second = steps.from(first.to).stream().filter(step -> !step.beside && step.to.x > 6.5).findFirst().get();
        List<StepMap.Step> line = Arrays.asList(first, second);
        StepArrival at = leaps(() -> false).chains(line, line);
        assertNotNull(at);
        assertEquals(second.to.part, at.node.part);
        assertTrue(at.player.onGround);
        assertNull(leaps(() -> true).chains(line, line));
    }

    private static StepMap.Step to(List<StepMap.Step> jumps, double height) {
        return jumps.stream().filter(step -> step.from.x < 1.5 && step.to.x > 3.5 && step.to.x < 5.5 && step.to.height == height).findFirst().get();
    }

    private StepRoadLeaps leaps(BooleanSupplier over) {
        return new StepRoadLeaps(new StepGround(land, true), world, player, over);
    }

    private List<StepMap.Step> jumps() {
        for (int x : new int[]{0, 4, 8}) {
            world.set(x, 0, 0, STONE);
        }
        Movement189.on(world).setPosition(player, 0.5, 1.0, 0.5);
        player.onGround = true;
        land = new StepLand(world, null, player, GOAL, StepScope.FIRST, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        steps = new StepMap(land, GOAL);
        List<StepMap.Step> jumps = land.nodes.stream().flatMap(node -> steps.into(node).stream()).filter(step -> !step.beside && step.from.part != step.to.part && !step.to.aim).collect(Collectors.toList());
        assertTrue(jumps.size() > 1);
        return jumps;
    }
}
