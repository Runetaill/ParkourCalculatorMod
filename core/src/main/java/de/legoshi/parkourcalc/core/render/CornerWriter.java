package de.legoshi.parkourcalc.core.render;

import de.legoshi.parkourcalc.core.ports.BoxRenderer;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.Arrays;

public final class CornerWriter implements BoxRenderer {

    public static final int INTS_PER_VERTEX = 4;

    private int[] data = new int[1 << 14];
    private int used;
    private double originX;
    private double originY;
    private double originZ;
    private double bottomLift;
    private Mode mode;

    public CornerWriter start(double originX, double originY, double originZ, Mode mode) {
        this.originX = originX;
        this.originY = originY;
        this.originZ = originZ;
        this.bottomLift = mode == Mode.LINES ? BoxGeometry.OUTLINE_DEPTH_LIFT : 0.0;
        this.mode = mode;
        used = 0;
        return this;
    }

    public int[] data() {
        return data;
    }

    public int ints() {
        return used;
    }

    public int vertices() {
        return used / INTS_PER_VERTEX;
    }

    private void room(int vertices) {
        int needed = used + vertices * INTS_PER_VERTEX;
        if (needed > data.length) data = Arrays.copyOf(data, Math.max(needed, data.length * 2));
    }

    private void put(float x, float y, float z, int rgba) {
        data[used] = Float.floatToRawIntBits(x);
        data[used + 1] = Float.floatToRawIntBits(y);
        data[used + 2] = Float.floatToRawIntBits(z);
        data[used + 3] = rgba;
        used += INTS_PER_VERTEX;
    }

    private static int rgba(int argb) {
        return argb & 0xFF00FF00 | (argb & 0xFF) << 16 | argb >>> 16 & 0xFF;
    }

    @Override
    public void drawBox(AABB box, int argb) {
        room(PathVertexLayout.BOX_CORNERS);
        int color = rgba(argb);
        float x0 = (float) (box.min.x - originX), y0 = (float) (box.min.y - originY + bottomLift), z0 = (float) (box.min.z - originZ);
        float x1 = (float) (box.max.x - originX), y1 = (float) (box.max.y - originY), z1 = (float) (box.max.z - originZ);
        put(x0, y0, z0, color);
        put(x1, y0, z0, color);
        put(x0, y1, z0, color);
        put(x1, y1, z0, color);
        put(x0, y0, z1, color);
        put(x1, y0, z1, color);
        put(x0, y1, z1, color);
        put(x1, y1, z1, color);
    }

    @Override
    public void drawArrow(double[] corners, int argb) {
        if (mode != Mode.FACES) return;
        room(PathVertexLayout.ARROW_CORNERS);
        int color = rgba(argb);
        for (int i = 0; i < corners.length; i += 3) {
            put((float) (corners[i] - originX), (float) (corners[i + 1] - originY), (float) (corners[i + 2] - originZ), color);
        }
    }

    @Override
    public void drawLine(double x1, double y1, double z1, double x2, double y2, double z2, int argb) {
        if (mode != Mode.LINES) return;
        room(PathVertexLayout.LINE_VERTS_PER_SEGMENT);
        int color = rgba(argb);
        put((float) (x1 - originX), (float) (y1 - originY), (float) (z1 - originZ), color);
        put((float) (x2 - originX), (float) (y2 - originY), (float) (z2 - originZ), color);
    }

    @Override
    public void drawTriangle(double x1, double y1, double z1, double x2, double y2, double z2, double x3, double y3, double z3, int argb) {
        throw new UnsupportedOperationException();
    }
}
