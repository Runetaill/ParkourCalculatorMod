package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;

public final class RouteRuns implements WildCard {

    private static final int REPAIRS = Integer.getInteger("pkc.route.cardRepairs", 1);
    private static final boolean WAVES = !"false".equals(System.getProperty("pkc.route.cardWaves"));

    private final RouteCard card;

    public RouteRuns(MovementRules rules) {
        this(RouteCard.start(rules));
    }

    RouteRuns(RouteCard card) {
        this.card = card;
    }

    @Override
    public boolean plays(Asks asks) {
        return card.offer(new Runs(asks));
    }

    private static final class Runs implements RouteCard.Work {
        private final Asks asks;
        private CardCourse course;
        private CardChains chains;
        private CardWave wave;
        private int round;
        private int waves;
        private long waveNanos;

        private Runs(Asks asks) {
            this.asks = asks;
        }

        @Override
        public void open(RouteCard on, double share) {
            course = new CardCourse(on);
            chains = new CardChains(on, course, share);
            wave = WAVES ? new CardWave(on, course, share) : null;
            round = 0;
        }

        @Override
        public boolean round(RouteCard on) {
            WildCourse next = asks.course();
            if (next == null) {
                System.out.println("[PKC-ROUTE] graphics card: " + round + " rounds, " + waves + " waves in " + waveNanos / 1_000_000L + " ms");
                return false;
            }
            if (next != course.of) {
                course.plays(next);
                chains.begins();
            }
            if (round++ % (REPAIRS + 1) == REPAIRS && wave != null) {
                long since = System.nanoTime();
                wave.plays();
                waves++;
                waveNanos += System.nanoTime() - since;
                tells(wave.landed, true);
                chains.startsFrom(wave.missed);
                chains.startsFrom(wave.landed);
            } else {
                tells(chains.plays(), false);
            }
            return true;
        }

        private void tells(int[] ways, boolean squared) {
            if (ways.length > 0) asks.finds(course.of, CardFinds.read(ways, squared));
        }
    }
}
