package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.List;

public interface WildCard {

    interface Asks {
        WildCourse course();

        void finds(WildCourse course, List<Find> finds);
    }

    interface Grounds {
        WildGround ground(int most);

        void finds(WildGround ground, List<Find> finds);
    }

    final class Find {
        public final int window;
        public final int[] keys;
        public final float[] yaws;
        public final float off;

        public Find(int window, int[] keys, float[] yaws, float off) {
            this.window = window;
            this.keys = keys;
            this.yaws = yaws;
            this.off = off;
        }
    }

    boolean plays(Asks asks);

    boolean searches(Grounds grounds);

    boolean flies(WildMap map);

    String tells();

    static WildCard of(MovementRules rules) {
        return Cards.of(rules);
    }

    static String status() {
        return Cards.status();
    }

    final class Cards {
        private static final String MAKER = "de.legoshi.parkourcalc.gpu.RouteRuns";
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
