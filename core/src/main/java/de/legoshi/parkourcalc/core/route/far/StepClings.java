package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class StepClings {

    private static final double SPOT = 0.25;
    private static final int LONGEST = 70;
    private static final int STEERS = 14;
    private static final int LATER = 3;
    private static final double SLIPS = 0.5;

    private static final class Cling {
        private int ticks;
        private final int steers;
        private final float toLadder;
        private final int caught;
        private final int keys;
        private final float yaw;

        private Cling(int steers, float toLadder, int caught, int keys, float yaw) {
            this.steers = steers;
            this.toLadder = toLadder;
            this.caught = caught;
            this.keys = keys;
            this.yaw = yaw;
        }

        private Cling after(int ticks) {
            Cling out = new Cling(steers, toLadder, caught, keys, yaw);
            out.ticks = ticks;
            return out;
        }
    }

    private final StepBoard board;

    StepClings(StepBoard board) {
        this.board = board;
    }

    void search(StepArrival held) {
        search(held, false);
    }

    void search(StepArrival held, boolean everySpot) {
        StepArrival from = held.before;
        Movement189 movement = Movement189.on(board.worlds(from).at(from.tick));
        FastPlayer p = from.player.copy();
        FastPlayer q = p.copy();
        Map<List<Object>, Cling> found = new HashMap<List<Object>, Cling>();
        for (int tick = 0; tick < held.keys.length && !board.task.over(); tick++) {
            for (int i = 0; i < (p.onGround || tick < held.keys.length - STEERS ? 0 : StepRuns.HEADINGS); i++) {
                q.copyFrom(p);
                steers(held, movement, q, tick, StepRuns.heading(i), found, everySpot);
            }
            board.worlds(from).tick(movement, p, from.tick + tick, held.keys[tick], held.yaws[tick]);
        }
        for (Cling cling : found.values()) {
            plays(held, cling);
        }
    }

    private void steers(StepArrival held, Movement189 movement, FastPlayer p, int from, float toLadder, Map<List<Object>, Cling> found, boolean everySpot) {
        int start = held.before.tick;
        int tick = from;
        while (tick < held.keys.length + LATER && !p.onGround && !StepWorlds.climbs(p, board.worlds(held.before).at(start + tick))) {
            board.worlds(held.before).tick(movement, p, start + tick, StepRuns.RUN, toLadder);
            tick++;
        }
        if (p.onGround || !StepWorlds.climbs(p, board.worlds(held.before).at(start + tick))) {
            return;
        }
        FastPlayer q = p.copy();
        for (int keys : new int[]{StepRuns.CREEP, StepRuns.RUN}) {
            for (int i = 0; i < StepRuns.HEADINGS; i++) {
                q.copyFrom(p);
                holds(held.before, movement, q, new Cling(from, toLadder, tick, keys, StepRuns.heading(i)), found, everySpot);
            }
        }
    }

    private void holds(StepArrival from, Movement189 movement, FastPlayer p, Cling cling, Map<List<Object>, Cling> found, boolean everySpot) {
        double caught = p.posY;
        boolean pressed = false;
        for (int tick = cling.caught; tick < cling.caught + LONGEST; tick++) {
            board.worlds(from).tick(movement, p, from.tick + tick, p.collidedHorizontally ? StepRuns.RUN : cling.keys, cling.yaw);
            FastWorld world = board.worlds(from).at(from.tick + tick);
            boolean climbs = StepWorlds.climbs(p, world);
            boolean presses = climbs && p.collidedHorizontally && !pressed;
            if (!climbs && !p.onGround && p.posY < caught - SLIPS) {
                return;
            }
            if (presses || p.onGround) {
                StepLand.Node node = board.ground.under(p, world);
                List<Object> spot = everySpot ? Arrays.<Object>asList(node, Math.round(p.posX / SPOT), Math.round(p.posZ / SPOT)) : Collections.<Object>singletonList(node);
                Cling known = found.get(spot);
                if (node != null && (known == null || tick + 1 < known.ticks)) {
                    found.put(spot, cling.after(tick + 1));
                }
                pressed = true;
            }
            if (p.onGround) {
                return;
            }
        }
    }

    private void plays(StepArrival held, Cling cling) {
        StepArrival from = held.before;
        int[] keys = Arrays.copyOf(held.keys, cling.ticks);
        float[] yaws = Arrays.copyOf(held.yaws, cling.ticks);
        FastPlayer p = from.player.copy();
        Movement189 movement = Movement189.on(board.worlds(from).at(from.tick));
        for (int tick = 0; tick < cling.ticks; tick++) {
            if (tick >= cling.steers) {
                boolean steers = tick < cling.caught;
                yaws[tick] = steers ? cling.toLadder : cling.yaw;
                keys[tick] = steers || p.collidedHorizontally ? StepRuns.RUN : cling.keys;
            }
            board.worlds(from).tick(movement, p, from.tick + tick, keys[tick], yaws[tick]);
        }
        board.plays(from, keys, yaws);
    }
}
