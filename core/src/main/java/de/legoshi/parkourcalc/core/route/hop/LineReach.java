package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

final class LineReach {

    private static final int ALIKE = 12;
    private static final int SAME = 2;
    private static final int LATER = 8;
    private static final int TRIES = 8;
    private static final int MOST_RAW = 60;
    private static final long MOST_HELD = Runtime.getRuntime().maxMemory() / 60_000L;
    private static final int LANDINGS = 3;
    private static final double NEARLY = 1.0e-3;
    private static final int FREE_STEPS = 200;

    static final class Pieces {
        final LinePlans plans;
        private final int presses;
        private final Map<Object, Map<Object, Group>> known = new ConcurrentHashMap<Object, Map<Object, Group>>();
        private final FastPlayer like;
        private final ConcurrentHashMap<Long, Byte> pairs = new ConcurrentHashMap<Long, Byte>();
        private final ThreadLocal<LineDesk> desks = ThreadLocal.withInitial(LineDesk::new);

        private static final byte NEVER = 9;
        private static final int MOST_WAITS = 5;

        Pieces(LinePlans plans, FastPlayer like, int presses) {
            this.plans = plans;
            this.like = like;
            this.presses = presses;
        }

        int waits(LinePlans.Leg a, LinePlans.Leg b) {
            long key = (long) a.nth << 32 | b.nth;
            Byte old = pairs.get(key);
            if (old == null) {
                old = waited(a, b);
                pairs.put(key, old);
            }
            return old == NEVER ? -1 : old;
        }

        private byte waited(LinePlans.Leg a, LinePlans.Leg b) {
            LineStays first = a.apart();
            if (fits(first, b, 0)) {
                return 0;
            }
            if (!fits(first, b, MOST_WAITS)) {
                return NEVER;
            }
            byte more = 1;
            while (more < MOST_WAITS && !fits(first, b, more)) {
                more++;
            }
            return more;
        }

        private boolean fits(LineStays first, LinePlans.Leg next, int waits) {
            HopTail at = first.then(next.tail, waits);
            return at != null && LineFree.fits(desks.get(), at, NEARLY, FREE_STEPS) != null;
        }

        void eases() {
            known.values().forEach(all -> all.values().forEach(group -> group.raw = null));
            pairs.clear();
        }

        private long held() {
            return known.values().stream().flatMap(all -> all.values().stream()).map(group -> group.raw).filter(Objects::nonNull).mapToLong(List::size).sum();
        }

        boolean isRead(Object key) {
            return known.containsKey(key);
        }

        Collection<Object> read() {
            return known.keySet();
        }

        Collection<Group> from(Object key) {
            Map<Object, Group> all = known.get(key);
            return all == null ? Collections.<Group>emptyList() : all.values();
        }

        final class Group {
            final Object from;
            final Object to;
            private volatile List<LinePlans.Leg> raw = new ArrayList<LinePlans.Leg>();
            private final int soonest;
            private volatile List<LinePlans.Leg> kept;

            private Group(Object from, Object to, int soonest) {
                this.from = from;
                this.to = to;
                this.soonest = soonest;
            }

            private List<LinePlans.Leg> raws() {
                List<LinePlans.Leg> all = raw;
                if (all != null) {
                    return all;
                }
                Map<Object, Group> again = mined(from);
                Map<Object, Group> pad = known.getOrDefault(from, Collections.<Object, Group>emptyMap());
                again.forEach((aim, group) -> {
                    Group old = pad.get(aim);
                    if (old != null && old.kept == null) {
                        old.raw = group.raw;
                    }
                });
                Group mine = again.get(to);
                return mine == null ? Collections.<LinePlans.Leg>emptyList() : mine.raw;
            }

            private void adds(LinePlans.Leg leg) {
                if (raw.size() < MOST_RAW && (raw.size() < TRIES || raw.get(raw.size() - TRIES).ticks < leg.ticks)) {
                    raw.add(leg);
                }
            }

            int least() {
                List<LinePlans.Leg> all = kept;
                return all == null ? soonest : all.isEmpty() ? Integer.MAX_VALUE / 4 : all.get(0).ticks;
            }

            List<LinePlans.Leg> kept() {
                List<LinePlans.Leg> all = kept;
                if (all == null) {
                    synchronized (this) {
                        all = kept == null ? fitting() : kept;
                        kept = all;
                        raw = null;
                    }
                }
                return all;
            }

            private boolean jumps(LinePlans.Leg leg) {
                return leg.tail.text().indexOf('J') >= 0;
            }

            private List<LinePlans.Leg> fitting() {
                List<LinePlans.Leg> out = new ArrayList<LinePlans.Leg>();
                for (LinePlans.Leg leg : raws()) {
                    if (out.stream().filter(one -> one.ticks == leg.ticks && one.tail.text().equals(leg.tail.text())).count() >= SAME) {
                        continue;
                    }
                    if (out.stream().filter(one -> jumps(one) == jumps(leg)).count() >= ALIKE) {
                        continue;
                    }
                    if (!out.isEmpty() && leg.ticks > out.get(0).ticks + LATER) {
                        break;
                    }
                    HopTail tail = LineFree.tail(Collections.singletonList(leg));
                    if (tail != null && LineFree.fits(desks.get(), tail, NEARLY, FREE_STEPS) != null) {
                        out.add(leg);
                    }
                }
                return out;
            }
        }

        Collection<Group> groups(Object key) {
            if (!known.containsKey(key) && held() > MOST_HELD) {
                eases();
            }
            return known.computeIfAbsent(key, this::mined).values();
        }

        private Map<Object, Group> mined(Object from) {
            List<?> parts = (List<?>) from;
            HopPad pad = pad(from);
            List<LinePlans.Leg> out = new ArrayList<LinePlans.Leg>();
            for (LineLegs.Spot spot : new LineLegs(plans.whole, like).from(pad, (Boolean) parts.get(1), (Long) parts.get(2) / 1.0e6, presses)) {
                Object to = LinePlans.key(spot.end.pad.id, spot.end.hits, spot.end.vy);
                out.add(new LinePlans.Leg(spot.tail, from, to, null, "m" + pad.id + ">" + spot.end.pad.id));
                if (plans.goal != null && spot.end.y == plans.goal.goal.height) {
                    HopNode last = spot.end.copy(spot.end.shade);
                    last.ends = true;
                    last.into = last.into == null ? new double[][]{plans.goal.goal.box} : HopRects.meet(last.into, plans.goal.goal.box);
                    if (last.into != null && last.shade.within(plans.goal.goal.box) != null) {
                        out.add(new LinePlans.Leg(new HopTail(spot.tail.start, last.line(), plans.goal.goal, new ConcurrentHashMap<Long, Double>()), from, LinePlans.GOAL, null, "m" + pad.id + ">goal"));
                    }
                }
            }
            out.sort(Comparator.comparingInt(leg -> leg.ticks));
            Map<Object, Group> all = new LinkedHashMap<Object, Group>();
            for (LinePlans.Leg leg : out) {
                all.computeIfAbsent(leg.to, to -> new Group(from, to, leg.ticks)).adds(leg);
            }
            return all;
        }

        HopPad pad(Object key) {
            return plans.pad((Integer) ((List<?>) key).get(0));
        }
    }

    interface Joins {
        boolean joins(int from, int to, int[] keys, float[] yaws);
    }

    private static final Object NONE = new Object();

    private final LinePlans plans;
    final FastPlayer[] still;
    final List<Integer> landings;
    private final Map<Integer, Object> pads = new ConcurrentHashMap<Integer, Object>();
    private final Map<Integer, Object> old = new ConcurrentHashMap<Integer, Object>();

    LineReach(Pieces pieces, FastPlayer[] states, int first, int last) {
        plans = pieces.plans;
        still = ModelReplay.still(states);
        landings = LinePlans.landings(still).stream().filter(at -> at >= first && at <= last).collect(Collectors.toList());
    }

    List<Integer> landings(int first, int last) {
        return landings.stream().filter(at -> at >= first && at <= last).collect(Collectors.toList());
    }

    Object pad(int at) {
        Object out = pads.computeIfAbsent(at, key -> {
            Object pad = plans.goal != null && at == still.length - 1 && plans.goal.takes(still[at]) ? LinePlans.GOAL : plans.key(still, at);
            return pad == null ? NONE : pad;
        });
        return out == NONE ? null : out;
    }

    LinePlans.Leg old(int at) {
        Object out = old.computeIfAbsent(at, key -> {
            LinePlans.Leg leg = cut(landings.indexOf(at));
            return leg == null ? NONE : leg;
        });
        return out == NONE ? null : (LinePlans.Leg) out;
    }

    private LinePlans.Leg cut(int nth) {
        for (int j = nth + 1; nth >= 0 && j < Math.min(landings.size(), nth + 1 + LANDINGS); j++) {
            LinePlans.Leg leg = plans.cut(still, landings.get(nth), landings.get(j));
            if (leg != null) {
                plans.adds(leg);
                return leg;
            }
        }
        return null;
    }

    boolean isKnown(int at) {
        Object pad = pad(at);
        return pad != null && pad != LinePlans.GOAL;
    }

    boolean isOld(int at, LinePlans.Leg leg) {
        LinePlans.Leg known = landings.contains(at) ? old(at) : null;
        return known != null && known.ticks == leg.ticks && known.to.equals(leg.to) && known.tail.text().equals(leg.tail.text());
    }
}
