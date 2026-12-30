package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Test;

import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class HopFlightsTest {

    private static final long MOST_NANOS = 20_000_000_000L;
    private static final double REST = -0.0784000015258789;
    private static final double OVER = 0.3;
    private static final double FAST = 0.34;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});

    private final FastWorld world = new FastWorld(-10, -10, -10, 40, 30, 10);
    private final long until = System.nanoTime() + MOST_NANOS;
    private final BooleanSupplier over = () -> System.nanoTime() > until;

    @Test
    public void aJumpLandsFromEverySpotOfTheBlock() {
        block(0, 0, 0);
        block(3, 0, 0);
        HopFlights flights = flights(3, 0, 0);
        assertFalse(flights.isShut(over));
        for (double x = -0.25; x < 1.3; x += 0.25) {
            assertEquals("from " + x, HopFlights.Answer.LANDS, asks(flights, x, 0.0, 3, 0, 0));
        }
    }

    @Test
    public void aBlockOutOfReachIsShutFromTheWholeBlock() {
        block(0, 0, 0);
        block(8, 0, 0);
        HopFlights flights = flights(8, 0, 0);
        assertTrue(flights.isShut(over));
        assertEquals(HopFlights.Answer.SHUT, asks(flights, 1.2, FAST, 8, 0, 0));
    }

    @Test
    public void aWallInBetweenShutsAJump() {
        block(0, 0, 0);
        block(4, 0, 0);
        for (int y = 0; y < 8; y++) {
            for (int z = -8; z < 9; z++) {
                block(2, y, z);
            }
        }
        assertTrue(flights(4, 0, 0).isShut(over));
    }

    @Test
    public void aFarBlockLandsOnlyWithTheSpeedOfTheJumpBefore() {
        block(0, 0, 0);
        block(8, -5, 1);
        HopFlights flights = flights(8, -5, 1);
        assertFalse(flights.isShut(over));
        assertTrue(flights.needsRun(over));
        assertEquals(HopFlights.Answer.MISSES, asks(flights, 0.5, 0.0, 8, -5, 1));
        assertEquals(HopFlights.Answer.LANDS, asks(flights, 1.25, FAST, 8, -5, 1));
    }

    @Test
    public void aListPutTogetherInManyShortTurnsIsTheSameAsOneMadeAtOnce() {
        block(0, 0, 0);
        block(4, 0, 1);
        block(2, 1, 0);
        HopFlights once = flights(4, 0, 1);
        assertTrue(once.isListed(over));
        HopFlights often = flights(4, 0, 1);
        int turns = 0;
        while (!often.isListed(turn(40)) && turns < 100_000) {
            turns++;
        }
        assertTrue(turns + " turns", turns > 3);
        assertEquals(once.kept(), often.kept());
        assertEquals(once.isShut(over), often.isShut(over));
    }

    private BooleanSupplier turn(int asks) {
        int[] left = {asks};
        return () -> left[0]-- <= 0;
    }

    private HopFlights flights(int x, int y, int z) {
        return new HopFlights(new HopScenes(), world, on(0.5, 0.0), new double[][]{{-0.3, 1.3, -0.3, 1.3}}, 1.0, top(x, y, z));
    }

    private HopFlights.Answer asks(HopFlights flights, double x, double speed, int toX, int toY, int toZ) {
        FastPlayer from = on(x, speed);
        assertTrue(flights.starts(from));
        boolean[] landed = {false};
        HopFlights.Answer out = flights.asks(from, over, (keys, yaws, end) -> {
            FastPlayer[] states = ModelReplay.states(new FastWorld[]{world}, 0, from.copy(), keys, yaws);
            landed[0] = top(toX, toY, toZ).reached(states[states.length - 1], world);
            return true;
        });
        assertEquals(out == HopFlights.Answer.LANDS, landed[0]);
        return out;
    }

    private void block(int x, int y, int z) {
        world.set(x, y, z, STONE);
    }

    private FastPlayer on(double x, double speed) {
        FastPlayer out = new FastPlayer();
        Movement189.on(world).setPosition(out, x, 1.0, 0.5);
        out.onGround = true;
        out.sprinting = speed > 0.0;
        out.motionX = speed;
        out.motionY = REST;
        return out;
    }

    private static HopGoal top(int x, int y, int z) {
        return HopGoal.stand(x - OVER, x + 1.0 + OVER, z - OVER, z + 1.0 + OVER, y + 1.0);
    }
}
