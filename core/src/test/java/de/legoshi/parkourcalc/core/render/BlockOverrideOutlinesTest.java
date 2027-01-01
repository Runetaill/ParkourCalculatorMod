package de.legoshi.parkourcalc.core.render;

import de.legoshi.parkourcalc.core.BlockOverrideWorld;
import de.legoshi.parkourcalc.core.FakeMinecraftAccess;
import de.legoshi.parkourcalc.core.ports.BlockPatcher;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.BlockPatch;
import de.legoshi.parkourcalc.core.ui.InputData;
import de.legoshi.parkourcalc.core.ui.InputRow;
import de.legoshi.parkourcalc.core.ui.SelectionManager;
import de.legoshi.parkourcalc.core.ui.Settings;
import org.junit.Before;
import org.junit.Test;

import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

public class BlockOverrideOutlinesTest {

    private static final int FULL = 12;
    private static final int DASHED = 48;

    private final InputData data = new InputData();
    private final SelectionManager selection = new SelectionManager(new FakeMinecraftAccess());
    private final BlockOverrideWorld world = new BlockOverrideWorld(data, selection);
    private final Settings settings = new Settings();
    private final WorldMarks marks = new WorldMarks(settings, world, () -> null);
    private final BlockOverride near = new BlockOverride(1, BlockOverride.NO_END, 10, 64, 0, "stone", "air");
    private final BlockOverride far = new BlockOverride(5, BlockOverride.NO_END, 80, 64, 0, "stone", "air");

    @Before
    public void twoRows() {
        for (int i = 0; i < 20; i++) data.getRows().add(new InputRow());
        world.setPatcher(new BlockPatcher() {
            @Override
            public boolean isAvailable() {
                return true;
            }

            @Override
            public boolean apply(List<BlockPatch> patches) {
                return true;
            }
        });
        data.getBlockOverrides().add(near);
        data.getBlockOverrides().add(far);
        settings.viewBlockOverrides = true;
        settings.unlimitedPathRender = false;
        settings.pathRenderDistance = 62;
    }

    private int boxesFrom(double x) {
        marks.outlineRevision(x, 64, 0);
        Triangles faces = new Triangles();
        marks.renderOutlines(faces);
        return faces.boxes.size();
    }

    @Test
    public void outlinesEndAtTheRenderDistance() {
        assertEquals(FULL, boxesFrom(0));
        assertEquals(FULL + DASHED, boxesFrom(40));
        assertEquals(DASHED, boxesFrom(100));
        assertEquals(0, boxesFrom(500));
        assertFalse(marks.hasOutlines());
        settings.unlimitedPathRender = true;
        assertEquals(FULL + DASHED, boxesFrom(500));
        assertTrue(marks.hasOutlines());
    }

    @Test
    public void theyAreOnlyBuiltAgainWhenSomethingLooksDifferent() {
        int last = marks.outlineRevision(0, 64, 0);
        assertEquals(last, marks.outlineRevision(3, 66, 2));
        assertNotEquals(last, last = marks.outlineRevision(40, 64, 0));
        selection.selectOnly(2);
        assertEquals(last, marks.outlineRevision(40, 64, 0));
        selection.selectOnly(6);
        assertNotEquals(last, last = marks.outlineRevision(40, 64, 0));
        world.select(near);
        assertNotEquals(last, last = marks.outlineRevision(40, 64, 0));
        settings.blockOverridePlaced[0] = 0.1f;
        assertNotEquals(last, last = marks.outlineRevision(40, 64, 0));
        settings.blockOverrideOutlineWidth *= 2;
        assertNotEquals(last, last = marks.outlineRevision(40, 64, 0));
        data.getBlockOverrides().add(new BlockOverride(1, BlockOverride.NO_END, 12, 64, 0, "stone", "air"));
        assertNotEquals(last, last = marks.outlineRevision(40, 64, 0));
        settings.viewBlockOverrides = false;
        assertNotEquals(last, last = marks.outlineRevision(40, 64, 0));
        assertEquals(last, marks.outlineRevision(40, 64, 0));
        assertFalse(marks.hasOutlines());
    }

    @Test
    public void onlyTheButtonOfTheSelectedRowIsDrawnEveryFrame() {
        assertFalse(marks.hasPointers());
        BlockOverride door = near.withButton(new int[]{12, 64, 3});
        data.getBlockOverrides().add(door);
        assertFalse(marks.hasPointers());
        world.select(door);
        assertTrue(marks.hasPointers());
        Triangles faces = new Triangles();
        marks.renderPointers(faces, 0, 64, 0);
        assertEquals(FULL, faces.boxes.size());
        assertEquals(12, faces.corners.size());
        marks.renderPointers(faces, 500, 64, 0);
        assertEquals(FULL, faces.boxes.size());
    }
}
