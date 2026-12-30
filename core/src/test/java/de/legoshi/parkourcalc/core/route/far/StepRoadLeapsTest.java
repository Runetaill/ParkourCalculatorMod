package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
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
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});
    private static final AABB GOAL = new AABB(new Vec3dCore(8.2, 1.0, 0.2), new Vec3dCore(8.8, 1.0, 0.8));
    private static final AABB HIGH_GOAL = new AABB(new Vec3dCore(4.2, 4.0, 0.2), new Vec3dCore(4.8, 4.0, 0.8));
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
        int taken = 0;
        while (leaps.next(HANDS, step -> false, NO_PLAN) != null) {
            taken++;
        }
        assertTrue(taken > 0 && taken < jumps.size());
        leaps.drops();
        assertSame(jumps.get(jumps.size() - 1 - taken), leaps.next(HANDS, step -> false, NO_PLAN));
    }

    @Test
    public void aJumpThatIsBeingAskedIsNotGivenToASecondThread() {
        List<StepMap.Step> jumps = jumps();
        StepMap.Step jump = jumps.get(0);
        List<Long> plan = Collections.singletonList(StepRoad.key(jump));
        StepRoadLeaps leaps = leaps(() -> false);
        leaps.asks(jump, Collections.singletonList(jump));
        assertSame(jump, leaps.next(4 * HANDS, step -> false, plan));
        leaps.asks(jump, Collections.singletonList(jump));
        assertNull(leaps.next(4 * HANDS, step -> false, plan));
        leaps.drops();
        assertSame(jump, leaps.next(4 * HANDS, step -> false, plan));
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
    public void aJumpSoughtInVainIsKnownWhileAThreadStillAsksIt() {
        List<StepMap.Step> jumps = jumps();
        StepMap.Step jump = jumps.get(0);
        StepRoadLeaps leaps = leaps(() -> false);
        leaps.asks(jump, Collections.singletonList(jump));
        assertSame(jump, leaps.next(4 * HANDS, step -> false, Collections.singletonList(StepRoad.key(jump))));
        assertTrue(leaps.inVain(step -> false, StepRoadLeaps.patience(false) / 2).isEmpty());
        assertSame(jump, leaps.inVain(step -> false, StepRoadLeaps.patience(false)).get(0));
        assertTrue(leaps.inVain(step -> true, StepRoadLeaps.patience(false)).isEmpty());
        leaps.drops();
        assertTrue(leaps.inVain(step -> false, StepRoadLeaps.patience(true)).isEmpty());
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
    public void theWayWithTheLongestRunUpIsAskedFirst() {
        world.set(-5, 0, 0, STONE);
        world.set(-2, 0, 0, STONE);
        StepMap.Step jump = jumps().stream().filter(step -> step.from != land.start && step.from.x > 0.0 && step.from.x < 1.5 && step.to.x > 3.5 && step.to.x < 5.5).findFirst().get();
        List<List<StepMap.Step>> lines = StepRoadLeaps.lines(steps, jump, Collections.emptyList());
        assertTrue(lines.stream().anyMatch(line -> line.get(0).from.x > -2.5));
        assertTrue(lines.get(0).get(0).from.x < -3.5);
    }

    @Test
    public void aBounceIsThrownFromThePlaceAboveTheSlimeThatIsReachedAndHighEnough() {
        world.set(-3, 6, 0, STONE);
        world.set(-3, 2, 3, STONE);
        world.set(0, 0, 0, SLIME);
        world.set(4, 3, 0, STONE);
        Movement189.on(world).setPosition(player, -2.5, 7.0, 0.5);
        player.onGround = true;
        land = new StepLand(world, null, player, HIGH_GOAL, StepScope.FIRST, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        steps = new StepMap(land, HIGH_GOAL);
        StepLand.Node slime = land.nodes.stream().filter(node -> node.slime).findFirst().get();
        StepLand.Node low = land.nodes.stream().filter(node -> node.height == 3.0).findFirst().get();
        StepLand.Node high = land.nodes.stream().filter(node -> node.height == 7.0).findFirst().get();
        StepMap.Step bounce = steps.from(slime).stream().filter(step -> step.to.height == 4.0).findFirst().get();
        List<Integer> from = new ArrayList<Integer>();
        assertTrue(leaps(() -> false).bounces(steps, bounce, low, part -> part == high.part, (node, rest, at) -> from.add(node.part), 5_000_000_000L));
        assertEquals(Collections.singletonList(high.part), from);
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
