package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.LineWays;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static org.junit.Assert.assertTrue;

public class LineWaysTest {

    private static final int STONES = 10;
    private static final int APART = 4;
    private static final int WAITS = 10;
    private static final double NEAR = 0.6;
    private static final long MOST_NANOS = 20_000_000_000L;

    private final FastWorld world = new FastWorld(-6, -4, -6, 8, 10, STONES * APART + 6);
    private final FastWorld[] worlds = {world};

    private FastPlayer standing() {
        for (int i = 0; i < STONES; i++) {
            ArrayWorldAccess.fill(world, 0, 0, i * APART, 1, 1, i * APART + 2);
        }
        FastSimulator game = new FastSimulator(Movement189.on(world));
        game.setStartPosition(new Vec3dCore(0.5, 1.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.resetToStart();
        return game.player().copy();
    }

    private List<InputRow> waitingBeforeEveryJump(FastPlayer start) {
        List<InputRow> rows = new ArrayList<InputRow>();
        for (int i = 1; i < STONES; i++) {
            for (int wait = 0; wait < WAITS; wait++) {
                rows.add(new InputRow());
            }
            boolean flies = false;
            FastPlayer now = RouteRows.play(rows, start, worlds).end();
            while (now.posZ < i * APART || !now.onGround) {
                boolean jumps = !flies && now.posZ > (i - 1) * APART + 1.6;
                flies |= jumps;
                InputRow row = new InputRow();
                row.setKeyActive(InputRow.Key.W, true);
                row.setKeyActive(InputRow.Key.SPRINT, true);
                row.setKeyActive(InputRow.Key.JUMP, jumps);
                rows.add(row);
                now = RouteRows.play(rows, start, worlds).end();
                assertTrue("fell before stone " + i, now.posY > 0.5);
            }
        }
        return rows;
    }

    @Test
    public void waitsBeforeJumpsGoAway() {
        FastPlayer start = standing();
        Played old = RouteRows.play(waitingBeforeEveryJump(start), start, worlds);
        LineWays lines = new LineWays(new HopScenes(), null, 0);
        long until = System.nanoTime() + MOST_NANOS;
        int[] saved = {0};
        BooleanSupplier over = () -> saved[0] >= WAITS || System.nanoTime() > until;
        boolean[] fits = {true};
        while (!lines.isThrough() && !over.getAsBoolean()) {
            lines.work(worlds, () -> old.states, over, (route, from, to, keys, yaws) -> {
                FastPlayer end = ModelReplay.states(worlds, 0, route[from].copy(), keys, yaws)[keys.length];
                fits[0] &= Math.hypot(end.posX - route[to].posX, end.posZ - route[to].posZ) < NEAR && end.isLevelWith(route[to]);
                saved[0] = Math.max(saved[0], to - from - keys.length);
                return false;
            });
        }
        assertTrue("a line ends elsewhere", fits[0]);
        assertTrue("saved " + saved[0], saved[0] >= WAITS);
    }
}
