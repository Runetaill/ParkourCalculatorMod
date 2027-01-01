package de.legoshi.parkourcalc.core.ports;

import de.legoshi.parkourcalc.core.render.PathVertexLayout;
import de.legoshi.parkourcalc.core.sim.AABB;

/**
 * Per-frame in-world box renderer. The loader implements this against its MC
 * version's render API (Fabric: VertexRendering.drawFilledBox + custom
 * RenderLayers; Forge 1.8.9 / 1.12.2: hand-rolled Tessellator + GL state).
 * Core's BoxController calls drawBox once per stored AABB during the loader's
 * render hook.
 *
 * Color is passed as packed ARGB: high byte = alpha, then R, G, B. 0xFFB2B2B2
 * is the grey we use today (matches the previous BoxInfo default).
 */
public interface BoxRenderer {

    /**
     * Render-pass mode. Loader impls construct one renderer instance per mode
     * and the caller iterates the box list twice (faces then lines) so the
     * wireframe sits on top of the translucent fill.
     */
    enum Mode { LINES, FACES }

    void drawBox(AABB box, int argb);

    /** No-op on FACES-mode impls. */
    void drawLine(double x1, double y1, double z1, double x2, double y2, double z2, int argb);

    /** No-op on LINES-mode impls. Used for oriented geometry that can't be expressed as an AABB. */
    void drawTriangle(double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3, int argb);

    default void drawTriangle(double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3, int argb1, int argb2, int argb3) {
        drawTriangle(x1, y1, z1, x2, y2, z2, x3, y3, z3, argb1);
    }

    default void drawArrow(double[] corners, int argb) {
        int[] t = PathVertexLayout.ARROW_TRIANGLES;
        for (int i = 0; i < t.length; i += 3) {
            int a = 3 * t[i], b = 3 * t[i + 1], c = 3 * t[i + 2];
            drawTriangle(corners[a], corners[a + 1], corners[a + 2], corners[b], corners[b + 1], corners[b + 2],
                    corners[c], corners[c + 1], corners[c + 2], argb);
        }
    }
}
