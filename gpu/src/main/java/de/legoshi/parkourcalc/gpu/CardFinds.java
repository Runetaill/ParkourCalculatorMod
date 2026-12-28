package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.wild.WildCard.Find;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class CardFinds {

    static final int WAY = 120;
    static final String TEXT = "#define WAY " + WAY + "\n" + RouteCard.resource("route_way.cl");
    static final int INTS = 4 + 2 * WAY;

    private final RouteCard card;
    private final int most;
    private final cl_mem count;
    private final cl_mem all;

    CardFinds(RouteCard card, int most) {
        this.card = card;
        this.most = most;
        count = card.buffer(4L, null);
        all = card.buffer(4L * INTS * most, null);
        card.write(count, 4L, Pointer.to(new int[1]));
    }

    void arg(RouteCard.Kernel kernel) {
        card.arg(kernel, count, all);
        card.arg(kernel, most);
    }

    void ends() {
        card.release(count);
        card.release(all);
    }

    int[] takes() {
        int[] at = new int[1];
        card.read(count, 4L, Pointer.to(at));
        int[] out = new int[INTS * Math.min(at[0], most)];
        if (out.length == 0) return out;
        card.read(all, 4L * out.length, Pointer.to(out));
        card.write(count, 4L, Pointer.to(new int[1]));
        return out;
    }

    static List<Find> read(int[] ways, boolean squared) {
        List<Find> out = new ArrayList<Find>();
        for (int at = 0; at < ways.length; at += INTS) {
            int[] keys = Arrays.copyOfRange(ways, at + 4, at + 4 + ways[at + 1]);
            float[] yaws = new float[keys.length];
            for (int t = 0; t < yaws.length; t++) yaws[t] = Float.intBitsToFloat(ways[at + 4 + WAY + t]);
            float off = squared ? (float) Math.sqrt(ways[at + 2] / 1.0e5) : Float.intBitsToFloat(ways[at + 2]);
            out.add(new Find(ways[at], keys, yaws, off));
        }
        return out;
    }
}
