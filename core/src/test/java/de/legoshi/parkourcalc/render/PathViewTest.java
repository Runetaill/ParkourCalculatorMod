package de.legoshi.parkourcalc.render;

import de.legoshi.parkourcalc.core.render.PathView;
import org.junit.Test;

import java.util.Random;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PathViewTest {

    private static final float NEAR = 0.05f, FAR = 256f;

    private static float[] projection() {
        float f = (float) (1.0 / Math.tan(Math.toRadians(35)));
        return new float[]{f * 9 / 16, 0, 0, 0, 0, f, 0, 0,
                0, 0, (FAR + NEAR) / (NEAR - FAR), -1, 0, 0, 2 * FAR * NEAR / (NEAR - FAR), 0};
    }

    private static float[] turned(double yaw, float x, float y, float z) {
        float c = (float) Math.cos(yaw), s = (float) Math.sin(yaw);
        return new float[]{c, 0, s, 0, 0, 1, 0, 0, -s, 0, c, 0, c * x - s * z, y, s * x + c * z, 1};
    }

    @Test
    public void seesAheadAndNotBehind() {
        PathView view = new PathView(projection(), turned(0, 0, 0, 0));
        assertTrue(view.sees(-1, -1, -12, 1, 1, -10));
        assertTrue(view.sees(-1, -1, -1, 1, 1, 1));
        assertFalse(view.sees(-1, -1, 10, 1, 1, 12));
        assertFalse(view.sees(40, -1, -12, 42, 1, -10));
        assertFalse(view.sees(-1, 40, -12, 1, 42, -10));
        assertFalse(view.sees(-1, -1, -400, 1, 1, -390));
    }

    @Test
    public void neverHidesABoxWithAVisiblePoint() {
        Random random = new Random(7);
        float[] projection = projection();
        int visible = 0;
        for (int i = 0; i < 20000; i++) {
            float[] eye = turned(random.nextDouble() * 6.28, random.nextFloat() * 50 - 25, random.nextFloat() * 20 - 10, random.nextFloat() * 50 - 25);
            double x = random.nextDouble() * 200 - 100, y = random.nextDouble() * 60 - 30, z = random.nextDouble() * 200 - 100;
            double ex = eye[0] * x + eye[4] * y + eye[8] * z + eye[12];
            double ey = eye[1] * x + eye[5] * y + eye[9] * z + eye[13];
            double ez = eye[2] * x + eye[6] * y + eye[10] * z + eye[14];
            double w = -ez;
            boolean onScreen = w > NEAR && w < FAR && Math.abs(projection[0] * ex) < w && Math.abs(projection[5] * ey) < w;
            if (!onScreen) continue;
            visible++;
            double before = random.nextDouble() * 5, after = random.nextDouble() * 5;
            assertTrue(new PathView(projection, eye).sees(x - before, y - before, z - before, x + after, y + after, z + after));
        }
        assertTrue(visible > 1000);
    }
}
