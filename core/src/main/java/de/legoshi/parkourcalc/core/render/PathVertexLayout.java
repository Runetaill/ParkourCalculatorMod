package de.legoshi.parkourcalc.core.render;

import de.legoshi.parkourcalc.core.ui.BoxController;

/** Vertex layout of the cached path buffers (faces: ticks, hitbox, arrows; lines: ticks, subtick). */
public final class PathVertexLayout {

    public static final int FACE_VERTS_PER_BOX = 36; // 12 triangles
    public static final int LINE_VERTS_PER_BOX = 24; // 12 edges
    public static final int FACE_VERTS_PER_TRIANGLE = 3;
    public static final int LINE_VERTS_PER_SEGMENT = 2;
    public static final int THICK_EDGE_VERTS = 36;   // each hitbox edge is a filled box
    public static final int ARROW_VERTS_PER_BOX = 60; // 20 triangles (shaft + head)

    public static final int BOX_CORNERS = 8;
    public static final int ARROW_CORNERS = 14;

    public static final int[] BOX_TRIANGLES = {
            0, 1, 5, 0, 5, 4, 2, 6, 7, 2, 7, 3, 0, 2, 3, 0, 3, 1,
            5, 7, 6, 5, 6, 4, 4, 6, 2, 4, 2, 0, 1, 3, 7, 1, 7, 5
    };
    public static final int[] BOX_EDGES = {
            0, 1, 1, 5, 5, 4, 4, 0, 2, 3, 3, 7, 7, 6, 6, 2, 0, 2, 1, 3, 5, 7, 4, 6
    };
    public static final int[] ARROW_TRIANGLES = {
            0, 2, 4, 0, 4, 6, 1, 5, 3, 1, 7, 5,
            0, 3, 1, 0, 2, 3, 2, 5, 3, 2, 4, 5,
            4, 7, 5, 4, 6, 7, 6, 1, 7, 6, 0, 1,
            12, 8, 10, 13, 11, 9, 12, 9, 13, 12, 8, 9,
            12, 13, 11, 12, 11, 10, 8, 11, 9, 8, 10, 11
    };

    /** Cap per pass (~1 GiB at 16 B/vertex, under the int byte limit); the hitbox is dropped past it. */
    public static final long MAX_PASS_VERTICES = 64_000_000L;

    private PathVertexLayout() {
    }

    /** edges per hitbox: 12 (full wireframe), 4 (floor outline), or 0 (hidden). */
    public static int hitboxEdges(boolean showHitbox, boolean showFullHitbox) {
        if (showFullHitbox) return 12;
        if (showHitbox) return 4;
        return 0;
    }

    /** Per-box hitbox vertex offsets relative to {@link #hitboxRegionBase}; starts[n] is the total. */
    public static int[] hitboxVertexStarts(BoxController boxController, int edges, boolean useSubtick) {
        int n = boxController.size();
        int[] starts = new int[n + 1];
        int acc = 0;
        for (int i = 0; i < n; i++) {
            starts[i] = acc;
            if (edges != 0) {
                acc += edges * THICK_EDGE_VERTS * boxController.hitboxWalkCount(i, useSubtick);
            }
        }
        starts[n] = acc;
        return starts;
    }
}
