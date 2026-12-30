package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class StepTossTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER = BlockKind.of("minecraft:ladder", 2, 0.6F, new double[]{0, 0, 0.875, 1, 1, 1});

    private final FastWorld world = new FastWorld(-20, -10, -20, 20, 20, 20);

    @Test
    public void aJumpThatLandsIsReplayedToTheSamePlace() {
        world.set(0, 0, 0, STONE);
        world.set(4, 0, 0, STONE);
        StepToss toss = toss(4.5, 0);
        assertTrue(toss.lands(StepToss.THROWS[1], () -> false));
        int[] keys = toss.keys();
        FastPlayer[] ticks = ModelReplay.states(new FastWorld[]{world}, 0, toss.start(), keys, toss.yaws());
        assertEquals(toss.end().posX, ticks[keys.length].posX, 0.0);
        assertEquals(toss.end().posZ, ticks[keys.length].posZ, 0.0);
        assertEquals(1.0, ticks[keys.length].posY, 0.0);
        assertTrue(ticks[keys.length].onGround);
    }

    @Test
    public void aJumpThatIsTooFarNeverLands() {
        world.set(0, 0, 0, STONE);
        world.set(7, 0, 0, STONE);
        assertFalse(toss(7.5, 0).lands(StepToss.THROWS[1], () -> false));
    }

    @Test
    public void aWallBetweenTwoBlocksStopsEveryThrow() {
        world.set(0, 0, 0, STONE);
        world.set(3, 0, 0, STONE);
        for (int y = -5; y < 8; y++) {
            for (int z = -8; z < 9; z++) {
                world.set(2, y, z, STONE);
            }
        }
        assertFalse(toss(3.5, 0).lands(StepToss.THROWS[1], () -> false));
    }

    @Test
    public void aLadderIsCaughtFromABlockBesideIt() {
        world.set(0, 0, 0, STONE);
        for (int y = 0; y < 4; y++) {
            world.set(3, y, 1, STONE);
            world.set(3, y, 0, LADDER);
        }
        AABB goal = new AABB(new Vec3dCore(3.0, 1.0, 0.0), new Vec3dCore(4.0, 4.0, 1.0));
        StepLand land = new StepLand(world, null, start(0), goal, () -> false);
        StepLand.Node ladder = land.nodes.stream().filter(node -> node.hangs() && node.height == 1.0).findFirst().orElseThrow(AssertionError::new);
        assertTrue(new StepToss(world, start(0), at(land, 0.5), ladder).lands(StepToss.THROWS[1], () -> false));
    }

    @Test
    public void theSameJumpGetsTheSameAnswerTwice() {
        world.set(0, 0, 0, STONE);
        world.set(4, 0, 0, STONE);
        StepToss one = toss(4.5, 0);
        StepToss two = toss(4.5, 0);
        assertEquals(one.lands(StepToss.THROWS[1], () -> false), two.lands(StepToss.THROWS[1], () -> false));
        assertArrayEquals(one.keys(), two.keys());
        assertArrayEquals(one.yaws(), two.yaws(), 0.0F);
    }

    @Test
    public void aPotionMakesALongerJumpPossible() {
        world.set(0, 0, 0, STONE);
        world.set(6, 0, 0, STONE);
        assertFalse(toss(6.5, 0).lands(StepToss.THROWS[1], () -> false));
        assertTrue(toss(6.5, 5).lands(StepToss.THROWS[1], () -> false));
    }

    @Test
    public void underALowCeilingItHopsAgainstItToGatherSpeed() {
        hopsUnderACeilingFrom(0);
    }

    @Test
    public void aLowCeilingOverAPartOfTheFloorIsEnoughForHops() {
        hopsUnderACeilingFrom(1);
    }

    private void hopsUnderACeilingFrom(int first) {
        for (int x = 0; x < 3; x++) {
            world.set(x, 0, 0, STONE);
            world.set(x, 3, 0, x < first ? BlockKind.EMPTY : STONE);
        }
        world.set(7, 1, 0, STONE);
        StepLand land = new StepLand(world, null, start(2), new AABB(new Vec3dCore(7.0, 2.0, 0.0), new Vec3dCore(8.0, 2.0, 1.0)), () -> false);
        StepLand.Node floor = at(land, 1.5);
        StepLand.Node goal = land.nodes.stream().filter(node -> node.stands() && node.height == 2.0 && node.x > 5.5).findFirst().orElseThrow(AssertionError::new);
        int[] landed = {0};
        for (int seed = 0; seed < 40; seed++) {
            new StepToss(world, start(2), floor, goal).from(StepAsks.everyRest(world, start(2), floor), seed).gathers(400, 400, 400, () -> false, (from, end, keys, yaws) -> {
                landed[0]++;
                return Double.NaN;
            });
        }
        assertTrue("landed " + landed[0], landed[0] >= 35);
    }

    private StepToss toss(double x, int speed) {
        AABB goal = new AABB(new Vec3dCore(x - 0.5, 1.0, 0.0), new Vec3dCore(x + 0.5, 1.0, 1.0));
        StepLand land = new StepLand(world, null, start(speed), goal, () -> false);
        return new StepToss(world, start(speed), at(land, 0.5), at(land, x));
    }

    private static StepLand.Node at(StepLand land, double x) {
        return land.nodes.stream().filter(node -> node != land.start && node.stands() && node.height == 1.0 && Math.abs(node.x - x) < 0.5).findFirst().orElseThrow(AssertionError::new);
    }

    private FastPlayer start(int speed) {
        FastPlayer out = new FastPlayer();
        out.speed = speed;
        new Movement189(world).setPosition(out, 0.5, 1.0, 0.5);
        out.onGround = true;
        return out;
    }
}
