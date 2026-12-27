package de.legoshi.parkourcalc.core;

import de.legoshi.parkourcalc.core.ui.Settings;
import de.legoshi.parkourcalc.core.ui.SettingsIO;
import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PairedSimulationSettingTest {

    @Test
    public void onlyLockstepIsOnByDefault() {
        Settings s = new Settings();
        assertFalse(s.pairedSimulation);
        assertTrue(s.pairedDamage);
        assertTrue(s.viewServerEvents);
        assertFalse(s.keepServerEventsOpen);
        assertTrue(s.lockstepReplay);
    }

    @Test
    public void persistsAcrossSaveAndLoad() throws Exception {
        Path file = Files.createTempDirectory("pkc-paired").resolve("settings.json");

        Settings saved = new Settings();
        saved.pairedSimulation = true;
        saved.pairedDamage = false;
        saved.viewServerEvents = false;
        saved.keepServerEventsOpen = true;
        saved.lockstepReplay = false;
        SettingsIO.save(file, saved);

        Settings loaded = new Settings();
        SettingsIO.load(file, loaded);

        assertTrue(loaded.pairedSimulation);
        assertFalse(loaded.pairedDamage);
        assertFalse(loaded.viewServerEvents);
        assertTrue(loaded.keepServerEventsOpen);
        assertFalse(loaded.lockstepReplay);
    }

    @Test
    public void settingsSavedWhileLockstepWasOffByDefaultTurnItOnOnce() throws Exception {
        Path file = Files.createTempDirectory("pkc-lockstep").resolve("settings.json");
        Files.write(file, "{\"lockstepReplay\": false, \"pairedSimulation\": true}".getBytes(StandardCharsets.UTF_8));

        Settings upgraded = new Settings();
        SettingsIO.load(file, upgraded);
        assertTrue(upgraded.lockstepReplay);
        assertTrue(upgraded.pairedSimulation);

        upgraded.lockstepReplay = false;
        SettingsIO.save(file, upgraded);
        Settings switchedOff = new Settings();
        SettingsIO.load(file, switchedOff);
        assertFalse(switchedOff.lockstepReplay);
    }

    @Test
    public void resetRestoresDefaults() {
        Settings s = new Settings();
        s.pairedSimulation = true;
        s.pairedDamage = false;
        s.viewServerEvents = false;
        s.keepServerEventsOpen = true;
        s.lockstepReplay = false;
        s.reset();
        assertFalse(s.pairedSimulation);
        assertTrue(s.pairedDamage);
        assertTrue(s.viewServerEvents);
        assertFalse(s.keepServerEventsOpen);
        assertTrue(s.lockstepReplay);
    }
}
