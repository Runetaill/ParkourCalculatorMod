package de.legoshi.parkourcalc.render;

import de.legoshi.parkourcalc.core.ports.BoxRenderer;
import de.legoshi.parkourcalc.core.render.BoxGeometry;
import de.legoshi.parkourcalc.core.render.CornerWriter;
import de.legoshi.parkourcalc.core.render.PathVertexLayout;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class CornerWriterTest {

    private static final double X = 4800.0, Y = 64.0, Z = -8000.0;
    private static final int ARGB = 0x80123456;
    private static final AABB BOX = new AABB(new Vec3dCore(4801.3, 65.1, -8002.7), new Vec3dCore(4801.6, 65.4, -8002.4));

    private final CornerWriter writer = new CornerWriter();
    private final List<String> expected = new ArrayList<String>();

    @Test
    public void indexedBoxEqualsTheWrittenOutBox() {
        writer.start(X, Y, Z, BoxRenderer.Mode.FACES).drawBox(BOX, ARGB);
        BoxGeometry.emitFaces(BOX, X, Y, Z, ARGB, this::expect);
        assertEquals(expected, indexed(PathVertexLayout.BOX_TRIANGLES));
        assertEquals(PathVertexLayout.BOX_CORNERS, writer.vertices());
    }

    @Test
    public void indexedEdgesEqualTheWrittenOutEdges() {
        writer.start(X, Y, Z, BoxRenderer.Mode.LINES).drawBox(BOX, ARGB);
        BoxGeometry.emitEdges(BOX, X, Y, Z, ARGB, this::expect);
        assertEquals(edges(expected), edges(indexed(PathVertexLayout.BOX_EDGES)));
    }

    @Test
    public void indexedArrowEqualsItsTriangles() {
        double[] corners = new double[3 * PathVertexLayout.ARROW_CORNERS];
        for (int i = 0; i < corners.length; i++) corners[i] = 0.37 * i;
        new Triangles().drawArrow(corners, ARGB);
        writer.start(X, Y, Z, BoxRenderer.Mode.FACES).drawArrow(corners, ARGB);
        assertEquals(expected, indexed(PathVertexLayout.ARROW_TRIANGLES));
        assertEquals(PathVertexLayout.ARROW_VERTS_PER_BOX, expected.size());
    }

    @Test
    public void growsPastItsFirstSize() {
        writer.start(X, Y, Z, BoxRenderer.Mode.FACES);
        for (int i = 0; i < 3000; i++) writer.drawBox(BOX, ARGB);
        assertEquals(3000 * PathVertexLayout.BOX_CORNERS, writer.vertices());
    }

    private final class Triangles implements BoxRenderer {
        @Override
        public void drawBox(AABB box, int argb) {
        }

        @Override
        public void drawLine(double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
        }

        @Override
        public void drawTriangle(double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3, int argb) {
            expect(x1 - X, y1 - Y, z1 - Z, argb);
            expect(x2 - X, y2 - Y, z2 - Z, argb);
            expect(x3 - X, y3 - Y, z3 - Z, argb);
        }
    }

    private void expect(double x, double y, double z, int argb) {
        expected.add((float) x + " " + (float) y + " " + (float) z + " " + Integer.toHexString(argb));
    }

    private List<String> indexed(int[] shape) {
        List<String> found = new ArrayList<String>();
        int[] data = writer.data();
        for (int corner : shape) {
            int at = corner * CornerWriter.INTS_PER_VERTEX;
            int rgba = data[at + 3];
            int argb = rgba & 0xFF00FF00 | (rgba & 0xFF) << 16 | rgba >>> 16 & 0xFF;
            found.add(Float.intBitsToFloat(data[at]) + " " + Float.intBitsToFloat(data[at + 1]) + " "
                    + Float.intBitsToFloat(data[at + 2]) + " " + Integer.toHexString(argb));
        }
        return found;
    }

    private static List<String> edges(List<String> vertices) {
        List<String> edges = new ArrayList<String>();
        for (int i = 0; i < vertices.size(); i += 2) {
            String a = vertices.get(i), b = vertices.get(i + 1);
            edges.add(a.compareTo(b) < 0 ? a + " to " + b : b + " to " + a);
        }
        Collections.sort(edges);
        return edges;
    }
}
