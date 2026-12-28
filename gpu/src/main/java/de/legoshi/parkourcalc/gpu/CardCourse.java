package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.nio.LongBuffer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class CardCourse {

    private static final int FIELDS = CardCheck.FIELDS;

    final List<LongBuffer> windows = new ArrayList<LongBuffer>();
    WildCourse of;
    int[] sizes;

    private final RouteCard card;
    private final List<cl_mem> held = new ArrayList<cl_mem>();
    private CardWorld world;
    private CardWorld.Box box;
    private cl_mem[] file;

    CardCourse(RouteCard card) {
        this.card = card;
    }

    void arg(RouteCard.Kernel kernel) {
        card.arg(kernel, file);
        card.arg(kernel, of.states.length);
    }

    void plays(WildCourse next) {
        CardWorld.Box around = CardWorld.Box.around(next.world, Arrays.asList(next.states));
        if (world == null || !box.holds(around)) {
            if (world != null) world.release(card);
            box = around;
            world = new CardWorld(card, next.world, box);
        }
        of = next;
        for (cl_mem one : held) card.release(one);
        held.clear();
        int count = next.windows.size();
        int[] rows = new int[8 * count];
        sizes = new int[count];
        for (int i = 0; i < count; i++) {
            WildCourse.Window window = next.windows.get(i);
            rows[8 * i + 1] = window.from;
            rows[8 * i + 2] = window.to;
            sizes[i] = window.to - window.from;
        }
        int n = next.states.length;
        double[] states = new double[FIELDS * n];
        float[] faced = new float[n];
        int[] bits = new int[n];
        int[] levels = new int[n];
        for (int i = 0; i < n; i++) {
            FastPlayer p = next.states[i];
            CardCheck.put(p, next.world.rules(), states, i, n);
            faced[i] = p.yaw;
            bits[i] = CardCheck.bits(p, next.world.rules());
            levels[i] = p.speed | p.slowness << 8 | p.jumpBoost << 16;
        }
        int[] route = Arrays.copyOf(box.dims(), 16);
        route[8] = next.keys.length;
        file = new cl_mem[]{
                holds(64L * count, Pointer.to(next.goals())), holds(64L, Pointer.to(route)), holds(32L * count, Pointer.to(rows)),
                world.parts[3], world.parts[4], world.parts[5], world.parts[6], world.parts[7], world.parts[1], world.parts[2], world.parts[8], world.parts[9],
                holds(8L * FIELDS * n, Pointer.to(states)), holds(4L * n, Pointer.to(faced)), holds(4L * n, Pointer.to(bits)), holds(4L * n, Pointer.to(levels)),
                holds(4L * n, Pointer.to(Arrays.copyOf(next.keys, n))), holds(4L * n, Pointer.to(Arrays.copyOf(next.yaws, n)))};
        windows.clear();
        for (WildCourse.Window window : next.windows) windows.add(known(window, n, states, faced, bits));
    }

    boolean endsRoute(int window) {
        return of.windows.get(window).to == of.keys.length;
    }

    cl_mem holds(long size, Pointer data) {
        cl_mem one = card.buffer(size, data);
        held.add(one);
        return one;
    }

    private static LongBuffer known(WildCourse.Window window, int n, double[] states, float[] faced, int[] bits) {
        long[] key = new long[2 * FIELDS + 3];
        for (int f = 0; f < FIELDS; f++) {
            key[2 * f] = Double.doubleToLongBits(states[f * n + window.from]);
            key[2 * f + 1] = Double.doubleToLongBits(states[f * n + window.to]);
        }
        key[2 * FIELDS] = window.to - window.from;
        key[2 * FIELDS + 1] = (long) Float.floatToIntBits(faced[window.from]) << 32 | bits[window.from] & 0xFFFFFFFFL;
        key[2 * FIELDS + 2] = bits[window.to];
        return LongBuffer.wrap(key);
    }
}
