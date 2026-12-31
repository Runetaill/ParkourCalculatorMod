package de.legoshi.parkourcalc.forge.render;

import de.legoshi.parkourcalc.core.ports.BoxRenderer;
import de.legoshi.parkourcalc.core.render.ArgbColor;
import de.legoshi.parkourcalc.core.render.BoxGeometry;
import de.legoshi.parkourcalc.core.render.CornerWriter;
import de.legoshi.parkourcalc.core.sim.AABB;
//? if >=1.12 {
import net.minecraft.client.renderer.BufferBuilder;
//?} else {
/*import net.minecraft.client.renderer.WorldRenderer;
*///?}
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** Thin lambda shim that adapts BoxGeometry vertices to the MC vertex buffer. */
@SuppressWarnings("DuplicatedCode")
public final class ForgeBoxRenderer implements BoxRenderer {

    private static final int MOST_VERTICES = 1 << 15;
    private static final int LARGEST_SHAPE = 36;
    private static final int BYTES_PER_VERTEX = 4 * CornerWriter.INTS_PER_VERTEX;

    private final Tessellator tess = Tessellator.getInstance();
    //? if >=1.12 {
    private final BufferBuilder buf = tess.getBuffer();
    //?} else {
    /*private final WorldRenderer buf = tess.getWorldRenderer();
    *///?}
    private final BoxGeometry.VertexEmitter emitter;
    private final double camX;
    private final double camY;
    private final double camZ;
    private final Mode mode;

    public ForgeBoxRenderer(double camX, double camY, double camZ, Mode mode) {
        this.camX = camX;
        this.camY = camY;
        this.camZ = camZ;
        this.mode = mode;
        this.emitter = (x, y, z, argb) -> buf.pos(x, y, z)
                .color(ArgbColor.red(argb), ArgbColor.green(argb), ArgbColor.blue(argb), ArgbColor.alpha(argb))
                .endVertex();
        begin();
    }

    private void begin() {
        buf.begin(mode == Mode.LINES ? GL11.GL_LINES : GL11.GL_TRIANGLES, DefaultVertexFormats.POSITION_COLOR);
    }

    public void finish() {
        tess.draw();
    }

    private void makeRoom() {
        int vertices = buf.getVertexCount() + LARGEST_SHAPE;
        if (vertices <= MOST_VERTICES && vertices * BYTES_PER_VERTEX <= buf.getByteBuffer().capacity()) return;
        finish();
        begin();
    }

    @Override
    public void drawBox(AABB box, int argb) {
        makeRoom();
        if (mode == Mode.LINES) {
            BoxGeometry.emitEdges(box, camX, camY, camZ, argb, emitter);
        } else {
            BoxGeometry.emitFaces(box, camX, camY, camZ, argb, emitter);
        }
    }

    @Override
    public void drawLine(double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
        if (mode != Mode.LINES) return;
        makeRoom();
        emitter.emit(x1 - camX, y1 - camY, z1 - camZ, argb);
        emitter.emit(x2 - camX, y2 - camY, z2 - camZ, argb);
    }

    @Override
    public void drawTriangle(double x1, double y1, double z1,
                             double x2, double y2, double z2,
                             double x3, double y3, double z3, int argb) {
        drawTriangle(x1, y1, z1, x2, y2, z2, x3, y3, z3, argb, argb, argb);
    }

    @Override
    public void drawTriangle(double x1, double y1, double z1,
                             double x2, double y2, double z2,
                             double x3, double y3, double z3, int argb1, int argb2, int argb3) {
        if (mode != Mode.FACES) return;
        makeRoom();
        emitter.emit(x1 - camX, y1 - camY, z1 - camZ, argb1);
        emitter.emit(x2 - camX, y2 - camY, z2 - camZ, argb2);
        emitter.emit(x3 - camX, y3 - camY, z3 - camZ, argb3);
    }
}
