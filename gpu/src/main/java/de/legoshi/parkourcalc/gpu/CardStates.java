package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import org.jocl.Pointer;
import org.jocl.cl_mem;

import java.util.List;

final class CardStates {

    static final String TEXT = CardFinds.TEXT + RouteCard.resource("route_flight.cl");
    static final int MOST_TICKS = 60;
    static final int FLIGHT_INTS = 15;
    private static final int FIELDS = CardCheck.FIELDS;

    final int most;
    private final RouteCard card;
    private final cl_mem reals;
    private final cl_mem yaws;
    private final cl_mem bits;
    private final cl_mem levels;
    private final String text;
    private RouteCard.Kernel puts;

    CardStates(RouteCard card, String text, int most) {
        this.card = card;
        this.text = text;
        this.most = most;
        reals = card.buffer(8L * FIELDS * most, null);
        yaws = card.buffer(4L * most, null);
        bits = card.buffer(4L * most, null);
        levels = card.buffer(4L * most, null);
    }

    RouteCard.Kernel arg(RouteCard.Kernel kernel) {
        card.arg(kernel, reals, yaws, bits, levels);
        return card.arg(kernel, most);
    }

    void puts(List<FastPlayer> players, MovementRules rules, int[] places) {
        int n = players.size();
        if (n == 0) return;
        double[] own = new double[FIELDS * n];
        float[] yaw = new float[n];
        int[] bit = new int[n], level = new int[n];
        for (int i = 0; i < n; i++) {
            FastPlayer p = players.get(i);
            CardCheck.put(p, rules, own, i, n);
            yaw[i] = p.yaw;
            bit[i] = CardCheck.bits(p, rules);
            level[i] = p.speed | p.slowness << 8 | p.jumpBoost << 16;
        }
        cl_mem[] from = {card.buffer(8L * FIELDS * n, Pointer.to(own)), card.buffer(4L * n, Pointer.to(yaw)), card.buffer(4L * n, Pointer.to(bit)),
                card.buffer(4L * n, Pointer.to(level)), card.buffer(4L * n, Pointer.to(places))};
        if (puts == null) puts = card.kernel(text, "states_put");
        card.arg(card.again(puts), from);
        card.arg(puts, n);
        arg(puts);
        card.launch(puts, n, 1);
        for (cl_mem one : from) card.release(one);
    }
}
