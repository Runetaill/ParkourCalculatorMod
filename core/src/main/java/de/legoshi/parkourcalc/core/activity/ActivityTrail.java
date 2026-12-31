package de.legoshi.parkourcalc.core.activity;

import de.legoshi.parkourcalc.core.PlaybackController;
import de.legoshi.parkourcalc.core.SaveController;
import de.legoshi.parkourcalc.core.ports.MinecraftAccess;
import de.legoshi.parkourcalc.core.save.FileSystemSaveStore;
import de.legoshi.parkourcalc.core.save.WorldDescriptor;
import de.legoshi.parkourcalc.core.sim.TickState;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.BoxController;
import de.legoshi.parkourcalc.core.ui.Settings;

import java.nio.file.Path;
import java.util.Collection;
import java.util.Locale;

public final class ActivityTrail {

    private static final String FOLDER = "activity";

    private final ActivityWatch watch = new ActivityWatch();
    private final ReplayCheck replay = new ReplayCheck();
    private ActivityHeader.Changes settings;
    private FileSystemSaveStore copies;
    private boolean replaying;
    private int replayStop;
    private int marks;

    public void start(FileSystemSaveStore store, String modVersion, Settings now) {
        Path folder = store.getSaveDir().resolve(FOLDER);
        ActivityLog.start(folder, ActivityHeader.lines(modVersion, store.getMcVersion(), folder, now, new Settings()));
        settings = new ActivityHeader.Changes(now);
        copies = new FileSystemSaveStore(folder, store.getModVersion(), store.getMcVersion(), null);
    }

    public ActivityWatch watch() {
        return watch;
    }

    public void settingsSaved(Settings now) {
        if (settings != null) settings.saved(now);
    }

    public void joined(FileSystemSaveStore store) {
        if (!ActivityLog.isOn()) return;
        WorldDescriptor world = store == null ? null : store.getWorldDescriptor();
        ActivityLog.add("world", world == null ? "joined" : world.serverAddress != null ? "joined a server" : "joined " + WorldDescriptor.nameOf(world));
    }

    public void left(boolean wasInWorld) {
        if (wasInWorld) ActivityLog.add("world", "left");
    }

    public void panel(boolean before, boolean now) {
        if (before != now) ActivityLog.add("ui", now ? "opened" : "closed");
    }

    public void key(String name, boolean uiOpen, MinecraftAccess mc) {
        if (!ActivityLog.isOn()) return;
        String held = (mc.isCtrlDown() ? "Ctrl+" : "") + (mc.isShiftDown() ? "Shift+" : "");
        ActivityLog.add("key", held + name + (uiOpen ? "" : where(mc)));
    }

    public void unusedKey(String name) {
        ActivityLog.add("key", name + ", does nothing here");
    }

    public int mark(SaveController saves, MinecraftAccess mc, Collection<Integer> selected) {
        Path copy = ActivityLog.sibling("_mark-" + (marks + 1));
        if (copy == null) return 0;
        marks++;
        String name = copy.getFileName().toString();
        ActivityLog.add("MARK", "========== MARK " + marks + " ==========" + where(mc) + ", TAS "
                + (saves.currentName() == null ? "not saved yet" : saves.currentName()) + ", "
                + ActivityWatch.spans(selected) + ", copy in " + name + ".json");
        saves.writeCopy(copies, name);
        return marks;
    }

    public void replay(PlaybackController playback, BoxController path, MinecraftAccess mc) {
        if (!ActivityLog.isOn()) return;
        boolean runs = playback.isRunning();
        if (runs && !replaying) {
            replay.begin();
            replayStop = playback.stopTick();
            ActivityLog.add("replay", "started, T" + (playback.startTick() + 1) + " to T" + replayStop);
        }
        int row = runs ? playback.currentTick() : -1;
        if (row >= 0 && mc.isReady()) {
            TickState planned = path.getState(row + 1);
            boolean seen = mc.isSinglePlayer() && planned != null;
            replay.at(row + 1, seen ? mc.getPlayerPosition() : null, seen ? planned.position : null);
        }
        if (!runs && replaying) ActivityLog.add("replay", replay.result(replayStop));
        replaying = runs;
    }

    private static String where(MinecraftAccess mc) {
        if (!mc.isReady()) return "";
        Vec3dCore at = mc.getPlayerPosition();
        return at == null ? "" : String.format(Locale.ROOT, ", standing at %.2f %.2f %.2f", at.x, at.y, at.z);
    }
}
