package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildMap;

public final class RouteMaps implements WildCard {

    private final RouteCard card;

    public RouteMaps(MovementRules rules) {
        card = RouteCard.start(rules, CardFlights.TEXT);
    }

    @Override
    public boolean flies(WildMap map) {
        return card.offer(new CardMap(map));
    }

    @Override
    public String tells() {
        return card.status();
    }
}
