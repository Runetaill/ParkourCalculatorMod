package de.legoshi.parkourcalc.gpu;

import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.wild.WildCard;
import de.legoshi.parkourcalc.core.route.wild.WildCourse;
import de.legoshi.parkourcalc.core.route.wild.WildGround;

import java.util.List;

public final class RouteRuns implements WildCard {

    private static final int REPAIRS = Integer.getInteger("pkc.route.cardRepairs", 1);
    private static final long WAITS_MILLIS = 2L;
    private static final boolean WAVES = !"false".equals(System.getProperty("pkc.route.cardWaves"));

    private final RouteCard card;
    private volatile boolean waves = WAVES;
    private volatile Search latest;

    public RouteRuns(MovementRules rules) {
        this(WAVES ? RouteCard.start(rules, CardChains.TEXT, CardWave.TEXT) : RouteCard.start(rules, CardChains.TEXT));
    }

    RouteRuns(RouteCard card) {
        this.card = card;
    }

    @Override
    public boolean plays(Asks asks) {
        return card.offer(new Runs(asks));
    }

    @Override
    public boolean searches(Grounds grounds) {
        Search next = new Search(grounds);
        latest = next;
        return card.offer(next);
    }

    @Override
    public String tells() {
        return card.status();
    }

    private final class Search implements RouteCard.Work {
        private final Grounds grounds;
        private CardSearch search;
        private long since;
        private int launches;
        private int found;

        private Search(Grounds grounds) {
            this.grounds = grounds;
        }

        @Override
        public void open(RouteCard on, double share) {
            search = new CardSearch(on, share);
            since = System.nanoTime();
            launches = 0;
            found = 0;
        }

        @Override
        public boolean round(RouteCard on) {
            WildGround ground = latest == this ? grounds.ground(search.jobs()) : null;
            if (ground == null) {
                System.out.println("[PKC-ROUTE] graphics card: " + launches + " launches, " + search.ticks() / 1_000_000L + " million ticks, "
                        + found + " ways for the search in " + (System.nanoTime() - since) / 1_000_000L + " ms");
                return false;
            }
            if (ground.jobs.isEmpty()) {
                on.rests(WAITS_MILLIS);
                return true;
            }
            List<Find> finds = search.plays(ground);
            grounds.finds(ground, finds);
            launches++;
            found += finds.size();
            return true;
        }
    }

    private final class Runs implements RouteCard.Work {
        private final Asks asks;
        private CardCourse course;
        private CardChains chains;
        private CardWave wave;
        private int round;
        private double share;
        private int played;
        private long waveNanos;

        private Runs(Asks asks) {
            this.asks = asks;
        }

        @Override
        public void open(RouteCard on, double share) {
            this.share = share;
            course = new CardCourse(on);
            chains = new CardChains(on, course, share);
            wave = null;
            round = 0;
        }

        @Override
        public boolean round(RouteCard on) {
            WildCourse next = asks.course();
            if (next == null) {
                System.out.println("[PKC-ROUTE] graphics card: " + round + " rounds, " + played + " waves in " + waveNanos / 1_000_000L + " ms");
                return false;
            }
            if (next != course.of) {
                if (course.of != null) chains.ends();
                course.plays(next);
                chains.begins();
            }
            if (round++ % (REPAIRS + 1) != REPAIRS || !waves(on)) tells(chains.plays(), false);
            return true;
        }

        private boolean waves(RouteCard on) {
            if (!waves) return false;
            String fault = on.fault(CardWave.TEXT);
            if (fault != null) return leavesOut(fault);
            if (!on.isBuilt(CardWave.TEXT)) return false;
            long since = System.nanoTime();
            try {
                if (wave == null) wave = new CardWave(on, course, share);
                if (!wave.plays()) return false;
            } catch (RuntimeException e) {
                if (RouteCard.isFull(e)) throw e;
                return leavesOut(String.valueOf(e.getMessage()));
            }
            played++;
            waveNanos += System.nanoTime() - since;
            tells(wave.landed, true);
            chains.startsFrom(wave.missed);
            chains.startsFrom(wave.landed);
            return true;
        }

        private boolean leavesOut(String why) {
            waves = false;
            System.out.println("[PKC-ROUTE] graphics card: without waves, " + why);
            return false;
        }

        private void tells(int[] ways, boolean squared) {
            if (ways.length > 0) asks.finds(course.of, CardFinds.read(ways, squared));
        }
    }
}
