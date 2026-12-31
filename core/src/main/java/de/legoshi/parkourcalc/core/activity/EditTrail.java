package de.legoshi.parkourcalc.core.activity;

import de.legoshi.parkourcalc.core.save.SaveFile;
import de.legoshi.parkourcalc.core.save.SaveIO;
import de.legoshi.parkourcalc.core.undo.UndoController;

import java.util.Collections;
import java.util.List;

public final class EditTrail implements UndoController.Watcher<SaveFile> {

    private SaveFile known;

    @Override
    public void changed(UndoController.Change change, SaveFile value, String json) {
        ActivityLog.addLater(change == UndoController.Change.EDITED ? "edit" : change == UndoController.Change.UNDONE ? "undo" : "tas",
                () -> describe(change, value != null ? value : SaveIO.parseSafe(json)));
    }

    List<String> describe(UndoController.Change change, SaveFile now) {
        SaveFile before = known;
        if (now == null) return Collections.emptyList();
        known = now;
        if (change == UndoController.Change.REPLACED || before == null) return Collections.singletonList(summary(now));
        List<String> lines = TasDiff.of(before, now);
        if (!lines.isEmpty() || change != UndoController.Change.UNDONE) return lines;
        return Collections.singletonList("no input or constraint changed, only " + TasDiff.quietChanges(before, now));
    }

    private static String summary(SaveFile now) {
        int constraints = 0;
        if (now.angleSolver != null) for (SaveFile.Tick tick : now.angleSolver.ticks) constraints += tick.constraints.size();
        return "holds " + TasDiff.ticks(now.rows.size()) + ", " + constraints + " constraints, "
                + (now.blockOverrides == null ? 0 : now.blockOverrides.size()) + " block overrides, start "
                + TasDiff.text(now.start.pos);
    }
}
