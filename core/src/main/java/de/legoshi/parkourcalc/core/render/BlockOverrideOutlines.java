package de.legoshi.parkourcalc.core.render;

import de.legoshi.parkourcalc.core.BlockOverrideWorld;
import de.legoshi.parkourcalc.core.ports.BoxRenderer;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.BoxStyle;
import de.legoshi.parkourcalc.core.ui.Settings;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class BlockOverrideOutlines {

    public static final double PREVIEW_SCALE = 1.75;
    private static final double INSET = 0.002;
    private static final int DASHES_PER_EDGE = 4;
    private static final double DASH_FILL = 0.55;

    private BlockOverrideOutlines() {
    }

    static final class Outline {
        private final BlockOverride row;
        private final List<AABB> boxes;
        private final int argb;
        private final boolean dashed;

        private Outline(BlockOverride row, List<AABB> boxes, int argb, boolean dashed) {
            this.row = row;
            this.boxes = boxes;
            this.argb = argb;
            this.dashed = dashed;
        }

        private boolean looksLike(Outline o) {
            return row == o.row && boxes == o.boxes && argb == o.argb && dashed == o.dashed;
        }
    }

    public static boolean shouldRender(Settings settings, BlockOverrideWorld world) {
        if (world == null || !world.isAvailable()) return false;
        if (world.isReplaying() && !settings.blockOverrideOutlinesDuringReplay) return false;
        return world.preview() != null || world.previewButton() != null || (settings.viewBlockOverrides && !world.rows().isEmpty());
    }

    static List<Outline> outlines(Settings settings, BlockOverrideWorld world, double camX, double camY, double camZ) {
        if (!settings.viewBlockOverrides || !shouldRender(settings, world)) return Collections.emptyList();
        double maxDistanceSq = BoxStyle.pathMaxDistanceSq(settings);
        int row = world.viewRow();
        int placed = BoxStyle.blockOverridePlacedArgb(settings);
        int ahead = BoxStyle.blockOverrideAheadArgb(settings);
        int selected = BoxStyle.blockOverrideSelectedArgb(settings);
        BlockOverride chosen = world.selected();
        List<Outline> out = new ArrayList<Outline>();
        for (BlockOverride b : world.rows()) {
            if (!isNear(b.x, b.y, b.z, camX, camY, camZ, maxDistanceSq) || !b.spec().valid()) continue;
            boolean active = b.activeAtRow(row);
            int argb = b == chosen ? selected : active ? placed : ahead;
            out.add(new Outline(b, world.shape(b.block), argb, !active && !(b == chosen && b.waits())));
        }
        return out;
    }

    static boolean lookAlike(List<Outline> a, List<Outline> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).looksLike(b.get(i))) return false;
        }
        return true;
    }

    static void render(BoxRenderer faces, List<Outline> outlines, double thickness) {
        for (Outline o : outlines) shape(faces, o.boxes, o.row.x, o.row.y, o.row.z, o.argb, o.dashed, thickness);
    }

    static boolean hasPointers(Settings settings, BlockOverrideWorld world) {
        if (!shouldRender(settings, world)) return false;
        return world.preview() != null || world.previewButton() != null || chosenWithButton(settings, world) != null;
    }

    static void renderPointers(BoxRenderer faces, Settings settings, BlockOverrideWorld world, double camX, double camY, double camZ) {
        double thickness = BoxStyle.blockOverrideOutlineWidth(settings);
        int selected = BoxStyle.blockOverrideSelectedArgb(settings);
        int[] preview = world.preview();
        if (preview != null) {
            cube(faces, preview[0], preview[1], preview[2], world.previewArgb(), false, thickness * PREVIEW_SCALE);
        }
        if (world.previewButton() != null) {
            button(faces, world, world.previewButton(), selected, thickness);
            return;
        }
        BlockOverride chosen = chosenWithButton(settings, world);
        if (chosen == null) return;
        int[] at = chosen.button();
        double maxDistanceSq = BoxStyle.pathMaxDistanceSq(settings);
        if (isNear(chosen.x, chosen.y, chosen.z, camX, camY, camZ, maxDistanceSq) || isNear(at[0], at[1], at[2], camX, camY, camZ, maxDistanceSq)) {
            button(faces, world, chosen, selected, thickness);
        }
    }

    private static BlockOverride chosenWithButton(Settings settings, BlockOverrideWorld world) {
        BlockOverride chosen = settings.viewBlockOverrides ? world.selected() : null;
        return chosen != null && chosen.button() != null && chosen.spec().valid() ? chosen : null;
    }

    private static boolean isNear(int x, int y, int z, double camX, double camY, double camZ, double maxDistanceSq) {
        double dx = x + 0.5 - camX;
        double dy = y + 0.5 - camY;
        double dz = z + 0.5 - camZ;
        return dx * dx + dy * dy + dz * dz <= maxDistanceSq;
    }

    private static void button(BoxRenderer faces, BlockOverrideWorld world, BlockOverride row, int argb, double thickness) {
        int[] at = row.button();
        List<AABB> boxes = world.shapeAt(at[0], at[1], at[2]);
        shape(faces, boxes, at[0], at[1], at[2], argb, false, thickness);
        Vec3dCore from = middle(boxes, at[0], at[1], at[2]);
        Vec3dCore to = middle(world.shape(row.block), row.x, row.y, row.z);
        WorldMarks.line(faces, from.x, from.y, from.z, to.x, to.y, to.z, thickness, argb);
    }

    private static Vec3dCore middle(List<AABB> boxes, int x, int y, int z) {
        AABB box = boxes.get(0);
        return new Vec3dCore(x + (box.min.x + box.max.x) / 2.0, y + (box.min.y + box.max.y) / 2.0, z + (box.min.z + box.max.z) / 2.0);
    }

    private static void shape(BoxRenderer faces, List<AABB> boxes, int bx, int by, int bz, int argb, boolean dashed, double thickness) {
        for (AABB box : boxes) {
            edges(faces, bx + box.min.x, by + box.min.y, bz + box.min.z, bx + box.max.x, by + box.max.y, bz + box.max.z,
                    argb, dashed, thickness);
        }
    }

    private static void cube(BoxRenderer faces, int bx, int by, int bz, int argb, boolean dashed, double thickness) {
        edges(faces, bx, by, bz, bx + 1, by + 1, bz + 1, argb, dashed, thickness);
    }

    private static void edges(BoxRenderer faces, double minX, double minY, double minZ, double maxX, double maxY, double maxZ,
                              int argb, boolean dashed, double thickness) {
        double x0 = minX - INSET;
        double y0 = minY - INSET;
        double z0 = minZ - INSET;
        double x1 = maxX + INSET;
        double y1 = maxY + INSET;
        double z1 = maxZ + INSET;
        edge(faces, x0, y0, z0, x1, y0, z0, argb, dashed, thickness);
        edge(faces, x1, y0, z0, x1, y1, z0, argb, dashed, thickness);
        edge(faces, x1, y1, z0, x0, y1, z0, argb, dashed, thickness);
        edge(faces, x0, y1, z0, x0, y0, z0, argb, dashed, thickness);
        edge(faces, x0, y0, z1, x1, y0, z1, argb, dashed, thickness);
        edge(faces, x1, y0, z1, x1, y1, z1, argb, dashed, thickness);
        edge(faces, x1, y1, z1, x0, y1, z1, argb, dashed, thickness);
        edge(faces, x0, y1, z1, x0, y0, z1, argb, dashed, thickness);
        edge(faces, x0, y0, z0, x0, y0, z1, argb, dashed, thickness);
        edge(faces, x1, y0, z0, x1, y0, z1, argb, dashed, thickness);
        edge(faces, x0, y1, z0, x0, y1, z1, argb, dashed, thickness);
        edge(faces, x1, y1, z0, x1, y1, z1, argb, dashed, thickness);
    }

    private static void edge(BoxRenderer faces, double ax, double ay, double az, double dx, double dy, double dz,
                             int argb, boolean dashed, double thickness) {
        if (!dashed) {
            segment(faces, ax, ay, az, dx, dy, dz, 0.0, 1.0, argb, thickness);
            return;
        }
        for (int i = 0; i < DASHES_PER_EDGE; i++) {
            double t0 = (double) i / DASHES_PER_EDGE;
            segment(faces, ax, ay, az, dx, dy, dz, t0, t0 + DASH_FILL / DASHES_PER_EDGE, argb, thickness);
        }
    }

    private static void segment(BoxRenderer faces, double ax, double ay, double az, double dx, double dy, double dz,
                                double t0, double t1, int argb, double thickness) {
        double h = thickness * 0.5;
        double lx = ax != dx ? ax + (dx - ax) * t0 : ax - h;
        double hx = ax != dx ? ax + (dx - ax) * t1 : ax + h;
        double ly = ay != dy ? ay + (dy - ay) * t0 : ay - h;
        double hy = ay != dy ? ay + (dy - ay) * t1 : ay + h;
        double lz = az != dz ? az + (dz - az) * t0 : az - h;
        double hz = az != dz ? az + (dz - az) * t1 : az + h;
        faces.drawBox(new AABB(
                new Vec3dCore(Math.min(lx, hx), Math.min(ly, hy), Math.min(lz, hz)),
                new Vec3dCore(Math.max(lx, hx), Math.max(ly, hy), Math.max(lz, hz))), argb);
    }
}
