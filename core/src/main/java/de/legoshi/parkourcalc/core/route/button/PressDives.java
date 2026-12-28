package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.RouteEngine;
import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.wild.WildDive;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntUnaryOperator;

final class PressDives {

    interface Lands {
        boolean lands(PressWay way);
    }

    private static final class Place {
        final PressWay at;
        final WildDive dive;
        int turns;

        Place(PressWay at, WildDive dive) {
            this.at = at;
            this.dive = dive;
        }
    }

    private static final long TURN_NANOS = 100_000_000L;

    private final RouteGoal goal;
    private final IntUnaryOperator most;
    private final Lands lands;
    private final List<Place> places = new ArrayList<Place>();

    PressDives(RouteGoal goal, IntUnaryOperator most, Lands lands) {
        this.goal = goal;
        this.most = most;
        this.lands = lands;
    }

    synchronized void adds(PressWay at) {
        places.add(new Place(at, new WildDive(at.worlds, at.player, goal, () -> most.applyAsInt(at.keys.length))));
        notifyAll();
    }

    void run(BooleanSupplier over) throws InterruptedException {
        for (Place place = next(over); place != null; place = next(over)) {
            PressWay at = place.at;
            long until = System.nanoTime() + TURN_NANOS;
            RouteEngine.Found found = (keys, yaws) -> lands.lands(at.walk(keys, yaws));
            place.dive.run(() -> over.getAsBoolean() || System.nanoTime() >= until, found);
        }
    }

    private synchronized Place next(BooleanSupplier over) throws InterruptedException {
        while (!over.getAsBoolean()) {
            Place next = places.stream().filter(place -> most.applyAsInt(place.at.keys.length) > 1).min(Comparator.comparingInt(place -> place.turns)).orElse(null);
            if (next != null) {
                next.turns++;
                return next;
            }
            wait(20L);
        }
        return null;
    }
}
