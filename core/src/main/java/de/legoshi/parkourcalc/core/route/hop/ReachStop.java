package de.legoshi.parkourcalc.core.route.hop;

import java.util.function.BooleanSupplier;

final class ReachStop extends RuntimeException {

    private static final ReachStop NOW = new ReachStop();

    private ReachStop() {
        super(null, null, false, false);
    }

    static void asks(BooleanSupplier over) {
        if (over.getAsBoolean()) {
            throw NOW;
        }
    }
}
