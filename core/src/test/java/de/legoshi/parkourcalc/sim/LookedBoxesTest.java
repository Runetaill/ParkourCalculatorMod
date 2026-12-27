package de.legoshi.parkourcalc.sim;

import de.legoshi.parkourcalc.core.save.SaveFile;
import de.legoshi.parkourcalc.core.save.SaveIO;
import de.legoshi.parkourcalc.core.sim.Hitbox;
import de.legoshi.parkourcalc.core.sim.LookedBoxes;
import de.legoshi.parkourcalc.core.sim.StartResumeState;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class LookedBoxesTest {

    private static final Hitbox ALONG_X = new Hitbox(0.0, 0.0, 0.125, 1.0, 1.0, 0.875);
    private static final Hitbox ALONG_Z = new Hitbox(0.125, 0.0, 0.0, 0.875, 1.0, 1.0);

    @Test
    public void aNewLookLeavesOlderCheckpointsAlone() {
        LookedBoxes first = LookedBoxes.NONE.with("anvil", ALONG_X, 1.0, 2.0, 3.0);
        LookedBoxes second = first.with("anvil", ALONG_Z, 1.0, 2.0, 3.0);
        assertNull(LookedBoxes.NONE.get("anvil"));
        assertEquals(ALONG_X, first.get("anvil"));
        assertEquals(ALONG_Z, second.get("anvil"));
        assertSame(second, second.with("anvil", ALONG_Z, 1.0, 2.0, 3.0));
    }

    @Test
    public void aLookIsForgottenOnceThePlayerIsFarAway() {
        LookedBoxes looked = LookedBoxes.NONE.with("anvil", ALONG_X, 0.0, 10.0, 0.0).with("chest", ALONG_Z, 30.0, 10.0, 0.0);
        assertSame(looked, looked.near(15.0, 10.0, 0.0));
        LookedBoxes later = looked.near(20.0, 10.0, 0.0);
        assertNull(later.get("anvil"));
        assertEquals(ALONG_Z, later.get("chest"));
        assertSame(LookedBoxes.NONE, later.near(100.0, 10.0, 0.0));
    }

    @Test
    public void aSavedStartKeepsTheBoxes() {
        StartResumeState resume = new StartResumeState();
        assertEquals(LookedBoxes.NONE, reload(resume).lookedBoxes);
        assertTrue(resume.sameAs(reload(resume)));

        resume.lookedBoxes = LookedBoxes.NONE.with("anvil", ALONG_X, 1.0, 2.0, 3.0).with("chest", ALONG_Z, 4.0, 5.0, 6.5);
        assertEquals(resume.lookedBoxes, reload(resume).lookedBoxes);
        assertTrue(resume.sameAs(reload(resume)));
        assertTrue(resume.sameAs(resume.copy()));
        assertFalse(resume.sameAs(new StartResumeState()));
    }

    private static StartResumeState reload(StartResumeState resume) {
        SaveFile file = new SaveFile();
        file.start = new SaveFile.Start();
        file.start.resume = SaveIO.toSaveResume(resume);
        return SaveIO.resumeOf(SaveIO.parseSafe(SaveIO.undoJson(file)).start);
    }
}
