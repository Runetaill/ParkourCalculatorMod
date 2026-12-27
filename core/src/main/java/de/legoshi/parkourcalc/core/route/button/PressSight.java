package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RouteSight;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.LongAdder;

final class PressSight {

    interface Work {
        void shows(PressSight sight);
    }

    private static final class Walked {
        private final List<double[]> places = new ArrayList<double[]>();
        private final List<double[]> clicks = new ArrayList<double[]>();
    }

    private static final int MOST_PADS = 150;
    private static final int MOST_TRIES = 6;
    private static final int MOST_WALKED = 100;
    private static final long LOOK_NANOS = 5_000_000L;
    private static final double EYES = 1.62;
    private static final double PART = 16.0;

    final LongAdder tries = new LongAdder();
    private final Set<Work> works = ConcurrentHashMap.newKeySet();
    private final Queue<PressWay> stood = new ConcurrentLinkedQueue<PressWay>();
    private final Map<PressWay, Walked> walked = new IdentityHashMap<PressWay, Walked>();
    private final Map<List<Long>, double[]> pads = new LinkedHashMap<List<Long>, double[]>();
    private final Map<List<Long>, double[]> hops = new LinkedHashMap<List<Long>, double[]>();
    private volatile PressWay start;
    private int mostClicks;
    private int turn;
    private RouteSight out;

    void begins(PressWay start) {
        this.start = start;
    }

    void begins(Work work) {
        works.add(work);
    }

    void ends(Work work) {
        works.remove(work);
    }

    void stands(PressWay way) {
        stood.add(way);
    }

    void shows(RouteSight sight) {
        if (start == null) {
            return;
        }
        out = sight;
        for (PressWay way = stood.poll(); way != null; way = stood.poll()) {
            reaches(way);
        }
        List<Work> now = new ArrayList<Work>(works);
        Collections.rotate(now, -turn++);
        long until = System.nanoTime() + LOOK_NANOS;
        for (int i = 0; i < now.size() && sight.presses.size() < MOST_TRIES && System.nanoTime() < until; i++) {
            now.get(i).shows(this);
        }
        sight.clickedPads.addAll(pads.values());
        sight.clickedHops.addAll(hops.values());
        sight.clicked = pads.size();
        sight.mostClicks = mostClicks;
        sight.tries = tries.sum();
        out = null;
    }

    private void reaches(PressWay way) {
        if (way.presses() == 0) {
            return;
        }
        Walked walked = walked(way);
        double[] end = walked.places.get(walked.places.size() - 1);
        int last = way.done.get(way.presses() - 1).click;
        pad(new double[]{end[0] - 0.3, end[0] + 0.3, end[2] - 0.3, end[2] + 0.3, end[1]}, RouteSight.flat(walked.places.subList(last, walked.places.size())));
        mostClicks = Math.max(mostClicks, way.presses());
    }

    private void pad(double[] pad, double[] hop) {
        List<Long> name = name((pad[0] + pad[1]) / 2.0, pad[4], (pad[2] + pad[3]) / 2.0);
        if (pads.size() < MOST_PADS) {
            pads.putIfAbsent(name, pad);
        }
        if (hop != null && hops.size() < MOST_PADS) {
            hops.putIfAbsent(name, hop);
        }
    }

    private static List<Long> name(double x, double y, double z) {
        return Arrays.asList((long) Math.floor(x), Math.round(y * PART), (long) Math.floor(z));
    }

    void stood(Collection<double[]> places) {
        for (double[] place : places) {
            pad(place, null);
        }
    }

    void blocks(PressWay from, RouteSight seen) {
        for (double[] pad : seen.pads) {
            pad(pad, null);
        }
        for (double[] hop : seen.hops) {
            if (hops.size() < MOST_PADS) {
                hops.putIfAbsent(name(hop[hop.length - 3], hop[hop.length - 2], hop[hop.length - 1]), hop);
            }
        }
        if (seen.way.length > 3) {
            double[][] rest = new double[seen.way.length / 3][];
            Arrays.setAll(rest, i -> Arrays.copyOfRange(seen.way, 3 * i, 3 * i + 3));
            tries(from, rest, Collections.<PressedBlocks>emptyList(), Collections.<Integer>emptyList());
        }
    }

    void tries(PressWay from, HopSearch.Seen seen, PressedBlocks press, boolean atTheEnd) {
        if (seen == null) {
            return;
        }
        int click = seen.places.length - 1;
        for (int i = 0; press != null && !atTheEnd && i < seen.places.length; i++) {
            click = apart(seen.places[i], press.button) < apart(seen.places[click], press.button) ? i : click;
        }
        tries(from, seen.places, press == null ? Collections.<PressedBlocks>emptyList() : Collections.singletonList(press), Collections.singletonList(click));
    }

    private static double apart(double[] at, int[] block) {
        double x = at[0] - block[0] - 0.5;
        double y = at[1] + EYES - block[1] - 0.5;
        double z = at[2] - block[2] - 0.5;
        return x * x + y * y + z * z;
    }

    void tries(PressWay from, double[][] rest, List<PressedBlocks> presses, List<Integer> ticks) {
        Walked before = walked(from);
        List<double[]> places = new ArrayList<double[]>(before.places.subList(0, before.places.size() - 1));
        places.addAll(Arrays.asList(rest));
        List<double[]> clicks = new ArrayList<double[]>(before.clicks);
        for (int i = 0; i < presses.size(); i++) {
            clicks.add(click(rest[Math.max(0, Math.min(ticks.get(i), rest.length - 1))], presses.get(i).face(from.settled())));
        }
        RouteSight.Press press = new RouteSight.Press();
        press.way = RouteSight.flat(places);
        press.clicks = joined(clicks);
        out.presses.add(press);
        mostClicks = Math.max(mostClicks, clicks.size());
    }

    private Walked walked(PressWay way) {
        Walked known = walked.get(way);
        if (known != null) {
            return known;
        }
        if (walked.size() > MOST_WALKED) {
            walked.clear();
        }
        Walked fresh = new Walked();
        for (FastPlayer at : ModelReplay.states(way.over(start.worlds, 0), 0, start.player, way.keys, way.yaws)) {
            fresh.places.add(new double[]{at.posX, at.posY, at.posZ});
        }
        for (PressWay.Press press : way.done) {
            fresh.clicks.add(click(fresh.places.get(press.click), press.blocks.face(press.seen)));
        }
        walked.put(way, fresh);
        return fresh;
    }

    private static double[] click(double[] at, double[] face) {
        return new double[]{at[0], at[1] + EYES, at[2], face[0], face[1], face[2]};
    }

    private static double[] joined(List<double[]> clicks) {
        double[] out = new double[6 * clicks.size()];
        for (int i = 0; i < clicks.size(); i++) {
            System.arraycopy(clicks.get(i), 0, out, 6 * i, 6);
        }
        return out;
    }
}
