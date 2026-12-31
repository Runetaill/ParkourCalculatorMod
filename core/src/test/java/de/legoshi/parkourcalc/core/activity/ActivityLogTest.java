package de.legoshi.parkourcalc.core.activity;

import de.legoshi.parkourcalc.core.save.SaveFile;
import de.legoshi.parkourcalc.core.undo.UndoController.Change;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ActivityLogTest {

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void changedKeysAreToldAsOneSpan() {
        assertEquals(Collections.singletonList("T2-T3: +W"), TasDiff.of(tas("A", "A", "A", "S"), tas("A", "A W", "A W", "S")));
    }

    @Test
    public void constraintsBehindARemovedTickAreNotToldAgain() {
        SaveFile before = tas("A", "S", "D", "W");
        constrain(before, 1, 2.0);
        constrain(before, 3, 5.0);
        SaveFile after = tas("A", "D", "W");
        constrain(after, 2, 5.0);
        assertEquals(Collections.singletonList("removed T2 (1 tick), now 3 ticks"), TasDiff.of(before, after));
    }

    @Test
    public void constraintsBehindAnAddedTickAreNotToldAgain() {
        SaveFile before = tas("A", "D");
        constrain(before, 1, 5.0);
        SaveFile after = tas("A", "S", "D");
        constrain(after, 2, 5.0);
        constrain(after, 0, 1.25);
        assertEquals(Arrays.asList("added T2 (1 tick): 1x S, now 3 ticks", "constraints T1: added X >= 1.25"), TasDiff.of(before, after));
    }

    @Test
    public void anUndoThatTakesBackNoInputSaysWhatItChanged() {
        SaveFile before = tas("A");
        SaveFile after = tas("A");
        after.angleSolver.selectedBlocks = null;
        EditTrail trail = new EditTrail();
        trail.describe(Change.REPLACED, before);
        List<String> lines = trail.describe(Change.UNDONE, after);
        assertEquals(1, lines.size());
        assertTrue(lines.get(0), lines.get(0).startsWith("no input or constraint changed, only "));
    }

    @Test
    public void selectedTicksAreToldAsSpans() {
        assertEquals("nothing selected", ActivityWatch.spans(Collections.<Integer>emptyList()));
        assertEquals("Start-T2, T5 (4 ticks)", ActivityWatch.spans(Arrays.asList(0, 1, 2, 5)));
        assertEquals("T7", ActivityWatch.spans(Collections.singletonList(7)));
    }

    @Test
    public void hiddenNamesAreReadable() {
        assertEquals("Solve", UiTrace.readableOf("Solve##go"));
        assertEquals("angle solver", UiTrace.readableOf("###angle_solver"));
    }

    @Test
    public void repeatedLinesAreCountedAndTheEndIsWritten() throws Exception {
        Path root = folder.getRoot().toPath();
        ActivityLog.start(root, Collections.singletonList("head"));
        for (int i = 0; i < 3; i++) ActivityLog.add("message", "Nothing to undo");
        ActivityLog.add("click", "\"Solve\"");
        ActivityLog.stop();
        Path file;
        try (Stream<Path> files = Files.walk(root)) {
            file = files.filter(p -> p.toString().endsWith(".txt")).collect(Collectors.toList()).get(0);
        }
        String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        assertTrue(text, text.startsWith("head"));
        assertTrue(text, text.contains("Nothing to undo  (3x)"));
        assertTrue(text, text.contains("\"Solve\""));
    }

    private static SaveFile tas(String... keys) {
        SaveFile tas = new SaveFile();
        tas.start = new SaveFile.Start();
        tas.rows = new ArrayList<>();
        for (String row : keys) {
            SaveFile.Row r = new SaveFile.Row();
            r.keys = new ArrayList<>(Arrays.asList(row.split(" ")));
            tas.rows.add(r);
        }
        tas.angleSolver = new SaveFile.AngleSolver();
        tas.angleSolver.ticks = new ArrayList<>();
        return tas;
    }

    private static void constrain(SaveFile tas, int tick, double value) {
        SaveFile.Constraint c = new SaveFile.Constraint();
        c.field = "X";
        c.op = "GE";
        c.value = value;
        SaveFile.Tick t = new SaveFile.Tick();
        t.tick = tick;
        t.constraints = new ArrayList<>(Collections.singletonList(c));
        tas.angleSolver.ticks.add(t);
    }
}
