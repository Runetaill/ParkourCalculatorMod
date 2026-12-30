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
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.stream.Collectors;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepCrewTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[]{0.875, 0, 0, 1, 1, 1});
    private static final BlockKind WATER = BlockKind.of("minecraft:water", 0, 0.6F, new double[0]);
    private static final BlockKind SLIME = BlockKind.of("minecraft:slime", 0, 0.8F, new double[]{0, 0, 0, 1, 1, 1});

    private static final BlockKind SHUT = BlockKind.of("minecraft:trapdoor", 1, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1});
    private static final BlockKind OPEN = BlockKind.of("minecraft:trapdoor", 5, 0.6F, new double[]{0, 0, 0, 1, 1, 0.1875});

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
                String shut = hop.by.doors.stream().map(door -> String.valueOf(door.id)).collect(Collectors.joining(","));
                out.add(node.id + " " + node.kind + " " + hop.to.id + " " + hop.to.kind + " " + hop.by.ticks + " " + hop.by.swims + " " + hop.by.bounce + " " + node.near + " " + node.passes + " " + shut);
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
    public void threadsThatGetFreeJoinAMapThatIsBeingMade() {
        Random random = new Random(11);
        for (int i = 0; i < 400; i++) {
            world.set(random.nextInt(41) - 20, random.nextInt(14), random.nextInt(41) - 20, STONE);
        }
        world.set(0, 0, 0, STONE);
        world.set(0, 1, 0, BlockKind.EMPTY);
        world.set(0, 2, 0, BlockKind.EMPTY);
        world.set(12, 6, 12, STONE);
        RouteGoal goal = on(12, 6, 12);
        AtomicInteger asked = new AtomicInteger();
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), goal, 4, () -> 0, () -> false, Thread::new).with(() -> asked.incrementAndGet() < 40 ? 2 : 4);
        assertEquals(hops(map(goal, StepCrew.ALONE)), hops(map(goal, new StepCrew(task))));
        assertTrue(asked.get() > 40);
        AtomicInteger hands = new AtomicInteger();
        StepCrew crew = new StepCrew(task.with(hands::get));
        List<Thread> helpers = new ArrayList<Thread>();
        List<Integer> sizes = new ArrayList<Integer>();
        for (int free : new int[]{1, 2, 4, 1}) {
            hands.set(free);
            crew.helps(helpers, () -> {
            });
            sizes.add(helpers.size());
        }
        crew.waits(helpers);
        assertEquals(Arrays.asList(0, 1, 3, 3), sizes);
    }

    @Test
    public void allPartsAreThereWhenTheWaitingThreadIsInterrupted() {
        RouteEngine.Task task = new RouteEngine.Task(world, null, start(), on(3, 0, 0), 4, () -> 0, () -> false, Thread::new);
        Thread waiting = Thread.currentThread();
        Integer[] parts = new Integer[40];
        new StepCrew(task).each(parts.length, i -> {
            if (Thread.currentThread() != waiting) {
                LockSupport.parkNanos(20_000_000L);
            } else {
                waiting.interrupt();
            }
            parts[i] = i;
        });
        assertTrue(Thread.interrupted());
        assertFalse(Arrays.asList(parts).contains(null));
    }

    private static List<String> steps(StepLand land, RouteGoal goal) {
        StepMap map = new StepMap(land, goal.region());
        List<String> out = new ArrayList<String>();
        for (StepLand.Node node : land.nodes) {
            for (StepMap.Step step : map.known(node)) {
                String shut = step.doors.stream().map(door -> String.valueOf(door.id)).collect(Collectors.joining(","));
                out.add(node.id + " " + map.left(node) + " " + step.id() + " " + step.to.id + " " + step.ticks + " " + step.bounce + " " + step.cost() + " " + shut);
            }
        }
        return out;
    }

    @Test
    public void severalThreadsMakeTheSameMapWithTrapdoors() {
        BlockKind[] kinds = {STONE, STONE, STONE, LADDER, WATER, SLIME, SHUT, OPEN};
        int moved = 0;
        for (int seed = 0; seed < 6; seed++) {
            Random random = new Random(seed);
            FastWorld small = new FastWorld(-9, 0, -9, 9, 18, 9);
            for (int i = 0; i < 110; i++) {
                small.set(random.nextInt(19) - 9, random.nextInt(12), random.nextInt(19) - 9, kinds[random.nextInt(kinds.length)]);
            }
            small.set(0, 0, 0, STONE);
            small.set(0, 1, 0, BlockKind.EMPTY);
            small.set(0, 2, 0, BlockKind.EMPTY);
            small.set(7, 4, 7, STONE);
            RouteGoal goal = on(7, 4, 7);
            RouteEngine.Task task = new RouteEngine.Task(small, null, start(), goal, 6, () -> 0, () -> false, Thread::new);
            List<List<String>> maps = new ArrayList<List<String>>();
            for (StepCrew crew : new StepCrew[]{StepCrew.ALONE, new StepCrew(task)}) {
                StepDoors doors = StepDoors.in(small, new ArrayList<>());
                StepLand land = new StepLand(small, null, start(), goal.region(), StepScope.FIRST.wider().wider(), doors, crew, () -> false);
                maps.add(hops(land));
                maps.add(steps(land, goal));
            }
            moved += maps.get(0).stream().filter(hop -> !hop.endsWith(" ")).count();
            assertEquals(maps.get(0), maps.get(2));
            assertEquals(maps.get(1), maps.get(3));
        }
        assertTrue(moved > 0);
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
    public void mapsMadeSideBySideAnswerLikeOneAfterTheOther() {
        assertEquals(0, sideBySide(0));
        assertEquals(66, sideBySide(45));
        assertEquals(1024, sideBySide(85));
    }

    private int sideBySide(int away) {
        FastWorld wide = new FastWorld(-10, 0, -10, 70, 12, 100);
        for (int i = 0; i <= 60; i += 3) {
            wide.set(i, 0, away, STONE);
        }
        for (int i = 0; i <= away; i++) {
            wide.set(0, 0, i, STONE);
            wide.set(60, 0, i, STONE);
        }
        wide.set(3, 0, 1, STONE);
        RouteGoal goal = on(60, 0, 0);
        RouteEngine.Task task = new RouteEngine.Task(wide, null, start(), goal, 4, () -> 0, () -> false, Thread::new);
        AtomicInteger nowhere = new AtomicInteger();
        StepLand made = RouteSteps.widened(task, StepScope.FIRST, StepDoors.NOTHING, nowhere::incrementAndGet);
        StepLand alone = null;
        for (StepScope scope = StepScope.FIRST; scope != null && (alone == null || !alone.leads()); scope = scope.wider(false)) {
            alone = new StepLand(wide, null, start(), goal.region(), scope, StepDoors.NOTHING, StepCrew.ALONE, () -> false);
        }
        assertTrue(made.leads());
        assertEquals(alone.scope.room, made.scope.room);
        assertEquals(made.scope.everywhere() ? 1 : 0, nowhere.get());
        assertEquals(hops(alone), hops(made));
        return made.scope.room;
    }
}
