package de.legoshi.parkourcalc.forge.core.render;

import de.legoshi.parkourcalc.core.perf.Perf;
import de.legoshi.parkourcalc.core.ports.BoxRenderer;
import de.legoshi.parkourcalc.core.render.CornerWriter;
import de.legoshi.parkourcalc.core.render.PathRenderPlan;
import de.legoshi.parkourcalc.core.render.PathVertexLayout;
import de.legoshi.parkourcalc.core.render.PathView;
import de.legoshi.parkourcalc.core.render.SelectionPatchSpec;
import de.legoshi.parkourcalc.core.render.WorldMarks;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.BoxController;
import de.legoshi.parkourcalc.core.ui.BoxStyle;
import de.legoshi.parkourcalc.core.ui.Settings;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;

import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ForgePathGeometry {

    private static final int STRIDE = 4 * CornerWriter.INTS_PER_VERTEX;
    private static final int CHUNK = 1024;
    private static final int RUN = 64;
    private static final int RUNS = CHUNK / RUN;
    private static final int MAX_RESIDENT_CHUNKS = 64;
    private static final int MAX_CHUNKS_RECOLORED_AT_ONCE = 4;
    private static final double RUN_MARGIN = 2.0;
    private static final double ANCHOR_RANGE = 1024.0;
    private static final long FRAME_BUDGET_NANOS = 3_000_000L;

    private final List<Chunk> chunks = new ArrayList<>();
    private final Chunk plates = new Chunk();
    private final Mesh outlines = new Mesh();
    private final CornerWriter writer = new CornerWriter();
    private final Pattern boxFaces = new Pattern(GL11.GL_TRIANGLES, PathVertexLayout.BOX_TRIANGLES, PathVertexLayout.BOX_CORNERS);
    private final Pattern boxEdges = new Pattern(GL11.GL_LINES, PathVertexLayout.BOX_EDGES, PathVertexLayout.BOX_CORNERS);
    private final Pattern arrows = new Pattern(GL11.GL_TRIANGLES, PathVertexLayout.ARROW_TRIANGLES, PathVertexLayout.ARROW_CORNERS);
    private final FloatBuffer matrix = BufferUtils.createFloatBuffer(16);
    private IntBuffer upload = BufferUtils.createIntBuffer(1 << 16);
    private double anchorX;
    private double anchorY;
    private double anchorZ;
    private long bakedGeometryRev = -1;
    private int bakedChunkHash;
    private int bakedStructuralHash;
    private Set<Integer> bakedSelection = new HashSet<>();
    private boolean built;
    private boolean platesPending;
    private boolean outlinesPending = true;
    private int bakedOutlines;
    private int residentChunks;

    private static final class Mesh {
        int buffer;
        int vertices;

        void close() {
            if (buffer != 0) GL15.glDeleteBuffers(buffer);
            buffer = 0;
            vertices = 0;
        }
    }

    private static final class Pattern {
        private static final int VERTICES = 1 << 16;
        final int mode;
        final int[] shape;
        final int corners;
        int buffer;

        Pattern(int mode, int[] shape, int corners) {
            this.mode = mode;
            this.shape = shape;
            this.corners = corners;
        }

        void bind() {
            if (buffer != 0) {
                GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, buffer);
                return;
            }
            int most = VERTICES / corners;
            ShortBuffer indices = BufferUtils.createShortBuffer(most * shape.length);
            for (int i = 0; i < most; i++) {
                for (int corner : shape) indices.put((short) (i * corners + corner));
            }
            indices.flip();
            buffer = GL15.glGenBuffers();
            GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, buffer);
            GL15.glBufferData(GL15.GL_ELEMENT_ARRAY_BUFFER, indices, GL15.GL_STATIC_DRAW);
        }

        void draw(int baseVertex, int from, int to) {
            int most = VERTICES / corners;
            for (int at = from; at < to; at += most) {
                pointAt(baseVertex + at * corners);
                GL11.glDrawElements(mode, Math.min(most, to - at) * shape.length, GL11.GL_UNSIGNED_SHORT, 0L);
            }
        }

        void close() {
            if (buffer != 0) GL15.glDeleteBuffers(buffer);
            buffer = 0;
        }
    }

    private static final class Chunk {
        final Mesh faces = new Mesh();
        final Mesh edges = new Mesh();
        final Mesh segments = new Mesh();
        final int[] hitboxesBefore = new int[RUNS + 1];
        final double[] bounds = new double[6 * RUNS];
        final boolean[] runSeen = new boolean[RUNS];
        int boxes;
        int hitboxes;
        int arrowCount;
        int arrowsPerBox;
        boolean seen;
        boolean ready;
        boolean moved = true;
        boolean restyled = true;

        int runs() {
            return (boxes + RUN - 1) / RUN;
        }

        void releaseGpu() {
            faces.close();
            edges.close();
            segments.close();
            ready = false;
            restyled = true;
        }

        double distanceSq(double x, double y, double z) {
            double least = Double.POSITIVE_INFINITY;
            for (int r = 0; r < runs(); r++) least = Math.min(least, distanceSq(r, x, y, z));
            return least;
        }

        double distanceSq(int run, double x, double y, double z) {
            int at = 6 * run;
            double dx = Math.max(Math.max(bounds[at] - x, 0.0), x - bounds[at + 3]);
            double dy = Math.max(Math.max(bounds[at + 1] - y, 0.0), y - bounds[at + 4]);
            double dz = Math.max(Math.max(bounds[at + 2] - z, 0.0), z - bounds[at + 5]);
            return dx * dx + dy * dy + dz * dz;
        }
    }

    public void ensureBuilt(BoxController boxController, PathRenderPlan plan, Settings settings,
                            double camX, double camY, double camZ, double maxDistanceSq) {
        int n = boxController.size();
        if (n == 0) {
            close();
            return;
        }
        long rev = boxController.getGeometryRev();
        boolean restyled = !built || plan.chunkHash != bakedChunkHash;
        int from = n;
        if (rev != bakedGeometryRev || !built) {
            from = built ? Math.max(0, boxController.takeDirtyFrom(bakedGeometryRev) - 1) : 0;
            if (!built) boxController.takeDirtyFrom(rev);
        }
        if (from < n) resize(boxController, from, n);
        if (restyled) for (Chunk c : chunks) c.restyled = true;
        boolean hasPlates = plan.constraintFaceVerts > 0 || plan.constraintLineVerts > 0
                || plates.faces.vertices > 0 || plates.edges.vertices > 0;
        if (hasPlates && (from < n || restyled || plan.structuralHash != bakedStructuralHash)) platesPending = true;
        if (plan.selection != bakedSelection) {
            recolor(plan.selection, n);
            bakedSelection = plan.selection;
        }
        bakedGeometryRev = rev;
        bakedChunkHash = plan.chunkHash;
        bakedStructuralHash = plan.structuralHash;
        built = true;
        bakeDirty(boxController, plan, settings, camX, camY, camZ, maxDistanceSq);
    }

    private void resize(BoxController boxController, int from, int n) {
        int count = (n + CHUNK - 1) / CHUNK;
        while (chunks.size() > count) release(chunks.remove(chunks.size() - 1));
        while (chunks.size() < count) chunks.add(new Chunk());
        int first = from / CHUNK;
        if (from == 0 && anchorIsFar(boxController.getPosition(0))) {
            Vec3dCore start = boxController.getPosition(0);
            anchorX = start.x;
            anchorY = start.y;
            anchorZ = start.z;
            for (Chunk c : chunks) release(c);
            platesPending = true;
            outlinesPending = true;
        }
        for (int k = first; k < count; k++) {
            Chunk c = chunks.get(k);
            c.moved = true;
            measure(boxController, c, k * CHUNK, Math.min(n, (k + 1) * CHUNK));
        }
    }

    private boolean anchorIsFar(Vec3dCore start) {
        return !built || Math.abs(start.x - anchorX) > ANCHOR_RANGE || Math.abs(start.y - anchorY) > ANCHOR_RANGE
                || Math.abs(start.z - anchorZ) > ANCHOR_RANGE;
    }

    private void release(Chunk c) {
        if (c.ready) residentChunks--;
        c.releaseGpu();
    }

    private static void measure(BoxController boxController, Chunk c, int from, int to) {
        c.boxes = to - from;
        for (int r = 0; r < c.runs(); r++) {
            double minX = Double.POSITIVE_INFINITY, minY = Double.POSITIVE_INFINITY, minZ = Double.POSITIVE_INFINITY;
            double maxX = Double.NEGATIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY, maxZ = Double.NEGATIVE_INFINITY;
            int start = from + r * RUN;
            for (int i = Math.max(0, start - 1); i < Math.min(to, start + RUN); i++) {
                Vec3dCore p = boxController.getPosition(i);
                minX = Math.min(minX, p.x);
                minY = Math.min(minY, p.y);
                minZ = Math.min(minZ, p.z);
                maxX = Math.max(maxX, p.x);
                maxY = Math.max(maxY, p.y);
                maxZ = Math.max(maxZ, p.z);
            }
            int at = 6 * r;
            c.bounds[at] = minX - RUN_MARGIN;
            c.bounds[at + 1] = minY - RUN_MARGIN;
            c.bounds[at + 2] = minZ - RUN_MARGIN;
            c.bounds[at + 3] = maxX + RUN_MARGIN;
            c.bounds[at + 4] = maxY + RUN_MARGIN;
            c.bounds[at + 5] = maxZ + RUN_MARGIN;
        }
    }

    private void recolor(Set<Integer> selection, int n) {
        Set<Integer> touched = new HashSet<>();
        for (int i : selection) if (!bakedSelection.contains(i) && i < n) touched.add(i / CHUNK);
        for (int i : bakedSelection) if (!selection.contains(i) && i < n) touched.add(i / CHUNK);
        for (int k : touched) {
            Chunk c = chunks.get(k);
            if (touched.size() > MAX_CHUNKS_RECOLORED_AT_ONCE) c.restyled = true;
            else c.moved = true;
        }
    }

    private void bakeDirty(BoxController boxController, PathRenderPlan plan, Settings settings,
                           double camX, double camY, double camZ, double maxDistanceSq) {
        long start = Perf.now();
        long deadline = System.nanoTime() + FRAME_BUDGET_NANOS;
        boolean worked = platesPending;
        if (platesPending) bakePlates(plan);
        platesPending = false;
        for (int k = 0; k < chunks.size(); k++) {
            Chunk c = chunks.get(k);
            boolean dirty = !c.ready || c.moved || c.restyled;
            if (!dirty && residentChunks <= MAX_RESIDENT_CHUNKS) continue;
            double distanceSq = c.distanceSq(camX, camY, camZ);
            if (dirty && distanceSq <= maxDistanceSq) {
                boolean stale = c.ready && c.moved;
                if (worked && !stale && System.nanoTime() >= deadline) continue;
                if (!c.ready) residentChunks++;
                bake(boxController, plan, settings, c, k * CHUNK);
                worked = true;
            } else if (c.ready && residentChunks > MAX_RESIDENT_CHUNKS && distanceSq > maxDistanceSq * 4.0) {
                release(c);
            }
        }
        if (worked) Perf.stop("geomRebuild", start);
    }

    private void bake(BoxController boxController, PathRenderPlan plan, Settings settings, Chunk c, int from) {
        SelectionPatchSpec style = plan.patch;
        int to = from + c.boxes;
        int arrowTo = Math.min(to, boxController.size() - 1);

        begin(BoxRenderer.Mode.FACES);
        boxController.render(writer, style.facePicker, from, to);
        for (int r = 0; r < c.runs(); r++) {
            c.hitboxesBefore[r] = writer.vertices() / PathVertexLayout.BOX_CORNERS - c.boxes;
            int runFrom = from + r * RUN;
            int runTo = Math.min(to, runFrom + RUN);
            if (style.hitboxEdges() == 0) continue;
            if (style.showFullHitbox) {
                boxController.renderHitboxFullWireframe(writer, style.hitboxPicker, style.showSubtick, runFrom, runTo);
            } else {
                boxController.renderHitboxFloorOutline(writer, style.hitboxPicker, style.showSubtick, runFrom, runTo);
            }
        }
        c.hitboxes = writer.vertices() / PathVertexLayout.BOX_CORNERS - c.boxes;
        c.hitboxesBefore[c.runs()] = c.hitboxes;
        c.arrowsPerBox = style.arrowsPerBox;
        c.arrowCount = style.arrowsPerBox * Math.max(0, arrowTo - from);
        if (c.arrowCount > 0) {
            boxController.renderFacingArrows(writer, style.drawYawArrows, style.drawCombinedArrows,
                    style.yawArrowArgb, style.combinedArrowArgb, from, arrowTo);
        }
        uploadTo(c.faces);

        begin(BoxRenderer.Mode.LINES);
        boxController.render(writer, style.linePicker, from, to);
        uploadTo(c.edges);

        begin(BoxRenderer.Mode.LINES);
        if (style.showSubtick) boxController.renderPath(writer, BoxStyle.subtickPathArgb(settings), from, to);
        if (plan.reachLineVerts > 0) {
            boxController.renderHitDistanceLines(writer, PathRenderPlan.reachProbe(),
                    BoxStyle.hitDistanceMissArgb(settings), BoxStyle.hitDistanceHitArgb(settings), from, arrowTo);
        }
        uploadTo(c.segments);

        c.ready = true;
        c.moved = false;
        c.restyled = false;
    }

    public void keepOutlines(WorldMarks marks, double camX, double camY, double camZ) {
        int revision = marks.outlineRevision(camX, camY, camZ);
        if (!outlinesPending && revision == bakedOutlines) return;
        begin(BoxRenderer.Mode.FACES);
        marks.renderOutlines(writer);
        uploadTo(outlines);
        bakedOutlines = revision;
        outlinesPending = false;
    }

    private void bakePlates(PathRenderPlan plan) {
        begin(BoxRenderer.Mode.FACES);
        plan.constraintFaceEmitter.accept(writer);
        uploadTo(plates.faces);
        begin(BoxRenderer.Mode.LINES);
        plan.constraintLineEmitter.accept(writer);
        uploadTo(plates.edges);
    }

    private void begin(BoxRenderer.Mode mode) {
        writer.start(anchorX, anchorY, anchorZ, mode);
    }

    private void uploadTo(Mesh mesh) {
        mesh.vertices = writer.vertices();
        if (mesh.vertices == 0) return;
        if (upload.capacity() < writer.ints()) upload = BufferUtils.createIntBuffer(writer.ints() * 3 / 2);
        upload.clear();
        upload.put(writer.data(), 0, writer.ints()).flip();
        if (mesh.buffer == 0) mesh.buffer = GL15.glGenBuffers();
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, mesh.buffer);
        GL15.glBufferData(GL15.GL_ARRAY_BUFFER, upload, GL15.GL_STATIC_DRAW);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
    }

    public void draw(double camX, double camY, double camZ, double maxDistanceSq) {
        if (!built) return;
        look(currentView(), camX, camY, camZ, maxDistanceSq);
        GL11.glEnableClientState(GL11.GL_VERTEX_ARRAY);
        GL11.glEnableClientState(GL11.GL_COLOR_ARRAY);

        GL11.glDepthMask(false);
        boxEdges.bind();
        for (Chunk c : chunks) {
            if (!c.seen) continue;
            bind(c.edges);
            drawBoxes(boxEdges, c);
        }
        drawAllBoxes(boxEdges, plates.edges);
        for (Chunk c : chunks) {
            if (!c.ready || c.segments.vertices == 0 || c.distanceSq(camX, camY, camZ) > maxDistanceSq) continue;
            bind(c.segments);
            pointAt(0);
            GL11.glDrawArrays(GL11.GL_LINES, 0, c.segments.vertices);
        }

        GL11.glDepthMask(true);
        for (Chunk c : chunks) {
            if (!c.seen) continue;
            bind(c.faces);
            boxFaces.bind();
            drawBoxes(boxFaces, c);
            if (c.hitboxes > 0) drawHitboxes(c);
            if (c.arrowCount > 0) drawArrows(c);
        }
        if (plates.faces.vertices > 0) {
            GL11.glDepthMask(false);
            GL11.glEnable(GL11.GL_CULL_FACE);
            boxFaces.bind();
            drawAllBoxes(boxFaces, plates.faces);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDepthMask(true);
        }
        if (outlines.vertices > 0) {
            boxFaces.bind();
            drawAllBoxes(boxFaces, outlines);
        }

        GL15.glBindBuffer(GL15.GL_ELEMENT_ARRAY_BUFFER, 0);
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, 0);
        GL11.glDisableClientState(GL11.GL_COLOR_ARRAY);
        GL11.glDisableClientState(GL11.GL_VERTEX_ARRAY);
    }

    private PathView currentView() {
        return new PathView(read(GL11.GL_PROJECTION_MATRIX), read(GL11.GL_MODELVIEW_MATRIX));
    }

    private float[] read(int which) {
        float[] values = new float[16];
        matrix.clear();
        GL11.glGetFloat(which, matrix);
        matrix.get(values);
        return values;
    }

    private void look(PathView view, double camX, double camY, double camZ, double maxDistanceSq) {
        for (Chunk c : chunks) {
            c.seen = false;
            if (!c.ready) continue;
            for (int r = 0; r < c.runs(); r++) {
                int at = 6 * r;
                double[] b = c.bounds;
                boolean seen = c.distanceSq(r, camX, camY, camZ) <= maxDistanceSq
                        && view.sees(b[at] - anchorX, b[at + 1] - anchorY, b[at + 2] - anchorZ,
                        b[at + 3] - anchorX, b[at + 4] - anchorY, b[at + 5] - anchorZ);
                c.runSeen[r] = seen;
                c.seen |= seen;
            }
        }
    }

    private static int stretchEnd(Chunk c, int run) {
        int end = run + 1;
        while (end < c.runs() && c.runSeen[end] == c.runSeen[run]) end++;
        return end;
    }

    private static void drawBoxes(Pattern pattern, Chunk c) {
        for (int r = 0, end; r < c.runs(); r = end) {
            end = stretchEnd(c, r);
            if (c.runSeen[r]) pattern.draw(0, r * RUN, Math.min(c.boxes, end * RUN));
        }
    }

    private void drawHitboxes(Chunk c) {
        for (int r = 0, end; r < c.runs(); r = end) {
            end = stretchEnd(c, r);
            if (c.runSeen[r]) {
                boxFaces.draw(c.boxes * PathVertexLayout.BOX_CORNERS, c.hitboxesBefore[r], c.hitboxesBefore[end]);
            }
        }
    }

    private void drawArrows(Chunk c) {
        arrows.bind();
        int base = (c.boxes + c.hitboxes) * PathVertexLayout.BOX_CORNERS;
        for (int r = 0, end; r < c.runs(); r = end) {
            end = stretchEnd(c, r);
            if (c.runSeen[r]) {
                arrows.draw(base, r * RUN * c.arrowsPerBox, Math.min(c.arrowCount, end * RUN * c.arrowsPerBox));
            }
        }
    }

    private static void drawAllBoxes(Pattern pattern, Mesh mesh) {
        if (mesh.vertices == 0) return;
        bind(mesh);
        pattern.draw(0, 0, mesh.vertices / PathVertexLayout.BOX_CORNERS);
    }

    private static void bind(Mesh mesh) {
        GL15.glBindBuffer(GL15.GL_ARRAY_BUFFER, mesh.buffer);
    }

    private static void pointAt(int vertex) {
        GL11.glVertexPointer(3, GL11.GL_FLOAT, STRIDE, (long) vertex * STRIDE);
        GL11.glColorPointer(4, GL11.GL_UNSIGNED_BYTE, STRIDE, (long) vertex * STRIDE + 12L);
    }

    public double anchorX() { return anchorX; }
    public double anchorY() { return anchorY; }
    public double anchorZ() { return anchorZ; }

    public void close() {
        for (Chunk c : chunks) c.releaseGpu();
        chunks.clear();
        plates.releaseGpu();
        outlines.close();
        outlinesPending = true;
        boxFaces.close();
        boxEdges.close();
        arrows.close();
        built = false;
        platesPending = false;
        residentChunks = 0;
        bakedGeometryRev = -1;
        bakedSelection = new HashSet<>();
    }
}
