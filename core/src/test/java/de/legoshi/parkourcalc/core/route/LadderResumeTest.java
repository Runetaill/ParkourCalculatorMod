package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.save.SaveFile;
import de.legoshi.parkourcalc.core.save.SaveIO;
import de.legoshi.parkourcalc.core.sim.Hitbox;
import de.legoshi.parkourcalc.core.sim.StartResumeState;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class LadderResumeTest {

    private static final int TICKS = 240;
    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[] {0, 0, 0, 1, 1, 1});
    private static final BlockKind LADDER_WEST = BlockKind.of("minecraft:ladder", 4, 0.6F, new double[] {0.875, 0, 0, 1, 1, 1});

    private final FastWorld world = world();
    private final Movement189 movement = Movement189.on(world);

    private static InputRow row(int tick) {
        InputRow row = new InputRow();
        row.setKeyActive(InputRow.Key.W, true);
        row.setYaw(tick < 160 && tick / 20 % 2 == 0 ? 90.0F : -90.0F);
        row.setYawLocked(true);
        return row;
    }

    private static FastWorld world() {
        FastWorld world = new FastWorld(-142, -2, -3, -115, 30, 3);
        for (int x = -142; x <= -115; x++) {
            for (int z = -3; z <= 3; z++) world.set(x, -1, z, STONE);
        }
        for (int y = 0; y <= 30; y++) {
            for (int z = -3; z <= 3; z++) {
                world.set(-123, y, z, STONE);
                world.set(-124, y, z, LADDER_WEST);
            }
        }
        return world;
    }

    private FastSimulator game(int run) {
        FastSimulator game = new FastSimulator(movement);
        game.setStartPosition(new Vec3dCore(-126.0 - run * 0.0137, 0.0, 0.5));
        game.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        game.setStartYaw(90.0F);
        game.resetToStart();
        return game;
    }

    private double nextX(FastPlayer p, int tick) {
        FastSimulator sim = new FastSimulator(movement);
        sim.player().copyFrom(p);
        sim.applyInput(row(tick));
        sim.tick();
        return sim.player().posX;
    }

    @Test
    public void aRunTakenUpAtALadderDoesNotSlipIntoIt() {
        int slips = 0;
        double highest = 0.0;
        for (int run = 0; run < 40; run++) {
            FastSimulator game = game(run);
            for (int i = 0; i < TICKS; i++) {
                double next = nextX(game.player(), i);
                FastPlayer taken = RouteAsk.State.read(game, game.saveCheckpoint()).player(world, null);
                assertEquals("run " + run + " tick " + i, next, nextX(taken, i), 0.0);
                FastPlayer rebuilt = game.player().copy();
                movement.setPosition(rebuilt, rebuilt.posX, rebuilt.posY, rebuilt.posZ);
                if (Math.abs(nextX(rebuilt, i) - next) > 1.0e-3) slips++;
                game.applyInput(row(i));
                game.tick();
                highest = Math.max(highest, game.player().posY);
            }
        }
        assertTrue("the player has to climb", highest > 3.0);
        assertTrue("a box rebuilt from the position has to slip somewhere, else this checks nothing", slips > 0);
    }

    @Test
    public void theHitboxOfAStartIsSavedAndCompared() {
        FastSimulator game = game(3);
        for (int i = 0; i < TICKS; i++) {
            game.applyInput(row(i));
            game.tick();
        }
        StartResumeState resume = game.describeCheckpoint(game.saveCheckpoint());
        SaveFile file = new SaveFile();
        file.start = new SaveFile.Start();
        file.start.resume = SaveIO.toSaveResume(resume);
        StartResumeState loaded = SaveIO.resumeOf(SaveIO.parseSafe(SaveIO.undoJson(file)).start);
        assertEquals(resume.hitbox, loaded.hitbox);
        assertTrue(resume.sameAs(loaded));
        assertTrue(resume.sameAs(resume.copy()));
        loaded.hitbox = null;
        assertFalse(resume.sameAs(loaded));
        assertNotEquals(resume.hitbox, new Hitbox(0, 0, 0, 1, 1, 1));
    }

    @Test
    public void aStartMovedElsewhereDropsTheOldHitbox() {
        FastSimulator game = game(0);
        Hitbox box = game.describeCheckpoint(game.saveCheckpoint()).hitbox;
        assertFalse(box.standsAt(game.player().posX + 0.01, game.player().posY, game.player().posZ));
    }
}
