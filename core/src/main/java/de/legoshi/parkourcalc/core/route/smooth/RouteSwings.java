package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Path;

public final class RouteSwings {

    private static final double ALIKE = 1.05;

    private final double from;
    private int hard;
    private int flicks;
    private double squares;

    public RouteSwings(double from, Path shown) {
        this.from = from;
        hard = hard(shown);
        flicks = flicks(shown);
        squares = squares(shown);
    }

    public synchronized boolean allows(Path next) {
        int most = flicks(next) <= flicks ? hard : hard - 1;
        return hard(next) <= most && squares(next) <= ALIKE * squares;
    }

    public synchronized void shows(Path next) {
        hard = Math.min(hard, hard(next));
        flicks = flicks(next);
        squares = Math.min(squares, squares(next));
    }

    private double turn(Path way, int t) {
        return RouteStyle.wrap(way.yaws[t] - (t == 0 ? from : way.yaws[t - 1]));
    }

    private int hard(Path way) {
        int out = 0;
        for (int t = 0; t < way.yaws.length; t++) {
            out += Math.abs(turn(way, t)) >= RouteStyle.FLICK_LEAST ? 1 : 0;
        }
        return out;
    }

    private int flicks(Path way) {
        int out = 0;
        for (int t = 1; t < way.yaws.length; t++) {
            double there = turn(way, t - 1);
            double back = turn(way, t);
            boolean jumps = (way.keys[t - 1] & FastMovement.JUMP) != 0;
            out += jumps && there * back < 0.0 && Math.min(Math.abs(there), Math.abs(back)) >= RouteStyle.FLICK_LEAST ? 1 : 0;
        }
        return out;
    }

    private double squares(Path way) {
        double out = 0.0;
        for (int t = 0; t < way.yaws.length; t++) {
            double turn = turn(way, t);
            out += turn * turn;
        }
        return out;
    }
}
