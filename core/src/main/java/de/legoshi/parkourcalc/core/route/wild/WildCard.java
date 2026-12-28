package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.MovementRules;

public interface WildCard {

    boolean flies(WildMap map);

    String tells();

    static WildCard of(MovementRules rules) {
        return Cards.of(rules);
    }

    static String status() {
        return Cards.status();
    }

    final class Cards {
        private static final String MAKER = "de.legoshi.parkourcalc.gpu.RouteMaps";
        private static WildCard known;
        private static MovementRules knownFor;

        private Cards() {
        }

        private static synchronized String status() {
            return known == null ? null : known.tells();
        }

        private static synchronized WildCard of(MovementRules rules) {
            if (knownFor == rules) return known;
            knownFor = rules;
            known = null;
            try {
                known = (WildCard) Class.forName(MAKER).getConstructor(MovementRules.class).newInstance(rules);
            } catch (ReflectiveOperationException | LinkageError none) {
                System.out.println("[PKC-ROUTE] graphics card: off, " + none);
            }
            return known;
        }
    }
}
