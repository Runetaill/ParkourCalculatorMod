package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.anglesolver.Constraint;
import de.legoshi.parkourcalc.core.route.goal.ConstraintGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepCrewTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, 0, -20, 20, 20, 20);

    private FastPlayer start() {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        return player.following();
    }

    private static RouteGoal on(int x, int y, int z) {
        return new ConstraintGoal(Arrays.asList(Constraint.range(Constraint.Field.X, x - 0.3, x + 1.3, true, true),
                Constraint.range(Constraint.Field.Z, z - 0.3, z + 1.3, true, true)), y + 1.0);
    }

    private static List<String> hops(StepLand map) {
        List<String> out = new ArrayList<String>();
        for (StepLand.Node node : map.nodes) {
            for (StepLand.Hop hop : node.hops.values()) {
                out.add(node.id + " " + node.kind + " " + hop.to.id + " " + hop.to.kind + " " + hop.ticks + " " + hop.swims + " " + hop.bounce + " " + node.near);
            }
        }
        return out;
    }

    private StepLand map(RouteGoal goal, StepCrew crew) {
        StepScope wide = StepScope.FIRST.wider().wider();
        return new StepLand(world, null, start(), goal.region(), wide, StepDoors.NOTHING, crew, () -> false);
    }

    @Test
    public void severalThreadsMakeTheSameMap() {
        Random random = new Random(7);
        BlockKind[] kinds = {STONE, STONE, STONE, LADDER, WATER, SLIME};
        for (int i = 0; i < 250; i++) {
            world.set(random.nextInt(41) - 20, random.nextInt(14), random.nextInt(41) - 20, kinds[random.nextInt(kinds.length)]);
        }
        world.set(0, 0, 0, STONE);
        world.set(0, 1, 0, BlockKind.EMPTY);
        world.set(0, 2, 0, BlockKind.EMPTY);
        world.set(12, 6, 12, STONE);
        RouteGoal goal = on(12, 6, 12);
        List<String> alone = hops(map(goal, StepCrew.ALONE));
        assertTrue(alone.size() > 300);
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), goal, 6, () -> 0, () -> false, Thread::new);
        assertEquals(alone, hops(map(goal, new StepCrew(task))));
    }

    @Test
    public void blocksUnderTheTopOfTheKnownWorldAreNoGround() {
        world.set(0, 0, 0, STONE);
        world.set(5, 19, 5, STONE);
        world.set(5, 17, 9, STONE);
        StepLand map = map(on(3, 0, 0), StepCrew.ALONE);
        assertFalse(map.nodes.stream().anyMatch(node -> node.stands() && node.height == 20.0));
        assertTrue(map.nodes.stream().anyMatch(node -> node.stands() && node.height == 18.0));
    }

    @Test
    public void aPistonSetsTheTopOfItsOwnBlockTooWhenItMoves() {
        world.set(0, 0, 0, STONE);
        world.set(3, 0, 0, BlockKind.of("minecraft:piston", 5, 0.6F, new double[]{0, 0, 0, 1, 1, 1}));
        world.set(2, 0, 0, STONE);
        world.set(2, 0, 1, BlockKind.of("minecraft:stone_button", 3, 0.6F, new double[0]));
        world.set(7, 0, 0, STONE);
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        assertEquals(1, doors.all.size());
        StepLand map = new StepLand(world, null, start(), on(7, 0, 0).region(), StepScope.FIRST.wider().wider(), doors, StepCrew.ALONE, () -> false);
        assertTrue(map.leads());
        assertEquals(0, doors.at(3, 0, 0));
    }

    @Test
    public void theEdgeOfAnOpenTrapdoorUnderAShutOneNeedsTheShutOneOpened() {
        world.set(0, 0, 0, STONE);
        world.set(3, 1, 0, BlockKind.of("minecraft:trapdoor", 4, 0.6F, new double[]{0, 0, 0.8125, 1, 1, 1}));
        world.set(3, 2, 0, BlockKind.of("minecraft:trapdoor", 8, 0.6F, new double[]{0, 0.8125, 0, 1, 1, 1}));
        world.set(7, 0, 0, STONE);
        StepDoors doors = StepDoors.in(world, new ArrayList<>());
        assertEquals(2, doors.all.size());
        StepLand map = new StepLand(world, null, start(), on(7, 0, 0).region(), StepScope.FIRST.wider().wider(), doors, StepCrew.ALONE, () -> false);
        StepLand.Node edge = map.nodes.stream().filter(node -> node.stands() && node.height == 2.0).findFirst().get();
        assertEquals(doors.at(3, 2, 0), edge.door);
        assertTrue(edge.moved());
    }

    @Test
    public void anOpeningIsOnlyEnteredFromAHeightWhereThePlayerFitsUnderItsCeiling() {
        world.set(0, 15, 0, STONE);
        for (int z = -20; z <= 20; z++) {
            for (int y = 0; y <= 19; y++) {
                world.set(4, y, z, STONE);
            }
        }
        world.set(4, 6, 0, BlockKind.EMPTY);
        world.set(4, 7, 0, BlockKind.EMPTY);
        assertFalse(fallsIntoTheOpening());
        world.set(4, 8, 0, BlockKind.EMPTY);
        assertTrue(fallsIntoTheOpening());
    }

    private boolean fallsIntoTheOpening() {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 16.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        StepLand map = new StepLand(world, null, player.following(), on(4, 5, 0).region(), StepScope.FIRST.wider().wider(), StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        return map.nodes.stream().flatMap(node -> node.hops.values().stream()).anyMatch(hop -> hop.from.height == 16.0 && hop.to.height == 6.0);
    }
}
